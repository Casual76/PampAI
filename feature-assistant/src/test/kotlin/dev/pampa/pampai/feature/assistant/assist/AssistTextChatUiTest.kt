package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_TEXT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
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
 * F12.pampai.4c · UI delle chat di testo del protocollo 5 in PampAI:
 * - `FromAppsScreen` con voci v3 + chat file v4 + chat testo v5 (card «Chat di testo · N domande», mai «Senza copia»,
 *   dialoghi senza «copie dei file» quando ci sono solo chat di testo);
 * - `AssistFileChatRoute` / `AssistFileChatViewModel` per chat di testo (titolo, sottotitolo `"Chat · …"`, placeholder
 *   `"Continua la chat…"`, assenza di disclosure/pages/model-switch/expired, nessuna chiamata a `PampaiAssistFileModels`,
 *   invio, `failureText(NotReady, isText = true)` e conferma «Elimina chat»);
 * - `AssistChatLinkViewModel.ready` apre le chat di testo pronte (`OPEN_ASSIST_CHAT`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistTextChatUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun fileChat() = AssistChatEntity(
    chatId = "chatFileArchive001",
    owner = "dev.pampa.archive",
    ready = true,
    createdAtMillis = 1_000L,
    text = false,
    filePath = "/data/finto/kept/file01.bin",
    fileName = "contratto-finto.pdf",
    fileType = "application/pdf",
    fileForm = AiAssistFileForm.Original,
    fileMime = "application/pdf",
    fileBytes = 24_000L,
    fileUntilMillis = 9_000_000L,
    questions = 1,
    lastAtMillis = 3_000L,
  )

  private fun textChat(
    id: String = "chatTestoTastiera01",
    title: String? = "Come scrivere una email formale",
    untrusted: Boolean = false,
    ready: Boolean = true,
  ) = AssistChatEntity(
    chatId = id,
    owner = AiAssistPolicy.KeyboardPackage,
    ready = ready,
    createdAtMillis = 2_000L,
    text = true,
    untrusted = untrusted,
    sourceKind = ASSIST_SOURCE_TEXT,
    title = title,
    questions = 2,
    lastAtMillis = 6_000L,
    lastQuestion = "Come scrivo un'email formale per un cliente?",
  )

  private val textTurns = listOf(
    AssistChatTurnEntity(id = 1, chatId = "chatTestoTastiera01", seq = 1, createdAtMillis = 2_000L, origin = "app", question = "Come scrivo un'email formale?", answer = "Inizia con un saluto cordiale.", outcome = "done", untrusted = false, fence = null),
    AssistChatTurnEntity(id = 2, chatId = "chatTestoTastiera01", seq = 2, createdAtMillis = 4_000L, origin = "pampai", question = "Aggiungi una chiusura?", answer = "Cordiali saluti.", outcome = "done", untrusted = false, fence = null),
  )

  @Test
  fun fromAppsShowsV3FileAndTextChats() {
    val opened = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val v3Entry = AiAssistHistoryEntry(
      requestId = "req-v3-notes", app = "dev.pampa.pampanotes", appName = "Pampa Notes", atMillis = 5_000L, kind = "answer", style = null,
      question = "Domanda v3 da Notes", inputChars = 19, pageTitle = null, answer = "Risposta v3", receipts = emptyList(),
      outcome = AiAssistHistoryEntry.OutcomeDone, pageAddress = null, origin = "foreground", untrusted = false,
    )
    val summaries = fileChatSummaries(listOf(fileChat(), textChat()), now = 4_000L)
    assertEquals(2, summaries.size)
    val textSummary = summaries.first { it.chatId == "chatTestoTastiera01" }
    assertTrue(textSummary.isText)
    assertEquals("Come scrivere una email formale", textSummary.fileName)
    assertFalse(textSummary.fileActive)
    assertFalse(textSummary.fileExpired)

    val kbGroup = FromAppsGroup(
      app = AiAssistPolicy.KeyboardPackage,
      label = "Fluid Keyboard",
      entries = emptyList(),
      chats = summaries.filter { it.app == AiAssistPolicy.KeyboardPackage },
    )
    val archiveGroup = FromAppsGroup(
      app = "dev.pampa.archive",
      label = "Pampa Archive",
      entries = emptyList(),
      chats = summaries.filter { it.app == "dev.pampa.archive" },
    )
    val notesGroup = FromAppsGroup(
      app = "dev.pampa.pampanotes",
      label = "Pampa Notes",
      entries = listOf(v3Entry),
      chats = emptyList(),
    )

    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsScreen(
            search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
            groups = listOf(kbGroup, notesGroup, archiveGroup),
            diagnostics = emptyList(),
            onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
            onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
            onOpenChat = { opened += it }, onDeleteChat = { deleted += it },
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }

    rule.onAllNodesWithText("Come scrivere una email formale").onFirst().assertExists()
    rule.onNodeWithText("Chat di testo · 2 domande").assertExists()
    rule.onAllNodesWithText("Senza copia", substring = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onNodeWithText("Domanda v3 da Notes").assertExists()
    rule.onNodeWithText("contratto-finto.pdf").assertExists()

    // Tap apre la chat di testo
    rule.onNodeWithTag("from-apps-chat-chatTestoTastiera01").performClick()
    rule.runOnIdle { assertEquals(listOf("chatTestoTastiera01"), opened) }

    // Dialogo elimina chat di testo non cita copie di file
    rule.onNodeWithTag("from-apps-chat-delete-chatTestoTastiera01").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("copia del file", substring = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodesWithText("Elimina chat").onFirst().performClick()
    rule.runOnIdle { assertEquals(listOf("chatTestoTastiera01"), deleted) }

    // Dialogo «Togli app» su un'app con sole chat di testo non cita «copie dei file»
    rule.onNodeWithTag("from-apps-delete-app-${AiAssistPolicy.KeyboardPackage}").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("copie dei file", substring = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodesWithText("chat di testo", substring = true, useUnmergedTree = true).onFirst().assertExists()
  }

  @Test
  fun textChatRouteHidesFileUiAndSends() {
    val fileModelQueries = AtomicInteger()
    val sentQuestions = mutableListOf<String>()
    val deletedChats = mutableListOf<String>()
    val host = PampaiAssistHosting.build(
      context = ApplicationProvider.getApplicationContext(),
      executor = { _, _ -> },
      history = null,
      ready = { ReadyState(true) },
      devBuild = true,
    )
    val rows = MutableStateFlow<AssistChatEntity?>(textChat())
    val vm = AssistFileChatViewModel(
      chatId = "chatTestoTastiera01",
      context = ApplicationProvider.getApplicationContext(),
      hostProvider = { host },
      chatFlow = rows,
      turnsFlow = flowOf(textTurns),
      ask = { _, q, _, _ ->
        sentQuestions += q
        AssistFileChatService.Outcome.Done("Fatto.")
      },
      check = {
        fileModelQueries.incrementAndGet()
        AiAssistError(AiAssistError.FileNeedsText)
      },
      setToolsEnabled = { _, _ -> true },
      deleteChat = { id ->
        deletedChats += id
        rows.value = null
        true
      },
      costOf = {
        fileModelQueries.incrementAndGet()
        "paid"
      },
      modelNameOf = {
        fileModelQueries.incrementAndGet()
        "Modello file"
      },
    )

    // Mapping di AssistFileChatUi per chat di testo
    val ui = assistFileChatUi(textChat(), textTurns, appLabel = "Fluid Keyboard")
    assertTrue(ui.isText)
    assertEquals("Come scrivere una email formale", ui.fileName)
    assertNull(ui.facts)
    assertNull(ui.pages)
    assertFalse(ui.fileExpired)
    assertEquals(
      "Aria non è pronta: controlla le chiavi nelle impostazioni.",
      AssistFileChatViewModel.failureText(AiAssistError.NotReady, isText = true),
    )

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

    rule.waitUntil(5_000) { vm.state.value.fileName == "Come scrivere una email formale" }
    rule.waitForIdle()
    assertEquals("refresh() non interroga PampaiAssistFileModels per chat testo", 0, fileModelQueries.get())
    assertNull(vm.state.value.switchReason)

    rule.onAllNodesWithText("Come scrivere una email formale").onFirst().assertExists()
    rule.onNodeWithText("Chat · ", substring = true).assertExists()
    rule.onAllNodesWithText("Continua la chat…", substring = true, useUnmergedTree = true).onFirst().assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_PAGES_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_SWITCH_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_EXPIRED_TAG).assertDoesNotExist()
    // QA Tab S9: l'avviso strumenti della chat di testo NON cita alcun file.
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_TAG).assertExists()
    rule.onAllNodesWithText("Questa chat è iniziata in ", substring = true, useUnmergedTree = true).onFirst().assertExists()
    rule.onAllNodesWithText("file", substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)

    // Invio domanda
    rule.onNode(hasSetTextAction()).performTextInput("Riscrivi il finale")
    rule.onNodeWithTag(ASSIST_CHAT_SEND_TAG).performClick()
    rule.waitUntil(5_000) { sentQuestions.isNotEmpty() }
    assertEquals(listOf("Riscrivi il finale"), sentQuestions)

    // Elimina chat: dialogo specifico senza citare copie di file
    rule.onNode(hasTestTag(ASSIST_CHAT_LIST_TAG)).performScrollToNode(hasTestTag(ASSIST_CHAT_DELETE_TAG))
    rule.onNodeWithTag(ASSIST_CHAT_DELETE_TAG).performSemanticsAction(SemanticsActions.OnClick)
    rule.waitForIdle()
    rule.onNodeWithText("Toglie da PampAI questa chat e le sue domande.").assertExists()
    rule.onNodeWithText("Elimina").performSemanticsAction(SemanticsActions.OnClick)
    rule.waitUntil(5_000) { deletedChats.isNotEmpty() }
    assertEquals(listOf("chatTestoTastiera01"), deletedChats)
  }

  @Test
  fun chatLinkAllowsReadyTextChat() = runBlocking {
    val store = mockk<AssistChatStore>()
    coEvery { store.chat("textReady01") } returns textChat(id = "textReady01", ready = true)
    coEvery { store.chat("textPending02") } returns textChat(id = "textPending02", ready = false)
    coEvery { store.chat("inesistente") } returns null
    val vm = AssistChatLinkViewModel(store)
    assertTrue("chat di testo pronta apribile da OPEN_ASSIST_CHAT", vm.ready("textReady01"))
    assertFalse("chat di testo non pronta rifiutata", vm.ready("textPending02"))
    assertFalse("chat inesistente rifiutata", vm.ready("inesistente"))
  }
}
