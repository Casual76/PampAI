package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "DataStartup"

/**
 * Un passo dell'avvio dei dati (PA-22): un lavoro sui dati salvati che deve essere finito prima che
 * l'app li usi (la migrazione del database, un passaggio di preferenze, di memoria o di profilo).
 * Si registra con Hilt (`@Binds @IntoSet`) e [DataStartup] lo esegue, in ordine.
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
   * si salva. Falso: si rifa' a ogni giro (l'apertura del database), e non lascia segni.
   */
  val once: Boolean get() = true

  /** Il lavoro, su IO. Un errore lo lascia «non fatto»: si ritenta al prossimo giro. */
  suspend fun run()

  /**
   * Chiesto dopo [run] riuscito: un motivo se i dati sono **degradati** (il database e' quello nuovo
   * al posto di uno messo da parte), null se sono quelli veri. Con i dati degradati i passi «una
   * volta» non girano e non si segnano: girerebbero su tabelle vuote e non si rifarebbero piu'.
   */
  fun degraded(): String? = null
}

/** Come sta l'avvio dei dati di questo processo. */
sealed interface DataStartupState {
  /** Nessuno l'ha ancora chiesto. */
  data object NotStarted : DataStartupState

  /** I passi stanno girando. */
  data object Running : DataStartupState

  /** Tutti i passi sono fatti: i dati sono quelli veri. */
  data object Ready : DataStartupState

  /**
   * Il database si e' aperto, ma e' quello nuovo al posto di uno messo da parte ([reason]): l'app lo
   * puo' usare, i passi «una volta» non sono girati e gireranno quando l'avviso sara' chiuso.
   */
  data class Degraded(val reason: String) : DataStartupState

  /**
   * Il passo [step] non e' riuscito ([notice] e' il perche', da mostrare). Niente database: chi lo
   * vede non tocca i DAO. Si puo' riprovare: la chiamata dopo a [DataStartup.ensureStarted] rifa' il giro.
   */
  data class Failed(val step: String, val notice: String) : DataStartupState
}

/** Vero quando i dati si possono usare: pronti, o degradati (il database nuovo dopo un file messo da parte). */
val DataStartupState.usable: Boolean get() = this is DataStartupState.Ready || this is DataStartupState.Degraded

/** Dove si salvano i segni «fatto» dei passi che si fanno una volta sola. */
interface DataStartupMarks {
  fun isDone(key: String): Boolean

  /** Lancia se il segno non si salva: un passo «fatto» senza segno sarebbe un passo che si crede rifatto. */
  fun markDone(key: String)
}

/**
 * I segni «fatto» in un file di preferenze tutto loro, fuori dal database: se e' il database a non
 * aprirsi, i segni si leggono lo stesso. `commit` e non `apply`: si scrive su IO, e un `commit` che
 * torna falso e' un fallimento del passo (si rifara', ed e' idempotente).
 */
@Singleton
class PreferencesDataStartupMarks internal constructor(open: () -> SharedPreferences) : DataStartupMarks {

  @Inject
  constructor(@ApplicationContext context: Context) : this({ context.getSharedPreferences(FILE, Context.MODE_PRIVATE) })

  // Pigro: aprire il file e' una lettura dal disco, e questa classe si costruisce sul filo principale.
  private val preferences by lazy(open)

  override fun isDone(key: String): Boolean = preferences.contains(key)

  override fun markDone(key: String) {
    if (!preferences.edit().putLong(key, System.currentTimeMillis()).commit()) throw IOException("segno di $key non salvato")
  }

  private companion object {
    const val FILE = "pampai_avvio_dati"
  }
}

/**
 * L'avvio dei dati (PA-22): i passi registrati ([DataStartupStep]) girano in ordine, su IO, da
 * qualunque porta parta il processo (l'applicazione, l'Activity, la sessione, un worker, i ricevitori;
 * dalla F12.pampai.4a anche il provider dell'ospite).
 *
 * - **Un giro alla volta**: chi chiama [ensureStarted] mentre il giro gira aspetta lo stesso giro, chi
 *   chiama dopo un giro riuscito riceve subito l'esito. Chi chiama puo' essere cancellato (un ricevitore
 *   che finisce, un'Activity chiusa): il giro va avanti, perche' vive nel suo scope.
 * - **Un esito sempre**: [ensureStarted] non lancia mai (salvo la cancellazione di chi chiama). Un
 *   errore di un passo, dei segni, o un `withTimeout` che scade dentro un passo sono un
 *   [DataStartupState.Failed]; solo una cancellazione vera del giro si propaga.
 * - **Si riprova**: dopo un fallimento la chiamata dopo fa un giro nuovo (il «Riprova» della UI, il
 *   worker che rimanda). Un passo fallito ferma quelli dopo e non segna «fatto».
 * - **Degradato**: se il database e' quello nuovo al posto di uno messo da parte, i passi «una volta»
 *   non girano e non si segnano ([DataStartupState.Degraded]).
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
  private val gate = Mutex()
  private var current: Deferred<DataStartupState>? = null

  /** Lo stato, per chi deve aspettare o mostrarlo (dalla .4a l'ospite risponde «non pronta»). */
  val state: StateFlow<DataStartupState> = stateFlow.asStateFlow()

  /** Vero quando l'ultimo giro e' finito, bene o male. */
  val finished: Boolean get() = stateFlow.value.let { it is DataStartupState.Ready || it is DataStartupState.Degraded || it is DataStartupState.Failed }

  /** Vero quando i dati si possono usare: da qui il database e' aperto. */
  val usable: Boolean get() = stateFlow.value.usable

  /**
   * Fa partire il giro, se non e' gia' partito o se l'ultimo e' fallito, e ne aspetta la fine. Non lancia
   * mai: se e' chi chiama a essere cancellato si propaga la sua cancellazione, e basta.
   */
  suspend fun ensureStarted(): DataStartupState {
    val run = gate.withLock {
      val last = current
      if (last != null && !(last.isCompleted && stateFlow.value is DataStartupState.Failed)) {
        last
      } else {
        scope.async { runSteps() }.also { current = it }
      }
    }
    return try {
      run.await()
    } catch (e: CancellationException) {
      // Chi chiama e' stato cancellato: la sua cancellazione va avanti. Se no, e' il giro a essere stato
      // fermato (lo scope dell'avvio non si cancella mai, ma per scrupolo): un fallimento.
      currentCoroutineContext().ensureActive()
      DataStartupState.Failed("avvio", "avvio dei dati interrotto").also { stateFlow.value = it }
    }
  }

  private suspend fun runSteps(): DataStartupState {
    stateFlow.value = DataStartupState.Running
    var currentKey = "avvio"
    val outcome: DataStartupState = try {
      var degraded: String? = null
      for (step in ordered) {
        currentKey = step.key
        if (step.once && degraded != null) {
          Log.i(TAG, "dati degradati: il passo ${step.key} non gira e non si segna ($degraded)")
          continue
        }
        if (step.once && marks.isDone(step.key)) continue
        step.run()
        if (degraded == null) degraded = step.degraded()
        if (step.once) marks.markDone(step.key)
      }
      degraded?.let { DataStartupState.Degraded(it) } ?: DataStartupState.Ready
    } catch (e: CancellationException) {
      // Un withTimeout scaduto dentro un passo e' un passo fallito; la cancellazione vera del giro si propaga.
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "il passo $currentKey e' stato interrotto: si riprova al prossimo giro", e)
      DataStartupState.Failed(currentKey, e.message ?: "tempo scaduto")
    } catch (e: Throwable) {
      Log.w(TAG, "il passo $currentKey non e' riuscito: si riprova al prossimo giro", e)
      DataStartupState.Failed(currentKey, e.message ?: e::class.java.simpleName)
    }
    stateFlow.value = outcome
    return outcome
  }
}

/**
 * Il primo passo: la copia di sicurezza, la migrazione e l'apertura del database, tutte dentro
 * `DatabaseModule.provideDatabase`, chiamato qui la prima volta (il database e' un singleton: chi lo
 * chiede dopo riceve quello gia' aperto; se l'apertura e' fallita, Hilt non lo tiene e la prossima
 * richiesta ritenta). Si rifa' a ogni giro. Dice se il database e' quello nuovo al posto di uno messo da
 * parte ([degraded]).
 */
class DatabaseStartupStep @Inject constructor(private val database: Provider<PampaiDatabase>) : DataStartupStep {
  override val key: String = "database"
  override val order: Int = 0
  override val once: Boolean = false

  @Volatile private var opened: PampaiDatabase? = null

  override suspend fun run() {
    opened = database.get()
  }

  override fun degraded(): String? = opened?.degradedReason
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
