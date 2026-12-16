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
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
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

  // R38 utilizza gli stessi oggetti per conteggio e risultato. I pezzi liquidati
  // sono immutabili. Conserviamo al massimo due milioni di caratteri di testo
  // semplice fra letture di stato, mai segmenti o parole, e solo fino al rilascio.
  private class Snapshot(val createdAt: Long, val chunks: List<AiAssistTranscriptionChunk>)
  private val recent = object : android.util.LruCache<Pair<String, String>, Snapshot>(2 * 1024 * 1024) {
    override fun sizeOf(key: Pair<String, String>, value: Snapshot) =
      value.chunks.sumOf { 128 + (it.text?.length ?: 0) }
  }

  /** Usare le liste sotto il monitor dei lavori. Le pagine sono immutabili fino al
   * rilascio, che le cancella anche per chi ha conservato una vecchia riga. */
  private class DeferredList<T>(override val size: Int, load: () -> List<T>) : AbstractList<T>() {
    private val values by lazy(load)
    override fun get(index: Int) = values[index]
  }

  private fun read(dao: TranscribeJobDao, row: TranscribeJobEntity): AiAssistTranscribeJob {
    val header = TranscribeJobCodec.decode(row.body)
    if (row.chunksDone == 0 && row.segmentCount == 0) return header
    fun pages(texts: Boolean): Map<Int, ByteArray> =
      dao.pages(row.packageName, row.jobId, row.createdAt, texts)
        .filter { row.chunksDone == 0 || it.piece < row.chunksDone }
        .groupBy { it.piece }.mapValues { (_, blocks) ->
          val bytes = ByteArrayOutputStream()
          blocks.forEachIndexed { index, block ->
            check(block.page == if (texts) index - blocks.size else index)
            bytes.write(block.payload)
          }
          bytes.toByteArray()
        }

    val content by lazy {
      // Le pagine del giro 1 portavano anche il pezzo. Restano leggibili anche
      // se il lavoro è ripreso con il formato nuovo a metà trascrizione.
      val legacy = mutableListOf<AiAssistTranscriptionChunk>()
      val segments = mutableListOf<AiAssistTimedSegment>()
      pages(false).values.forEach { TranscribeJobCodec.decodePiece(it, legacy, segments) }
      check(segments.size == row.segmentCount)
      legacy to segments
    }
    // R38 conta gli stati iterando sui pezzi e richiede il testo anche per un
    // pezzo «done». Non serve interpretare i segmenti né le singole parole.
    return header.copy(chunks = DeferredList(row.chunksDone) {
      val cached = recent.get(header.key)
      if (cached != null && cached.createdAt == row.createdAt && cached.chunks.size == row.chunksDone) {
        cached.chunks
      } else {
        val texts = pages(true)
        List(row.chunksDone) { index ->
          val bytes = texts[index]
          if (bytes == null) content.first[index]
          else header.chunks[index].copy(text = TranscribeJobCodec.decodeText(bytes))
        }.also { recent.put(header.key, Snapshot(row.createdAt, it)) }
      }
    }, segments = DeferredList(row.segmentCount) { content.second })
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
      recent.remove(job.key)
      dao.clearPieces(job.packageName, job.jobId)
      return
    }
    val start = old?.chunksDone ?: 0
    val firstSegment = old?.segmentCount ?: 0
    check(job.chunks.size >= start && job.segments.size >= firstSegment)
    if (start == job.chunks.size && firstSegment == job.segments.size) return
    val segments = job.segments.subList(firstSegment, job.segments.size).groupBy { it.chunk }
    fun write(piece: Int, bytes: ByteArray, texts: Boolean) {
      val first = if (texts) -((bytes.size - 1) / PAGE_BYTES + 1) else 0
      dao.append((bytes.indices step PAGE_BYTES).map { offset ->
        TranscribePieceEntity(job.packageName, job.jobId, job.createdAt, piece, first + offset / PAGE_BYTES,
          bytes.copyOfRange(offset, minOf(bytes.size, offset + PAGE_BYTES)))
      })
    }
    for (piece in start until job.chunks.size) {
      write(piece, TranscribeJobCodec.encodeText(job.chunks[piece].text), texts = true)
    }
    for ((piece, values) in segments) {
      write(piece, TranscribeJobCodec.encodePiece(null, values), texts = false)
    }
  }

  // Solo durante confirmPrice sotto lo stesso monitor usato dal ponte. Si scrive il sì
  // nella transazione di wake, esclusivamente se la decisione è stata accettata.
  private var remembering: AiAssistTranscribeJob? = null
  internal fun rememberOnConfirmation(shown: AiAssistTranscribeJob, confirm: () -> Unit) = synchronized(this) {
    check(remembering == null)
    remembering = shown
    try { confirm() } finally { remembering = null }
  }

  private fun saveApproval(d: PampaiDatabase, previous: AiAssistTranscribeJob?, next: AiAssistTranscribeJob) {
    val shown = remembering ?: return
    val quote = shown.control.quote ?: return
    if (previous == null || previous.key != shown.key || previous.createdAt != shown.createdAt ||
      previous.control.decisionId != shown.control.decisionId || previous.reason != "price_confirm" ||
      previous.confirmModels != shown.confirmModels || next.finished || next.reason != null ||
      next.control.decisionId != null || shown.confirmModels.isEmpty() || !next.approvedModels.containsAll(shown.confirmModels)) return
    val now = clock()
    check(now < previous.expiresAt && quote.estimatedMicros == null)
    d.modelApprovals().upsert(AssistModelApprovalEntity(shown.packageName, quote.service, quote.model, now,
      shown.control.consentRevision))
  }

  internal var billingTarget: (AiAssistTranscribeJob) -> BillingTarget? = { null }

  /** Solo uno zero esplicito esclude il rischio di addebito, anche dopo un riavvio. */
  internal fun uncertainPieceIsFree(job: AiAssistTranscribeJob): Boolean =
    database().transcribeSpend().lastUncertain(job.packageName, job.jobId, job.createdAt, job.chunks.size)
      ?.chargedMicros == 0L

  internal fun savedTarget(j: AiAssistTranscribeJob) =
    database().transcribeJobs().get(j.packageName, j.jobId)?.let { TranscribeJobCodec.billing(it.body) }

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
      saveApproval(d, previous, job)
      if (job.reason == "consent_revoked") d.modelApprovals().deleteFor(job.packageName)
      val now = clock()
      val extending = old != null && !job.finished && job.expiresAt > old.expiresAt
      val target = when {
        job.reason != "key_billing" -> null
        previous != null && previous.reason == job.reason && previous.control.decisionId == job.control.decisionId ->
          TranscribeJobCodec.billing(checkNotNull(old).body)
        else -> billingTarget(job)
      }
      dao.upsert(entity(job, now, target))
      if (extending && clock() >= old.expiresAt) {
        // Il pezzo e il saldo restano. Al riavvio il ponte produrrà il parziale scaduto.
        dao.upsert(entity(job.copy(expiresAt = old.expiresAt), now, target))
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
          val closed = if (row.outcome == RESERVED) row.copy(outcome = NOT_DISPATCHED, chargedMicros = 0)
          else row.uncertain(a)
          d.transcribeSpend().upsert(closed.copy(settledAtMillis = clock()))
        }
      }
      recent.remove(packageName to jobId)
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
      if (previous == null || a.dispatched || a.packageName != job.packageName || a.jobId != job.jobId ||
        job.finished || job.released || clock() >= previous.expiresAt ||
        previous.createdAt != job.createdAt || previous.finishedAt != null || previous.released ||
        previous.expiresAt != job.expiresAt || previous.chunksDone != job.chunks.size ||
        previous.spentMicros != job.receipt.spentMicros || a.index != previous.chunksDone ||
        previous.reason in setOf("price_confirm", "key_billing", "words_quota", "uncertain_spend") || previous.reason == "uri_lost") {
        outcome = AiAssistAdmission.Refused("not_ready")
        return@runInTransaction
      }
      if (existing != null || previous.attemptId != null) {
        if (existing?.outcome != RESERVED || previous.attemptId != a.attemptId ||
          previous.body != entity(job, clock()).body) outcome = AiAssistAdmission.Refused("busy")
        return@runInTransaction
      }
      val source = TranscribeJobCodec.decode(previous.body)
      if (!source.audioReleased || source.parts.getOrNull(a.index) != a.part ||
        job.parts != source.parts || source.control.consentRevision != job.control.consentRevision) {
        outcome = AiAssistAdmission.Refused("not_ready")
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
        val folderRows = rows.filter { it.folderKey == folder }
        val folderUsed = folderRows.sumOf(::committed)
        val cap = job.request?.budget?.maxMicros
        fun exceeds(limit: Long?, used: Long) = limit != null && (a.reservedMicros == 0L || a.reservedMicros > limit - used)
        // Se una spesa passata non ha neppure una tariffa per stimarla, il residuo non è dimostrabile.
        if (exceeds(appCap, appUsed) || exceeds(folderCap, folderUsed) || exceeds(cap, job.receipt.spentMicros) ||
          appCap != null && rows.any { it.unpriced() } || folderCap != null && folderRows.any { it.unpriced() }) {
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
      check(clock() < previous.expiresAt) { "termine superato durante la prenotazione" }
    }
    return outcome
  }

  /**
   * La spesa della trascrizione per l'app ([key] null) o per una sua cartella: i pezzi pagati (costo attestato o
   * stimato) e quelli incerti; le prenotazioni aperte no (le conta l'engine nel resto del lavoro). Il tetto e' quello di
   * `assist_transcribe_caps`.
   */
  fun budget(packageName: String, key: String?): AiAssistBudgetStatus {
    val d = database()
    val rows = d.transcribeSpend().forApp(packageName).filter { key == null || it.folderKey == key }
    val cap = d.transcribeCaps().get(packageName, key ?: "")?.capMicros
    return AiAssistBudgetStatus(rows.sumOf(::spent), cap, CURRENCY)
  }

  // Solo la tariffa fissata alla partenza prova la gratuità. Una prenotazione nulla
  // da sola può anche indicare un prezzo sconosciuto.
  private fun TranscribeSpendEntity.uncertain(attempt: AiAssistTranscribeAttempt) =
    copy(outcome = UNCERTAIN, chargedMicros = 0L.takeIf { attempt.service.isFree() })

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
        val known = proof != null || added != row.reservedMicros || before.service.isFree()
        row.copy(outcome = CHARGED, chargedMicros = added.takeIf { known },
          tariffSample = proof?.success == true)
      }
      SETTLED_MAYBE -> row.uncertain(before)
      // Un tentativo chiuso senza saldo: mai partito vale zero, partito resta incerto.
      else -> if (row.outcome == RESERVED && !before.dispatched) row.copy(outcome = NOT_DISPATCHED, chargedMicros = 0)
      else row.uncertain(before)
    }
    d.transcribeSpend().upsert(closed.copy(settledAtMillis = now))
  }

  private fun spendRow(job: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, outcome: String, now: Long) = TranscribeSpendEntity(
    attemptId = a.attemptId,
    packageName = job.packageName,
    folderKey = job.request?.budget?.key,
    jobCreatedAtMillis = job.createdAt,
    jobDurationMillis = job.durationMillis,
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

  private fun entity(job: AiAssistTranscribeJob, now: Long, billing: BillingTarget? = null) = TranscribeJobEntity(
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
    body = TranscribeJobCodec.encode(job.copy(
      chunks = job.chunks.map { it.copy(text = it.text?.let { "" }) }, segments = emptyList()), billing),
    segmentCount = job.segments.size,
    folderLabel = job.request?.budget?.label?.takeIf { job.request?.budget?.key != null && it.isNotBlank() },
    durationMillis = job.durationMillis,
  )

  internal companion object {
    private const val PAGE_BYTES = 128 * 1024
    const val CURRENCY = "USD"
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
