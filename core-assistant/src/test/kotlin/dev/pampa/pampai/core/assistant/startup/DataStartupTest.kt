package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.di.DatabaseModule
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** I segni «fatto» in memoria: un «processo» nuovo e' un [DataStartup] nuovo con gli stessi segni. */
internal class MemoryMarks : DataStartupMarks {
  /** I segni fatti, per le prove che li guardano tutti. */
  val done: MutableSet<String> = Collections.synchronizedSet(mutableSetOf<String>())

  override fun isDone(key: String): Boolean = key in done

  override fun markDone(key: String) {
    done += key
  }
}

/** Un avvio dei dati senza passi, per le prove che ne hanno bisogno solo come porta (il worker della ricerca). */
internal fun readyDataStartup(): DataStartup = DataStartup(emptySet(), MemoryMarks(), Dispatchers.IO)

/**
 * L'avvio unico dei dati (PA-22): una volta per processo anche con tante chiamate insieme, i passi in
 * ordine, un passo fallito che non segna «fatto» e si ritenta al prossimo avvio, e il database che
 * si apre li', fuori dal filo principale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStartupTest {

  private class RecordingStep(
    override val key: String,
    override val order: Int = 10,
    override val once: Boolean = true,
    private val gate: CompletableDeferred<Unit>? = null,
    private val journal: MutableList<String>? = null,
  ) : DataStartupStep {
    val runs = AtomicInteger()
    val started = CompletableDeferred<Unit>()
    @Volatile var failWith: Throwable? = null

    override suspend fun run() {
      runs.incrementAndGet()
      journal?.add(key)
      started.complete(Unit)
      gate?.await()
      failWith?.let { throw it }
    }
  }

  @Test
  fun `tante chiamate insieme eseguono i passi una volta sola`() = runBlocking {
    val gate = CompletableDeferred<Unit>()
    val step = RecordingStep("prova", gate = gate)
    val startup = DataStartup(setOf(step), MemoryMarks(), Dispatchers.IO)
    assertEquals(DataStartupState.NotStarted, startup.state.value)

    val first = async(Dispatchers.Default) { startup.ensureStarted() }
    step.started.await()
    assertEquals(DataStartupState.Running, startup.state.value)
    assertFalse(startup.finished)
    // Queste partono mentre il primo giro e' fermo a meta': arrivano fino all'attesa prima di andare avanti.
    val others = (1..8).map { async(start = CoroutineStart.UNDISPATCHED) { startup.ensureStarted() } }
    gate.complete(Unit)

    assertEquals(DataStartupState.Ready, first.await())
    others.forEach { assertEquals(DataStartupState.Ready, it.await()) }
    assertEquals(1, step.runs.get())
    // E chi arriva dopo riceve l'esito senza rifare niente.
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(1, step.runs.get())
    assertTrue(startup.finished)
  }

  @Test
  fun `i passi girano in ordine`() = runBlocking {
    val journal = Collections.synchronizedList(mutableListOf<String>())
    val steps = setOf(
      RecordingStep("promemoria", order = 30, journal = journal),
      RecordingStep("database", order = 0, once = false, journal = journal),
      RecordingStep("profilo", order = 20, journal = journal),
      RecordingStep("memoria", order = 20, journal = journal),
    )
    DataStartup(steps, MemoryMarks(), Dispatchers.IO).ensureStarted()
    assertEquals(listOf("database", "memoria", "profilo", "promemoria"), journal.toList())
  }

  @Test
  fun `un passo che fallisce non segna fatto, ferma quelli dopo e si ritenta`() = runBlocking {
    val marks = MemoryMarks()
    val broken = RecordingStep("memoria", order = 1).apply { failWith = IllegalStateException("disco pieno inventato") }
    val after = RecordingStep("profilo", order = 2)

    val first = DataStartup(setOf(after, broken), marks, Dispatchers.IO)
    val state = first.ensureStarted() as DataStartupState.Failed
    assertEquals("memoria", state.step)
    assertEquals("disco pieno inventato", state.notice)
    assertFalse(state.freshStart)
    assertTrue("attempt deve essere positivo: ${state.attempt}", state.attempt > 0L)
    assertEquals(state, first.state.value)
    assertTrue(first.finished)
    assertTrue(marks.done.toString(), marks.done.isEmpty())
    assertEquals(0, after.runs.get())
    // Nello stesso processo la chiamata dopo fa un giro nuovo (il «Riprova», il worker che rimanda):
    // il passo rotto si ritenta, e produce un nuovo Failed con attempt crescente (quarto giro, B2).
    val retry = first.ensureStarted() as DataStartupState.Failed
    assertEquals(state.step, retry.step)
    assertEquals(state.notice, retry.notice)
    assertTrue("attempt non crescente: ${state.attempt} -> ${retry.attempt}", retry.attempt > state.attempt)
    assertEquals(2, broken.runs.get())
    assertEquals(0, after.runs.get())

    // Il prossimo avvio del processo lo ritenta, e stavolta riesce.
    broken.failWith = null
    assertEquals(DataStartupState.Ready, DataStartup(setOf(after, broken), marks, Dispatchers.IO).ensureStarted())
    assertEquals(3, broken.runs.get())
    assertEquals(1, after.runs.get())
    // La chiave del segno ha il nome dell'archivio in uso (secondo giro, N4).
    assertTrue(marks.done.toString(), marks.isDone("$PAMPAI_DB_NAME/memoria") && marks.isDone("$PAMPAI_DB_NAME/profilo"))

    // Fatto resta fatto.
    assertEquals(DataStartupState.Ready, DataStartup(setOf(after, broken), marks, Dispatchers.IO).ensureStarted())
    assertEquals(3, broken.runs.get())
    assertEquals(1, after.runs.get())
  }

  @Test
  fun `un passo per processo si rifa' a ogni avvio e non lascia segni`() = runBlocking {
    val marks = MemoryMarks()
    val step = RecordingStep("database", order = 0, once = false)
    repeat(3) { DataStartup(setOf(step), marks, Dispatchers.IO).ensureStarted() }
    assertEquals(3, step.runs.get())
    assertTrue(marks.done.toString(), marks.done.isEmpty())
  }

  @Test
  fun `i segni fatto restano su disco da un processo all'altro`() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val step = RecordingStep("passaggio-inventato")
    assertEquals(DataStartupState.Ready, DataStartup(setOf(step), FileDataStartupMarks(context), Dispatchers.IO).ensureStarted())
    assertTrue(FileDataStartupMarks(context).isDone("$PAMPAI_DB_NAME/passaggio-inventato"))
    assertEquals(DataStartupState.Ready, DataStartup(setOf(step), FileDataStartupMarks(context), Dispatchers.IO).ensureStarted())
    assertEquals(1, step.runs.get())
  }

  @Test
  fun `il database si apre fuori dal filo principale, una volta, dentro l'avvio dei dati`() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    context.getDatabasePath(PAMPAI_DB_NAME).parentFile?.listFiles()?.forEach { it.deleteRecursively() }
    // Chi chiama e' il filo principale, come l'Activity o un ricevitore.
    val caller = Thread.currentThread()
    assertSame(Looper.getMainLooper(), Looper.myLooper())

    val opens = AtomicInteger()
    var openedOn: Thread? = null
    var openedOnMainLooper: Boolean? = null
    // Come il singleton di Hilt: aperto alla prima richiesta, poi sempre quello.
    val database = object : Provider<PampaiDatabase> {
      val instance by lazy {
        opens.incrementAndGet()
        openedOn = Thread.currentThread()
        openedOnMainLooper = Looper.myLooper() == Looper.getMainLooper()
        DatabaseModule.provideDatabase(context, DatabaseRecovery(context))
      }

      override fun get(): PampaiDatabase = instance
    }
    val startup = DataStartup(setOf(DatabaseStartupStep(database)), MemoryMarks(), context)
    // Costruire l'avvio (lo fa Hilt sul filo principale) non apre niente.
    assertEquals(0, opens.get())

    assertEquals(DataStartupState.Ready, startup.ensureStarted())

    assertEquals(1, opens.get())
    assertNotNull(openedOn)
    assertNotSame(caller, openedOn)
    assertEquals(false, openedOnMainLooper)
    assertTrue(database.get().isOpen)
    database.get().close()
  }
}
