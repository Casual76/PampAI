package dev.pampa.pampai.core.assistant.assist.transcribe

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.5a · Il lavoro durevole della trascrizione lunga: WorkManager lo tiene vivo oltre l'arresto di PampAI e il
 * riavvio del telefono; ogni giro prima avvia i dati (PA-22), poi chiama `AiAssistTranscriptionHost.runWorker` (al piu'
 * qualche minuto, un pezzo alla volta). La ripresa la decide l'engine dal checkpoint in Room: un pezzo gia' pagato non
 * si ripaga, una spesa incerta non si ripete da sola.
 *
 * - Servizio in primo piano `dataSync` (gia' dichiarato), notifica silenziosa senza titolo, cartella o numeri. Se Android
 *   lo rifiuta (`ForegroundServiceStartNotAllowedException`, P-36 § 4) il giro continua senza.
 * - Risvegli immediati, timer e rete sono indipendenti. Il giro periodico riconcilia anche gli avvisi,
 *   i lavori rimasti senza risveglio e le ricevute concluse, senza vincoli di rete.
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
    val reconcile: () -> Long = { 0L },
  )

  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    try {
      val deps = dependencies?.invoke() ?: fromHilt()
      if (!deps.startup()) return@withContext Result.retry()
      val host = deps.host() ?: return@withContext Result.retry()
      host.sweep()
      val live = deps.jobs().filterNot { it.finished }
      if (live.isNotEmpty()) {
        val pkg = live.firstOrNull { it.reason == null }?.packageName ?: live.first().packageName
        try {
          setForeground(foregroundInfo(deps.label(pkg)))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.i(TAG, "trascrizione senza primo piano: ${e.javaClass.simpleName}")
        }
        host.runWorker()
      }
      val rows = deps.jobs()
      val screen = deps.reconcile()
      plan(rows, System.currentTimeMillis(), screen).forEach {
        schedule(applicationContext, it.job.packageName, it.job.jobId, it.delay, it.network)
      }
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "giro di trascrizione da riprovare: ${e.javaClass.simpleName}")
      Result.retry()
    }
  }

  override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(
    (dependencies?.invoke() ?: fromHilt()).label(inputData.getString(KEY_PACKAGE).orEmpty()))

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
      reconcile = { checkNotNull(hosting.transcriptionParts).reconcile() },
    )
  }

  companion object {
    const val TAG = "PampaiTrascrizione"
    private const val KEY_PACKAGE = "app"
    private const val RUNNABLE_DELAY = 5_000L
    private const val PERIODIC = "trascrizione-pulizia"

    /** Va installato prima del primo lavoro. Copre anche la caduta fra commit Room e enqueue. */
    suspend fun start(context: Context, hosting: PampaiAssistHosting) {
      var installed: Boolean
      do {
        installed = runCatching {
          WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TranscribeWorker>(15, TimeUnit.MINUTES)
              .setInitialDelay(15, TimeUnit.MINUTES).addTag(TAG).build()).result.get()
        }.onFailure { Log.w(TAG, "pulizia da riprogrammare: ${it.javaClass.simpleName}") }.isSuccess
        runCatching { hosting.transcriptionParts?.reconcile() }
          .onFailure { Log.w(TAG, "avvio da riprovare: ${it.javaClass.simpleName}") }
        if (!installed) kotlinx.coroutines.delay(60_000)
      } while (!installed)
    }

    fun enqueue(context: Context, packageName: String, jobId: String, delayMillis: Long) =
      schedule(context, packageName, jobId, delayMillis, false)

    /** KEEP per lavoro e scadenza, mai una dipendenza dal timer precedente né la sostituzione di un invio. */
    internal fun schedule(context: Context, pkg: String, jobId: String, delay: Long, network: Boolean) {
      val whenDue = when {
        network -> "rete"
        delay <= 0 -> "subito"
        else -> ((System.currentTimeMillis() + delay) / 1000).toString()
      }
      val name = "trascrizione-" + PampaiTranscribeTemps.key(pkg, jobId) + "-" + whenDue
      val builder = OneTimeWorkRequestBuilder<TranscribeWorker>()
        .setInitialDelay(delay, TimeUnit.MILLISECONDS)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .setInputData(workDataOf(KEY_PACKAGE to pkg))
        .addTag(TAG).addTag(whenDue)
      if (network) builder.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
      val manager = WorkManager.getInstance(context)
      // Un worker già partito può avere appena finito la sua ultima lettura di Room.
      // KEEP in quel caso mangerebbe il risveglio: usare un seguito breve indipendente.
      if (whenDue == "subito" && manager.getWorkInfosForUniqueWork(name).get().any {
          !it.state.isFinished && (it.state == androidx.work.WorkInfo.State.RUNNING || it.runAttemptCount > 0)
        }) {
        schedule(context, pkg, jobId, RUNNABLE_DELAY, false)
      } else {
        manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, builder.build()).result.get()
      }
    }

    internal class Wake(val job: AiAssistTranscribeJob, val delay: Long, val network: Boolean = false)

    internal fun plan(jobs: List<AiAssistTranscribeJob>, now: Long, screen: Long): List<Wake> {
      val live = jobs.filterNot { it.finished }
      val ready = live.firstOrNull { it.reason == null || !it.audioReleased && it.reason in setOf("price_confirm", "key_billing") }
      val network = live.firstOrNull { it.reason == "waiting_network" }
      val timer = live.mapNotNull { job ->
        val check = job.control.checkAt?.takeIf { it > now } ?: job.eligibleAt.takeIf { job.reason == "waiting_quota" }
        val left = job.pauseScreenMillis?.takeIf { job.reason in CHOICES && !job.read && !job.notified }
          ?.let { 3_600_000 - (screen - it).coerceAtLeast(0) }
        val delay = listOfNotNull(check?.minus(now), left, job.expiresAt - now).min()
        Wake(job, delay.coerceAtLeast(RUNNABLE_DELAY))
      }.minByOrNull { it.delay }
      return listOfNotNull(ready?.let { Wake(it, RUNNABLE_DELAY) }, network?.let { Wake(it, 0, true) },
        timer?.takeIf { it.delay <= 3_600_000 })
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
