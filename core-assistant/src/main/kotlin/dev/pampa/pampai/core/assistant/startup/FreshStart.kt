package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pampa.pampai.core.assistant.assist.files.AssistPendingQuestions
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import dev.pampa.pampai.core.assistant.di.describe
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * «Ricomincia con un archivio nuovo» (F12.pampai.1a, secondo giro di correzioni): la scelta esplicita
 * della persona dalla pagina del fallimento, e solo da li'. Scrive nello stato dell'archivio un nome di
 * file nuovo e rifa' il giro dell'avvio dei dati, che apre l'archivio nuovo (vuoto) e rifa' i passi «una
 * volta». L'archivio di prima resta dov'era, con il suo nome, intero: niente si rinomina, si sposta o si
 * cancella. Gli avvisi lo dicono (la storia, in [DatabaseRecovery.history]).
 *
 * Dal terzo giro (Neon D1) tutto passa da [DataStartup.replaceArchive]: il cambio e il giro nuovo stanno
 * nella stessa fila dei giri dell'avvio, e un secondo tocco o un giro riuscito intanto non cambiano niente.
 */
@Singleton
class FreshStart internal constructor(
  private val dir: () -> File,
  private val recovery: DatabaseRecovery,
  private val startup: DataStartup,
  private val now: () -> Long = System::currentTimeMillis,
  /** F12.pampai.6b2 (§ 2.5) · Cosa si toglie con l'archivio di prima: i file delle chat condivise (`ChatShareFiles.deleteAll`)
   * e le domande scritte per le chat «Dalle app», che restavano senza la loro chat (`AssistPendingQuestions.forgetAll`).
   * 2.0.2 (engine E-333) · Anche le mappe guardate (`ChatLeftovers.clearPlaces`): si rifanno da sole. */
  private val afterFreshArchive: () -> Unit = {},
) {

  @Inject
  constructor(@ApplicationContext context: Context, recovery: DatabaseRecovery, startup: DataStartup, questions: AssistPendingQuestions) :
    this({ context.getDatabasePath(PAMPAI_DB_NAME).parentFile!! }, recovery, startup,
      afterFreshArchive = {
        try { dev.pampa.pampai.core.assistant.chat.ChatShareFiles(context).deleteAll() } finally { questions.forgetAll() }
        dev.pampa.pampai.core.assistant.chat.ChatLeftovers(context).clearPlaces()
      })

  /** Il nome del file dell'archivio in uso, per il dialogo di conferma; null se lo stato non si legge. Su IO. */
  suspend fun archiveInUse(): String? = withContext(Dispatchers.IO) { runCatching { readArchiveState(dir()).inUse }.getOrNull() }

  /**
   * Dopo il si' della persona sul fallimento [seen] (quello che la pagina mostrava; di solito lo stato di
   * adesso): l'archivio nuovo e il giro dell'avvio, in fila con gli altri giri. [reason] e' il perche' (il
   * testo del fallimento), annotato accanto all'archivio messo da parte. Torna null se il cambio e' fatto
   * (com'e' andato il giro lo dice lo stato dell'avvio), se no il perche', per la pagina. Se intanto un
   * giro e' riuscito, o il cambio l'ha gia' fatto un altro tocco, non cambia niente.
   */
  suspend fun confirm(reason: String, seen: DataStartupState = startup.state.value): String? = withContext(Dispatchers.IO) {
    val outcome = startup.replaceArchive(seen) {
      val state = startFreshArchive(dir(), reason, now())
      Log.i(TAG, "archivio nuovo ${state.inUse}: quello di prima resta intero (${state.setAside.lastOrNull()?.name})")
      // I problemi di prima erano dell'archivio messo da parte; la storia ora dice dov'e'.
      recovery.dismiss()
      recovery.reload()
      runCatching { afterFreshArchive() }
    }
    when (outcome) {
      is ArchiveSwitch.Done -> null
      is ArchiveSwitch.NotOffered -> when (outcome.state) {
        DataStartupState.Ready -> "L'archivio delle conversazioni è aperto: non serve ricominciare."
        is DataStartupState.Failed -> "Nel frattempo è cambiato qualcosa: leggi di nuovo il messaggio, poi scegli."
        else -> "Sto già preparando le conversazioni: aspetta un momento."
      }
      is ArchiveSwitch.Refused -> "Non sono riuscita a preparare un archivio nuovo (${describe(outcome.error)}). Non ho toccato niente."
    }
  }

  private companion object {
    const val TAG = "PampaiDatabase"
  }
}
