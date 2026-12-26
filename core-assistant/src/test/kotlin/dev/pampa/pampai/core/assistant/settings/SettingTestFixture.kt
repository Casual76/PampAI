package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import java.io.File
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** F12.pampai.20b · Le porte finte di `imposta`: servizi, cataloghi, chat, memoria, app collegate e pagine, in memoria. */
internal class FakeSettingPorts : SettingPorts {
  val verified = mutableSetOf(ProviderId.GROQ, ProviderId.GEMINI, ProviderId.OPENROUTER)
  val catalogues = mutableMapOf(
    ProviderId.OPENROUTER to ModelCatalogue(
      chat = listOf(
        ModelInfo("meta/llama-free:free", "Llama Gratis", ModelKind.CHAT, free = true),
        ModelInfo("anthropic/costoso-1", "Costoso Uno", ModelKind.CHAT),
        ModelInfo("openai/caro-2", "Caro Due", ModelKind.CHAT),
      ),
      stt = emptyList(),
    ),
    ProviderId.GROQ to ModelCatalogue(chat = listOf(ModelInfo("llama-veloce", "Llama Veloce", ModelKind.CHAT, free = true)), stt = emptyList()),
  )
  val chosen = mutableSetOf<String>()
  val chats = mutableMapOf<Long, String>()
  var autoSave: Boolean? = true
  var forgotAll = 0
  val apps = mutableMapOf("com.example.posta" to "Posta di prova")
  val consents = mutableMapOf<String, AiAssistConsentState>()
  val forgotten = mutableListOf<String>()
  val cleared = mutableListOf<String?>()
  var notifications = true
  var trustable = setOf("evento_crea", "messaggio_prepara", "promemoria_crea")
  val opened = mutableListOf<Pair<String, Surface>>()
  val system = mutableListOf<Pair<String, Surface>>()
  var onSpendCap: (suspend (Int?) -> Boolean)? = null

  /** Quante volte qualcuno ha scritto qualcosa attraverso le porte: zero nei contesti vietati. */
  val writes = AtomicInteger(0)

  override suspend fun verifiedProviders(): Set<ProviderId> = verified.toSet()
  override suspend fun catalogue(provider: ProviderId): ModelCatalogue? = catalogues[provider]
  override suspend fun chosenModels(): Set<String> = chosen.toSet()
  override suspend fun chatChoice(conversationId: Long): String = chats[conversationId].orEmpty()
  override suspend fun setChatChoice(conversationId: Long, raw: String) {
    writes.incrementAndGet()
    if (raw.isEmpty()) chats.remove(conversationId) else chats[conversationId] = raw
  }
  override suspend fun memoryAutoSave(): Boolean? = autoSave
  override suspend fun setMemoryAutoSave(on: Boolean): Boolean {
    writes.incrementAndGet()
    if (autoSave == null) return false
    autoSave = on
    return true
  }
  override suspend fun forgetAllMemories(): Boolean {
    writes.incrementAndGet()
    forgotAll++
    return true
  }
  override fun knownApps(): Map<String, String> = apps.toMap()
  override fun appConsent(packageName: String): AiAssistConsentState? = consents[packageName] ?: AiAssistConsentState.NotAsked
  override fun setAppConsent(packageName: String, state: AiAssistConsentState): Boolean {
    writes.incrementAndGet()
    consents[packageName] = state
    return true
  }
  override suspend fun forgetApp(packageName: String): Boolean {
    writes.incrementAndGet()
    forgotten += packageName
    return true
  }
  override suspend fun clearAssistHistory(packageName: String?): Boolean {
    writes.incrementAndGet()
    cleared += packageName
    return true
  }
  override fun notificationsAllowed(): Boolean = notifications
  override fun trustableTools(): Set<String> = trustable
  override fun openSettingsPage(page: String, surface: Surface) {
    opened += page to surface
  }
  override fun openSystemPage(permission: String, surface: Surface): Boolean {
    system += permission to surface
    return true
  }

  override suspend fun setSpendCap(limit: Int?): Boolean {
    writes.incrementAndGet()
    return onSpendCap?.invoke(limit) ?: true
  }
}

/** Chi cancella le chat nelle prove: ricorda cosa gli e' stato chiesto e cancella davvero su Room. */
internal class RecordingCleanup(private val conversations: ConversationsRepository) : ConversationCleanup {
  val deleted = mutableListOf<Long>()
  var deletedAll = 0
  var snapshots = 0
  var beforeDeleteAll: suspend () -> Unit = {}
  var unsent = 0
  override fun unsentQuestions() = unsent
  override suspend fun deleteConversation(id: Long) {
    deleted += id
    conversations.delete(id)
  }
  override suspend fun historyIds(): Set<Long> {
    snapshots++
    return conversations.allIds()
  }
  override suspend fun deleteAll(chosen: Set<Long>) {
    deletedAll++
    beforeDeleteAll()
    conversations.deleteAll(chosen)
  }
}

/**
 * F12.pampai.20b · Il mondo delle prove di `imposta`: Room in memoria, le preferenze di PampAI e dell'engine (quelle del
 * processo: le prove leggono sempre il «prima» da li'), le impostazioni dell'IA in un file tutto loro, la personalita' e la
 * cronologia dei cambi in memoria, le porte finte. [ctx] costruisce il contesto vero degli strumenti.
 */
internal class SettingWorld(val confirm: ConfirmationOutcome = ConfirmationOutcome.CONFIRMED) : AutoCloseable {
  val app: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  // Fuori da cacheDir: «Elimina tutto» la svuota (2.0.2), e qui ci sono le impostazioni della prova.
  private val dir = File(app.filesDir, "imposta-${UUID.randomUUID()}").also { it.mkdirs() }
  val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).allowMainThreadQueries().build()
  val conversations = ConversationsRepository(app, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
  val pampai = PampaiSettingsStore(app)
  val ai = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") }))
  val engine = EngineSettingsStore(app, null)
  val rome: ZoneId = ZoneId.of("Europe/Rome")
  var now = 1_765_000_000_000L
  val personality = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined, zone = { rome }, clock = { now })
  val files = InMemorySettingChangesFiles()
  val changes = SettingChangesStore(files, Dispatchers.Unconfined)
  val ports = FakeSettingPorts().also { p ->
    p.onSpendCap = { limit -> pampai.setSpendCapDailyRequests(limit); true }
  }
  private val ids = AtomicInteger(0)
  val executor = SettingChangeExecutor(pampai, ai, engine, personality, changes, conversations, ports, { now }, { "c${ids.incrementAndGet()}" })
  val cleanup = RecordingCleanup(conversations).also { executor.cleanup = it }
  val tool = ImpostaTool()

  /** Quante volte il foglio di conferma e' stato chiesto, e con che parole. */
  val asked = mutableListOf<Pair<String, String?>>()

  override fun close() {
    db.close()
    scope.cancel()
    dir.deleteRecursively()
  }

  suspend fun chat(title: String = "Prova"): Long = conversations.createConversation(title, now)

  /** Una domanda nella chat [conversationId]: torna l'id del messaggio della risposta, dove va la card. */
  suspend fun answer(conversationId: Long, question: String = "Cambia un'impostazione"): Long =
    conversations.startTurn(conversationId, Anchor.Continue, question, AskMode.TEXT, emptyList(), now).assistantId

  fun ctx(
    conversationId: Long = 1L,
    messageId: Long? = null,
    surface: Surface = Surface.APP,
    mode: AskMode = AskMode.TEXT,
    temporary: Boolean = false,
    locked: Boolean = false,
    external: Boolean = false,
    rewrite: Boolean = false,
    untrusted: Boolean = false,
    priorOthersSource: String? = null,
    actionsEnabled: Boolean = true,
    question: String = "Cambia un'impostazione",
    quoted: String = "",
    executor: SettingChangeExecutor? = this.executor,
    attached: Boolean = false,
    /** Il cancello vero della chat al posto del foglio finto. */
    gate: PampaiConfirmationGate? = null,
    provider: dev.antigravity.fluidengine.ai.provider.ReadyProvider? = null,
    earlier: dev.pampa.pampai.core.assistant.tools.EarlierMessages = dev.pampa.pampai.core.assistant.tools.EarlierMessages(),
  ) = PampaiToolContext(
    app, rome, Locale.ITALIAN, { now }, surface, mode, actionsEnabled,
    gate ?: PampaiConfirmationGate(AiConfirmationGate(timeoutMillis = 1_000), pampai), MemoryRepository(db.memories()), conversations,
    pampai, AiHttp("test"), provider, ModelCapabilities(false, false), conversationId,
    permissions = PermissionGate(app), reminders = ReminderRepository(app, db.reminders()), fluidify = FluidifyClient(app),
    usage = UsageRepository(db.usageEvents()), aiSettings = ai,
    temporary = temporary, userQuestion = question, quotedText = quoted, locked = locked, fromExternalApp = external, untrustedInput = untrusted,
    confirmOverride = if (gate != null) null else { _, title, detail -> asked += title to detail; confirm },
    personality = personality, messageId = messageId, rewrite = rewrite, priorOthersSource = priorOthersSource,
    settingChanges = executor, attachedContent = attached, earlier = earlier,
  )

  /** Una lettura fatta nel turno ([name] e, per le app collegate, il pacchetto). */
  fun read(name: String, app: String? = null, ok: Boolean = true) = PampaiToolTrace(name, "{}", 5L, ok, 100, "testo letto", app, ToolOutcome.COMPLETED)

  suspend fun impose(
    ctx: PampaiToolContext,
    key: String,
    value: String? = null,
    scope: String? = null,
    action: String? = null,
    reason: String? = null,
  ): ToolOutput = tool.run(args(key, value, scope, action, reason), ctx)
}

internal fun args(key: String, value: String? = null, scope: String? = null, action: String? = null, reason: String? = null): JsonObject =
  buildJsonObject {
    put("chiave", key)
    value?.let { put("valore", it) }
    scope?.let { put("ambito", it) }
    action?.let { put("azione", it) }
    reason?.let { put("motivo", it) }
  }

internal fun ToolOutput.refused(): Boolean = text.startsWith("rifiutato") && result?.outcome == ToolOutcome.ERROR

/** Il turno si e' fermato al tocco negato o scaduto (`confirmSafety`). */
internal fun ToolOutput.notConfirmed(): Boolean = result?.error?.code == "confirmation_not_granted"
