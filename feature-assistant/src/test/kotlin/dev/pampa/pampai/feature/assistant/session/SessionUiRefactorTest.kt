package dev.pampa.pampai.feature.assistant.session

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.pampa.pampai.feature.assistant.chat.AriaPearlSpec
import dev.pampa.pampai.feature.assistant.chat.AriaPearlTags
import dev.pampa.pampai.feature.assistant.chat.AriaSessionMarkSize
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.8a · Il pop-up rifatto: **una sola Perla animata** nella finestra, dritta dallo stato dell'assistente nei
 * sette stati; TalkBack senza doppioni; tema scuro, testo al 200 %, RTL; movimento ridotto nelle note; il modello con
 * «Solo modelli gratuiti» (PA-06) nel menu della Perla (2.0.2: l'intestazione non c'è più); niente pollici (DC-4) e niente
 * «Pensa di più» (DC-3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SessionUiRefactorTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private lateinit var rig: SessionRig
  private val actions = SessionActions(hide = {}, expand = {}, openAssistSettings = {}, chip = {})
  private val provider = ProviderId.defaultOrder.first()

  @After fun tearDown() {
    scope.cancel()
  }

  private fun mount(
    dark: Boolean = false,
    fontScale: Float? = null,
    rtl: Boolean = false,
    reduced: Boolean = false,
    setup: (SessionRig) -> Unit = {},
  ) {
    rig = SessionRig(scope).also(setup)
    rig.controller.onShow(startVoice = false)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val base = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(base.density, fontScale ?: base.fontScale),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          val overlay = @androidx.compose.runtime.Composable {
            SessionModalRoot(rig.controller.shownStamp) {
              PampaiSessionOverlay(rig.controller, actions, testWindow = SessionWindowGeometry(0, 0, 1200, 2580, 1200, 2580, imeBottom = 0))
            }
          }
          if (reduced) FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = 0f)) { overlay() } else overlay()
        }
      }
    }
    advance()
  }

  /**
   * L'orologio e' a mano (la Perla e il fascio non stanno mai fermi): prima si lasciano arrivare i flussi, poi si danno
   * i fotogrammi per ricomporre, poi si lasciano girare gli effetti che ne nascono.
   */
  private fun advance(ms: Long = 160) {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(ms)
    rule.waitForIdle()
    rule.mainClock.advanceTimeByFrame()
    rule.waitForIdle()
  }

  private fun pearls() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(AriaPearlTags.Spec), useUnmergedTree = true)
    .fetchSemanticsNodes().map { it.config[AriaPearlTags.Spec] }

  private fun shownState() = rule.onNodeWithTag(AriaPearlTags.Session, useUnmergedTree = true).fetchSemanticsNode().config[AriaPearlTags.State]

  @Test fun onePearlMappedOnAllSevenStates() {
    mount()
    val cases = listOf(
      AssistantState.Idle to FluidAriaState.Idle,
      AssistantState.Listening(0L) to FluidAriaState.Listening,
      AssistantState.Transcribing to FluidAriaState.Thinking,
      AssistantState.Working("d", 1, 3, "more_tools", 0, provider) to FluidAriaState.UsingTools,
      AssistantState.Answering("d", "parziale", provider) to FluidAriaState.Answering,
      AssistantState.Done(
        question = "d", answer = "risposta", chips = emptyList(), provider = provider, mode = AskMode.TEXT,
        usage = null, toolsUsed = emptyList(), durationMillis = 0L,
      ) to FluidAriaState.Done,
      AssistantState.Failed(null, FailureKind.NETWORK, null, null, null) to FluidAriaState.Error,
    )
    for ((live, expected) in cases) {
      rig.state.value = live
      advance()
      assertEquals("$live", expected, shownState())
      val shown = pearls()
      assertEquals("una sola Perla nella finestra ($live)", 1, shown.size)
      // N-1: `announce` verificato esplicitamente: senza riga di stato nella card la Perla annuncia, con riga di stato no.
      val cardShowsStatus = live is AssistantState.Working || live is AssistantState.Answering
      assertEquals(AriaPearlSpec(AriaSessionMarkSize, animated = true, announce = !cardShowsStatus), shown.single())
    }
    assertEquals(FluidAriaState.entries.toSet(), cases.map { it.second }.toSet())
  }

  @Test fun pearlAnnouncesListeningOnlyOnce() {
    mount()
    rig.state.value = AssistantState.Listening(0L)
    advance()
    val said = rule.onAllNodes(hasContentDescription("Aria ti ascolta"), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(1, said.size)
    assertTrue(pearls().single().announce)
  }

  @Test fun liveWordsAreAButtonForTalkBack() {
    mount()
    rig.state.value = AssistantState.Listening(0L)
    rig.partial.value = "compra il pane"
    advance()
    val node = rule.onNode(
      SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasAnyAncestor(hasTestTag(SessionOverlayTags.WordsField)),
    ).fetchSemanticsNode()
    assertEquals(listOf("compra il pane"), node.config[SemanticsProperties.ContentDescription])
    assertTrue(node.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick))
  }

  @Test fun darkLargeRtlFieldAndMenuStayReachable() {
    mount(dark = true, fontScale = 2f, rtl = true) { rig ->
      rig.apps.value = listOf(SessionRig.app("dev.pampa.weather", "Fluid Weather", "meteo"))
    }
    // Finché il pop-up sta entrando i suoi pezzi sono un filo più piccoli.
    advance(1_500)
    val min = with(rule.density) { 48.dp.toPx() }
    val pearl = rule.onNodeWithTag(SessionOverlayTags.Menu).assertIsDisplayed().fetchSemanticsNode()
    val send = rule.onNodeWithTag("aria-final-action").assertIsDisplayed().fetchSemanticsNode()
    assertTrue("la Perla si tocca su 48 dp", pearl.boundsInRoot.height >= min - 1f && pearl.boundsInRoot.width >= min - 1f)
    assertTrue("in RTL la Perla sta a destra del microfono", pearl.boundsInRoot.left > send.boundsInRoot.left)
    // Le bolle restano pulsanti da 48 dp anche al 200 %.
    val bubble = rule.onNodeWithTag(SessionSuggestionTags.bubble("app:dev.pampa.weather")).fetchSemanticsNode()
    assertTrue(bubble.size.height >= min - 1f)
    openMenu()
    for (row in listOf("Modello", "Apri in PampAI", "Chiudi")) {
      val node = rule.onNode(hasText(row) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode()
      assertTrue("$row alta almeno 48 dp", node.boundsInRoot.height >= min - 1f)
    }
  }

  private fun openMenu() {
    rule.onNodeWithTag(SessionOverlayTags.Menu).performClick()
    advance(1_000)
  }

  @Test fun reducedMotionNoticeAppearsAtOnce() {
    mount(reduced = true)
    rig.controller.notice.value = "Nota di prova"
    // Tre fotogrammi (circa 48 ms): una molla o una dissolvenza sarebbero ancora a meta'.
    repeat(3) {
      rule.waitForIdle()
      rule.mainClock.advanceTimeByFrame()
    }
    rule.waitForIdle()
    rule.onNodeWithText("Nota di prova").assertIsDisplayed()
    val first = rule.onNodeWithTag(SessionNoticeTag).fetchSemanticsNode().boundsInRoot.height
    advance(2_000)
    val settled = rule.onNodeWithTag(SessionNoticeTag).fetchSemanticsNode().boundsInRoot.height
    assertEquals("nessuna crescita animata col movimento ridotto", settled, first, 0.5f)
  }

  @Test fun menuModelKeepsFreeOnlyCatalogue() {
    mount()
    openMenu()
    rule.onNodeWithText("Modello gratuito").assertIsDisplayed()
    rule.onNode(hasText("Modello") and hasClickAction()).performClick()
    advance(1_000)
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertIsDisplayed()
    val inSheet = hasAnyAncestor(hasTestTag("picker-sheet"))
    assertEquals("il modello a pagamento non compare", 0,
      rule.onAllNodes(hasText("Modello a pagamento", substring = true) and inSheet, useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  @Test fun noThumbsAndNoThinkMoreInPopup() {
    mount()
    rig.state.value = AssistantState.Done(
      question = "d", answer = "risposta", chips = emptyList(), provider = provider, mode = AskMode.TEXT,
      usage = null, toolsUsed = emptyList(), durationMillis = 0L,
    )
    advance()
    for (word in listOf("Pensa di più", "Mi piace", "Non mi piace", "pollice")) {
      assertEquals(word, 0, rule.onAllNodes(hasText(word, substring = true, ignoreCase = true), useUnmergedTree = true).fetchSemanticsNodes().size)
      assertEquals(word, 0, rule.onAllNodes(hasContentDescription(word, substring = true, ignoreCase = true), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
  }

  @Test fun beamRisesFromTheBottomBehindTheField() {
    mount()
    rig.state.value = AssistantState.Listening(0L)
    advance()
    // 2.0.2: non c'è più un foglio che lo contenga. A tastiera chiusa il fascio è uno solo, e sale dal fondo dello schermo.
    val glow = rule.onAllNodes(hasTestTag(SessionOverlayTags.Glow), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertEquals(GlowPlace.Sheet, glow.config[SessionOverlayTags.GlowPlaceKey])
    val field = rule.onNodeWithTag(SESSION_FIELD_TAG).fetchSemanticsNode().boundsInRoot
    assertTrue("dal fondo, oltre il campo: $field ${glow.boundsInRoot}", glow.boundsInRoot.bottom > field.bottom && glow.boundsInRoot.top < field.top)
  }

  @Test fun openButtonHasSingleTalkBackLabel() {
    mount()
    rig.state.value = AssistantState.Answering("domanda", "Una risposta che si forma", provider)
    advance()
    val node = rule.onNodeWithTag(SessionOverlayTags.Open).fetchSemanticsNode()
    assertEquals(listOf("Continua nell'app"), node.config[SemanticsProperties.ContentDescription])
    // N-3: nessun testo «Apri» duplicato sul nodo semantico del pulsante.
    assertTrue(SemanticsProperties.Text !in node.config)
  }

  @Test fun pearlMutesWhenCardShowsStatus() {
    mount()
    rig.state.value = AssistantState.Working("domanda", 1, 2, "thinking", 0, provider)
    advance()
    assertEquals(false, pearls().single().announce)
  }
}
