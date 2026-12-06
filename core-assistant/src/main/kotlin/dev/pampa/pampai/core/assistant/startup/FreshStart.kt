package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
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
 */
@Singleton
class FreshStart internal constructor(
  private val dir: () -> File,
  private val recovery: DatabaseRecovery,
  private val startup: DataStartup,
  private val now: () -> Long = System::currentTimeMillis,
) {

  @Inject
  constructor(@ApplicationContext context: Context, recovery: DatabaseRecovery, startup: DataStartup) :
    this({ context.getDatabasePath(PAMPAI_DB_NAME).parentFile!! }, recovery, startup)

  /** Il nome del file dell'archivio in uso, per il dialogo di conferma; null se lo stato non si legge. Su IO. */
  suspend fun archiveInUse(): String? = withContext(Dispatchers.IO) { runCatching { readArchiveState(dir()).inUse }.getOrNull() }

  /**
   * Dopo il si' della persona: l'archivio nuovo, e il giro dell'avvio dei dati. [reason] e' il perche'
   * (il testo del fallimento), annotato accanto all'archivio messo da parte. Torna null se il cambio
   * d'archivio e' riuscito (com'e' andato il giro lo dice lo stato dell'avvio), se no il perche'.
   */
  suspend fun confirm(reason: String): String? = withContext(Dispatchers.IO) {
    // Solo da un avvio fallito: con un archivio aperto, cambiare nome sotto Room non ha senso.
    if (startup.state.value !is DataStartupState.Failed) return@withContext "L'archivio delle conversazioni e' aperto: non serve ricominciare."
    try {
      val state = startFreshArchive(dir(), reason, now())
      Log.i(TAG, "archivio nuovo ${state.inUse}: quello di prima resta intero (${state.setAside.lastOrNull()?.name})")
    } catch (e: Exception) {
      Log.w(TAG, "archivio nuovo non preparato", e)
      return@withContext "Non sono riuscita a preparare un archivio nuovo (${describe(e)}). Non ho toccato niente."
    }
    // I problemi di prima erano dell'archivio messo da parte; la storia ora dice dov'e'.
    recovery.dismiss()
    recovery.reload()
    startup.ensureStarted()
    null
  }

  private companion object {
    const val TAG = "PampaiDatabase"
  }
}
