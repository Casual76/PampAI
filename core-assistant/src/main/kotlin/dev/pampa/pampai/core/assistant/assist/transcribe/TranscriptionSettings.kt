package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.TranscribeCapEntity
import dev.pampa.pampai.core.assistant.db.TranscribeSpendEntity
import dev.pampa.pampai.core.assistant.db.TranscriptionHeader
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Callable
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class TranscriptionSpend(
  val spent: Long = 0, val reserved: Long = 0, val uncertain: Long = 0,
  val estimated: Boolean = false, val unknown: Boolean = false,
)

data class TranscriptionEntry(
  val start: Long, val duration: Long?, val spend: TranscriptionSpend, val reason: String?,
  val choice: ChoiceAddress? = null, val freePiece: Boolean = false,
)

data class TranscriptionFolder(
  val key: String?, val spend: TranscriptionSpend, val cap: Long?, val jobs: List<TranscriptionEntry>,
  val label: String,
) {
  override fun toString() = "TranscriptionFolder(jobs=${jobs.size})"
}

data class TranscriptionAccount(
  val pkg: String, val label: String, val spend: TranscriptionSpend, val cap: Long?, val folders: List<TranscriptionFolder>,
)

data class ModelApproval(
  val pkg: String, val service: String, val model: String, val since: Long, val monthly: TranscriptionSpend,
)

/** Solo per le decisioni in sospeso leggiamo la richiesta. Nessuna lettura delle pagine dei pezzi. */
class TranscriptionSettings internal constructor(
  private val database: () -> PampaiDatabase,
  private val parts: () -> TranscribeParts?,
  private val label: (String) -> String,
  private val clients: () -> Set<String> = { emptySet() },
) {
  @Inject constructor(db: dagger.Lazy<PampaiDatabase>, hosting: PampaiAssistHosting) :
    this(db::get, { hosting.transcriptionParts }, hosting::appLabel, {
      val host = hosting.host
      (host.policy.apps.keys + host.consents.known()).filterTo(mutableSetOf()) {
        host.policy.allows(it, AiAssistPolicy.ScopeTranscribe)
      }
    })

  fun totalSpend(): Flow<TranscriptionSpend> = flow {
    emitAll(database().transcribeSpend().totals().map {
      TranscriptionSpend(it.spent, it.reserved, it.uncertain, it.estimated, it.unknown)
    })
  }.flowOn(Dispatchers.IO)

  fun accounts(): Flow<List<TranscriptionAccount>> = flow {
    emitAll(database().invalidationTracker.createFlow(
      "assist_transcribe_jobs", "assist_transcribe_spend", "assist_transcribe_caps",
    ).map { read() })
  }.flowOn(Dispatchers.IO)

  suspend fun read(): List<TranscriptionAccount> = withContext(Dispatchers.IO) {
    val db = database()
    val packages = clients()
    val now = parts()?.clock?.invoke() ?: System.currentTimeMillis()
    val decisions = mutableMapOf<TranscriptionHeader, Decision>()
    val (jobs, rows, caps) = db.runInTransaction(Callable {
      val headers = db.transcribeJobs().headers()
      for (header in headers) {
        if (header.reason !in setOf(TranscribeChoices.PRICE, TranscribeChoices.BILLING,
            TranscribeChoices.WORDS, TranscribeChoices.UNCERTAIN)) continue
        val row = db.transcribeJobs().get(header.packageName, header.jobId) ?: continue
        if (row.expiresAt <= now) continue
        val job = TranscribeJobCodec.decode(row.body)
        // Come nello stato di R38, prezzo e fatturazione si decidono sempre in PampAI.
        // Per le altre scelte rispettiamo Notes e l'eventuale avviso di riserva già emesso.
        val local = job.reason == TranscribeChoices.PRICE || job.reason == TranscribeChoices.BILLING ||
          job.request?.ui?.answerIn == "pampai" || job.notified
        val free = job.reason == TranscribeChoices.UNCERTAIN &&
          db.transcribeSpend().lastUncertain(row.packageName, row.jobId, row.createdAt, row.chunksDone)?.chargedMicros == 0L
        decisions[header] = Decision(ChoiceAddress.of(job).takeIf { local }, free)
      }
      Triple(headers, db.transcribeSpend().all(), db.transcribeCaps().all())
    })
    val byApp = rows.groupBy { it.packageName }
    val headers = jobs.groupBy { it.packageName }
    val limits = caps.groupBy { it.packageName }
    (packages + byApp.keys + headers.keys + limits.keys).map { pkg ->
      val appRows = byApp[pkg].orEmpty()
      val folders = folders(appRows, headers[pkg].orEmpty(), limits[pkg].orEmpty(), decisions)
      TranscriptionAccount(pkg, label(pkg), appRows.total(),
        limits[pkg]?.firstOrNull { it.folderKey.isEmpty() }?.capMicros, folders)
    }.sortedBy { it.label }
  }

  private class Decision(val address: ChoiceAddress?, val free: Boolean)

  private fun folders(
    rows: List<TranscribeSpendEntity>, headers: List<TranscriptionHeader>, limits: List<TranscribeCapEntity>,
    decisions: Map<TranscriptionHeader, Decision>,
  ): List<TranscriptionFolder> {
    val byFolder = rows.groupBy { it.folderKey }
    val live = headers.groupBy { it.folderKey }
    val caps = limits.filter { it.folderKey.isNotEmpty() }.associateBy { it.folderKey }
    // Una nuova chiave che precede le altre in ordine alfabetico non cambia i numeri già visibili.
    val keys = (byFolder.keys + live.keys + caps.keys).sortedWith(compareBy<String?> { it == null }.thenBy {
      minOf(byFolder[it]?.firstOrNull()?.let { row -> row.jobCreatedAtMillis ?: row.createdAtMillis } ?: Long.MAX_VALUE,
        live[it]?.firstOrNull()?.createdAt ?: Long.MAX_VALUE, caps[it]?.updatedAtMillis ?: Long.MAX_VALUE)
    }.thenBy { it })
    return keys.mapIndexed { index, key ->
      val attempts = byFolder[key].orEmpty()
      val recent = live[key].orEmpty()
      val name = recent.lastNotNullOfOrNull { it.folderLabel }
      TranscriptionFolder(key, attempts.total(), caps[key]?.capMicros, entries(attempts, recent, decisions),
        name ?: "Cartella ${index + 1}")
    }
  }

  private fun entries(
    rows: List<TranscribeSpendEntity>, jobs: List<TranscriptionHeader>, decisions: Map<TranscriptionHeader, Decision>,
  ): List<TranscriptionEntry> {
    val headers = jobs.associateBy { it.jobId to it.createdAt }
    val latest = jobs.associateBy { it.jobId }
    val groups = rows.groupBy { row ->
      // Nelle righe v16 manca la data iniziale. Non contare due volte i tentativi sullo stesso pezzo.
      val created = row.jobCreatedAtMillis ?: latest[row.jobId]?.createdAt?.takeIf { it <= row.createdAtMillis }
      row.jobId to created
    }
    return (groups.keys + headers.keys).map { key ->
      val group = groups[key].orEmpty()
      val header = headers[key]
      val duration = header?.durationMillis ?: group.firstOrNull()?.jobDurationMillis
        ?: group.groupBy { it.pieceIndex }.values.sumOf { piece -> piece.maxOf { it.durationMillis } }.takeIf { it > 0 }
      val decision = decisions[header]
      TranscriptionEntry(key.second ?: group.first().createdAtMillis, duration, group.total(), header?.reason,
        decision?.address, decision?.free == true)
    }.sortedByDescending { it.start }
  }

  private fun List<TranscribeSpendEntity>.total() = TranscriptionSpend(
    spent = sumOf(PampaiTranscribeJobs::spent),
    reserved = sumOf { PampaiTranscribeJobs.committed(it) - PampaiTranscribeJobs.spent(it) },
    uncertain = sumOf { if (it.outcome == PampaiTranscribeJobs.UNCERTAIN) it.reservedMicros else 0L },
    estimated = any { it.outcome == PampaiTranscribeJobs.CHARGED && it.chargedMicros == null && it.reservedMicros > 0 },
    unknown = any { it.unpriced() },
  )

  fun approvalChanges(): Flow<List<ModelApproval>> = flow {
    emitAll(database().invalidationTracker.createFlow("assist_model_approvals", "assist_transcribe_spend").map { approvals() })
  }.flowOn(Dispatchers.IO)

  suspend fun approvals(): List<ModelApproval> = withContext(Dispatchers.IO) {
    val db = database()
    val revision = parts()?.consentRevision ?: return@withContext emptyList()
    val zone = ZoneId.systemDefault()
    val month = LocalDate.now(zone).withDayOfMonth(1)
    val from = month.atStartOfDay(zone).toInstant().toEpochMilli()
    val until = month.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
    db.runInTransaction(Callable {
      db.modelApprovals().all().filter { it.consentRevision == revision(it.packageName) }.map { a ->
        val rows = db.transcribeSpend().monthly(a.packageName, a.service, a.model, from, until)
        ModelApproval(a.packageName, a.service, a.model, a.approvedAtMillis, rows.total())
      }
    })
  }

  suspend fun revoke(approval: ModelApproval) = withContext(Dispatchers.IO + NonCancellable) {
    KeyStoreWriteLock.mutex.withLock {
      database().modelApprovals().revoke(approval.pkg, approval.service, approval.model, approval.since)
    }
  }

  suspend fun setCap(pkg: String, folder: String?, micros: Long?) = withContext(Dispatchers.IO + NonCancellable) {
    require(folder == null || folder.isNotBlank())
    require(micros == null || micros > 0)
    val db = database()
    val key = folder.orEmpty()
    val previous = db.runInTransaction(Callable {
      val caps = db.transcribeCaps()
      val old = caps.get(pkg, key)
      if (micros == null) caps.delete(pkg, key)
      else caps.upsert(TranscribeCapEntity(pkg, key, micros, updatedAtMillis = System.currentTimeMillis()))
      old?.capMicros
    })
    if (previous != null && (micros == null || micros > previous)) parts()?.recheckBudget(pkg, folder)
  }
}

private inline fun <T> List<T>.lastNotNullOfOrNull(value: (T) -> String?) =
  asReversed().firstNotNullOfOrNull { value(it)?.takeIf(String::isNotBlank) }

internal fun TranscribeSpendEntity.unpriced() =
  (outcome == PampaiTranscribeJobs.CHARGED || outcome == PampaiTranscribeJobs.UNCERTAIN) &&
    chargedMicros == null && reservedMicros == 0L
