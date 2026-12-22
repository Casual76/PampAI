package dev.pampa.pampai.feature.assistant.assist

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.SavedStateHandle
import dev.pampa.pampai.feature.assistant.chat.AriaChatStrings
import dev.pampa.pampai.feature.assistant.chat.QuietMagnifier
import kotlinx.coroutines.awaitCancellation
import org.robolectric.annotation.GraphicsMode
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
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
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistFileChatService
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.feature.assistant.EntryNavigationEffect
import dev.pampa.pampai.feature.assistant.EntryRequest
import dev.pampa.pampai.feature.assistant.EntryRequestEffect
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.homeEntry
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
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
            search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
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

  /**
   * R38 (P-43) + Promessa 6 (M-15) · In «Dalle app» la risposta usa `FluidAssistantBubble(links = false, selectable = true)`:
   * zero `LinkAnnotation` su link Markdown e URL nudi, e il testo e' selezionabile nativamente con copia negli appunti.
   */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(shadows = [QuietMagnifier::class])
  fun answerHasNoLinksAndIsSelectable() {
    var menu: TextContextMenuDataProvider? = null
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    val session = object : TextContextMenuSession { override fun close() {} }
    val linkTurns = listOf(
      AssistChatTurnEntity(
        id = 1, chatId = "chatFintaArchive0001", seq = 1, createdAtMillis = 2_000L, origin = "pampai",
        question = "Verifica link",
        answer = "Parola **chiave** con [pagina finta](https://example.com/a) e https://example.org/b",
        outcome = "done", untrusted = true, fence = null,
      ),
    )
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides modalHost,
          LocalTextContextMenuToolbarProvider provides toolbar,
        ) {
          AssistFileChatScreen(
            state = assistFileChatUi(chat(untrusted = true, removed = true), linkTurns, appLabel = "Pampa Archive"),
            onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {},
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
    rule.waitForIdle()
    scrollTo("assist-chat-turn-1")
    val node = rule.onNode(
      hasText("Parola chiave", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
      useUnmergedTree = true,
    ).fetchSemanticsNode()
    val annotated = node.config[SemanticsProperties.Text].single()
    assertTrue("Promessa 6: zero LinkAnnotation su link Markdown e URL nudi", annotated.getLinkAnnotations(0, annotated.length).isEmpty())
    assertTrue("il Markdown resta reso (grassetto)", annotated.spanStyles.isNotEmpty())
    val layouts = mutableListOf<TextLayoutResult>()
    rule.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
    val layout = layouts.single()
    val idx = layout.layoutInput.text.text.indexOf("chiave") + 2
    val point = node.positionInRoot + layout.getBoundingBox(idx).center
    rule.onRoot().performTouchInput { longClick(point) }
    rule.waitUntil(3_000) { menu != null }
    val items = rule.runOnIdle { menu!!.data().components.filterIsInstance<TextContextMenuItem>() }
    rule.runOnIdle { items.single { it.label.equals("Copia", true) || it.label.equals("Copy", true) }.onClick(session) }
    rule.waitForIdle()
    val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    assertEquals("chiave", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
  }

  @Test
  fun expiredSwitchAndComposerWork() {
    val sent = mutableListOf<String>()
    val state = assistFileChatUi(chat(removed = true), turns, appLabel = "Pampa Archive")
      .copy(switchReason = FluidAssistSwitchReason.NeedsText)
    show(state, onSend = { sent += it })
    scrollTo(ASSIST_CHAT_EXPIRED_TAG)
    rule.onNodeWithTag(ASSIST_CHAT_EXPIRED_TAG).assertExists()
    scrollTo(ASSIST_CHAT_SWITCH_TAG)
    rule.onNodeWithTag(ASSIST_CHAT_SWITCH_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ASSIST_CHAT_INPUT_TAG).assertExists()
    rule.onNodeWithTag(SEND).assertIsNotEnabled()
    rule.onNode(hasSetTextAction()).performTextInput("Domanda scritta in PampAI")
    rule.onNodeWithTag(SEND).performClick()
    rule.runOnIdle { assertEquals(listOf("Domanda scritta in PampAI"), sent) }
  }

  /** In fila dietro un'altra domanda: si puo' fermare, e intanto si scrive. */
  @Test
  fun queuedQuestionOffersStop() {
    show(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive").copy(busy = true, queued = true))
    rule.onNodeWithTag(ASSIST_CHAT_QUEUED_TAG).assertExists()
    rule.onNodeWithText("In coda", substring = true).assertExists()
    rule.onNodeWithContentDescription(AriaChatStrings.stop).assertHasClickAction()
    rule.onNode(hasSetTextAction()).performTextInput("La prossima")
    rule.onNode(hasSetTextAction()).assertTextContains("La prossima")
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

  // ── Correzioni giro 1 (L1, L7, L11) ──────────────────────────────────────────────────────────────────────

  /** Il ViewModel vero della pagina, con il registro, il servizio e il modello finti. */
  private fun viewModel(
    rows: MutableStateFlow<AssistChatEntity?>,
    check: suspend (String) -> AiAssistError? = { null },
    deleteChat: suspend (String) -> Boolean = { true },
    modelNameOf: suspend (String) -> String? = { null },
    clock: () -> Long = { 5_000L },
  ): AssistFileChatViewModel {
    val host = PampaiAssistHosting.build(
      context = ApplicationProvider.getApplicationContext(),
      executor = { _, _ -> },
      history = null,
      ready = { ReadyState(true) },
      devBuild = true,
    )
    return AssistFileChatViewModel(
      chatId = "chatFintaArchive0001",
      context = ApplicationProvider.getApplicationContext(),
      hostProvider = { host },
      chatFlow = rows,
      saved = SavedStateHandle(),
      turnsFlow = flowOf(turns),
      ask = { _, _, _, _ -> AssistFileChatService.Outcome.Done("Risposta inventata.") },
      check = check,
      setToolsEnabled = { _, _ -> true },
      deleteChat = deleteChat,
      costOf = { "free" },
      modelNameOf = modelNameOf,
      // L'ora delle prove: prima del termine della copia inventata (fileUntilMillis = 9_000_000).
      clock = clock,
    )
  }

  private fun showRoute(vm: AssistFileChatViewModel) {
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
  }

  /**
   * L1: «Continua in PampAI» con la home montata (che consuma le sue richieste) mentre la chat si cerca: la ricerca resta
   * sospesa finche' la prova non la lascia andare (come la query su IO; nell'ambiente delle prove Compose la ripresa
   * dopo un `withContext(IO)` non torna sul filo principale, quindi qui un `CompletableDeferred`).
   */
  @Test
  fun assistChatOpensDespiteHomeEffect() {
    lateinit var nav: NavHostController
    var entry by mutableStateOf<EntryRequest?>(null)
    var consumed by mutableStateOf(0L)
    val found = CompletableDeferred<Unit>()
    rule.setContent {
      nav = rememberNavController()
      val pending = entry?.takeIf { it.stamp != consumed }
      val mark: (EntryRequest) -> Unit = { consumed = it.stamp }
      EntryNavigationEffect(
        nav, pending, onDropped = mark, onOpenFromApps = mark,
        resolveAssistChat = { id ->
          found.await()
          id == "chatFintaArchive0001"
        },
      )
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) {
          Text("home")
          EntryRequestEffect(entry = pending, onConsumed = mark)
        }
        composable(Routes.FromApps) { Text("dalle-app") }
        composable(Routes.AssistChat) { Text("chat-file") }
      }
    }
    rule.runOnIdle { entry = EntryRequest(assistChatId = "chatFintaArchive0001", assistApp = "dev.pampa.archive", stamp = 51L) }
    // La home ha avuto il tempo di consumare la richiesta (prima della correzione lo faceva, e la ricerca si annullava).
    rule.mainClock.advanceTimeBy(500)
    rule.waitForIdle()
    rule.runOnIdle { found.complete(Unit) }
    rule.waitUntil(5_000) { nav.currentDestination?.route == Routes.AssistChat }
    assertEquals("chatFintaArchive0001", nav.currentBackStackEntry?.arguments?.getString("chatId"))
    // PampaiRoot passa alla home solo le richieste della home.
    assertNull(homeEntry(EntryRequest(assistChatId = "chatFintaArchive0001", stamp = 52L)))
    assertNull(homeEntry(EntryRequest(assistApp = "dev.pampa.archive", stamp = 53L)))
    val home = EntryRequest(home = true, stamp = 54L)
    assertEquals(home, homeEntry(home))
  }

  /** L7: eliminare la chat dalla sua pagina torna a «Dalle app» con un solo passo indietro. */
  @Test
  fun deleteFromChatPopsOnlyOnce() {
    val rows = MutableStateFlow<AssistChatEntity?>(chat())
    val vm = viewModel(rows, deleteChat = { rows.value = null; true })
    lateinit var nav: NavHostController
    rule.setContent {
      nav = rememberNavController()
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          NavHost(nav, startDestination = Routes.Home) {
            composable(Routes.Home) { Text("home") }
            composable(Routes.FromApps) { Text("dalle-app") }
            composable(Routes.AssistChat) { AssistFileChatRoute(onBack = { nav.popBackStack() }, viewModel = vm) }
          }
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
    rule.runOnIdle {
      nav.navigate(Routes.FromApps)
      nav.navigate(Routes.assistChat("chatFintaArchive0001"))
    }
    rule.waitForIdle()
    rule.onNodeWithContentDescription("Elimina chat").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Elimina").performSemanticsAction(SemanticsActions.OnClick)
    rule.waitUntil(5_000) { nav.currentDestination?.route != Routes.AssistChat }
    rule.mainClock.advanceTimeBy(2_000)
    rule.waitForIdle()
    assertEquals("un solo passo indietro", Routes.FromApps, nav.currentDestination?.route)
  }

  /** L11: scaduti i 30 giorni la copia e' scaduta per la UI anche prima del giro della pulizia. */
  @Test
  fun expiredByClockShowsExpired() {
    val due = assistFileChatUi(chat(), turns, appLabel = "Pampa Archive", now = 9_000_001L)
    assertTrue(due.fileExpired)
    assertNull(due.facts)
    assertNull(due.pages)
    assertFalse(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive", now = 8_999_999L).fileExpired)
    val summary = fileChatSummaries(listOf(chat()), now = 9_000_001L).single()
    assertFalse(summary.fileActive)
    assertTrue(summary.fileExpired)
    show(due)
    scrollTo(ASSIST_CHAT_EXPIRED_TAG)
    rule.onNodeWithTag(ASSIST_CHAT_EXPIRED_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertDoesNotExist()
  }

  /** L11/R2/R8: `FromAppsViewModel` valuta la scadenza con `clock` e la aggiorna al `refresh()` (ON_RESUME). */
  @Test
  fun fromAppsViewModelMarksExpiredByClock() {
    val now = AtomicLong(5_000L)
    val host = PampaiAssistHosting.build(
      context = ApplicationProvider.getApplicationContext(),
      executor = { _, _ -> },
      history = null,
      ready = { ReadyState(true) },
      devBuild = true,
    )
    val historyStore = mockk<AssistHistoryStore>(relaxed = true).also {
      every { it.observeItems() } returns flowOf(emptyList())
      every { it.diagnostics } returns MutableStateFlow(emptyList())
    }
    val vm = FromAppsViewModel(
      context = ApplicationProvider.getApplicationContext(),
      hostProvider = { host },
      historyStore = historyStore,
      revocations = mockk<AssistRevocationCoordinator>(relaxed = true),
      chats = MutableStateFlow(listOf(chat())),
      clock = { now.get() },
    )
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsRoute(onBack = {}, onOpenApps = {}, viewModel = vm)
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
    rule.waitUntil(5_000) { vm.groups.value.singleOrNull()?.chats?.singleOrNull()?.fileActive == true }
    assertFalse(vm.groups.value.single().chats.single().fileExpired)
    // Avanza l'orologio oltre fileUntilMillis (9_000_000) senza toccare Room: refresh() ricalcola subito.
    now.set(9_000_001L)
    rule.runOnIdle { vm.refresh() }
    rule.waitUntil(5_000) { vm.groups.value.singleOrNull()?.chats?.singleOrNull()?.fileExpired == true }
    assertFalse("dopo la scadenza e' scaduta anche in Dalle app", vm.groups.value.single().chats.single().fileActive)
  }

  /** L11/R8: `AssistFileChatViewModel.refresh()` rilegge `clock()` anche quando Room e modello restano invariati. */
  @Test
  fun detailRefreshUpdatesExpiredByClock() {
    val now = AtomicLong(5_000L)
    val vm = viewModel(MutableStateFlow(chat()), clock = { now.get() })
    showRoute(vm)
    rule.waitUntil(5_000) { rule.onAllNodesWithTag(ASSIST_CHAT_DISCLOSURE_TAG).fetchSemanticsNodes().isNotEmpty() }
    assertFalse("prima della scadenza copia attiva", vm.state.value.fileExpired)
    now.set(9_000_001L)
    rule.runOnIdle { vm.refresh() }
    rule.waitUntil(5_000) { rule.onAllNodesWithTag(ASSIST_CHAT_EXPIRED_TAG).fetchSemanticsNodes().isNotEmpty() }
    assertTrue("refresh() su ON_RESUME aggiorna la scadenza a Room fermo", vm.state.value.fileExpired)
    assertNull(vm.state.value.facts)
  }

  /** L11: una domanda bloccata (o fallita) torna nel campo; una partita davvero lo lascia libero. */
  @Test
  fun blockedQuestionComesBackToTheField() {
    var state by mutableStateOf(assistFileChatUi(chat(), turns, appLabel = "Pampa Archive"))
    rule.setContent {
      PampaiTheme(settings = EngineSettings()) {
        AssistFileChatScreen(
          state = state, onBack = {}, onSend = { state = state.copy(busy = true, asking = it) }, onToolsChange = {}, onDelete = {},
          onQuestionTaken = { state = state.copy(returned = null) },
        )
      }
    }
    rule.onNode(hasSetTextAction()).performTextInput("Domanda da non perdere")
    rule.onNodeWithTag(SEND).performClick()
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).assert(!hasText("Domanda da non perdere", substring = true))
    // Intanto la persona ha scritto altro: la domanda torna sopra, e non lo cancella.
    rule.onNode(hasSetTextAction()).performTextInput("E un'altra")
    rule.runOnIdle { state = state.copy(busy = false, asking = null, returned = "Domanda da non perdere", switchReason = FluidAssistSwitchReason.NeedsText) }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).assertTextContains("Domanda da non perdere", substring = true)
    rule.onNode(hasSetTextAction()).assertTextContains("E un'altra", substring = true)
    assertNull("ripresa una volta sola", state.returned)
  }

  /** L11/R8: la bozza resta se la pagina si ricrea, e una domanda partita non ricompare. */
  @Test
  fun draftSurvivesAndSentQuestionDoesNotReturn() {
    var mounted by mutableStateOf(true)
    rule.setContent {
      val stateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
      PampaiTheme(settings = EngineSettings()) {
        if (mounted) {
          stateHolder.SaveableStateProvider("chat") {
            AssistFileChatScreen(state = assistFileChatUi(chat(), turns, appLabel = "Pampa Archive"), onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {})
          }
        }
      }
    }
    val recreate = {
      rule.runOnIdle { mounted = false }
      rule.waitForIdle()
      rule.runOnIdle { mounted = true }
      rule.waitForIdle()
    }
    rule.onNode(hasSetTextAction()).performTextInput("Domanda inviata")
    rule.onNodeWithTag(SEND).performClick()
    recreate()
    rule.onNode(hasSetTextAction()).assert(!hasText("Domanda inviata", substring = true))
    rule.onNode(hasSetTextAction()).performTextInput("Bozza da salvare")
    recreate()
    rule.onNode(hasSetTextAction()).assertTextContains("Bozza da salvare")
  }

  /** L11: la pillola delle pagine solo per un PDF tagliato. */
  @Test
  fun wholePdfHidesPagesPill() {
    show(assistFileChatUi(chat().copy(filePageFrom = 1, filePageTo = 12), turns, appLabel = "Pampa Archive"))
    rule.onNodeWithTag(ASSIST_CHAT_DISCLOSURE_TAG).assertExists()
    rule.onNodeWithTag(ASSIST_CHAT_PAGES_TAG).assertDoesNotExist()
  }

  /** L11: «cambia» sulla pillola e' un avviso, non una domanda non riuscita. */
  @Test
  fun changePagesShowsInfoNotError() {
    showRoute(viewModel(MutableStateFlow(chat())))
    rule.waitUntil(5_000) { rule.onAllNodesWithTag(ASSIST_CHAT_PAGES_TAG).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag(ASSIST_CHAT_PAGES_TAG).performClick()
    rule.waitUntil(5_000) { rule.onAllNodesWithText("Pagine scelte dall'app", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithText("Pagine scelte dall'app", useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Domanda non riuscita", useUnmergedTree = true).assertDoesNotExist()
  }

  /** L11: col nome del modello, `FluidAssistFileModelSwitch` dice anche «chiedi da <app>». */
  @Test
  fun switchNamesModelAndAskFromApp() {
    showRoute(viewModel(MutableStateFlow(chat()), check = { AiAssistError(AiAssistError.FileNeedsText) }, modelNameOf = { "Modello inventato" }))
    rule.waitUntil(5_000) { rule.onAllNodesWithTag(ASSIST_CHAT_SWITCH_TAG).fetchSemanticsNodes().isNotEmpty() }
    scrollTo(ASSIST_CHAT_SWITCH_TAG)
    rule.onAllNodesWithText("chiedi da", substring = true, useUnmergedTree = true).onFirst().assertExists()
  }

  /** L11: un'app con sole chat dei file non dice «0 voci», e i conti contano anche le chat. */
  @Test
  fun fileChatsOnlyAppHasNoZeroEntries() {
    val entry = AiAssistHistoryEntry(
      requestId = "req-v3-mail-finta", app = "dev.pampa.mail", appName = "Pampa Mail", atMillis = 4_000L, kind = "answer", style = null,
      question = "Domanda v3 inventata", inputChars = 19, pageTitle = null, answer = "Risposta v3 inventata", receipts = emptyList(),
      outcome = AiAssistHistoryEntry.OutcomeDone, pageAddress = null, origin = "foreground", untrusted = false,
    )
    val archive = FromAppsGroup(
      app = "dev.pampa.archive", label = "Pampa Archive", entries = emptyList(),
      chats = fileChatSummaries(listOf(chat(), chat().copy(chatId = "chatFintaArchive0002"))),
    )
    val mail = FromAppsGroup(app = "dev.pampa.mail", label = "Pampa Mail", entries = listOf(entry))
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsScreen(
            search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
            groups = listOf(archive, mail), diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
            onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {},
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }
    rule.onNodeWithText("Tutte (3)").assertExists()
    rule.onNodeWithText("Pampa Archive (2)").assertExists()
    rule.onAllNodesWithText("0 voci", substring = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onNodeWithTag("from-apps-delete-app-dev.pampa.archive").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("0 voci", substring = true, useUnmergedTree = true).assertCountEquals(0)
    rule.onAllNodesWithText("2 chat dei file", substring = true, useUnmergedTree = true).onFirst().assertExists()
  }

  private companion object {
    /** Il tasto in fondo al campo della chat ([AssistantComposer]): Invia o Ferma. */
    const val SEND = "aria-final-action"
  }
}
