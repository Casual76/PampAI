package dev.pampa.pampai.core.assistant.service

import android.content.Context
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.startup.DataStartup
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Il service in primo piano che porta a termine una domanda anche se l'app viene chiusa: prende la
 * richiesta dal runtime, la esegue con l'engine, aggiorna la notifica di avanzamento e, se l'app
 * non e' davanti, lascia la risposta in una notifica. Si ferma da solo, sempre — anche su errore,
 * anche allo scadere del tempo che Android concede a un service di questo tipo.
 *
 * Puo' far partire il processo da solo (il tasto «ferma» di una notifica rimasta): Hilt lo inietta sul
 * filo principale, quindi il runtime e l'engine, che leggono il database, arrivano pigri e si toccano
 * solo con l'avvio dei dati usabile. Prima non c'e' niente da fermare ne' da eseguire: le richieste
 * nascono nel runtime, che esiste solo dopo l'avvio dei dati.
 */
@AndroidEntryPoint
class AssistantForegroundService : Service() {
  /** PA-08: le parole in italiano anche su un telefono in un'altra lingua, sotto Android 13 (da li' in su lo fa la lingua dell'app). */
  override fun attachBaseContext(base: Context) {
    super.attachBaseContext(PampaiLanguage.wrap(base))
  }


  @Inject lateinit var dataStartup: DataStartup
  @Inject lateinit var lazyRuntime: dagger.Lazy<AssistantRuntime>
  @Inject lateinit var lazyEngine: dagger.Lazy<AssistantEngine>
  @Inject lateinit var notifications: AssistantNotifications

  /** Il runtime, solo se l'avvio dei dati e' usabile: prima non esiste, e crearlo aprirebbe il database qui. */
  private fun runtimeOrNull(): AssistantRuntime? = if (dataStartup.usable) lazyRuntime.get() else null

  /**
   * Un errore sfuggito al lavoro (una notifica che non si aggiorna, un bug) finisce nel log: senza
   * questo gestore un'eccezione in una coroutine di questo scope faceva cadere tutta l'app.
   */
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e(TAG, "lavoro del service fallito", e) })
  private var work: Job? = null

  /** Cresce a ogni richiesta: solo il lavoro piu' recente ha il diritto di fermare il service. */
  private var generation = 0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val runtime = runtimeOrNull()
    if (runtime == null) {
      // Un processo appena nato (o con i dati non pronti): nessuna domanda in corso, nessuna in coda.
      // Una notifica di avanzamento rimasta da un processo morto se ne va.
      if (intent?.action == ACTION_STOP) notifications.cancelProgress()
      if (work?.isActive != true) stopSelf(startId)
      return START_NOT_STICKY
    }
    if (intent?.action == ACTION_STOP) {
      runtime.cancel()
      return START_NOT_STICKY
    }
    val engine = lazyEngine.get()
    val queued = runtime.takePendingRequest()
    if (queued == null) {
      if (work?.isActive != true) stopSelf(startId)
      return START_NOT_STICKY
    }
    val request = queued.request
    val notification = notifications.progress(request.question, "Un momento…")
    // Se Android non concede il primo piano la domanda gira lo stesso, finche' il processo vive:
    // meglio che perderla qui.
    runCatching { startForeground(AssistantNotifications.PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
      .onFailure { Log.w(TAG, "primo piano negato", it) }
    val mine = ++generation
    work?.cancel()
    work = scope.launch {
      val updater = launch {
        runtime.state.map { notifications.statusLine(it) }.distinctUntilChanged().collect { notifications.updateProgress(request.question, it) }
      }
      val result = try {
        engine.execute(request, queued.token)
      } catch (e: CancellationException) {
        null
      } finally {
        updater.cancel()
      }
      // F12.pampai.20b: `showResult` rispetta «Notifiche delle risposte» (spente, niente notifica della risposta).
      if (result != null && !runtime.appInForeground) notifications.showResult(result)
      if (mine == generation) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifications.cancelProgress()
        stopSelf(startId)
      }
    }
    return START_NOT_STICKY
  }

  /** Android 15: il tempo per questo tipo di service e' finito. Si ferma, e la domanda risulta fermata. */
  override fun onTimeout(startId: Int, fgsType: Int) {
    runtimeOrNull()?.cancel()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    const val ACTION_STOP = "dev.pampa.pampai.assistant.STOP"
    private const val TAG = "AssistantService"
  }
}
