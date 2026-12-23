package dev.pampa.pampai.feature.assistant.history

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidDrawerObscured
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6a (PA-11) · La cronologia e' un cassetto ([dev.antigravity.fluidengine.ui.fluid.FluidDrawer]) anche sul
 * tablet in orizzontale: parte chiuso, si apre dal tasto del menu, mostra le righe della barra laterale dell'engine
 * (`FluidSidebarSection`/`FluidSidebarRow`), e si richiude (Indietro, una scelta) senza lasciare un pannello fisso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class AriaDrawerTabletTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  @Config(qualifiers = "w400dp-h860dp-xxhdpi")
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun phoneCardsOpenAndSearch() {
    var opened = 0L
    var started = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        var query by remember { mutableStateOf("") }
        PhoneHistoryPage(
          query, { query = it }, onBack = {}, onNewChat = { started = true }, menu = { emptyList() },
        ) {
          drawerHistory(
            conversations, 2L, query, HistorySearch(),
            DrawerRowActions({ opened = it }, {}, {}, {}), cards = true, showDeleteAll = false,
          )
        }
      }
    }
    val first = rule.onNodeWithTag(DrawerTags.conversation(1)).fetchSemanticsNode().boundsInRoot
    val second = rule.onNodeWithTag(DrawerTags.conversation(2)).fetchSemanticsNode().boundsInRoot
    assertTrue("due schede distinte e affiancate", first.right < second.left && first.top == second.top)
    val window = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val margin = (window.right - second.right) / rule.density.density
    assertTrue("la cronologia usa tutta la pagina, margine $margin dp", margin in 8f..32f)
    System.getenv("SCREENSHOT_DIR")?.let { dir ->
      rule.onRoot().captureRoboImage(java.io.File(dir, "aria-history.png").absolutePath)
    }
    rule.onNodeWithTag(DrawerTags.conversation(2)).performClick()
    assertEquals(2L, opened)
    rule.onNodeWithContentDescription("Cerca nelle conversazioni").performClick()
    rule.onNodeWithTag(DrawerTags.Search).assertIsDisplayed()
    rule.onNodeWithContentDescription("Chiudi ricerca").performClick()
    rule.onNodeWithTag(DrawerTags.Search).assertDoesNotExist()
    rule.onNodeWithTag(DrawerTags.NewChat).performClick()
    assertTrue(started)
  }

  /** Le chat che aspettano hanno un titolo loro, sopra le fissate. Senza, la sezione non c'è. */
  @Test fun waitingChatsHaveTheirSection() {
    val pending = mutableStateOf(listOf(dev.pampa.pampai.core.assistant.runtime.NewChat(-9, "Domanda in fila", failed = false)))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        androidx.compose.foundation.lazy.LazyColumn {
          drawerHistory(conversations, null, "", HistorySearch(), DrawerRowActions({}, {}, {}, {}), pending = pending.value)
        }
      }
    }
    fun top(text: String) = rule.onNodeWithText(text, ignoreCase = true).fetchSemanticsNode().boundsInRoot.top
    assertTrue(top("In attesa") < top("Domanda in fila"))
    assertTrue(top("Domanda in fila") < top("Fissate"))
    pending.value = emptyList()
    rule.waitForIdle()
    rule.onNodeWithText("In attesa", ignoreCase = true).assertDoesNotExist()
  }

  /** Col cassetto aperto l'avviso di una risposta non copre «Impostazioni». */
  @Config(qualifiers = "w800dp-h1280dp-xhdpi")
  @Test fun replyNoticeLeavesSettingsFree() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val host = dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState()
        CompositionLocalProvider(dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            DrawerWorkspace(query = "", onQuery = {}, onNewChat = {}, onSettings = {}, onPersonality = {}) {}
            dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost(host)
          }
        }
        androidx.compose.runtime.LaunchedEffect(host) {
          host.show(dev.pampa.pampai.feature.assistant.chat.replyNotice(
            listOf(dev.pampa.pampai.feature.assistant.history.ReplyTitle(1, "Vacanze in Puglia")), {}, {}))
        }
      }
    }
    repeat(80) {
      rule.mainClock.advanceTimeByFrame()
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
    }
    val card = rule.onNodeWithText("Apri").fetchSemanticsNode().boundsInRoot
    val settings = rule.onNodeWithText("Impostazioni").fetchSemanticsNode().boundsInRoot
    assertTrue("sono una sopra l'altra: $card $settings", card.left < settings.right)
    assertTrue("avviso $card, riga $settings", card.height > 0f && card.bottom <= settings.top)
  }

  @Test fun drawerIsReservedForWideTablets() {
    assertFalse(dev.pampa.pampai.feature.assistant.historyUsesDrawer(410, 410))
    assertFalse(dev.pampa.pampai.feature.assistant.historyUsesDrawer(916, 410))
    assertFalse(dev.pampa.pampai.feature.assistant.historyUsesDrawer(540, 800))
    assertTrue(dev.pampa.pampai.feature.assistant.historyUsesDrawer(800, 800))
    assertTrue(dev.pampa.pampai.feature.assistant.historyUsesDrawer(1280, 800))
  }

  @Test fun deletingChatsRemovesSearchHits() {
    val hit = SearchHit(2, "Ricetta del ragù", 21, MessageRole.ASSISTANT, "soffritto, carne e pomodoro", now)
    val results = HistorySearch("soffritto", listOf(hit))
    assertEquals(listOf(hit), results.forExistingChats(conversations).hits)
    assertTrue(results.forExistingChats(conversations.take(1)).hits.isEmpty())
    assertTrue(results.forExistingChats(emptyList()).hits.isEmpty())
  }

  private val now = System.currentTimeMillis()
  private val conversations = listOf(
    Conversation(1, "Vacanze in Puglia", now, now, null, "app", pinned = true, loadedGroups = emptyList(), autoTitled = true),
    Conversation(2, "Ricetta del ragù", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true),
  )

  /** Il colore `onSurface` del tema della prova, letto da [content]. */
  private var onSurface = Color.Unspecified

  private fun content(
    onOpen: (Long) -> Unit = {},
    results: HistorySearch = HistorySearch(),
    onNewChat: () -> Unit = {},
    fontScale: Float? = null,
  ): () -> FluidDrawerState {
    lateinit var drawer: FluidDrawerState
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale ?: base.fontScale)) {
      PampaiTheme(EngineSettings()) {
        onSurface = MaterialTheme.colorScheme.onSurface
        drawer = rememberFluidDrawerState()
        var query by remember { mutableStateOf("") }
        Box(Modifier.fillMaxSize()) {
          // La chat sotto: con il cassetto aperto non si raggiunge con TalkBack.
          Box(Modifier.fillMaxSize().fluidDrawerObscured(drawer)) {
            FluidButton(text = "Apri il menu", onClick = { drawer.open() })
          }
          DrawerWorkspace(
            query = query, onQuery = { query = it }, onNewChat = onNewChat, onSettings = {}, onPersonality = {},
            onFromApps = {}, onUsage = {}, state = drawer,
          ) {
            drawerHistory(
              items = conversations, active = 2L, query = query, results = results,
              actions = DrawerRowActions(open = { drawer.close(); onOpen(it) }, rename = {}, delete = {}, pin = {}),
            )
          }
        }
      }
      }
    }
    rule.waitForIdle()
    return { drawer }
  }

  /** Il cassetto aperto con un passaggio trovato in «Ricetta del ragù», alla scala del testo [fontScale]. */
  private fun showHit(fontScale: Float? = null) {
    val hit = SearchHit(2, "Ricetta del ragù", 21, MessageRole.ASSISTANT, "soffritto, carne e pomodoro", now)
    val drawer = content(results = HistorySearch("soffritto", listOf(hit)), fontScale = fontScale)
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("soffritto")
    rule.waitForIdle()
  }

  /** Il testo misurato del passaggio trovato (stile, righe). */
  private fun hitLayout(): TextLayoutResult {
    val node = rule.onNodeWithText("…soffritto, carne e pomodoro…", useUnmergedTree = true).fetchSemanticsNode()
    val out = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!(out)
    return out.first()
  }

  /**
   * Giro 3: il titolo della conversazione trovata e' alto 48 dp come le altre righe; il passaggio e' un tasto (apre una
   * conversazione, non e' una scheda di un gruppo), con due righe e l'inchiostro `onSurface` pieno, non il grigio del tema.
   */
  @Test
  fun searchHitRowsMatchEngineRows() {
    showHit()
    val density = rule.activity.resources.displayMetrics.density
    val title = rule.onNodeWithTag(DrawerTags.hitTitle(2)).fetchSemanticsNode().boundsInRoot
    assertTrue("titolo alto ${title.height / density} dp", title.height / density >= 48f - 0.5f)
    val row = rule.onNodeWithTag(DrawerTags.hit(21)).fetchSemanticsNode()
    assertEquals(Role.Button, row.config[SemanticsProperties.Role])
    assertEquals(Role.Button, rule.onNodeWithTag(DrawerTags.hitTitle(2)).fetchSemanticsNode().config[SemanticsProperties.Role])
    val layout = hitLayout()
    assertEquals(2, layout.layoutInput.maxLines)
    // Giro 5: il colore vero del testo e' `onSurface` pieno, come il testo principale di `FluidSidebarRow` (con 0,85 era ~3,8:1).
    assertEquals(onSurface, layout.layoutInput.style.color)
    assertEquals(1f, layout.layoutInput.style.color.alpha, 0f)
  }

  /** Giro 3: col testo grande (130%) il passaggio va fino a tre righe, come `FluidSidebarRow`. */
  @Test
  fun searchHitWrapsThreeLinesWhenLarge() {
    showHit(fontScale = 1.3f)
    assertEquals(3, hitLayout().layoutInput.maxLines)
    assertEquals(2, drawerHitLines(1.29f))
    assertEquals(3, drawerHitLines(2f))
  }

  /** R38 (P-55): senza bleed artificiale, le bande laterali di «Nuova chat» rispondono al tocco come il resto della riga. */
  @Test
  fun newChatEdgeBandsAnswerTaps() {
    var taps = 0
    val drawer = content(onNewChat = { taps++ })
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    val density = rule.activity.resources.displayMetrics.density
    val field = rule.onNodeWithTag(DrawerTags.Search).fetchSemanticsNode().boundsInRoot
    val newChat = rule.onNodeWithTag(DrawerTags.NewChat).fetchSemanticsNode().boundsInRoot
    // R38 (P-55): la testa sta a 8 dp dal bordo, quindi campo di ricerca e «Nuova chat» sono sullo stesso filo.
    assertEquals(0f, (field.left - newChat.left) / density, 0.5f)
    assertEquals(0f, (field.right - newChat.right) / density, 0.5f)
    val edge = 4f * density
    rule.onNodeWithTag(DrawerTags.NewChat).performTouchInput { click(Offset(edge, centerY)) }
    rule.waitForIdle()
    rule.onNodeWithTag(DrawerTags.NewChat).performTouchInput { click(Offset(width - edge, centerY)) }
    rule.waitForIdle()
    assertEquals(2, taps)
  }

  @Test
  fun tabletDrawerOpensFromMenuAndCloses() {
    val opened = mutableListOf<Long>()
    val drawer = content(onOpen = { opened += it })
    // Chiuso: nessun pannello fisso accanto alla chat, anche a 1280 dp.
    rule.onNodeWithTag(DrawerTags.NewChat).assertDoesNotExist()
    rule.onNodeWithText("Apri il menu").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(DrawerTags.NewChat).assertIsDisplayed()
    rule.onNodeWithText("La personalità di Aria").assertIsDisplayed()
    // I titoli delle sezioni (FluidSidebarSection) si scrivono in maiuscolo.
    rule.onNodeWithText("Fissate", ignoreCase = true).assertIsDisplayed()
    rule.onNodeWithTag(DrawerTags.conversation(2)).assertIsDisplayed()
    // Le righe sono quelle della barra laterale dell'engine; quelle delle chat sono tasti, quella attiva e' scelta.
    val tabs = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes()
    assertTrue("righe FluidSidebarRow: ${tabs.size}", tabs.size >= 4)
    assertEquals(Role.Button, rule.onNodeWithTag(DrawerTags.conversation(2)).fetchSemanticsNode().config[SemanticsProperties.Role])
    val selected = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).fetchSemanticsNodes()
    assertEquals(1, selected.size)
    // Un cassetto, non un pannello largo: al piu' 360 dp, sul bordo d'inizio della finestra larga.
    val bounds = rule.onNodeWithTag(DrawerTags.NewChat).fetchSemanticsNode().boundsInRoot
    val density = rule.activity.resources.displayMetrics.density
    assertTrue("il cassetto resta stretto: ${bounds.right / density} dp", bounds.right / density <= 380f)
    // Indietro lo chiude (il back di Android, prima della pagina sotto).
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    assertFalse(drawer().isOpen)
    rule.onNodeWithTag(DrawerTags.NewChat).assertDoesNotExist()
    // Riaperto, una conversazione scelta lo chiude e la apre.
    rule.onNodeWithText("Apri il menu").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(DrawerTags.conversation(1)).performClick()
    rule.waitForIdle()
    assertEquals(listOf(1L), opened)
    rule.onNodeWithTag(DrawerTags.NewChat).assertDoesNotExist()
  }

  @Test
  fun tabletDrawerShowsSearchHitsBySection() {
    val hit = SearchHit(2, "Ricetta del ragù", 21, MessageRole.ASSISTANT, "soffritto, carne e pomodoro", now)
    val drawer = content(results = HistorySearch("soffritto", listOf(hit)))
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("soffritto")
    rule.waitForIdle()
    rule.onNodeWithTag(DrawerTags.hit(21)).assertIsDisplayed()
    rule.onNodeWithText("…soffritto, carne e pomodoro…").assertIsDisplayed()
    // Cercando, le scorciatoie di Aria lasciano il posto: il primo risultato sta subito sotto il campo, sopra la tastiera.
    rule.onNodeWithText("La personalità di Aria").assertDoesNotExist()
    val density = rule.activity.resources.displayMetrics.density
    val field = rule.onNodeWithTag(DrawerTags.Search).fetchSemanticsNode().boundsInRoot
    val first = rule.onNodeWithTag(DrawerTags.HitsFor).fetchSemanticsNode().boundsInRoot
    assertTrue("campo $field, risultati $first", (first.top - field.bottom) / density in 0f..32f)
    // A ricerca vuota tornano.
    rule.onNode(hasSetTextAction()).performTextClearance()
    rule.waitForIdle()
    rule.onNodeWithText("La personalità di Aria").assertIsDisplayed()
  }

  /** Con l'elenco già sceso, la ricerca riparte dalla cima: se no i primi risultati resterebbero nascosti sopra. */
  @Test
  fun searchStartsFromTheTopOfTheList() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        var query by remember { mutableStateOf("") }
        DrawerWorkspace(query, { query = it }, {}, {}, {}) {
          items(70, key = { "riga-$it" }) { androidx.compose.material3.Text(if (query.isEmpty()) "Chat $it" else "Trovata $it") }
        }
      }
    }
    rule.onNode(hasScrollToIndexAction()).performScrollToIndex(50)
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("so")
    rule.waitForIdle()
    rule.onNodeWithText("Trovata 0").assertIsDisplayed()
  }

  /** Collaudo Tab S9 (9/12): il titolo della conversazione trovata si tocca e apre la conversazione. */
  @Test
  fun searchHitTitleOpensConversation() {
    val hit = SearchHit(2, "Ricetta del ragù", 21, MessageRole.ASSISTANT, "soffritto, carne e pomodoro", now)
    val opened = mutableListOf<Long>()
    val drawer = content(onOpen = { opened += it }, results = HistorySearch("soffritto", listOf(hit)))
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("soffritto")
    rule.waitForIdle()
    rule.onNodeWithTag(DrawerTags.hitTitle(2)).assertIsDisplayed().performClick()
    rule.waitForIdle()
    assertEquals(listOf(2L), opened)
  }

  /** Ritocchi .6a (collaudo Tab S9): nell'estratto la parola trovata ha l'evidenza di engine-search (semibold). */
  @Test
  fun searchHitSnippetHighlightsWord() {
    val hit = SearchHit(2, "Ricetta del ragù", 21, MessageRole.ASSISTANT, "soffritto, carne e pomodoro", now, snippetHighlights = listOf(0..8))
    val drawer = content(results = HistorySearch("soffritto", listOf(hit)))
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    rule.onNode(hasSetTextAction()).performTextInput("soffritto")
    rule.waitForIdle()
    val node = rule.onNodeWithText("…soffritto, carne e pomodoro…", useUnmergedTree = true).fetchSemanticsNode()
    val text = node.config[SemanticsProperties.Text].first()
    val bold = text.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { text.text.substring(it.start, it.end) }
    assertEquals(listOf("soffritto"), bold)
    // Il «…» davanti sposta l'intervallo di uno; un intervallo fuori dal pezzo cade.
    assertEquals(listOf(1..9), drawerHitSnippet(hit.copy(snippetHighlights = listOf(0..8, 40..44))).highlights)
  }

  /** R38 (P-55): «Nuova chat», campo di ricerca e righe lista sono allineati a 0 dp senza bleed artificiale. */
  @Test
  fun newChatAlignsWithDrawerRows() {
    val drawer = content()
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    val density = rule.activity.resources.displayMetrics.density
    val newChat = rule.onNodeWithTag(DrawerTags.NewChat).fetchSemanticsNode().boundsInRoot
    val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    listOf("Dalle app", "La personalità di Aria", "Consumi").forEach { label ->
      val row = rule.onNode(hasText(label) and tab).fetchSemanticsNode().boundsInRoot
      assertEquals("bordo sinistro di «Nuova chat» e di «$label»", row.left / density, newChat.left / density, 0.5f)
      assertEquals("bordo destro di «Nuova chat» e di «$label»", row.right / density, newChat.right / density, 0.5f)
    }
    // R38 (P-55): anche il campo di ricerca nella testa e' sullo stesso filo da 8 dp di «Nuova chat» e delle righe.
    val field = rule.onNodeWithTag(DrawerTags.Search).fetchSemanticsNode().boundsInRoot
    assertEquals("bordo sinistro del campo ricerca", newChat.left / density, field.left / density, 0.5f)
    assertEquals("bordo destro del campo ricerca", newChat.right / density, field.right / density, 0.5f)
  }

  /** B1: con un modale aperto dal cassetto, il contenitore del cassetto si oscura a TalkBack (`fluidGlassModalObscured`). */
  @Test
  fun modalOverDrawerObscuresDrawerToTalkBack() {
    var showAlert by mutableStateOf(false)
    lateinit var drawer: FluidDrawerState
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val modalHost = rememberFluidGlassModalHostState()
        drawer = rememberFluidDrawerState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("drawer-host").fluidGlassModalObscured()) {
              DrawerWorkspace(
                query = "", onQuery = {}, onNewChat = {}, onSettings = {}, onPersonality = {},
                onFromApps = {}, onUsage = {}, state = drawer,
              ) {
                drawerHistory(
                  items = conversations, active = 2L, query = "", results = HistorySearch(),
                  actions = DrawerRowActions(open = {}, rename = {}, delete = {}, pin = {}),
                )
              }
            }
            if (showAlert) {
              FluidAlert(
                onDismissRequest = { showAlert = false },
                title = "Eliminare la conversazione?",
                message = "Conferma",
                actions = listOf(FluidAlertAction("Annulla", { showAlert = false })),
              )
            }
            FluidGlassModalHost(state = modalHost, backdrop = null)
          }
        }
      }
    }
    rule.runOnIdle { drawer.open() }
    rule.waitForIdle()
    val hostBefore = rule.onNodeWithTag("drawer-host", useUnmergedTree = true).fetchSemanticsNode()
    assertFalse(SemanticsProperties.HideFromAccessibility in hostBefore.config)
    rule.runOnIdle { showAlert = true }
    rule.waitForIdle()
    rule.onNodeWithText("Eliminare la conversazione?").assertIsDisplayed()
    val hostDuring = rule.onNodeWithTag("drawer-host", useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("con modale aperto il cassetto va oscurato a TalkBack", SemanticsProperties.HideFromAccessibility in hostDuring.config)
  }

  /** PA-11 + B1: alla radice il cassetto sta dopo le pagine, e' oscurato dai modali e sta prima degli host. */
  @Test
  fun rootComposesDrawerBetweenNavAndModals() {
    val root = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt").readText()
    assertFalse("niente piu' ModalNavigationDrawer di Material", root.contains("ModalNavigationDrawer"))
    val nav = root.indexOf("FluidNavHost(")
    val drawer = root.indexOf("AriaDrawer(")
    val modals = root.indexOf("FluidGlassModalHost(state")
    val notifications = root.indexOf("FluidNotificationHost(state")
    assertTrue("ordine: pagine $nav, cassetto $drawer, modali $modals, notifiche $notifications", nav in 0 until drawer && drawer < modals && modals < notifications)
    assertTrue(root.contains(".fluidDrawerObscured(drawerState)"))
    assertTrue(root.contains(".fluidGlassModalObscured().glassBackdropSource(drawerBackdrop)"))
    assertTrue(root.contains("rememberFluidDrawerState()"))
  }
}
