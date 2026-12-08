package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

/**
 * F12.pampai.4a1 · Il contesto degli strumenti di una domanda di un'altra app: la superficie [Surface.ASSIST], **nessuna
 * azione** di serie ([PampaiToolContext.actionsEnabled] falso; F12.pampai.4d: vero solo per le scritture confermate
 * dell'app che chiede, col sì chiesto da [PampaiToolContext.confirmOverride]), da un'altra app, temporanea (niente da ricordare), il
 * segno non fidato dalla domanda, **niente schermo** (PA-21), nessuna conversazione (id -1), nessuna ricerca web del
 * fornitore (si passa dagli strumenti ammessi dalla tabella), mai «telefono bloccato».
 *
 * Il contesto porta ancora i depositi di PampAI (memoria, conversazioni) perche' il tipo li vuole: gli strumenti che li
 * usano non passano mai la tabella ([AssistToolTable]), quindi da una domanda di un'app non si raggiungono.
 */
class AssistToolContexts @Inject constructor(
  @ApplicationContext private val context: Context,
  private val gate: PampaiConfirmationGate,
  private val memory: MemoryRepository,
  private val conversations: ConversationsRepository,
  private val settings: PampaiSettingsStore,
  private val http: AiHttp,
  private val permissions: PermissionGate,
  private val reminders: ReminderRepository,
  private val fluidify: FluidifyClient,
  private val usage: UsageRepository,
  private val aiSettings: AiSettingsStore,
  private val variant: PampaiVariant,
) {
  fun create(
    call: AiAssistCall,
    provider: ReadyProvider?,
    summary: String,
    connected: Set<String>,
    /** C1: la lingua gia' controllata ([AssistExecutor.safeLanguage]), la stessa della domanda e del sistema. */
    language: String = AssistExecutor.safeLanguage(call.language),
    /** F12.pampai.4d: le scritture confermate dell'app che chiede (solo domande fidate, in primo piano, senza chat). */
    actionsEnabled: Boolean = false,
    /** F12.pampai.4d: il sì passa dal broker delle domande delle app, mai dal cancello della chat. */
    confirmOverride: (suspend (String, String, String?) -> ConfirmationOutcome)? = null,
  ): PampaiToolContext = PampaiToolContext(
    app = context,
    zone = ZoneId.systemDefault(),
    locale = Locale.getDefault(),
    now = System::currentTimeMillis,
    surface = Surface.ASSIST,
    mode = AskMode.TEXT,
    actionsEnabled = actionsEnabled,
    gate = gate,
    memory = memory,
    conversations = conversations,
    settings = settings,
    http = http,
    provider = provider,
    deepCapabilities = provider?.let { it.capabilities(it.model(ModelTier.DEEP)) } ?: ModelCapabilities.TEXT_ONLY,
    conversationId = NO_CONVERSATION,
    language = language,
    capabilitiesSummary = { summary },
    screen = null,
    permissions = permissions,
    reminders = reminders,
    fluidify = fluidify,
    usage = usage,
    aiSettings = aiSettings,
    connectedPackages = { connected },
    temporary = true,
    webSearchViaProvider = false,
    variant = variant,
    userQuestion = "",
    locked = false,
    fromExternalApp = true,
    untrustedInput = call.untrusted,
    confirmOverride = confirmOverride,
  )

  companion object {
    /** Nessuna conversazione: una domanda di un'app non ne apre. */
    const val NO_CONVERSATION = -1L
  }
}
