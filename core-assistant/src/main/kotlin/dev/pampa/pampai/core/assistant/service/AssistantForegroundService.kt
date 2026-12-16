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
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
  // Accesso solo sul filo principale, come onStartCommand e stopSelfResult.
  private var workers = 0
  private var lastStart = 0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    lastStart = startId
    val runtime = runtimeOrNull()
    if (intent?.action == ACTION_STOP) {
      runtime?.cancelAll()
      if (workers == 0) stopIfIdle()
      return START_NOT_STICKY
    }
    // Anche se Ferma è arrivato prima di onStartCommand, Android aspetta la promozione
    // richiesta da startForegroundService. STOP arriva invece da PendingIntent.getService.
    val count = runtime?.runningCount?.value ?: 0
    runCatching { startForeground(AssistantNotifications.PROGRESS_ID, notifications.progress(count.coerceAtLeast(1)), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
      .onFailure { Log.w(TAG, "primo piano negato", it) }
    if (runtime != null) drain(runtime) else if (workers == 0) stopIfIdle()
    return START_NOT_STICKY
  }

  private fun drain(runtime: AssistantRuntime) {
    while (true) {
      val queued = runtime.takePendingRequest() ?: break
      workers++
      scope.launch(Dispatchers.Main.immediate) {
        try {
          kotlinx.coroutines.withContext(Dispatchers.Default) {
            val result = runtime.withTurn(queued) { lazyEngine.get().execute(queued.request, queued.token) }
            if (!result.cancelled && runtime.notifyResult(queued.request, result)) notifications.showResult(result)
          }
        } finally {
          runtime.releaseUnattached(queued.token)
          workers--
          if (scope.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) drain(runtime)
        }
      }
    }
    val count = runtime.runningCount.value
    if (count > 0) notifications.updateProgress(count)
    else if (workers == 0) stopIfIdle()
  }

  private fun stopIfIdle() {
    if (!stopSelfResult(lastStart)) return
    stopForeground(STOP_FOREGROUND_REMOVE)
    notifications.cancelProgress()
  }

  /** Android 15: il tempo per questo tipo di service e' finito. Si ferma, e la domanda risulta fermata. */
  override fun onTimeout(startId: Int, fgsType: Int) {
    runtimeOrNull()?.cancelAll()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    if (workers > 0) runtimeOrNull()?.cancelAll()
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    const val ACTION_STOP = "dev.pampa.pampai.assistant.STOP"
    private const val TAG = "AssistantService"
  }
}
