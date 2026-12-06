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

/** Cosa e' successo al database, per l'avviso nella chat. In ordine di gravita', dal piu' grave. */
enum class RecoveryKind {
  /** Era davvero rovinato: i file sono stati messi da parte, interi, e si e' ripartiti da un database vuoto. */
  RESET,

  /** SQLite ha trovato una pagina rovinata dopo l'apertura: il file e' intero, il prossimo avvio lo controlla. */
  CORRUPTION_SEEN,

  /**
   * Scritto dalla .1a prima delle correzioni: il database non si apriva e non si era riusciti a
   * metterlo da parte. Oggi quel caso ferma l'avvio dei dati (vedi [DatabaseProblem.KEPT_IN_PLACE]);
   * resta per leggere un avviso gia' su disco.
   */
  KEPT_IN_PLACE,

  /** Prima di una migrazione la copia di sicurezza non si e' potuta fare (disco pieno): si e' andati avanti. */
  BACKUP_FAILED,
}

/**
 * Un avviso sul database: [kind] dice cosa e' successo, [movedTo] e' il nome con cui i file vecchi
 * restano nella cartella dei database (vuoto se non si sono spostati), [reason] l'errore in breve.
 * La UI mostra [title] e [message]: le conversazioni non sono sparite, sono li'.
 */
data class RecoveryNotice(
  val atMillis: Long,
  val movedTo: String,
  val reason: String,
  val kind: RecoveryKind = RecoveryKind.RESET,
) {
  val title: String
    get() = when (kind) {
      RecoveryKind.RESET -> "Conversazioni ripartite da zero"
      RecoveryKind.CORRUPTION_SEEN -> "Ho trovato un problema nei dati"
      RecoveryKind.KEPT_IN_PLACE -> "Conversazioni non leggibili"
      RecoveryKind.BACKUP_FAILED -> "Copia di sicurezza non riuscita"
    }

  val message: String
    get() = when (kind) {
      RecoveryKind.RESET ->
        "Le conversazioni salvate erano rovinate: le ho messe da parte intere, senza cancellare niente, e sono ripartita da zero."
      RecoveryKind.CORRUPTION_SEEN ->
        "Ho trovato un problema nei dati salvati: chiudi e riapri PampAI, li controllo all'avvio senza cancellare niente."
      RecoveryKind.KEPT_IN_PLACE ->
        "Non sono riuscita a leggere le conversazioni salvate, e nemmeno a metterle da parte: le ho lasciate dove sono, " +
          "senza cancellare niente. Riprovo la prossima volta che apri PampAI."
      RecoveryKind.BACKUP_FAILED ->
        "Prima di aggiornare le conversazioni salvate non sono riuscita a farne una copia di sicurezza, forse per poco " +
          "spazio libero. Le conversazioni sono al loro posto."
    }
}

/** Perche' il database non si e' aperto, per la pagina del fallimento. */
enum class DatabaseProblem(val message: String) {
  NEWER_DATA("Questi dati sono di una PampAI più nuova: aggiorna PampAI. Non ho toccato niente."),
  DISK_FULL("Non c'è abbastanza spazio libero per preparare le conversazioni. Libera un po' di spazio e riprova: non ho cancellato niente."),
  BUSY("Le conversazioni sono occupate in questo momento. Riprova fra un attimo: non ho toccato niente."),
  MIGRATION_FAILED("Non sono riuscita ad aggiornare le conversazioni salvate. Sono al loro posto, con una copia di sicurezza: riprova, e se non va aggiorna PampAI."),
  OPEN_FAILED("Non sono riuscita ad aprire le conversazioni salvate. Sono al loro posto, non ho cancellato niente: riprova."),
  KEPT_IN_PLACE("Le conversazioni salvate sono rovinate e non sono riuscita a metterle da parte: le ho lasciate dove sono, intere. Riprova; se non va, libera un po' di spazio."),
}

/**
 * Il database non si apre e **non** si e' aperto niente al suo posto: [problem] dice perche' (il testo
 * per l'utente), [detail] l'errore in breve. Lo lancia l'apertura; l'avvio dei dati lo trasforma in un
 * fallimento che si puo' riprovare.
 */
class DatabaseUnavailableException(
  val problem: DatabaseProblem,
  val detail: String,
  cause: Throwable? = null,
) : IllegalStateException("${problem.message} (causa: $detail)", cause)

/**
 * L'avviso sul database. Vive in un file accanto al database e non solo in memoria: se il processo
 * muore prima che la UI lo mostri (e al primo avvio dopo un aggiornamento succede spesso),
 * all'avvio dopo e' ancora li'. Sparisce solo con [dismiss]. Il file si scrive in modo atomico: chi lo
 * legge trova l'avviso vecchio o quello nuovo, mai uno a meta'.
 *
 * Finche' un avviso [RecoveryKind.RESET] e' aperto il database e' quello nuovo al posto di uno messo da
 * parte, e l'avvio dei dati non fa girare i passi che si fanno una volta sola (vedi `DataStartup`).
 */
@Singleton
class DatabaseRecovery @Inject constructor(@ApplicationContext private val context: Context) {

  private val marker: File get() = File(context.getDatabasePath(PAMPAI_DB_NAME).parentFile, "$PAMPAI_DB_NAME.recovered")

  private val flow = MutableStateFlow(read())

  /** L'avviso da mostrare, o null se il database si e' aperto come doveva. */
  val notice: StateFlow<RecoveryNotice?> = flow

  /** L'utente l'ha visto: non si mostra piu'. I file messi da parte restano dove sono. */
  fun dismiss() {
    synchronized(this) {
      runCatching { marker.delete() }
      flow.value = null
    }
  }

  /** Toglie l'avviso solo se e' di questo tipo (un controllo all'avvio che e' andato bene). */
  internal fun clear(kind: RecoveryKind) {
    synchronized(this) {
      if (flow.value?.kind == kind) dismiss()
    }
  }

  /**
   * Un avviso nuovo prende il posto del vecchio solo se e' grave almeno quanto lui: «copia non
   * riuscita» non copre «ripartite da zero», e nemmeno «ho trovato un problema» (che si vedra' di nuovo
   * al controllo del prossimo avvio, se serve).
   */
  internal fun report(notice: RecoveryNotice) {
    synchronized(this) {
      val current = flow.value
      if (current != null && notice.kind.ordinal > current.kind.ordinal) return
      try {
        writeAtomically(marker, "${notice.atMillis}\n${notice.movedTo}\n${notice.reason.replace('\n', ' ').take(300)}\n${notice.kind.name}")
      } catch (e: Exception) {
        Log.w("PampaiDatabase", "l'avviso sul database non si salva: resta solo in memoria", e)
      }
      flow.value = notice
    }
  }

  private fun read(): RecoveryNotice? = runCatching {
    if (!marker.exists()) return@runCatching null
    val lines = marker.readLines()
    // Un file scritto prima della 4.0 ha tre righe: era sempre un database ripartito da zero.
    val kind = lines.getOrNull(3)?.let { line -> RecoveryKind.entries.firstOrNull { it.name == line.trim() } } ?: RecoveryKind.RESET
    RecoveryNotice(lines.getOrNull(0)?.toLongOrNull() ?: 0L, lines.getOrNull(1).orEmpty(), lines.getOrNull(2).orEmpty(), kind)
  }.getOrNull()
}

/** Il nome del file del database, in un posto solo: lo usano l'apertura, la copia di sicurezza e l'avviso. */
const val PAMPAI_DB_NAME = "pampai.db"
