package dev.pampa.pampai.feature.assistant.history

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

  private val now = System.currentTimeMillis()
  private val conversations = listOf(
    Conversation(1, "Vacanze in Puglia", now, now, null, "app", pinned = true, loadedGroups = emptyList(), autoTitled = true),
    Conversation(2, "Ricetta del ragù", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true),
  )

  private fun content(onOpen: (Long) -> Unit = {}, results: HistorySearch = HistorySearch()): () -> FluidDrawerState {
    lateinit var drawer: FluidDrawerState
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        drawer = rememberFluidDrawerState()
        var query by remember { mutableStateOf("") }
        Box(Modifier.fillMaxSize()) {
          // La chat sotto: con il cassetto aperto non si raggiunge con TalkBack.
          Box(Modifier.fillMaxSize().fluidDrawerObscured(drawer)) {
            FluidButton(text = "Apri il menu", onClick = { drawer.open() })
          }
          DrawerWorkspace(
            query = query, onQuery = { query = it }, onNewChat = {}, onSettings = {}, onMemory = {},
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
    rule.waitForIdle()
    return { drawer }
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
    rule.onNodeWithText("Il tuo profilo").assertIsDisplayed()
    // I titoli delle sezioni (FluidSidebarSection) si scrivono in maiuscolo.
    rule.onNodeWithText("Fissate", ignoreCase = true).assertIsDisplayed()
    rule.onNodeWithTag(DrawerTags.conversation(2)).assertIsDisplayed()
    // Le righe sono quelle della barra laterale dell'engine (ruolo Tab), quella attiva e' scelta.
    val tabs = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes()
    assertTrue("righe FluidSidebarRow: ${tabs.size}", tabs.size >= 6)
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
    // Cercando, le scorciatoie di Aria restano dove sono.
    rule.onNodeWithText("Il tuo profilo").assertIsDisplayed()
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

  /** Ritocchi .6a (collaudo Tab S9): «Nuova chat» sta sul filo delle altre righe (prima 12 dp piu' a destra). */
  @Test
  fun newChatAlignsWithDrawerRows() {
    val drawer = content()
    rule.runOnIdle { drawer().open() }
    rule.waitForIdle()
    val density = rule.activity.resources.displayMetrics.density
    val newChat = rule.onNodeWithTag(DrawerTags.NewChat).fetchSemanticsNode().boundsInRoot
    val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    listOf("Dalle app", "Il tuo profilo", "Consumi").forEach { label ->
      val row = rule.onNode(hasText(label) and tab).fetchSemanticsNode().boundsInRoot
      assertEquals("bordo sinistro di «Nuova chat» e di «$label»", row.left / density, newChat.left / density, 0.5f)
      assertEquals("bordo destro di «Nuova chat» e di «$label»", row.right / density, newChat.right / density, 0.5f)
    }
    // Il campo di ricerca resta dov'era (sul filo delle icone), dentro la testa.
    val field = rule.onNodeWithTag(DrawerTags.Search).fetchSemanticsNode().boundsInRoot
    assertEquals(DrawerHeaderRowBleed.value, (field.left - newChat.left) / density, 0.5f)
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
                query = "", onQuery = {}, onNewChat = {}, onSettings = {}, onMemory = {},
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
