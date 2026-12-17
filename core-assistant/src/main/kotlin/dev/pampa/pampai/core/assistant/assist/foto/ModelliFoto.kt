package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyUse
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.OpenRouterRouting
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiKeyStates
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.usage.CostTable
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Perche' adesso non si modifica: un codice di [AiAssistError] e, se serve, una frase fissa. **Mai nomi di servizi o
 * modelli nel [motivo]**: il ponte la toglierebbe, e l'app leggerebbe solo la frase generica.
 */
data class RifiutoFoto(val codice: String, val motivo: String? = null, val attesaMillis: Long? = null) {
  internal fun errore() = AiAssistException(AiAssistError(codice, attesaMillis, motivo))
}

/**
 * Tutto quello che l'utente ha accettato senza vederlo per intero. Se una sola voce cambia, la modifica si ferma prima
 * di spendere. Nessuna chiave e nessuna impronta: solo revisioni.
 */
data class SceltaFoto(
  val servizio: ProviderId,
  /** L'ID esatto, quello del catalogo e dei consumi. */
  val modello: String,
  val revisione: Long,
  val revisioneChiave: Long,
  val fatturazione: AiKeyBilling,
  val politicaDati: OpenRouterDataPolicy?,
  val instradamento: OpenRouterRouting?,
  /** [AiAssistImageEdit.CostFree], [AiAssistImageEdit.CostPaid] (prezzo noto) o [AiAssistImageEdit.CostUnknown]. */
  val costo: String,
  /** Il prezzo da mostrare, in dollari; zero se e' gratuita, null se non e' noto. */
  val prezzoUsd: Double?,
)

/**
 * Cosa si puo' fare adesso. [scelta] c'e' anche con un [rifiuto], quando si sa di quale modello si parla.
 *
 * @param tettoInDenaro fra i limiti globali del Profilo ce n'e' uno in denaro che vale adesso.
 */
class StatoFoto internal constructor(
  val scelta: SceltaFoto?,
  val rifiuto: RifiutoFoto?,
  val tettoInDenaro: Boolean,
  internal val editor: ImageEditProvider?,
  internal val catalogo: ModelInfo?,
) {
  val pronto: Boolean get() = rifiuto == null
}

/**
 * Il piano di una modifica accettata: sta **solo in memoria**, e muore con la modifica. Nessun contenuto.
 *
 * @param conSelezione l'app ha mandato una selezione: una foto senza la sua zona non deve mai partire.
 */
class PianoFoto internal constructor(
  val app: String,
  val opId: String,
  val chiave: String,
  val scelta: SceltaFoto,
  val revisioneConsenso: Long,
  val conSelezione: Boolean,
) {
  override fun toString() = "PianoFoto(${scelta.servizio.id}, costo=${scelta.costo}, selezione=$conSelezione)"
}

/**
 * F12.pampai.27a · **L'unico posto** che dice se una foto si puo' modificare, con quale modello e a che prezzo: lo usano le
 * impostazioni, la risposta alle app e il lavoro. Legge solo dati locali, non rinfresca niente in rete, e **non sceglie mai
 * un modello da solo**, nemmeno se quello scelto sparisce.
 */
@Singleton
class ModelliFoto @Inject constructor(
  private val preferenze: PampaiSettingsStore,
  private val impostazioni: AiSettingsStore,
  private val chiavi: AiKeyStore,
  private val fabbrica: ProviderFactory,
  private val budgets: RuntimeBudgetCoordinator,
  private val tetto: SpendCapCoordinator,
  private val ricevute: RicevuteFoto,
  private val database: dagger.Lazy<PampaiDatabase>,
) {
  private val statoChiavi = PampaiKeyStates(database::get)
  private val regole = RegoleFoto(database::get)

  /** Tutti i controlli, anche i limiti: per l'app che chiede, per l'accettazione e per l'ultimo passo prima di `editing`. */
  suspend fun stato(): StatoFoto = withContext(Dispatchers.IO) {
    if (!ricevute.inPari) return@withContext StatoFoto(null, NON_PRONTO, false, null, null)
    val limiti = budgets.profileCaps()
    val ora = System.currentTimeMillis()
    val denaro = limiti.any { it.money != null && ora in it.start until it.end }
    val (scelta, rifiuto, editor, catalogo) = leggi()
    StatoFoto(scelta, rifiuto ?: scelta?.let {
      when {
        denaro && it.costo == AiAssistImageEdit.CostUnknown -> RifiutoFoto(AiAssistError.PriceUnknownWithCap)
        limiti.isNotEmpty() -> LIMITI_GLOBALI
        tetto.currentStatus() is SpendCapStatus.Blocked100 -> RifiutoFoto(AiAssistError.LimitReached)
        else -> budgets.photoWait(it.servizio, it.modello)?.let { millis -> RifiutoFoto(AiAssistError.LimitReached, attesaMillis = millis) }
      }
    }, denaro, editor, catalogo)
  }

  /** Fissa il piano di una modifica che si sta accettando; lancia `AiAssistException` col motivo se adesso non si puo'. */
  suspend fun piano(app: String, opId: String, chiave: String, conSelezione: Boolean): PianoFoto = withContext(Dispatchers.IO) {
    val regola = regole.regola(app)
    if (regola.inRevoca) throw RifiutoFoto(AiAssistError.ConsentRequired).errore()
    val adesso = stato()
    adesso.rifiuto?.let { throw it.errore() }
    PianoFoto(app, opId, chiave, requireNotNull(adesso.scelta), regola.revisioneConsenso, conSelezione)
  }

  /** Il piano vale ancora, limiti compresi? Da chiedere subito prima di segnare `editing`. Null = si va avanti. */
  suspend fun controlla(piano: PianoFoto): RifiutoFoto? = withContext(Dispatchers.IO) {
    val adesso = stato()
    adesso.rifiuto ?: cambiato(piano, adesso.scelta)
  }

  /** Il client per inviare, e la sua riga del catalogo; lancia se il piano non vale piu'. I limiti li decide la prenotazione. */
  internal suspend fun editor(piano: PianoFoto): Pair<ImageEditProvider, ModelInfo> = withContext(Dispatchers.IO) {
    val letta = leggi()
    (letta.rifiuto ?: cambiato(piano, letta.scelta))?.let { throw it.errore() }
    requireNotNull(letta.editor) to requireNotNull(letta.catalogo)
  }

  /**
   * L'ultimo no, chiesto dalla prenotazione: prima e dopo. Non guarda i limiti, perche' la prenotazione stessa puo' aver
   * preso l'ultimo posto. Null = si parte.
   */
  internal suspend fun veto(piano: PianoFoto): RifiutoFoto? = withContext(Dispatchers.IO) {
    if (!ricevute.inPari) return@withContext NON_PRONTO
    val letta = leggi()
    letta.rifiuto ?: cambiato(piano, letta.scelta)
  }

  private fun cambiato(piano: PianoFoto, adesso: SceltaFoto?): RifiutoFoto? {
    val regola = regole.regola(piano.app)
    return when {
      regola.inRevoca || regola.revisioneConsenso != piano.revisioneConsenso -> RifiutoFoto(AiAssistError.ConsentRequired)
      adesso != piano.scelta -> CAMBIATO
      else -> null
    }
  }

  private data class Letta(val scelta: SceltaFoto?, val rifiuto: RifiutoFoto?, val editor: ImageEditProvider? = null, val catalogo: ModelInfo? = null)

  private suspend fun leggi(): Letta {
    val ai = impostazioni.current()
    val soloGratuiti = ai.modelStyle.freeOnly
    fun senza(scelta: SceltaFoto?, altrimenti: RifiutoFoto) = Letta(scelta, if (soloGratuiti) SOLO_GRATUITI else altrimenti)

    val salvata = preferenze.current().photoEdit ?: return senza(null, NESSUN_MODELLO)
    val servizio = salvata.provider
    // Impronta e fatturazione della stessa chiave: nessuno la cambia fra le due letture.
    val chiave = KeyStoreWriteLock.mutex.withLock { statoChiavi.observe(servizio, chiavi.fingerprint(servizio), chiavi.billing(servizio)) }
    val pronto = fabbrica.build(servizio, ai)
    val riga = pronto?.catalogue?.image?.singleOrNull { it.id == salvata.model }
    val gratuita = when (servizio) {
      ProviderId.GEMINI -> salvata.model in AiDefaults.GEMINI_FREE_IMAGES
      else -> AiFreeOnly.isFreeImage(salvata.model, pronto?.catalogue)
    }
    val uso = AiFreeOnly.cost(servizio, chiave.billing, AiKeyUse.Image, gratuita)
    val prezzo = if (uso == AiKeyCost.Free) 0.0 else CostTable.photoPrice(servizio, salvata.model, ProfiliFotoR38.di(servizio, salvata.model).misura)
    val router = servizio == ProviderId.OPENROUTER
    val scelta = SceltaFoto(
      servizio = servizio, modello = salvata.model, revisione = salvata.revision,
      revisioneChiave = chiave.revision, fatturazione = chiave.billing,
      politicaDati = ai.openRouterDataPolicy.takeIf { router }, instradamento = ai.openRouterRouting.takeIf { router },
      costo = when {
        uso == AiKeyCost.Free -> AiAssistImageEdit.CostFree
        prezzo != null -> AiAssistImageEdit.CostPaid
        else -> AiAssistImageEdit.CostUnknown
      },
      prezzoUsd = prezzo,
    )
    val editor = pronto?.provider as? ImageEditProvider
    val stato = chiavi.currentStates()[servizio]
    return when {
      soloGratuiti && (riga == null || uso != AiKeyCost.Free) -> Letta(scelta, SOLO_GRATUITI)
      stato?.present != true -> Letta(scelta, NESSUN_MODELLO)
      uso == AiKeyCost.Unavailable -> Letta(scelta, SENZA_FATTURAZIONE)
      // Chiave da verificare o illeggibile adesso, catalogo assente o in attesa: forse dopo si', quindi non «nessun modello».
      !stato.verified || pronto == null || pronto.catalogue == null || pronto.catalogue?.imageRetryAtMillis != null -> Letta(scelta, NON_PRONTO)
      riga == null || editor == null -> Letta(scelta, NESSUN_MODELLO)
      else -> Letta(scelta, null, editor, riga)
    }
  }

  companion object {
    /** I limiti del Profilo chiedono un massimo che per una foto nessuno garantisce. La stessa frase va in PampAI. */
    const val MOTIVO_LIMITI = "I limiti globali in PampAI non permettono di modificare foto"
    const val MOTIVO_FATTURAZIONE = "La chiave scelta non ha la fatturazione"

    internal val NON_PRONTO = RifiutoFoto(AiAssistError.NotReady)
    internal val NESSUN_MODELLO = RifiutoFoto(AiAssistError.ImageNoModel)
    internal val SOLO_GRATUITI = RifiutoFoto(AiAssistError.ImageFreeOnly)
    internal val SENZA_FATTURAZIONE = RifiutoFoto(AiAssistError.ImageNoModel, MOTIVO_FATTURAZIONE)
    internal val LIMITI_GLOBALI = RifiutoFoto(AiAssistError.NotReady, MOTIVO_LIMITI)
    internal val CAMBIATO = RifiutoFoto(AiAssistError.Failed, AiAssistImageEdit.ReasonModelChanged)
  }
}
