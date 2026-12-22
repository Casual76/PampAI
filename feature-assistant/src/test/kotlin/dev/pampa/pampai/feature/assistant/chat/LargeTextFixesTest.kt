package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.chat.Greetings
import dev.pampa.pampai.core.assistant.runtime.ExactModel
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
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6b1 · Il testo al 200 % del collaudo sull'emulatore (§ 11.4 B3), con il testo misurato davvero (grafica
 * nativa di Robolectric): D2 il chip del modello, D3 i tasti del consiglio, D4 il saluto della chat vuota.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
class LargeTextFixesTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun show(content: @Composable () -> Unit) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
        PampaiTheme(EngineSettings()) { content() }
      }
    }
    rule.mainClock.advanceTimeBy(200)
  }

  /** Il testo misurato di [text], dall'albero non unito. */
  private fun layoutOf(text: String): TextLayoutResult {
    val node = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
    val out = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!(out)
    return out.first()
  }

  /**
   * F12.pampai.6b3 (§ 4) · I suggerimenti della pagina vuota senza app collegate e senza chat da riprendere (i valori di serie
   * di `EmptyGreeting`): i due generali e «Che tempo fa oggi?».
   */
  private fun shownAt(hour: Int): List<String> = Greetings.emptyPage(Greetings.band(hour), emptyList(), hasLastChat = false).map { it.label }

  /** Vero se il nodo si vede tutto: i suoi confini visibili (tagliati dai genitori) sono alti quanto lui. */
  private fun SemanticsNode.whole(): Boolean = boundsInRoot.height >= size.height - 1f

  /** D2 · La regola: a capo dopo uno spazio o un trattino va bene, in mezzo a una parola no. */
  @Test
  fun wordBreakRule() {
    assertTrue("«Qwe» / «n 3.8»", breaksInsideWord("Qwen 3.8 27B", listOf(3)))
    assertFalse("«Qwen » / «3.8 27B»", breaksInsideWord("Qwen 3.8 27B", listOf(5)))
    assertFalse("«gpt-» / «oss»", breaksInsideWord("gpt-oss", listOf(4)))
    assertFalse("una riga sola", breaksInsideWord("Qwen 3.8 27B", emptyList()))
  }

  /** D2 · Al 200 %, in un chip stretto, la prima parola non ci sta: una riga con l'ellissi, mai spezzata («Qwe» / «n 3....»). */
  @Test
  fun modelChipNeverBreaksInsideWord() {
    val label = "Configurazione 3.8"
    show { Box(Modifier.width(184.dp)) { AssistantModelControl(label, onClick = {}, identity = ExactModel(ProviderId.GROQ, "modello-di-prova")) } }
    val layout = layoutOf(label)
    assertFalse("righe che finiscono a ${(0 until layout.lineCount).map { layout.getLineEnd(it) }}", breaksInsideWord(label, layout))
    assertEquals(1, layout.layoutInput.maxLines)
    // TalkBack sente sempre il nome intero.
    rule.onNodeWithText(label, useUnmergedTree = true).assertExists()
    val chip = rule.onNode(androidx.compose.ui.test.hasContentDescription("Modello: $label")).fetchSemanticsNode()
    assertEquals(listOf("Modello: $label"), chip.config[SemanticsProperties.ContentDescription])
  }

  /** D2 · Con piu' spazio il nome va a capo, ma solo fra parole intere. */
  @Test
  fun modelChipWrapsAtWholeWords() {
    val label = "Llama 3.3 70B Versatile"
    show { Box(Modifier.width(180.dp)) { AssistantModelControl(label, onClick = {}) } }
    val layout = layoutOf(label)
    assertFalse("righe che finiscono a ${(0 until layout.lineCount).map { layout.getLineEnd(it) }}", breaksInsideWord(label, layout))
  }

  /** D3 · Al 200 % i due tasti del consiglio non stanno su una riga: «No, grazie» va sotto, intero. */
  @Test
  fun tipButtonsWrapAndStayWhole() {
    show {
      Box(Modifier.width(300.dp)) {
        ModelTipCard(rotating = false, onChoose = {}, onDismiss = {}, strings = AriaModelStrings, glass = false)
      }
    }
    listOf(AriaModelStrings.tipChoose, AriaModelStrings.tipDismiss).forEach { label ->
      val layout = layoutOf(label)
      assertEquals("$label su una riga", 1, layout.lineCount)
      assertEquals("$label con tutte le lettere", label.length, layout.getLineEnd(0, visibleEnd = true))
      // In altezza la pillola cresce con il testo (`TipAction`): quella dell'engine, alta 32 dp fissi, lo tagliava di 1 dp.
      // In larghezza `didOverflowWidth` non dice niente qui: per un `Text` semplice il paragrafo letto dalla semantica e'
      // largo quanto il vincolo, non quanto il testo.
      assertFalse("$label tagliato in altezza: ${layout.size}, testo alto ${layout.multiParagraph.height}", layout.didOverflowHeight)
      assertTrue("$label si vede tutto", rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().whole())
    }
    val actions = rule.onNodeWithTag(MODEL_TIP_ACTIONS_TAG).fetchSemanticsNode().boundsInRoot
    val dismiss = rule.onNodeWithText(AriaModelStrings.tipDismiss, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("«No, grazie» dentro la riga dei tasti: $dismiss in $actions", dismiss.right <= actions.right + 1f)
  }

  /**
   * D4 · Al 200 %, in una lista bassa, il saluto non ci sta in un'altezza: la riga cresce e la lista scorre. Il titolo
   * si vede intero subito e ogni suggerimento intero scorrendo, in tutte le fasce orarie.
   */
  @Test
  fun emptyGreetingGrowsInsteadOfCutting() {
    val hours = (0..23).distinctBy(Greetings::band)
    val lists = hours.associateWith { LazyListState() }
    val hour = mutableIntStateOf(hours.first())
    val sent = mutableListOf<String>()
    show {
      val now = hour.intValue
      key(now) {
        LazyColumn(Modifier.height(320.dp), state = lists.getValue(now)) {
          item { EmptyGreeting(hour = now) { sent.add(it) } }
        }
      }
    }
    val list = 320.dp.value * rule.density.density
    hours.forEach { now ->
      rule.runOnIdle { hour.intValue = now }
      rule.mainClock.advanceTimeBy(200)
      val item = rule.onNodeWithTag(EMPTY_GREETING_TAG).fetchSemanticsNode()
      assertTrue("la riga e' alta almeno quanto la lista: ${item.size.height} su $list", item.size.height >= list - 1f)
      assertTrue("«Aria» intero", rule.onNodeWithText("Aria", useUnmergedTree = true).fetchSemanticsNode().whole())
      assertFalse("titolo tagliato", layoutOf("Aria").didOverflowHeight)
      shownAt(now).forEach { text ->
        val label = rule.onNodeWithText(text, useUnmergedTree = true)
        // Un solo movimento, con un margine sopra la frase. performScrollTo può
        // ripetere all'infinito lo stesso spostamento frazionario sul bordo del vetro.
        val offset = label.fetchSemanticsNode().positionInRoot.y -
          rule.onNodeWithTag(EMPTY_GREETING_TAG).fetchSemanticsNode().positionInRoot.y
        rule.runOnIdle { lists.getValue(now).requestScrollToItem(0, (offset - list / 4).toInt().coerceAtLeast(0)) }
        rule.mainClock.advanceTimeBy(200)
        val layout = layoutOf(text)
        assertFalse("«$text» schiacciato: ${layout.size}, testo alto ${layout.multiParagraph.height}", layout.didOverflowHeight)
        assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertTrue("«$text» intero", label.fetchSemanticsNode().whole())
        if (text == Greetings.general(Greetings.Band.MEZZOGIORNO).first()) {
          System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage(File(it, "saluto-grande.png").absolutePath) }
        }
        rule.onNodeWithText(text).performClick()
        rule.mainClock.advanceTimeBy(300)
      }
    }
    assertEquals(hours.flatMap { shownAt(it) }, sent)
  }
}
