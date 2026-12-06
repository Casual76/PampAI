package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.di.DatabaseModule
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I difetti dell'avvio dei dati trovati dalle due critiche della F12.pampai.1a (Sol M2, Opus M1, M2):
 * «pronto» solo dopo un'apertura riuscita, un esito sempre (mai un'eccezione), un nuovo giro dopo un
 * fallimento, e i passi «una volta» fermi quando il database e' quello nuovo al posto di uno messo da
 * parte. Ognuna era **rossa** sul codice della .1a (953c704) e deve restare verde.
 *
 * Usano solo le firme che c'erano gia', cosi' compilano anche sul codice di prima.
 *
 * Nel secondo giro di correzioni (Sol N4) le ultime due sono cambiate: un database nuovo non prende piu'
 * il posto di quello vero senza una scelta (l'apertura si ferma), e a dire quale archivio e' in uso e'
 * lo stato dell'archivio, non un avviso: i segni dei passi hanno il nome dell'archivio nella chiave.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStartupCorrectionsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)

  private class Step(
    override val key: String,
    override val order: Int = 10,
    override val once: Boolean = true,
    private val body: suspend () -> Unit = {},
  ) : DataStartupStep {
    val runs = AtomicInteger()

    override suspend fun run() {
      runs.incrementAndGet()
      body()
    }
  }

  /** Il database come lo da' Hilt: aperto alla prima richiesta, poi sempre quello. */
  private class Database(private val open: () -> PampaiDatabase) : Provider<PampaiDatabase> {
    val instance by lazy(open)

    override fun get(): PampaiDatabase = instance
  }

  @Before
  fun pulisci() {
    file.parentFile!!.mkdirs()
    file.parentFile!!.listFiles()?.forEach { it.deleteRecursively() }
  }

  @Test
  fun `un passo con un withTimeout che scade e' un fallimento, e la chiamata dopo non lancia`() = runBlocking {
    val startup = DataStartup(setOf(Step("lento") { withTimeout(10) { delay(5_000) } }), MemoryMarks(), Dispatchers.IO)

    val first = runCatching { startup.ensureStarted() }
    val second = runCatching { startup.ensureStarted() }

    assertTrue("ensureStarted ha lanciato: ${first.exceptionOrNull()}", first.isSuccess)
    assertTrue("${first.getOrNull()}", first.getOrNull() is DataStartupState.Failed)
    assertTrue("la chiamata dopo ha lanciato: ${second.exceptionOrNull()}", second.isSuccess)
    assertTrue("${startup.state.value}", startup.state.value is DataStartupState.Failed)
  }

  @Test
  fun `un segno che non si legge e' un fallimento, non un'eccezione`() = runBlocking {
    val unreadable = object : DataStartupMarks {
      override fun isDone(key: String): Boolean = throw IllegalStateException("preferenze illeggibili (inventato)")

      override fun markDone(key: String) = Unit
    }
    val startup = DataStartup(setOf(Step("memoria")), unreadable, Dispatchers.IO)

    val result = runCatching { startup.ensureStarted() }

    assertTrue("ensureStarted ha lanciato: ${result.exceptionOrNull()}", result.isSuccess)
    assertTrue("${result.getOrNull()}", result.getOrNull() is DataStartupState.Failed)
  }

  @Test
  fun `un segno che non si salva e' un fallimento, non un'eccezione`() = runBlocking {
    val unwritable = object : DataStartupMarks {
      override fun isDone(key: String): Boolean = false

      override fun markDone(key: String) = throw IllegalStateException("commit non riuscito (inventato)")
    }
    val startup = DataStartup(setOf(Step("memoria")), unwritable, Dispatchers.IO)

    val result = runCatching { startup.ensureStarted() }

    assertTrue("ensureStarted ha lanciato: ${result.exceptionOrNull()}", result.isSuccess)
    assertTrue("${result.getOrNull()}", result.getOrNull() is DataStartupState.Failed)
  }

  @Test
  fun `dopo un fallimento la chiamata dopo fa un giro nuovo nello stesso processo`() = runBlocking {
    var broken = true
    val step = Step("memoria") { if (broken) error("database occupato (inventato)") }
    val startup = DataStartup(setOf(step), MemoryMarks(), Dispatchers.IO)

    assertTrue(startup.ensureStarted() is DataStartupState.Failed)
    broken = false

    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(2, step.runs.get())
  }

  /**
   * Un database rovinato: prima si metteva da parte e si apriva un database nuovo, e i passi «una volta»
   * non dovevano girarci. Dal secondo giro l'apertura si ferma (e offre un archivio nuovo): i passi non
   * girano perche' non c'e' nessun database.
   */
  @Test
  fun `con il database messo da parte i passi una volta non girano e non si segnano`() = runBlocking {
    file.writeBytes(ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) })
    val database = Database { DatabaseModule.provideDatabase(context, DatabaseRecovery(context)) }
    val memory = Step("memoria")
    val marks = MemoryMarks()

    val state = DataStartup(setOf(DatabaseStartupStep(database), memory), marks, Dispatchers.IO).ensureStarted()
    runCatching { database.get().close() }

    assertTrue("$state", state is DataStartupState.Failed && state.freshStart)
    assertEquals("il passo della memoria e' girato senza il database vero", 0, memory.runs.get())
    assertTrue(marks.done.toString(), marks.done.isEmpty())
  }

  /**
   * Un avviso «ripartite da zero» di una PampAI di prima (prima della 4.0 non c'erano passi): e' storia,
   * non decide niente. I passi girano una volta sull'archivio in uso e si segnano col suo nome; chiudere
   * l'avviso non li fa ripartire. Prima del secondo giro l'avviso aperto li fermava, e chiuderlo li
   * faceva girare (N4).
   */
  @Test
  fun `con un avviso di database ripartito ancora aperto i passi una volta non girano`() = runBlocking {
    DatabaseModule.provideDatabase(context, DatabaseRecovery(context)).close()
    DatabaseRecovery(context).report(RecoveryNotice(1L, "$PAMPAI_DB_NAME.broken-1", "file rovinato inventato", RecoveryKind.RESET))
    val memory = Step("memoria")
    val marks = MemoryMarks()
    suspend fun startup(): DataStartupState {
      val database = Database { DatabaseModule.provideDatabase(context, DatabaseRecovery(context)) }
      return DataStartup(setOf(DatabaseStartupStep(database), memory), marks, Dispatchers.IO).ensureStarted().also { runCatching { database.get().close() } }
    }

    assertEquals(DataStartupState.Ready, startup())
    DatabaseRecovery(context).dismissHistory()
    assertEquals(DataStartupState.Ready, startup())

    assertEquals("il passo una volta e' girato due volte", 1, memory.runs.get())
    assertTrue(marks.done.toString(), marks.isDone("$PAMPAI_DB_NAME/memoria"))
  }
}
