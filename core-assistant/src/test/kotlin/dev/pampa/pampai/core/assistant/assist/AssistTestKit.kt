package dev.pampa.pampai.core.assistant.assist

import dev.pampa.pampai.core.assistant.wireText
import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteCategoryInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPrompt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.memory.EngineHarness
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject

/** L'app che chiede nelle prove: Fluid Weather, nella tabella di serie dell'engine (answer, tools, page). */
internal const val CALLER = "dev.pampa.fluidweather"
internal const val CALLER_LABEL = "Fluid Weather"
internal const val CALLER_AUTH = "dev.pampa.fluidweather.ai.tools"

/** Un'altra app Pampa collegata, che non chiede. */
internal const val OTHER = "dev.antigravity.fluidtransit"
internal const val OTHER_AUTH = "dev.antigravity.fluidtransit.ai.tools"

/** Il nome degli strumenti delle due app finte: `meteo_*` di chi chiede, `bus_*` dell'altra. */
internal const val CALLER_READ = "meteo_leggi"
internal val CALLER_WRITES = setOf("meteo_salva", "meteo_invia", "meteo_scarica")
internal const val OTHER_READ = "bus_leggi"
internal val OTHER_WRITES = setOf("bus_salva", "bus_invia", "bus_scarica")

/** Le chiamate attraverso il confine, finte: ricordano cosa e' partito e con quale identita'. */
internal class FakeBridge(
  private val reply: String = "dato di prova",
  private val parts: List<RemotePart> = emptyList(),
) : BridgeCalls {
  val runs = CopyOnWriteArrayList<Pair<String, String>>()
  val described = CopyOnWriteArrayList<String>()
  @Volatile var beforeReply: suspend () -> Unit = {}

  override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? {
    described += name
    return "Titolo di $name" to null
  }

  override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult {
    runs += name to requestId
    beforeReply()
    return RemoteResult.Done("$reply ($name)", false, parts)
  }

  override suspend fun status(authority: String, jobId: String): RemoteResult = RemoteResult.Error("nessun lavoro")

  override suspend fun cancel(authority: String, jobId: String) = Unit

  override fun readPart(part: RemotePart): ByteArray = byteArrayOf(1, 2, 3, 4)
}

/** Il cliente dei tool remoti: tiene i contesti che vede (per le prove della superficie). */
internal class ContextHost : RemoteToolHost<PampaiToolContext> {
  val seen = CopyOnWriteArrayList<PampaiToolContext>()

  override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? =
    ToolOutput.error("conferma non prevista nelle prove")

  override fun language(ctx: PampaiToolContext): String {
    seen += ctx
    return "it"
  }

  override fun actionsEnabled(ctx: PampaiToolContext): Boolean = ctx.actionsEnabled
}

private fun info(name: String, action: Boolean = false, confirm: Boolean = false, long: Boolean = false) =
  RemoteToolInfo(name, "base", "strumento $name", Schema.obj(emptyMap()), needsConfirmation = confirm, longRunning = long, action = action)

/** Un'app collegata con una lettura e tre modi di scrivere (azione, conferma, lavoro lungo). */
internal fun appSet(
  packageName: String,
  authority: String,
  domain: String,
  label: String,
  bridge: BridgeCalls,
  host: RemoteToolHost<PampaiToolContext> = ContextHost(),
): RemoteToolSet<PampaiToolContext> = RemoteToolSet.of(
  bridge,
  RemoteCatalog(
    protocol = 2,
    authority = authority,
    packageName = packageName,
    appId = packageName,
    domain = domain,
    appLabel = label,
    appVersion = "1.0",
    hint = "prova",
    vocabulary = emptyList(),
    categories = listOf(RemoteCategoryInfo(domain, label, "prova")),
    groups = listOf(RemoteGroupInfo("base", "base", "le letture", domain, null, loadsWithCategory = true, action = false)),
    tools = listOf(info("leggi"), info("salva", action = true), info("invia", confirm = true), info("scarica", long = true)),
  ),
  host,
)

/** Le due app collegate e il catalogo vero di PampAI (gli strumenti locali di serie) montato con loro. */
internal class TwoApps(
  val callerBridge: FakeBridge = FakeBridge("meteo di prova"),
  val otherBridge: FakeBridge = FakeBridge("orari di prova"),
  val callerHost: ContextHost = ContextHost(),
) {
  val callerSet = appSet(CALLER, CALLER_AUTH, "meteo", "Meteo di prova", callerBridge, callerHost)
  val otherSet = appSet(OTHER, OTHER_AUTH, "bus", "Bus di prova", otherBridge)
  val holder = RegistryHolder(PampaiVariant.Release).apply { setRemote(listOf(callerSet, otherSet)) }

  /** I nomi degli strumenti locali di PampAI (telefono, memoria, web...), senza le app. */
  val localNames: Set<String> = RegistryHolder(PampaiVariant.Release).catalog.value.registry.tools.map { it.name }.toSet()
}

private val requestCounter = AtomicInteger()

/** Una domanda accettata dall'ospite, come la riceve l'esecutore (il turno gia' incorniciato dall'engine). */
internal fun assistCall(
  text: String = "Che tempo fa domani a Pisa?",
  tools: String = AiAssistRequest.ToolsCaller,
  untrusted: Boolean = false,
  page: AiAssistPage? = null,
  history: String? = null,
  task: AiAssistTask = AiAssistTask.answer(text),
  prompt: AiAssistPrompt? = AiAssistWriting.promptV3(task, page, untrusted),
  authority: String? = CALLER_AUTH,
  timeoutMillis: Long = 30_000L,
  language: String = "it",
  caller: String = CALLER,
  callerLabel: String = CALLER_LABEL,
): AiAssistCall = AiAssistCall(
  requestId = "req-prova-${requestCounter.incrementAndGet()}",
  caller = AiAssistCaller(caller, callerLabel, authority),
  task = task,
  page = page,
  tools = tools,
  language = language,
  timeoutMillis = timeoutMillis,
  history = history,
  prompt = prompt,
  untrusted = untrusted,
)

/** Il sink che ricorda tutto, nell'ordine. `status` (deprecato) non deve arrivare mai. */
internal class RecordingSink : AiAssistSink {
  val events = CopyOnWriteArrayList<String>()
  private val buffer = StringBuilder()
  val text: String get() = synchronized(buffer) { buffer.toString() }

  @Deprecated("solo per vedere che non arriva")
  override fun status(line: String, app: String?) {
    events += "status"
  }

  override fun thinking(summary: String?) {
    events += "thinking"
  }

  override fun tool(name: String, app: String?, appName: String?) {
    events += "tool:$name:$app:$appName"
  }

  /** Gira dentro [text], prima di registrare il pezzo (per tenere fermo chi raccoglie gli stati). */
  @Volatile var onText: (String) -> Unit = {}

  override fun text(delta: String) {
    onText(delta)
    synchronized(buffer) { buffer.append(delta) }
    events += "text"
  }

  override fun receipt(receipt: AiAssistReceipt) {
    events += "receipt"
  }
}

/** Un fornitore finto scriptabile per l'esecutore (niente rete): ricorda ogni richiesta. */
internal class FakeModel(id: ProviderId = ProviderId.GROQ) {
  val requests = CopyOnWriteArrayList<ChatRequest>()
  val completes = AtomicInteger()

  @Volatile var stream: suspend (ChatRequest) -> List<ChatDelta> = { listOf(text("Risposta di prova."), finish()) }

  /** Gira dentro `complete`, per avanzare l'orologio dopo il riepilogo storia nei test `forceFinal`. */
  @Volatile var onComplete: suspend (ChatRequest) -> Unit = {}

  /** Gira dentro la raccolta dello stream, quindi nella coroutine dell'esecutore. */
  @Volatile var onStream: suspend (ChatRequest) -> Unit = {}

  /** Gira dopo l'emissione dei pezzi di [stream], prima di [failAfter], per sospendere lo stream a meta'. */
  @Volatile var afterStream: (suspend (ChatRequest) -> Unit)? = null

  /** Se c'e', l'errore che rompe lo stream **dopo** i pezzi di [stream] (una rete che cade a meta'). */
  @Volatile var failAfter: (() -> Throwable)? = null

  val provider: ChatProvider = mockk<ChatProvider>().also { p ->
    every { p.id } returns id
    coEvery { p.complete(any()) } coAnswers {
      val req = firstArg<ChatRequest>()
      completes.incrementAndGet()
      onComplete(req)
      ChatTurn(Message.Assistant("risposta di riserva"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
    }
    every { p.stream(any()) } answers {
      val req = firstArg<ChatRequest>()
      requests += req
      flow {
        onStream(req)
        stream(req).forEach { emit(it) }
        afterStream?.invoke(req)
        failAfter?.let { throw it() }
      }
    }
  }

  val ready = ReadyProvider(provider, "chat-finto", "deep-finto", "router-finto")

  /** Tutto il testo mandato al modello nella richiesta [index]. */
  fun sent(index: Int): String = requests[index].messages.wireText()

  companion object {
    fun text(value: String): ChatDelta = EngineHarness.text(value)
    fun finish(): ChatDelta = EngineHarness.finish()
    fun toolCall(name: String): List<ChatDelta> = EngineHarness.toolCall(name)
    fun callThenAnswer(tool: String, answer: String): suspend (ChatRequest) -> List<ChatDelta> = EngineHarness.callThenAnswer(tool, answer)
  }
}

/** L'esecutore vero su un database vero, col fornitore finto e il coordinatore della spesa di PampAI. */
internal class ExecutorKit(
  val context: Context,
  val db: PampaiDatabase,
  scope: CoroutineScope,
  val apps: TwoApps = TwoApps(),
  val model: FakeModel = FakeModel(),
  providers: (suspend () -> List<ReadyProvider>)? = null,
  budgets: RuntimeBudgetCoordinator? = null,
  /** Il catalogo montato, se non e' quello delle due app finte ([apps]). */
  catalog: (() -> dev.pampa.pampai.core.assistant.tools.MountedCatalog)? = null,
  /** F12.pampai.4b: le chat dei file (protocollo 4), se la prova le usa. */
  files: dev.pampa.pampai.core.assistant.assist.files.AssistFileTurns? = null,
  clock: () -> Long = System::currentTimeMillis,
  /** F12.pampai.4d: il broker del sì (di serie senza superficie, come nell'esecutore). */
  val confirmations: AssistConfirmationBroker = AssistConfirmationBroker(
    AssistConfirmationPresenter.None,
    AssistConfirmationBroker.DEFAULT_TIMEOUT_MILLIS,
    AssistConfirmationBroker.DEFAULT_FALLBACK_DELAY_MILLIS,
  ),
) {
  val harness = EngineHarness(context, db, scope)
  val settingsStore: AiSettingsStore = mockk<AiSettingsStore>().also { s ->
    coEvery { s.current() } returns AiSettings(enabled = true)
  }
  val freeOnly = FreeOnlyGuard(settingsStore)
  val budgets: RuntimeBudgetCoordinator = budgets ?: RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly)
  val contexts = AssistToolContexts(
    context, harness.gate, harness.memory, harness.conversations, harness.appSettings, AiHttp("test"),
    PermissionGate(context), ReminderRepository(context, db.reminders()), FluidifyClient(context),
    UsageRepository(db.usageEvents()), settingsStore, PampaiVariant.Release,
  )
  val executor = AssistExecutor(
    catalog = catalog ?: { apps.holder.catalog.value },
    providers = providers ?: { listOf(model.ready) },
    settings = { settingsStore.current() },
    budgets = this.budgets,
    usage = AssistUsage(db.usageEvents()),
    contexts = contexts,
    clock = clock,
    files = files,
    confirmations = confirmations,
  )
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
  const val KEY_JSON = "json"
  const val TYPE_STATUS = "status"
  const val TYPE_TEXT = "text"
  const val TYPE_DONE = "done"
  const val CAP_UNTRUSTED = "assist_untrusted"
  /** La versione del contratto delle domande non fidate (`AiAssistExecutor.untrustedContract`, F8.123b). */
  const val UNTRUSTED_CONTRACT = 1
}
