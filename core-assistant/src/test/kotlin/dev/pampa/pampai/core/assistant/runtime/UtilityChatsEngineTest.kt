package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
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

  @Test fun modelBatteryTurnSkipsTitleThenPromotes() = runBlocking {
    val h = HistoryHarness(context, database("utility-model.db"), scope)
    val cid = h.conversations.createConversation("quanta batteria mi resta?", 1_000L)
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("La batteria e' all'80%."), HistoryHarness.finish())
      else HistoryHarness.toolCall("batteria", "{}")
    }
    assertNotNull(h.ask(cid, "quanta batteria mi resta?").answer)
    h.settle()
    val run = h.conversations.observeRuns(cid).first().single()
    assertEquals(listOf("batteria"), run.tools.map { it.name })
    assertTrue("lo strumento effimero e' riuscito davvero (R-4)", run.tools.single().ok)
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
    assertEquals("quanta batteria mi resta?", h.conversations.observeMessages(cid).first().first().text)
    assertEquals(setOf(cid), h.conversations.search("batteria").map { it.conversationId }.toSet())
  }

  @Test fun aSingleTitleWhileFirstIsPending() = runBlocking {
    val h = HistoryHarness(context, database("one-title"), scope)
    val started = kotlinx.coroutines.CompletableDeferred<Unit>()
    val resume = kotlinx.coroutines.CompletableDeferred<Unit>()
    h.titleHandler = { started.complete(Unit); resume.await(); "Titolo finto" }
    val first = h.ask(null, "Come funzionano le nuvole?")
    kotlinx.coroutines.withTimeout(5_000) { started.await() }
    h.ask(first.conversationId, "E le precipitazioni?")
    resume.complete(Unit)
    h.settle()
    assertEquals(1, h.titleCalls())
  }

  @Test fun lockedChatDoesNotLaunchTitle() = runBlocking {
    val h = HistoryHarness(context, database("locked-title"), scope)
    val result = h.ask(null, "Come funzionano le nuvole?") {
      it.copy(surface = dev.pampa.pampai.core.assistant.tools.Surface.SESSION, locked = true)
    }
    assertTrue(result.answer != null)
    h.settle()
    assertEquals(0, h.titleCalls())
  }

  @Test fun titleFailureLoggedWithoutContent() = runBlocking {
    val h = HistoryHarness(context, database("failed-title"), scope)
    h.titleHandler = { error("testo-privato-di-prova") }
    assertNotNull(h.ask(null, "Come funzionano le nuvole?").answer)
    h.settle()
    val log = org.robolectric.shadows.ShadowLog.getLogs().filter { it.msg.contains("titolo automatico") }
    assertTrue(log.any { it.type == android.util.Log.WARN })
    assertTrue(log.all { it.throwable == null && !it.msg.contains("testo-privato-di-prova") })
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

  /** R-1 · Una chat utility con una richiesta in coda o in avvio prima di `startTurn` non viene cancellata dalla pulizia. */
  @Test fun inFlightUtilityChatProtectedFromCleanup() = runBlocking {
    val h = HistoryHarness(context, database("utility-inflight.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    val selection = mockk<ModelSelection>(relaxed = true).also {
      every { it.state } returns MutableStateFlow(ModelPickerState())
      every { it.activeAttempt } returns MutableStateFlow(null)
    }
    val runtime = AssistantRuntime(
      context = context,
      settingsStore = mockk(relaxed = true),
      modelSelection = selection,
      keyStore = mockk(relaxed = true),
      gate = mockk(relaxed = true),
      conversations = h.conversations,
      stt = mockk(relaxed = true),
      speaker = mockk(relaxed = true),
      usage = mockk(relaxed = true),
      budgets = mockk(relaxed = true),
      notifications = mockk(relaxed = true),
      voiceConfirmation = mockk(relaxed = true),
    )
    try {
      // Come l'invio dell'app, attendi la pulizia di avvio prima di scrivere nel database.
      // Il motore di HistoryHarness usa un runtime separato e non attraversa questo preflight.
      kotlinx.coroutines.withTimeout(10_000) {
        runtime.preflight(AssistantRequest(null, "che ore sono?", AskMode.TEXT))
      }
      val inFlight = h.conversations.createConversation("timer 5 min", 1_000L)
      val abandoned = h.conversations.createConversation("che ore sono", 1_000L)
      assertNotNull(h.ask(inFlight, "che ore sono?").answer)
      assertNotNull(h.ask(abandoned, "che ore sono?").answer)
      h.settle()
      assertTrue(h.conversations.isUtilityOnly(inFlight))
      assertTrue(h.conversations.isUtilityOnly(abandoned))
      // L'utente invia un 2o turno su `inFlight` e subito tocca «Nuova chat» prima che `beginTurn` arrivi a `startTurn`.
      runtime.selectConversation(inFlight)
      assertTrue(runtime.submitIfCurrent(AssistantRequest(inFlight, "e spiegami la fotosintesi", AskMode.TEXT), runtime.requestGeneration))
      runtime.selectConversation(null)
      assertTrue("protetta finche' in coda/in avvio", inFlight in runtime.protectedConversationIds())
      val deleted = h.conversations.deleteAbandonedUtilityChats(runtime.protectedConversationIds())
      assertEquals("solo quella davvero abbandonata sparisce", listOf(abandoned), deleted)
      assertNotNull("la chat utility in avvio resta intatta su disco", h.conversations.conversation(inFlight))
      // Fermata, la domanda resta li' come bolla: la chat e' protetta, e ha la sua riga nel cassetto, finche' la bolla c'e'.
      runtime.cancelConversation(inFlight)
      assertTrue(inFlight in runtime.protectedConversationIds())
      assertEquals(NewChat(inFlight, "e spiegami la fotosintesi", failed = true), runtime.liveTrack.value.newChats.single())
      runtime.selectConversation(inFlight)
      val token = runtime.liveTrack.value.unsent.single().token
      assertNotNull(runtime.unqueue(token))
      runtime.selectConversation(null)
      assertTrue("nel campo puo' ancora tornare bolla", inFlight in runtime.protectedConversationIds())
      runtime.leftField(token, back = false)
      assertFalse(inFlight in runtime.protectedConversationIds())
      assertTrue(runtime.liveTrack.value.newChats.isEmpty())
    } finally {
      runtime.scope.cancel()
    }
  }
}
