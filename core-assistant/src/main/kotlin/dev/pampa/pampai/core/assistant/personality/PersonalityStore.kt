package dev.pampa.pampai.core.assistant.personality

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultSection
import java.io.FileNotFoundException
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Dove stanno `soul.md` e `soul-history.json`: la cassaforte vera o, nelle prove, la memoria. */
interface PersonalityFiles {
  /** Il testo del file [name], o null se non c'e'. Lancia se c'e' ma non si legge (mai un «vuoto» al posto di un errore). */
  suspend fun read(name: String): String?

  /** Scrive [text] al posto del file [name], tutto o niente. */
  suspend fun write(name: String, text: String)
}

/** I file cifrati della sezione `aria-personality` di [FluidVault] (`VaultAccess.Device()`), separata dalla memoria. */
class VaultPersonalityFiles(private val section: () -> VaultSection) : PersonalityFiles {
  override suspend fun read(name: String): String? = try {
    section().file(name).read().toString(Charsets.UTF_8)
  } catch (_: FileNotFoundException) {
    null
  }

  override suspend fun write(name: String, text: String) {
    section().file(name).write(text.toByteArray(Charsets.UTF_8))
  }
}

/** I file in memoria, per le prove: si possono far fallire le letture e le scritture. */
class InMemoryPersonalityFiles : PersonalityFiles {
  private val files = ConcurrentHashMap<String, String>()

  /** Non nullo: ogni lettura lancia questo errore (una cassaforte che non si decifra). */
  @Volatile var readFailure: Throwable? = null

  /** Non nullo: ogni scrittura lancia questo errore. */
  @Volatile var writeFailure: Throwable? = null

  /** Quante scritture sono riuscite. */
  @Volatile var writes: Int = 0
    private set

  fun peek(name: String): String? = files[name]

  fun put(name: String, text: String) {
    files[name] = text
  }

  override suspend fun read(name: String): String? {
    readFailure?.let { throw it }
    return files[name]
  }

  override suspend fun write(name: String, text: String) {
    writeFailure?.let { throw it }
    files[name] = text
    writes++
  }
}

/**
 * F12.pampai.20a · La cassaforte della personalita' di Aria: `soul.md` (al piu' 1.500 caratteri, tre sezioni) e
 * `soul-history.json` (le versioni, al piu' 100, le piu' vecchie accorpate; il registro dei cambi di Aria per il tetto del
 * giorno), cifrati nella sezione `aria-personality` di [FluidVault], fuori dal backup e separati da `MemoryVault`.
 *
 * - **Il testo vero e' nella cronologia**: si scrive prima `soul-history.json` (che porta il testo corrente), poi `soul.md`.
 *   Se un processo muore fra le due, alla riapertura vale la cronologia.
 * - **Fail-safe**: se la cassaforte non si legge (decifratura, telefono non ancora sbloccato dopo l'accensione, JSON rotto),
 *   non si scrive ne' si cancella mai niente: [PersonalitySnapshot.readOnlyProblem] lo dice, il prompt usa il testo di
 *   partenza e ogni scrittura e' rifiutata. Al prossimo uso si riprova a leggere.
 * - Tutte le scritture vanno in fila (un [Mutex]), su IO.
 */
@Singleton
class PersonalityStore(
  private val files: PersonalityFiles,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val newId: () -> String = { UUID.randomUUID().toString() },
  private val zone: () -> ZoneId = { ZoneId.systemDefault() },
  private val clock: () -> Long = System::currentTimeMillis,
) {

  @Inject
  constructor(@ApplicationContext context: Context) : this(
    VaultPersonalityFiles { FluidVault.get(context).section(VAULT_SECTION, VaultAccess.Device()) },
  )

  private val mutex = Mutex()
  @Volatile private var data: PersonalityHistoryFile? = null
  @Volatile private var problem: String? = null

  private val baseText: String by lazy { AriaPersonalityResources.basePrompt() }

  /** Il testo di partenza, nelle tre sezioni canoniche. */
  val defaultSoul: String by lazy { PersonalityText.canonicalize(AriaPersonalityResources.defaultSoul()) }

  private val stateFlow = MutableStateFlow(
    PersonalitySnapshot(
      baseText = "", soulText = "", isDefault = true, history = emptyList(), readOnlyProblem = null,
      dailyAriaChangesUsed = 0, loaded = false,
    ),
  )

  /** Lo stato per la pagina e per il motore. Si riempie al primo [ensureLoaded]. */
  val state: StateFlow<PersonalitySnapshot> = stateFlow.asStateFlow()

  /**
   * Legge la cassaforte una volta, su IO. Se non si legge, lo dice in [PersonalitySnapshot.readOnlyProblem] e riprova alla
   * chiamata dopo; non scrive mai niente.
   */
  suspend fun ensureLoaded() {
    if (data != null) return
    mutex.withLock { loadLocked() }
  }

  /** Riprova a leggere una cassaforte che non si leggeva («Riprova» della pagina). */
  suspend fun retry() = ensureLoaded()

  /**
   * `soul.md` per il prompt di sistema: dalla memoria dopo la prima lettura. Con la cassaforte illeggibile, il testo di
   * partenza (in sola lettura: niente si azzera).
   */
  suspend fun currentSoulForPrompt(): String {
    ensureLoaded()
    return data?.current ?: defaultSoul
  }

  /** «Salva» della pagina: il testo dell'utente, nelle tre sezioni, al piu' 1.500 caratteri, senza segreti. */
  suspend fun applyUserEdit(newSoul: String, nowMillis: Long): PersonalityWriteResult = write { current ->
    val text = PersonalityText.canonicalize(newSoul)
    when {
      text.length > PersonalityPolicy.MAX_SOUL_CHARS -> PersonalityWriteResult.Refused(
        "too_long", "La personalità può avere al più ${PersonalityPolicy.MAX_SOUL_CHARS} caratteri: accorcia un po' il testo.",
      ) to null

      AiMemoryPolicy.looksSecret(text) -> PersonalityWriteResult.Refused(
        "secret", "Sembra che ci sia una password, una chiave o un dato sensibile: toglilo prima di salvare.",
      ) to null

      text == current.current -> PersonalityWriteResult.Unchanged(text) to null
      else -> {
        val version = PersonalityVersion(newId(), nowMillis, PersonalityAuthor.USER, text)
        PersonalityWriteResult.Saved(version.id, text) to current.withVersion(version, nowMillis)
      }
    }
  }

  /**
   * Un cambio di Aria (`aggiorna_personalita`) dopo i controlli sul contesto fatti dallo strumento: il tetto del giorno, i
   * tetti di lunghezza, i filtri sul contenuto ([PersonalityPolicy]), il prima che deve esserci nella sezione, i 1.500
   * caratteri. Applicato, la nuova versione entra nella cronologia col prima di tutto `soul.md`, per un «Annulla» esatto.
   */
  suspend fun applyAriaChange(
    section: PersonalitySection,
    before: String,
    after: String,
    reason: String,
    sourceLabel: String?,
    nowMillis: Long,
    zone: ZoneId,
  ): PersonalityApplyResult {
    ensureLoaded()
    return mutex.withLock {
      val current = data
      if (current == null || problem != null) return@withLock PersonalityApplyResult.Refused("read_only", READ_ONLY_TOOL)
      val cleanBefore = before.replace("\r\n", "\n")
      val cleanAfter = PersonalityText.normalize(after)
      val cleanReason = PersonalityText.normalize(reason).replace('\n', ' ')
      val refusal = refuseAriaChange(current, cleanBefore, cleanAfter, cleanReason, nowMillis, zone)
      if (refusal != null) return@withLock refusal
      val edit = PersonalityText.replaceInSection(current.current, section, cleanBefore, cleanAfter)
      val text = when (edit) {
        is PersonalityText.Edit.Done -> edit.text
        PersonalityText.Edit.NotFound -> return@withLock PersonalityApplyResult.Refused(
          "not_found", "il testo «prima» non c'è nella parte «${section.heading}»: copialo esatto, o lascialo vuoto per aggiungere.",
        )
        PersonalityText.Edit.Ambiguous -> return@withLock PersonalityApplyResult.Refused(
          "ambiguous", "il testo «prima» compare più volte nella parte «${section.heading}»: usane un pezzo più lungo.",
        )
      }
      if (text.length > PersonalityPolicy.MAX_SOUL_CHARS) {
        return@withLock PersonalityApplyResult.Refused(
          "soul_full", "la personalità supererebbe i ${PersonalityPolicy.MAX_SOUL_CHARS} caratteri: prima accorcia o togli qualcosa.",
        )
      }
      if (text == current.current) return@withLock PersonalityApplyResult.Refused("unchanged", "il cambio non cambia niente.")
      // B4: chiude il montaggio split-token su 2+ cambi validando il testo risultante (sezione + contesto toccato + segreti su tutto soul.md).
      refuseResultingSoul(current.current, text, section)?.let { return@withLock it }
      val version = PersonalityVersion(
        id = newId(), atMillis = nowMillis, author = PersonalityAuthor.ARIA, text = text, previousText = current.current,
        section = section.argument, before = cleanBefore, after = cleanAfter, reason = cleanReason, source = sourceLabel,
      )
      val next = current.withVersion(version, nowMillis).copy(ariaChanges = recentChanges(current.ariaChanges + nowMillis, nowMillis))
      if (!commitLocked(next)) return@withLock PersonalityApplyResult.Refused("write_failed", WRITE_FAILED_TOOL)
      PersonalityApplyResult.Applied(
        versionId = version.id, previousSoul = current.current, newSoul = text, section = section,
        beforeExcerpt = cleanBefore, afterExcerpt = cleanAfter, reason = cleanReason, sourceLabel = sourceLabel,
      )
    }
  }

  private fun refuseAriaChange(
    current: PersonalityHistoryFile,
    before: String,
    after: String,
    reason: String,
    nowMillis: Long,
    zone: ZoneId,
  ): PersonalityApplyResult.Refused? {
    if (changesOn(current.ariaChanges, nowMillis, zone) >= PersonalityPolicy.MAX_CHANGES_PER_DAY) {
      return PersonalityApplyResult.Refused(
        "daily_limit",
        "oggi la personalità è già cambiata ${PersonalityPolicy.MAX_CHANGES_PER_DAY} volte: niente altri cambi fino a domani.",
      )
    }
    PersonalityPolicy.validateChange(before, after, reason)?.let { return PersonalityApplyResult.Refused(it.code, it.message) }
    if (AiMemoryPolicy.looksSecret(before)) return PersonalityApplyResult.Refused("secret", "il testo «prima» sembra un dato sensibile.")
    for (text in listOf(after, reason)) {
      PersonalityPolicy.validateContent(text)?.let { return PersonalityApplyResult.Refused(it.code, it.message) }
    }
    return null
  }

  /**
   * B4 · Controlla il risultato di [PersonalityText.replaceInSection] contro il montaggio split-token in piu' cambi:
   * - segreti sull'intero `soul.md` risultante;
   * - se la sezione era gia' pulita, valida l'intera sezione risultante;
   * - se l'utente aveva gia' testo proprio non conforme altrove nella stessa sezione, valida comunque le righe toccate dal
   *   cambio piu' quelle adiacenti, cosi' un cambio di Aria non puo' mai comporre link/email/telefoni/tool/override.
   */
  private fun refuseResultingSoul(
    previousSoul: String,
    newSoul: String,
    section: PersonalitySection,
  ): PersonalityApplyResult.Refused? {
    if (AiMemoryPolicy.looksSecret(newSoul)) {
      return PersonalityApplyResult.Refused("secret", "sembra una password, una chiave o un dato sensibile: non va nella personalità.")
    }
    val beforeSection = PersonalityText.sections(previousSoul)[section].orEmpty()
    val afterSection = PersonalityText.sections(newSoul)[section].orEmpty()
    if (PersonalityPolicy.validateContent(beforeSection) == null) {
      PersonalityPolicy.validateContent(afterSection)?.let { return PersonalityApplyResult.Refused(it.code, it.message) }
      return null
    }
    val oldLines = beforeSection.lines()
    val newLines = afterSection.lines()
    var prefix = 0
    while (prefix < oldLines.size && prefix < newLines.size && oldLines[prefix] == newLines[prefix]) prefix++
    var suffix = 0
    while (suffix < oldLines.size - prefix && suffix < newLines.size - prefix &&
      oldLines[oldLines.lastIndex - suffix] == newLines[newLines.lastIndex - suffix]) {
      suffix++
    }
    val from = (prefix - 1).coerceAtLeast(0)
    val to = (newLines.size - suffix).coerceAtMost(newLines.lastIndex)
    if (from <= to && newLines.isNotEmpty()) {
      val touched = newLines.subList(from, to + 1).joinToString("\n")
      PersonalityPolicy.validateContent(touched)?.let { return PersonalityApplyResult.Refused(it.code, it.message) }
    }
    return null
  }

  /**
   * «Annulla» dalla card della chat: se il cambio e' ancora l'ultimo, torna esattamente al testo di prima; se dopo ci sono
   * stati altri cambi, toglie solo il suo pezzo, se c'e' ancora com'era. Una versione nuova ([PersonalityAuthor.UNDO]) lo
   * registra; un secondo «Annulla» non fa niente.
   */
  suspend fun undoChange(versionId: String, nowMillis: Long): PersonalityUndoResult {
    ensureLoaded()
    return mutex.withLock {
      val current = data
      if (current == null || problem != null) return@withLock PersonalityUndoResult.Refused("read_only", READ_ONLY_USER)
      val version = current.versions.firstOrNull { it.id == versionId && it.author == PersonalityAuthor.ARIA }
        ?: return@withLock PersonalityUndoResult.NotFound
      if (version.undone) return@withLock PersonalityUndoResult.AlreadyUndone
      val target = undoTarget(current.current, version) ?: return@withLock PersonalityUndoResult.Stale(
        "Questo cambio è già stato modificato dopo: puoi tornare a una versione dalla cronologia.",
      )
      if (target.length > PersonalityPolicy.MAX_SOUL_CHARS) {
        return@withLock PersonalityUndoResult.Stale(
          "Annullare questo cambio farebbe superare i ${PersonalityPolicy.MAX_SOUL_CHARS} caratteri: puoi tornare a una versione dalla cronologia.",
        )
      }
      val undo = PersonalityVersion(
        id = newId(), atMillis = nowMillis, author = PersonalityAuthor.UNDO, text = target, restoredFrom = version.id,
        section = version.section, before = version.after, after = version.before,
      )
      val marked = current.copy(versions = current.versions.map { if (it.id == version.id) it.copy(undone = true) else it })
      if (!commitLocked(marked.withVersion(undo, nowMillis))) {
        return@withLock PersonalityUndoResult.Refused("write_failed", WRITE_FAILED_USER)
      }
      PersonalityUndoResult.Undone(undo.id, target)
    }
  }

  private fun undoTarget(current: String, version: PersonalityVersion): String? {
    if (current == version.text) return version.previousText
    val section = PersonalitySection.fromArgument(version.section) ?: return null
    val after = version.after.orEmpty()
    if (after.isEmpty()) return null
    val edit = PersonalityText.replaceInSection(current, section, after, version.before.orEmpty())
    return (edit as? PersonalityText.Edit.Done)?.text
  }

  /** «Torna a questa versione»: una versione nuova col testo di [versionId], a sua volta reversibile. */
  suspend fun restoreVersion(versionId: String, nowMillis: Long): PersonalityWriteResult = write { current ->
    val source = current.versions.firstOrNull { it.id == versionId }
    when {
      source == null -> PersonalityWriteResult.Refused("not_found", "Questa versione non c'è più nella cronologia.") to null
      source.text == current.current -> PersonalityWriteResult.Unchanged(source.text) to null
      else -> {
        val version = PersonalityVersion(newId(), nowMillis, PersonalityAuthor.RESTORE, source.text, restoredFrom = source.id)
        PersonalityWriteResult.Saved(version.id, source.text) to current.withVersion(version, nowMillis)
      }
    }
  }

  /** «Torna all'originale»: il testo di partenza, registrato nella cronologia. */
  suspend fun restoreDefault(nowMillis: Long): PersonalityWriteResult = write { current ->
    if (current.current == defaultSoul) {
      PersonalityWriteResult.Unchanged(defaultSoul) to null
    } else {
      val version = PersonalityVersion(newId(), nowMillis, PersonalityAuthor.DEFAULT, defaultSoul)
      PersonalityWriteResult.Saved(version.id, defaultSoul) to current.withVersion(version, nowMillis)
    }
  }

  /** «Scarica `soul.md`»: il testo pulito, UTF-8, con un a capo in fondo. */
  suspend fun exportSoulMarkdown(): String {
    ensureLoaded()
    return (data?.current ?: defaultSoul) + "\n"
  }

  private suspend fun write(
    block: (PersonalityHistoryFile) -> Pair<PersonalityWriteResult, PersonalityHistoryFile?>,
  ): PersonalityWriteResult {
    ensureLoaded()
    return mutex.withLock {
      val current = data
      if (current == null || problem != null) return@withLock PersonalityWriteResult.Refused("read_only", READ_ONLY_USER)
      val (result, next) = block(current)
      if (next != null && !commitLocked(next)) {
        return@withLock PersonalityWriteResult.Refused("write_failed", WRITE_FAILED_USER)
      }
      result
    }
  }

  private suspend fun loadLocked() {
    if (data != null) return
    try {
      val loaded = withContext(dispatcher) {
        val history = files.read(HISTORY_FILE)
        when {
          history != null -> json.decodeFromString<PersonalityHistoryFile>(history).let { file ->
            file.copy(current = PersonalityText.normalize(file.current))
          }
          else -> {
            // N3: `soul.md` si legge solo se manca la cronologia (fonte di verita'), evitando una decifratura inutile.
            val soul = files.read(SOUL_FILE)
            if (soul != null) PersonalityHistoryFile(current = PersonalityText.normalize(soul))
            else PersonalityHistoryFile(current = defaultSoul)
          }
        }
      }
      data = loaded
      problem = null
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // Mai un dettaglio del contenuto: solo che non si legge. Niente si scrive finche' non torna leggibile.
      problem = UNREADABLE_MESSAGE
    }
    publish()
  }

  /** Scrive la cronologia (col testo corrente) e poi `soul.md`. Falso se la cronologia non si scrive: niente cambia. */
  private suspend fun commitLocked(next: PersonalityHistoryFile): Boolean {
    try {
      withContext(dispatcher) { files.write(HISTORY_FILE, json.encodeToString(next)) }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      return false
    }
    data = next
    try {
      withContext(dispatcher) { files.write(SOUL_FILE, next.current + "\n") }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // La cronologia e' gia' su disco e vale lei: `soul.md` si riscrive alla prossima modifica.
    }
    publish()
    return true
  }

  private fun publish() {
    val current = data
    val soul = current?.current ?: defaultSoul
    stateFlow.value = PersonalitySnapshot(
      baseText = baseText,
      soulText = soul,
      isDefault = soul == defaultSoul,
      history = current?.versions.orEmpty().asReversed().toList(),
      readOnlyProblem = problem,
      dailyAriaChangesUsed = current?.let { changesOn(it.ariaChanges, clock(), zone()) } ?: 0,
      loaded = true,
    )
  }

  /** La versione nuova in coda, con l'originale davanti la prima volta e le piu' vecchie accorpate oltre le 100. */
  private fun PersonalityHistoryFile.withVersion(version: PersonalityVersion, nowMillis: Long): PersonalityHistoryFile {
    val base = if (versions.isEmpty()) {
      listOf(PersonalityVersion(newId(), minOf(nowMillis, version.atMillis) - 1, PersonalityAuthor.ORIGINAL, current))
    } else {
      versions
    }
    return copy(current = version.text, versions = compact(base + version))
  }

  internal companion object {
    const val VAULT_SECTION = "aria-personality"
    const val SOUL_FILE = "soul.md"
    const val HISTORY_FILE = "soul-history.json"

    const val UNREADABLE_MESSAGE =
      "Non riesco a leggere la cassaforte della personalità. Nessun dato è stato cancellato: puoi leggere la base e il testo predefinito, non salvare modifiche."
    const val READ_ONLY_USER = "La cassaforte della personalità è in sola lettura: per ora non si può salvare."
    const val READ_ONLY_TOOL = "la cassaforte della personalità è in sola lettura: niente cambi adesso."
    const val WRITE_FAILED_USER = "Non sono riuscita a salvare: riprova tra poco."
    const val WRITE_FAILED_TOOL = "non sono riuscita a salvare il cambio: dillo all'utente in una riga."

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Quanti cambi di Aria nello stesso giorno solare di [nowMillis], nel fuso [zone]. */
    fun changesOn(changes: List<Long>, nowMillis: Long, zone: ZoneId): Int {
      val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
      return changes.count { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today }
    }

    /** Il registro dei cambi tiene solo gli ultimi due giorni: abbastanza per il tetto di oggi in ogni fuso. */
    private fun recentChanges(changes: List<Long>, nowMillis: Long): List<Long> =
      changes.filter { it >= nowMillis - 2 * 24 * 60 * 60 * 1000L }.sorted()

    /**
     * Oltre [PersonalityPolicy.MAX_HISTORY_ENTRIES] versioni, le piu' vecchie diventano una sola voce
     * ([PersonalityAuthor.MERGED]) col testo dell'ultima accorpata: in tutto ne restano 100, le recenti intere.
     */
    fun compact(versions: List<PersonalityVersion>): List<PersonalityVersion> {
      val max = PersonalityPolicy.MAX_HISTORY_ENTRIES
      if (versions.size <= max) return versions
      val overflow = versions.size - max + 1
      val merged = versions.take(overflow)
      val last = merged.last()
      val entry = PersonalityVersion(
        id = "merged-" + last.id,
        atMillis = last.atMillis,
        author = PersonalityAuthor.MERGED,
        text = last.text,
        mergedCount = merged.sumOf { if (it.author == PersonalityAuthor.MERGED) it.mergedCount else 1 },
      )
      return listOf(entry) + versions.drop(overflow)
    }
  }
}
