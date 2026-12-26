package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.pampa.pampai.feature.assistant.chat.simulateKeyboard
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 2.0.2 · Il pop-up come «Scrivi a Siri»: si chiude toccando la pagina, trascinando giù il campo o dal menu della Perla; lo
 * schermo allegato finisce nel campo; la pagina sotto la nebbia si ammorbidisce una volta sola.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xhdpi")
class SessionSiriPopupTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val rig = SessionRig(scope)
  private var hidden = 0
  private val expanded = mutableListOf<Long?>()

  @After fun tearDown() = scope.cancel()

  private fun mount(reduced: Boolean = false, screenshot: Boolean = false, realInsets: Boolean = false) {
    rig.controller.onShow(startVoice = false)
    if (screenshot) {
      rig.screen.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
      rig.screen.setScreenshot(Bitmap.createBitmap(800, 1720, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.rgb(250, 180, 40)) })
    }
    rule.mainClock.autoAdvance = false
    val actions = SessionActions(hide = { hidden++ }, expand = { expanded += it }, openAssistSettings = {}, chip = {})
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        val overlay = @androidx.compose.runtime.Composable {
          SessionModalRoot(rig.controller.shownStamp) {
            PampaiSessionOverlay(rig.controller, actions, testWindow = if (realInsets) null else SessionWindowGeometry(0, 0, 800, 1720, 800, 1720, imeBottom = 600))
          }
        }
        if (reduced) FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = 0f)) { overlay() } else overlay()
      }
    }
    settle()
  }

  private fun settle(times: Int = 6) {
    repeat(times) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(200) }
    rule.waitForIdle()
  }

  private fun field() = rule.onNodeWithTag(SESSION_FIELD_TAG).fetchSemanticsNode().boundsInRoot

  @Test fun touchingThePageCloses() {
    mount()
    rule.onRoot().performTouchInput { down(center.copy(y = 120f)); up() }
    settle()
    assertEquals(1, hidden)
  }

  @Test fun talkBackClosesFromThePage() {
    mount()
    val close = rule.onNodeWithContentDescription("Chiudi Aria").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
    rule.runOnUiThread { close() }
    settle()
    assertEquals(1, hidden)
  }

  @Test fun reducedMotionClosesAtOnce() {
    mount(reduced = true)
    rule.onRoot().performTouchInput { down(center.copy(y = 120f)); up() }
    rule.waitForIdle()
    assertEquals(1, hidden)
  }

  /** Accanto a una bolla c'è la pagina: toccarla chiude, toccare il campo no. */
  @Test fun onlyThePiecesHoldTheTouch() {
    mount()
    val bubble = rule.onNodeWithTag(SessionSuggestionTags.Row).fetchSemanticsNode().boundsInRoot
    rule.onNodeWithTag(SESSION_FIELD_TAG).performTouchInput { down(center); up() }
    settle()
    assertEquals(0, hidden)
    rule.onRoot().performTouchInput { down(Offset(760f, bubble.center.y)); up() }
    settle()
    assertEquals(1, hidden)
  }

  @Test fun draggingTheFieldDownCloses() {
    mount()
    val before = field()
    val near = with(rule.density) { 30.dp.toPx() }
    val far = with(rule.density) { 150.dp.toPx() }
    // Un tratto corto e lento torna su.
    rule.onNodeWithTag(SESSION_FIELD_TAG).performTouchInput {
      down(center); repeat(6) { moveBy(Offset(0f, near / 6f), 60) }; advanceEventTime(400); up()
    }
    settle()
    assertEquals(0, hidden)
    assertEquals(before.top, field().top, 1f)
    rule.onNodeWithTag(SESSION_FIELD_TAG).performTouchInput {
      down(center); repeat(10) { moveBy(Offset(0f, far / 10f), 20) }; up()
    }
    settle()
    assertEquals(1, hidden)
  }

  @Test fun thePearlMenuOpensTheAppAndCloses() {
    mount()
    fun open() { rule.onNodeWithTag(SessionOverlayTags.Menu).performClick(); settle() }
    open()
    rule.onNodeWithText("Modello gratuito").assertIsDisplayed()
    rule.onNode(hasText("Apri in PampAI") and hasClickAction()).performClick()
    settle()
    assertEquals(1, expanded.size)
    open()
    rule.onNode(hasText("Chiudi") and hasClickAction()).performClick()
    settle()
    assertEquals(1, hidden)
  }

  /** Con la tastiera vera aperta il menu sta tutto sopra i tasti e sopra la Perla: un doppio tocco non finisce su «Chiudi». */
  @Test fun theMenuStaysAboveTheKeysAndThePearl() {
    mount(realInsets = true)
    rule.runOnUiThread { rule.activity.simulateKeyboard(300) }
    settle()
    val pearl = rule.onNodeWithTag(SessionOverlayTags.Menu).fetchSemanticsNode().boundsInRoot
    assertTrue("il campo sta sopra i tasti: $pearl", pearl.bottom <= 1720f - 600f)
    rule.onNodeWithTag(SessionOverlayTags.Menu).performClick()
    settle()
    val close = rule.onNode(hasText("Chiudi") and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    assertTrue("«Chiudi» sta sopra la Perla: $close $pearl", close.bottom <= pearl.top + 1f)
  }

  /** Mandata la domanda il tasto resta Stop finché Aria comincia: niente microfono per qualche fotogramma. */
  @Test fun afterSendingTheKeyStaysStop() {
    mount()
    rig.controller.draft.value = "Che ore sono?"
    settle(2)
    rule.onNodeWithTag("aria-final-action").performClick()
    repeat(8) {
      rule.waitForIdle(); rule.mainClock.advanceTimeByFrame()
      rule.onNodeWithContentDescription("Ferma").assertExists()
    }
    rig.state.value = AssistantState.Working("Che ore sono?", 0, 1, "thinking", 0, ProviderId.defaultOrder.first())
    settle(1)
    rule.onNodeWithContentDescription("Ferma").assertExists()
    rig.state.value = AssistantState.Idle
    settle()
    rule.onNodeWithContentDescription("Ferma").assertDoesNotExist()
  }

  /** Allegato lo schermo il suo tasto lascia il posto; tolta la foto ritorna. */
  @Test fun theScreenGoesIntoTheFieldAndBack() {
    mount(screenshot = true)
    val before = field()
    rule.onNodeWithContentDescription("Allega lo schermo").performClick()
    settle()
    assertEquals(1, rig.controller.attachments.value.size)
    rule.onNodeWithContentDescription("Allega lo schermo").assertDoesNotExist()
    val remove = rule.onNodeWithContentDescription("Togli schermo.jpg").fetchSemanticsNode().boundsInRoot
    assertTrue("la foto sta dentro il campo: $remove ${field()}", remove.top >= field().top - 1f && field().top < before.top)
    rule.onNodeWithContentDescription("Togli schermo.jpg").performClick()
    settle()
    rule.onNodeWithContentDescription("Allega lo schermo").assertIsDisplayed()
    assertEquals(before.top, field().top, 1f)
  }

  @Test fun underAnAnswerTheFieldAsksForMore() {
    mount()
    rule.onNodeWithText(SessionPlaceholder).assertIsDisplayed()
    rig.state.value = AssistantState.Answering("domanda", "Una risposta", ProviderId.defaultOrder.first())
    settle()
    rule.onNodeWithText(SessionFollowUpPlaceholder).assertIsDisplayed()
    val card = rule.onNodeWithTag(SessionOverlayTags.Card).fetchSemanticsNode().boundsInRoot
    assertTrue("la scheda sta sopra il campo, staccata: $card ${field()}", card.bottom < field().top)
  }

  // ---- la rilettura del 26/12

  /** Il telefono si blocca col pop-up aperto: la foto dell'app di prima non resta sopra il blocco, e non si ritaglia più. */
  @Test fun lockingTakesThePageAway() {
    mount(screenshot = true)
    assertNotNull(rig.screen.current.screenshot)
    rule.onNodeWithTag(SessionOverlayTags.Menu).performClick()
    settle()
    rig.screen.setLockscreen(true)
    settle()
    assertTrue("la foto se n'è andata davvero", rig.screen.current.screenshot == null)
    rule.onNode(hasText("Apri in PampAI") and hasClickAction()).assertDoesNotExist()
    rule.onRoot().performTouchInput { down(Offset(200f, 200f)); moveBy(Offset(300f, 300f)); moveBy(Offset(50f, 50f)) }
    settle(1)
    assertEquals("niente ritaglio", false, rig.controller.selecting.value)
    rule.onRoot().performTouchInput { up() }
    assertEquals(false, rig.controller.attachScreen())
    assertTrue(rig.controller.attachments.value.isEmpty())
  }

  private fun answer(text: String) {
    rig.state.value = AssistantState.Answering("domanda", text, ProviderId.defaultOrder.first())
    settle()
  }

  private fun drag(from: Offset, by: Float, steps: Int = 10) = rule.onRoot().performTouchInput {
    down(from); repeat(steps) { moveBy(Offset(0f, by / steps), 20) }; up()
  }

  /** La scheda si trascina giù anche tenendola dal testo, che scorre e si tiene il dito. */
  @Test fun draggingTheAnswerDownCloses() {
    mount()
    answer("Una risposta breve, che non ha niente da scorrere.")
    val card = rule.onNodeWithTag(SessionOverlayTags.Card).fetchSemanticsNode().boundsInRoot
    drag(Offset(card.center.x, card.bottom - 40f), with(rule.density) { 160.dp.toPx() })
    settle()
    assertEquals(1, hidden)
  }

  /** Chi torna su a rileggere una risposta lunga arriva in cima e si ferma lì: il gesto non chiude. */
  @Test fun readingBackUpDoesNotClose() {
    mount()
    // Finita: mentre si forma il testo si segue da solo fino in fondo, e la cima non si raggiungerebbe mai.
    rig.state.value = AssistantState.Done("domanda", (1..80).joinToString("\n\n") { "Paragrafo numero $it di una risposta lunga." },
      emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 10L)
    settle()
    val card = rule.onNodeWithTag(SessionOverlayTags.Card).fetchSemanticsNode().boundsInRoot
    val body = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(hasTestTag(SessionOverlayTags.Card)))
    fun at() = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 250f - at()) }
    settle()
    assertEquals("si comincia poco sotto la cima", 250f, at(), 2f)
    // Quasi metà del gesto avanza oltre la cima: molto più dei 90 dp che chiudono.
    drag(Offset(card.center.x, card.top + 200f), 900f, steps = 30)
    settle()
    assertEquals("la cima è raggiunta", 0f, at(), 0f)
    assertEquals(0, hidden)
    assertEquals("la scheda è al suo posto", card.top, rule.onNodeWithTag(SessionOverlayTags.Card).fetchSemanticsNode().boundsInRoot.top, 1f)
  }

  @Test fun backWhileCroppingCancelsTheCrop() {
    mount(screenshot = true)
    rule.onRoot().performTouchInput { down(Offset(200f, 200f)); moveBy(Offset(200f, 200f)); moveBy(Offset(100f, 100f)) }
    settle(1)
    assertTrue(rig.controller.selecting.value)
    assertTrue(rig.controller.onBack())
    settle(1)
    rule.onRoot().performTouchInput { moveBy(Offset(60f, 60f)); up() }
    settle()
    assertTrue("alzare il dito non allega", rig.controller.attachments.value.isEmpty())
    assertEquals(false, rig.controller.selecting.value)
  }

  /** Una seconda pressione a pop-up aperto: bolle e campo restano dove sono, non rientrano da capo. */
  @Test fun aSecondPressDoesNotReplayTheEntrance() {
    mount()
    fun bubbles() = rule.onNodeWithTag(SessionSuggestionTags.bubble("system:timer")).fetchSemanticsNode().boundsInRoot
    val before = bubbles()
    val at = field()
    rule.runOnUiThread { rig.controller.onShow(startVoice = false) }
    rule.waitForIdle()
    repeat(2) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
    assertEquals(before, bubbles())
    assertEquals(at, field())
  }

  // ---- senza schermo

  @Test fun theFlightLandsExactlyOnTheMiniature() {
    val page = Rect(0f, 0f, 1080f, 2400f)
    val miniature = Rect(84f, 1500f, 228f, 1692f)
    assertEquals(page, flightBox(page, miniature, 0f))
    val end = flightBox(page, miniature, 1f)
    assertEquals(miniature.left, end.left, 0.5f)
    assertEquals(miniature.top, end.top, 0.5f)
    assertEquals(miniature.right, end.right, 0.5f)
    assertEquals(miniature.bottom, end.bottom, 0.5f)
    val half = flightBox(page, miniature, 0.5f)
    assertTrue("a metà è già molto più piccola: ${half.width}", half.width < page.width * 0.4f)
  }

  /** Una pagina metà nera e metà bianca: lontano dal confine i colori restano, sul confine si fondono. */
  @Test fun theSoftPageKeepsItsColoursAndLosesItsEdges() {
    val page = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply {
      eraseColor(AndroidColor.WHITE)
      android.graphics.Canvas(this).drawRect(0f, 0f, 1080f, 1200f, android.graphics.Paint().apply { color = AndroidColor.BLACK })
    }
    val small = shrinkPage(page)
    assertNotNull(small)
    val soft = softenPage(small!!)
    assertEquals(108, soft.width)
    fun grey(y: Int) = AndroidColor.red(soft.getPixel(54, y))
    assertTrue("in alto resta nera: ${grey(10)}", grey(10) < 6)
    assertTrue("in basso resta bianca: ${grey(soft.height - 10)}", grey(soft.height - 10) > 249)
    assertTrue("sul confine è grigia: ${grey(soft.height / 2)}", grey(soft.height / 2) in 90..165)
    // Lo screenshot dello store non si tocca.
    assertTrue(!page.isRecycled)
  }

  @Test fun aRecycledPageIsLeftAlone() {
    val page = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { recycle() }
    assertEquals(null, shrinkPage(page))
  }

  /** La luce accelera e rallenta, non scatta; i colori sotto i tasti cambiano poche volte al secondo. */
  @Test fun theLightChasesItsSpeed() {
    val light = SessionLight()
    val start = light.angle
    light.advance(0.016f, SessionLight.ThinkingSpeed)
    val first = light.angle - start
    assertTrue("il primo passo è ancora calmo: $first", first < SessionLight.ThinkingSpeed * 0.016f * 0.5f)
    val drift = light.drift
    light.advance(0.008f, SessionLight.CalmSpeed)
    assertEquals(drift, light.drift, 0f)
    repeat(200) { light.advance(0.016f, SessionLight.ThinkingSpeed) }
    val before = light.angle
    light.advance(0.016f, SessionLight.ThinkingSpeed)
    assertEquals(SessionLight.ThinkingSpeed * 0.016f, (light.angle - before + 360f) % 360f, 0.1f)
  }
}
