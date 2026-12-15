package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAdmission
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAtomicTranscribeJobs
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBudgetStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.TranscribeJobEntity
import dev.pampa.pampai.core.assistant.db.TranscribeSpendEntity

/**
 * F12.pampai.5a · I lavori di trascrizione sopra Room (`AiAssistAtomicTranscribeJobs`, P-36a) e il **registro delle spese**
 * per app, cartella e lavoro (`assist_transcribe_spend`).
 *
 * - [reserve]: la riga del lavoro e la prenotazione del tentativo in **una** transazione. Prima di scrivere ricontrolla i
 *   tetti (app e cartella) e la spesa incerta della stessa app: un [AiAssistAdmission.Refused] non ha scritto niente.
 * - [put]: la riga e il saldo del tentativo precedente in una transazione. `NOT_DISPATCHED` chiude a zero,
 *   `RESPONSE_RECEIVED` col costo che la ricevuta ha aggiunto, `MAY_HAVE_DISPATCHED` come **incerto** (conta come speso e
 *   ferma i lavori a pagamento dell'app finche' l'utente non decide). Il marcatore `dispatched` segna la partenza.
 * - Un errore di Room si rilancia: l'engine non invia e rilegge prima di riprendere.
 *
 * I DAO sono bloccanti: mai dal filo principale. Prima che i dati siano usabili (PA-22) ogni lettura fallisce chiusa.
 */
class PampaiTranscribeJobs(
  private val db: () -> PampaiDatabase,
  private val usable: () -> Boolean = { true },
  private val clock: () -> Long = System::currentTimeMillis,
) : AiAssistAtomicTranscribeJobs {

  private fun database(): PampaiDatabase {
    check(usable()) { "dati di PampAI non pronti" }
    return db()
  }

  override fun all(): List<AiAssistTranscribeJob> = database().transcribeJobs().all().map { TranscribeJobCodec.decode(it.body) }

  override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? =
    database().transcribeJobs().get(packageName, jobId)?.let { TranscribeJobCodec.decode(it.body) }

  override fun put(job: AiAssistTranscribeJob, settlement: String?) {
    val d = database()
    d.runInTransaction {
      val previous = d.transcribeJobs().get(job.packageName, job.jobId)?.let { TranscribeJobCodec.decode(it.body) }
      val before = previous?.attempt
      val now = clock()
      if (before != null && before.attemptId != job.attempt?.attemptId) {
        settle(d, before, previous, job, settlement, now)
      }
      job.attempt?.let { a ->
        val row = d.transcribeSpend().get(a.attemptId)
        when {
          row == null -> d.transcribeSpend().upsert(spendRow(job, a, if (a.dispatched) DISPATCHED else RESERVED, now))
          a.dispatched && row.outcome == RESERVED -> d.transcribeSpend().upsert(row.copy(outcome = DISPATCHED))
        }
      }
      d.transcribeJobs().upsert(entity(job, now))
    }
  }

  override fun remove(packageName: String, jobId: String) {
    val d = database()
    d.runInTransaction {
      val previous = d.transcribeJobs().get(packageName, jobId)?.let { TranscribeJobCodec.decode(it.body) }
      previous?.attempt?.let { a ->
        // Un tentativo rimasto aperto senza saldo: mai partito vale zero, partito resta incerto (conta come speso).
        d.transcribeSpend().get(a.attemptId)?.takeIf { it.outcome == RESERVED || it.outcome == DISPATCHED }?.let { row ->
          d.transcribeSpend().upsert(row.copy(outcome = if (row.outcome == RESERVED) NOT_DISPATCHED else UNCERTAIN, chargedMicros = if (row.outcome == RESERVED) 0 else null, settledAtMillis = clock()))
        }
      }
      d.transcribeJobs().delete(packageName, jobId)
    }
  }

  override fun reserve(job: AiAssistTranscribeJob): AiAssistAdmission {
    val a = requireNotNull(job.attempt) { "prenotazione senza tentativo" }
    val d = database()
    var outcome: AiAssistAdmission = AiAssistAdmission.Committed
    d.runInTransaction {
      val paid = a.reservedMicros > 0 || a.service.cost != FREE
      if (paid && d.transcribeJobs().all().any { it.packageName == job.packageName && it.reason == UNCERTAIN_SPEND && it.jobId != job.jobId }) {
        outcome = AiAssistAdmission.Refused("charge_unresolved")
        return@runInTransaction
      }
      if (a.reservedMicros > 0) {
        val rows = d.transcribeSpend().forApp(job.packageName).filter { it.attemptId != a.attemptId }
        val folder = job.request?.budget?.key
        val appCap = d.transcribeCaps().get(job.packageName, "")?.capMicros
        val folderCap = folder?.let { d.transcribeCaps().get(job.packageName, it)?.capMicros }
        val appUsed = rows.sumOf(::committed)
        val folderUsed = rows.filter { it.folderKey == folder }.sumOf(::committed)
        if ((appCap != null && appUsed + a.reservedMicros > appCap) || (folderCap != null && folderUsed + a.reservedMicros > folderCap)) {
          outcome = AiAssistAdmission.Refused("budget")
          return@runInTransaction
        }
      }
      val now = clock()
      d.transcribeSpend().upsert(spendRow(job, a, if (a.dispatched) DISPATCHED else RESERVED, now))
      d.transcribeJobs().upsert(entity(job, now))
    }
    return outcome
  }

  /**
   * La spesa della trascrizione per l'app ([key] null) o per una sua cartella: i pezzi pagati (costo attestato o
   * stimato) e quelli incerti; le prenotazioni aperte no (le conta l'engine nel resto del lavoro). Il tetto e' quello di
   * `assist_transcribe_caps` (le pagine per sceglierlo arrivano con F12.pampai.5b).
   */
  fun budget(packageName: String, key: String?): AiAssistBudgetStatus {
    val d = database()
    val rows = d.transcribeSpend().forApp(packageName).filter { key == null || it.folderKey == key }
    val cap = d.transcribeCaps().get(packageName, key ?: "")?.capMicros
    return AiAssistBudgetStatus(rows.sumOf(::spent), cap, CURRENCY)
  }

  private fun settle(
    d: PampaiDatabase,
    before: AiAssistTranscribeAttempt,
    previous: AiAssistTranscribeJob,
    job: AiAssistTranscribeJob,
    settlement: String?,
    now: Long,
  ) {
    val row = d.transcribeSpend().get(before.attemptId) ?: spendRow(previous, before, RESERVED, now)
    if (row.outcome != RESERVED && row.outcome != DISPATCHED) return
    val added = (job.receipt.spentMicros - previous.receipt.spentMicros).coerceAtLeast(0)
    val closed = when (settlement) {
      SETTLED_NOT_DISPATCHED -> row.copy(outcome = NOT_DISPATCHED, chargedMicros = 0)
      SETTLED_RESPONSE -> row.copy(outcome = CHARGED, chargedMicros = added)
      SETTLED_MAYBE -> row.copy(outcome = UNCERTAIN, chargedMicros = null)
      // Un tentativo chiuso senza saldo: mai partito vale zero, partito resta incerto.
      else -> if (row.outcome == RESERVED && !before.dispatched) row.copy(outcome = NOT_DISPATCHED, chargedMicros = 0)
      else row.copy(outcome = UNCERTAIN, chargedMicros = null)
    }
    d.transcribeSpend().upsert(closed.copy(settledAtMillis = now))
  }

  private fun spendRow(job: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, outcome: String, now: Long) = TranscribeSpendEntity(
    attemptId = a.attemptId,
    packageName = job.packageName,
    folderKey = job.request?.budget?.key,
    jobId = job.jobId,
    service = a.service.service,
    model = a.service.model,
    keyRevision = a.service.keyRevision,
    pieceIndex = a.index,
    durationMillis = a.part.endMillis - a.part.startMillis,
    reservedMicros = a.reservedMicros,
    chargedMicros = null,
    currency = job.receipt.currency,
    outcome = outcome,
    createdAtMillis = now,
  )

  private fun entity(job: AiAssistTranscribeJob, now: Long) = TranscribeJobEntity(
    packageName = job.packageName,
    jobId = job.jobId,
    createdAt = job.createdAt,
    state = job.state,
    reason = job.reason,
    folderKey = job.request?.budget?.key,
    chunksDone = job.chunks.size,
    chunksTotal = job.parts.size,
    spentMicros = job.receipt.spentMicros,
    reservedMicros = job.receipt.reservedMicros,
    uncertainMicros = job.receipt.uncertainMicros,
    currency = job.receipt.currency,
    expiresAt = job.expiresAt,
    finishedAt = job.finishedAt,
    attemptId = job.attempt?.attemptId,
    dispatched = job.attempt?.dispatched == true,
    partialAt = job.partialAt,
    resultId = job.resultId,
    released = job.released,
    updatedAtMillis = now,
    body = TranscribeJobCodec.encode(job),
  )

  internal companion object {
    const val CURRENCY = "USD"
    const val FREE = "free"
    const val UNCERTAIN_SPEND = "uncertain_spend"
    const val RESERVED = "reserved"
    const val DISPATCHED = "dispatched"
    const val CHARGED = "charged"
    const val NOT_DISPATCHED = "not_dispatched"
    const val UNCERTAIN = "uncertain"
    const val SETTLED_NOT_DISPATCHED = "NOT_DISPATCHED"
    const val SETTLED_RESPONSE = "RESPONSE_RECEIVED"
    const val SETTLED_MAYBE = "MAY_HAVE_DISPATCHED"

    /** Quanto conta per il tetto adesso: il costo attestato, l'incerto e le prenotazioni aperte. */
    fun committed(row: TranscribeSpendEntity): Long = when (row.outcome) {
      CHARGED -> row.chargedMicros ?: row.reservedMicros
      NOT_DISPATCHED -> 0
      else -> row.reservedMicros
    }

    /** Quanto e' speso: il costo attestato e l'incerto, non le prenotazioni aperte. */
    fun spent(row: TranscribeSpendEntity): Long = when (row.outcome) {
      CHARGED -> row.chargedMicros ?: row.reservedMicros
      UNCERTAIN -> row.reservedMicros
      else -> 0
    }
  }
}
