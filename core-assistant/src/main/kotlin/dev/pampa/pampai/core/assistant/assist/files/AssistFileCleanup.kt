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
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAudioTemps
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistLimits
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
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
 * 1. le cancellazioni rimaste in `assist_pending_deletes` (anche da un processo di prima), riprovate finche' il file non
 *    sparisce: **prima** (L9), cosi' una copia scaduta che va via adesso la segna subito il passo dopo nella sua chat,
 *    invece di restare «attiva» fino al giro di domani;
 * 2. `host.sweepFiles` dell'engine: le copie scadute (30 giorni dall'ultima domanda che ha dato il file al modello, anche
 *    da PampAI), le chat mai pronte e, all'avvio, i temporanei. Rispetta le chat occupate (la fila della chat,
 *    `tryWithChat`: una domanda in corso tiene la copia fino al giro dopo) e rilegge la voce prima di cancellare, cosi'
 *    una copia rinnovata nel frattempo non va via. Un ospite appena nato l'ha gia' fatto da se' (L9): non due volte;
 * 3. le copie senza chat (`sweepOrphans`), tranne quelle appena create.
 *
 * [Report.pendingLeft] conta le cancellazioni ancora in coda alla fine (-1 se non si sa): il lavoro periodico riprova
 * presto finche' non sono zero.
 *
 * Un passo che non riesce non ferma gli altri; niente log con nomi o percorsi (SEC-35).
 */
@Singleton
class AssistFileCleanup internal constructor(
  private val host: () -> AiAssistHost,
  private val store: AssistChatStore,
  private val storage: PampaiAssistFileStorage,
  /** Vero se l'ospite c'era gia' prima di questo giro (se nasce adesso, la sua pulizia l'ha gia' fatta). */
  private val hostBuilt: () -> Boolean = { true },
  private val audioTemps: AiAssistAudioTemps? = null,
  private val dictationReceipts: AiAssistDictationReceipts? = null,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    store: AssistChatStore,
    storage: PampaiAssistFileStorage,
    audioTemps: PampaiAssistAudioTemps,
    dictationReceipts: PampaiAssistDictationReceipts,
  ) : this({ hosting.host }, store, storage, { hosting.hostBuilt }, audioTemps, dictationReceipts)

  /** Quante cancellazioni restano da riprovare (-1: non si sa) e quante copie senza chat sono state tolte. */
  data class Report(val pendingLeft: Int, val orphansRemoved: Int, val audioLeft: Int = 0)

  suspend fun run(startup: Boolean): Report = withContext(Dispatchers.IO) {
    val retried = runCatching { storage.retryPendingDeletes() }.onFailure { note("cancellazioni da riprovare non riprovate", it) }.isSuccess
    val fresh = !hostBuilt()
    // Il costruttore dell’ospite esegue già sweepFiles(startup = true) alla prima apertura.
    if (!startup || !fresh) runCatching {
      val h = host()
      if (!fresh) h.sweepFiles(startup)
    }.onFailure { note("pulizia delle copie scadute non riuscita", it) }
    val orphans = runCatching { storage.sweepOrphans(store.referencedPaths()) }.onFailure { note("copie senza chat non controllate", it) }.getOrDefault(0)
    // Sol #7: all'avvio pulisce tutti i temporanei audio; nel worker periodico riprova i soli orfani vecchi (> 15 min)
    // lasciando intatti eventuali audio di dettature in corso, e segnala eventuali residui per Result.retry().
    val audioLeft = audioTemps?.let { temps ->
      runCatching {
        if (startup) {
          if (temps is PampaiAssistAudioTemps) temps.cleanTempsCount() else { temps.cleanTemps(); 0 }
        } else {
          if (temps is PampaiAssistAudioTemps) temps.cleanStaleOrphans(clock()) else 0
        }
      }.onFailure { note("temporanei audio non puliti", it) }.getOrDefault(-1)
    } ?: 0
    dictationReceipts?.let { receipts ->
      // Opus #4 + G2-05: durante lo startup step (`startup = true`), DataStartup non e' ancora Ready quindi nessuna
      // dettatura del processo corrente puo' essere stata accettata (`AssistReadiness` risponde non pronto). Chiudiamo
      // sempre e idempotentemente ogni ricevuta `accepted && !finished` (anche se `hostLazy` era in costruzione).
      if (startup) {
        runCatching {
          for (r in receipts.all()) {
            if (r.accepted && !r.finished) {
              receipts.put(r.copy(finished = true, outcome = AiAssistError.Interrupted, spent = true))
            }
          }
        }.onFailure { note("chiusura ricevute dettatura interrotte non riuscita", it) }
      }
      val cutoff = clock() - AiAssistLimits().dictateReceiptMillis
      runCatching { receipts.removeBefore(cutoff) }.onFailure { note("ricevute dettatura scadute non pulite", it) }
    }
    val left = if (!retried) -1 else runCatching { store.pendingPaths().size }.onFailure { note("cancellazioni in coda non contate", it) }.getOrDefault(-1)
    Report(left, orphans, audioLeft)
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
  private val dictationReceipts: Provider<PampaiAssistDictationReceipts>,
) : DataStartupStep {
  override val key: String = "assist_files_cleanup"
  override val order: Int = 35
  override val once: Boolean = false

  override suspend fun run() {
    try {
      store.get().duringStartup {
        dictationReceipts.get().duringStartup {
          cleanup.get().run(startup = true)
        }
      }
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
    Provider { entryPoint(context).cleanup().get() },
    Provider { entryPoint(context).dataStartup() },
  )

  override suspend fun doWork(): Result {
    if (!startup.get().ensureStarted().usable) return Result.retry()
    return try {
      val report = cleanup.get().run(startup = false)
      // L9 + Sol #7: con cancellazioni o temporanei audio orfani ancora in coda (o non contati) si riprova presto.
      if (report.pendingLeft == 0 && report.audioLeft == 0) Result.success() else Result.retry()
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

/**
 * Le dipendenze del lavoro periodico, dal grafo di Hilt. Il lavoro puo' far partire il processo da solo: la pulizia
 * arriva pigra (L7, `DataStartupWiringTest`) e si usa dopo l'avvio dei dati.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistFileCleanupEntryPoint {
  fun cleanup(): dagger.Lazy<AssistFileCleanup>
  fun dataStartup(): DataStartup
}
