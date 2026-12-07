package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4b · La pulizia delle copie dei file delle chat (`filesDir/assist_attachments/`), all'avvio e ogni giorno:
 * 1. `host.sweepFiles` dell'engine: le copie scadute (30 giorni dall'ultima domanda che ha dato il file al modello, anche
 *    da PampAI), le chat mai pronte e, all'avvio, i temporanei. Rispetta le chat occupate (la fila della chat,
 *    `tryWithChat`: una domanda in corso tiene la copia fino al giro dopo) e rilegge la voce prima di cancellare, cosi'
 *    una copia rinnovata nel frattempo non va via;
 * 2. le cancellazioni rimaste in `assist_pending_deletes` (anche da un processo di prima), riprovate finche' il file non
 *    sparisce;
 * 3. le copie senza chat (`sweepOrphans`), tranne quelle appena create.
 *
 * Un passo che non riesce non ferma gli altri; niente log con nomi o percorsi (SEC-35).
 */
@Singleton
class AssistFileCleanup internal constructor(
  private val host: () -> AiAssistHost,
  private val store: AssistChatStore,
  private val storage: PampaiAssistFileStorage,
) {
  @Inject constructor(hosting: PampaiAssistHosting, store: AssistChatStore, storage: PampaiAssistFileStorage) :
    this({ hosting.host }, store, storage)

  /** Quante cancellazioni restano da riprovare e quante copie senza chat sono state tolte. */
  data class Report(val pendingLeft: Int, val orphansRemoved: Int)

  suspend fun run(startup: Boolean): Report = withContext(Dispatchers.IO) {
    runCatching { host().sweepFiles(startup) }.onFailure { note("pulizia delle copie scadute non riuscita", it) }
    val left = runCatching { storage.retryPendingDeletes() }.onFailure { note("cancellazioni da riprovare non riprovate", it) }.getOrDefault(-1)
    val orphans = runCatching { storage.sweepOrphans(store.referencedPaths()) }.onFailure { note("copie senza chat non controllate", it) }.getOrDefault(0)
    Report(left, orphans)
  }

  private fun note(line: String, error: Throwable) {
    if (error is CancellationException) throw error
    // Solo il tipo dell'errore: il messaggio potrebbe contenere un percorso.
    runCatching { Log.w(TAG, "$line (${error::class.java.simpleName})") }
  }

  private companion object {
    const val TAG = "AssistFileCleanup"
  }
}

/**
 * F12.pampai.4b · La pulizia delle copie all'avvio dei dati (PA-22): dopo l'apertura del database, a ogni avvio
 * (`once = false`). Lavora col database appena aperto ([AssistChatStore.duringStartup]) e non fa mai fallire l'avvio.
 */
class AssistFileCleanupStartupStep @Inject constructor(
  private val cleanup: Provider<AssistFileCleanup>,
  private val store: Provider<AssistChatStore>,
) : DataStartupStep {
  override val key: String = "assist_files_cleanup"
  override val order: Int = 35
  override val once: Boolean = false

  override suspend fun run() {
    try {
      store.get().duringStartup { cleanup.get().run(startup = true) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      // Una pulizia a meta' si rifa' al prossimo giro (o dal lavoro periodico): l'avvio dei dati va avanti.
      runCatching { Log.w("AssistFileCleanup", "pulizia all'avvio non riuscita (${e::class.java.simpleName})") }
    }
  }
}

/**
 * F12.pampai.4b · Il lavoro periodico della pulizia delle copie (WorkManager, una volta al giorno, anche a app chiusa):
 * prima l'avvio dei dati (un worker puo' far partire il processo da solo), poi [AssistFileCleanup.run]. Con i dati non
 * pronti il lavoro si rimanda.
 *
 * Lo crea il WorkManager col costruttore pubblico (la fabbrica della ricerca non lo conosce e lascia fare alla
 * riflessione); le dipendenze arrivano da Hilt ([AssistFileCleanupEntryPoint]).
 */
class AssistFileCleanupWorker internal constructor(
  context: Context,
  params: WorkerParameters,
  private val cleanup: Provider<AssistFileCleanup>,
  private val startup: Provider<DataStartup>,
) : CoroutineWorker(context, params) {

  constructor(context: Context, params: WorkerParameters) : this(
    context,
    params,
    Provider { entryPoint(context).cleanup() },
    Provider { entryPoint(context).dataStartup() },
  )

  override suspend fun doWork(): Result {
    if (!startup.get().ensureStarted().usable) return Result.retry()
    return try {
      cleanup.get().run(startup = false)
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.retry()
    }
  }

  companion object {
    const val NAME = "aria.assist.files.cleanup"

    private fun entryPoint(context: Context): AssistFileCleanupEntryPoint =
      EntryPointAccessors.fromApplication(context.applicationContext, AssistFileCleanupEntryPoint::class.java)

    /** Accoda il lavoro di ogni giorno, se non c'e' gia' (`KEEP`). */
    fun schedule(context: Context) {
      val request = PeriodicWorkRequestBuilder<AssistFileCleanupWorker>(1, TimeUnit.DAYS).build()
      WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
  }
}

/** Le dipendenze del lavoro periodico, dal grafo di Hilt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistFileCleanupEntryPoint {
  fun cleanup(): AssistFileCleanup
  fun dataStartup(): DataStartup
}
