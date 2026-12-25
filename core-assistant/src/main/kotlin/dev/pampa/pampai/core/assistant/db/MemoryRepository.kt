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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

  /** R12: le app delle prove delle domande di ricerca ancora `pending` (anche multi-app con `source.app == null`). */
  private val pendingEvidenceApps = ConcurrentHashMap<String, Set<String>>()

  /** R12: serializza pubblicazione/conferma ricerca con blocco app (`ResearchSources.lock -> researchBlockMutex -> vault.mutex -> journal.mutex`). */
  private val researchBlockMutex = Mutex()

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
   * R4: filtra qualsiasi ricordo di fonte i cui `grant` in `aria_grants` non siano piu' `enabled == true`.
   */
  suspend fun prompt(
    question: String,
    budget: AiMemoryPromptBudget = AiMemoryPromptBudget(),
    language: String = "it",
  ): AiMemoryPrompt {
    val v = vault
    if (v != null) {
      return when (val state = v.ensureOpen()) {
        is MemoryVaultState.Ready -> {
          val raw = state.book.prompt(question, budget, language)
          val check = activeGrantCheck(raw.memories) ?: return raw
          val kept = raw.memories.filter { isGrantAllowed(it, check) }
          when {
            kept.size == raw.memories.size -> raw
            kept.isEmpty() -> AiMemoryPrompt.Empty
            else -> AiMemoryPrompt.build(kept, budget, language, zone)
          }
        }
        is MemoryVaultState.Unreadable, MemoryVaultState.NotOpened -> fallbackPrompt(budget, language)
      }
    }
    return fallbackPrompt(budget, language)
  }

  /**
   * R4: verifica che tutti i ricordi di fonte [sourced] siano ancora vivi nella memoria **e** che tutti i loro grant
   * risultino ancora `enabled == true` in `aria_grants` e nessuna loro prova sia stata invalidata in `aria_evidence`.
   */
  suspend fun verifySourcedLive(sourced: Collection<AiMemory>): Boolean {
    if (sourced.isEmpty()) return true
    val liveById = listAiMemories().associateBy { it.id }
    val check = activeGrantCheck(sourced)
    return sourced.all { m ->
      val live = liveById[m.id] ?: return@all false
      isGrantAllowed(live, check) && isGrantAllowed(m, check)
    }
  }

  /**
   * R4 (Opus m7): variante usabile dentro una transazione Room (`turnPrivacy.commit`): non apre mai la cassaforte
   * (`ensureOpen` non viene chiamato, evitando inversioni di lock tra transazione Room e `vault.mutex`).
   */
  suspend fun verifySourcedLiveNoOpen(sourced: Collection<AiMemory>): Boolean {
    if (sourced.isEmpty()) return true
    val v = vault
    val liveList = if (v == null) {
      dao.listAll().map { it.toAiMemory() }
    } else {
      when (val state = v.state.value) {
        is MemoryVaultState.Ready -> state.book.memories.value
        else -> return false
      }
    }
    val liveById = liveList.associateBy { it.id }
    val check = activeGrantCheck(sourced)
    return sourced.all { m ->
      val live = liveById[m.id] ?: return@all false
      isGrantAllowed(live, check) && isGrantAllowed(m, check)
    }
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
   * nemmeno dalla ricerca sui suoi dati, incluse le inferenze multi-app con `source.app == null` (C12/R12).
   */
  suspend fun rememberResearch(itemId: String, proposal: AiMemoryProposal, source: AiMemorySource): AiMemoryOutcome =
    researchBlockMutex.withLock {
      val book = readyBookOrNull() ?: return@withLock AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
      val apps = (listOfNotNull(source.app) + proposal.evidence.mapNotNull { it.app }).toSet()
      val blocked = book.blockedApps.value
      if (apps.any { it in blocked }) {
        sync.settle(itemId, MemoryRoomSync.FORGOTTEN)
        return@withLock AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
      }
      val outcome = book.remember(proposal, source, confirmed = false)
      if (outcome.result == AiMemoryProposalResult.OutcomePending && apps.isNotEmpty()) {
        outcome.notice?.id?.let { pendingEvidenceApps[it] = apps }
      }
      val updated = outcome.result == AiMemoryProposalResult.OutcomeUpdated
      val status = when (outcome.result) {
        AiMemoryProposalResult.OutcomeRemembered, AiMemoryProposalResult.OutcomeUpdated -> MemoryRoomSync.ACTIVE
        AiMemoryProposalResult.OutcomePending -> null
        AiMemoryProposalResult.OutcomeDuplicate, AiMemoryProposalResult.OutcomeKept -> MemoryRoomSync.SUPERSEDED
        else -> MemoryRoomSync.FORGOTTEN
      }
      status?.let { sync.settle(itemId, it, updated = updated) }
      outcome
    }

  suspend fun correct(id: String, text: String): AiMemory? {
    val book = readyBookOrNull()
    if (vault != null) {
      if (book == null) return null
      val clean = AiMemoryProposal.cleanText(text) ?: return null
      if (AiMemoryPolicy.looksSecret(clean)) return null
      val before = book.memories.value.firstOrNull { it.id == id } ?: return null
      // C6/R8: aggiorna Room prima del book (con `UPDATE ... WHERE forgotten = 0` e rollback se il book rifiuta/fallisce),
      // cosi' un arresto fra le due scritture non spezza il legame con i gemelli deduplicati.
      val priorRoom = sync.corrected(id, clean, previousText = before.text)
      val fixed = try {
        book.correct(id, text)
      } catch (e: Throwable) {
        runCatching { sync.restoreCorrected(priorRoom) }
        throw e
      }
      if (fixed == null) {
        sync.restoreCorrected(priorRoom)
        return null
      }
      if (fixed.text != clean) sync.corrected(id, fixed.text, previousText = clean)
      if (before.text != fixed.text) sync.supersededInResearch(before)
      return fixed
    }
    val legacyId = parseLegacyId(id) ?: return null
    val clean = AiMemoryProposal.cleanText(text) ?: return null
    if (AiMemoryPolicy.looksSecret(clean)) return null
    dao.listAll().firstOrNull { it.id == legacyId }?.let {
      dao.updateTextIfActive(it.id, clean)
      return it.copy(text = clean).toAiMemory()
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
      if (exclusion != null) {
        sync.excludedInResearch(exclusion, removed)
        sync.forgetPendingMatching(exclusion)
      }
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
   * «Dimentica campo» dal Profilo della ricerca (C2/R3): toglie dalla memoria **tutti** i ricordi con l'argomento [key]
   * (anche quelli detti dall'utente), con la fonte [grant] e il dato [record] se dati, senza aggiungere un'esclusione
   * che l'utente non ha chiesto. Passa dal registro durevole anche se la cassaforte e' illeggibile (R3).
   */
  suspend fun forgetKey(key: String, grant: String? = null, record: String? = null): Int {
    val v = vault ?: run {
      sync.forgetKeyInRoom(key, grant, record)
      return 0
    }
    return v.withDurableIntent(
      intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_KEY, key = key, grant = grant, record = record),
      onUnreadable = {
        sync.forgetKeyInRoom(key, grant, record)
        0
      },
      onAlreadyApplied = { 0 },
      applyOnReady = { book -> sync.forgetKey(book, key, grant, record) },
    )
  }

  /**
   * Dimentica tutto nella cassaforte e marca dimenticate tutte le righe legacy in Room e `aria_profile` (prima Room).
   * Registra l'intento prima della scrittura sul book e aggiorna subito Room anche a cassaforte illeggibile (C3/R4/R5).
   */
  suspend fun forgetAll(): Int {
    val v = vault
    if (v != null) {
      manuallyForgotten.clear()
      return v.withDurableIntent(
        intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_ALL),
        onUnreadable = {
          sync.forgetAllInRoom()
          0
        },
        onAlreadyApplied = { 0 },
        prepareRoom = { sync.forgetAllInRoom() },
        removeIntentOnPrepareFail = true,
        applyOnReady = { book -> book.forgetAll() },
      )
    }
    val count = dao.listAll().size
    sync.forgetAllInRoom()
    return count
  }

  suspend fun forgetFromApp(app: String, onlyProposed: Boolean = false): Int {
    val v = vault ?: run {
      sync.forgetFromAppInRoom(app, onlyProposed)
      return 0
    }
    return v.withDurableIntent(
      intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_APP, app = app, onlyProposed = onlyProposed),
      onUnreadable = {
        sync.forgetFromAppInRoom(app, onlyProposed)
        0
      },
      onAlreadyApplied = { 0 },
      applyOnReady = { book -> sync.forgetFromApp(book, app, onlyProposed) },
    )
  }

  suspend fun forgetFromGrant(grantId: String, record: String? = null): Int {
    val v = vault ?: run {
      sync.forgetFromGrantInRoom(grantId, record)
      return 0
    }
    return v.withDurableIntent(
      intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_GRANT, grant = grantId, record = record),
      onUnreadable = {
        sync.forgetFromGrantInRoom(grantId, record)
        0
      },
      onAlreadyApplied = { 0 },
      applyOnReady = { book -> sync.forgetFromGrant(book, grantId, record) },
    )
  }

  /** Con la cassaforte illeggibile il blocco resta nel registro e vale alla riapertura (C3/R4/R5/R12): torna vero se accolto. */
  suspend fun setAppBlocked(app: String, blocked: Boolean): Boolean = researchBlockMutex.withLock {
    val v = vault ?: return@withLock false
    v.withDurableIntent(
      intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.BLOCK_APP, app = app, blocked = blocked),
      onUnreadable = { true },
      onAlreadyApplied = { true },
      applyOnReady = { book ->
        sync.setAppBlocked(book, app, blocked) { id -> pendingEvidenceApps[id].orEmpty() }
        if (blocked) pendingEvidenceApps.entries.removeIf { app in it.value }
        true
      },
    )
  }

  /**
   * R12: blocca l'app [app] e dimentica i suoi ricordi in un'unica operazione coordinata (Room + registro durevole +
   * cassaforte), serializzata con `rememberResearch` e `answer` cosi' nessuna pubblicazione concorrente puo' passare.
   */
  suspend fun forgetAndBlockApp(app: String): Int = researchBlockMutex.withLock {
    val v = vault ?: run {
      sync.forgetFromAppInRoom(app, onlyProposed = false)
      return@withLock 0
    }
    v.withDurableIntent(
      intent = MemoryIntent(UUID.randomUUID().toString(), MemoryIntent.FORGET_AND_BLOCK_APP, app = app, blocked = true),
      onUnreadable = {
        sync.forgetFromAppInRoom(app, onlyProposed = false)
        0
      },
      onAlreadyApplied = { 0 },
      applyOnReady = { book ->
        val removed = sync.forgetAndBlockApp(book, app) { id -> pendingEvidenceApps[id].orEmpty() }
        pendingEvidenceApps.entries.removeIf { app in it.value }
        removed
      },
    )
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
    sync.forgetPendingMatching(exclusion)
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
   * La risposta a «Vuoi che ricordi…?». Per un fatto della ricerca (C2/R2/R12): Ricorda lo rende usabile anche dalla
   * ricerca (rifiutandolo se una qualsiasi delle app di prova e' bloccata), No lo dimentica anche li' (e con [exclude]
   * la ricerca non impara piu' quel campo).
   */
  suspend fun answer(noticeId: String, accept: Boolean, exclude: Boolean = false): AiMemoryOutcome =
    researchBlockMutex.withLock {
      val book = readyBookOrNull() ?: return@withLock AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
      val ask = book.pending.value.firstOrNull { it.id == noticeId }
      if (ask != null && accept) {
        val askApps = buildSet {
          ask.source.app?.let(::add)
          pendingEvidenceApps[noticeId]?.let(::addAll)
          addAll(sync.appsForPendingText(ask.text))
        }
        if (askApps.any { it in book.blockedApps.value }) {
          sync.settleAsk(ask.text, MemoryRoomSync.FORGOTTEN)
          book.answer(noticeId, accept = false)
          pendingEvidenceApps.remove(noticeId)
          return@withLock AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotAllowed)
        }
      }
      if (ask != null && !accept) {
        if (exclude) sync.excludeAskInResearch(ask.text)
        sync.settleAsk(ask.text, MemoryRoomSync.FORGOTTEN)
      }
      val outcome = book.answer(noticeId, accept, exclude)
      // R39.5 (E-317): il ricordo da sostituire e' cambiato dopo la domanda. Niente e' stato scritto: la domanda resta aperta e
      // dice quello di adesso, quindi anche Room e la ricerca la tengono in attesa.
      if (outcome.result == AiMemoryProposalResult.OutcomePending) return@withLock outcome
      pendingEvidenceApps.remove(noticeId)
      if (ask != null && accept) {
        val saved = outcome.memory
        val updated = outcome.result == AiMemoryProposalResult.OutcomeUpdated
        when (outcome.result) {
          AiMemoryProposalResult.OutcomeRemembered, AiMemoryProposalResult.OutcomeUpdated ->
            if (saved != null) sync.activated(saved, updated = updated) else sync.settleAsk(ask.text, MemoryRoomSync.ACTIVE)
          AiMemoryProposalResult.OutcomeDuplicate, AiMemoryProposalResult.OutcomeKept ->
            sync.settleAsk(ask.text, MemoryRoomSync.SUPERSEDED)
          else -> sync.settleAsk(ask.text, MemoryRoomSync.FORGOTTEN)
        }
      }
      outcome
    }

  suspend fun undo(noticeId: String): Boolean {
    val book = readyBookOrNull() ?: return false
    val before = book.memories.value
    val ok = book.undo(noticeId)
    if (ok) {
      val afterById = book.memories.value.associateBy { it.id }
      sync.forgotten(before.filter { it.id !in afterById })
      // R2: su OutcomeUpdated «Annulla» ripristina la versione precedente mantenendo lo stesso id nel book.
      for (old in before) {
        val now = afterById[old.id] ?: continue
        if (now.text != old.text || now.value != old.value) sync.reverted(undone = old, restored = now)
      }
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

  /** Un ricordo trovato per parole, come lo si mostra a chi deve dire si' prima di perderlo. */
  data class Match(val id: String, val text: String)

  /** 2.0.1 · U3: i ricordi che contengono tutte le parole di [query], intere. Si mostrano prima di [forgetShown]. */
  suspend fun matching(query: String): List<Match> {
    val all = if (vault != null) {
      readyBookOrNull()?.memories?.value.orEmpty().map { Match(it.id, it.text) }
    } else {
      dao.listAll().map { Match("legacy-${it.id}", it.text) }
    }
    return all.filter { Text.matchesWholeWords(query, it.text) }
  }

  /**
   * 2.0.1 · U3: dimentica proprio i ricordi [shown], quelli della conferma. Uno cambiato nel frattempo resta: il si' valeva
   * per il testo di prima. Torna quanti.
   */
  suspend fun forgetShown(shown: List<Match>): Int {
    var removed = 0
    for (m in shown) {
      val book = readyBookOrNull()
      if (vault != null && book?.memories?.value?.none { it.id == m.id && it.text == m.text } != false) continue
      if (forget(m.id)) removed++
    }
    return removed
  }

  suspend fun clear() {
    forgetAll()
  }

  private suspend fun readyBookOrNull(): AiMemoryBook? {
    val v = vault ?: return null
    return (v.ensureOpen() as? MemoryVaultState.Ready)?.book
  }

  private suspend fun archiveOf(v: MemoryVault): String? = withContext(Dispatchers.IO) { v.archive }

  private data class GrantCheck(val enabledGrants: Set<String>, val invalidatedEvidence: Set<String>)

  /** R4: i grant attualmente abilitati in `aria_grants` e gli id di prove invalidate (`valid = 0`), solo se servono. */
  private suspend fun activeGrantCheck(memories: Collection<AiMemory>): GrantCheck? {
    val durable = durableDao ?: return null
    val needsCheck = memories.any { m -> m.origin != AiMemory.OriginStatement && m.evidence.any { it.grant != null || it.id.isNotBlank() } }
    if (!needsCheck) return null
    val enabled = durable.grants().filter { it.enabled }.mapTo(HashSet()) { it.id }
    val invalidated = durable.invalidatedEvidenceIds().toHashSet()
    return GrantCheck(enabled, invalidated)
  }

  private fun isGrantAllowed(memory: AiMemory, check: GrantCheck?): Boolean {
    if (check == null || memory.origin == AiMemory.OriginStatement) return true
    val grants = memory.evidence.mapNotNull { it.grant }
    if (grants.any { it !in check.enabledGrants }) return false
    if (memory.evidence.any { it.id.isNotBlank() && it.id in check.invalidatedEvidence }) return false
    return true
  }

  /** In sola lettura: niente ricordi se c'e' un «Dimentica tutto» per quest'archivio (R4) o registro corrotto (R5). */
  private suspend fun readOnly(v: MemoryVault, rows: List<MemoryEntity>): List<MemoryEntity> = try {
    if (v.journal.forgetAllPending(archiveOf(v))) emptyList() else rows
  } catch (e: kotlinx.coroutines.CancellationException) {
    throw e
  } catch (_: Throwable) {
    emptyList()
  }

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
