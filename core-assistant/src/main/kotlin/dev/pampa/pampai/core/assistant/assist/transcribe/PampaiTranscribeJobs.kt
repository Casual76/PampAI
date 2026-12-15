package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAdmission
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAtomicTranscribeJobs
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBudgetStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.TranscribeJobEntity
import dev.pampa.pampai.core.assistant.db.TranscribeSpendEntity
import dev.pampa.pampai.core.assistant.db.TranscribePieceEntity
import dev.pampa.pampai.core.assistant.db.TranscribeJobDao
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedSegment
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk
import java.io.ByteArrayOutputStream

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

  // Il ponte consegna a put la differenza di ricevuta, identica per una stima e un addebito.
  // C'è un solo invio alla volta. Senza la prova di quel preciso tentativo non si impara una tariffa.
  private data class Evidence(val attempt: String, val cost: Long, val success: Boolean)
  @Volatile private var evidence: Evidence? = null
  internal fun attest(id: String, cost: Long, success: Boolean) { evidence = Evidence(id, cost, success) }

  /** Stato subito, pagine immutabili solo quando serve il testo. Anche sweep e budget usano all(). */
  private class DeferredList<T>(override val size: Int, load: () -> List<T>) : AbstractList<T>() {
    private val values by lazy(load)
    override fun get(index: Int) = values[index]
  }

  private fun read(dao: TranscribeJobDao, row: TranscribeJobEntity): AiAssistTranscribeJob {
    val header = TranscribeJobCodec.decode(row.body)
    if (row.chunksDone == 0 && row.segmentCount == 0) return header
    val content by lazy {
      val chunks = mutableListOf<AiAssistTranscriptionChunk>()
      val segments = mutableListOf<AiAssistTimedSegment>()
      val pages = dao.pieces(row.packageName, row.jobId, row.createdAt)
      for ((piece, blocks) in pages.groupBy { it.piece }) {
        if (piece >= row.chunksDone && row.chunksDone != 0) break
        val bytes = ByteArrayOutputStream()
        blocks.forEachIndexed { index, block ->
          check(block.page == index)
          bytes.write(block.payload)
        }
        TranscribeJobCodec.decodePiece(bytes.toByteArray(), chunks, segments)
      }
      check(chunks.size == row.chunksDone && segments.size == row.segmentCount)
      chunks to segments
    }
    return header.copy(chunks = DeferredList(row.chunksDone) { content.first },
      segments = DeferredList(row.segmentCount) { content.second })
  }

  override fun all(): List<AiAssistTranscribeJob> {
    val dao = database().transcribeJobs()
    return dao.all().map { read(dao, it) }
  }

  override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
    val dao = database().transcribeJobs()
    return dao.get(packageName, jobId)?.let { read(dao, it) }
  }

  /** I pezzi già liquidati non cambiano. Un rilascio, invece, li toglie tutti nello stesso commit. */
  private fun append(dao: TranscribeJobDao, old: TranscribeJobEntity?, job: AiAssistTranscribeJob) {
    if (job.released) {
      dao.clearPieces(job.packageName, job.jobId)
      return
    }
    val start = old?.chunksDone ?: 0
    val firstSegment = old?.segmentCount ?: 0
    check(job.chunks.size >= start && job.segments.size >= firstSegment)
    if (start == job.chunks.size && firstSegment == job.segments.size) return
    val segments = job.segments.subList(firstSegment, job.segments.size).groupBy { it.chunk }
    for (piece in ((start until job.chunks.size).toSet() + segments.keys).sorted()) {
      val bytes = TranscribeJobCodec.encodePiece(job.chunks.getOrNull(piece), segments[piece].orEmpty())
      dao.append((bytes.indices step PAGE_BYTES).map { offset ->
        TranscribePieceEntity(job.packageName, job.jobId, job.createdAt, piece, offset / PAGE_BYTES,
          bytes.copyOfRange(offset, minOf(bytes.size, offset + PAGE_BYTES)))
      })
    }
  }

  /** Chiamato dopo il commit anche per i cambiamenti decisi da Notes. */
  internal var changed: (AiAssistTranscribeJob) -> Unit = {}

  override fun put(job: AiAssistTranscribeJob, settlement: String?) {
    val d = database()
    val dao = d.transcribeJobs()
    d.runInTransaction {
      val old = dao.get(job.packageName, job.jobId)
      val previous = old?.let { read(dao, it) }
      check(previous == null || previous.createdAt == job.createdAt &&
        (!previous.released || job.released) && (!previous.finished || job.finished))
      val before = previous?.attempt
      val a = job.attempt
      when {
        a != null -> {
          check(before != null && a.attemptId == before.attemptId && a.index == before.index &&
            a.service == before.service && (!before.dispatched || a.dispatched))
          val row = checkNotNull(d.transcribeSpend().get(a.attemptId))
          check(row.outcome == RESERVED || row.outcome == DISPATCHED)
          if (a.dispatched && !before.dispatched) {
            check(clock() < previous.expiresAt && !previous.finished)
            d.transcribeSpend().upsert(row.copy(outcome = DISPATCHED))
          }
        }
        before != null -> {
          check(settlement != null)
          settle(d, before, previous, job, settlement, clock())
        }
        settlement != null -> {
          // Una conferma persa dopo il commit non riapre il conto.
          check(previous == job)
          return@runInTransaction
        }
      }
      append(dao, old, job)
      if (job.reason == "consent_revoked") d.modelApprovals().deleteFor(job.packageName)
      val now = clock()
      val extending = old != null && !job.finished && job.expiresAt > old.expiresAt
      dao.upsert(entity(job, now))
      if (extending && old != null && clock() >= old.expiresAt) {
        // Il pezzo e il saldo restano. Al riavvio il ponte produrrà il parziale scaduto.
        dao.upsert(entity(job.copy(expiresAt = old.expiresAt), now))
      }
    }
    runCatching { changed(job) }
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
      d.transcribeJobs().clearPieces(packageName, jobId)
      d.transcribeJobs().delete(packageName, jobId)
    }
  }

  override fun reserve(job: AiAssistTranscribeJob): AiAssistAdmission {
    val a = requireNotNull(job.attempt) { "prenotazione senza tentativo" }
    val d = database()
    var outcome: AiAssistAdmission = AiAssistAdmission.Committed
    d.runInTransaction {
      val previous = d.transcribeJobs().get(job.packageName, job.jobId)
      val existing = d.transcribeSpend().get(a.attemptId)
      if (a.dispatched || a.packageName != job.packageName || a.jobId != job.jobId ||
        job.finished || job.released || clock() >= (previous?.expiresAt ?: job.expiresAt) ||
        previous != null && (previous.createdAt != job.createdAt || previous.finishedAt != null ||
          previous.released || previous.expiresAt != job.expiresAt || previous.chunksDone != job.chunks.size)) {
        outcome = AiAssistAdmission.Refused("not_ready")
        return@runInTransaction
      }
      if (existing != null || previous?.attemptId != null) {
        if (existing?.outcome != RESERVED || previous?.attemptId != a.attemptId ||
          previous.body != entity(job, clock()).body) outcome = AiAssistAdmission.Refused("busy")
        return@runInTransaction
      }
      val paid = !a.service.isFree()
      if (paid && d.transcribeJobs().unresolved(job.packageName, job.jobId)) {
        outcome = AiAssistAdmission.Refused("charge_unresolved")
        return@runInTransaction
      }
      if (paid || a.reservedMicros > 0) {
        val rows = d.transcribeSpend().forApp(job.packageName)
        val folder = job.request?.budget?.key
        val appCap = d.transcribeCaps().get(job.packageName, "")?.capMicros
        val folderCap = folder?.let { d.transcribeCaps().get(job.packageName, it)?.capMicros }
        val appUsed = rows.sumOf(::committed)
        val folderUsed = rows.filter { it.folderKey == folder }.sumOf(::committed)
        val cap = job.request?.budget?.maxMicros
        fun exceeds(limit: Long?, used: Long) = limit != null && (a.reservedMicros == 0L || a.reservedMicros > limit - used)
        if (exceeds(appCap, appUsed) || exceeds(folderCap, folderUsed) || exceeds(cap, job.receipt.spentMicros)) {
          outcome = AiAssistAdmission.Refused("budget")
          return@runInTransaction
        }
      }
      val now = clock()
      if (now >= job.expiresAt) {
        outcome = AiAssistAdmission.Refused("not_ready")
        return@runInTransaction
      }
      d.transcribeSpend().upsert(spendRow(job, a, RESERVED, now))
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
      SETTLED_RESPONSE -> {
        val proof = evidence?.takeIf { it.attempt == before.attemptId && it.cost == added }
        // Un importo diverso dalla riserva non può essere la stima del ponte.
        val known = proof != null || added != row.reservedMicros || before.service.isFree()
        row.copy(outcome = CHARGED, chargedMicros = added.takeIf { known },
          tariffSample = proof?.success ?: (added > 0 && added != row.reservedMicros && !job.finished))
      }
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
    body = TranscribeJobCodec.encode(job.copy(chunks = emptyList(), segments = emptyList())),
    segmentCount = job.segments.size,
  )

  internal companion object {
    private const val PAGE_BYTES = 128 * 1024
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
