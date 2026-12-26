package dev.pampa.pampai.core.assistant.tools

import android.content.Context
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Da dove e' partita la domanda: la chat dell'app, l'overlay di sistema sopra un'altra app, o (F12.pampai.4a1)
 * un'altra app Pampa che chiede ad Aria attraverso l'ospite dell'assistenza ([ASSIST]): una strada a parte, effimera,
 * che non tocca la chat dell'utente.
 */
enum class Surface { APP, SESSION, ASSIST }

/** Il tool che la domanda ha fatto partire deve dire dove sta girando: il suo nome per il cancello. */
const val ACTIONS_OFF = "Le azioni sono disattivate. Puoi abilitarle nelle impostazioni di PampAI."

/**
 * Quello che i messaggi di prima, ancora in vista, hanno portato nel discorso: chi usa un indirizzo nuovo o chiede una conferma
 * deve saperlo anche se in questa risposta non si e' letto niente.
 */
class EarlierMessages(
  /** Da dove veniva l'ultima lettura («una pagina web», «una mail»); null se non si era letto niente. */
  val readSource: String? = null,
  /** Vero se gli allegati in vista sono tutti di un messaggio precedente. */
  val attached: Boolean = false,
  /** Vero se una domanda in vista era un testo condiviso e non confermato. */
  val shared: Boolean = false,
  /** Le domande, coi testi che la persona ha condiviso, e le pagine lette: gli indirizzi scritti li' sono gia' comparsi. */
  val texts: List<String> = emptyList(),
  /** Le pagine web fonti delle risposte. */
  val addresses: List<String> = emptyList(),
)

/**
 * Un'azione che ne ripete forse una partita prima che la risposta si fermasse: la persona deve saperlo prima che parta. Sta
 * nel contesto della chiamata; il foglio che lo strumento mostra gia' da se' ci aggiunge [line], altrimenti
 * [PampaiToolContext.confirmRepeat] ne mostra uno con [title] e [detail].
 */
class RepeatNotice(val title: String, val detail: String, val line: String) : AbstractCoroutineContextElement(Key) {
  @Volatile internal var shown = false

  companion object Key : CoroutineContext.Key<RepeatNotice>
}

/**
 * Cosa un tool puo' toccare mentre gira: il telefono, l'ora, la memoria, le conversazioni, le
 * impostazioni, il cancello delle conferme, il provider in uso (per le sotto-chiamate, come la
 * ricerca web). Costruito per ogni domanda dall'engine di PampAI. Le parti che arrivano con le
 * fasi dopo (schermo, musica, app collegate) si aggiungono qui, con un default nullo.
 */
class PampaiToolContext private constructor(
  val app: Context,
  val zone: ZoneId,
  val locale: Locale,
  val now: () -> Long,
  val surface: Surface,
  val mode: AskMode,
  val actionsEnabled: Boolean,
  private val gateProvider: () -> PampaiConfirmationGate,
  private val memoryProvider: () -> MemoryRepository,
  private val conversationsProvider: () -> ConversationsRepository,
  val settings: PampaiSettingsStore,
  private val httpProvider: () -> AiHttp,
  /** Il provider che sta rispondendo: i tool che fanno una chiamata a parte (ricerca web) usano lui. */
  val provider: ReadyProvider?,
  /** Cosa il modello profondo del provider in uso sa prendere: decide la forma di un allegato. */
  val deepCapabilities: ModelCapabilities,
  val conversationId: Long,
  val language: String,
  /** Le righe su cosa sa fare Aria, per il tool `aiuto`: le scrive chi costruisce il registry. */
  val capabilitiesSummary: () -> String,
  /** Lo schermo sotto la sessione di sistema (screenshot, testo, app in primo piano); null nella chat dell'app. */
  val screen: ScreenContextStore?,
  /** I permessi Android chiesti al volo dai tool del telefono. */
  private val permissionsProvider: () -> PermissionGate,
  private val remindersProvider: () -> ReminderRepository,
  private val fluidifyProvider: () -> FluidifyClient,
  private val usageProvider: () -> UsageRepository,
  /** Le impostazioni dell'assistente dell'engine (servizi, modelli, azioni), per `impostazioni_pampai`. */
  private val aiSettingsProvider: () -> AiSettingsStore,
  /** I pacchetti collegati via bridge (Fase B): vuoto finche' non c'e' il bridge. */
  val connectedPackages: () -> Set<String>,
  /**
   * La conversazione di adesso e' una chat temporanea: sparisce quando la si lascia, quindi non
   * puo' lasciare tracce altrove. Chi scrive fuori dalla conversazione (`ricorda`) si ferma qui.
   */
  val temporary: Boolean,
  /** La ricerca web passa dal provider (flag remoto `web_search`); spento, si va dritti al motore pubblico. */
  val webSearchViaProvider: Boolean,
  /** Che build e' questa: nella PampAI di prova le scritture locali verso app vere sono spente (PA-24). */
  val variant: PampaiVariant,
  /**
   * Quello che ha scritto la persona in questo turno, senza il testo di altri che cita (`AssistantRequest.words`): da qui si
   * decide che cosa ha chiesto lei. Vuoto se non ha scritto niente.
   */
  val userQuestion: String,
  /**
   * Il messaggio col testo di un'altra app che la persona ha condiviso; vuoto se non ce n'è. Dice solo quali indirizzi sono già
   * comparsi ([addresses]), mai che cosa ha chiesto la persona.
   */
  private val quotedText: String,
  /** Telefono bloccato: nessuna lettura o scrittura di memoria. */
  val locked: Boolean,
  /** PA-21 / D9 = A: domanda arrivata da un'altra app. */
  val fromExternalApp: Boolean,
  /** Vero se l'input del turno viene da una condivisione non confermata o contenuto esterno non fidato. */
  val untrustedInput: Boolean,
  /**
   * F12.pampai.4d · Chi chiede il sì al posto del cancello della chat ([gate]): le domande delle altre app
   * ([Surface.ASSIST]) passano dal loro broker, isolato dalla chat di PampAI e **senza** le azioni fidate. Null (di serie)
   * nella chat e nella sessione di sistema: niente cambia.
   */
  val confirmOverride: (suspend (tool: String, title: String, detail: String?) -> ConfirmationOutcome)?,
  /**
   * F12.pampai.20a · La cassaforte della personalita' di Aria (`aggiorna_personalita`). Null dove non serve: le domande delle
   * altre app (PA-21), i comandi rapidi, le prove che non la toccano. Senza, lo strumento rifiuta.
   */
  val personality: dev.pampa.pampai.core.assistant.personality.PersonalityStore?,
  /** F12.pampai.20a · Il messaggio della risposta in corso: la card «Ho cambiato la mia personalità» va li', subito. */
  val messageId: Long?,
  /** F12.pampai.20a · Vero in un turno di «Rigenera ▾» (una riscrittura): niente scritture, come per le azioni. */
  val rewrite: Boolean,
  /**
   * F12.pampai.20a (N1) · Se uno scambio precedente ancora nella finestra di storia (`longHistory = true`) ha letto mail o
   * messaggi di altri, porta qui la sua etichetta («una mail», «le notifiche»…) per mantenere attivo DC-18 anche al turno dopo.
   */
  val priorOthersSource: String?,
  /**
   * F12.pampai.20b · Chi applica e annulla i cambi di `imposta` (e legge i valori per `impostazioni_pampai`). Null dove non
   * serve: le domande delle altre app (PA-21), i comandi rapidi, le prove che non lo toccano. Senza, `imposta` rifiuta.
   */
  val settingChanges: dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor?,
  /** Vero se alla domanda (o a quella prima, ancora in vista) sono allegati file o foto: è contenuto letto nel turno. */
  val attachedContent: Boolean,
  /** Che cosa avevano letto i messaggi di prima ancora in vista. */
  val earlier: EarlierMessages,
) {
  constructor(
    app: Context,
    zone: ZoneId,
    locale: Locale,
    now: () -> Long,
    surface: Surface,
    mode: AskMode,
    actionsEnabled: Boolean,
    gate: PampaiConfirmationGate,
    memory: MemoryRepository,
    conversations: ConversationsRepository,
    settings: PampaiSettingsStore,
    http: AiHttp,
    provider: ReadyProvider?,
    deepCapabilities: ModelCapabilities,
    conversationId: Long,
    language: String = "it",
    capabilitiesSummary: () -> String = { "" },
    screen: ScreenContextStore? = null,
    permissions: PermissionGate,
    reminders: ReminderRepository,
    fluidify: FluidifyClient,
    usage: UsageRepository,
    aiSettings: AiSettingsStore,
    connectedPackages: () -> Set<String> = { emptySet() },
    temporary: Boolean = false,
    webSearchViaProvider: Boolean = true,
    variant: PampaiVariant = PampaiVariant.Release,
    userQuestion: String = "",
    quotedText: String = "",
    locked: Boolean = false,
    fromExternalApp: Boolean = false,
    untrustedInput: Boolean = false,
    confirmOverride: (suspend (tool: String, title: String, detail: String?) -> ConfirmationOutcome)? = null,
    personality: dev.pampa.pampai.core.assistant.personality.PersonalityStore? = null,
    messageId: Long? = null,
    rewrite: Boolean = false,
    priorOthersSource: String? = null,
    settingChanges: dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor? = null,
    attachedContent: Boolean = false,
    earlier: EarlierMessages = EarlierMessages(),
  ) : this(
    app = app,
    zone = zone,
    locale = locale,
    now = now,
    surface = surface,
    mode = mode,
    actionsEnabled = actionsEnabled,
    gateProvider = { gate },
    memoryProvider = { memory },
    conversationsProvider = { conversations },
    settings = settings,
    httpProvider = { http },
    provider = provider,
    deepCapabilities = deepCapabilities,
    conversationId = conversationId,
    language = language,
    capabilitiesSummary = capabilitiesSummary,
    screen = screen,
    permissionsProvider = { permissions },
    remindersProvider = { reminders },
    fluidifyProvider = { fluidify },
    usageProvider = { usage },
    aiSettingsProvider = { aiSettings },
    connectedPackages = connectedPackages,
    temporary = temporary,
    webSearchViaProvider = webSearchViaProvider,
    variant = variant,
    userQuestion = userQuestion,
    quotedText = quotedText,
    locked = locked,
    fromExternalApp = fromExternalApp,
    untrustedInput = untrustedInput,
    confirmOverride = confirmOverride,
    personality = personality,
    messageId = messageId,
    rewrite = rewrite,
    priorOthersSource = priorOthersSource,
    settingChanges = settingChanges,
    attachedContent = attachedContent,
    earlier = earlier,
  )

  val gate: PampaiConfirmationGate get() = gateProvider()
  val memory: MemoryRepository get() = memoryProvider()
  val conversations: ConversationsRepository get() = conversationsProvider()
  val http: AiHttp get() = httpProvider()
  val permissions: PermissionGate get() = permissionsProvider()
  val reminders: ReminderRepository get() = remindersProvider()
  val fluidify: FluidifyClient get() = fluidifyProvider()
  val usage: UsageRepository get() = usageProvider()
  val aiSettings: AiSettingsStore get() = aiSettingsProvider()
  private val traceList = java.util.Collections.synchronizedList(mutableListOf<PampaiToolTrace>())
  private val memoryNoticeList = java.util.Collections.synchronizedList(mutableListOf<AiMemoryNotice>())
  private val personalityNoticeList =
    java.util.Collections.synchronizedList(mutableListOf<dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice>())
  private val personalityChanges = java.util.concurrent.atomic.AtomicInteger(0)
  private val personalityAttempts = java.util.concurrent.atomic.AtomicInteger(0)
  private val personalityMutex = Mutex()
  private val settingNoticeList =
    java.util.Collections.synchronizedList(mutableListOf<dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice>())
  private val settingChanges20b = java.util.concurrent.atomic.AtomicInteger(0)
  private val settingAttempts = java.util.concurrent.atomic.AtomicInteger(0)
  private val settingsMutex = Mutex()
  private val afterTurnList = java.util.Collections.synchronizedList(mutableListOf<suspend () -> Unit>())
  private val deletesCurrent = java.util.concurrent.atomic.AtomicBoolean(false)

  /** Le chiamate agli strumenti di questa domanda, nell'ordine in cui sono finite. */
  val traces: List<PampaiToolTrace> get() = synchronized(traceList) { traceList.toList() }

  /**
   * F12.pampai.7a (B7, P-41) · Le fonti di questa risposta (pagine web, app, luogo), raccolte dagli strumenti mentre girano:
   * thread-safe, deduplicate, con i tetti. Si leggono isolate con [answerSources].
   */
  val sources: dev.pampa.pampai.core.assistant.sources.AnswerSourceCollector =
    dev.pampa.pampai.core.assistant.sources.AnswerSourceCollector()

  /**
   * F12.pampai.7a · Le fonti che questa risposta puo' salvare e mostrare: niente per le domande delle altre app (PA-21,
   * AI-52: [fromExternalApp] o [Surface.ASSIST]); a telefono bloccato ([locked]) solo le pagine web, mai app o luogo.
   */
  val answerSources: dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
    get() = dev.pampa.pampai.core.assistant.sources.AnswerSources.isolate(
      sources.snapshot(),
      external = fromExternalApp || surface == Surface.ASSIST,
      locked = locked || untrustedInput,
    )

  /** Gli indirizzi già comparsi, qui e nei messaggi di prima: `leggi_pagina` e `apri_url` li usano senza chiedere. */
  val addresses: dev.pampa.pampai.core.assistant.tools.web.TurnAddresses by lazy {
    dev.pampa.pampai.core.assistant.tools.web.TurnAddresses(userQuestion).also { seen ->
      seen.addText(quotedText)
      earlier.addresses.forEach(seen::add)
      earlier.texts.forEach(seen::addText)
    }
  }

  /** Gli avvisi della memoria prodotti dagli strumenti in questo turno (`ricorda`). */
  val memoryNotices: List<AiMemoryNotice> get() = synchronized(memoryNoticeList) { memoryNoticeList.toList() }

  fun trace(trace: PampaiToolTrace) {
    traceList += trace
  }

  fun addMemoryNotice(notice: AiMemoryNotice) {
    memoryNoticeList += notice
  }

  /** F12.pampai.20a · Le card «Ho cambiato la mia personalità» di questo turno (gia' scritte sul messaggio, se c'e'). */
  val personalityNotices: List<dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice>
    get() = synchronized(personalityNoticeList) { personalityNoticeList.toList() }

  fun addPersonalityNotice(notice: dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice) {
    personalityNoticeList += notice
  }

  /** F12.pampai.20a · Quanti cambi di personalita' sono stati applicati in questa risposta (al piu' uno). */
  val personalityChangesInTurn: Int get() = personalityChanges.get()

  fun markPersonalityChange() {
    personalityChanges.incrementAndGet()
  }

  /** F12.pampai.20a · Un tentativo di cambio in piu' in questa risposta; torna quanti ce ne sono stati con questo. */
  fun countPersonalityAttempt(): Int = personalityAttempts.incrementAndGet()

  /** F12.pampai.20a (B3) · Serializza controllo e scrittura di `aggiorna_personalita` su chiamate parallele nello stesso giro. */
  suspend fun <T> withPersonalityLock(block: suspend () -> T): T = personalityMutex.withLock { block() }

  /** F12.pampai.20b · Le card «Ho cambiato un'impostazione» di questo turno (gia' scritte sul messaggio, se c'e'). */
  val settingNotices: List<dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice>
    get() = synchronized(settingNoticeList) { settingNoticeList.toList() }

  fun addSettingNotice(notice: dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice) {
    settingNoticeList += notice
  }

  /** F12.pampai.20b · Quanti cambi di impostazione sono partiti in questa risposta (al piu' tre). */
  val settingChangesInTurn: Int get() = settingChanges20b.get()

  fun markSettingChange() {
    settingChanges20b.incrementAndGet()
  }

  /** F12.pampai.20b · Un tentativo di `imposta` in piu' in questa risposta; torna quanti ce ne sono stati con questo. */
  fun countSettingAttempt(): Int = settingAttempts.incrementAndGet()

  /** F12.pampai.20b · Serializza controllo e scrittura di `imposta` su chiamate parallele nello stesso giro. */
  suspend fun <T> withSettingsLock(block: suspend () -> T): T = settingsMutex.withLock { block() }

  /**
   * F12.pampai.20b · Un passo da fare a risposta chiusa (cancellare la chat in corso o tutta la cronologia): l'engine li
   * prende con [drainAfterTurn] nel suo `finally`, quando la risposta e' gia' salvata.
   */
  fun runAfterTurn(step: suspend () -> Unit) {
    afterTurnList += step
  }

  /** F12.pampai.20b · I passi di [runAfterTurn], una volta sola. */
  fun drainAfterTurn(): List<suspend () -> Unit> = synchronized(afterTurnList) { afterTurnList.toList().also { afterTurnList.clear() } }

  /** F12.pampai.20b (C-2) · Vero se questo turno cancella la chat corrente a risposta chiusa: evita autoTitle e dopo-turno. */
  val deletesCurrentConversation: Boolean get() = deletesCurrent.get()

  fun markDeletesCurrentConversation() {
    deletesCurrent.set(true)
  }

  val today: LocalDate get() = LocalDate.now(zone)

  val nowDateTime: LocalDateTime get() = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now()), zone)

  /**
   * La conferma di un'azione, passando dalle azioni fidate: torna null se si puo' procedere, o il
   * testo da restituire al modello se l'utente ha detto no (o non ha risposto).
   */
  suspend fun confirm(tool: String, title: String, detail: String?): ToolOutput? {
    requireActions()?.let { return it }
    return confirmSafety(tool, title, detail)
  }

  /** Come [confirm], ma il si' a voce non vale ([PampaiConfirmationGate.askOnScreen]): le azioni nelle altre app (G1). */
  suspend fun confirmOnScreen(tool: String, title: String, detail: String?): ToolOutput? {
    requireActions()?.let { return it }
    return ask(tool, title, detail, touch = true, trustable = true)
  }

  /**
   * Una conferma che non e' un'azione ma una rete di sicurezza: `ricorda` dopo che la domanda ha
   * letto testo scritto da altri. Si chiede sempre, anche con l'interruttore "Azioni" spento:
   * quell'interruttore dice "non agire sul telefono e nelle app", non "non ricordare niente", e
   * legarli voleva dire bloccare la memoria per un motivo che non c'entra.
   */
  suspend fun confirmSafety(tool: String, title: String, detail: String?): ToolOutput? = ask(tool, title, detail, touch = false)

  /** Come [confirmSafety], ma vale solo il tocco sullo schermo: né le azioni fidate né un sì a voce lo sostituiscono. */
  suspend fun confirmTouch(tool: String, title: String, detail: String?, beforeShow: suspend () -> Unit = {}): ToolOutput? =
    ask(tool, title, detail, touch = true, beforeShow = beforeShow)

  /** Per chi chiede solo in certi casi: se c'e' un [RepeatNotice] non ancora mostrato, si chiede adesso. */
  suspend fun confirmRepeat(): ToolOutput? {
    val notice = currentCoroutineContext()[RepeatNotice]?.takeUnless { it.shown } ?: return null
    notice.shown = true
    return confirmSafety(PampaiConfirmationGate.REPEAT, notice.title, notice.detail)
  }

  private suspend fun ask(
    tool: String, title: String, detail: String?, touch: Boolean, trustable: Boolean = false, beforeShow: suspend () -> Unit = {},
  ): ToolOutput? {
    // Con l'avviso di una ripetizione si chiede sempre, anche per un'azione fidata.
    currentCoroutineContext()[RepeatNotice]?.takeUnless { it.shown }?.let { notice ->
      notice.shown = true
      return ask(PampaiConfirmationGate.REPEAT, title, listOfNotNull(detail, notice.line).joinToString("\n"), touch, beforeShow = beforeShow)
    }
    // F12.pampai.4d (N-7/N2): con [confirmOverride] il sì si chiede li', mai al cancello della chat (e mai con le azioni
    // fidate). Su [Surface.ASSIST] senza override fallisce comunque chiuso (mai ricaduta su PampaiConfirmationGate).
    val override = confirmOverride
    val outcome = when {
      override != null -> {
        beforeShow()
        override(tool, title, detail)
      }
      surface == Surface.ASSIST -> ConfirmationOutcome.REJECTED
      touch && trustable -> gate.askOnScreen(tool, title, detail)
      touch -> gate.askTouch(title, detail, beforeShow)
      else -> gate.ask(tool, title, detail)
    }
    return when (outcome) {
      ConfirmationOutcome.CONFIRMED -> null
      else -> ToolOutput(PampaiConfirmationGate.outcomeText(outcome), result = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(
        dev.antigravity.fluidengine.ai.tools.ToolOutcome.ERROR,
        error = dev.antigravity.fluidengine.ai.tools.ToolError("confirmation_not_granted", "Operazione non eseguita: conferma non concessa")))
    }
  }

  /**
   * Per le azioni reversibili che restano sul telefono (una sveglia, un timer, la torcia): niente
   * conferma -- chiederla a ogni "mettimi un timer" e' quello che rende un assistente inutile --
   * ma l'interruttore "Azioni" delle impostazioni vale lo stesso.
   */
  fun requireActions(): ToolOutput? = if (!actionsEnabled) ToolOutput(ACTIONS_OFF,
    result = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(dev.antigravity.fluidengine.ai.tools.ToolOutcome.ERROR,
      error = dev.antigravity.fluidengine.ai.tools.ToolError("actions_disabled", "Operazione non eseguita: azioni disattivate"))) else null

  companion object {
    /** Funzionano anche con «Azioni» spente, ma una domanda che li usa non deve ripartire da sola. */
    val CHANGES_WITHOUT_ACTIONS = setOf(
      dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool.NAME,
      dev.pampa.pampai.core.assistant.tools.aria.AggiornaPersonalitaTool.NAME,
    )

    /**
     * F12.pampai.7b · Contesto di sola lettura per «Oggi» (`TodayBriefing`): azioni spente, conferme sempre rifiutate,
     * nessuna dipendenza da Room, provider o memoria.
     */
    internal fun readOnlyForToday(
      app: Context,
      settings: PampaiSettingsStore,
      zone: ZoneId = ZoneId.systemDefault(),
      locale: Locale = Locale.getDefault(),
      now: () -> Long = System::currentTimeMillis,
      connectedPackages: () -> Set<String> = { emptySet() },
      language: String = "it",
    ): PampaiToolContext = isolated(app, settings, zone, locale, now, connectedPackages, language)

    /**
     * Un contesto con il telefono e basta: niente Room, rete, modelli o memoria, che chiesti danno errore. Di serie non agisce e non
     * chiede niente; le prove sul calendario vero accendono le azioni e rispondono loro alle conferme.
     */
    internal fun isolated(
      app: Context,
      settings: PampaiSettingsStore,
      zone: ZoneId,
      locale: Locale,
      now: () -> Long,
      connectedPackages: () -> Set<String> = { emptySet() },
      language: String = "it",
      actionsEnabled: Boolean = false,
      permissions: () -> PermissionGate = { error("sola lettura: permessi a runtime non chiesti in Oggi") },
      confirm: suspend (tool: String, title: String, detail: String?) -> ConfirmationOutcome = { _, _, _ -> ConfirmationOutcome.REJECTED },
    ): PampaiToolContext = PampaiToolContext(
      app = app,
      zone = zone,
      locale = locale,
      now = now,
      surface = Surface.APP,
      mode = AskMode.TEXT,
      actionsEnabled = actionsEnabled,
      gateProvider = { error("sola lettura: gate non disponibile in Oggi") },
      memoryProvider = { error("sola lettura: memoria non disponibile in Oggi") },
      conversationsProvider = { error("sola lettura: conversazioni non disponibili in Oggi") },
      settings = settings,
      httpProvider = { error("sola lettura: rete non disponibile in Oggi") },
      provider = null,
      deepCapabilities = ModelCapabilities.TEXT_ONLY,
      conversationId = -1L,
      language = language,
      capabilitiesSummary = { "" },
      screen = null,
      permissionsProvider = permissions,
      remindersProvider = { error("sola lettura: promemoria non disponibili in Oggi") },
      fluidifyProvider = { error("sola lettura: Fluidify non disponibile in Oggi") },
      usageProvider = { error("sola lettura: consumi non disponibili in Oggi") },
      aiSettingsProvider = { error("sola lettura: impostazioni IA non disponibili in Oggi") },
      connectedPackages = connectedPackages,
      temporary = false,
      webSearchViaProvider = false,
      variant = PampaiVariant.Release,
      userQuestion = "",
      quotedText = "",
      locked = false,
      fromExternalApp = false,
      untrustedInput = false,
      confirmOverride = confirm,
      personality = null,
      messageId = null,
      rewrite = false,
      priorOthersSource = null,
      settingChanges = null,
      attachedContent = false,
      earlier = EarlierMessages(),
    )
  }
}
