package dev.pampa.pampai.core.assistant.assist.foto

import android.os.Looper
import android.util.Log
import androidx.room.withTransaction
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditLimits
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipts
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.ImageEditDao
import dev.pampa.pampai.core.assistant.db.ImageEditReceiptEntity
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.durable.BudgetAttempt
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.ObservedSettlement
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * F12.pampai.27a · Le ricevute durevoli della modifica delle foto (`assist_image_edit_receipts`, Room v18).
 *
 * La regola di [put], decisa nella revisione del brief:
 * - **`accepted`, `scheduled` ed `editing` lanciano** se la ricevuta e' gia' chiusa, se manca il passo prima o se l'app si
 *   sta revocando. Il ponte si ferma solo se il deposito lancia: se tacesse, andrebbe avanti fino alla spesa.
 * - **`done`, `failed` e `released` fuori ordine si ignorano**: la prima chiusura vince, anche un annullamento arrivato
 *   prima dell'accettazione. Un'eccezione sola (P-109 della R39): una modifica pagata chiusa per la consegna in ritardo, la
 *   caduta o l'indice non scritto torna `done` se il ponte ritrova la sua foto, e si puo' rilasciare.
 * - Una chiusura che vuol dire «scartata» (annullata, o senza piu' il consenso) sopra una `done` la rilascia: il ponte la
 *   scrive prima di togliere la copia, e se PampAI muore li' al riavvio la copia non deve tornare.
 * - Finche' un'app si sta revocando le sue ricevute si leggono gia' rilasciate, e quelle che si chiudono lo restano: nessuna
 *   copia si riconsegna, ne' se PampAI e' morta a meta' della revoca ne' quando la revoca e' finita.
 * - La spesa gia' segnata, il segno della partenza e la data non tornano mai indietro. Un errore vero di scrittura lancia.
 *
 * **Chiuso finche' non si sa.** Il ponte legge [all] per i limiti e tratta un errore come una lista vuota. Quindi, prima
 * della prima [riconcilia], dopo una lettura fallita e dopo un conto non scritto, nessuna ricevuta nuova avanza e nessuna
 * modifica parte, finche' una [riconcilia] non riesce. Ci riprova da sola ogni domanda sullo stato ([tornaInPari]).
 * Non basta: un'altra domanda puo' rimettere tutto in pari fra quella lettura persa e l'accettazione. Percio' i limiti al
 * minuto e al giorno si ricontano **mentre si scrive `accepted`**, nella stessa transazione (P-129).
 */
@Singleton
class RicevuteFoto internal constructor(
  private val db: () -> PampaiDatabase,
  private val datiPronti: () -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : AiAssistImageEditReceipts {

  @Inject constructor(database: dagger.Lazy<PampaiDatabase>, startup: DataStartup) : this(database::get, { startup.usable })

  /** Quante volte i conti sono diventati incerti, e a quale di queste e' arrivata l'ultima [riconcilia] riuscita. */
  private val incertezze = AtomicInteger(1)
  @Volatile private var risolta = 0
  private val turno = Mutex()

  /** Vero quando le ricevute sono lette e in pari coi conti: solo allora si ammette e si invia. */
  val inPari: Boolean get() = risolta == incertezze.get() && datiPronti()

  /** Un conto e' rimasto aperto: da adesso non si ammette niente finche' una [riconcilia] non lo chiude. */
  internal fun daRivedere() { incertezze.incrementAndGet() }

  /** Come [inPari], ma se non lo e' e i dati ci sono prova prima a [riconcilia]re. Se non riesce resta chiuso. */
  internal suspend fun tornaInPari(riconcilia: suspend () -> Unit): Boolean {
    if (!inPari && datiPronti()) turno.withLock {
      if (!inPari) try { riconcilia() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
    return inPari
  }

  override fun get(key: String): AiAssistImageEditReceipt? = sulDisco {
    val dao = db().imageEdits()
    dao.receipt(key)?.let { it.ricevuta(inRevoca = dao.policy(it.packageName)?.revoking == true) }
  }

  override fun all(): List<AiAssistImageEditReceipt> = try {
    sulDisco {
      val dao = db().imageEdits()
      val inRevoca = dao.revoking().toSet()
      dao.receipts().map { it.ricevuta(it.packageName in inRevoca) }
    }
  } catch (e: Exception) {
    daRivedere()
    throw e
  }

  override fun removeBefore(millis: Long) = sulDisco { db().imageEdits().deleteConcludedBefore(millis) }

  override fun put(receipt: AiAssistImageEditReceipt) = sulDisco {
    require(receipt.key.isNotBlank() && receipt.packageName.isNotBlank() && receipt.opId.isNotBlank()) { "ricevuta senza chiave" }
    val d = db()
    d.runInTransaction {
      val dao = d.imageEdits()
      val old = dao.receipt(receipt.key)
      check(old == null || (old.packageName == receipt.packageName && old.opId == receipt.opId)) { "ricevuta di un'altra modifica" }
      val viva = old != null && old.state !in CHIUSE
      val revoca = dao.policy(receipt.packageName)?.revoking == true
      // Il rilascio riguarda solo una modifica finita.
      if (receipt.released && !receipt.finished) return@runInTransaction
      val rilasciata = receipt.released || revoca
      when (receipt.state) {
        AiAssistImageEdit.StateAccepted -> {
          // Sopra una che c'e' gia' lancia l'inserimento.
          avanti(receipt.accepted && !revoca)
          check(dao.haPosto(receipt)) { "limite delle modifiche raggiunto" }
          dao.insert(receipt.riga())
        }
        AiAssistImageEdit.StateScheduled -> {
          avanti(viva && old?.state == AiAssistImageEdit.StateAccepted && !revoca)
          dao.update(old!!.con(receipt))
        }
        // Dopo la risposta il ponte riscrive `editing` con la misura della foto: servono a riconsegnarla dopo una caduta. Un
        // lavoratore rilanciato le misure non le ha, e si ferma sotto.
        AiAssistImageEdit.StateEditing -> if (old?.state == AiAssistImageEdit.StateEditing && receipt.mime != null && !revoca) {
          dao.update(old.con(receipt))
        } else {
          avanti(viva && old?.state == AiAssistImageEdit.StateScheduled && !revoca)
          dao.update(old!!.con(receipt).copy(spent = true))
        }
        AiAssistImageEdit.StateDone -> when {
          // Pagata ma arrivata durante una revoca: si chiude e si ricorda la spesa, e non si consegna piu'.
          viva && old?.state == AiAssistImageEdit.StateEditing -> dao.update(old.con(receipt).copy(released = rilasciata))
          old?.state == AiAssistImageEdit.StateDone && receipt.released && !old.released -> dao.update(old.copy(released = true))
          old?.recuperabile() == true -> dao.update(old.con(receipt).copy(released = rilasciata))
        }
        AiAssistImageEdit.StateFailed -> when {
          // L'annullamento prima dell'accettazione: la stessa richiesta, se arriva dopo, si rifiuta.
          old == null -> if (!receipt.accepted) dao.insert(receipt.riga())
          viva -> dao.update(old.con(receipt).copy(released = rilasciata))
          old.state == AiAssistImageEdit.StateDone && receipt.scartata() -> dao.update(old.copy(released = true))
          old.recuperabile() && receipt.scartata() ->
            dao.update(old.copy(released = true, outcome = receipt.outcome, reason = receipt.reason, retryAfterMillis = null))
        }
        else -> throw IllegalArgumentException("stato della ricevuta sconosciuto")
      }
    }
  }

  /**
   * C'e' ancora posto nei limiti dell'app? Le finestre e le ricevute sono quelle che conta il ponte, dall'ora della richiesta.
   * Quando con la R40 (P-123) il ponte smettera' di contare nel giorno quelle fermate da noi, va cambiato anche qui.
   */
  private fun ImageEditDao.haPosto(nuova: AiAssistImageEditReceipt): Boolean {
    val app = nuova.packageName
    return acceptedAfter(app, nuova.atMillis - MINUTO) < LIMITI.perMinute &&
      acceptedAfter(app, nuova.atMillis - GIORNO) < (policy(app)?.perDay ?: RegoleFoto.PER_GIORNO)
  }

  private fun avanti(permesso: Boolean) {
    check(inPari) { "ricevute delle foto non riconciliate" }
    check(permesso) { "passo della ricevuta non permesso" }
  }

  /**
   * Mette in pari i conti rimasti aperti da un processo morto, **prima** che l'ospite nasca (il ponte, quando nasce, pota
   * e chiude le ricevute). Non ricrea mai un lavoro e non ne invia nessuno. Per ogni prenotazione senza saldo:
   * - senza il segno della partenza: si libera a zero, nessun consumo;
   * - col segno: si chiude una volta come «forse partita», con un consumo `incerto` senza costo (zero se la ricevuta la
   *   dice gratuita), nella stessa transazione;
   * - senza ricevuta (non dovrebbe succedere): vale come forse partita.
   *
   * [viva] riconosce le esecuzioni vive adesso, che non si toccano: si puo' rifare anche a processo avviato. Si chiede
   * **dopo** aver letto i conti aperti, altrimenti si chiuderebbe un invio appena nato. Se lancia, le ammissioni restano chiuse.
   */
  suspend fun riconcilia(ledger: BudgetLedger, viva: (executionId: String) -> Boolean) = withContext(io) {
    val incertezza = incertezze.incrementAndGet()
    val d = db()
    d.withTransaction {
      d.imageEdits().openAttempts().filterNot { viva(it.executionId) }.forEach { riga ->
        val ricevuta = d.imageEdits().receipt(riga.attemptId.removePrefix(PREFISSO))
        if (ricevuta != null && ricevuta.dispatchAtMillis == null) {
          ledger.releaseIfReserved(riga.attemptId, riga.executionId, MAI_PARTITA)
        } else {
          ledger.settle(riga.attemptId, ObservedSettlement(riga.attemptId, "MAY_HAVE_DISPATCHED", null, null, "INTERRUPTED"))
          d.usageEvents().insert(consumoIncerto(riga, ricevuta))
        }
      }
      // La lettura che il ponte fara' per i limiti deve riuscire adesso.
      d.imageEdits().receipts()
    }
    risolta = incertezza
  }

  private fun consumoIncerto(riga: BudgetAttempt, ricevuta: ImageEditReceiptEntity?): UsageEventEntity {
    val servizio = ProviderId.entries.firstOrNull { it.name == riga.provider }
    // Lo zero della ricevuta parla del modello scritto accanto: vale solo se e' quello partito davvero.
    val gratuita = ricevuta != null && ricevuta.cost == AiAssistImageEdit.CostFree && servizio != null &&
      ricevuta.service == servizio.label && ricevuta.model == riga.model
    return UsageEventEntity(
      atMillis = ricevuta?.dispatchAtMillis ?: riga.windowAt,
      provider = servizio?.id ?: riga.provider,
      model = riga.model,
      kind = CONSUMO,
      promptTokens = null,
      completionTokens = null,
      costUsd = if (gratuita) 0.0 else null,
      durationMillis = 0,
      conversationId = null,
      error = INTERROTTA,
      rateLimited = false,
      remainingRequests = null,
      remainingTokens = null,
      callerApp = ricevuta?.packageName,
      costSource = if (gratuita) OrigineCosto.GRATUITO else OrigineCosto.INCERTO,
    )
  }

  /** Il ponte puo' chiamare anche dal filo principale (una revoca dalle impostazioni): Room si usa sempre fuori. */
  internal fun <T> sulDisco(block: () -> T): T {
    check(datiPronti()) { "dati di PampAI non pronti" }
    return if (Looper.myLooper() == Looper.getMainLooper()) runBlocking(io) { block() } else block()
  }

  companion object {
    /** L'id della prenotazione nel registro: `foto/<chiave della ricevuta>`, sempre lo stesso per la stessa modifica. */
    const val PREFISSO = "foto/"
    const val CONSUMO = "IMAGE_EDIT"
    internal const val INTERROTTA = "interrotta"
    private const val MAI_PARTITA = "RECOVERED_NOT_DISPATCHED"
    private const val MINUTO = 60_000L
    private const val GIORNO = 86_400_000L
    private val CHIUSE = setOf(AiAssistImageEdit.StateDone, AiAssistImageEdit.StateFailed)

    /** I limiti del ponte: gli stessi per l'ospite ([OspiteFoto]) e per chi scrive `accepted`. */
    internal val LIMITI = AiAssistImageEditLimits()

    /** Le chiusure che vogliono dire: l'app non la vuole piu', o non puo' piu' averla. Una scadenza o una caduta non lo dicono. */
    internal val SCARTI = setOf(AiAssistError.Cancelled, AiAssistError.NotAuthorized, AiAssistError.ConsentRequired, AiAssistError.ResultGone)

    fun idTentativo(chiaveRicevuta: String): String = PREFISSO + chiaveRicevuta
  }
}

/**
 * La riconciliazione a ogni avvio dei dati (PA-22): finisce prima che l'ospite delle altre app possa nascere. Se non
 * riesce l'app si apre lo stesso e restano ferme solo le foto, finche' una domanda sullo stato non ci riprova.
 */
class RiconciliazioneFoto @Inject constructor(
  private val ricevute: Provider<RicevuteFoto>,
  private val budgets: Provider<RuntimeBudgetCoordinator>,
) : DataStartupStep {
  override val key = "image_edit_reconcile"
  override val order = 40
  override val once = false

  override suspend fun run() {
    try {
      budgets.get().reconcilePhotos(ricevute.get())
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("FotoPerLeApp", "conti delle foto non riconciliati: ${e.javaClass.simpleName}")
    }
  }
}

private fun AiAssistImageEditReceipt.scartata() = released || outcome in RicevuteFoto.SCARTI

/** Pagata e chiusa prima di sapere dov'e' finita la foto: il ponte puo' ancora ritrovarla nell'indice (P-109). */
private fun ImageEditReceiptEntity.recuperabile() = state == AiAssistImageEdit.StateFailed && accepted && spent && !released &&
  (outcome == AiAssistError.Interrupted || reason == AiAssistImageEdit.ReasonDeliveryTimeout ||
    (outcome == AiAssistError.NoSpace && resultId != null))

private fun ImageEditReceiptEntity.ricevuta(inRevoca: Boolean) = AiAssistImageEditReceipt(
  key = key, packageName = packageName, opId = opId, atMillis = atMillis, state = state, accepted = accepted, spent = spent,
  outcome = outcome, reason = reason, retryAfterMillis = retryAfterMillis, resultId = resultId, expiresAtMillis = expiresAtMillis,
  service = service, model = model, cost = cost, mask = mask, recompressed = recompressed, mime = mime, width = width,
  height = height, sourceKey = sourceKey, released = released || inRevoca,
)

private fun AiAssistImageEditReceipt.riga() = ImageEditReceiptEntity(
  key = key, packageName = packageName, opId = opId, atMillis = atMillis, state = state, accepted = accepted, spent = spent,
  outcome = outcome, reason = reason, retryAfterMillis = retryAfterMillis, resultId = resultId, expiresAtMillis = expiresAtMillis,
  service = service, model = model, cost = cost, mask = mask, recompressed = recompressed, mime = mime, width = width,
  height = height, sourceKey = sourceKey, released = released,
)

/** Il passo dopo: restano la data, la spesa gia' segnata e il segno della partenza; un campo assente non cancella quello scritto. */
private fun ImageEditReceiptEntity.con(nuova: AiAssistImageEditReceipt) = copy(
  state = nuova.state, spent = spent || nuova.spent, outcome = nuova.outcome, reason = nuova.reason,
  retryAfterMillis = nuova.retryAfterMillis, resultId = nuova.resultId ?: resultId,
  expiresAtMillis = nuova.expiresAtMillis ?: expiresAtMillis, service = nuova.service ?: service, model = nuova.model ?: model,
  cost = nuova.cost ?: cost, mask = nuova.mask ?: mask, recompressed = recompressed || nuova.recompressed, mime = nuova.mime ?: mime,
  width = nuova.width ?: width, height = nuova.height ?: height, sourceKey = sourceKey ?: nuova.sourceKey,
)
