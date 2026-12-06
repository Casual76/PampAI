package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "DataStartup"

/**
 * Un passo dell'avvio dei dati (PA-22): un lavoro sui dati salvati che deve essere finito prima che
 * l'app li usi (la migrazione del database, un passaggio di preferenze, di memoria o di profilo).
 * Si registra con Hilt (`@Binds @IntoSet`) e [DataStartup] lo esegue, in ordine, una volta.
 *
 * Due regole per chi ne scrive uno:
 * - **idempotente**: se il processo muore a meta', al prossimo avvio il passo si rifa' da capo;
 * - **leggero da costruire**: [DataStartup] si inietta nell'applicazione, sul filo principale, e
 *   con lui tutti i passi. Le dipendenze pesanti (il database, i repository) si prendono dietro un
 *   [Provider] o un `dagger.Lazy` e si usano solo dentro [run], che gira su IO.
 */
interface DataStartupStep {
  /** Il nome stabile del passo: e' la chiave del suo segno «fatto». Non si cambia mai. */
  val key: String

  /** L'ordine: prima i numeri piccoli. L'apertura del database e' 0; gli altri vengono dopo. */
  val order: Int

  /**
   * Vero (di solito): una volta riuscito il passo resta fatto anche nei processi dopo, e il segno
   * si salva. Falso: si rifa' a ogni processo (l'apertura del database), e il segno vive in memoria.
   */
  val once: Boolean get() = true

  /** Il lavoro, su IO. Un errore lo lascia «non fatto»: si ritenta al prossimo avvio. */
  suspend fun run()
}

/** Come sta l'avvio dei dati di questo processo. */
sealed interface DataStartupState {
  /** Nessuno l'ha ancora chiesto. */
  data object NotStarted : DataStartupState

  /** I passi stanno girando. */
  data object Running : DataStartupState

  /** Tutti i passi sono fatti. */
  data object Ready : DataStartupState

  /** Il passo [step] non e' riuscito ([notice] e' l'avviso, in breve): si ritenta al prossimo avvio. */
  data class Failed(val step: String, val notice: String) : DataStartupState
}

/** Dove si salvano i segni «fatto» dei passi che si fanno una volta sola. */
interface DataStartupMarks {
  fun isDone(key: String): Boolean

  fun markDone(key: String)
}

/**
 * I segni «fatto» in un file di preferenze tutto loro, fuori dal database: se e' il database a non
 * aprirsi, i segni si leggono lo stesso. `commit` e non `apply`: si scrive su IO, e un segno perso
 * vorrebbe dire rifare un passo (che e' idempotente, ma e' lavoro).
 */
@Singleton
class PreferencesDataStartupMarks @Inject constructor(@ApplicationContext private val context: Context) : DataStartupMarks {
  // Pigro: aprire il file e' una lettura dal disco, e questa classe si costruisce sul filo principale.
  private val preferences by lazy { context.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

  override fun isDone(key: String): Boolean = preferences.contains(key)

  override fun markDone(key: String) {
    if (!preferences.edit().putLong(key, System.currentTimeMillis()).commit()) Log.w(TAG, "segno di $key non salvato: il passo si rifara'")
  }

  private companion object {
    const val FILE = "pampai_avvio_dati"
  }
}

/**
 * L'avvio unico dei dati (PA-22): i passi registrati ([DataStartupStep]) girano **una volta per
 * processo**, in ordine, su IO, da qualunque porta parta il processo (l'applicazione, l'Activity,
 * un worker, `BootReceiver`, i promemoria; dalla F12.pampai.4a anche il provider dell'ospite).
 *
 * Il lucchetto e' un lavoro solo ([Deferred]) creato una volta: chi chiama [ensureStarted] mentre
 * gira aspetta lo stesso giro, chi chiama dopo riceve subito l'esito. Chi chiama puo' essere
 * cancellato (un ricevitore che finisce, un'Activity chiusa): il giro va avanti lo stesso, perche'
 * vive nel suo scope. Un passo che fallisce ferma quelli dopo (possono dipendere da lui), non segna
 * «fatto» e si ritenta al prossimo avvio del processo.
 *
 * Il primo passo e' l'apertura del database ([DatabaseStartupStep]): la copia di sicurezza, la
 * migrazione e l'apertura avvengono qui, fuori dal filo principale e in un punto solo.
 */
@Singleton
class DataStartup internal constructor(
  steps: Set<DataStartupStep>,
  private val marks: DataStartupMarks,
  dispatcher: CoroutineDispatcher,
) {

  @Inject
  constructor(steps: Set<@JvmSuppressWildcards DataStartupStep>, marks: DataStartupMarks) : this(steps, marks, Dispatchers.IO)

  private val ordered = steps.sortedWith(compareBy({ it.order }, { it.key }))
  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val stateFlow = MutableStateFlow<DataStartupState>(DataStartupState.NotStarted)
  private val run: Deferred<DataStartupState> = scope.async(start = CoroutineStart.LAZY) { runSteps() }

  /** Lo stato, per chi deve aspettare o mostrarlo (dalla .4a l'ospite risponde «non pronta»). */
  val state: StateFlow<DataStartupState> = stateFlow.asStateFlow()

  /** Vero quando il giro e' finito, bene o male: da qui il database e' gia' stato aperto. */
  val finished: Boolean get() = stateFlow.value.let { it is DataStartupState.Ready || it is DataStartupState.Failed }

  /** Fa partire il giro, se non e' gia' partito, e ne aspetta la fine. Non lancia mai. */
  suspend fun ensureStarted(): DataStartupState {
    run.start()
    return run.await()
  }

  private suspend fun runSteps(): DataStartupState {
    stateFlow.value = DataStartupState.Running
    for (step in ordered) {
      if (step.once && marks.isDone(step.key)) continue
      try {
        step.run()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        Log.w(TAG, "il passo ${step.key} non e' riuscito: si ritenta al prossimo avvio", e)
        return DataStartupState.Failed(step.key, e.message ?: e::class.java.simpleName).also { stateFlow.value = it }
      }
      if (step.once) marks.markDone(step.key)
    }
    return DataStartupState.Ready.also { stateFlow.value = it }
  }
}

/**
 * Il primo passo: la copia di sicurezza, la migrazione e l'apertura del database, tutte dentro
 * `DatabaseModule.provideDatabase`, chiamato qui la prima volta (il database e' un singleton: chi lo
 * chiede dopo riceve quello gia' aperto). Si rifa' a ogni processo: aprire il database e' per
 * processo, e la copia si fa solo quando la versione sul disco e' diversa da quella dell'app.
 */
class DatabaseStartupStep @Inject constructor(private val database: Provider<PampaiDatabase>) : DataStartupStep {
  override val key: String = "database"
  override val order: Int = 0
  override val once: Boolean = false

  override suspend fun run() {
    database.get()
  }
}

/** I passi dell'avvio dei dati. Le sottofasi dopo ne aggiungono altri qui (D1 in .1b, memoria e profilo in .3, promemoria in .12). */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataStartupModule {
  @Multibinds
  abstract fun steps(): Set<DataStartupStep>

  @Binds
  @IntoSet
  abstract fun database(step: DatabaseStartupStep): DataStartupStep

  @Binds
  abstract fun marks(implementation: PreferencesDataStartupMarks): DataStartupMarks
}
