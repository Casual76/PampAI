package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.19 · Le conversazioni importate da ClasseViva (`assist_import`) nella UI di PampAI:
 * - «Dalle app» ([FromAppsScreen]): titolo, «Chat importata · N domande», «1 chat importata» nel sottotitolo e nel
 *   gruppo, nessuna parola «file» nella card e nelle conferme (elimina, «Togli app», «Svuota tutto»); il tocco apre la
 *   chat, «Elimina chat» la toglie;
 * - la chat ([AssistFileChatRoute] col suo ViewModel): «Chat importata · ClasseViva Expressive», l'avviso degli
 *   strumenti (spenti di serie) senza «file», nessun componente dei file, il turno `Assistant` orfano senza la riga vuota
 *   della domanda, il turno dall'app e quello scritto in PampAI leggibili.
 *
 * Dati inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistImportUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun importedChat(title: String? = "Compiti finti di matematica", lastQuestion: String? = "Ripassiamo insieme?") = AssistChatEntity(
    chatId = CHAT,
    owner = CLASSEVIVA,
    ready = true,
    createdAtMillis = 1_000L,
    text = true,
    untrusted = false,
    sourceKind = ASSIST_SOURCE_IMPORT,
    title = title,
    toolsEnabled = false,
    questions = 3,
    lastAtMillis = 9_000L,
    lastQuestion = lastQuestion,
    lastAnswer = "Certo, partiamo dalle frazioni finte.",
    lastOutcome = "done",
  )

  private val turns = listOf(
    AssistChatTurnEntity(id = 1, chatId = CHAT, seq = 1, createdAtMillis = 1_000L, origin = "app", question = "", answer = "Ciao! Sono l'assistente finto della scuola.", outcome = "done", untrusted = false, fence = null),
    AssistChatTurnEntity(id = 2, chatId = CHAT, seq = 2, createdAtMillis = 2_000L, origin = "app", question = "Quando c'è la verifica finta?", answer = "Giovedì, per finta.", outcome = "done", untrusted = false, fence = null),
    AssistChatTurnEntity(id = 3, chatId = CHAT, seq = 3, createdAtMillis = 3_000L, origin = "pampai", question = "Ripassiamo insieme?", answer = "Certo, partiamo dalle frazioni finte.", outcome = "done", untrusted = false, fence = null),
  )

  @Test
  fun fromAppsShowsImportedChatWithoutFiles() {
    val summaries = fileChatSummaries(listOf(importedChat()), now = 5_000L)
    val summary = summaries.single()
    assertTrue(summary.isImported)
    assertTrue(summary.isText)
    assertFalse(summary.fileActive)
    assertEquals("Compiti finti di matematica", summary.fileName)
    // Senza titolo e senza domande dell'utente: «Chat importata».
    assertEquals("Chat importata", fileChatSummaries(listOf(importedChat(title = null, lastQuestion = ""))).single().fileName)
    assertEquals("la chat importata", fromAppsWhat(0, 0, 0, 1))
    assertEquals("la chat di testo e le 2 chat importate", fromAppsWhat(0, 0, 1, 2))

    val opened = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val deletedApps = mutableListOf<String>()
    var cleared = false
    val group = FromAppsGroup(app = CLASSEVIVA, label = "ClasseViva Expressive", entries = emptyList(), chats = summaries)
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsScreen(
            search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
            groups = listOf(group),
            diagnostics = emptyList(),
            onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
            onDeleteEntry = {}, onDeleteApp = { deletedApps += it }, onClearAll = { cleared = true },
            onOpenChat = { opened += it }, onDeleteChat = { deleted += it },
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }

    rule.onAllNodesWithText("Compiti finti di matematica").onFirst().assertExists()
    rule.onNodeWithText("Chat importata · 3 domande").assertExists()
    // Il sottotitolo di FluidScreen sta sia nell'intestazione grande sia nella barra compatta.
    rule.onAllNodesWithText("1 chat importata da 1 app.").onFirst().assertExists()
    rule.onNodeWithText("1 chat importata").assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodesWithText("Chat di testo", substring = true, useUnmergedTree = true).assertCountEquals(0)

    rule.onNodeWithTag("from-apps-chat-$CHAT").performClick()
    rule.runOnIdle { assertEquals(listOf(CHAT), opened) }

    // Elimina: la conferma parla della chat importata, mai di file.
    rule.onNodeWithTag("from-apps-chat-delete-$CHAT").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Toglie da PampAI questa chat importata e le sue domande.", substring = true).assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodesWithText("Elimina chat").onFirst().performClick()
    rule.runOnIdle { assertEquals(listOf(CHAT), deleted) }

    // «Togli app»: la chat importata, senza le copie dei file.
    rule.onNodeWithTag("from-apps-delete-app-$CLASSEVIVA").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Cancella la chat importata di ClasseViva Expressive", substring = true).assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onNodeWithText("Togli cronologia").performClick()
    rule.runOnIdle { assertEquals(listOf(CLASSEVIVA), deletedApps) }

    // «Svuota tutto»: la chat importata di tutte le app, mai file.
    rule.onNodeWithContentDescription("Svuota tutto").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Cancella la chat importata di tutte le app", substring = true).assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onNodeWithText("Svuota tutto").performClick()
    rule.runOnIdle { assertTrue(cleared) }
  }

  @Test
  fun importedChatScreenHasNoFileParts() {
    val fileQueries = AtomicInteger()
    val tools = CopyOnWriteArrayList<Boolean>()
    val deleted = CopyOnWriteArrayList<String>()
    val host = PampaiAssistHosting.build(
      context = ApplicationProvider.getApplicationContext(),
      executor = { _, _ -> },
      history = null,
      ready = { ReadyState(true) },
      devBuild = true,
    )
    val rows = MutableStateFlow<AssistChatEntity?>(importedChat())
    val vm = AssistFileChatViewModel(
      chatId = CHAT,
      context = ApplicationProvider.getApplicationContext(),
      hostProvider = { host },
      chatFlow = rows,
      saved = SavedStateHandle(),
      turnsFlow = flowOf(turns),
      ask = { _, _, _, _ -> AssistFileChatService.Outcome.Done("Fatto.") },
      check = {
        fileQueries.incrementAndGet()
        null
      },
      setToolsEnabled = { _, on ->
        tools += on
        rows.value = rows.value?.copy(toolsEnabled = on)
        true
      },
      deleteChat = { id ->
        deleted += id
        rows.value = null
        true
      },
      costOf = {
        fileQueries.incrementAndGet()
        null
      },
      modelNameOf = {
        fileQueries.incrementAndGet()
        null
      },
      isTextChat = { true },
    )

    val ui = assistFileChatUi(importedChat(), turns, appLabel = "ClasseViva Expressive")
    assertTrue(ui.isImported)
    assertTrue(ui.isText)
    assertNull(ui.facts)
    assertFalse(ui.toolsOn)
    assertEquals("Chat importata", assistFileChatUi(importedChat(title = null, lastQuestion = null), turns, "ClasseViva Expressive").fileName)

    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          AssistFileChatRoute(onBack = {}, viewModel = vm)
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }

    rule.waitUntil(5_000) { vm.state.value.fileName == "Compiti finti di matematica" }
    rule.waitForIdle()
    assertTrue(vm.state.value.isImported)
    assertEquals("nessuna domanda al modello dei file", 0, fileQueries.get())

    rule.onAllNodesWithText("Chat importata · ClasseViva Expressive").onFirst().assertExists()
    rule.onAllNodesWithText("Continua la chat…", substring = true, useUnmergedTree = true).onFirst().assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_PAGES_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_SWITCH_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_EXPIRED_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_LOCKED_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_TAG).assertExists()
    rule.onAllNodesWithText("Questa chat è iniziata in ClasseViva Expressive", substring = true, useUnmergedTree = true).onFirst().assertExists()
    rule.onAllNodesWithText("Accendi gli strumenti", useUnmergedTree = true).onFirst().assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)

    // Il turno `Assistant` orfano: la risposta, senza la riga vuota della domanda.
    rule.onNodeWithText("Ciao! Sono l'assistente finto della scuola.").assertExists()
    rule.onAllNodes(hasAnyAncestor(hasTestTag("assist-chat-turn-1")) and hasText(""), useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodes(hasAnyAncestor(hasTestTag("assist-chat-turn-1")) and hasText("Da ClasseViva Expressive"), useUnmergedTree = true).assertCountEquals(1)
    // Il turno dall'app e quello scritto in PampAI.
    rule.onNodeWithText("Quando c'è la verifica finta?").assertExists()
    rule.onNode(hasTestTag(ASSIST_CHAT_LIST_TAG)).performScrollToNode(hasTestTag("assist-chat-turn-3"))
    rule.onNodeWithText("Ripassiamo insieme?").assertExists()
    rule.onAllNodes(hasAnyAncestor(hasTestTag("assist-chat-turn-3")) and hasText("In PampAI"), useUnmergedTree = true).assertCountEquals(1)
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)

    // Gli strumenti si accendono solo a richiesta e la schermata aggiorna lo stato (Sol #11).
    rule.onNode(hasTestTag(ASSIST_CHAT_LIST_TAG)).performScrollToNode(hasTestTag(ASSIST_CHAT_TOOLS_TAG))
    rule.onAllNodesWithText("Accendi gli strumenti", useUnmergedTree = true).onFirst().performClick()
    rule.waitUntil(5_000) { tools.isNotEmpty() && vm.state.value.toolsOn }
    assertEquals(listOf(true), tools.toList())
    rule.waitUntil(5_000) { rule.onAllNodesWithText("Gli strumenti sono accesi", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    rule.onAllNodesWithText("Spegni", useUnmergedTree = true).onFirst().assertExists()

    // Elimina chat: la conferma delle chat di testo, senza file.
    rule.onNodeWithContentDescription("Elimina chat").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Toglie da PampAI questa chat e le sue domande.").assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onNodeWithText("Elimina").performSemanticsAction(SemanticsActions.OnClick)
    rule.waitUntil(5_000) { deleted.isNotEmpty() }
    assertEquals(listOf(CHAT), deleted.toList())
  }

  @Test
  fun uiModelsToStringHideSecrets() {
    val summary = FromAppsFileChat(
      chatId = "SENT-CHAT-ID", app = "SENT-APP-PKG", fileName = "SENT-TITOLO",
      questions = 2, lastAtMillis = 100L, fileActive = false, fileExpired = false,
      untrusted = false, isText = true, isImported = true,
    )
    val turn = AssistFileChatTurnUi(
      seq = 1, fromApp = true, question = "SENT-DOMANDA", answer = "SENT-RISPOSTA",
      outcome = "SENT-ESITO", atMillis = 100L,
    )
    val detail = AssistFileChatUi(
      chatId = "SENT-CHAT-ID", app = "SENT-APP-PKG", appLabel = "SENT-APP-LABEL",
      fileName = "SENT-TITOLO", turns = listOf(turn), streaming = "SENT-STREAM",
      error = "SENT-ERRORE", notice = "SENT-AVVISO", asking = "SENT-INCORSO", returned = "SENT-TORNATA", isText = true, isImported = true,
    )
    val combined = listOf(summary.toString(), turn.toString(), detail.toString()).joinToString("\n")
    listOf(
      "SENT-CHAT-ID", "SENT-APP-PKG", "SENT-APP-LABEL", "SENT-TITOLO",
      "SENT-DOMANDA", "SENT-RISPOSTA", "SENT-ESITO", "SENT-STREAM", "SENT-ERRORE", "SENT-AVVISO", "SENT-INCORSO", "SENT-TORNATA",
    ).forEach { sentinel ->
      assertFalse("SEC-35: $sentinel non deve comparire in $combined", sentinel in combined)
    }
  }

  @Test
  fun clearAllGuardBlocksDuringHistory() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val host = PampaiAssistHosting.build(context, { _, _ -> }, null, { ReadyState(true) }, devBuild = true)
    val guardDepth = AtomicInteger(0)
    val depthDuringHistoryClear = AtomicInteger(-1)
    val depthDuringChatsClear = AtomicInteger(-1)
    val inClear = java.util.concurrent.CountDownLatch(1)
    val releaseClear = java.util.concurrent.CountDownLatch(1)
    val done = java.util.concurrent.CountDownLatch(1)
    val history = io.mockk.mockk<dev.pampa.pampai.core.assistant.assist.AssistHistoryStore>(relaxed = true) {
      io.mockk.every { observeItems() } returns flowOf(emptyList())
      io.mockk.every { diagnostics } returns MutableStateFlow(emptyList())
      io.mockk.coEvery { clear() } coAnswers {
        depthDuringHistoryClear.set(guardDepth.get())
        inClear.countDown()
        assertTrue(releaseClear.await(5, java.util.concurrent.TimeUnit.SECONDS))
      }
    }
    val revocations = io.mockk.mockk<dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator>(relaxed = true)
    val vm = FromAppsViewModel(
      context = context,
      hostProvider = { host },
      historyStore = history,
      revocations = revocations,
      chats = flowOf(emptyList()),
      deleteChat = { false },
      deleteAllChats = { depthDuringChatsClear.set(guardDepth.get()) },
      beginAllClear = { guardDepth.incrementAndGet() },
      endAllClear = {
        guardDepth.decrementAndGet()
        done.countDown()
      },
    )
    vm.clearAll()
    assertTrue("clearAll deve entrare in historyStore.clear", inClear.await(5, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals("guardia globale gia' attiva durante historyStore.clear()", 1, depthDuringHistoryClear.get())
    assertEquals("guardia globale ancora attiva finche' clear() e' fermo", 1, guardDepth.get())
    releaseClear.countDown()
    assertTrue("endAllClear deve completare", done.await(5, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals("guardia globale attiva anche durante deleteAllChats()", 1, depthDuringChatsClear.get())
    assertEquals("guardia globale azzerata alla fine", 0, guardDepth.get())
  }

  private companion object {
    const val CHAT = "chatImportClasseViva01"
    const val CLASSEVIVA = "dev.antigravity.classevivaexpressive"
  }
}
