package dev.pampa.pampai.feature.assistant.chat

import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.R as EngineAiUiR
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Attachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Version
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * F12.pampai.6b3 (tappa 6, § 1, § 9.6) · La domanda sulla bolla dell'engine (`FluidUserBubble` / `FluidQueuedBubble`
 * via [AriaQuestion]): Markdown leggero, compattazione, TalkBack, salvataggio/cambio chat, pixel colore e codina P-83,
 * allegati e `below`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class AriaQuestionTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun twentyLines() = (1..20).joinToString("\n") { "Riga $it con **grassetto**." }

  private fun chars450() = buildString {
    append("Domanda lunga di prova per la compattazione. ")
    while (length < 450) append("Questa frase allunga la domanda oltre quattrocento caratteri. ")
  }.trim()

  private fun close(a: Int, b: Int, tol: Int): Boolean =
    abs(AndroidColor.red(a) - AndroidColor.red(b)) <= tol &&
      abs(AndroidColor.green(a) - AndroidColor.green(b)) <= tol &&
      abs(AndroidColor.blue(a) - AndroidColor.blue(b)) <= tol

  /** § 9.6.1 · Markdown leggero disegnato, testo puro (2*3*4, a*b, snake_case, # titolo) intatto. */
  @Test
  fun lightweightMarkdownAndPlainText() {
    val question = "**grassetto**, *corsivo* e `codice`\n- voce elenco\n> citazione di prova\n2*3*4, a*b, snake_case\n# titolo"
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.width(400.dp).padding(16.dp)) {
          UserBubble(ChatVmFixture.question(1, question), onEdit = {}, showEdit = false)
        }
      }
    }
    rule.waitForIdle()
    val texts = rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
    val joined = texts.joinToString("\n") { it.text }
    assertTrue("grassetto reso: $joined", "grassetto" in joined && "**grassetto**" !in joined)
    assertTrue("corsivo reso: $joined", "corsivo" in joined && "*corsivo*" !in joined)
    assertTrue("codice reso: $joined", "codice" in joined && "`codice`" !in joined)
    assertTrue("elenco reso: $joined", "voce elenco" in joined)
    assertTrue("citazione resa: $joined", "citazione di prova" in joined)
    assertTrue("2*3*4 intatto: $joined", "2*3*4" in joined)
    assertTrue("a*b intatto: $joined", "a*b" in joined)
    assertTrue("snake_case intatto: $joined", "snake_case" in joined)
    assertTrue("# titolo intatto: $joined", "# titolo" in joined)
    val spans = texts.flatMap { it.spanStyles.map { r -> r.item } }
    assertTrue("span grassetto presente", spans.any { it.fontWeight == FontWeight.Bold })
    assertTrue("span corsivo presente", spans.any { it.fontStyle == FontStyle.Italic })
    assertTrue("span codice presente", spans.any { it.fontFamily == FontFamily.Monospace })
  }

  /** § 9.6.2 · 20 righe: compatta con «Mostra tutto», tocco apre/chiude, TalkBack, pressione lunga e Copia originale. */
  @Test
  fun long20LinesCompactsTogglesAndMenu() {
    val raw = twentyLines()
    var edited = 0
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          Column(Modifier.width(400.dp).padding(16.dp)) {
            UserBubble(ChatVmFixture.question(10, raw), onEdit = { edited++ }, showEdit = false)
          }
        }
      }
    }
    rule.waitForIdle()
    val showLabel = rule.activity.getString(EngineAiUiR.string.fluid_question_show)
    val hideLabel = rule.activity.getString(EngineAiUiR.string.fluid_question_hide)
    val closedState = rule.activity.getString(EngineAiUiR.string.fluid_question_closed)
    val openState = rule.activity.getString(EngineAiUiR.string.fluid_question_open)
    assertEquals("Mostra tutto", showLabel)
    assertEquals("Mostra meno", hideLabel)
    assertEquals("Compatta", closedState)
    assertEquals("Espansa", openState)

    val surface = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag)
    val compactNode = surface.fetchSemanticsNode()
    val compactHeight = compactNode.boundsInRoot.height
    rule.onNodeWithText(showLabel, useUnmergedTree = true).assertIsDisplayed()
    assertEquals(closedState, compactNode.config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(showLabel, compactNode.config.getOrNull(SemanticsActions.OnClick)?.label)
    val actions = compactNode.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
    assertTrue("azioni TalkBack $actions", listOf("Copia", "Modifica e rinvia", showLabel).all { it in actions })
    val spoken = compactNode.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
    assertTrue("TalkBack legge tutto anche da compatta: $spoken", "Riga 20" in spoken)

    // Tocco apre
    surface.performClick()
    rule.waitForIdle()
    val openNode = surface.fetchSemanticsNode()
    val openHeight = openNode.boundsInRoot.height
    rule.onNodeWithText(hideLabel, useUnmergedTree = true).assertIsDisplayed()
    assertEquals(openState, openNode.config.getOrNull(SemanticsProperties.StateDescription))
    assertTrue("aperta piu' alta ($openHeight > $compactHeight)", openHeight > compactHeight * 1.5f)
    rule.onNode(hasText("Riga 20", substring = true), useUnmergedTree = true).assertExists()

    // Tocco richiude
    surface.performClick()
    rule.waitForIdle()
    rule.onNodeWithText(showLabel, useUnmergedTree = true).assertIsDisplayed()
    assertEquals(closedState, surface.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(compactHeight, surface.fetchSemanticsNode().boundsInRoot.height, 2f)

    // Pressione lunga apre il menu Copia / Modifica e rinvia; Copia copia il testo originale.
    surface.performTouchInput { longClick() }
    rule.waitForIdle()
    rule.onNodeWithText("Copia").assertIsDisplayed()
    rule.onNodeWithText("Modifica e rinvia").assertIsDisplayed()
    rule.onNodeWithText("Copia").performClick()
    rule.waitForIdle()
    val clipboard = rule.activity.getSystemService(ClipboardManager::class.java)
    assertEquals("Copia conserva il Markdown originale", raw, clipboard?.primaryClip?.getItemAt(0)?.text?.toString())

    surface.performTouchInput { longClick() }
    rule.waitForIdle()
    rule.onNodeWithText("Modifica e rinvia").performClick()
    rule.waitForIdle()
    assertEquals(1, edited)
  }

  /** § 9.6.2 · 450 caratteri su una riga si compatta e si apre al tocco. */
  @Test
  fun long450CharsSingleLineCompacts() {
    val raw = chars450()
    assertTrue(raw.length > 400 && '\n' !in raw)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.width(400.dp).padding(16.dp)) {
          UserBubble(ChatVmFixture.question(11, raw), onEdit = {}, showEdit = false)
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Mostra tutto", useUnmergedTree = true).assertIsDisplayed()
    val surface = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag)
    assertEquals("Compatta", surface.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    surface.performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Mostra meno", useUnmergedTree = true).assertIsDisplayed()
    assertEquals("Espansa", surface.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
  }

  /** § 9.6.2 · Sotto soglia (5 righe e 300 caratteri, entro 6 righe impaginate e 400 caratteri): la bolla resta intera. */
  @Test
  @Config(sdk = [35], qualifiers = "it-rIT-w640dp-h860dp-xxhdpi")
  fun belowThresholdQuestionStaysFull() {
    val fiveLines = (1..5).joinToString("\n") { "Riga $it breve." }
    val chars300 = (1..5).joinToString("\n") { "Riga $it di prova per arrivare esattamente a trecento caratteri." }
    assertTrue("lunghezza=${chars300.length}", chars300.length in 290..330)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.width(640.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          UserBubble(ChatVmFixture.question(21, fiveLines), onEdit = {}, showEdit = false)
          UserBubble(ChatVmFixture.question(22, chars300), onEdit = {}, showEdit = false)
        }
      }
    }
    rule.waitForIdle()
    assertEquals(0, rule.onAllNodesWithText("Mostra tutto", useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals(0, rule.onAllNodesWithText("Mostra meno", useUnmergedTree = true).fetchSemanticsNodes().size)
    rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().forEach { node ->
      assertEquals(null, node.config.getOrNull(SemanticsProperties.StateDescription))
    }
    rule.onNode(hasText("Riga 5 breve.", substring = true), useUnmergedTree = true).assertExists()
  }

  /** § 1.3 · Con «Riduci movimento» l'apertura e' istantanea (niente animazione di altezza). */
  @Test
  fun reducedMotionExpandsAtOnce() {
    val raw = twentyLines()
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          Column(Modifier.width(400.dp).padding(16.dp)) {
            UserBubble(ChatVmFixture.question(30, raw), onEdit = {}, showEdit = false)
          }
        }
      }
    }
    rule.mainClock.advanceTimeBy(100)
    val surface = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag)
    val closedH = surface.fetchSemanticsNode().boundsInRoot.height
    surface.performClick()
    repeat(2) { rule.mainClock.advanceTimeByFrame() }
    val immediateH = surface.fetchSemanticsNode().boundsInRoot.height
    repeat(60) { rule.mainClock.advanceTimeByFrame() }
    val settledH = surface.fetchSemanticsNode().boundsInRoot.height
    assertTrue("aperta ($immediateH > $closedH)", immediateH > closedH * 1.5f)
    assertEquals("senza fotogrammi intermedi", settledH, immediateH, 1f)
  }

  /** § 9.6.3 + E-8 · Stato compatta/aperta sopravvive a StateRestorationTester e si azzera cambiando chat (anche live e coda). */
  @Test
  fun collapseRestoresAndResetsPerChat() {
    val tester = StateRestorationTester(rule)
    var chatId by mutableLongStateOf(1L)
    val long = chars450()
    tester.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column(
          Modifier.width(400.dp).verticalScroll(rememberScrollState()).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          UserBubble(ChatVmFixture.question(10, long, conversationId = chatId), onEdit = {}, showEdit = false)
          LiveBubble(AssistantState.Failed(long, FailureKind.NETWORK, null, null, null), null, { _, _ -> }, conversationId = chatId)
          QueuedBubble(QueuedQuestion(long, conversationId = chatId), onCancel = {}, conversationId = chatId, index = 0)
        }
      }
    }
    rule.waitForIdle()
    assertEquals(3, rule.onAllNodesWithText("Mostra tutto", useUnmergedTree = true).fetchSemanticsNodes().size)
    repeat(3) { i ->
      rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag)[i].performScrollTo().performClick()
      rule.waitForIdle()
    }
    assertEquals(3, rule.onAllNodesWithText("Mostra meno", useUnmergedTree = true).fetchSemanticsNodes().size)

    tester.emulateSavedInstanceStateRestore()
    rule.waitForIdle()
    assertEquals("dopo il ripristino restano aperte", 3, rule.onAllNodesWithText("Mostra meno", useUnmergedTree = true).fetchSemanticsNodes().size)

    rule.runOnIdle { chatId = 2L }
    rule.waitForIdle()
    assertEquals("cambiando conversazione tutte e tre si azzerano", 3, rule.onAllNodesWithText("Mostra tutto", useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  /** § 9.6.4 · Salvata, viva e in coda: stesso colore sui pixel (±2/canale), codina P-83 (LTR/RTL) e TailShape. */
  @Test
  fun savedLiveQueuedSameColorAndTail() {
    assertEquals(FluidBubbleDefaults.TailShape, AriaQuestion.Shape)
    assertTrue(AriaQuestion.Tail)
    assertFalse(AriaQuestion.Glass)
    assertEquals(AriaChatStrings, AriaQuestion.Strings)

    var mode by mutableStateOf(ThemeMode.LIGHT)
    var dir by mutableStateOf(LayoutDirection.Ltr)
    var expected = Color.Unspecified
    var bgColor = Color.Unspecified
    val text = "Prima riga di controllo\n\nTerza riga di controllo"
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        expected = AriaQuestion.colors().container
        bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
          Column(
            Modifier.width(400.dp).background(bgColor).padding(20.dp).testTag("tripla"),
            verticalArrangement = Arrangement.spacedBy(20.dp),
          ) {
            UserBubble(ChatVmFixture.question(1, text), onEdit = {}, showEdit = false)
            LiveBubble(AssistantState.Failed(text, FailureKind.NETWORK, null, null, null), null, { _, _ -> }, conversationId = 1L)
            QueuedBubble(QueuedQuestion(text, conversationId = 1L), onCancel = {}, conversationId = 1L, index = 0)
          }
        }
      }
    }
    val dp = rule.density.density
    val cornerW = (16f * dp).roundToInt()
    val tailDepth = (4f * dp).roundToInt()
    for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      for (d in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
        rule.runOnIdle { mode = m; dir = d }
        rule.waitForIdle()
        val file = File(rule.activity.cacheDir, "tripla-${m.name}-${d.name}-${System.nanoTime()}.png")
        rule.onNodeWithTag("tripla").captureRoboImage(file.absolutePath)
        val bmp = requireNotNull(BitmapFactory.decodeFile(file.absolutePath))
        file.delete()
        val wrap = rule.onNodeWithTag("tripla").fetchSemanticsNode().boundsInRoot
        val surfaces = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes()
        assertEquals("salvata + viva + coda", 3, surfaces.size)
        val expArgb = expected.toArgb()
        val bgArgb = bgColor.toArgb()
        surfaces.forEachIndexed { idx, s ->
          val bb = s.boundsInRoot
          val left = (bb.left - wrap.left).roundToInt()
          val top = (bb.top - wrap.top).roundToInt()
          val right = (bb.right - wrap.left).roundToInt()
          val bottom = (bb.bottom - wrap.top).roundToInt()
          val cx = ((left + right) / 2).coerceIn(0, bmp.width - 1)
          val cy = ((top + bottom) / 2).coerceIn(0, bmp.height - 1)
          val center = bmp.getPixel(cx, cy)
          assertTrue(
            "$m $d #$idx colore atteso=${expArgb.toUInt().toString(16)} misurato=${center.toUInt().toString(16)}",
            close(center, expArgb, tol = 2),
          )
          fun tailHits(xRange: IntRange): Int {
            var hits = 0
            for (y in (bottom + 1).coerceAtMost(bmp.height - 1)..(bottom + tailDepth).coerceAtMost(bmp.height - 1)) {
              for (x in xRange) {
                if (x in 0 until bmp.width) {
                  val px = bmp.getPixel(x, y)
                  if (close(px, expArgb, tol = 18) && !close(px, bgArgb, tol = 4)) hits++
                }
              }
            }
            return hits
          }
          val endRange = if (d == LayoutDirection.Ltr) (right - cornerW)..(right + (2f * dp).roundToInt()) else (left - (2f * dp).roundToInt())..(left + cornerW)
          val startRange = if (d == LayoutDirection.Ltr) (left - (2f * dp).roundToInt())..(left + cornerW) else (right - cornerW)..(right + (2f * dp).roundToInt())
          val endPx = tailHits(endRange)
          val startPx = tailHits(startRange)
          assertTrue("$m $d #$idx codina P-83 attesa a bottomEnd: end=$endPx start=$startPx", endPx > 10 && startPx == 0)
        }
      }
    }
  }

  /** § 9.6.4 · Allegati (documento e foto) e `below` (frecce + matita allineata al bordo) intatti sulla domanda compatta. */
  @Test
  fun attachmentsAndBelowStayIntact() {
    val msg = ChatVmFixture.question(40, twentyLines()).copy(
      version = Version(1, 2, null, 41L),
      attachments = listOf(
        Attachment(1L, 40L, AttachmentKind.DOCUMENT, "application/pdf", "relazione.pdf", "/tmp/relazione.pdf", 128L),
        Attachment(2L, 40L, AttachmentKind.IMAGE, "image/png", "foto.png", "/tmp/foto.png", 256L),
      ),
    )
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.width(400.dp).padding(horizontal = 24.dp)) {
          UserBubble(msg, onEdit = {}, showEdit = true)
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Mostra tutto", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("relazione.pdf", useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription("Immagine allegata: foto.png", useUnmergedTree = true).assertExists()
    rule.onNodeWithText("1/2").assertIsDisplayed()
    val bubble = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNode().boundsInRoot
    val pencilTarget = rule.onNodeWithTag(EDIT_QUESTION_TAG, useUnmergedTree = true).fetchSemanticsNode()
    val pencilIcon = pencilTarget.children.single { SemanticsProperties.ContentDescription in it.config }.boundsInRoot
    assertTrue("matita sotto la bolla", pencilTarget.boundsInRoot.top >= bubble.bottom - 1f)
    assertEquals("matita al bordo della bolla", 0f, (pencilIcon.right - bubble.right) / rule.density.density, 2f)
  }

  /** § 9.6.6 · Il vecchio ripiego P-63 non esiste piu' e non ha riferimenti nei sorgenti. */
  @Test
  fun noLegacyUserBubbleRemaining() {
    val legacy = "AriaUser" + "Bubble"
    val mainDir = File("src/main/kotlin")
    assertFalse("$legacy.kt rimosso", File(mainDir, "dev/pampa/pampai/feature/assistant/chat/$legacy.kt").exists())
    val refs = mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }
      .filter { legacy in it.readText() }
      .map { it.name }.toList()
    assertEquals("zero riferimenti al ripiego P-63", emptyList<String>(), refs)
  }
}
