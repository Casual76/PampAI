package dev.pampa.pampai.core.assistant.db

import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryAfterTurn
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtraction
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryOutcome
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryPrompt
import dev.antigravity.fluidengine.ai.memory.AiMemoryPromptBudget
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryTurn
import dev.pampa.pampai.core.assistant.durable.DurableDao
import dev.pampa.pampai.core.assistant.memory.MemoryIntent
import dev.pampa.pampai.core.assistant.memory.MemoryOutboxEntry
import dev.pampa.pampai.core.assistant.memory.MemoryRoomSync
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.tools.Text
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class Memory(val id: Long, val text: String, val createdAtMillis: Long, val sourceConversationId: Long?, val pinned: Boolean)

/**
 * Adattatore sottile sopra la memoria unica del Fluid Engine 4.0 ([AiMemoryBook] in [MemoryVault]),
 * con paracadute in **sola lettura** sui ricordi non dimenticati di Room (`memories WHERE forgotten = 0`)
 * quando la cassaforte e' illeggibile, e sincronizzazione di `memories.forgotten` / `aria_profile`
 * alla dimenticanza perche' un eventuale nuovo passaggio non faccia mai risorgere un ricordo tolto.
 *
 * F12.pampai.3: ogni dimenticanza scrive **prima** Room e poi la cassaforte ([MemoryRoomSync], C6); le revoche chieste
 * a cassaforte illeggibile restano nel registro durevole e valgono alla riapertura (C3); i fatti della ricerca restano
 * allineati nei due versi (C2).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class MemoryRepository private constructor(
  private val vault: MemoryVault?,
  private val dao: MemoryDao,
  private val durableDao: DurableDao?,
  private val zone: ZoneId = ZoneId.systemDefault(),
) {

  @Inject
  constructor(
    vault: MemoryVault,
    dao: MemoryDao,
    db: PampaiDatabase,
  ) : this(vault, dao, db.durable())

  /** Solo per test unitari legacy su Room senza cassaforte (preserva il rollback transazionale di Room). */
  internal constructor(dao: MemoryDao) : this(null, dao, null)

  /** Solo per test unitari con cassaforte di prova e Room reale. */
  internal constructor(
    vault: MemoryVault,
    dao: MemoryDao,
    durableDao: DurableDao? = null,
  ) : this(vault, dao, durableDao, ZoneId.systemDefault())

  private val sync = MemoryRoomSync(dao, durableDao)

  init {
    vault?.useRoomSync(sync)
  }

  /**
   * D4 = B (C3, Opus M1): i ricordi personali che l'utente ha dimenticato a mano uno per uno in questo processo. Solo
   * questi possono restare nella conversazione gia' aperta che li aveva gia' visti; una revoca, un'esclusione o
   * «Dimentica tutto» non entrano mai qui, e un'esclusione o «Dimentica tutto» arrivati dopo li tolgono.
   */
  private val manuallyForgotten = ConcurrentHashMap<String, AiMemory>()

  private val noProblem = MutableStateFlow<MemoryVaultProblem?>(null)

  /** Problema corrente di apertura della cassaforte, o null se pronta / non ancora aperta. */
  val vaultProblem: StateFlow<MemoryVaultProblem?> = vault?.problemFlow ?: noProblem

  /** Flusso reattivo del problema cassaforte per Compose/ViewModel. */
  fun observeVaultProblem(): Flow<MemoryVaultProblem?> =
    vault?.state?.map { (it as? MemoryVaultState.Unreadable)?.problem } ?: flowOf(null)

  /** Problema corrente (lettura sincrona aggiornata). */
  fun currentVaultProblem(): MemoryVaultProblem? = vault?.problem

  /**
   * Tutti i ricordi per la pagina «Cosa ricordo di te» (`FluidMemoryPage`):
   * - `null` finche' la cassaforte non ha finito di aprirsi;
   * - `book.memories` quando la cassaforte e' pronta;
   * - ricordi non dimenticati di Room in sola lettura quando la cassaforte e' illeggibile (niente, se l'utente ha gia'
   *   chiesto «Dimentica tutto» e la richiesta aspetta la riapertura).
   */
  fun observeMemories(): Flow<List<AiMemory>?> {
    val v = vault ?: return dao.observeAll().map { rows -> rows.map { it.toAiMemory() } }
    return v.state.flatMapLatest { state ->
      when (state) {
        MemoryVaultState.NotOpened -> flowOf(null)
        is MemoryVaultState.Ready -> state.book.memories
        is MemoryVaultState.Unreadable -> dao.observeAll().map { rows -> readOnly(v, rows).map { it.toAiMemory() } }
      }
    }
  }

  fun observePending(): Flow<List<AiMemoryNotice>> {
    val v = vault ?: return flowOf(emptyList())
    return v.state.flatMapLatest { state ->
      if (state is MemoryVaultState.Ready) state.book.pending else flowOf(emptyList())
    }
  }

  fun observeNotices(): Flow<List<AiMemoryNotice>> {
    val v = vault ?: return flowOf(emptyList())
    return v.state.flatMapLatest { state ->
      if (state is MemoryVaultState.Ready) state.book.notices else flowOf(emptyList())
    }
  }

  fun observeExclusions(): Flow<List<AiMemoryExclusion>> {
    val v = vault ?: return flowOf(emptyList())
    return v.state.flatMapLatest { state ->
      if (state is MemoryVaultState.Ready) state.book.exclusions else flowOf(emptyList())
    }
  }

  fun observeBlockedApps(): Flow<Set<String>> {
    val v = vault ?: return flowOf(emptySet())
    return v.state.flatMapLatest { state ->
      if (state is MemoryVaultState.Ready) state.book.blockedApps else flowOf(emptySet())
    }
  }

  /** `null` quando la cassaforte e' illeggibile o non aperta (nasconde l'interruttore in sola lettura). */
  fun observeAutoSave(): Flow<Boolean?> {
    val v = vault ?: return flowOf(null)
    return v.state.flatMapLatest { state ->
      if (state is MemoryVaultState.Ready) state.book.autoSave else flowOf(null)
    }
  }

  /** Apre la cassaforte su IO se non e' ancora aperta (senza toccare il file se gia' illeggibile). */
  suspend fun ensureOpen(): MemoryVaultState? = vault?.ensureOpen()

  /** Riprova l'apertura su IO se la cassaforte risultava illeggibile. */
  suspend fun retryOpen(): MemoryVaultState? = vault?.retryOpen()

  /** Vero se la cassaforte e' pronta (aprendola su IO se serve). */
  suspend fun bookReady(): Boolean = readyBookOrNull() != null

  /** Vero se l'app [app] non puo' piu' proporre ricordi (anche dalla ricerca sui suoi dati, C12). */
  suspend fun isAppBlocked(app: String): Boolean = readyBookOrNull()?.blockedApps?.value?.contains(app) == true

  /** D4 = B: i ricordi personali dimenticati a mano uno per uno (C3). */
  fun manuallyForgottenIds(): Set<String> = manuallyForgotten.keys.toSet()

  /** Vista legacy (`Memory`) per i chiamanti esistenti e i test. */
  fun observeAll(): Flow<List<Memory>> =
    observeMemories().map { list -> list.orEmpty().map { it.toLegacyMemory() } }

  suspend fun listAiMemories(): List<AiMemory> {
    val v = vault ?: return dao.listAll().map { it.toAiMemory() }
    return when (val state = v.ensureOpen()) {
      is MemoryVaultState.Ready -> state.book.memories.value
      is MemoryVaultState.Unreadable, MemoryVaultState.NotOpened -> readOnly(v, dao.listAll()).map { it.toAiMemory() }
    }
  }

  suspend fun list(): List<Memory> {
    val now = System.currentTimeMillis()
    return listAiMemories().filter { !it.expired(now) }.map { it.toLegacyMemory() }
  }

  /**
   * Il blocco dei ricordi per il prompt della domanda [question] (`book.prompt(question)`).
   * Con cassaforte illeggibile ripiega in sola lettura sui ricordi non dimenticati e non segreti di Room.
   */
  suspend fun prompt(
    question: String,
    budget: AiMemoryPromptBudget = AiMemoryPromptBudget(),
    language: String = "it",
  ): AiMemoryPrompt {
    val v = vault
    if (v != null) {
      return when (val state = v.ensureOpen()) {
        is MemoryVaultState.Ready -> state.book.prompt(question, budget, language)
        is MemoryVaultState.Unreadable, MemoryVaultState.NotOpened -> fallbackPrompt(budget, language)
      }
    }
    return fallbackPrompt(budget, language)
  }

  /** Compatibilita': restituisce il testo del blocco memoria per [question] (vuoto se nessun ricordo c'entra). */
  suspend fun promptBlock(question: String = ""): String = prompt(question).text

  suspend fun remember(
    proposal: AiMemoryProposal,
    source: AiMemorySource,
    turn: AiMemoryTurn? = null,
    confirmed: Boolean = false,
    automatic: Boolean = false,
  ): AiMemoryOutcome {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
      return book.remember(proposal, source, turn, confirmed, automatic)
    }
    // Modalita' legacy solo Room (test unitari): rifiuta comunque i segreti.
    val clean = proposal.sanitized() ?: return AiMemoryOutcome(AiMemoryProposalResult.OutcomeInvalid)
    if (AiMemoryPolicy.looksSecret(clean.text)) return AiMemoryOutcome(AiMemoryProposalResult.OutcomeRefused)
    val id = insertRoomLegacy(clean.text, source.conversationId, clean.observedAtMillis ?: System.currentTimeMillis())
    val mem = AiMemory(
      id = "legacy-$id",
      text = clean.text,
      source = source,
      createdAtMillis = clean.observedAtMillis ?: System.currentTimeMillis(),
    )
    return AiMemoryOutcome(AiMemoryProposalResult.OutcomeRemembered, mem)
  }

  /**
   * Un fatto della ricerca (la riga `aria_profile` [itemId], ancora in attesa) entra nella memoria (C2): da qui in poi
   * l'unica autorita' e' la memoria. Salvato (o confermato con Ricorda) diventa usabile anche dalla ricerca; in attesa
   * resta invisibile a tutti; un doppione resta sostituito; un rifiuto lo dimentica. Un'app bloccata non propone
   * nemmeno dalla ricerca sui suoi dati (C12).
   */
  suspend fun rememberResearch(itemId: String, proposal: AiMemoryProposal, source: AiMemorySource): AiMemoryOutcome {
    val book = readyBookOrNull() ?: return AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
    val app = source.app
    if (app != null && app in book.blockedApps.value) {
      sync.settle(itemId, MemoryRoomSync.FORGOTTEN)
      return AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
    }
    val outcome = book.remember(proposal, source, confirmed = false)
    val status = when (outcome.result) {
      AiMemoryProposalResult.OutcomeRemembered, AiMemoryProposalResult.OutcomeUpdated -> MemoryRoomSync.ACTIVE
      AiMemoryProposalResult.OutcomePending -> null
      AiMemoryProposalResult.OutcomeDuplicate, AiMemoryProposalResult.OutcomeKept -> MemoryRoomSync.SUPERSEDED
      else -> MemoryRoomSync.FORGOTTEN
    }
    status?.let { sync.settle(itemId, it) }
    return outcome
  }

  suspend fun correct(id: String, text: String): AiMemory? {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return null
      val before = book.memories.value.firstOrNull { it.id == id }
      val fixed = book.correct(id, text) ?: return null
      // C6 (Opus P8): il testo corretto vale anche in Room, cosi' in sola lettura o dopo un recupero non torna il vecchio.
      sync.corrected(id, fixed.text)
      if (before != null && before.text != fixed.text) sync.supersededInResearch(before)
      return fixed
    }
    val legacyId = parseLegacyId(id) ?: return null
    val clean = AiMemoryProposal.cleanText(text) ?: return null
    if (AiMemoryPolicy.looksSecret(clean)) return null
    dao.listAll().firstOrNull { it.id == legacyId }?.let {
      val updated = it.copy(text = clean)
      dao.update(updated)
      return updated.toAiMemory()
    }
    return null
  }

  suspend fun setPinned(id: String, pinned: Boolean): Boolean {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return false
      return book.setPinned(id, pinned)
    }
    val legacyId = parseLegacyId(id) ?: return false
    val existing = dao.listAll().firstOrNull { it.id == legacyId } ?: return false
    dao.update(existing.copy(pinned = pinned))
    return true
  }

  suspend fun setPinned(id: Long, pinned: Boolean) {
    setPinned("legacy-$id", pinned)
  }

  /**
   * Dimentica il ricordo [id] (con [exclude]: e non imparare piu' il suo argomento). **Prima Room, poi la cassaforte**
   * (C6): si marcano dimenticati in Room il ricordo e, con [exclude], tutti quelli che l'esclusione togliera'; se il
   * processo muore a meta' niente risorge. Se [id] non c'e' piu' nella cassaforte (la riprova dopo un'interruzione)
   * Room si allinea lo stesso.
   */
  suspend fun forget(id: String, exclude: Boolean = false): Boolean {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return false
      val all = book.memories.value
      val target = all.firstOrNull { it.id == id }
      if (target == null) {
        sync.forgottenIds(listOf(id))
        return false
      }
      val exclusion = target.key?.takeIf { exclude }?.let { AiMemoryExclusion(key = it) }
      val predicted = listOf(target) + if (exclusion == null) emptyList() else all.filter { m ->
        m.id != id && m.origin != AiMemory.OriginStatement && exclusion.matches(m.key, m.source.app, m.evidence)
      }
      sync.forgotten(predicted)
      val gone = book.forget(id, exclude)
      val after = book.memories.value.map { it.id }.toSet()
      val removed = all.filter { it.id !in after }
      sync.forgotten(removed.filter { r -> predicted.none { it.id == r.id } })
      if (exclusion != null) sync.excludedInResearch(exclusion, removed)
      if (gone && !exclude && isPersonal(target)) manuallyForgotten[id] = target
      if (exclusion != null) dropManuallyForgotten(exclusion)
      return gone
    }
    val legacyId = parseLegacyId(id) ?: return false
    dao.markForgotten(legacyId)
    return true
  }

  suspend fun forgetAndExclude(id: String): Boolean = forget(id, exclude = true)

  /**
   * «Dimentica campo» dal Profilo della ricerca (C2): toglie dalla memoria **tutti** i ricordi con l'argomento [key]
   * (anche quelli detti dall'utente), con la fonte [grant] e il dato [record] se dati, senza aggiungere un'esclusione
   * che l'utente non ha chiesto.
   */
  suspend fun forgetKey(key: String, grant: String? = null, record: String? = null): Int {
    val book = readyBookOrNull() ?: return 0
    val probe = AiMemoryExclusion(key = key, grant = grant, record = record)
    val targets = book.memories.value.filter { probe.matches(it.key, it.source.app, it.evidence) }
    sync.forgotten(targets)
    var removed = 0
    for (m in targets) if (book.forget(m.id)) removed++
    return removed
  }

  /**
   * Dimentica tutto nella cassaforte e marca dimenticate tutte le righe legacy in Room e `aria_profile` (prima Room).
   * Con la cassaforte illeggibile la richiesta resta nel registro e vale alla riapertura (C3).
   */
  suspend fun forgetAll(): Int {
    val v = vault
    if (v != null) {
      val book = readyBookOrNull() ?: run {
        journal(MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_ALL))
        return 0
      }
      manuallyForgotten.clear()
      return sync.forgetAll(book)
    }
    val count = dao.listAll().size
    dao.markAllForgotten()
    durableDao?.forgetAllProfile()
    return count
  }

  suspend fun forgetFromApp(app: String, onlyProposed: Boolean = false): Int {
    val book = readyBookOrNull() ?: run {
      journal(MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_APP, app = app, onlyProposed = onlyProposed))
      return 0
    }
    return sync.forgetFromApp(book, app, onlyProposed)
  }

  suspend fun forgetFromGrant(grantId: String, record: String? = null): Int {
    val book = readyBookOrNull() ?: run {
      journal(MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_GRANT, grant = grantId, record = record))
      return 0
    }
    return sync.forgetFromGrant(book, grantId, record)
  }

  /** Con la cassaforte illeggibile il blocco resta nel registro e vale alla riapertura (C3): torna vero se e' accolto. */
  suspend fun setAppBlocked(app: String, blocked: Boolean): Boolean {
    val book = readyBookOrNull() ?: run {
      if (vault == null) return false
      journal(MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.BLOCK_APP, app = app, blocked = blocked))
      return true
    }
    sync.setAppBlocked(book, app, blocked)
    return true
  }

  suspend fun setAutoSave(on: Boolean): Boolean {
    val book = readyBookOrNull() ?: return false
    book.setAutoSave(on)
    return true
  }

  /**
   * Non imparare piu' [exclusion]. Prima Room (i ricordi che l'esclusione togliera'), poi la cassaforte. Con
   * [syncResearch] l'esclusione vale anche per la ricerca (C2); il Profilo della ricerca, che l'ha gia' scritta, passa
   * falso.
   */
  suspend fun exclude(exclusion: AiMemoryExclusion, syncResearch: Boolean = true): Int {
    val book = readyBookOrNull() ?: return 0
    val all = book.memories.value
    val predicted = all.filter { m -> m.origin != AiMemory.OriginStatement && exclusion.matches(m.key, m.source.app, m.evidence) }
    sync.forgotten(predicted)
    val count = book.exclude(exclusion)
    val after = book.memories.value.map { it.id }.toSet()
    val removed = all.filter { it.id !in after }
    sync.forgotten(removed.filter { r -> predicted.none { it.id == r.id } })
    if (syncResearch) sync.excludedInResearch(exclusion, removed)
    dropManuallyForgotten(exclusion)
    return count
  }

  /** D4 = B (C3): un'esclusione toglie anche i ricordi dimenticati a mano che la conversazione aperta teneva ancora. */
  private fun dropManuallyForgotten(exclusion: AiMemoryExclusion) {
    manuallyForgotten.values.removeIf { exclusion.matches(it.key, it.source.app, it.evidence) }
  }

  /** «Consenti di nuovo»: anche la ricerca puo' di nuovo imparare quell'argomento (C12), salvo [syncResearch] falso. */
  suspend fun includeExclusion(exclusion: AiMemoryExclusion, syncResearch: Boolean = true): Boolean {
    val book = readyBookOrNull() ?: return false
    book.include(exclusion)
    if (syncResearch) sync.includedInResearch(exclusion)
    return true
  }

  /**
   * La risposta a «Vuoi che ricordi…?». Per un fatto della ricerca (C2): Ricorda lo rende usabile anche dalla ricerca,
   * No lo dimentica anche li' (e con [exclude] la ricerca non impara piu' quel campo).
   */
  suspend fun answer(noticeId: String, accept: Boolean, exclude: Boolean = false): AiMemoryOutcome {
    val book = readyBookOrNull() ?: return AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
    val ask = book.pending.value.firstOrNull { it.id == noticeId }
    if (ask != null && !accept) {
      if (exclude) sync.excludeAskInResearch(ask.text)
      sync.settleAsk(ask.text, MemoryRoomSync.FORGOTTEN)
    }
    val outcome = book.answer(noticeId, accept, exclude)
    if (ask != null && accept) {
      val saved = outcome.memory
      when (outcome.result) {
        AiMemoryProposalResult.OutcomeRemembered, AiMemoryProposalResult.OutcomeUpdated ->
          if (saved != null) sync.activated(saved) else sync.settleAsk(ask.text, MemoryRoomSync.ACTIVE)
        AiMemoryProposalResult.OutcomeDuplicate, AiMemoryProposalResult.OutcomeKept ->
          sync.settleAsk(ask.text, MemoryRoomSync.SUPERSEDED)
        else -> sync.settleAsk(ask.text, MemoryRoomSync.FORGOTTEN)
      }
    }
    return outcome
  }

  suspend fun undo(noticeId: String): Boolean {
    val book = readyBookOrNull() ?: return false
    val before = book.memories.value
    val ok = book.undo(noticeId)
    if (ok) {
      val after = book.memories.value.map { it.id }.toSet()
      sync.forgotten(before.filter { it.id !in after })
    }
    return ok
  }

  /**
   * Il dopo-turno della memoria. Un messaggio che sembra contenere un segreto non parte nemmeno verso l'estrattore, e
   * una risposta di prima che sembra un segreto non lo accompagna (C4).
   */
  suspend fun afterTurn(turn: AiMemoryTurn, extractor: AiMemoryExtractor): AiMemoryAfterTurn {
    val book = readyBookOrNull()
      ?: return AiMemoryAfterTurn(AiMemoryExtraction(emptyList(), skipped = AiMemoryPolicy.SkipRefused), emptyList())
    if (AiMemoryPolicy.looksSecret(turn.userText)) {
      return AiMemoryAfterTurn(AiMemoryExtraction(emptyList(), skipped = AiMemoryPolicy.SkipRefused), emptyList())
    }
    val safe = turn.previousAnswer?.takeIf { AiMemoryPolicy.looksSecret(it) }?.let { turn.copy(previousAnswer = null) } ?: turn
    return book.afterTurn(safe, extractor)
  }

  // --- Avvisi del dopo-turno da consegnare (C8) ---

  /** Gli avvisi di [messageId] entrati nella cassaforte: restano scritti finche' non sono sul messaggio. */
  suspend fun recordOutbox(messageId: Long, notices: List<PersistedMemoryNotice>) {
    val v = vault ?: return
    if (notices.isEmpty()) return
    v.journal.addOutbox(MemoryOutboxEntry(messageId, archiveOf(v), notices))
  }

  suspend fun clearOutbox(messageId: Long) {
    vault?.journal?.removeOutbox(messageId)
  }

  /** Gli avvisi rimasti a meta' (il processo e' morto fra la cassaforte e il messaggio). */
  suspend fun pendingOutbox(): List<MemoryOutboxEntry> {
    val v = vault ?: return emptyList()
    return v.journal.outbox(archiveOf(v))
  }

  // --- API di compatibilita' usate da test e chiamanti legacy ---

  suspend fun add(text: String, sourceConversationId: Long?, nowMillis: Long): Long {
    val clean = text.trim().take(MAX_CHARS)
    if (clean.isEmpty() || AiMemoryPolicy.looksSecret(clean)) return -1L
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return -1L
      val outcome = book.remember(
        proposal = AiMemoryProposal(clean, observedAtMillis = nowMillis),
        source = AiMemorySource.chat(sourceConversationId),
        confirmed = true,
      )
      return outcome.memory?.id?.let(::stableLongId) ?: -1L
    }
    return insertRoomLegacy(clean, sourceConversationId, nowMillis)
  }

  suspend fun remove(id: Long) {
    if (vault != null) {
      forget("legacy-$id")
    } else {
      dao.markForgotten(id)
    }
  }

  suspend fun update(id: Long, text: String) {
    correct("legacy-$id", text)
  }

  /** Cancella i fatti che contengono queste parole: torna quanti. */
  suspend fun removeMatching(query: String): Int {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return 0
      val matches = book.memories.value.filter { Text.matches(query, it.text) }
      var removed = 0
      for (m in matches) {
        if (forget(m.id)) removed++
      }
      return removed
    }
    val matches = dao.listAll().filter { Text.matches(query, it.text) }
    matches.forEach { dao.markForgotten(it.id) }
    return matches.size
  }

  suspend fun clear() {
    forgetAll()
  }

  private suspend fun readyBookOrNull(): AiMemoryBook? {
    val v = vault ?: return null
    return (v.ensureOpen() as? MemoryVaultState.Ready)?.book
  }

  private suspend fun archiveOf(v: MemoryVault): String? = withContext(Dispatchers.IO) { v.archive }

  private suspend fun journal(intent: MemoryIntent) {
    val v = vault ?: return
    v.journal.addIntent(intent.copy(archive = archiveOf(v)))
  }

  /** In sola lettura: niente ricordi di prima se c'e' un «Dimentica tutto» in attesa (C3). */
  private suspend fun readOnly(v: MemoryVault, rows: List<MemoryEntity>): List<MemoryEntity> =
    if (v.journal.forgetAllPending(null)) emptyList() else rows

  private suspend fun fallbackPrompt(budget: AiMemoryPromptBudget, language: String): AiMemoryPrompt {
    val all = dao.listAll()
    val rows = (vault?.let { readOnly(it, all) } ?: all)
      .filter { !AiMemoryPolicy.looksSecret(it.text) }
      .map { it.toAiMemory() }
    if (rows.isEmpty()) return AiMemoryPrompt.Empty
    return AiMemoryPrompt.build(rows, budget, language, zone)
  }

  private suspend fun insertRoomLegacy(clean: String, sourceConversationId: Long?, nowMillis: Long): Long {
    dao.listAll().firstOrNull { Text.normalize(it.text) == Text.normalize(clean) }?.let { existing ->
      dao.update(existing.copy(createdAtMillis = nowMillis, forgotten = false))
      return existing.id
    }
    return dao.insert(
      MemoryEntity(
        text = clean,
        createdAtMillis = nowMillis,
        sourceConversationId = sourceConversationId,
        forgotten = false,
      ),
    )
  }

  private fun MemoryEntity.toAiMemory() = AiMemory(
    id = "$LEGACY_PREFIX$id",
    text = text,
    source = AiMemorySource.imported(sourceConversationId),
    createdAtMillis = createdAtMillis,
    updatedAtMillis = createdAtMillis,
    observedAtMillis = createdAtMillis,
    pinned = pinned,
  )

  private fun AiMemory.toLegacyMemory() = Memory(
    id = stableLongId(id),
    text = text,
    createdAtMillis = createdAtMillis,
    sourceConversationId = source.conversationId,
    pinned = pinned,
  )

  companion object {
    const val MAX_CHARS = AiMemoryProposal.MaxTextChars
    const val MAX_ITEMS = 40
    const val MAX_PROMPT_CHARS = 1_500
    private const val LEGACY_PREFIX = "legacy-"

    internal fun parseLegacyId(id: String): Long? =
      if (id.startsWith(LEGACY_PREFIX)) id.removePrefix(LEGACY_PREFIX).toLongOrNull() else null

    /** Un ricordo personale: detto dall'utente, senza prove di una fonte e senza un'app di mezzo (D4 = B, C3). */
    fun isPersonal(memory: AiMemory): Boolean =
      memory.evidence.isEmpty() && memory.source.app == null && memory.source.kind != AiMemorySource.KindResearch

    private fun stableLongId(id: String): Long =
      parseLegacyId(id) ?: id.hashCode().toLong()
  }
}
