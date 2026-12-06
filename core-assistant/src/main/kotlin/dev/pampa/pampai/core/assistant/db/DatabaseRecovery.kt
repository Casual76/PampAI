package dev.pampa.pampai.core.assistant.db

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Cosa e' successo al database, per l'avviso nella chat. */
enum class RecoveryKind {
  /** Non si apriva: i file sono stati messi da parte e si e' ripartiti da un database vuoto. */
  RESET,

  /**
   * Non si apriva, e non si e' riusciti nemmeno a metterlo da parte (ne' a rinominarlo ne' a
   * copiarlo): e' rimasto dov'era, intero. L'app gira senza conversazioni finche' non si riapre.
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
      RecoveryKind.KEPT_IN_PLACE -> "Conversazioni non leggibili"
      RecoveryKind.BACKUP_FAILED -> "Copia di sicurezza non riuscita"
    }

  val message: String
    get() = when (kind) {
      RecoveryKind.RESET -> "Non sono riuscita a leggere le conversazioni salvate: ne ho fatto una copia e sono ripartita da zero."
      RecoveryKind.KEPT_IN_PLACE ->
        "Non sono riuscita a leggere le conversazioni salvate, e nemmeno a metterle da parte: le ho lasciate dove sono, " +
          "senza cancellare niente. Riprovo la prossima volta che apri PampAI."
      RecoveryKind.BACKUP_FAILED ->
        "Prima di aggiornare le conversazioni salvate non sono riuscita a farne una copia di sicurezza, forse per poco " +
          "spazio libero. Le conversazioni sono al loro posto."
    }
}

/**
 * L'avviso sul database. Vive in un file accanto al database e non solo in memoria: se il processo
 * muore prima che la UI lo mostri (e al primo avvio dopo un aggiornamento succede spesso),
 * all'avvio dopo e' ancora li'. Sparisce solo con [dismiss].
 */
@Singleton
class DatabaseRecovery @Inject constructor(@ApplicationContext private val context: Context) {

  private val marker: File get() = File(context.getDatabasePath(PAMPAI_DB_NAME).parentFile, "$PAMPAI_DB_NAME.recovered")

  private val flow = MutableStateFlow(read())

  /** L'avviso da mostrare, o null se il database si e' aperto come doveva. */
  val notice: StateFlow<RecoveryNotice?> = flow

  /** L'utente l'ha visto: non si mostra piu'. I file messi da parte restano dove sono. */
  fun dismiss() {
    runCatching { marker.delete() }
    flow.value = null
  }

  /**
   * Un avviso nuovo prende il posto del vecchio, tranne uno: «copia non riuscita» non copre un
   * avviso piu' grave ancora da vedere (le conversazioni ripartite da zero o lasciate al loro posto).
   */
  internal fun report(notice: RecoveryNotice) {
    val current = flow.value
    if (notice.kind == RecoveryKind.BACKUP_FAILED && current != null && current.kind != RecoveryKind.BACKUP_FAILED) return
    runCatching {
      marker.writeText("${notice.atMillis}\n${notice.movedTo}\n${notice.reason.replace('\n', ' ').take(300)}\n${notice.kind.name}")
    }
    flow.value = notice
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
