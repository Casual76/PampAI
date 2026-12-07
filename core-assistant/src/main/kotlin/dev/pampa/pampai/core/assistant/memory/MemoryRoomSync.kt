package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.durable.DurableDao
import dev.pampa.pampai.core.assistant.durable.ExclusionScopes
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.durable.ProfileItem

/**
 * La memoria ha due copie durevoli: la cassaforte ([AiMemoryBook]) e Room (`memories`, `aria_profile`,
 * `aria_exclusions`). Qui sta l'ordine sicuro fra le due (F12.pampai.3, C2/C3/C6): **prima Room, poi la cassaforte**.
 * Se il processo muore a meta', Room dice gia' «dimenticato» e un nuovo passaggio non fa risorgere niente; il ricordo
 * ancora nella cassaforte si toglie alla riprova.
 */
internal class MemoryRoomSync(private val dao: MemoryDao, private val durable: DurableDao?) {

  /**
   * Marca dimenticati in Room i gemelli di [gone]: la riga `legacy-<id>`, ogni riga con lo stesso testo normalizzato
   * (un doppione scartato dal passaggio non risorge, C6), la riga `profile-<id>` e i fatti della ricerca con la stessa
   * chiave e lo stesso valore (o lo stesso testo), anche se il ricordo ha un id nato nella cassaforte (C2).
   */
  suspend fun forgotten(gone: Collection<AiMemory>) {
    if (gone.isEmpty()) return
    forgottenIds(gone.map { it.id })
    val texts = gone.map { textKey(it.text) }.toSet()
    dao.listAll().filter { textKey(it.text) in texts }.forEach { dao.markForgotten(it.id) }
    val profile = durable ?: return
    val items = profile.allProfile().filter { it.status in LIVE }
    items.filter { item -> gone.any { linked(it, item) } }.forEach { profile.forgetProfileItem(it.id) }
  }

  /** Per un id gia' tolto dalla cassaforte (riprova dopo un crash): basta l'id per `legacy-*` e `profile-*`. */
  suspend fun forgottenIds(ids: Collection<String>) {
    for (id in ids) {
      MemoryRepository.parseLegacyId(id)?.let { dao.markForgotten(it) }
      if (id.startsWith(PROFILE_PREFIX)) durable?.forgetProfileItem(id.removePrefix(PROFILE_PREFIX))
    }
  }

  /**
   * Il testo corretto di un ricordo passato da Room torna anche in Room (C6/R8), inclusi i gemelli deduplicati.
   * Usa `UPDATE ... WHERE forgotten = 0` (mai `@Update` sull'entita' letta) cosi' una dimenticanza concorrente non
   * viene mai sovrascritta. Restituisce le coppie `(id, vecchioTesto)` aggiornate per eventuale rollback.
   */
  suspend fun corrected(id: String, text: String, previousText: String? = null): List<Pair<Long, String>> {
    val legacy = MemoryRepository.parseLegacyId(id)
    val all = dao.listAll()
    val original = legacy?.let { lid -> all.firstOrNull { it.id == lid } }
    val oldKey = original?.let { textKey(it.text) } ?: previousText?.let(::textKey)
    if (legacy == null && oldKey == null) return emptyList()
    val targets = all.filter { (legacy != null && it.id == legacy) || (oldKey != null && textKey(it.text) == oldKey) }
    targets.forEach { dao.updateTextIfActive(it.id, text) }
    return targets.map { it.id to it.text }
  }

  /** R8: ripristina il vecchio testo su righe ancora attive se `book.correct` fallisce dopo l'aggiornamento Room-first. */
  suspend fun restoreCorrected(prior: List<Pair<Long, String>>) {
    for ((id, oldText) in prior) dao.updateTextIfActive(id, oldText)
  }

  /** Un ricordo della ricerca o una dichiarazione corretta dalla pagina Memoria supera il vecchio valore nel profilo (C2/R2). */
  suspend fun supersededInResearch(memory: AiMemory) {
    val profile = durable ?: return
    profile.allProfile().filter { it.status in LIVE && linked(memory, it) }.forEach { profile.supersedeItem(it.id) }
  }

  /** R2: su `OutcomeUpdated`, supera i precedenti `ProfileItem` `ACTIVE` dello stesso campo prima di attivare il nuovo. */
  suspend fun supersedeOtherActive(fieldOrKey: String?, keepIds: Set<String> = emptySet()) {
    val profile = durable ?: return
    val normalized = AiMemoryProposal.normalizeKey(fieldOrKey) ?: return
    profile.allProfile()
      .filter { it.status == ACTIVE && it.id !in keepIds && AiMemoryProposal.normalizeKey(it.field) == normalized }
      .forEach { profile.supersedeItem(it.id) }
  }

  /**
   * R2: «Annulla» su un aggiornamento (`OutcomeUpdated`) che mantiene lo stesso `id` nel book: dimentica in
   * `aria_profile` la versione annullata ([undone]) e riattiva l'eventuale versione superata corrispondente a
   * [restored] (oltre ad aggiornare l'eventuale riga legacy in `memories`).
   */
  suspend fun reverted(undone: AiMemory, restored: AiMemory) {
    corrected(restored.id, restored.text, previousText = undone.text)
    val profile = durable ?: return
    val all = profile.allProfile()
    all.filter { it.status in LIVE && linkedByContent(undone, it) && !linkedByContent(restored, it) }
      .forEach { profile.forgetProfileItem(it.id) }
    val alreadyActive = all.any { it.status == ACTIVE && linkedByContent(restored, it) }
    if (!alreadyActive) {
      all.filter { it.status == SUPERSEDED && linkedByContent(restored, it) }
        .maxByOrNull { it.revision }
        ?.let { profile.reactivateSuperseded(it.id) }
    }
  }

  /** «No, e non chiedere piu'» su una domanda della ricerca: anche la ricerca non impara piu' quel campo (C2/R1). */
  suspend fun excludeAskInResearch(text: String) {
    val profile = durable ?: return
    val fields = profile.allProfile().filter { it.value.isNotEmpty() && researchText(it.field, it.value) == text }.map { it.field }.distinct()
    for (field in fields) {
      if (ExclusionScopes.family(field) == null) continue
      val key = AiMemoryProposal.normalizeKey(field) ?: continue
      profile.exclusion(ProfileExclusion(memoryExclusionKey(AiMemoryExclusion(key = key)), field, null, null, false))
    }
  }

  /** Una domanda della ricerca ha avuto una risposta: i fatti in attesa con quel testo diventano [status]. */
  suspend fun settleAsk(text: String, status: String) {
    val profile = durable ?: return
    profile.allProfile().filter { it.status == PENDING && researchText(it.field, it.value) == text }.forEach { settle(profile, it, status) }
  }

  /**
   * Un fatto della ricerca e' entrato nella memoria (Ricorda, o «Ricorda da solo»): da ora la ricerca puo' usarlo.
   * Con [updated] (`OutcomeUpdated`, R2), i precedenti `ACTIVE` dello stesso campo vengono prima marcati `SUPERSEDED`.
   */
  suspend fun activated(memory: AiMemory, updated: Boolean = false) {
    val profile = durable ?: return
    val pending = profile.allProfile().filter { it.status == PENDING && linked(memory, it) }
    if (updated) {
      val key = memory.key ?: pending.firstOrNull()?.field
      supersedeOtherActive(key, keepIds = pending.mapTo(HashSet()) { it.id })
    }
    pending.forEach { profile.settlePending(it.id, ACTIVE) }
  }

  /** Il fatto della ricerca [id] passa da «in attesa» a [status] (dimenticato: anche il valore se ne va). */
  suspend fun settle(id: String, status: String, updated: Boolean = false) {
    val profile = durable ?: return
    val item = profile.profile(id)?.takeIf { it.status == PENDING } ?: return
    if (updated && status == ACTIVE) supersedeOtherActive(item.field, keepIds = setOf(item.id))
    settle(profile, item, status)
  }

  private suspend fun settle(profile: DurableDao, item: ProfileItem, status: String) {
    if (status == FORGOTTEN) profile.forgetProfileItem(item.id) else profile.settlePending(item.id, status)
  }

  /** R2: un'esclusione chiude anche eventuali righe `PENDING` corrispondenti in `aria_profile`. */
  suspend fun forgetPendingMatching(exclusion: AiMemoryExclusion) {
    val profile = durable ?: return
    val all = profile.allProfile()
    val pending = all.filter { it.status == PENDING }
    if (pending.isEmpty()) return
    val grants = profile.grants()
    val evidenceById = profile.validEvidence().associateBy { it.id }
    val depsByItem = profile.allDependencies().groupBy({ it.itemId }, { it.evidenceId })
    val hasResearchScope = exclusion.key != null || exclusion.grant != null || exclusion.record != null
    val probe = if (!hasResearchScope) null else ProfileExclusion(
      key = memoryExclusionKey(exclusion),
      field = exclusion.key?.let { k -> all.firstOrNull { AiMemoryProposal.normalizeKey(it.field) == k }?.field ?: k },
      grantId = exclusion.grant,
      recordKey = exclusion.record,
      unmapped = false,
    )
    for (item in pending) {
      val itemKey = AiMemoryProposal.normalizeKey(item.field)
      val proofs = depsByItem[item.id].orEmpty().mapNotNull { eid ->
        val e = evidenceById[eid] ?: return@mapNotNull null
        AiMemoryEvidence(e.id, e.grantId, grants.firstOrNull { it.id == e.grantId }?.app, e.recordKey, e.observedAt ?: e.syncedAt, AiMemoryProposal.normalizeKey(e.field))
      }
      val app = proofs.mapNotNull { it.app }.distinct().singleOrNull()
      val matchesMemory = exclusion.matches(itemKey, app, proofs) || (exclusion.app != null && proofs.any { it.app == exclusion.app })
      // R2: verifica ogni prova reale della proposta (mai il grant dell'esclusione al posto di quello della proposta!).
      val matchesResearch = probe != null && (
        if (proofs.isEmpty()) ExclusionScopes.blocksValue(probe, item.field, null, null, grants)
        else proofs.any { p -> ExclusionScopes.blocksValue(probe, item.field, p.grant, p.record, grants) }
      )
      if (matchesMemory || matchesResearch) profile.forgetProfileItem(item.id)
    }
  }

  /**
   * «Dimentica e non imparare piu'» o «Escludi» dalla memoria valgono anche per la ricerca (C2), ma **solo** per chiavi
   * o prove della ricerca (R1): una chiave puramente di chat con `grantId = null` non va mai scritta in
   * `aria_exclusions`, perche' `ExclusionScopes.blocksRead` bloccherebbe tutte le letture ClasseViva/Fluidify.
   */
  suspend fun excludedInResearch(exclusion: AiMemoryExclusion, gone: Collection<AiMemory>) {
    val profile = durable ?: return
    val key = exclusion.key
    if (key == null && exclusion.grant == null && exclusion.record == null) return
    val allProfile = profile.allProfile()
    val matchedProfile = key?.let { k -> allProfile.filter { AiMemoryProposal.normalizeKey(it.field) == k } }.orEmpty()
    val field = key?.let { k ->
      matchedProfile.firstOrNull()?.field
        ?: gone.flatMap { it.evidence }.mapNotNull { it.field }.firstOrNull { AiMemoryProposal.normalizeKey(it) == k }
        ?: k
    }
    if (exclusion.grant != null || exclusion.record != null || (field != null && ExclusionScopes.family(field) != null)) {
      profile.exclusion(ProfileExclusion(memoryExclusionKey(exclusion), field, exclusion.grant, exclusion.record, false))
      return
    }
    val evidenceGrants = (gone.flatMap { it.evidence }.mapNotNull { it.grant } +
      matchedProfile.flatMap { item -> profile.dependencies(item.id).mapNotNull { dep -> profile.evidence(dep.evidenceId)?.grantId } }).distinct()
    for (grant in evidenceGrants) {
      val scoped = exclusion.copy(grant = grant)
      profile.exclusion(ProfileExclusion(memoryExclusionKey(scoped), field, grant, null, false))
    }
  }

  /** «Consenti di nuovo» dalla memoria toglie anche le esclusioni della ricerca che dicono la stessa cosa (C12/R1). */
  suspend fun includedInResearch(exclusion: AiMemoryExclusion) {
    val profile = durable ?: return
    profile.exclusions().filter { row ->
      !row.unmapped && (row.key == memoryExclusionKey(exclusion) ||
        (AiMemoryProposal.normalizeKey(row.field) == exclusion.key &&
          (row.grantId == exclusion.grant || (exclusion.grant == null && row.key.startsWith(MEMORY_EXCLUSION_PREFIX))) &&
          row.recordKey == exclusion.record))
    }.forEach { profile.reenable(it.key) }
  }

  // --- Revoche: Room prima, poi la cassaforte (stessi criteri dell'engine) ---

  suspend fun forgetKeyInRoom(key: String, grant: String? = null, record: String? = null) {
    val profile = durable ?: return
    val normalized = AiMemoryProposal.normalizeKey(key) ?: return
    val evidenceById = profile.validEvidence().associateBy { it.id }
    val depsByItem = profile.allDependencies().groupBy({ it.itemId }, { it.evidenceId })
    for (item in profile.allProfile().filter { it.status in LIVE && AiMemoryProposal.normalizeKey(it.field) == normalized }) {
      if (grant == null && record == null) {
        profile.forgetProfileItem(item.id)
      } else {
        val proofs = depsByItem[item.id].orEmpty().mapNotNull { evidenceById[it] }
        if (proofs.any { (grant == null || it.grantId == grant) && (record == null || it.recordKey == record) }) {
          profile.forgetProfileItem(item.id)
        }
      }
    }
  }

  suspend fun forgetKey(book: AiMemoryBook, key: String, grant: String? = null, record: String? = null): Int {
    val probe = AiMemoryExclusion(key = key, grant = grant, record = record)
    val targets = book.memories.value.filter { probe.matches(it.key, it.source.app, it.evidence) }
    forgotten(targets)
    forgetKeyInRoom(key, grant, record)
    var removed = 0
    for (m in targets) if (book.forget(m.id)) removed++
    return removed
  }

  suspend fun forgetAllInRoom() {
    dao.markAllForgotten()
    durable?.forgetAllProfile()
  }

  suspend fun forgetFromAppInRoom(app: String, onlyProposed: Boolean = false) {
    if (!onlyProposed) durable?.forgetProfileByApp(app)
  }

  suspend fun forgetFromGrantInRoom(grant: String, record: String? = null) {
    if (record == null) durable?.forgetProfileByGrant(grant)
  }

  suspend fun forgetFromGrant(book: AiMemoryBook, grant: String, record: String?): Int {
    val gone = book.memories.value.filter { m ->
      m.origin != AiMemory.OriginStatement && m.evidence.any { it.grant == grant && (record == null || it.record == record) }
    }
    forgotten(gone)
    forgetFromGrantInRoom(grant, record)
    return book.forgetFromGrant(grant, record)
  }

  suspend fun forgetFromApp(book: AiMemoryBook, app: String, onlyProposed: Boolean): Int {
    val gone = book.memories.value.filter { m ->
      (m.source.app == app || m.evidence.any { it.app == app }) && (!onlyProposed || m.source.fromApp)
    }
    forgotten(gone)
    forgetFromAppInRoom(app, onlyProposed)
    return book.forgetFromApp(app, onlyProposed)
  }

  suspend fun forgetAll(book: AiMemoryBook): Int {
    forgetAllInRoom()
    return book.forgetAll()
  }

  /** R12: i testi delle righe `PENDING` in `aria_profile` che hanno almeno una prova appartenente ad [app] (anche multi-app). */
  suspend fun pendingTextsForApp(app: String): Set<String> {
    val profile = durable ?: return emptySet()
    val grantApps = profile.grants().associate { it.id to it.app }
    val evById = profile.validEvidence().associateBy { it.id }
    val depsByItem = profile.allDependencies().groupBy({ it.itemId }, { it.evidenceId })
    return profile.allProfile()
      .filter { it.status == PENDING && it.value.isNotEmpty() }
      .filter { item -> depsByItem[item.id].orEmpty().any { eid -> evById[eid]?.grantId?.let { grantApps[it] } == app } }
      .mapTo(HashSet()) { researchText(it.field, it.value) }
  }

  /** R12: tutte le app di provenienza delle righe `PENDING` in `aria_profile` con testo [text]. */
  suspend fun appsForPendingText(text: String): Set<String> {
    val profile = durable ?: return emptySet()
    val grantApps = profile.grants().associate { it.id to it.app }
    val evById = profile.validEvidence().associateBy { it.id }
    val depsByItem = profile.allDependencies().groupBy({ it.itemId }, { it.evidenceId })
    val apps = HashSet<String>()
    for (item in profile.allProfile().filter { it.status == PENDING && it.value.isNotEmpty() && researchText(it.field, it.value) == text }) {
      for (eid in depsByItem[item.id].orEmpty()) {
        evById[eid]?.grantId?.let { grantApps[it] }?.let(apps::add)
      }
    }
    return apps
  }

  /**
   * Blocca (o sblocca) l'app [app]. L'engine chiude solo le domande proposte dall'app col ponte: qui si chiudono anche
   * quelle della ricerca sui suoi dati (anche multi-app con `source.app == null`, R12), che altrimenti con un Ricorda
   * tornerebbero di nascosto (C12).
   */
  suspend fun setAppBlocked(
    book: AiMemoryBook,
    app: String,
    blocked: Boolean,
    extraAppsForAsk: (String) -> Set<String> = { emptySet() },
  ) {
    book.setAppBlocked(app, blocked)
    if (!blocked) return
    val roomPendingTexts = pendingTextsForApp(app)
    for (ask in book.pending.value.filter { it.source.app == app || app in extraAppsForAsk(it.id) || it.text in roomPendingTexts }) {
      settleAsk(ask.text, FORGOTTEN)
      book.answer(ask.id, accept = false)
    }
  }

  /** R12: blocca prima l'app (chiudendo le domande e impedendo nuove pubblicazioni) e poi dimentica i suoi ricordi. */
  suspend fun forgetAndBlockApp(
    book: AiMemoryBook,
    app: String,
    extraAppsForAsk: (String) -> Set<String> = { emptySet() },
  ): Int {
    setAppBlocked(book, app, blocked = true, extraAppsForAsk = extraAppsForAsk)
    return forgetFromApp(book, app, onlyProposed = false)
  }

  /** Applica una revoca rimasta in attesa (C3/R3/R12): la stessa strada di quando la cassaforte era pronta. */
  suspend fun apply(book: AiMemoryBook, intent: MemoryIntent) {
    when (intent.op) {
      MemoryIntent.FORGET_ALL -> forgetAll(book)
      MemoryIntent.FORGET_APP -> intent.app?.let { forgetFromApp(book, it, intent.onlyProposed) }
      MemoryIntent.FORGET_GRANT -> intent.grant?.let { forgetFromGrant(book, it, intent.record) }
      MemoryIntent.BLOCK_APP -> intent.app?.let { setAppBlocked(book, it, intent.blocked) }
      MemoryIntent.FORGET_KEY -> intent.key?.let { forgetKey(book, it, intent.grant, intent.record) }
      MemoryIntent.FORGET_AND_BLOCK_APP -> intent.app?.let { forgetAndBlockApp(book, it) }
    }
  }

  companion object {
    const val ACTIVE = "ACTIVE"
    const val PENDING = "PENDING"
    const val SUPERSEDED = "SUPERSEDED"
    const val FORGOTTEN = "FORGOTTEN"
    private val LIVE = setOf(ACTIVE, PENDING)
    private const val PROFILE_PREFIX = "profile-"
    private const val MEMORY_EXCLUSION_PREFIX = "memoria:"
    private val MARKS = Regex("\\p{M}+")
    private val APOSTROPHES = Regex("['’`´]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Lo stesso fatto come lo vede la cassaforte quando toglie i doppioni (`importLegacy`): maiuscole, accenti,
     * apostrofi, punteggiatura e spazi non contano. Serve perche' un gemello scartato dal passaggio non risorga (C6).
     */
    fun textKey(text: String): String {
      val decomposed = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
      return decomposed.replace(MARKS, "").replace(APOSTROPHES, " ").replace(NON_WORD, " ").trim()
    }

    /** Il testo con cui la ricerca scrive un fatto nella memoria: «<campo leggibile>: <valore>». */
    fun researchText(field: String, value: String): String =
      AiMemoryProposal.cleanText("${ProfileFieldLabels.label(field)}: $value") ?: value

    /** Vero se il ricordo [memory] e il fatto della ricerca [item] sono lo stesso fatto. */
    fun linked(memory: AiMemory, item: ProfileItem): Boolean {
      if (memory.id == PROFILE_PREFIX + item.id) return true
      return linkedByContent(memory, item)
    }

    /** Vero se [memory] e [item] rappresentano lo stesso campo/valore o testo, indipendentemente dall'id. */
    fun linkedByContent(memory: AiMemory, item: ProfileItem): Boolean {
      val key = memory.key
      if (key != null && memory.value != null && AiMemoryProposal.normalizeKey(item.field) == key && item.value == memory.value) return true
      return item.value.isNotEmpty() && researchText(item.field, item.value) == memory.text
    }

    fun memoryExclusionKey(exclusion: AiMemoryExclusion): String =
      MEMORY_EXCLUSION_PREFIX + listOf(exclusion.key, exclusion.app, exclusion.grant, exclusion.record).joinToString("|") { it.orEmpty() }
  }
}
