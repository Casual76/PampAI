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
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.MemoryVaultState
import dev.pampa.pampai.core.assistant.tools.Text
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class Memory(val id: Long, val text: String, val createdAtMillis: Long, val sourceConversationId: Long?, val pinned: Boolean)

/**
 * Adattatore sottile sopra la memoria unica del Fluid Engine 4.0 ([AiMemoryBook] in [MemoryVault]),
 * con paracadute in **sola lettura** sui ricordi non dimenticati di Room (`memories WHERE forgotten = 0`)
 * quando la cassaforte e' illeggibile, e sincronizzazione di `memories.forgotten` / `aria_profile`
 * alla dimenticanza perche' un eventuale nuovo passaggio non faccia mai risorgere un ricordo tolto.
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
   * - ricordi non dimenticati di Room in sola lettura quando la cassaforte e' illeggibile.
   */
  fun observeMemories(): Flow<List<AiMemory>?> {
    val v = vault ?: return dao.observeAll().map { rows -> rows.map { it.toAiMemory() } }
    return v.state.flatMapLatest { state ->
      when (state) {
        MemoryVaultState.NotOpened -> flowOf(null)
        is MemoryVaultState.Ready -> state.book.memories
        is MemoryVaultState.Unreadable -> dao.observeAll().map { rows -> rows.map { it.toAiMemory() } }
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

  /** Vista legacy (`Memory`) per i chiamanti esistenti e i test. */
  fun observeAll(): Flow<List<Memory>> =
    observeMemories().map { list -> list.orEmpty().map { it.toLegacyMemory() } }

  suspend fun listAiMemories(): List<AiMemory> {
    val v = vault ?: return dao.listAll().map { it.toAiMemory() }
    return when (val state = v.ensureOpen()) {
      is MemoryVaultState.Ready -> state.book.memories.value
      is MemoryVaultState.Unreadable, MemoryVaultState.NotOpened -> dao.listAll().map { it.toAiMemory() }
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

  suspend fun correct(id: String, text: String): AiMemory? {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return null
      return book.correct(id, text)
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
   * Dimentica il ricordo [id]. Se era un ricordo passato da Room (`legacy-<id>`) marca anche
   * `memories.forgotten = true` in Room cosi' un nuovo passaggio futuro non lo fa tornare; se era
   * del profilo (`profile-<id>`) marca `FORGOTTEN` anche in `aria_profile`.
   */
  suspend fun forget(id: String, exclude: Boolean = false): Boolean {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return false
      val gone = book.forget(id, exclude)
      if (gone) syncForgottenToRoom(listOf(id))
      return gone
    }
    val legacyId = parseLegacyId(id) ?: return false
    dao.markForgotten(legacyId)
    return true
  }

  suspend fun forgetAndExclude(id: String): Boolean = forget(id, exclude = true)

  /** Dimentica tutto nella cassaforte e marca dimenticate tutte le righe legacy in Room e `aria_profile`. */
  suspend fun forgetAll(): Int {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return 0
      val count = book.forgetAll()
      dao.markAllForgotten()
      durableDao?.forgetAllProfile()
      return count
    }
    val count = dao.listAll().size
    dao.markAllForgotten()
    durableDao?.forgetAllProfile()
    return count
  }

  suspend fun forgetFromApp(app: String, onlyProposed: Boolean = false): Int {
    val book = readyBookOrNull() ?: return 0
    val beforeIds = book.memories.value.map { it.id }.toSet()
    val count = book.forgetFromApp(app, onlyProposed)
    val removed = beforeIds - book.memories.value.map { it.id }.toSet()
    syncForgottenToRoom(removed)
    if (!onlyProposed) durableDao?.forgetProfileByApp(app)
    return count
  }

  suspend fun forgetFromGrant(grantId: String, record: String? = null): Int {
    val book = readyBookOrNull() ?: return 0
    val beforeIds = book.memories.value.map { it.id }.toSet()
    val count = book.forgetFromGrant(grantId, record)
    val removed = beforeIds - book.memories.value.map { it.id }.toSet()
    syncForgottenToRoom(removed)
    if (record == null) durableDao?.forgetProfileByGrant(grantId)
    return count
  }

  suspend fun setAppBlocked(app: String, blocked: Boolean): Boolean {
    val book = readyBookOrNull() ?: return false
    book.setAppBlocked(app, blocked)
    return true
  }

  suspend fun setAutoSave(on: Boolean): Boolean {
    val book = readyBookOrNull() ?: return false
    book.setAutoSave(on)
    return true
  }

  suspend fun exclude(exclusion: AiMemoryExclusion): Int {
    val book = readyBookOrNull() ?: return 0
    val beforeIds = book.memories.value.map { it.id }.toSet()
    val count = book.exclude(exclusion)
    val removed = beforeIds - book.memories.value.map { it.id }.toSet()
    syncForgottenToRoom(removed)
    return count
  }

  suspend fun includeExclusion(exclusion: AiMemoryExclusion): Boolean {
    val book = readyBookOrNull() ?: return false
    book.include(exclusion)
    return true
  }

  suspend fun answer(noticeId: String, accept: Boolean, exclude: Boolean = false): AiMemoryOutcome {
    val book = readyBookOrNull() ?: return AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
    return book.answer(noticeId, accept, exclude)
  }

  suspend fun undo(noticeId: String): Boolean {
    val book = readyBookOrNull() ?: return false
    val beforeIds = book.memories.value.map { it.id }.toSet()
    val ok = book.undo(noticeId)
    if (ok) {
      val removed = beforeIds - book.memories.value.map { it.id }.toSet()
      syncForgottenToRoom(removed)
    }
    return ok
  }

  suspend fun afterTurn(turn: AiMemoryTurn, extractor: AiMemoryExtractor): AiMemoryAfterTurn {
    val book = readyBookOrNull()
      ?: return AiMemoryAfterTurn(AiMemoryExtraction(emptyList(), skipped = AiMemoryPolicy.SkipRefused), emptyList())
    return book.afterTurn(turn, extractor)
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

  private suspend fun fallbackPrompt(budget: AiMemoryPromptBudget, language: String): AiMemoryPrompt {
    val rows = dao.listAll()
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

  private suspend fun syncForgottenToRoom(ids: Collection<String>) {
    for (id in ids) {
      parseLegacyId(id)?.let { dao.markForgotten(it) }
      if (id.startsWith(PROFILE_PREFIX)) {
        durableDao?.forgetProfileItem(id.removePrefix(PROFILE_PREFIX))
      }
    }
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
    private const val PROFILE_PREFIX = "profile-"

    internal fun parseLegacyId(id: String): Long? =
      if (id.startsWith(LEGACY_PREFIX)) id.removePrefix(LEGACY_PREFIX).toLongOrNull() else null

    private fun stableLongId(id: String): Long =
      parseLegacyId(id) ?: id.hashCode().toLong()
  }
}
