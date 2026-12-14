package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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
 * Le chat «solo comandi rapidi» (`UtilityChats`) sul motore vero con un servizio finto: un comando rapido e un turno del
 * modello che chiama solo la torcia restano fuori dalla cronologia e non costano una chiamata per il titolo; una domanda
 * vera nella stessa chat la porta in cronologia, col titolo dal modello.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UtilityChatsEngineTest {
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

  private fun HistoryHarness.titleCalls() = completeRequests.count { it.maxOutputTokens == 24 }

  @Test fun quickCommandChatStaysOutOfHistory() = runBlocking {
    val h = HistoryHarness(context, database("utility-quick.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    val cid = h.conversations.createConversation("che ore sono", 1_000L)
    val result = h.ask(cid, "che ore sono?")
    assertNotNull(result.answer)
    h.settle()
    // Nessun servizio chiamato: ne' per la risposta ne' per il titolo.
    assertTrue(h.streamRequests.isEmpty())
    assertEquals(0, h.titleCalls())
    assertTrue(h.conversations.isUtilityOnly(cid))
    assertTrue(h.conversations.observeConversations().first().isEmpty())
  }

  @Test fun modelTorchTurnSkipsTitleThenPromotes() = runBlocking {
    val h = HistoryHarness(context, database("utility-model.db"), scope)
    val cid = h.conversations.createConversation("puoi accendere un attimo la torcia?", 1_000L)
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Fatto, torcia accesa."), HistoryHarness.finish())
      else HistoryHarness.toolCall("torcia", """{"stato":"on"}""")
    }
    assertNotNull(h.ask(cid, "puoi accendere un attimo la torcia?").answer)
    h.settle()
    val run = h.conversations.observeRuns(cid).first().single()
    assertEquals(listOf("torcia"), run.tools.map { it.name })
    assertTrue(h.conversations.isUtilityOnly(cid))
    assertTrue(h.conversations.observeConversations().first().isEmpty())
    assertEquals(0, h.titleCalls())
    assertFalse(h.conversations.conversation(cid)!!.autoTitled)

    // Una domanda vera nella stessa chat: in cronologia con tutta la storia, e il titolo arriva adesso.
    h.streamHandler = { listOf(HistoryHarness.text("La fotosintesi trasforma la luce in zuccheri."), HistoryHarness.finish()) }
    assertNotNull(h.ask(cid, "spiegami la fotosintesi").answer)
    h.settle()
    assertFalse(h.conversations.isUtilityOnly(cid))
    assertEquals(listOf(cid), h.conversations.observeConversations().first().map { it.id })
    assertEquals(cid, h.conversations.latest()?.id)
    assertEquals(1, h.titleCalls())
    assertEquals("Titolo di prova", h.conversations.conversation(cid)!!.title)
    assertEquals("puoi accendere un attimo la torcia?", h.conversations.observeMessages(cid).first().first().text)
    assertEquals(setOf(cid), h.conversations.search("torcia").map { it.conversationId }.toSet())
  }

  @Test fun normalQuestionGetsTitleAsBefore() = runBlocking {
    val h = HistoryHarness(context, database("utility-normal.db"), scope)
    val cid = h.conversations.createConversation("chi ha scritto i Promessi sposi?", 1_000L)
    assertNotNull(h.ask(cid, "chi ha scritto i Promessi sposi?").answer)
    h.settle()
    assertFalse(h.conversations.isUtilityOnly(cid))
    assertEquals(listOf(cid), h.conversations.observeConversations().first().map { it.id })
    assertEquals(1, h.titleCalls())
  }
}
