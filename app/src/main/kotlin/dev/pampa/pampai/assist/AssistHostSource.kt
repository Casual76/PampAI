package dev.pampa.pampai.assist

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto
import dev.pampa.pampai.core.assistant.assist.foto.ModelliFoto
import dev.pampa.pampai.core.assistant.assist.foto.RiepilogoConsensoFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * F12.pampai.4a1 · Da dove [PampaiAssistHost] e [AssistGateActivity] prendono l'ospite dell'assistenza: l'applicazione.
 * In PampAI e' [dev.pampa.pampai.PampaiApplication], che lo prende dal grafo di Hilt ([AssistHostEntryPoint]); nelle
 * prove un'applicazione finta, senza Hilt.
 */
interface AssistHostSource {
  /** L'ospite del processo, uno solo ([PampaiAssistHosting.host]). */
  fun assistHost(): AiAssistHost

  /** Prima degli extra, senza aspettare l'archivio. */
  fun consentPolicy() = assistHost().policy
  suspend fun basicConsentHost(): AiAssistHost = assistHost()
  suspend fun consentHost(): AiAssistHost? = assistHost()

  /** Una proposta di ricordo da un'altra app (`AiMemoryProtocol`), alla cassetta dei ricordi di F12.pampai.3. */
  suspend fun assistMemory(method: String, json: String, caller: AiMemoryCaller): String

  /** Sol #3: azzera eventuali residui di ammissione sul filo Binder all'ingresso di una nuova chiamata del provider. */
  fun clearAssistThreadAdmission() = Unit

  /**
   * F12.pampai.19 · L'archivio delle conversazioni importate dalle altre app (`assist_import`, P-04); null: PampAI non
   * annuncia l'import in `negotiate` e risponde `import_unsupported`. Non apre il database (PA-22).
   */
  fun assistChatImporter(): AiAssistChatImporter? = null

  /**
   * F12.pampai.4d · Il broker del sì delle scritture confermate delle altre app: [AssistConfirmActivity] e
   * [AssistConfirmActionReceiver] lo leggono nello stesso processo (negli `Intent` solo l'id e il gettone). Null: nessuna
   * conferma si puo' mostrare, e la finestra o il tasto della notifica non fanno niente.
   */
  fun assistConfirmations(): AssistConfirmationBroker? = null

  /**
   * F12.pampai.5a · I fogli delle scelte della trascrizione lunga ([TranscribeChoiceActivity]); null: PampAI non ha la
   * trascrizione e il foglio si chiude senza mostrare niente.
   */
  fun transcribeChoices(): TranscribeChoices? = null

  /** F12.pampai.27a · L'ospite della modifica delle foto (per `claimConfirmation` in [ConfermaFotoActivity]). */
  fun photoEditHost(): AiAssistImageEditHost? = null

  /** F12.pampai.27a · Le attese del sì della modifica delle foto (senza aprire il database). */
  fun photoConfirmations(): ConfermeFoto? = null

  /** F12.pampai.27a · Il presentatore reale di Android per le conferme delle foto. */
  fun photoAlerts(): AvvisiFoto? = null

  /** F12.pampai.27a · La scelta verificata del modello foto per il primo consenso (letta fuori dal filo principale). */
  suspend fun photoConsentSummary(): RiepilogoConsensoFoto? = null

  /** Il tema scelto in PampAI, per le finestre sopra le altre app ([FinestraActivity]): chiaro o scuro come l'app. */
  fun themeSettings(): Flow<EngineSettings> = flowOf(EngineSettings())

  /** F12.pampai.27a (A6) · Vero nelle varianti di prova (`debug` e `prova`), iniettabile nelle prove. */
  fun isTestVariant(): Boolean = BuildConfig.TEST_VARIANT
}

/** L'ospite dal grafo di Hilt, per il provider (che Hilt non inietta) e per l'Activity di passaggio. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistHostEntryPoint {
  fun hosting(): PampaiAssistHosting

  /** F12.pampai.4d: il broker del sì delle domande delle app (non apre il database). */
  fun confirmations(): AssistConfirmationBroker

  /** F12.pampai.27a: scelta del modello foto, pigra e letta solo su IO dopo `DataStartup.usable`. */
  fun photoModels(): dagger.Lazy<ModelliFoto>

  /** F12.pampai.27a: stesso singleton [AvvisiFoto] usato da `OspiteFoto` come `PresentatoreFoto`. */
  fun photoAlerts(): AvvisiFoto
}
