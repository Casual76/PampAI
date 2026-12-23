package dev.pampa.pampai.assist

import android.app.Application
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.testing.ScriptedAiAssistExecutor
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationPresenter
import dev.pampa.pampai.core.assistant.assist.AssistPendingConfirmation
import dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto
import dev.pampa.pampai.core.assistant.assist.foto.RiepilogoConsensoFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow

/**
 * L'applicazione delle prove dell'ospite: niente Hilt, un ospite dell'engine con un esecutore a copione (i pezzi di prova
 * P-01 di `engine-ai-bridge`) e una cassetta dei ricordi che ricorda le chiamate.
 */
class AssistTestApp : Application(), AssistHostSource {
  val executor = ScriptedAiAssistExecutor { _, sink -> sink.text("Risposta a copione.") }
  /** Le chat «Dalle app» dell'ospite di prova (per l'Activity di passaggio: di chi e' una chat). */
  val chats = InMemoryAiAssistChatStore()
  val host: AiAssistHost by lazy { AiAssistHost(executor, InMemoryAiAssistConsentStore(), texts = AiAssistTextChats(chats)) }
  val memoryCalls = CopyOnWriteArrayList<Triple<String, String, AiMemoryCaller>>()

  /** F12.pampai.19: l'archivio delle conversazioni importate di prova (quello vero e' provato in `:core-assistant`). */
  val importer = InMemoryAiAssistChatImporter()
  @Volatile var importEnabled = true

  override fun assistChatImporter(): AiAssistChatImporter? = if (importEnabled) importer else null

  /** F12.pampai.4d: la superficie finta del sì (ricorda cosa mostra) e il broker che la finestra e il ricevitore leggono. */
  val confirmPresenter = RecordingConfirmPresenter()
  @Volatile var confirmations: AssistConfirmationBroker = AssistConfirmationBroker(confirmPresenter, CONFERMA_DI_PROVA_MILLIS, 150L)

  override fun assistConfirmations(): AssistConfirmationBroker = confirmations

  var awaitConsent: suspend () -> AiAssistHost? = { assistHost() }
  override suspend fun consentHost() = awaitConsent()
  var gateHost: AiAssistHost? = null
  override fun assistHost(): AiAssistHost = gateHost ?: host

  /** F12.pampai.5a: i fogli della trascrizione lunga di prova (null: PampAI senza trascrizione). */
  @Volatile var transcribe: TranscribeChoices? = null

  override fun transcribeChoices(): TranscribeChoices? = transcribe

  /** F12.pampai.27a: pezzi della modifica foto per le prove di fogli, avvisi e P-113. */
  @Volatile var photoEdits: AiAssistImageEditHost? = null
  @Volatile var photoConferme: ConfermeFoto? = null
  @Volatile var photoAvvisi: AvvisiFoto? = null
  var photoSummary: suspend () -> RiepilogoConsensoFoto? = { null }
  @Volatile var testVariant: Boolean = BuildConfig.TEST_VARIANT

  override fun photoEditHost(): AiAssistImageEditHost? = photoEdits
  override fun photoConfirmations(): ConfermeFoto? = photoConferme
  override fun photoAlerts(): AvvisiFoto? = photoAvvisi
  override suspend fun photoConsentSummary(): RiepilogoConsensoFoto? = photoSummary()
  override fun isTestVariant(): Boolean = testVariant

  /** Il tema scelto in PampAI, per le finestre di conferma; con [themeNeverArrives] le impostazioni non si leggono mai. */
  val themeFlow = MutableStateFlow(EngineSettings())
  var theme by themeFlow::value
  @Volatile var themeNeverArrives = false

  override fun themeSettings(): Flow<EngineSettings> = if (themeNeverArrives) flow { awaitCancellation() } else themeFlow

  override suspend fun assistMemory(method: String, json: String, caller: AiMemoryCaller): String {
    memoryCalls += Triple(method, json, caller)
    return """{"outcome":"saved"}"""
  }
}

/** F12.pampai.4d · La superficie finta del sì: non apre niente, ricorda cosa le si chiede. */
class RecordingConfirmPresenter : AssistConfirmationPresenter {
  val presented = CopyOnWriteArrayList<AssistPendingConfirmation>()
  val fallbacks = CopyOnWriteArrayList<AssistPendingConfirmation>()
  val dismissed = CopyOnWriteArrayList<AssistPendingConfirmation>()

  override fun present(request: AssistPendingConfirmation, onShown: () -> Unit) {
    presented += request
  }

  override fun showFallbackNotification(request: AssistPendingConfirmation) {
    fallbacks += request
  }

  override fun dismiss(request: AssistPendingConfirmation) {
    dismissed += request
  }
}

/**
 * I nomi del filo dell'assistenza (protocollo 3), come li scrive un'app: `AiAssistProtocol` dell'engine e' `internal`,
 * quindi le prove usano le stringhe del contratto pubblico (quelle che un'app vera manda).
 */
internal object Wire {
  const val METHOD_NEGOTIATE = "negotiate"
  const val METHOD_SCOPE = "assist_scope"
  const val METHOD_ASK = "assist_ask"
  const val METHOD_POLL = "assist_poll"
  const val METHOD_IMPORT = "assist_import"
  const val KEY_JSON = "json"
  const val TYPE_STATUS = "status"
  const val TYPE_TEXT = "text"
  const val TYPE_DONE = "done"
  const val CAP_UNTRUSTED = "assist_untrusted"
  /** La versione del contratto delle domande non fidate (`AiAssistExecutor.untrustedContract`, F8.123b). */
  const val UNTRUSTED_CONTRACT = 1
}

/**
 * Quanto dura una conferma nelle prove. È tempo vero: con 10 s, su una macchina carica la richiesta scadeva prima del tocco
 * (VM, 23/12: una prova da 35 s). Chi prova la scadenza si fa un broker suo, corto.
 */
internal const val CONFERMA_DI_PROVA_MILLIS = 120_000L
