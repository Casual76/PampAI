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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
}
