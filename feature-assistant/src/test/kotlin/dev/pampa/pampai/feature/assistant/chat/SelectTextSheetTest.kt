package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2, giro 1 di correzioni (D-2 del collaudo sull'emulatore; note 6 e 7 della verifica dell'interfaccia; § 9.6) ·
 * Il foglio «Seleziona testo»: il testo si seleziona davvero, i link si aprono, il testo ha i margini laterali delle pagine,
 * al 200 % scorre fino in fondo coi due tasti sempre raggiungibili, e girando lo schermo resta aperto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SelectTextSheetTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  /** Il menu di sistema della selezione, finto: conta le volte che si apre. */
  private class Toolbar : TextToolbar {
    var shown = 0
    override val status: TextToolbarStatus get() = if (shown > 0) TextToolbarStatus.Shown else TextToolbarStatus.Hidden
    override fun hide() = Unit
    override fun showMenu(
      rect: Rect,
      onCopyRequested: (() -> Unit)?,
      onPasteRequested: (() -> Unit)?,
      onCutRequested: (() -> Unit)?,
      onSelectAllRequested: (() -> Unit)?,
    ) {
      shown++
    }
  }

  private val toolbar = Toolbar()

  /** La pagina, col testo a [fontScale] (200 % come nel passo B4 del collaudo). */
  private fun app(f: ChatVmFixture, fontScale: Float = 1f): @Composable () -> Unit = {
    val density = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(
      LocalTextToolbar provides toolbar,
      androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale),
    ) {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
  }

  private fun fixture(text: String): ChatVmFixture = ChatVmFixture(context).also { f ->
    f.messages.value = listOf(ChatVmFixture.question(100, "Domanda 0"), ChatVmFixture.answer(101, 100, text))
  }

  /** Apre il foglio dalla pressione lunga sulla risposta che comincia con [start]. */
  private fun openSheet(start: String) {
    rule.onNodeWithText(start, substring = true, useUnmergedTree = true).performTouchInput { longClick() }
    rule.waitForIdle()
    rule.onNodeWithText(SELECT_TEXT_LABEL).performClick()
    rule.waitForIdle()
  }

  /**
   * Il foglio da solo, aperto su [text], col testo a [fontScale]. Senza la pagina della chat: al 200 % lo scorrimento della
   * sua lista, ricomposta tutta insieme da Robolectric, cade in «performMeasureAndLayout called during measure layout».
   */
  private fun sheet(text: String, fontScale: Float = 1f) {
    val message = ChatVmFixture.answer(101, 100, text)
    rule.setContent {
      val density = androidx.compose.ui.platform.LocalDensity.current
      CompositionLocalProvider(
        LocalTextToolbar provides toolbar,
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale),
      ) {
        PampaiTheme(EngineSettings()) {
          SessionModalRoot(1L) { SelectTextSheet(message = message, onDismiss = {}) }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun inSheet(text: String) = hasText(text, substring = true) and hasAnyAncestor(hasTestTag(SELECT_TEXT_TAG))

  /**
   * Nota 7 · Il testo del foglio si seleziona: la pressione lunga apre la selezione (la lente, le maniglie o il menu di
   * sistema). Con `selectable = false` non succede niente. La lente di Android sotto Robolectric cade alla chiusura: qui e'
   * finta ([QuietMagnifier]) e conta le volte che si mostra.
   */
  @Test
  @Config(shadows = [QuietMagnifier::class])
  fun sheetTextIsSelectable() {
    QuietMagnifier.shown = 0
    sheet("Il codice `np.array([[1, 2]])` resta intero, e si seleziona.")
    rule.onNode(inSheet("resta intero"), useUnmergedTree = true).performTouchInput { longClick(center) }
    rule.waitForIdle()
    val handles = rule.onAllNodes(SemanticsMatcher("maniglia della selezione") { node -> node.config.any { it.key.name == "SelectionHandleInfo" } }, useUnmergedTree = true)
      .fetchSemanticsNodes().size
    println("selezione: lente=${QuietMagnifier.shown} maniglie=$handles menu=${toolbar.shown}")
    assertTrue("niente selezione: lente=${QuietMagnifier.shown} maniglie=$handles menu=${toolbar.shown}", QuietMagnifier.shown > 0 || handles > 0 || toolbar.shown > 0)
  }

  /** § 9.6 · Un link nel foglio si apre, come nella bolla. */
  @Test
  fun sheetLinkOpens() {
    sheet("Il link alla pagina, da aprire anche dal foglio:\n\n[la pagina di prova](https://example.com/pampai/prova)")
    rule.onNode(inSheet("la pagina di prova"), useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals("https://example.com/pampai/prova", shadowOf(rule.activity).nextStartedActivity?.dataString)
  }

  /**
   * D-2 · Il testo ha i margini laterali delle pagine ([FluidMetrics.ScreenEdgeMargin]); al 200 % il testo lungo scorre fino
   * in fondo, e «Copia tutto» e «Chiudi» restano sullo schermo, sotto il testo.
   */
  @Test
  fun bigTextScrollsToTheEnd() {
    val long = (1..30).joinToString("\n\n") { "Paragrafo $it della risposta di prova, abbastanza lungo da andare a capo." } +
      "\n\nFine della risposta di prova."
    sheet(long, fontScale = 2f)
    val decor = rule.activity.window.decorView
    val window = Rect(0f, 0f, decor.width.toFloat(), decor.height.toFloat())
    val margin = with(rule.density) { FluidMetrics.ScreenEdgeMargin.toPx() }
    val text = rule.onNode(inSheet("Paragrafo 1 "), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("margine a sinistra: ${text.left}", text.left >= margin - 0.5f)
    assertTrue("margine a destra: ${window.right - text.right}", window.right - text.right >= margin - 0.5f)
    listOf(SELECT_COPY_ALL_TAG, SELECT_CLOSE_TAG).forEach { tag ->
      val button = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      assertTrue("$tag sullo schermo: $button in $window", button.bottom <= window.bottom + 0.5f && button.top >= window.top)
    }
    val scroll = rule.onNodeWithTag(SELECT_TEXT_SCROLL_TAG, useUnmergedTree = true)
    assertTrue("il testo scorre", (scroll.fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f)
    scroll.performScrollToNode(hasText("Fine della risposta di prova", substring = true))
    rule.waitForIdle()
    rule.onNode(inSheet("Fine della risposta di prova"), useUnmergedTree = true).assertIsDisplayed()
    val end = rule.onNode(inSheet("Fine della risposta di prova"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val copy = rule.onNodeWithTag(SELECT_COPY_ALL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("la fine del testo sta sopra i tasti", end.bottom <= copy.top + 0.5f)
  }

  /** Giro 3 (N-H) · Al 200 %, su un telefono stretto, «Copia tutto» va su due righe: «Chiudi» accanto e' alto uguale, e i due tasti stanno allineati. */
  @Test
  @Config(qualifiers = "w320dp-h760dp-xxhdpi")
  fun bigTextButtonsHaveOneHeight() {
    sheet("Una risposta breve da copiare.", fontScale = 2f)
    val copy = rule.onNodeWithTag(SELECT_COPY_ALL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val close = rule.onNodeWithTag(SELECT_CLOSE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals("la stessa altezza: $copy / $close", copy.height, close.height, 0.5f)
    assertEquals("lo stesso bordo in alto", copy.top, close.top, 0.5f)
  }

  /** Nota 7 dell'interfaccia, D-2 · Girando lo schermo il foglio resta aperto sulla stessa risposta. */
  @Test
  fun rotationKeepsTheSheet() {
    val f = fixture("Una risposta da selezionare anche dopo la rotazione.")
    rule.setContent(app(f))
    rule.waitForIdle()
    openSheet("Una risposta")
    rule.onNode(inSheet("dopo la rotazione"), useUnmergedTree = true).assertExists()
    rule.activityRule.scenario.recreate()
    rule.activityRule.scenario.onActivity { activity -> activity.setContent(content = app(f)) }
    rule.waitForIdle()
    rule.onNode(inSheet("dopo la rotazione"), useUnmergedTree = true).assertExists()
  }
}

/** La lente di Android, finta: sotto Robolectric la vera cade quando si chiude (la sua superficie non c'e'). */
@org.robolectric.annotation.Implements(android.widget.Magnifier::class)
class QuietMagnifier {
  @org.robolectric.annotation.Implementation
  fun show(sourceCenterX: Float, sourceCenterY: Float) {
    shown++
  }

  @org.robolectric.annotation.Implementation
  fun show(sourceCenterX: Float, sourceCenterY: Float, magnifierCenterX: Float, magnifierCenterY: Float) {
    shown++
  }

  @org.robolectric.annotation.Implementation
  fun dismiss() = Unit

  @org.robolectric.annotation.Implementation
  fun update() = Unit

  companion object {
    @JvmStatic var shown = 0
  }
}
