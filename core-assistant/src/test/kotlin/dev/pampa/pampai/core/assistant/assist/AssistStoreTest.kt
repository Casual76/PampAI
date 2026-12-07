package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · Il registro «Dalle app» ([AssistHistoryStore]: non blocca chi chiude la domanda, un errore di
 * scrittura si scrive senza il testo dell'utente, le letture e le cancellazioni per `.4a2`) e la prontezza
 * ([AssistReadiness]: l'avvio dei dati, Aria accesa con una chiave verificata).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistStoreTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()

  @After fun close() = db.close()

  private fun entry(id: String, app: String = CALLER, question: String = "Domanda di prova", untrusted: Boolean = false) = AiAssistHistoryEntry(
    requestId = id, app = app, appName = "App di prova", atMillis = 1_000L + id.hashCode().toLong().and(0xFFFF), kind = "answer", style = null,
    question = question, inputChars = question.length, pageTitle = "Titolo", answer = "Risposta",
    receipts = listOf(AiAssistReceipt("Fatto qualcosa", app, AiAssistReceipt.OutcomeDone)), outcome = "done",
    pageAddress = "fluid://prova/1", origin = "background", untrusted = untrusted,
  )

  @Test
  fun recordDoesNotBlockCaller() = runBlocking {
    val open = CountDownLatch(1)
    val real = db.assistHistory()
    val store = AssistHistoryStore({ open.await(10, TimeUnit.SECONDS); real }, Dispatchers.IO, {})
    val started = System.nanoTime()
    store.record(entry("r-1"))
    val tookMillis = (System.nanoTime() - started) / 1_000_000
    assertTrue("record torna subito: $tookMillis ms", tookMillis < 1_000)
    open.countDown()
    store.flush()
    assertEquals(listOf("r-1"), real.listAll().map { it.requestId })
  }

  @Test
  fun recordKeepsEveryField() = runBlocking {
    val store = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    store.record(entry("r-2", untrusted = true))
    store.flush()
    val back = store.all().single()
    assertEquals(entry("r-2", untrusted = true), back)
  }

  @Test
  fun writeErrorLogsNoUserText() = runBlocking {
    val lines = CopyOnWriteArrayList<String>()
    val broken = object : AssistHistoryDao by db.assistHistory() {
      override suspend fun upsert(entity: AssistHistoryEntity) = throw IllegalStateException("disco pieno: ${entity.question}")
    }
    val store = AssistHistoryStore({ broken }, Dispatchers.IO) { lines += it }
    store.record(entry("r-3", question = "testo-privato-utente"))
    store.flush()
    assertEquals(1, lines.size)
    assertFalse("nessun testo dell'utente nella diagnostica: $lines", lines.single().contains("testo-privato-utente"))
  }

  @Test
  fun readAndDeleteForFromApps() = runBlocking {
    val store = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    store.record(entry("a-1"))
    store.record(entry("a-2"))
    store.record(entry("b-1", app = OTHER))
    store.flush()
    assertEquals(setOf("a-1", "a-2"), store.byApp(CALLER).map { it.requestId }.toSet())
    store.delete("a-1")
    assertEquals(listOf("a-2"), store.byApp(CALLER).map { it.requestId })
    store.deleteApp(OTHER)
    assertEquals(listOf("a-2"), store.all().map { it.requestId })
    store.clear()
    assertTrue(store.all().isEmpty())
  }

  @Test
  fun readinessFollowsDataAndKeys() {
    val data = MutableStateFlow<DataStartupState>(DataStartupState.NotStarted)
    val enabled = MutableStateFlow<Boolean?>(null)
    val readiness = AssistReadiness(data, enabled)
    assertFalse(readiness.state().ready)
    data.value = DataStartupState.Running
    enabled.value = true
    assertFalse("i dati non sono pronti", readiness.state().ready)
    assertNotNull(readiness.state().reason)
    data.value = DataStartupState.Ready
    assertTrue(readiness.state().ready)
    enabled.value = false
    assertFalse("Aria spenta o senza chiave verificata", readiness.state().ready)
    assertNotNull(readiness.state().reason)
  }

  // ---- F12.pampai.4a1 · giro 1 di correzioni (C11) ----

  /** Una DAO che si ferma dentro `upsert` finche' la prova non apre il cancello. */
  private class GatedDao(private val real: AssistHistoryDao) : AssistHistoryDao by real {
    val gate = CountDownLatch(1)
    val entered = CountDownLatch(1)

    override suspend fun upsert(entity: AssistHistoryEntity) {
      entered.countDown()
      withContext(Dispatchers.IO) { gate.await(10, TimeUnit.SECONDS) }
      real.upsert(entity)
    }
  }

  @Test
  fun deletesWaitForQueuedRecords() = runBlocking {
    val wipes: List<Pair<String, suspend (AssistHistoryStore) -> Unit>> = listOf(
      "delete" to { store -> store.delete("q-1") },
      "deleteApp" to { store -> store.deleteApp(CALLER) },
      "clear" to { store -> store.clear() },
    )
    wipes.forEach { (label, wipe) ->
      val dao = GatedDao(db.assistHistory())
      val store = AssistHistoryStore({ dao }, Dispatchers.IO, {})
      store.record(entry("q-1"))
      assertTrue("$label: la scrittura e' partita", dao.entered.await(5, TimeUnit.SECONDS))
      val wiping = async(Dispatchers.Default) { wipe(store) }
      // Con la DAO ferma, una cancellazione che non aspetta la scrittura gia' accodata finirebbe qui, prima dell'upsert.
      delay(300)
      dao.gate.countDown()
      withTimeout(10_000) { wiping.await() }
      store.flush()
      assertTrue("$label: la voce cancellata non riappare", db.assistHistory().listAll().none { it.requestId == "q-1" })
    }
  }

  @Test
  fun writeErrorShowsInDiagnostics() = runBlocking {
    var broken = true
    val dao = object : AssistHistoryDao by db.assistHistory() {
      override suspend fun upsert(entity: AssistHistoryEntity) {
        if (broken) throw IllegalStateException("disco pieno: ${entity.question}")
        db.assistHistory().upsert(entity)
      }
    }
    val store = AssistHistoryStore({ dao }, Dispatchers.IO, {})
    store.record(entry("d-1", question = "testo-privato-utente"))
    store.flush()
    val lines = store.diagnostics.value
    assertEquals(lines.toString(), 1, lines.size)
    assertTrue(lines.single(), lines.single().contains("IllegalStateException"))
    assertFalse("nessun testo dell'utente: $lines", lines.single().contains("testo-privato-utente"))
    broken = false
    store.record(entry("d-2"))
    store.flush()
    assertEquals("dopo l'errore si salva di nuovo", listOf("d-2"), store.all().map { it.requestId })
    assertEquals(1, store.diagnostics.value.size)
  }

  @Test
  fun fullQueueDropsWithDiagnostic() = runBlocking {
    val dao = GatedDao(db.assistHistory())
    val store = AssistHistoryStore({ dao }, Dispatchers.IO, {}, maxQueued = 2)
    val started = System.nanoTime()
    (1..5).forEach { store.record(entry("s-$it", question = "privata-$it")) }
    assertTrue("record non blocca nemmeno a coda piena", (System.nanoTime() - started) / 1_000_000 < 1_000)
    val dropped = store.diagnostics.value.filter { it.contains("coda piena") }
    assertEquals(store.diagnostics.value.toString(), 3, dropped.size)
    assertTrue(store.diagnostics.value.none { it.contains("privata") })
    dao.gate.countDown()
    store.flush()
    assertEquals(setOf("s-1", "s-2"), db.assistHistory().listAll().map { it.requestId }.toSet())
  }

  @Test
  fun diagnosticsAreBounded() = runBlocking {
    val dao = object : AssistHistoryDao by db.assistHistory() {
      override suspend fun upsert(entity: AssistHistoryEntity) = throw IllegalStateException("guasto")
    }
    val store = AssistHistoryStore({ dao }, Dispatchers.IO, {})
    repeat(50) { store.record(entry("b-$it")) }
    store.flush()
    assertEquals(32, store.diagnostics.value.size)
  }
}
