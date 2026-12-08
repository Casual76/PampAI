package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.EngineHarness
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · Le domande delle app non interrompono la chat dell'utente (§ E): una chat vera (`AssistantEngine` su
 * Room) resta a meta' risposta mentre due app chiedono e ricevono la loro risposta; poi la chat finisce intatta, sul
 * disco, e le domande delle app non ci sono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistParallelTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  @Test
  fun userChatSurvivesTwoApps() = runBlocking {
    val chat = EngineHarness(context, db, scope)
    val release = CompletableDeferred<Unit>()
    val chatStarted = CompletableDeferred<Unit>()
    chat.streamHandler = { req ->
      val question = req.messages.filterIsInstance<Message.User>().lastOrNull()?.text.orEmpty()
      if (question.contains("chat dell'utente")) {
        chatStarted.complete(Unit)
        release.await()
      }
      listOf(EngineHarness.text("Risposta intera alla chat dell'utente."), EngineHarness.finish())
    }
    val userTurn = async(Dispatchers.Default) { chat.ask(null, "Domanda della chat dell'utente") }
    withTimeout(15_000) { chatStarted.await() }

    val kit = ExecutorKit(context, db, scope)
    val apps = (1..2).map { n ->
      async(Dispatchers.Default) { RecordingSink().also { kit.executor.execute(assistCall(text = "Domanda dell'app $n", tools = AiAssistRequest.ToolsNone), it) } }
    }
    apps.forEach { assertEquals("Risposta di prova.", withTimeout(15_000) { it.await() }.text) }
    assertTrue("la chat e' ancora in corso", userTurn.isActive)

    release.complete(Unit)
    val result = withTimeout(15_000) { userTurn.await() }
    assertFalse("la chat non e' stata annullata", result.cancelled)
    assertEquals("Risposta intera alla chat dell'utente.", result.answer)
    val saved = db.messages().listByConversation(result.conversationId).map { it.text }
    assertTrue(saved.toString(), saved.contains("Risposta intera alla chat dell'utente."))
    // F12.pampai.6a: niente piu' `MessageDao.search` (LIKE); si guardano tutti i messaggi salvati, temporanee comprese.
    val all = db.openHelper.readableDatabase.query("SELECT text FROM messages").use { c ->
      buildList { while (c.moveToNext()) add(c.getString(0)) }
    }.filter { it.contains("Domanda dell'app") }
    assertTrue("le domande delle app non entrano nelle chat: ${all.size}", all.isEmpty())
  }
}
