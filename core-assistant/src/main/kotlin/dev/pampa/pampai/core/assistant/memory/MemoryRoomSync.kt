package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.durable.DurableDao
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

  /** Il testo corretto di un ricordo passato da Room torna anche in Room (C6, Opus P8). */
  suspend fun corrected(id: String, text: String) {
    val legacy = MemoryRepository.parseLegacyId(id) ?: return
    dao.listAll().firstOrNull { it.id == legacy }?.let { dao.update(it.copy(text = text)) }
  }

  /** Un ricordo nato dalla ricerca e' stato corretto a mano: la versione della ricerca non torna nel prompt (C2). */
  suspend fun supersededInResearch(memory: AiMemory) {
    val profile = durable ?: return
    profile.allProfile().filter { it.status in LIVE && it.kind != "USER_STATEMENT" && linked(memory, it) }.forEach { profile.supersedeItem(it.id) }
  }

  /** «No, e non chiedere piu'» su una domanda della ricerca: anche la ricerca non impara piu' quel campo (C2). */
  suspend fun excludeAskInResearch(text: String) {
    val profile = durable ?: return
    val fields = profile.allProfile().filter { it.value.isNotEmpty() && researchText(it.field, it.value) == text }.map { it.field }.distinct()
    for (field in fields) {
      val key = AiMemoryProposal.normalizeKey(field) ?: continue
      profile.exclusion(ProfileExclusion(memoryExclusionKey(AiMemoryExclusion(key = key)), field, null, null, false))
    }
  }

  /** Una domanda della ricerca ha avuto una risposta: i fatti in attesa con quel testo diventano [status]. */
  suspend fun settleAsk(text: String, status: String) {
    val profile = durable ?: return
    profile.allProfile().filter { it.status == PENDING && researchText(it.field, it.value) == text }.forEach { settle(profile, it, status) }
  }

  /** Un fatto della ricerca e' entrato nella memoria (Ricorda, o «Ricorda da solo»): da ora la ricerca puo' usarlo. */
  suspend fun activated(memory: AiMemory) {
    val profile = durable ?: return
    profile.allProfile().filter { it.status == PENDING && linked(memory, it) }.forEach { profile.settlePending(it.id, ACTIVE) }
  }

  /** Il fatto della ricerca [id] passa da «in attesa» a [status] (dimenticato: anche il valore se ne va). */
  suspend fun settle(id: String, status: String) {
    val profile = durable ?: return
    profile.profile(id)?.takeIf { it.status == PENDING }?.let { settle(profile, it, status) }
  }

  private suspend fun settle(profile: DurableDao, item: ProfileItem, status: String) {
    if (status == FORGOTTEN) profile.forgetProfileItem(item.id) else profile.settlePending(item.id, status)
  }

  /** «Dimentica e non imparare piu'» o «Escludi» dalla memoria valgono anche per la ricerca (C2). */
  suspend fun excludedInResearch(exclusion: AiMemoryExclusion, gone: Collection<AiMemory>) {
    val profile = durable ?: return
    val key = exclusion.key
    if (key == null && exclusion.grant == null && exclusion.record == null) return
    val field = key?.let { k ->
      profile.allProfile().firstOrNull { AiMemoryProposal.normalizeKey(it.field) == k }?.field
        ?: gone.flatMap { it.evidence }.mapNotNull { it.field }.firstOrNull { AiMemoryProposal.normalizeKey(it) == k }
        ?: k
    }
    profile.exclusion(ProfileExclusion(memoryExclusionKey(exclusion), field, exclusion.grant, exclusion.record, false))
  }

  /** «Consenti di nuovo» dalla memoria toglie anche le esclusioni della ricerca che dicono la stessa cosa (C12). */
  suspend fun includedInResearch(exclusion: AiMemoryExclusion) {
    val profile = durable ?: return
    profile.exclusions().filter { row ->
      !row.unmapped && (row.key == memoryExclusionKey(exclusion) ||
        (AiMemoryProposal.normalizeKey(row.field) == exclusion.key && row.grantId == exclusion.grant && row.recordKey == exclusion.record))
    }.forEach { profile.reenable(it.key) }
  }

  // --- Revoche: Room prima, poi la cassaforte (stessi criteri dell'engine) ---

  suspend fun forgetFromGrant(book: AiMemoryBook, grant: String, record: String?): Int {
    val gone = book.memories.value.filter { m ->
      m.origin != AiMemory.OriginStatement && m.evidence.any { it.grant == grant && (record == null || it.record == record) }
    }
    forgotten(gone)
    if (record == null) durable?.forgetProfileByGrant(grant)
    return book.forgetFromGrant(grant, record)
  }

  suspend fun forgetFromApp(book: AiMemoryBook, app: String, onlyProposed: Boolean): Int {
    val gone = book.memories.value.filter { m ->
      (m.source.app == app || m.evidence.any { it.app == app }) && (!onlyProposed || m.source.fromApp)
    }
    forgotten(gone)
    if (!onlyProposed) durable?.forgetProfileByApp(app)
    return book.forgetFromApp(app, onlyProposed)
  }

  suspend fun forgetAll(book: AiMemoryBook): Int {
    dao.markAllForgotten()
    durable?.forgetAllProfile()
    return book.forgetAll()
  }

  /**
   * Blocca (o sblocca) l'app [app]. L'engine chiude solo le domande proposte dall'app col ponte: qui si chiudono anche
   * quelle della ricerca sui suoi dati, che altrimenti con un Ricorda tornerebbero di nascosto (C12).
   */
  suspend fun setAppBlocked(book: AiMemoryBook, app: String, blocked: Boolean) {
    book.setAppBlocked(app, blocked)
    if (!blocked) return
    for (ask in book.pending.value.filter { it.source.app == app }) {
      settleAsk(ask.text, FORGOTTEN)
      book.answer(ask.id, accept = false)
    }
  }

  /** Applica una revoca rimasta in attesa (C3): la stessa strada di quando la cassaforte era pronta. */
  suspend fun apply(book: AiMemoryBook, intent: MemoryIntent) {
    when (intent.op) {
      MemoryIntent.FORGET_ALL -> forgetAll(book)
      MemoryIntent.FORGET_APP -> intent.app?.let { forgetFromApp(book, it, intent.onlyProposed) }
      MemoryIntent.FORGET_GRANT -> intent.grant?.let { forgetFromGrant(book, it, intent.record) }
      MemoryIntent.BLOCK_APP -> intent.app?.let { setAppBlocked(book, it, intent.blocked) }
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
      val key = memory.key
      if (key != null && memory.value != null && AiMemoryProposal.normalizeKey(item.field) == key && item.value == memory.value) return true
      return item.value.isNotEmpty() && researchText(item.field, item.value) == memory.text
    }

    fun memoryExclusionKey(exclusion: AiMemoryExclusion): String =
      MEMORY_EXCLUSION_PREFIX + listOf(exclusion.key, exclusion.app, exclusion.grant, exclusion.record).joinToString("|") { it.orEmpty() }
  }
}
