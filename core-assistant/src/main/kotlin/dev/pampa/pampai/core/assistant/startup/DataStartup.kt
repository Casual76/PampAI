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
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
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
   * si salva, legato all'archivio in uso. Falso: si rifa' a ogni giro (l'apertura del database), e non
   * lascia segni.
   */
  val once: Boolean get() = true

  /** Il lavoro, su IO. Un errore lo lascia «non fatto»: si ritenta al prossimo giro. */
  suspend fun run()
}

/** Come sta l'avvio dei dati di questo processo. */
sealed interface DataStartupState {
  /** Nessuno l'ha ancora chiesto. */
  data object NotStarted : DataStartupState

  /** I passi stanno girando. */
  data object Running : DataStartupState

  /** Tutti i passi sono fatti: l'archivio in uso e' aperto. */
  data object Ready : DataStartupState

  /**
   * Il passo [step] non e' riuscito ([notice] e' il perche', da mostrare). Niente database: chi lo
   * vede non tocca i DAO. Si puo' riprovare: la chiamata dopo a [DataStartup.ensureStarted] rifa' il giro.
   * [freshStart]: la causa e' una che riprovare non fa passare (un archivio rovinato, file accanto orfani,
   * stato illeggibile), e la pagina offre anche «Ricomincia con un archivio nuovo».
   * [attempt]: numero monotono del tentativo (quarto giro, B2), cosi' due fallimenti consecutivi con lo
   * stesso messaggio sono sempre distinti e `StateFlow` non li confla mai.
   */
  data class Failed(
    val step: String,
    val notice: String,
    val freshStart: Boolean = false,
    val attempt: Long = 0L,
  ) : DataStartupState
}

/** Vero quando i dati si possono usare: solo dopo un giro riuscito, cioe' con l'archivio in uso aperto. */
val DataStartupState.usable: Boolean get() = this is DataStartupState.Ready

/** La chiave del passo del database ([DatabaseStartupStep]): «Ricomincia» si offre solo per un suo fallimento. */
internal const val DATABASE_STEP = "database"

/** Com'e' andato un «Ricomincia con un archivio nuovo» ([DataStartup.replaceArchive]). */
internal sealed interface ArchiveSwitch {
  /** L'archivio nuovo e' nello stato, e il giro nuovo e' finito in [state]. */
  data class Done(val state: DataStartupState) : ArchiveSwitch

  /**
   * Niente da fare, e niente e' cambiato: l'ultimo giro non e' il fallimento che la persona ha visto (un
   * giro e' riuscito intanto, o il cambio e' gia' stato fatto da un altro tocco). [state] e' quello di adesso.
   */
  data class NotOffered(val state: DataStartupState) : ArchiveSwitch

  /** Il cambio non e' riuscito ([error]): niente e' cambiato, e il fallimento di prima e' tornato. */
  data class Refused(val error: Exception) : ArchiveSwitch
}

/** Dove si salvano i segni «fatto» dei passi che si fanno una volta sola. */
interface DataStartupMarks {
  fun isDone(key: String): Boolean

  /** Lancia se il segno non si salva: un passo «fatto» senza segno sarebbe un passo che si crede rifatto. */
  fun markDone(key: String)
}

/**
 * I segni «fatto» in un file tutto loro (`files/pampai-passi.txt`), fuori dal database: se e' il
 * database a non aprirsi, i segni si leggono lo stesso. Il file si scrive **in modo atomico**
 * (temporaneo, fino al disco, rinomina), e in memoria un segno vale **solo dopo** una scrittura riuscita:
 * se il disco rifiuta, il passo e' fallito, al giro dopo si rifa' (ed e' idempotente), e dopo un
 * riavvio il segno non c'e'. Un file che non si legge fa fallire il giro: meglio fermarsi che rifare o
 * saltare un passo a caso.
 *
 * Le chiavi le compone [DataStartup] col nome dell'archivio in uso: un archivio nuovo rifa' i passi.
 */
@Singleton
class FileDataStartupMarks internal constructor(
  private val file: File,
  private val write: (File, String) -> Unit = ::writeAtomically,
) : DataStartupMarks {

  @Inject
  constructor(@ApplicationContext context: Context) : this(File(context.filesDir, FILE))

  private val lock = Any()

  // Pigro: leggere il file e' una lettura dal disco, e questa classe si costruisce sul filo principale.
  private var done: Map<String, String>? = null

  private fun load(): Map<String, String> = done ?: run {
    val read = if (!file.exists()) {
      emptyMap()
    } else {
      file.readLines().filter { it.isNotBlank() }.associate { line ->
        val key = line.substringBeforeLast('|', "")
        if (key.isEmpty()) throw IOException("riga dei segni dei passi non valida")
        key to line.substringAfterLast('|')
      }
    }
    read.also { done = it }
  }

  override fun isDone(key: String): Boolean = synchronized(lock) { key in load() }

  override fun markDone(key: String) {
    require(key.isNotBlank() && '\n' !in key && '\r' !in key && '|' !in key) { "chiave di un passo non valida" }
    synchronized(lock) {
      val current = load()
      if (key in current) return
      val next = current + (key to System.currentTimeMillis().toString())
      write(file, next.entries.joinToString("") { "${it.key}|${it.value}\n" })
      // Solo adesso: se la scrittura lancia, in memoria il segno non c'e'.
      done = next
    }
  }

  internal companion object {
    const val FILE = "pampai-passi.txt"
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
 *   worker che rimanda, il «Ricomincia con un archivio nuovo»). Un passo fallito ferma quelli dopo e non
 *   segna «fatto».
 * - **I segni sono dell'archivio in uso**: la chiave di un segno e' `<archivio>/<passo>`
 *   ([archive], letto dallo stato dell'archivio a ogni giro). Un archivio nuovo rifa' i passi «una
 *   volta»; uno che non si sa quale sia fa fallire il giro.
 * - **Il cambio d'archivio e' in fila con i giri** ([replaceArchive], terzo giro, Neon D1): il database
 *   dell'app e' un singleton che resta aperto sul primo archivio che apre, quindi lo stato dell'archivio
 *   cambia solo dentro lo stesso lucchetto dei giri, e solo dopo un fallimento del database.
 *
 * Il primo passo e' l'apertura del database ([DatabaseStartupStep]): la copia di sicurezza, la
 * migrazione e l'apertura avvengono qui, fuori dal filo principale e in un punto solo.
 */
@Singleton
class DataStartup internal constructor(
  steps: Set<DataStartupStep>,
  private val marks: DataStartupMarks,
  dispatcher: CoroutineDispatcher,
  private val archive: () -> String = { PAMPAI_DB_NAME },
) {

  @Inject
  constructor(steps: Set<@JvmSuppressWildcards DataStartupStep>, marks: DataStartupMarks, @ApplicationContext context: Context) :
    this(steps, marks, Dispatchers.IO, { readArchiveState(context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!).inUse })

  private val ordered = steps.sortedWith(compareBy({ it.order }, { it.key }))
  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val stateFlow = MutableStateFlow<DataStartupState>(DataStartupState.NotStarted)
  private val gate = Mutex()
  private val attempts = AtomicLong(0L)
  private var current: Deferred<DataStartupState>? = null

  /** Lo stato, per chi deve aspettare o mostrarlo (dalla .4a l'ospite risponde «non pronta»). */
  val state: StateFlow<DataStartupState> = stateFlow.asStateFlow()

  /** Vero quando l'ultimo giro e' finito, bene o male. */
  val finished: Boolean get() = stateFlow.value.let { it is DataStartupState.Ready || it is DataStartupState.Failed }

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
      DataStartupState.Failed("avvio", "avvio dei dati interrotto", attempt = attempts.incrementAndGet()).also { stateFlow.value = it }
    }
  }

  /**
   * «Ricomincia con un archivio nuovo», **in fila con i giri**: dentro lo stesso lucchetto ([gate]) di
   * [ensureStarted]. Si fa solo se l'ultimo giro e' finito proprio nel fallimento [seen] che la persona ha
   * visto (la stessa istanza: un secondo tocco, o un giro riuscito intanto, non passano), al passo del
   * database ([DATABASE_STEP]) e con una causa che offre un archivio nuovo.
   *
   * Dentro il lucchetto, in quest'ordine: lo stato va subito a «in corso»; [change] scrive l'archivio
   * nuovo nello stato (e aggiorna gli avvisi); il giro nuovo parte e **finisce prima** che il lucchetto si
   * liberi. Chi chiede l'avvio intanto aspetta, e trova l'archivio nuovo gia' aperto: il database dell'app
   * (un singleton, aperto sul primo archivio che apre) non resta mai su un archivio diverso da quello dello
   * stato. Se [change] lancia, niente e' cambiato e torna il fallimento di prima.
   */
  internal suspend fun replaceArchive(seen: DataStartupState, change: () -> Unit): ArchiveSwitch = gate.withLock {
    // Un giro che sta finendo (lo stato e' gia' scritto, il lavoro no) si aspetta: e' lui l'ultimo.
    current?.join()
    val failed = stateFlow.value as? DataStartupState.Failed
    if (failed == null || failed !== seen || !failed.freshStart || failed.step != DATABASE_STEP) {
      return@withLock ArchiveSwitch.NotOffered(stateFlow.value)
    }
    stateFlow.value = DataStartupState.Running
    try {
      change()
    } catch (e: Exception) {
      Log.w(TAG, "archivio nuovo non preparato: torna il fallimento di prima", e)
      stateFlow.value = failed
      return@withLock ArchiveSwitch.Refused(e)
    }
    val run = scope.async { runSteps() }.also { current = it }
    ArchiveSwitch.Done(run.await())
  }

  private suspend fun runSteps(): DataStartupState {
    stateFlow.value = DataStartupState.Running
    var currentKey = "avvio"
    val outcome: DataStartupState = try {
      var archiveName: String? = null
      for (step in ordered) {
        currentKey = step.key
        if (!step.once) {
          step.run()
          continue
        }
        // Il nome si legge dopo l'apertura del database (che e' il primo passo e lo legge anche lei).
        val name = archiveName ?: archive().also { archiveName = it }
        val mark = "$name/${step.key}"
        if (marks.isDone(mark)) continue
        step.run()
        marks.markDone(mark)
      }
      DataStartupState.Ready
    } catch (e: CancellationException) {
      // Un withTimeout scaduto dentro un passo e' un passo fallito; la cancellazione vera del giro si propaga.
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "il passo $currentKey e' stato interrotto: si riprova al prossimo giro", e)
      DataStartupState.Failed(currentKey, e.message ?: "tempo scaduto", attempt = attempts.incrementAndGet())
    } catch (e: Throwable) {
      Log.w(TAG, "il passo $currentKey non e' riuscito: si riprova al prossimo giro", e)
      val unavailable = generateSequence(e) { it.cause.takeIf { cause -> cause !== it } }.take(10).filterIsInstance<DatabaseUnavailableException>().firstOrNull()
      DataStartupState.Failed(
        currentKey,
        e.message ?: e::class.java.simpleName,
        freshStart = unavailable?.problem?.freshStartOffered == true,
        attempt = attempts.incrementAndGet(),
      )
    }
    stateFlow.value = outcome
    return outcome
  }
}

/**
 * Il primo passo: la copia di sicurezza, la migrazione e l'apertura del database, tutte dentro
 * `DatabaseModule.provideDatabase`, chiamato qui la prima volta (il database e' un singleton: chi lo
 * chiede dopo riceve quello gia' aperto; se l'apertura e' fallita, Hilt non lo tiene e la prossima
 * richiesta ritenta). Si rifa' a ogni giro.
 */
class DatabaseStartupStep @Inject constructor(private val database: Provider<PampaiDatabase>) : DataStartupStep {
  override val key: String = DATABASE_STEP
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
  @IntoSet
  abstract fun phoneTransfer(step: PhoneTransferStep): DataStartupStep

  /** D1 (PA-06): «Solo modelli gratuiti» scritto in modo esplicito per chi aggiorna, prima di ogni richiesta. */
  @Binds
  @IntoSet
  abstract fun freeOnly(step: FreeOnlyStartupStep): DataStartupStep

  /** F12.pampai.3: apertura cassaforte memoria e passaggio sicuro di `memories` e `aria_profile`. */
  @Binds
  @IntoSet
  abstract fun memoryMigration(step: MemoryMigrationStartupStep): DataStartupStep

  /** F12.pampai.4a2 (AI-06): sincronizza il tetto giornaliero utente in `BudgetLedger` prima di ogni richiesta. */
  @Binds
  @IntoSet
  abstract fun spendCap(step: dev.pampa.pampai.core.assistant.usage.SpendCapStartupStep): DataStartupStep

  /** F12.pampai.4b: la pulizia delle copie dei file delle chat (scadute, da riprovare, senza chat), a ogni avvio. */
  @Binds
  @IntoSet
  abstract fun assistFilesCleanup(step: dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanupStartupStep): DataStartupStep

  /** F12.pampai.27a · I conti delle foto rimasti aperti da un processo morto, prima che nasca l'ospite delle altre app. */
  @Binds
  @IntoSet
  abstract fun photoReconciliation(step: dev.pampa.pampai.core.assistant.assist.foto.RiconciliazioneFoto): DataStartupStep

  @Binds
  abstract fun marks(implementation: FileDataStartupMarks): DataStartupMarks
}
