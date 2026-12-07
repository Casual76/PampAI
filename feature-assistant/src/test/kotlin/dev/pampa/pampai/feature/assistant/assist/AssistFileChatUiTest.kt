package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.aiui.chat.FluidAssistSwitchReason
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.feature.assistant.EntryNavigationEffect
import dev.pampa.pampai.feature.assistant.EntryRequest
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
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
 * F12.pampai.4b · La chat dei file in PampAI coi componenti 4.0 dell'engine:
 * - «Dalle app» con le voci del protocollo 3 **e** le chat dei file (nome, domande, copia attiva o scaduta, «Non fidata»,
 *   apri ed elimina con conferma);
 * - la pagina della chat: «Cosa vede Aria» (`FluidAssistFileDisclosure`), la pillola delle pagine, gli strumenti spenti
 *   di serie (`FluidAssistToolsNotice`) e bloccati in una chat non fidata, `FluidAssistFileModelSwitch` quando il modello
 *   non legge la chat, «Da <app>» e «In PampAI», la copia scaduta, il compositore e la fila;
 * - `OPEN_ASSIST_CHAT`: la chat pronta si apre, un nome che non c'e' porta alla home.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistFileChatUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun chat(
    untrusted: Boolean = false,
    removed: Boolean = false,
    tools: Boolean = false,
  ) = AssistChatEntity(
    chatId = "chatFintaArchive0001",
    owner = "dev.pampa.archive",
    ready = true,
    createdAtMillis = 1_000L,
    untrusted = untrusted,
    toolsEnabled = tools,
    filePath = if (removed) null else "/data/finto/kept/AbcInventato01.bin",
    fileName = "bilancio-finto.pdf",
    fileType = "application/pdf",
    fileForm = if (removed) null else AiAssistFileForm.Original,
    fileMime = if (removed) null else "application/pdf",
    fileBytes = if (removed) null else 48_000L,
    filePageFrom = if (removed) null else 3,
    filePageTo = if (removed) null else 6,
    filePageOf = if (removed) null else 12,
    fileUntilMillis = if (removed) null else 9_000_000L,
    fileRemovedAtMillis = if (removed) 8_000_000L else null,
    questions = 2,
    lastAtMillis = 5_000L,
  )

  private val turns = listOf(
    AssistChatTurnEntity(id = 1, chatId = "chatFintaArchive0001", seq = 1, createdAtMillis = 2_000L, origin = "app", question = "Di cosa parla il bilancio inventato?", answer = "Delle spese finte.", outcome = "done", untrusted = false, fence = null),
    AssistChatTurnEntity(id = 2, chatId = "chatFintaArchive0001", seq = 2, createdAtMillis = 3_000L, origin = "pampai", question = "E il totale inventato?", answer = "Quarantadue euro finti.", outcome = "done", untrusted = false, fence = null),
  )

  private fun show(state: AssistFileChatUi, onSend: (String) -> Unit = {}, onTools: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}) {
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          AssistFileChatScreen(state = state, onBack = {}, onSend = onSend, onToolsChange = onTools, onDelete = onDelete)
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
  }

  private fun scrollTo(tag: String) {
    rule.onNode(hasTestTag(ASSIST_CHAT_LIST_TAG)).performScrollToNode(hasTestTag(tag))
  }

  @Test
  fun mapsEntityToChatState() {
    val state = assistFileChatUi(chat(), turns, appLabel = "Pampa Archive", keepDays = 30, cost = "free")
    val facts = state.facts!!
    assertEquals("bilancio-finto.pdf", facts.name)
    assertTrue(facts.original && facts.pdf)
    assertEquals(3..6, facts.pages)
    assertEquals(12, facts.pageCount)
    assertEquals(3..6, state.pages)
    assertFalse(state.fileExpired)
    assertEquals(listOf(true, false), state.turns.map { it.fromApp })
    val expired = assistFileChatUi(chat(removed = true), turns, appLabel = "Pampa Archive")
    assertTrue(expired.fileExpired)
    assertNull(expired.facts)
    assertEquals(FluidAssistSwitchReason.NeedsText to null, switchOf(AiAssistError(AiAssistError.FileNeedsText)))
    assertEquals(FluidAssistSwitchReason.NoReader to null, switchOf(AiAssistError(AiAssistError.FileNoReader)))
    assertEquals(FluidAssistSwitchReason.Pages to 40, switchOf(AiAssistError(AiAssistError.FilePages, pages = 40)))
    assertNull(switchOf(null))
    val summary = fileChatSummaries(listOf(chat(untrusted = true), chat(removed = true).copy(chatId = "chatFintaArchive0002"), chat().copy(chatId = "chatInAttesaFinta03", ready = false))).associateBy { it.chatId }
    assertEquals(setOf("chatFintaArchive0001", "chatFintaArchive0002"), summary.keys)
    assertTrue(summary.getValue("chatFintaArchive0001").untrusted)
    assertTrue(summary.getValue("chatFintaArchive0001").fileActive)
    assertTrue(summary.getValue("chatFintaArchive0002").fileExpired)
  }

  @Test
  fun fromAppsListsEntriesAndFileChats() {
    val opened = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val entry = AiAssistHistoryEntry(
      requestId = "req-v3-finta", app = "dev.pampa.archive", appName = "Pampa Archive", atMillis = 4_000L, kind = "answer", style = null,
      question = "Domanda v3 inventata", inputChars = 19, pageTitle = null, answer = "Risposta v3 inventata", receipts = emptyList(),
      outcome = AiAssistHistoryEntry.OutcomeDone, pageAddress = null, origin = "foreground", untrusted = false,
    )
    val group = FromAppsGroup(
      app = "dev.pampa.archive",
      label = "Pampa Archive",
      entries = listOf(entry),
      chats = fileChatSummaries(listOf(chat(untrusted = true))),
    )
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsScreen(
            groups = listOf(group), diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
            onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
            onOpenChat = { opened += it }, onDeleteChat = { deleted += it },
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
    rule.onNodeWithText("Domanda v3 inventata").assertExists()
    rule.onNodeWithText("bilancio-finto.pdf").assertExists()
    rule.onNodeWithText("2 domande", substring = true).assertExists()
    rule.onNodeWithText("Copia attiva", substring = true).assertExists()
    rule.onNodeWithTag("from-apps-chat-untrusted-chatFintaArchive0001", useUnmergedTree = true).assertExists()
    rule.onNodeWithTag("from-apps-chat-chatFintaArchive0001").performClick()
    rule.runOnIdle { assertEquals(listOf("chatFintaArchive0001"), opened) }
    rule.onNodeWithTag("from-apps-chat-delete-chatFintaArchive0001").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("Elimina chat").onFirst().performClick()
    rule.runOnIdle { assertEquals(listOf("chatFintaArchive0001"), deleted) }
  }

  @Test
  fun chatShowsFactsPagesAndToolsOff() {
    val tools = mutableListOf<Boolean>()
    show(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive", cost = "free"), onTools = { tools += it })
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertExists()
    rule.onNodeWithText("Cosa vede Aria", substring = true).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_PAGES_TAG).assertExists()
    rule.onNodeWithText("Pagine 3–6", substring = true).assertExists()
    scrollTo(ASSIST_CHAT_TOOLS_TAG)
    rule.onNodeWithText("gli strumenti sono spenti", substring = true).assertExists()
    rule.onNodeWithText("Accendi gli strumenti").performClick()
    rule.runOnIdle { assertEquals(listOf(true), tools) }
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_LOCKED_TAG).assertDoesNotExist()
  }

  @Test
  fun untrustedChatLocksTools() {
    show(assistFileChatUi(chat(untrusted = true), turns, appLabel = "Pampa Archive"))
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_TAG).assertDoesNotExist()
    scrollTo(ASSIST_CHAT_TOOLS_LOCKED_TAG)
    rule.onNodeWithTag(ASSIST_CHAT_TOOLS_LOCKED_TAG).assertExists()
    rule.onNodeWithText("Accendi gli strumenti").assertDoesNotExist()
    rule.onAllNodesWithText("Non fidata", substring = true).onFirst().assertExists()
  }

  @Test
  fun turnsSayFromAppOrInPampai() {
    show(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive"))
    scrollTo("assist-chat-turn-2")
    rule.onNodeWithText("Da Pampa Archive").assertExists()
    rule.onNodeWithText("In PampAI").assertExists()
    rule.onNodeWithText("Quarantadue euro finti.").assertExists()
  }

  @Test
  fun expiredSwitchAndComposerWork() {
    val sent = mutableListOf<String>()
    val state = assistFileChatUi(chat(removed = true), turns, appLabel = "Pampa Archive")
      .copy(switchReason = FluidAssistSwitchReason.NeedsText)
    show(state, onSend = { sent += it })
    rule.onNodeWithTag(ASSIST_CHAT_EXPIRED_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_SWITCH_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_INPUT_TAG).assertExists()
    rule.onNode(hasSetTextAction()).performTextInput("Domanda scritta in PampAI")
    rule.onNodeWithTag(ASSIST_CHAT_SEND_TAG).performClick()
    rule.runOnIdle { assertEquals(listOf("Domanda scritta in PampAI"), sent) }
  }

  @Test
  fun queuedQuestionDisablesSend() {
    show(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive").copy(busy = true, queued = true))
    rule.onNodeWithTag(ASSIST_CHAT_QUEUED_TAG).assertExists()
    rule.onNodeWithText("In coda", substring = true).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_SEND_TAG).assertIsNotEnabled()
  }

  @Test
  fun openAssistChatEntryRoutes() {
    lateinit var nav: NavHostController
    var pending by mutableStateOf<EntryRequest?>(null)
    rule.setContent {
      nav = rememberNavController()
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) { Text("home") }
        composable(Routes.FromApps) { Text("dalle-app") }
        composable(Routes.AssistChat) { Text("chat-file") }
        composable(Routes.Settings) { Text("impostazioni") }
      }
      EntryNavigationEffect(nav, pending, onDropped = {}, resolveAssistChat = { it == "chatFintaArchive0001" })
    }
    rule.runOnIdle { pending = EntryRequest(assistChatId = "chatFintaArchive0001", assistApp = "dev.pampa.archive", stamp = 41L) }
    rule.waitForIdle()
    assertEquals(Routes.AssistChat, nav.currentDestination?.route)
    assertEquals("chatFintaArchive0001", nav.currentBackStackEntry?.arguments?.getString("chatId"))
    // Un nome che non c'e' (o non pronto): la home, senza dire altro.
    rule.runOnIdle {
      nav.navigate(Routes.Settings)
      pending = EntryRequest(assistChatId = "chatCheNonCeFinta99", assistApp = "dev.pampa.archive", stamp = 42L)
    }
    rule.waitForIdle()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    rule.onNode(hasText("home")).assertExists()
  }
}
