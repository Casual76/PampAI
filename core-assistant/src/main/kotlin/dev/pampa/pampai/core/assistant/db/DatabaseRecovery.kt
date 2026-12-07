package dev.pampa.pampai.core.assistant.db

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Cosa e' successo all'archivio delle conversazioni, per gli avvisi della UI. Due famiglie, che la UI
 * mostra separate ([DatabaseRecovery.history] e [DatabaseRecovery.notice]):
 *
 * - la **storia**: un archivio messo da parte ([FRESH_START], o quelli di una PampAI di prima: [RESET],
 *   [KEPT_IN_PLACE]). Non e' un problema di adesso: dice dove sono le conversazioni di prima;
 * - il **problema di adesso**: [CORRUPTION_SEEN] (il piu' grave) e [BACKUP_FAILED].
 */
enum class RecoveryKind {
  /** La persona ha scelto «Ricomincia con un archivio nuovo»: il vecchio e' rimasto dov'era, intero, col suo nome. */
  FRESH_START,

  /** Scritto da una PampAI di prima: i file rovinati erano stati spostati da parte e si era ripartiti da zero. */
  RESET,

  /** Scritto dalla .1a prima delle correzioni: il database non si apriva ed era rimasto dov'era. */
  KEPT_IN_PLACE,

  /** SQLite ha trovato una pagina rovinata dopo l'apertura: il file e' intero, il prossimo avvio lo controlla. */
  CORRUPTION_SEEN,

  /** Prima di una migrazione la copia di sicurezza controllata non si e' potuta fare (disco pieno): si e' andati avanti. */
  BACKUP_FAILED,
  ;

  /** Vero per la storia, falso per il problema di adesso. */
  val isHistory: Boolean get() = this == FRESH_START || this == RESET || this == KEPT_IN_PLACE

  /** Fra due problemi di adesso resta il piu' grave. */
  internal val severity: Int get() = when (this) {
    CORRUPTION_SEEN -> 2
    BACKUP_FAILED -> 1
    else -> 0
  }
}

/**
 * Un avviso sull'archivio: [kind] dice cosa e' successo, [movedTo] e' il nome del file in cui restano
 * le conversazioni di prima (vuoto se non c'entra), [reason] il perche' in breve. La UI mostra [title] e
 * [message]: le conversazioni non sono sparite, sono li'. [archive] e' l'archivio di cui parla un problema
 * (terzo giro, Neon D5): su un altro archivio non si mostra. Vuoto se non si sa (un avviso di prima).
 */
data class RecoveryNotice(
  val atMillis: Long,
  val movedTo: String,
  val reason: String,
  val kind: RecoveryKind = RecoveryKind.RESET,
  val archive: String = "",
) {
  val title: String
    get() = when (kind) {
      RecoveryKind.FRESH_START -> "Archivio nuovo"
      RecoveryKind.RESET -> "Conversazioni ripartite da zero"
      RecoveryKind.KEPT_IN_PLACE -> "Conversazioni non leggibili"
      RecoveryKind.CORRUPTION_SEEN -> "Ho trovato un problema nei dati"
      RecoveryKind.BACKUP_FAILED -> "Copia di sicurezza non riuscita"
    }

  val message: String
    get() = when (kind) {
      RecoveryKind.FRESH_START ->
        "Hai scelto di ricominciare con un archivio nuovo. Le conversazioni di prima sono da parte, intere, nel file " +
          "«${movedTo.ifBlank { PAMPAI_DB_NAME }}»: non ho cancellato niente."
      RecoveryKind.RESET ->
        "Una versione di prima di PampAI ha trovato le conversazioni salvate rovinate: le ha messe da parte intere" +
          (if (movedTo.isNotBlank()) ", in «$movedTo»," else "") + " ed e' ripartita da zero."
      RecoveryKind.KEPT_IN_PLACE ->
        "Una versione di prima di PampAI non e' riuscita a leggere le conversazioni salvate e le ha lasciate dove sono, " +
          "senza cancellare niente."
      RecoveryKind.CORRUPTION_SEEN ->
        "Ho trovato un problema nei dati salvati: chiudi e riapri PampAI, li controllo all'avvio senza cancellare niente."
      RecoveryKind.BACKUP_FAILED ->
        "Prima di aggiornare le conversazioni salvate non sono riuscita a farne una copia di sicurezza controllata, forse per " +
          "poco spazio libero. Le conversazioni sono al loro posto."
    }
}

/**
 * Perche' l'archivio non si e' aperto, per la pagina del fallimento. [freshStartOffered]: la pagina
 * offre anche «Ricomincia con un archivio nuovo» (un altro file; questo resta dov'e', intero). Solo per
 * le cause che un aggiornamento dell'app non risolve (quarto giro, scelta D3): un file che SQLite dice
 * rovinato ([CORRUPT]), dei file accanto che non tornano ([ORPHAN_SIDES]), uno stato dell'archivio senza
 * senso ([ARCHIVE_STATE]). **Mai** per errori passeggeri (I/O, memoria finita, sola lettura, disco pieno,
 * file occupato, controllo non disponibile), dati di una PampAI piu' nuova o migrazioni fallite (che si
 * correggono con un aggiornamento dell'app): solo «Riprova».
 */
enum class DatabaseProblem(val message: String, val freshStartOffered: Boolean) {
  NEWER_DATA("Questi dati sono di una PampAI più nuova: aggiorna PampAI. Non ho toccato niente.", false),
  DISK_FULL("Non c'è abbastanza spazio libero per preparare le conversazioni. Libera un po' di spazio e riprova: non ho cancellato niente.", false),
  BUSY("Le conversazioni sono occupate in questo momento. Riprova fra un attimo: non ho toccato niente.", false),
  CHECK_UNAVAILABLE("Non sono riuscita a controllare le conversazioni salvate. Sono al loro posto, non ho toccato niente: riprova.", false),
  CORRUPT(
    "Le conversazioni salvate sono rovinate: SQLite non riesce a leggerle. Le ho lasciate dove sono, intere. Puoi riprovare, " +
      "o ricominciare con un archivio nuovo: quello di adesso resta da parte, intatto.",
    true,
  ),
  MIGRATION_FAILED(
    "Non sono riuscita ad aggiornare le conversazioni salvate. Sono al loro posto, con una copia di sicurezza controllata: riprova, e se non va aggiorna PampAI.",
    false,
  ),
  MIGRATION_FAILED_NO_COPY(
    "Non sono riuscita ad aggiornare le conversazioni salvate. Sono al loro posto, ma prima non sono riuscita a farne una copia " +
      "di sicurezza controllata: riprova, e se non va aggiorna PampAI.",
    false,
  ),
  OPEN_FAILED("Non sono riuscita ad aprire le conversazioni salvate. Sono al loro posto, non ho cancellato niente: riprova.", false),
  ORPHAN_SIDES(
    "Accanto alle conversazioni salvate ci sono dei file che non tornano. Non li ho toccati: riprova, o ricomincia con un archivio nuovo.",
    true,
  ),
  ARCHIVE_STATE(
    "Non riesco a leggere quale archivio di conversazioni è in uso. Non ho toccato niente: riprova, o ricomincia con un archivio nuovo.",
    true,
  ),
}

/**
 * L'archivio non si apre e **non** si e' aperto niente al suo posto: [problem] dice perche' (il testo
 * per l'utente), [detail] l'errore in breve. Lo lancia l'apertura; l'avvio dei dati lo trasforma in un
 * fallimento che si puo' riprovare (e, se [DatabaseProblem.freshStartOffered], nella scelta di un
 * archivio nuovo).
 */
class DatabaseUnavailableException(
  val problem: DatabaseProblem,
  val detail: String,
  cause: Throwable? = null,
) : IllegalStateException("${problem.message} (causa: $detail)", cause)

/**
 * Gli avvisi sull'archivio, in due flussi separati che la UI mostra alla radice, sopra le pagine:
 *
 * - [notice], il **problema di adesso** ([RecoveryKind.CORRUPTION_SEEN], [RecoveryKind.BACKUP_FAILED]):
 *   vive nel file `pampai.db.recovered` accanto ai database (scritto in modo atomico), cosi' se il
 *   processo muore prima che la UI lo mostri all'avvio dopo e' ancora li'. Fra due resta il piu' grave;
 *   un problema non nasconde mai l'altro tipo di avviso. Un problema e' **dell'archivio in cui e' nato**
 *   ([RecoveryNotice.archive]): dopo un «Ricomincia» quello dell'archivio messo da parte non si vede sul
 *   nuovo, anche se il processo e' morto prima di chiuderlo.
 * - [history], la **storia**: l'ultimo archivio messo da parte. La dice lo stato dell'archivio
 *   (`pampai-archivio.txt`, vedi [readArchiveState]), non questo avviso: chiudere il banner
 *   ([dismissHistory]) segna solo che la persona l'ha visto, e lo stato resta. Un avviso «ripartite da
 *   zero» di una PampAI di prima, se c'era, si legge una volta e passa nella storia.
 */
@Singleton
class DatabaseRecovery @Inject constructor(@ApplicationContext private val context: Context) {

  private val dir: File get() = context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!
  private val problemFile: File get() = File(dir, "$PAMPAI_DB_NAME.recovered")
  private val legacyFile: File get() = File(dir, "$PAMPAI_DB_NAME.storia")
  private val seenFile: File get() = File(dir, "$PAMPAI_DB_NAME.storia-vista")

  private val problemFlow: MutableStateFlow<RecoveryNotice?>
  private val historyFlow: MutableStateFlow<RecoveryNotice?>

  init {
    moveLegacyNotice()
    problemFlow = MutableStateFlow(readProblem())
    historyFlow = MutableStateFlow(readHistory())
  }

  /** Il problema di adesso, o null. */
  val notice: StateFlow<RecoveryNotice?> = problemFlow

  /** L'ultimo archivio messo da parte, finche' la persona non chiude l'avviso; o null. */
  val history: StateFlow<RecoveryNotice?> = historyFlow

  /** La persona ha visto il problema: non si mostra piu'. Il controllo del prossimo avvio si fa lo stesso. */
  fun dismiss() {
    synchronized(this) {
      runCatching { problemFile.delete() }
      problemFlow.value = null
    }
  }

  /** La persona ha visto la storia: non si mostra piu'. Lo stato dell'archivio non cambia. */
  fun dismissHistory() {
    synchronized(this) {
      val seen = historyFlow.value ?: return
      try {
        writeAtomically(seenFile, "${seen.atMillis}\n")
      } catch (e: Exception) {
        Log.w(TAG, "il segno della storia vista non si salva: si vedra' di nuovo al prossimo avvio", e)
      }
      historyFlow.value = null
    }
  }

  /**
   * La storia piu' recente scritta su disco (archivio messo da parte, archivio azzerato o tenuto com'era), **anche se la
   * persona ha gia' chiuso l'avviso**: il passaggio della memoria non si fida dell'avviso richiudibile (F12.pampai.3, C5).
   * Uno stato dell'archivio che non si legge conta come una ripartenza: meglio non passare che passare zero.
   */
  fun persistentHistory(): RecoveryKind? {
    val state = runCatching { readArchiveState(dir) }.getOrElse { return RecoveryKind.FRESH_START }
    if (state.setAside.isNotEmpty()) return RecoveryKind.FRESH_START
    return (readNotice(legacyFile)?.takeIf { it.kind.isHistory } ?: readNotice(problemFile)?.takeIf { it.kind.isHistory })?.kind
  }

  /** Rilegge tutto dai file (dopo un cambio d'archivio). */
  fun reload() {
    synchronized(this) {
      problemFlow.value = readProblem()
      historyFlow.value = readHistory()
    }
  }

  /** Toglie il problema di adesso solo se e' di questo tipo (un controllo all'avvio che e' andato bene). */
  internal fun clear(kind: RecoveryKind) {
    synchronized(this) {
      if (problemFlow.value?.kind == kind) dismiss()
    }
  }

  /**
   * Un avviso nuovo. Uno della storia va nella storia (in memoria: quella vera la dice lo stato
   * dell'archivio). Un problema prende il posto di quello di prima se e' grave almeno quanto lui, ed e'
   * dell'archivio che dice (o, se non lo dice, di quello in uso).
   */
  internal fun report(notice: RecoveryNotice) {
    synchronized(this) {
      if (notice.kind.isHistory) {
        historyFlow.value = notice
        return
      }
      val tagged = if (notice.archive.isEmpty()) notice.copy(archive = inUse().orEmpty()) else notice
      val current = problemFlow.value
      if (current != null && tagged.kind.severity < current.kind.severity) return
      try {
        writeAtomically(problemFile, encode(tagged))
      } catch (e: Exception) {
        Log.w(TAG, "l'avviso sul database non si salva: resta solo in memoria", e)
      }
      problemFlow.value = tagged
    }
  }

  /** L'archivio in uso, o null se lo stato non si legge. */
  private fun inUse(): String? = runCatching { readArchiveState(dir).inUse }.getOrNull()

  /**
   * Il problema scritto nel file, se e' dell'archivio in uso. Uno senza archivio (di prima) vale sempre;
   * con lo stato che non si legge, anche.
   */
  private fun readProblem(): RecoveryNotice? {
    val problem = readNotice(problemFile)?.takeUnless { it.kind.isHistory } ?: return null
    val current = inUse()
    return problem.takeIf { it.archive.isEmpty() || current == null || it.archive == current }
  }

  /**
   * Un avviso della storia scritto da una PampAI di prima nel file dei problemi (tre righe, o quattro
   * con `RESET` / `KEPT_IN_PLACE`): passa nel suo file, e il file dei problemi resta per i problemi.
   */
  private fun moveLegacyNotice() {
    val legacy = readNotice(problemFile)?.takeIf { it.kind.isHistory } ?: return
    try {
      writeAtomically(legacyFile, encode(legacy))
      problemFile.delete()
    } catch (e: Exception) {
      Log.w(TAG, "l'avviso di una PampAI di prima non si sposta: resta dov'e'", e)
    }
  }

  private fun readHistory(): RecoveryNotice? {
    val seen = runCatching { seenFile.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() }.getOrNull()
    val state = runCatching { readArchiveState(dir) }.getOrNull()
    val latest = state?.setAside?.lastOrNull()?.let { RecoveryNotice(it.atMillis, it.name, it.reason, RecoveryKind.FRESH_START) }
      ?: readNotice(legacyFile)?.takeIf { it.kind.isHistory }
      ?: readNotice(problemFile)?.takeIf { it.kind.isHistory }
    return latest?.takeIf { it.atMillis != seen }
  }

  private fun encode(notice: RecoveryNotice): String =
    "${notice.atMillis}\n${notice.movedTo.oneLine()}\n${notice.reason.oneLine()}\n${notice.kind.name}\n${notice.archive.oneLine()}\n"

  private fun readNotice(file: File): RecoveryNotice? = runCatching {
    if (!file.exists()) return@runCatching null
    val lines = file.readLines()
    // Un file scritto prima della 4.0 ha tre righe: era sempre un database ripartito da zero.
    val kind = lines.getOrNull(3)?.let { line -> RecoveryKind.entries.firstOrNull { it.name == line.trim() } } ?: RecoveryKind.RESET
    RecoveryNotice(lines.getOrNull(0)?.toLongOrNull() ?: 0L, lines.getOrNull(1).orEmpty(), lines.getOrNull(2).orEmpty(), kind, lines.getOrNull(4).orEmpty().trim())
  }.getOrNull()

  private fun String.oneLine(): String = replace('\n', ' ').replace('\r', ' ').take(300)

  private companion object {
    const val TAG = "PampaiDatabase"
  }
}

/** Il nome del primo archivio, in un posto solo: lo usano lo stato dell'archivio, le copie e gli avvisi. */
const val PAMPAI_DB_NAME = "pampai.db"
