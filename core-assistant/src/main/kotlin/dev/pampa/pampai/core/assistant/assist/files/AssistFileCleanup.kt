package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** F12.pampai.4b · Scheletro della pulizia delle copie dei file. */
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

  suspend fun run(startup: Boolean): Report = TODO("F12.pampai.4b")
}

/** F12.pampai.4b · Scheletro del passo dell'avvio dei dati. */
class AssistFileCleanupStartupStep @Inject constructor(
  private val cleanup: Provider<AssistFileCleanup>,
  private val store: Provider<AssistChatStore>,
) : DataStartupStep {
  override val key: String = "assist_files_cleanup"
  override val order: Int = 35
  override val once: Boolean = false

  override suspend fun run(): Unit = TODO("F12.pampai.4b")
}

/** F12.pampai.4b · Scheletro del lavoro periodico della pulizia. */
class AssistFileCleanupWorker internal constructor(
  context: Context,
  params: WorkerParameters,
  private val cleanup: Provider<AssistFileCleanup>,
  private val startup: Provider<DataStartup>,
) : CoroutineWorker(context, params) {

  override suspend fun doWork(): Result = TODO("F12.pampai.4b")

  companion object {
    const val NAME = "aria.assist.files.cleanup"
  }
}
