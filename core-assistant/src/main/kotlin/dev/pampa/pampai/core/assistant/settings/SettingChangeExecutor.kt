package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.PersonalityApplyResult
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityUndoResult
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.chatLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.choiceLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.consentLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.hapticsLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.themeLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.thinkingLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.todayLabel
import dev.pampa.pampai.core.assistant.settings.SettingChangePlanner.Companion.trustedLabel
import dev.pampa.pampai.core.assistant.settings.SettingValues.onOffLabel
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F12.pampai.20b · Chi cancella le chat per `imposta`: di serie solo Room; l'engine ci mette anche la pulizia della memoria del
 * processo (`AssistantEngine.forget`) e la chat aperta, come la pagina «Conversazioni».
 */
interface ConversationCleanup {
  suspend fun deleteConversation(id: Long)

  suspend fun deleteAll()

  /** Le domande in coda o non inviate che [deleteAll] porta via: la conferma le dice. */
  fun unsentQuestions(): Int = 0
}

/**
 * F12.pampai.20b · Applica e annulla i cambi di impostazione fatti da Aria (`imposta`): scrive gli store veri, salva il prima
 * e il dopo in [SettingChangesStore], mette la card «Ho cambiato un'impostazione» sul messaggio (Room v15, colonna di sempre) e
 * tiene card e cronologia allineate dopo un «Annulla» (dalla card, dalla pagina «Cosa ho cambiato», a voce).
 *
 * L'«Annulla» e' vero: rilegge l'impostazione e, se nel frattempo e' cambiata di nuovo, non sovrascrive la scelta piu' recente
 * e lo dice ([STALE]). Se la cronologia cifrata non si legge, nessun cambio parte (non si potrebbe annullare).
 */
@Singleton
class SettingChangeExecutor(
  pampai: PampaiSettingsStore,
  ai: AiSettingsStore,
  engine: EngineSettingsStore,
  private val personality: PersonalityStore,
  val changes: SettingChangesStore,
  private val conversations: ConversationsRepository,
  private val ports: SettingPorts,
  private val clock: () -> Long,
  private val newId: () -> String,
) {

  @Inject
  constructor(
    pampai: PampaiSettingsStore,
    ai: AiSettingsStore,
    engine: EngineSettingsStore,
    personality: PersonalityStore,
    changes: SettingChangesStore,
    conversations: ConversationsRepository,
    ports: SettingPorts,
  ) : this(pampai, ai, engine, personality, changes, conversations, ports, System::currentTimeMillis, { UUID.randomUUID().toString() })

  private val components = SettingComponents(pampai, ai, engine, ports)
  private val planner = SettingChangePlanner(components, pampai, ai, engine, conversations, ports) { cleanup.unsentQuestions() }
  private val pampaiStore = pampai
  private val aiStore = ai
  private val engineStore = engine
  private val mutex = Mutex()

  /** Chi cancella le chat: l'engine la sostituisce all'avvio con la sua (memoria del processo, chat aperta). */
  @Volatile var cleanup: ConversationCleanup = object : ConversationCleanup {
    override suspend fun deleteConversation(id: Long) = conversations.delete(id)

    override suspend fun deleteAll() = conversations.deleteAll()
  }

  suspend fun plan(request: SettingRequest): SettingPlanResult = planner.plan(request)

  /**
   * Applica [plan] (dopo il tocco, se serviva). [defer] riceve i passi da fare a risposta chiusa: cancellare la chat in corso o
   * tutta la cronologia.
   */
  suspend fun apply(plan: SettingPlan, request: SettingRequest, defer: (suspend () -> Unit) -> Unit): SettingApplyResult =
    mutex.withLock {
      openPage(plan, request)?.let { return@withLock it }
      if (changes.problem() != null) return@withLock SettingApplyResult.Failed(NOT_RECORDABLE)
      val now = clock()
      when (val op = plan.op) {
        null -> applyComponents(plan, request, now)
        is SettingOp.Personality -> applyPersonality(plan, op, request, now)
        else -> applyOp(plan, op, request, now, defer)
      }
    }

  private suspend fun applyComponents(plan: SettingPlan, request: SettingRequest, now: Long): SettingApplyResult {
    val before = LinkedHashMap<String, String>()
    for (id in plan.changes.keys) before[id] = components.read(id)
    if (before == plan.changes) return SettingApplyResult.Unchanged("«${plan.entry.title}» è già così: ${plan.afterLabel}.")
    val written = ArrayList<String>()
    for ((id, value) in plan.changes) {
      if (!components.write(id, value)) {
        rollback(before, written)
        return SettingApplyResult.Failed("non sono riuscita a cambiare «${plan.entry.title}».")
      }
      written += id
    }
    val after = LinkedHashMap<String, String>()
    for (id in plan.changes.keys) after[id] = components.read(id)
    val record = record(plan, request, now, SettingValues.encode(before), SettingValues.encode(after), plan.reversible)
    if (!changes.add(record)) {
      rollback(before, written)
      return SettingApplyResult.Failed(NOT_RECORDABLE)
    }
    return applied(record, plan)
  }

  private suspend fun rollback(before: Map<String, String>, written: List<String>) {
    for (id in written.asReversed()) before[id]?.let { components.write(id, it) }
  }

  private suspend fun applyPersonality(plan: SettingPlan, op: SettingOp.Personality, request: SettingRequest, now: Long): SettingApplyResult {
    val result = personality.applyAriaChange(PersonalitySection.CON_TE, op.before, op.after, op.reason, request.sourceLabel, now, request.zone)
    if (result is PersonalityApplyResult.Refused) return SettingApplyResult.Failed(result.userSafeMessage)
    val versionId = (result as PersonalityApplyResult.Applied).versionId
    val record = record(plan, request, now, null, SettingValues.encode(mapOf(PERSONALITY to versionId)), reversible = true)
    if (!changes.add(record)) {
      personality.undoChange(versionId, now)
      return SettingApplyResult.Failed(NOT_RECORDABLE)
    }
    return applied(record, plan)
  }

  /** Le aperture di pagina non cambiano niente: non vanno in cronologia e non fanno card. Null se [plan] non e' un'apertura. */
  private suspend fun openPage(plan: SettingPlan, request: SettingRequest): SettingApplyResult? {
    val op = plan.op
    if (op !is SettingOp.OpenPage && op !is SettingOp.OpenSystem) return null
    if (!runOp(op, request) { }) {
      val hint = if (op is SettingOp.OpenSystem) " L'utente la apre da [[impostazioni:permessi]]." else ""
      return SettingApplyResult.Failed("non sono riuscita ad aprire «${plan.entry.title}».$hint")
    }
    return SettingApplyResult.Opened(plan.summary, plan.chip)
  }

  private suspend fun applyOp(
    plan: SettingPlan,
    op: SettingOp,
    request: SettingRequest,
    now: Long,
    defer: (suspend () -> Unit) -> Unit,
  ): SettingApplyResult {
    val record = record(plan, request, now, null, null, reversible = false)
    if (!changes.add(record)) return SettingApplyResult.Failed(NOT_RECORDABLE)
    val done = runOp(op, request, defer)
    if (!done) {
      changes.update(record.id) { it.copy(statusNote = NOT_DONE) }
      return SettingApplyResult.Failed("non sono riuscita: «${plan.entry.title}» non è cambiato.")
    }
    return applied(record, plan)
  }

  /** Tutta la cronologia, come la pagina «Conversazioni»; se dopo il si' e' nata una chat nuova, solo le chat [chosen]. */
  private suspend fun deleteChats(chosen: Set<Long>) {
    if ((conversations.allIds() - chosen).isEmpty()) return cleanup.deleteAll()
    chosen.forEach { cleanup.deleteConversation(it) }
    conversations.clearLeftovers()
  }

  private suspend fun runOp(op: SettingOp, request: SettingRequest, defer: (suspend () -> Unit) -> Unit): Boolean = try {
    when (op) {
      is SettingOp.OpenPage -> ports.openSettingsPage(op.page, request.surface).let { true }
      is SettingOp.OpenSystem -> ports.openSystemPage(op.permission, request.surface)
      is SettingOp.DeleteChat -> if (op.current) {
        defer { cleanup.deleteConversation(op.conversationId) }
        true
      } else {
        cleanup.deleteConversation(op.conversationId).let { true }
      }
      SettingOp.DeleteAllChats -> {
        // 2.0.2 · G2: si cancella a risposta chiusa, ma il si' valeva per le chat di adesso.
        val chosen = conversations.allIds()
        defer { deleteChats(chosen) }
        true
      }
      SettingOp.ForgetMemories -> ports.forgetAllMemories()
      is SettingOp.ClearAssist -> ports.clearAssistHistory(op.packageName)
      is SettingOp.ForgetApp -> ports.forgetApp(op.packageName)
      is SettingOp.Personality -> false
    }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Throwable) {
    false
  }

  private fun record(plan: SettingPlan, request: SettingRequest, now: Long, before: String?, after: String?, reversible: Boolean) =
    SettingChangeRecord(
      id = newId(), key = plan.entry.key, title = plan.entry.title, summary = plan.summary,
      beforeLabel = plan.beforeLabel, afterLabel = plan.afterLabel, beforePayload = before, afterPayload = after,
      scope = plan.scope, conversationId = request.conversationId.takeIf { it > 0 }, messageId = request.messageId,
      atMillis = now, sourceLabel = request.sourceLabel, sticky = request.sourceLabel != null, reversible = reversible,
    )

  private suspend fun applied(record: SettingChangeRecord, plan: SettingPlan): SettingApplyResult.Applied {
    val notice = noticeOf(record)
    // La card va subito sul messaggio della risposta: resta anche se la risposta poi fallisce.
    record.messageId?.let { id -> runCatching { conversations.appendMemoryNotices(id, listOf(notice)) } }
    return SettingApplyResult.Applied(record, notice, plan.notes, plan.chip)
  }

  // ── Annulla ───────────────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Annulla il cambio [changeId]. [question] e [byMessage]: la domanda e la risposta che l'hanno chiesto, quando non e' un
   * tocco sulla card ([undoneForSameQuestion]).
   */
  suspend fun undo(changeId: String, question: Long? = null, byMessage: Long? = null): SettingUndoResult = mutex.withLock {
    undoLocked(changeId, question, byMessage)
  }

  /** La domanda a cui risponde il messaggio [messageId]: la stessa per una risposta e per i suoi «Riprova». */
  suspend fun questionOf(messageId: Long?): Long? = messageId?.let { id -> runCatching { conversations.message(id)?.parentId }.getOrNull() }

  /**
   * 2.0.2 · G6: il cambio che un'altra risposta alla stessa domanda ha gia' annullato («Riprova», il riprovo da solo,
   * «Rigenera»): rifare la domanda non deve annullare anche quello di prima. Nella stessa risposta se ne possono annullare
   * piu' d'uno.
   */
  suspend fun undoneForSameQuestion(question: Long, byMessage: Long?): SettingChangeRecord? =
    changes.all().firstOrNull { it.undone && it.undoneFor == question && it.undoneBy != byMessage }

  private suspend fun undoLocked(changeId: String, question: Long?, byMessage: Long?): SettingUndoResult {
    val record = changes.get(changeId)
      ?: return changes.problem()?.let { SettingUndoResult.Failed(it) } ?: SettingUndoResult.NotFound
    when {
      record.undone -> return SettingUndoResult.AlreadyUndone
      !record.reversible -> return SettingUndoResult.NotReversible
      record.stale -> return SettingUndoResult.Stale(record.statusNote ?: STALE)
    }
    val after = SettingValues.decode(record.afterPayload)
    after[PERSONALITY]?.let { return undoPersonality(record, it, question, byMessage) }
    if (after.isEmpty()) return SettingUndoResult.NotReversible
    for ((id, value) in after) if (components.read(id) != value) return markStale(record, STALE)
    for ((id, value) in SettingValues.decode(record.beforePayload)) {
      if (!components.write(id, value)) return SettingUndoResult.Failed("non sono riuscita a rimettere «${record.title}» com'era.")
    }
    return markUndone(record, question, byMessage)
  }

  private suspend fun undoPersonality(record: SettingChangeRecord, versionId: String, question: Long?, byMessage: Long?): SettingUndoResult =
    when (val result = personality.undoChange(versionId, clock())) {
      is PersonalityUndoResult.Undone, PersonalityUndoResult.AlreadyUndone -> markUndone(record, question, byMessage)
      is PersonalityUndoResult.Stale -> markStale(record, result.message)
      PersonalityUndoResult.NotFound -> markStale(record, STALE)
      is PersonalityUndoResult.Refused -> SettingUndoResult.Failed(result.message)
    }

  private suspend fun markUndone(record: SettingChangeRecord, question: Long?, byMessage: Long?): SettingUndoResult {
    val now = clock()
    // Anche dopo un riavvio «Riprova» deve ritrovare la domanda insieme all'annullamento.
    val next = changes.update(record.id) {
      it.copy(undone = true, undoneAtMillis = now, undoneFor = question, undoneBy = byMessage, statusNote = null)
    } ?: return SettingUndoResult.Failed("Ho annullato il cambio, ma non sono riuscita a registrarlo.")
    syncCard(next)
    return SettingUndoResult.Undone(next)
  }

  private suspend fun markStale(record: SettingChangeRecord, message: String): SettingUndoResult {
    val next = changes.update(record.id) { it.copy(stale = true, statusNote = message) } ?: record.copy(stale = true, statusNote = message)
    syncCard(next)
    return SettingUndoResult.Stale(message)
  }

  private suspend fun syncCard(record: SettingChangeRecord) {
    val messageId = record.messageId ?: return
    runCatching {
      conversations.updateMemoryNotice(messageId, noticeId(record.id)) {
        it.copy(undone = record.undone, stale = record.stale, statusNote = record.statusNote)
      }
    }
  }

  /** «Annulla» dalla card in chat o nel pop-up (anche dopo un riavvio). */
  suspend fun undoFromCard(messageId: Long, noticeId: String): SettingUndoResult {
    val notice = runCatching { conversations.message(messageId) }.getOrNull()?.memoryNotices
      ?.firstOrNull { it.id == noticeId && it.isSettingChange }
    val id = notice?.settingChangeId ?: return SettingUndoResult.NotFound
    val result = undo(id)
    when (result) {
      SettingUndoResult.NotFound -> runCatching {
        conversations.updateMemoryNotice(messageId, noticeId) { it.copy(stale = true, statusNote = MISSING) }
      }
      SettingUndoResult.AlreadyUndone -> runCatching { conversations.updateMemoryNotice(messageId, noticeId) { it.copy(undone = true) } }
      else -> Unit
    }
    return result
  }

  /** «Chiudi» sulla card persistente (dopo una lettura): la card se ne va, il cambio resta. */
  suspend fun dismissCard(messageId: Long, noticeId: String) {
    runCatching { conversations.updateMemoryNotice(messageId, noticeId) { it.copy(settingDismissed = true) } }
  }

  /** `imposta` con `azione = annulla`: trova il candidato annullabile di questa chat senza applicarlo ancora (B-1). */
  suspend fun peekLatestUndo(conversationId: Long, key: String?): SettingChangeRecord? {
    val wanted = key?.takeIf { it != PampaiSettingCatalog.LAST }
    return changes.all().firstOrNull { it.conversationId == conversationId && it.canUndo && (wanted == null || it.key == wanted) }
  }

  /**
   * B-1 / C-1 · Se annullare [record] produce un effetto di Classe B (spegne «Solo modelli gratuiti», tocca il tetto di
   * spesa, rimette un modello OpenRouter a pagamento o cambia un consenso di un'app), restituisce il testo della conferma
   * col tocco obbligatoria; altrimenti null (ripristino sicuro). Con [afterReading] (DC-20) chiede un tocco anche tornare a
   * «Azioni» accese o a un'azione fidata tolta.
   */
  suspend fun undoConfirmation(record: SettingChangeRecord, afterReading: Boolean = false): SettingConfirm? {
    val before = SettingValues.decode(record.beforePayload)
    if (afterReading) {
      if (before["actions"] == "true" && components.read("actions") != "true") {
        return SettingConfirm("Annullare e riaccendere le azioni?", "Aria potrà di nuovo agire sul telefono e nelle app.", touchOnly = true)
      }
      val trusted = before["trusted"]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
      if ((trusted - pampaiStore.current().trustedActions).isNotEmpty()) {
        return SettingConfirm("Annullare il cambio delle azioni fidate?", "Torno a: ${record.beforeLabel}.", touchOnly = true)
      }
    }
    if (before["freeOnly"] == "false") {
      return SettingConfirm(
        "Annullare e spegnere «Solo modelli gratuiti»?",
        "OpenRouter potrà usare di nuovo modelli a pagamento.",
      )
    }
    if ("spendCap" in before) {
      return SettingConfirm(
        "Annullare il cambio sul tetto di spesa?",
        "Torno a: ${record.beforeLabel}.",
      )
    }
    val openRouterPaid = before.entries.any { (id, value) ->
      when {
        id == SettingComponents.CHAT_MODEL + ProviderId.OPENROUTER.name ->
          value.isNotEmpty() && !AiFreeOnly.isFree(value, ports.catalogue(ProviderId.OPENROUTER))
        id.startsWith(SettingComponents.CHAT) -> {
          val model = ExactModel.parse(value.substringBefore('\t').takeIf { it.isNotEmpty() })
          model != null && model.provider == ProviderId.OPENROUTER && !AiFreeOnly.isFree(model.model, ports.catalogue(ProviderId.OPENROUTER))
        }
        else -> false
      }
    }
    if (openRouterPaid) {
      return SettingConfirm(
        "Annullare e rimettere un modello a pagamento?",
        "Torno a: ${record.beforeLabel}.",
      )
    }
    if (before.keys.any { it.startsWith(SettingComponents.CONSENT) }) {
      return SettingConfirm(
        "Annullare il cambio di consenso?",
        "Torno a: ${record.beforeLabel}.",
      )
    }
    return null
  }

  /**
   * B-1 · Se `imposta(azione = "annulla")` avviene dopo una lettura esterna, mette sul messaggio corrente una card sticky
   * «Dopo aver letto ‹fonte›» cosi' il ripristino non passa mai inosservato su un messaggio vecchio.
   */
  suspend fun appendExternalUndoNotice(record: SettingChangeRecord, messageId: Long?, sourceLabel: String): PersistedMemoryNotice {
    val notice = PersistedMemoryNotice(
      id = "setting-undo-${record.id}-${clock()}",
      kind = PersistedMemoryNotice.KIND_SETTING_CHANGED,
      text = "Ho annullato: ${record.summary}",
      sourceConversationId = record.conversationId,
      atMillis = clock(),
      settingChangeId = record.id,
      settingKey = record.key,
      settingBefore = record.afterLabel,
      settingAfter = record.beforeLabel,
      settingSource = sourceLabel,
      settingSticky = true,
      settingReversible = false,
    )
    messageId?.let { id -> runCatching { conversations.appendMemoryNotices(id, listOf(notice)) } }
    return notice
  }

  /** `imposta` con `azione = annulla`: l'ultimo cambio annullabile di questa chat ([key] null o [PampaiSettingCatalog.LAST]). */
  suspend fun undoLatest(conversationId: Long, key: String?): SettingUndoResult {
    val candidate = peekLatestUndo(conversationId, key)
      ?: return changes.problem()?.let { SettingUndoResult.Failed(it) } ?: SettingUndoResult.NotFound
    return undo(candidate.id)
  }

  /**
   * L'«annulla» detto subito dopo (a voce o scritto): i cambi annullabili dell'ultima risposta di Aria ([lastAssistantMessageId])
   * negli ultimi 5 minuti (C-1: finestra sempre rispettata, e nessuna voce il cui ripristino rientra nella Classe B viene
   * annullata senza tocco). Null se non c'e' niente di sicuro da annullare: la domanda prosegue come sempre.
   *
   * 2.0.2 · G5: se l'ultima risposta non ha cambiato impostazioni, «annulla» parla d'altro (il timer appena messo): lo capisce
   * il modello. Prima si annullava comunque l'ultimo cambio della chat. [question] e' il messaggio con cui l'ha chiesto (G6).
   */
  suspend fun voiceUndo(conversationId: Long, lastAssistantMessageId: Long?, question: Long? = null): VoiceUndoOutcome? {
    if (lastAssistantMessageId == null || changes.problem() != null) return null
    val now = clock()
    val rawBatch = changes.all().filter {
      it.conversationId == conversationId && it.messageId == lastAssistantMessageId &&
        it.canUndo && (now - it.atMillis) in 0..VOICE_WINDOW_MILLIS
    }
    val batch = rawBatch.filter { undoConfirmation(it) == null }
    if (batch.isEmpty()) return null
    var done = 0
    var problem: String? = null
    for (record in batch) {
      when (val result = undo(record.id, question)) {
        is SettingUndoResult.Undone -> done++
        is SettingUndoResult.Stale -> problem = problem ?: result.message
        is SettingUndoResult.Failed -> problem = problem ?: result.message
        else -> Unit
      }
    }
    val reply = when {
      done == batch.size -> if (done == 1) "Fatto, ho annullato il cambio." else "Fatto, ho annullato i $done cambi."
      done == 0 -> problem ?: "Non sono riuscita ad annullare il cambio."
      else -> "Ho annullato $done cambi su ${batch.size}: gli altri nel frattempo erano già cambiati di nuovo."
    }
    return VoiceUndoOutcome(done, batch.size, reply)
  }

  // ── Lettura per `impostazioni_pampai` ─────────────────────────────────────────────────────────────────────────────

  /**
   * Il valore di adesso di [entry], leggibile; null se non ha un valore (pagine, cancellazioni) o se col telefono bloccato
   * direbbe qualcosa di personale (la personalita', le app collegate, le chiavi).
   */
  suspend fun currentLabel(entry: SettingEntry, conversationId: Long, locked: Boolean): String? {
    SettingChangePlanner.BOOLEANS[entry.key]?.let { component ->
      val raw = components.read(component)
      return raw.toBooleanStrictOrNull()?.let(::onOffLabel) ?: "Non disponibile"
    }
    return when (entry.key) {
      "come_risponde" -> if (locked) null else "nella parte «Con te» della personalità, [[impostazioni:personalita]]"
      "aptica" -> engineStore.current().let { hapticsLabel(it.hapticsEnabled, it.hapticsStrength) }
      "vibrazione_mentre_scrive" -> choiceLabel(entry.key, components.read("typingHaptics"))
      "motore_voce" -> choiceLabel(entry.key, components.read("ttsEngine"))
      "voce_lettura" -> choiceLabel(entry.key, components.read("ttsVoice"))
      "riconoscimento_vocale" -> choiceLabel(entry.key, components.read("sttMode"))
      "politica_dati_openrouter" -> choiceLabel(entry.key, components.read("orDataPolicy"))
      "servizio", "modello" -> modelLabel(conversationId)
      "ordine_servizi" -> aiStore.current().chatOrder.joinToString(" → ") { it.label }
      "ragionamento" -> thinkingLabel(components.read("thinking"))
      "oggi" -> todayLabel(pampaiStore.current().todaySections)
      "tema" -> themeLabel(components.read("theme"))
      "azioni_fidate" -> if (locked) null else trustedLabel(pampaiStore.current().trustedActions)
      "solo_gratuiti" -> onOffLabel(aiStore.current().modelStyle.freeOnly)
      "tetto_spesa" -> pampaiStore.current().spendCapDailyRequests?.let { "$it richieste al giorno" } ?: "Nessun tetto"
      "chiavi" -> if (locked) null else ports.verifiedProviders().joinToString(", ") { it.label }.ifEmpty { "nessuna verificata" }
        .let { "verificate: $it (Aria non vede mai le chiavi)" }
      "consenso_app" -> if (locked) null else consentsLabel()
      else -> null
    }
  }

  private suspend fun modelLabel(conversationId: Long): String {
    val settings = aiStore.current()
    val chat = if (conversationId > 0) chatLabel(components.read(SettingComponents.CHAT + conversationId)) else "Quello di serie"
    val first = settings.chatOrder.firstOrNull()
    val default = first?.let { "${it.label} · ${settings.chatModel(it) ?: "—"}" } ?: "—"
    return "questa chat: $chat · di serie: $default"
  }

  private fun consentsLabel(): String {
    val apps = ports.knownApps()
    if (apps.isEmpty()) return "nessuna app"
    return apps.entries.take(6).joinToString(", ") { (pkg, label) ->
      "$label ${consentLabel(ports.appConsent(pkg) ?: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.NotAsked).lowercase()}"
    }
  }

  companion object {
    /** La chiave del payload di `come_risponde`: l'id della versione di `soul.md`. */
    const val PERSONALITY = "personality"

    /** «annulla» detto subito dopo vale per i cambi di questa chat negli ultimi 5 minuti. */
    const val VOICE_WINDOW_MILLIS = 5 * 60_000L

    const val STALE = "Nel frattempo questa impostazione è già cambiata di nuovo."
    const val MISSING = "Questo cambio non c'è più nella cronologia."
    const val NOT_DONE = "Non è riuscito."
    const val NOT_RECORDABLE =
      "la cronologia dei cambi non si legge adesso: niente cambi finché non torna leggibile (non potrei annullarli)."

    fun noticeId(changeId: String): String = "setting-$changeId"

    /** La card persistita in `messages.memoryNoticesJson` (Room v15 invariato). */
    fun noticeOf(record: SettingChangeRecord): PersistedMemoryNotice = PersistedMemoryNotice(
      id = noticeId(record.id),
      kind = PersistedMemoryNotice.KIND_SETTING_CHANGED,
      text = record.summary,
      sourceConversationId = record.conversationId,
      atMillis = record.atMillis,
      settingChangeId = record.id,
      settingKey = record.key,
      settingBefore = record.beforeLabel,
      settingAfter = record.afterLabel,
      settingSource = record.sourceLabel,
      settingSticky = record.sticky,
      settingReversible = record.reversible,
    )
  }
}
