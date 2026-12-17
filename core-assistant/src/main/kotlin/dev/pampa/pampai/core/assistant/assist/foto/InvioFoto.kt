package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.provider.ImageEditRequest
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.runtime.PhotoDispatch
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.photoTokens
import dev.pampa.pampai.core.assistant.usage.CostTable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * La foto da inviare, gia' dritta, ripulita e ridotta. [maschera] va solo ai modelli che la usano da se'.
 *
 * @param conSelezione questa foto e' il ritaglio di una selezione. Deve dire la stessa cosa del piano e della [maschera]: una
 *   selezione persa per strada non diventa mai «tutta la foto».
 */
class FotoDaInviare(
  val bytes: ByteArray,
  val mime: String,
  val istruzione: String,
  val conSelezione: Boolean,
  val maschera: ByteArray? = null,
) {
  override fun toString() = "FotoDaInviare(${bytes.size} byte, selezione=$conSelezione)"
}

/** La foto modificata. [testo] e' quello che il modello ha scritto accanto, non fidato. */
class FotoModificata(val bytes: ByteArray, val mime: String, val testo: String?, val scelta: SceltaFoto) {
  override fun toString() = "FotoModificata(${bytes.size} byte, costo=${scelta.costo})"
}

/**
 * F12.pampai.27a · Invia **una volta** una foto per un piano gia' accettato e chiude il conto. Non conosce i tipi interni del
 * ponte: prende il piano, che contiene il modello, e i byte.
 *
 * La ricevuta del piano dev'essere gia' in `editing`. Gli errori escono come `AiAssistException` con un codice sicuro, senza
 * causa e senza frasi del servizio. Un annullamento vero si rilancia com'e'. **Dopo una chiamata, qualunque sia l'esito, lo
 * stesso piano non invia piu'**: il piano si consuma subito, e la stessa ricevuta la ferma il registro anche dopo un riavvio.
 */
@Singleton
class InvioFoto @Inject constructor(private val modelli: ModelliFoto, private val budgets: RuntimeBudgetCoordinator) {

  suspend fun invia(piano: PianoFoto, foto: FotoDaInviare): FotoModificata {
    if (!piano.usa()) throw RifiutoFoto(AiAssistError.Failed).errore()
    return withContext(Dispatchers.IO) { unaVolta(piano, foto) }
  }

  private suspend fun unaVolta(piano: PianoFoto, foto: FotoDaInviare): FotoModificata {
    val scelta = piano.scelta
    val profilo = ProfiliFotoR38.di(scelta.servizio, scelta.modello)
    val conByte = foto.maschera != null
    if (foto.conSelezione != piano.conSelezione || (conByte && !foto.conSelezione) || (profilo.mascheraNativa && foto.conSelezione && !conByte)) {
      throw RifiutoFoto(AiAssistError.FileUnsupported, AiAssistImageEdit.ReasonMask).errore()
    }
    var no: RifiutoFoto? = null
    val invio = PhotoDispatch(
      receiptKey = piano.chiave, provider = scelta.servizio, model = scelta.modello, consentRevision = piano.revisioneConsenso,
      veto = { modelli.veto(piano)?.also { no = it }?.let { VETO } },
      usage = { saldo, durata -> consumo(piano, saldo, durata) },
      onUnsettled = modelli::contoAperto,
    )
    try {
      val editor = modelli.editor(piano)
      // La selezione l'engine la manda solo al modello che la usa da se'.
      val richiesta = ImageEditRequest(scelta.modello, foto.bytes, foto.mime, foto.istruzione, foto.maschera, profilo.misura)
      val esito = budgets.photo(invio) { editor.editImage(richiesta) }
      return FotoModificata(esito.bytes, esito.mime, esito.text, scelta)
    } catch (e: Exception) {
      // Chi ha annullato riceve il suo annullamento, anche se sotto e' diventato un altro errore.
      currentCoroutineContext().ensureActive()
      throw e as? AiAssistException ?: rifiuto(e, no, scelta).errore()
    }
  }

  /** L'errore per le app. Chi chiama e' ancora vivo: anche una `CancellationException` qui e' un errore come gli altri. */
  private suspend fun rifiuto(e: Exception, veto: RifiutoFoto?, scelta: SceltaFoto): RifiutoFoto = when (e) {
    is ProviderAdmissionDenied -> when (e.reason) {
      VETO -> veto ?: ModelliFoto.CAMBIATO
      "CAP_EXCEEDED", "COOLDOWN" -> limite(scelta)
      RuntimeBudgetCoordinator.PHOTO_PROFILE_CAP -> ModelliFoto.LIMITI_GLOBALI
      RuntimeBudgetCoordinator.PHOTO_CLOSED -> RifiutoFoto(AiAssistError.Cancelled)
      "CONSENT_REVOKED" -> RifiutoFoto(AiAssistError.ConsentRequired)
      "selection_changed" -> ModelliFoto.CAMBIATO
      AiAssistError.ImageFreeOnly, AiAssistError.ImageNoModel, AiAssistError.NotReady -> RifiutoFoto(e.reason)
      else -> RifiutoFoto(AiAssistError.Failed)
    }
    is TimeoutCancellationException, is AiError.Timeout -> RifiutoFoto(AiAssistError.Timeout)
    is AiError.Unauthorized -> ModelliFoto.NON_PRONTO
    is AiError.RateLimited -> limite(scelta)
    is AiError.BadRequest -> RifiutoFoto(if (e.reason == BadReason.BLOCKED) AiAssistError.ImageRefused else AiAssistError.Failed)
    is AiError.Parse -> RifiutoFoto(AiAssistError.ImageNoResult)
    else -> RifiutoFoto(AiAssistError.Failed)
  }

  private suspend fun limite(scelta: SceltaFoto) = RifiutoFoto(AiAssistError.LimitReached,
    attesaMillis = try { budgets.photoWait(scelta.servizio, scelta.modello) } catch (e: CancellationException) { throw e } catch (_: Exception) { null })

  /**
   * La riga dei consumi di un invio partito, o forse partito. **Mai uno zero che non sia provato**: se lo dice il servizio non
   * basta, perche' con la chiave propria di un fornitore l'addebito arriva da un'altra parte. Zero solo se il modello e' gratuito.
   */
  private fun consumo(piano: PianoFoto, saldo: ProviderSettlement, durata: Long): UsageEventEntity {
    val scelta = piano.scelta
    val token = saldo.photoTokens()
    val dichiarato = saldo.usage?.costUsd?.takeIf { it > 0 && it <= COSTO_CREDIBILE }
    val dubbio = saldo.certainty != ProviderDispatchCertainty.RESPONSE_RECEIVED || saldo.outcome == ProviderAttemptOutcome.CANCELLED
    val stima = if (saldo.outcome != ProviderAttemptOutcome.SUCCESS) null
      else CostTable.estimatePhoto(scelta.servizio, scelta.modello, ProfiliFotoR38.di(scelta.servizio, scelta.modello).misura, token)
    val (costo, origine) = when {
      dichiarato != null -> dichiarato to OrigineCosto.DICHIARATO
      scelta.costo == AiAssistImageEdit.CostFree -> 0.0 to OrigineCosto.GRATUITO
      dubbio -> null to OrigineCosto.INCERTO
      stima != null -> stima to OrigineCosto.STIMATO
      else -> null to OrigineCosto.IGNOTO
    }
    return UsageEventEntity(
      atMillis = System.currentTimeMillis(),
      provider = scelta.servizio.id,
      model = scelta.modello,
      kind = RicevuteFoto.CONSUMO,
      promptTokens = token?.promptTokens,
      completionTokens = token?.completionTokens,
      costUsd = costo,
      durationMillis = durata,
      conversationId = null,
      error = categoria(saldo),
      rateLimited = saldo.httpStatus == 429 || saldo.applicationStatus == 429,
      remainingRequests = saldo.rateLimit.remainingRequests,
      remainingTokens = saldo.rateLimit.remainingTokens,
      callerApp = piano.app,
      costSource = origine,
    )
  }

  /** Che genere di errore, con le parole degli altri consumi e mai quelle del servizio. */
  private fun categoria(saldo: ProviderSettlement): String? {
    val codice = saldo.applicationStatus ?: saldo.httpStatus ?: 0
    return when {
      saldo.outcome == ProviderAttemptOutcome.SUCCESS -> null
      codice == 429 -> "limite di richieste"
      codice == 401 || codice == 403 -> "chiave rifiutata"
      codice >= 500 -> "errore del servizio ($codice)"
      codice >= 400 -> "richiesta rifiutata ($codice)"
      saldo.outcome == ProviderAttemptOutcome.CANCELLED -> RicevuteFoto.INTERROTTA
      saldo.certainty == ProviderDispatchCertainty.RESPONSE_RECEIVED -> "risposta senza foto"
      else -> "rete"
    }
  }

  private companion object {
    const val VETO = "PHOTO_VETO"

    /** In dollari: nessuna foto costa cosi' tanto. Un numero piu' grande e' un errore del servizio, non un addebito. */
    const val COSTO_CREDIBILE = 100.0
  }
}
