package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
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
 * L'anello del contesto accanto al chip del modello, nel composer vero della chat: i pixel (pieno, tratteggiato,
 * vuoto, rosso oltre l'80%), il tocco (pop-up col numero, distinto dal chip del modello), TalkBack, la chat vuota.
 * Le catture in chiaro e in scuro finiscono in SCREENSHOT_DIR come quelle di [ChatScreenshots].
 *
 * Usano solo il composer, lo stato della chat e un tag: compilano anche sul codice di prima, dove l'anello non c'e'.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ContextRingUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
  private val ring = "aria-context-ring"
  private val million = 1_048_576

  private val exchange = listOf(
    Message(1L, 1L, MessageRole.USER, "Cosa c'e' in questa foto?", emptyList(), MessageStatus.DONE, null, 1_000L, AskMode.TEXT),
    Message(2L, 1L, MessageRole.ASSISTANT, "Un gatto su un divano.", emptyList(), MessageStatus.DONE, null, 2_000L, AskMode.TEXT, parentId = 1L),
  )

  private fun chat(context: ContextEstimate?, messages: List<Message> = exchange) = ChatUiState(
    messages = messages,
    settings = AiSettings(enabled = true),
    keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L)),
    context = context,
  )

  private val ui = mutableStateOf(chat(null))
  private val theme = mutableStateOf(ThemeMode.LIGHT)
  private var primary = Color.Unspecified
  private var error = Color.Unspecified

  private fun mount(initial: ChatUiState, reduced: Boolean = false) {
    ui.value = initial
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = theme.value, dynamicColorEnabled = false)) {
        val scheme = MaterialTheme.colorScheme
        SideEffect { primary = scheme.primary; error = scheme.error }
        androidx.compose.runtime.CompositionLocalProvider(
          dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy provides
            dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy(if (reduced) 0f else 1f),
        ) {
        SessionModalRoot(1L) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
              Composer(backdrop = rememberChatBackdrops().canvas, state = ui.value, composer = rememberComposerState())
            }
          }
        }
      }
    }
    }
    rule.waitForIdle()
  }

  private fun show(context: ContextEstimate, mode: ThemeMode) {
    rule.runOnIdle { theme.value = mode; ui.value = chat(context) }
    rule.waitForIdle()
  }

  private fun capture(name: String): Bitmap {
    val file = File(out, "$name.png")
    rule.onNodeWithTag(ring).captureRoboImage(file.absolutePath)
    return requireNotNull(BitmapFactory.decodeFile(file.absolutePath)) { "cattura illeggibile: $file" }
  }

  private fun distance(rgb: Int, color: Color): Double {
    val r = (rgb shr 16 and 0xFF) - color.red * 255
    val g = (rgb shr 8 and 0xFF) - color.green * 255
    val b = (rgb and 0xFF) - color.blue * 255
    return sqrt((r * r + g * g + b * b).toDouble())
  }

  /** Sul raggio a [angle] gradi da mezzogiorno, in senso orario: il pixel piu' vicino a [color] e la sua distanza. */
  private fun nearest(image: Bitmap, angle: Double, color: Color): Pair<Int, Double> {
    val cx = image.width / 2.0
    val cy = image.height / 2.0
    val radians = angle * PI / 180
    var best = 0
    var bestDistance = Double.MAX_VALUE
    var r = image.width * 0.12
    while (r <= image.width * 0.48) {
      val x = (cx + sin(radians) * r).toInt().coerceIn(0, image.width - 1)
      val y = (cy - cos(radians) * r).toInt().coerceIn(0, image.height - 1)
      val rgb = image.getPixel(x, y)
      val d = distance(rgb, color)
      if (d < bestDistance) { bestDistance = d; best = rgb }
      r += 0.5
    }
    return best to bestDistance
  }

  private fun angles(from: Int, to: Int) = (from..to step 4).map { it.toDouble() }

  /** La parte degli angoli in cui l'anello e' pieno di [color]. */
  private fun solid(image: Bitmap, angles: List<Double>, color: Color) =
    angles.count { nearest(image, it, color).second < 60 }.toDouble() / angles.size

  /** La parte degli angoli tinti di [color], piu' vicini a lui della traccia vuota a [reference] gradi. */
  private fun tinted(image: Bitmap, angles: List<Double>, color: Color, reference: Double): Double {
    val track = distance(nearest(image, reference, color).first, color)
    return angles.count { nearest(image, it, color).second < track * 0.8 }.toDouble() / angles.size
  }

  @Test fun `il numero vero riempie l'anello pieno, in senso orario da mezzogiorno`() {
    mount(chat(null))
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(ContextEstimate(million / 2, million, measured = true), mode)
      val image = capture("anello-meta-vero-${mode.name.lowercase()}")
      val filled = solid(image, angles(15, 165), primary)
      val empty = solid(image, angles(195, 345), primary)
      println("$mode meta' vera: pieno $filled, vuoto $empty")
      assertTrue("$mode: la meta' piena non e' piena ($filled)", filled >= 0.9)
      assertTrue("$mode: la meta' vuota e' piena ($empty)", empty <= 0.1)
    }
  }

  @Test fun `la stima si vede tratteggiata e piu' chiara`() {
    mount(chat(null))
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(ContextEstimate(million / 2, million, measured = false), mode)
      val image = capture("anello-meta-stima-${mode.name.lowercase()}")
      val half = angles(15, 165)
      val full = solid(image, half, primary)
      val tint = tinted(image, half, primary, reference = 270.0)
      println("$mode meta' stimata: pieno $full, tinto $tint")
      assertTrue("$mode: la stima ha il colore pieno del numero vero ($full)", full <= 0.1)
      assertTrue("$mode: la stima non si vede ($tint)", tint >= 0.25)
      assertTrue("$mode: la stima non e' tratteggiata ($tint)", tint <= 0.85)
    }
  }

  @Test fun `senza finestra nota l'anello non si riempie`() {
    mount(chat(null))
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(ContextEstimate(5_000, null, measured = true), mode)
      val image = capture("anello-senza-finestra-${mode.name.lowercase()}")
      val all = angles(0, 356)
      val near = all.count { nearest(image, it, primary).second < 120 }.toDouble() / all.size
      println("$mode senza finestra: tinto $near")
      // Prima si controlla che l'anello ci sia: senza, non c'e' niente da riempire per forza.
      rule.onNodeWithTag(ring).assertIsDisplayed()
      assertTrue("$mode: senza finestra l'anello si riempie ($near)", near <= 0.05)
    }
  }

  @Test fun `oltre l'80 per cento l'anello diventa del colore di avviso`() {
    mount(chat(null))
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(ContextEstimate((million * 0.9).toInt(), million, measured = true), mode)
      val image = capture("anello-avviso-${mode.name.lowercase()}")
      val warned = solid(image, angles(15, 300), error)
      val normal = solid(image, angles(0, 356), primary)
      println("$mode al 90%: avviso $warned, normale $normal")
      assertTrue("$mode: oltre l'80% non c'e' il colore di avviso ($warned)", warned >= 0.9)
      assertTrue("$mode: oltre l'80% resta il colore normale ($normal)", normal <= 0.05)
    }
  }

  @Test fun `una quota piccola si vede lo stesso, non e' zero`() {
    mount(chat(null))
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(ContextEstimate(13_000, million, measured = true), mode)
      val image = capture("anello-poco-${mode.name.lowercase()}")
      val top = solid(image, listOf(0.0, 2.0, 4.0), primary)
      println("$mode all'1%: in cima $top")
      assertTrue("$mode: all'1% l'anello sembra vuoto", top > 0.0)
    }
  }

  @Test fun contextOpensWithoutModelMenu() {
    val state = chat(ContextEstimate(13_000, million, measured = true))
    mount(state)
    val node = rule.onNodeWithTag(ring)
    node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    rule.onNodeWithContentDescription("Modello: ${modelLabel(state, ComposerModel().thinkingAuto)}").assertDoesNotExist()
    val ringBounds = node.fetchSemanticsNode().boundsInRoot
    node.performClick()
    rule.waitForIdle()
    rule.onNodeWithText("13k di 1M token").assertIsDisplayed()
    rule.onNodeWithText("Chi risponde").assertDoesNotExist()
    // Il pop-up nasce dall'anello (lo stile dei pop-up dell'engine: cresce sopra cio' che e' stato toccato), resta
    // nello schermo e non scende sotto il composer.
    rule.onNodeWithText("Contesto usato").assertIsDisplayed()
    rule.onNodeWithText("1%").assertIsDisplayed()
    val popup = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val composer = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    assertTrue("il pop-up non nasce dall'anello: $popup $ringBounds $composer", popup.bottom < composer.top && popup.right > ringBounds.center.x && popup.left < ringBounds.center.x)
    assertTrue("il pop-up esce dallo schermo: $popup $screen", popup.left >= screen.left && popup.right <= screen.right)
    rule.onRoot().captureRoboImage(File(out, "anello-pop-up-light.png").absolutePath)

    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    rule.onNodeWithText("13k di 1M token").assertDoesNotExist()

    rule.onNodeWithText("Chi risponde").assertDoesNotExist()
    rule.onNodeWithText("13k di 1M token").assertDoesNotExist()
  }

  @Test fun contextBetweenTextAndSend() {
    mount(chat(ContextEstimate(13_000, million, measured = true)))
    val input = rule.onNode(androidx.compose.ui.test.hasSetTextAction(), useUnmergedTree = true)
    input.performTextInput("Domani")
    rule.waitForIdle()
    val text = input.fetchSemanticsNode().boundsInRoot
    val meter = rule.onNodeWithTag(ring).fetchSemanticsNode().boundsInRoot
    val send = rule.onNodeWithContentDescription("Invia").fetchSemanticsNode().boundsInRoot
    val field = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    assertTrue("il testo e il contesto condividono la riga", text.center.y in meter.top..meter.bottom)
    assertTrue("ordine campo, anello e invio", text.right <= meter.left + 1 && meter.right <= send.left + 1)
    assertTrue("una riga a riposo", field.height <= with(rule.density) { 64.dp.toPx() })
    rule.onNodeWithTag(ring).performClick()
    rule.onNodeWithText("Domani", useUnmergedTree = true).assertExists()
  }

  @Test fun reducedMotionJoinsWithoutSpring() {
    mount(chat(ContextEstimate(13_000, million)), reduced = true)
    fun edge() = rule.onNodeWithTag(ring).fetchSemanticsNode().boundsInRoot.right
    val start = edge()
    rule.mainClock.autoAdvance = false
    rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performClick()
    rule.mainClock.advanceTimeBy(80)
    val immediate = edge()
    rule.mainClock.advanceTimeBy(600)
    assertTrue("il campo si unisce anche senza effetti", immediate > start)
    assertEquals("nessuna coda di animazione", immediate, edge(), 0.1f)
  }

  @Test fun focusJoinsFieldToVoiceButton() {
    mount(chat(ContextEstimate(13_000, million, measured = true)))
    val field = rule.onNode(androidx.compose.ui.test.hasSetTextAction(), useUnmergedTree = true)
    fun ringRight() = rule.onNodeWithTag(ring).fetchSemanticsNode().boundsInRoot.right
    fun voice() = rule.onNodeWithContentDescription(AriaChatStrings.voiceStart).fetchSemanticsNode().boundsInRoot
    fun shot(stage: String) {
      rule.onNodeWithTag("aria-composer").captureRoboImage(File(out, "apertura-$stage.png").absolutePath)
    }
    shot("1-riposo")
    val start = ringRight()
    val mic = voice()
    rule.mainClock.autoAdvance = false
    field.performClick()
    rule.mainClock.advanceTimeBy(80)
    val middle = ringRight()
    shot("2-in-corso")
    rule.mainClock.advanceTimeBy(600)
    val end = ringRight()
    shot("3-aperto")
    println("Bordo destro anello in px: $start, $middle, $end")
    assertTrue("il campo si estende per gradi: $start, $middle, $end", start < middle && middle < end)
    assertTrue("l'anello rimane prima del microfono", end <= voice().left + 1f)
    assertTrue("il bersaglio del microfono resta stabile", kotlin.math.abs(mic.center.x - voice().center.x) <= 1f)
    field.performTextInput("Domani")
    rule.mainClock.advanceTimeBy(500)
    shot("4-invio")
    val send = rule.onNodeWithContentDescription(AriaChatStrings.send).fetchSemanticsNode().boundsInRoot
    assertTrue("Invio prende il posto del microfono", kotlin.math.abs(mic.center.x - send.center.x) <= 1f)
  }

  @Test @Config(qualifiers = "w320dp-h730dp-xxhdpi")
  fun contextPrecedesQueuedSendOnNarrowPhone() {
    mount(chat(ContextEstimate(12_800, million)).copy(busyElsewhere = true))
    val input = rule.onNode(androidx.compose.ui.test.hasSetTextAction(), useUnmergedTree = true)
    input.performTextInput("E poi?")
    rule.waitForIdle()
    val stop = rule.onNodeWithContentDescription(AriaChatStrings.stop).fetchSemanticsNode().boundsInRoot
    val meter = rule.onNodeWithTag(ring).fetchSemanticsNode().boundsInRoot
    val queue = rule.onNodeWithContentDescription(AriaChatStrings.sendQueued).fetchSemanticsNode().boundsInRoot
    assertTrue("lo stop rimane autonomo", stop.right <= meter.left + 1)
    assertTrue("l'anello è immediatamente prima dell'invio", kotlin.math.abs(queue.left - meter.right) <= 1)
    val width = input.fetchSemanticsNode().boundsInRoot.width
    assertTrue("il testo mantiene spazio, larghezza $width px", width >= with(rule.density) { 64.dp.toPx() })
  }

  @Test fun `il pop-up della stima e quello senza finestra lo dicono`() {
    mount(chat(ContextEstimate(7_900, million, measured = false)))
    rule.onNodeWithTag(ring).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("7,9k di 1M token").assertIsDisplayed()
    rule.onNodeWithText("Contesto stimato").assertIsDisplayed()
    rule.onNodeWithText("<1%").assertIsDisplayed()
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()

    rule.runOnIdle { theme.value = ThemeMode.DARK; ui.value = chat(ContextEstimate(2_400, null, measured = false)) }
    rule.waitForIdle()
    rule.onNodeWithTag(ring).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("non nota", substring = true).assertIsDisplayed()
    rule.onRoot().captureRoboImage(File(out, "anello-pop-up-senza-finestra-dark.png").absolutePath)
  }

  @Test fun `TalkBack legge la quota e la finestra`() {
    mount(chat(ContextEstimate(13_000, million, measured = true)))
    rule.onNodeWithTag(ring)
      .assert(hasContentDescription("Contesto: 1% di 1 milione"))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    rule.runOnIdle { ui.value = chat(ContextEstimate(2_400, null, measured = false)) }
    rule.onNodeWithTag(ring).assert(hasContentDescription("Contesto: finestra del modello non nota"))
  }

  @Test fun `su una chat vuota l'anello non c'e', dopo la prima risposta si`() {
    mount(chat(ContextEstimate(2_400, million), messages = emptyList()))
    rule.onNodeWithTag(ring).assertDoesNotExist()
    rule.runOnIdle { ui.value = chat(ContextEstimate(2_400, million)) }
    rule.waitForIdle()
    rule.onNodeWithTag(ring).assertIsDisplayed()
  }

  @Test fun `catture del composer con l'anello, in chiaro e in scuro`() {
    mount(chat(null))
    val cases = listOf(
      "vero" to ContextEstimate(13_000, million, measured = true),
      "stima" to ContextEstimate(420_000, million, measured = false),
      "avviso" to ContextEstimate(900_000, million, measured = true),
      "senza-finestra" to ContextEstimate(2_400, null, measured = false),
    )
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for ((name, context) in cases) {
      show(context, mode)
      rule.onNodeWithTag(ring).assertIsDisplayed()
      rule.onNodeWithTag("aria-composer").captureRoboImage(File(out, "composer-anello-$name-${mode.name.lowercase()}.png").absolutePath)
    }
    assertEquals(8, out.listFiles { f -> f.name.startsWith("composer-anello-") }!!.size)
  }
}
