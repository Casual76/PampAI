package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

/** Revisione del 21/12: prove che devono diventare rosse. Non vanno nel ramo principale cosi' come sono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RevisioneFunzionamentoTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  private fun database(name: String): PampaiDatabase {
    context.deleteDatabase(name)
    return Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
  }

  private val recipe = "La batteria e' all'80%. Ecco la ricetta della carbonara: " +
    "guanciale croccante, tuorli, pecorino e pepe, mantecati fuori dal fuoco. ".repeat(12)

  /** A · Una domanda con due richieste, un dato del telefono e una ricetta lunga: la chat non e' «solo comandi rapidi». */
  @Test fun mixedTurnKeepsChat() = runBlocking {
    val h = HistoryHarness(context, database("mista.db"), scope)
    val question = "dimmi quanta batteria ho e scrivimi la ricetta della carbonara"
    val cid = h.conversations.createConversation(question, 1_000L)
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text(recipe), HistoryHarness.finish())
      else HistoryHarness.toolCall("batteria", "{}")
    }
    assertNotNull(h.ask(cid, question).answer)
    h.settle()
    assertTrue(h.conversations.observeRuns(cid).first().single().tools.single().ok)
    val inHistory = h.conversations.observeConversations().first().map { it.id }
    // Quello che succede toccando «Nuova chat» o riaprendo l'app.
    val deleted = h.conversations.deleteAbandonedUtilityChats(emptySet())
    assertEquals("la chat con la ricetta e' stata cancellata dal disco", emptyList<Long>(), deleted)
    assertEquals("la chat con la ricetta manca dalla cronologia", listOf(cid), inHistory)
  }

  /** B · Una risposta fermata a meta' resta a schermo: la domanda dopo («spiega il punto 2») deve arrivare col suo contesto. */
  @Test fun stoppedAnswerReachesNextTurn() = runBlocking {
    val h = HistoryHarness(context, database("fermata.db"), scope)
    val cid = h.newChat()
    val shown = CompletableDeferred<Unit>()
    h.streamFlow = { flow { emit(HistoryHarness.text("1. PUNTO-UNO, spiegato bene. 2. PUNTO-DUE, spiegato a meta'")); delay(1_000); shown.complete(Unit); awaitCancellation() } }
    val job = launch(Dispatchers.IO) { h.ask(cid, "Dammi tre idee per la GITA-FINTA") }
    withTimeout(15_000) { shown.await() }
    job.cancelAndJoin()
    h.settle()
    val messages = h.conversations.observeMessages(cid).first()
    assertEquals(MessageStatus.CANCELLED, messages.last().status)
    assertTrue("il pezzo e' a schermo: ${messages.last().text}", messages.last().text.contains("PUNTO-DUE"))
    h.streamFlow = null
    assertNotNull(h.ask(cid, "spiegami meglio il punto 2").answer)
    val sent = with(h) { streamRequests.last().allText() }
    assertTrue("la domanda di prima non arriva al modello", sent.contains("GITA-FINTA"))
    assertTrue("il testo a schermo non arriva al modello", sent.contains("PUNTO-DUE"))
  }
}
