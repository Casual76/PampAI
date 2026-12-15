package dev.pampa.pampai.core.assistant.assist.transcribe

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * F12.pampai.5a · Il lavoro durevole della trascrizione lunga: WorkManager lo tiene vivo oltre l'arresto di PampAI e il
 * riavvio del telefono; ogni giro prima avvia i dati (PA-22), poi chiama `AiAssistTranscriptionHost.runWorker` (al piu'
 * qualche minuto, un pezzo alla volta). La ripresa la decide l'engine dal checkpoint in Room: un pezzo gia' pagato non
 * si ripaga, una spesa incerta non si ripete da sola.
 *
 * - Servizio in primo piano `dataSync` (gia' dichiarato), notifica silenziosa senza titolo, cartella o numeri. Se Android
 *   lo rifiuta (`ForegroundServiceStartNotAllowedException`, P-36 § 4) il giro continua senza.
 * - Restano lavori: un seguito in coda ([FOLLOW_UP], APPEND_OR_REPLACE) col ritardo giusto ([nextDelay]): subito se si
 *   puo' andare avanti, con la rete se manca, all'ora del riesame, o fra mezz'ora per la riserva del tempo di schermo.
 * - Il limite di Android sui servizi in primo piano (`onTimeout`) ferma il giro come una cancellazione: WorkManager lo
 *   rimette in coda e la riga in Room fa riprendere dal pezzo giusto.
 *
 * WorkManager lo costruisce da solo (la factory dell'app conosce solo la ricerca): le dipendenze arrivano da Hilt.
 */
class TranscribeWorker internal constructor(
  context: Context,
  params: WorkerParameters,
  private val dependencies: (() -> Dependencies)?,
) : CoroutineWorker(context, params) {

  constructor(context: Context, params: WorkerParameters) : this(context, params, null)

  internal class Dependencies(
    val startup: suspend () -> Boolean,
    val host: () -> AiAssistTranscriptionHost?,
    val jobs: () -> List<AiAssistTranscribeJob>,
    val label: (String) -> String,
  )

  override suspend fun doWork(): Result {
    val deps = dependencies?.invoke() ?: fromHilt()
    if (!deps.startup()) return Result.retry()
    val host = deps.host() ?: return Result.success()
    val pkg = inputData.getString(KEY_PACKAGE)
    runCatching { setForeground(foregroundInfo(deps.label(pkg ?: applicationContext.packageName))) }
      .onFailure { Log.i(TAG, "trascrizione senza primo piano: ${it.javaClass.simpleName}") }
    val more = try {
      host.runWorker()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "giro di trascrizione non riuscito: ${e.javaClass.simpleName}")
      return Result.retry()
    }
    if (more) {
      val jobs = runCatching { deps.jobs() }.getOrDefault(emptyList())
      nextDelay(jobs, System.currentTimeMillis())?.let { (delay, network) -> followUp(applicationContext, delay, network) }
    }
    return Result.success()
  }

  override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(applicationContext.packageName)

  private fun foregroundInfo(label: String): ForegroundInfo =
    ForegroundInfo(TranscribeNotifications.FOREGROUND_ID, TranscribeNotifications.foreground(applicationContext, label), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

  private fun fromHilt(): Dependencies {
    val entry = EntryPointAccessors.fromApplication(applicationContext, TranscribeWorkerEntryPoint::class.java)
    val hosting = entry.hosting()
    return Dependencies(
      startup = { entry.dataStartup().ensureStarted().usable },
      host = { hosting.transcription },
      jobs = { hosting.transcriptionJobs() },
      label = { hosting.appLabel(it) },
    )
  }

  companion object {
    const val TAG = "PampaiTrascrizione"
    const val FOLLOW_UP = "trascrizione-seguito"
    private const val KEY_PACKAGE = "app"
    private const val RUNNABLE_DELAY = 5_000L
    private const val CHOICE_DELAY = 30L * 60_000
    private const val IDLE_DELAY = 6L * 3_600_000

    /** Il lavoro unico di un lavoro di trascrizione (KEEP): il nome e' un'impronta, mai l'id in chiaro. */
    fun enqueue(context: Context, packageName: String, jobId: String, delayMillis: Long) {
      runCatching {
        val request = OneTimeWorkRequestBuilder<TranscribeWorker>()
          .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
          .setInputData(workDataOf(KEY_PACKAGE to packageName))
          .addTag(TAG)
          .build()
        WorkManager.getInstance(context).enqueueUniqueWork("trascrizione-" + PampaiTranscribeTemps.key(packageName, jobId), ExistingWorkPolicy.KEEP, request)
      }.onFailure { Log.w(TAG, "lavoro di trascrizione non in coda: ${it.javaClass.simpleName}") }
    }

    /** Il seguito dopo un giro: accodato dietro a quello che c'e' (APPEND_OR_REPLACE), con la rete se serve. */
    fun followUp(context: Context, delayMillis: Long, network: Boolean) {
      runCatching {
        val builder = OneTimeWorkRequestBuilder<TranscribeWorker>()
          .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
          .addTag(TAG)
        if (network) builder.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        WorkManager.getInstance(context).enqueueUniqueWork(FOLLOW_UP, ExistingWorkPolicy.APPEND_OR_REPLACE, builder.build())
      }.onFailure { Log.w(TAG, "seguito della trascrizione non in coda: ${it.javaClass.simpleName}") }
    }

    /**
     * Quando ripassare, e se serve la rete: null se non c'e' niente da aspettare (solo lavori finiti). Le pause con una
     * scelta ripassano fra mezz'ora per la riserva del tempo di schermo (P-36 § 7); quelle senza un orario fra sei ore.
     */
    internal fun nextDelay(jobs: List<AiAssistTranscribeJob>, now: Long): Pair<Long, Boolean>? {
      val live = jobs.filter { !it.finished }
      if (live.isEmpty()) return null
      if (live.any { it.reason == null && it.eligibleAt == null }) return RUNNABLE_DELAY to false
      if (live.any { it.reason == "waiting_network" }) return 0L to true
      val timed = live.flatMap { j -> listOfNotNull(j.eligibleAt, j.control.checkAt) + j.control.quotas.values.map { it.checkAt } }
        .filter { it > now }.minOrNull()
      val choice = live.any { it.reason in CHOICES && !it.notified && !it.read }
      val candidates = listOfNotNull(timed?.let { it - now }, CHOICE_DELAY.takeIf { choice }, IDLE_DELAY)
      return candidates.min().coerceAtLeast(RUNNABLE_DELAY) to false
    }

    private val CHOICES = setOf("price_confirm", "key_billing", "words_quota", "uncertain_spend")
  }
}

/** Quello che il lavoratore della trascrizione prende dal grafo: niente che apra il database prima dell'avvio dei dati. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TranscribeWorkerEntryPoint {
  fun dataStartup(): DataStartup
  fun hosting(): PampaiAssistHosting
}
