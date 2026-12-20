package dev.pampa.pampai.core.assistant.assist.foto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWork
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWorkResult
import dev.pampa.pampai.core.assistant.R
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeWorkerEntryPoint
import dev.pampa.pampai.core.assistant.startup.usable
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.27a · Chiede ad Android di tenere vivo PampAI mentre una foto si modifica: un lavoro accelerato per modifica,
 * **mai ripetuto**. Se la quota di Android e' finita il lavoro si scarta (`DROP_WORK_REQUEST`) e il ponte, che non lo vede
 * partire, chiude senza spesa. Un lavoro rimandato partirebbe quando nessuno lo aspetta piu'.
 *
 * Passano solo l'app e l'identificativo. Il nome del lavoro viene dall'impronta di archivio, app e identificativo: dopo un
 * «Ricomincia con un archivio nuovo» la stessa modifica e' un altro lavoro.
 */
internal class LavoroFoto(private val context: Context, private val archivio: () -> String) : AiAssistImageEditWork {
  override fun enqueue(packageName: String, opId: String): Boolean = try {
    val richiesta = OneTimeWorkRequestBuilder<ModificaFotoWorker>()
      .setExpedited(OutOfQuotaPolicy.DROP_WORK_REQUEST)
      .setInputData(workDataOf(ModificaFotoWorker.APP to packageName, ModificaFotoWorker.MODIFICA to opId))
      .addTag(ModificaFotoWorker.TAG)
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(nome(packageName, opId), ExistingWorkPolicy.KEEP, richiesta)
      .result.get(ATTESA_SECONDI, TimeUnit.SECONDS)
    true
  } catch (e: Exception) {
    Log.w(ModificaFotoWorker.TAG, "lavoro non preso: ${e.javaClass.simpleName}")
    false
  }

  internal fun nome(app: String, opId: String): String = "modifica-foto-" +
    MessageDigest.getInstance("SHA-256").digest("${archivio()}|$app|$opId".toByteArray()).joinToString("") { "%02x".format(it) }

  private companion object {
    const val ATTESA_SECONDI = 5L
  }
}

/**
 * Il lavoro di una modifica. Chiama l'ospite **una volta** e finisce: riuscito o fallito, mai «riprova». Se PampAI e' morta
 * nel mezzo, l'ospite del processo nuovo non conosce piu' la modifica e la chiude senza inviare.
 *
 * WorkManager lo costruisce da solo: le dipendenze arrivano da Hilt, dopo l'avvio dei dati (PA-22).
 */
class ModificaFotoWorker internal constructor(
  context: Context,
  params: WorkerParameters,
  private val ospite: (suspend () -> AiAssistImageEditHost?)?,
) : CoroutineWorker(context, params) {

  constructor(context: Context, params: WorkerParameters) : this(context, params, null)

  override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
    val app = inputData.getString(APP)
    val opId = inputData.getString(MODIFICA)
    if (app == null || opId == null) return@withContext Result.failure()
    try {
      val host = if (ospite != null) ospite.invoke() else daHilt()
      if (host?.runWork(app, opId) == AiAssistImageEditWorkResult.Success) Result.success() else Result.failure()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "modifica non finita: ${e.javaClass.simpleName}")
      Result.failure()
    }
  }

  /** Prima di Android 12 un lavoro accelerato gira in un servizio in primo piano, e vuole un avviso. */
  override suspend fun getForegroundInfo(): ForegroundInfo =
    ForegroundInfo(AVVISO, avviso(applicationContext), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

  private suspend fun daHilt(): AiAssistImageEditHost? {
    val grafo = EntryPointAccessors.fromApplication(applicationContext, TranscribeWorkerEntryPoint::class.java)
    return if (grafo.dataStartup().ensureStarted().usable) grafo.hosting().photos?.host else null
  }

  internal companion object {
    const val TAG = "PampaiModificaFoto"
    const val APP = "app"
    const val MODIFICA = "modifica"
    const val AVVISO = 7_317
    private const val CANALE = "foto-in-corso"

    /** Muto, senza il nome dell'app e senza niente della foto. */
    fun avviso(context: Context): Notification {
      context.getSystemService(NotificationManager::class.java)?.takeIf { it.getNotificationChannel(CANALE) == null }?.createNotificationChannel(
        NotificationChannel(CANALE, "Modifiche delle foto in corso", NotificationManager.IMPORTANCE_MIN).apply {
          setSound(null, null)
          enableVibration(false)
        })
      return NotificationCompat.Builder(context, CANALE)
        .setSmallIcon(R.drawable.ic_stat_aria).setContentTitle("Aria sta modificando una foto")
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS).setProgress(0, 0, true).build()
    }
  }
}
