package dev.pampa.pampai.core.assistant.runtime

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.ariaRouter
import dev.pampa.pampai.core.assistant.tools.summaryOf
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Le chat «solo comandi rapidi» (`UtilityChats`) sul motore vero con un servizio finto: un comando rapido resta fuori dalla
 * cronologia e non costa una chiamata per il titolo; una risposta del modello, anche solo sulla batteria, porta la chat in
 * cronologia col titolo (dal 22/12/2026; prima restava fuori, e con lei si perdevano risposte vere).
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

  /** Una richiesta mista va tutta al modello, prima di fare qualcosa: la domanda sulla ricetta non si perde e la chat resta. */
  @Test fun mixedRequestGoesToTheModel() = runBlocking {
    val h = HistoryHarness(context, database("utility-mista.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    val cid = h.conversations.createConversation("timer e ricetta", 1_000L)
    val question = "Timer di 10 minuti per la pasta e dimmi la ricetta"
    assertNotNull(h.ask(cid, question).answer)
    h.settle()
    assertTrue(with(h) { streamRequests.single().allText() }.contains(question))
    assertTrue("nessun timer prima del modello", h.db.operations().writesOf(cid).isEmpty())
    assertEquals(listOf("ok"), h.conversations.observeRuns(cid).first().map { it.outcome })
    assertEquals(listOf(cid), h.conversations.observeConversations().first().map { it.id })
  }

  @Test fun modelBatteryTurnIsKeptWithItsTitle() = runBlocking {
    val h = HistoryHarness(context, database("utility-model.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    val cid = h.conversations.createConversation("che ore sono", 1_000L)
    assertNotNull(h.ask(cid, "che ore sono?").answer)
    h.settle()
    assertTrue(h.conversations.isUtilityOnly(cid))
    assertEquals(0, h.titleCalls())
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("La batteria e' all'80%."), HistoryHarness.finish())
      else HistoryHarness.toolCall("batteria", "{}")
    }
    assertNotNull(h.ask(cid, "secondo te la batteria mi basta fino a stasera?").answer)
    h.settle()
    val run = h.conversations.observeRuns(cid).first().last()
    assertEquals(listOf("batteria"), run.tools.map { it.name })
    assertTrue("lo strumento e' riuscito davvero (R-4)", run.tools.single().ok)
    // Una risposta del modello: in cronologia con tutta la storia, e il titolo arriva adesso.
    assertFalse(h.conversations.isUtilityOnly(cid))
    assertEquals(listOf(cid), h.conversations.observeConversations().first().map { it.id })
    assertEquals(cid, h.conversations.latest()?.id)
    assertEquals(1, h.titleCalls())
    assertEquals("Titolo di prova", h.conversations.conversation(cid)!!.title)
    assertEquals("che ore sono?", h.conversations.observeMessages(cid).first().first().text)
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

  private fun runtimeOn(h: HistoryHarness): AssistantRuntime {
    val selection = mockk<ModelSelection>(relaxed = true).also {
      every { it.state } returns MutableStateFlow(ModelPickerState())
      every { it.activeAttempt } returns MutableStateFlow(null)
    }
    return AssistantRuntime(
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
  }

  /** «Nuova chat», l'uscita e un altro avvio dell'app: la chat di soli comandi resta su disco, e cercandola si trova. */
  @Test fun commandChatSurvivesLeavingAndRestart() = runBlocking {
    val h = HistoryHarness(context, database("utility-resta.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    val cid = h.conversations.createConversation("che ore sono", 1_000L)
    assertNotNull(h.ask(cid, "che ore sono?").answer)
    h.settle()
    h.engine.dropTemporary()
    val runtime = runtimeOn(h)
    try {
      kotlinx.coroutines.withTimeout(10_000) { runtime.preflight(AssistantRequest(null, "prova", AskMode.TEXT)) }
      runtime.selectConversation(cid)
      runtime.selectConversation(null)
      assertEquals(2, h.conversations.observeMessages(cid).first().size)
      assertEquals(listOf(cid), h.conversations.observeUtilityChatIds().first())
      assertEquals(setOf(cid), h.conversations.search("ore").map { it.conversationId }.toSet())
    } finally {
      runtime.scope.cancel()
    }
  }

  /** La prova si scrive solo per un comando riuscito: gli altri si vedono in cronologia. */
  @Test fun onlySuccessfulCommandsAreUnlisted() = runBlocking {
    var outcome = ToolOutcome.ACCEPTED
    val timer = object : AiTool<PampaiToolContext> {
      override val name = "timer_crea"
      override val group = PampaiGroup.ARIA
      override val description = "Timer inventato"
      override val parameters = Schema.obj(mapOf("durata" to Schema.str("durata"), "etichetta" to Schema.str("etichetta")))
      override val isAction = true
      override suspend fun run(args: JsonObject, ctx: PampaiToolContext) =
        ToolOutput("esito inventato", result = ToolResultDetails(outcome, error = ToolError("prova", "non riuscito").takeIf { outcome == ToolOutcome.ERROR }))
    }
    val registry = ToolRegistry<PampaiToolContext>(listOf(TracedTool(timer)), listOf(PampaiGroup.ARIA))
    val holder = mockk<RegistryHolder>().also {
      every { it.catalog } returns MutableStateFlow(MountedCatalog(registry, ariaRouter(registry), summaryOf(registry), emptyList(), emptySet()))
    }
    val h = HistoryHarness(context, database("utility-esiti.db"), scope, holder = holder)
    h.pampai = PampaiSettings(quickCommands = true)
    ToolOutcome.entries.forEach { tried ->
      outcome = tried
      val cid = h.newChat()
      assertNotNull(h.ask(cid, "timer di 5 minuti per le uova sode").answer)
      assertEquals("$tried", tried == ToolOutcome.ACCEPTED || tried == ToolOutcome.COMPLETED, h.conversations.isUtilityOnly(cid))
    }
    assertTrue("nessuna di queste passa dal modello", h.streamRequests.isEmpty())
  }

  /** I nomi di tutti i giorni di quattro app: si aprono da sole se sono installate, se no la frase va all'IA. */
  @Test fun everydayAppNamesOpenWithoutTheModel() = runBlocking {
    val h = HistoryHarness(context, database("utility-app.db"), scope)
    h.pampai = PampaiSettings(quickCommands = true)
    h.ai = h.ai.copy(actionsEnabled = true)
    val packages = shadowOf(context.packageManager)
    val apps = mapOf("Apri Google Maps" to "com.google.android.apps.maps", "apri google chrome" to "com.android.chrome",
      "Apri Samsung Internet" to "com.sec.android.app.sbrowser", "aprimi il Play Store" to "com.android.vending")
    assertNotNull(h.ask(h.newChat(), "Apri Google Maps").answer)
    assertEquals("non installata: decide il modello", 1, h.streamRequests.size)
    for ((question, app) in apps) {
      val component = ComponentName(app, "$app.Inventata")
      packages.addActivityIfNotPresent(component)
      packages.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
      assertNotNull(question, h.ask(h.newChat(), question).answer)
      assertEquals(question, app, shadowOf(context as Application).nextStartedActivity?.component?.packageName)
    }
    assertEquals("nessuna di queste passa dal modello", 1, h.streamRequests.size)
  }
}
