package dev.pampa.pampai.feature.assistant.chat

import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusAppIcon
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.RunModel
import dev.pampa.pampai.core.assistant.db.Version
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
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
 * F12.pampai.6b1 (§ 2, § 3, § 4, § 9.2–9.3) · Le bolle sul vetro nuovo, il testo che arriva e lo stato, **su una chat gia'
 * salvata e sulla chat nuova** (la bolla `"live"`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ChatBubblesTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun bubbleSurfaces() = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes()

  private fun pearls() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(AriaPearlTags.Spec)).fetchSemanticsNodes().map { it.config[AriaPearlTags.Spec] }

  @Test
  fun userBubbleSameActionsShapeAndWidth() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column(Modifier.width(400.dp)) {
          UserBubble(
            message = ChatVmFixture.question(1, "Una domanda abbastanza lunga da andare a capo su piu' righe, per vedere quanto si allarga la bolla"),
            onEdit = {},
            showEdit = false,
          )
        }
      }
    }
    val node = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNode()
    val labels = node.config[SemanticsActions.CustomActions].map { it.label }
    assertEquals(listOf("Copia", "Modifica e rinvia"), labels)
    val width = node.boundsInRoot.width / rule.density.density
    assertTrue("larga al piu' l'86%: $width dp", width <= 400 * 0.86f + 1)
    // Il beccuccio in basso alla fine della riga, specchiato in RTL dalla forma dell'engine (`TailShape`).
    val d = Density(1f)
    val shape = AriaQuestion.Shape as ContinuousCornerShape
    assertEquals(6f, shape.bottomEnd.toPx(Size(100f, 100f), d))
    assertEquals(22f, shape.bottomStart.toPx(Size(100f, 100f), d))
    assertEquals(22f, shape.topEnd.toPx(Size(100f, 100f), d))
    val ltr = shape.createOutline(Size(100f, 60f), LayoutDirection.Ltr, d).bounds
    val rtl = shape.createOutline(Size(100f, 60f), LayoutDirection.Rtl, d).bounds
    assertEquals(ltr, rtl)
  }

  @Test
  fun neutralQuestionKeepsItsSurfaceAboveGlass() {
    var expected = androidx.compose.ui.graphics.Color.Unspecified
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        val canvas = rememberGlassBackdrop()
        expected = AriaQuestion.colors().container
        Column(Modifier.width(400.dp).background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp).testTag("glass-check")) {
          UserBubble(ChatVmFixture.question(1, "Prima riga\n\nTerza riga senza canvas"), onEdit = {}, showEdit = false)
          CompositionLocalProvider(LocalFluidCanvasBackdrop provides canvas) {
            UserBubble(ChatVmFixture.question(2, "Prima riga\n\nTerza riga col canvas"), onEdit = {}, showEdit = false)
          }
        }
      }
    }
    rule.waitForIdle()
    val wrap = rule.onNodeWithTag("glass-check").fetchSemanticsNode().boundsInRoot
    val file = File(rule.activity.cacheDir, "neutral-glass-${System.nanoTime()}.png")
    rule.onNodeWithTag("glass-check").captureRoboImage(file.absolutePath)
    val bmp = requireNotNull(BitmapFactory.decodeFile(file.absolutePath))
    file.delete()
    val exp = expected.toArgb()
    val surfaces = bubbleSurfaces()
    assertEquals(2, surfaces.size)
    surfaces.forEach { surface ->
      val cx = (((surface.boundsInRoot.left + surface.boundsInRoot.right) / 2f) - wrap.left).toInt().coerceIn(0, bmp.width - 1)
      val cy = (((surface.boundsInRoot.top + surface.boundsInRoot.bottom) / 2f) - wrap.top).toInt().coerceIn(0, bmp.height - 1)
      val px = bmp.getPixel(cx, cy)
      assertTrue("R attesa ${AndroidColor.red(exp)} vs ${AndroidColor.red(px)}", kotlin.math.abs(AndroidColor.red(px) - AndroidColor.red(exp)) <= 2)
      assertTrue("G attesa ${AndroidColor.green(exp)} vs ${AndroidColor.green(px)}", kotlin.math.abs(AndroidColor.green(px) - AndroidColor.green(exp)) <= 2)
      assertTrue("B attesa ${AndroidColor.blue(exp)} vs ${AndroidColor.blue(px)}", kotlin.math.abs(AndroidColor.blue(px) - AndroidColor.blue(exp)) <= 2)
    }
  }

  @Test
  fun pencilSitsBelowOnlyOnLastQuestion() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          UserBubble(ChatVmFixture.question(1, "Prima"), onEdit = {}, showEdit = false)
          UserBubble(ChatVmFixture.question(3, "Ultima").copy(version = Version(1, 2, null, 4L)), onEdit = {}, showEdit = true)
        }
      }
    }
    rule.onNodeWithTag(EDIT_QUESTION_TAG).assertExists()
    assertEquals(1, rule.onAllNodes(hasTestTag(EDIT_QUESTION_TAG)).fetchSemanticsNodes().size)
    // Accanto alle frecce, sotto la bolla (lo slot `below`), non piu' fuori a sinistra.
    val pencil = rule.onNodeWithTag(EDIT_QUESTION_TAG).fetchSemanticsNode().boundsInRoot
    val arrows = rule.onNodeWithText("1/2").fetchSemanticsNode().boundsInRoot
    val bubble = bubbleSurfaces().last().boundsInRoot
    assertTrue("sotto la bolla", pencil.top >= bubble.bottom - 1)
    assertTrue("alla destra delle frecce", pencil.left >= arrows.right - 1)
  }

  /**
   * La superficie della domanda trovata dal tag dell'engine (`FluidBubbleDefaults.SurfaceTestTag`), verificando anche che
   * porti le azioni personalizzate (F12.pampai.6b3, § 1.1).
   */
  private fun questionSurface(): androidx.compose.ui.geometry.Rect {
    val node = bubbleSurfaces().last()
    assertTrue("la superficie porta le azioni della domanda", node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "Modifica e rinvia" } == true)
    return node.boundsInRoot
  }

  /**
   * F12.pampai.6b3 (§ 1.5, nota 17 del Tab S9 della `.6b1`) · Il disegno della matita finisce al bordo della bolla (entro 2 dp:
   * prima stava 15 dp dentro); il bersaglio resta di 48 dp; in RTL lo stesso, dall'altra parte.
   */
  @Test
  fun pencilDrawingEndsAtBubbleEdge() {
    var direction by mutableStateOf(LayoutDirection.Ltr)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction) {
          Column(Modifier.width(400.dp).padding(horizontal = 24.dp)) {
            UserBubble(ChatVmFixture.question(3, "Ultima").copy(version = Version(1, 2, null, 4L)), onEdit = {}, showEdit = true)
          }
        }
      }
    }
    val dp = rule.density.density
    fun measure(): Triple<androidx.compose.ui.geometry.Rect, androidx.compose.ui.geometry.Rect, androidx.compose.ui.geometry.Rect> {
      rule.waitForIdle()
      val target = rule.onNodeWithTag(EDIT_QUESTION_TAG, useUnmergedTree = true).fetchSemanticsNode()
      val icon = target.children.single { SemanticsProperties.ContentDescription in it.config }.boundsInRoot
      return Triple(target.boundsInRoot, icon, questionSurface())
    }
    val (target, icon, bubble) = measure()
    assertEquals("bersaglio di 48 dp", 48f, target.width / dp, 0.5f)
    assertEquals("icona di 18 dp", 18f, icon.width / dp, 0.5f)
    assertEquals("il disegno finisce al bordo della bolla: $icon / $bubble", 0f, (icon.right - bubble.right) / dp, 2f)
    assertTrue("sotto la bolla", target.top >= bubble.bottom - 1)
    direction = LayoutDirection.Rtl
    val (targetRtl, iconRtl, bubbleRtl) = measure()
    assertEquals(48f, targetRtl.width / dp, 0.5f)
    assertEquals("in RTL dall'altra parte: $iconRtl / $bubbleRtl", 0f, (iconRtl.left - bubbleRtl.left) / dp, 2f)
  }

  /** Un cambio di stato fatto dalla prova, con l'orologio fermo: le notifiche dello snapshot e i fotogrammi a mano. */
  private fun change(block: () -> Unit) {
    rule.runOnUiThread(block)
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
  }

  private fun texts(text: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size

  /** I fotogrammi finche' [text] compare; ad ogni fotogramma [frame] guarda la pagina. */
  private fun framesUntil(text: String, frame: () -> Unit = {}) {
    repeat(30) {
      if (texts(text) == 0) {
        rule.mainClock.advanceTimeByFrame()
        frame()
      }
    }
    assertTrue("«$text» non e' mai comparso", texts(text) > 0)
  }

  @Test
  fun regenerateCutsArrowsCrossfade() {
    var message by mutableStateOf(ChatVmFixture.answer(11, 10, "Risposta vecchia"))
    var cut by mutableStateOf(true)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        MessageSlot(message, cut = cut) { shown -> androidx.compose.material3.Text(shown.text) }
      }
    }
    rule.mainClock.advanceTimeBy(100)
    // «Rigenera»: la versione viva che nasce taglia, nessun fotogramma con le due.
    var together = 0
    change { message = ChatVmFixture.answer(12, 10, "Risposta nuova", status = MessageStatus.PENDING) }
    framesUntil("Risposta nuova") { if (texts("Risposta vecchia") > 0 && texts("Risposta nuova") > 0) together++ }
    rule.mainClock.advanceTimeBy(400)
    assertEquals("mai le due insieme", 0, together)
    assertEquals(0, texts("Risposta vecchia"))
    // Le frecce ‹ ›: una versione gia' scritta, il crossfade di sempre (a meta' ci sono tutte e due).
    change { cut = false }
    rule.mainClock.advanceTimeBy(100)
    var crossfade = 0
    change { message = ChatVmFixture.answer(11, 10, "Risposta vecchia") }
    framesUntil("Risposta vecchia") { if (texts("Risposta vecchia") > 0 && texts("Risposta nuova") > 0) crossfade++ }
    rule.mainClock.advanceTimeByFrame()
    if (texts("Risposta nuova") > 0) crossfade++
    assertTrue("le frecce sfumano", crossfade > 0)
  }

  /** Il contenuto di prova di un posto: il testo, e uno stato ricordato dentro (come «Ci ho lavorato» aperto). */
  @androidx.compose.runtime.Composable
  private fun Remembering(shown: dev.pampa.pampai.core.assistant.db.Message) {
    var open by androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.material3.Text(
      shown.text + if (open) " · aperto" else "",
      Modifier.clickable { open = true },
    )
  }

  /**
   * Giro 1 (Opus 3, Sonnet 2) · La strada vera di «Rigenera» col taglio deciso dal messaggio ([slotCuts]): la versione che
   * nasce taglia; finita, **la prima freccia ‹ › sfuma** (prima scattava), e lo stato dentro la risposta (il blocco «Ci ho
   * lavorato» aperto) resta quando la risposta smette di essere viva.
   */
  @Test
  fun regenerateThenFirstArrowFades() {
    var message by mutableStateOf(ChatVmFixture.answer(11, 10, "Risposta vecchia"))
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        MessageSlot(message, cut = slotCuts(message)) { shown -> Remembering(shown) }
      }
    }
    rule.mainClock.advanceTimeBy(100)
    var together = 0
    // Giro 2 (Sonnet 8, N3): la risposta nuova di «Rigenera» nasce `PENDING`, poi scrive (`STREAMING`): taglia gia' da li'.
    change { message = ChatVmFixture.answer(12, 10, "Risposta nuova", status = MessageStatus.PENDING) }
    repeat(20) {
      rule.mainClock.advanceTimeByFrame()
      if (texts("Risposta vecchia") > 0 && texts("Risposta nuova") > 0) together++
    }
    assertEquals("«Rigenera», appena nata: mai le due insieme", 0, together)
    change { message = ChatVmFixture.answer(12, 10, "Risposta nuova", status = MessageStatus.STREAMING) }
    repeat(20) {
      rule.mainClock.advanceTimeByFrame()
      if (texts("Risposta vecchia") > 0 && texts("Risposta nuova") > 0) together++
    }
    assertEquals("«Rigenera»: mai le due insieme", 0, together)
    rule.onNodeWithText("Risposta nuova").performClick()
    rule.mainClock.advanceTimeByFrame()
    change { message = ChatVmFixture.answer(12, 10, "Risposta nuova") }
    rule.mainClock.advanceTimeBy(100)
    assertEquals("la risposta finita non si ricrea: lo stato dentro resta", 1, texts("Risposta nuova · aperto"))
    var crossfade = 0
    change { message = ChatVmFixture.answer(11, 10, "Risposta vecchia") }
    repeat(6) {
      rule.mainClock.advanceTimeByFrame()
      if (texts("Risposta vecchia") > 0 && texts("Risposta nuova · aperto") > 0) crossfade++
    }
    assertTrue("la prima freccia dopo «Rigenera» sfuma", crossfade > 0)
  }

  private fun liveRegions() =
    rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).fetchSemanticsNodes().size

  /**
   * Giro 1 (Sonnet 6, M6) · La riga di stato e' una regione viva (TalkBack la dice), ma durante un'attesa per un limite
   * parla solo al primo secondo: poi il numero scende soltanto a schermo. Quando Aria riprova torna a parlare.
   */
  @Test
  fun waitIsSpokenOnceNotEverySecond() {
    var live by mutableStateOf<AssistantState>(AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT))
    // La Perla piccola e' animata mentre Aria lavora: l'orologio va a mano, la pagina non sarebbe mai «ferma».
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val step = ChatSteps.stepOf(live) { null }!!
        AnswerHeader(AnswerHeaderState.Status(step.line, live, listOf(step)))
      }
    }
    rule.mainClock.advanceTimeBy(100)
    assertTrue("al lavoro parla", liveRegions() > 0)
    change { live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20) }
    rule.mainClock.advanceTimeBy(100)
    assertTrue("l'attesa comincia: parla", liveRegions() > 0)
    change { live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 19) }
    rule.mainClock.advanceTimeBy(100)
    assertEquals("un secondo dopo: zitta", 0, liveRegions())
    change { live = AssistantState.Working("Domanda", 2, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT) }
    rule.mainClock.advanceTimeBy(100)
    assertTrue("Aria riprova: parla", liveRegions() > 0)
  }

  /**
   * Giro 1 (Sonnet 5 e 6), giro 2 (Sonnet 4) · Il conto del riprovo: non e' una regione viva (lo annuncia una volta il
   * ViewModel quando comincia); a chi ci arriva con TalkBack dice il tempo che manca davvero, a parole intere. «Annulla» dice
   * cosa annulla.
   */
  @Test
  fun autoRetrySpokenInWordsAndCancelIsClear() {
    var countdown by mutableStateOf(AutoRetryCountdown(11, 75))
    var cancelled = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FailureActionRow(null, null, countdown, enabled = true, onUse = {}, onKeys = {}, onCancel = { cancelled++ })
      }
    }
    rule.waitForIdle()
    val spoken = { rule.onNodeWithTag(AUTO_RETRY_TAG, useUnmergedTree = true).fetchSemanticsNode().config }
    assertEquals(listOf("Riprovo da sola fra 1 minuto e 15 secondi. Puoi annullare."), spoken()[SemanticsProperties.ContentDescription])
    assertFalse("nessun annuncio a ogni secondo", spoken().contains(SemanticsProperties.LiveRegion))
    assertEquals("Riprovo fra 1 min 14 s", autoRetryLine(74))
    countdown = AutoRetryCountdown(11, 10)
    rule.waitForIdle()
    assertEquals("chi ci arriva dopo sente il tempo vero", listOf("Riprovo da sola fra 10 secondi. Puoi annullare."), spoken()[SemanticsProperties.ContentDescription])
    rule.onNode(androidx.compose.ui.test.hasContentDescription(AUTO_RETRY_CANCEL)).performClick()
    assertEquals(1, cancelled)
  }

  /** Giro 2 (Sonnet 6) · Una seconda attesa piu' corta della prima (con lo stato in mezzo saltato) parla anche lei. */
  @Test
  fun secondShorterWaitIsSpokenToo() {
    val speech = WaitSpeech()
    fun wait(left: Int) = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    assertTrue(speech.speaks(wait(60)))
    assertFalse(speech.speaks(wait(59)))
    assertFalse(speech.speaks(wait(1)))
    assertTrue("l'attesa nuova da 30 s parla", speech.speaks(wait(30)))
    assertFalse(speech.speaks(wait(29)))
  }

  /** Giro 2 (Sonnet 4) · La riga dell'attesa dell'engine, per TalkBack, a parole intere: non «1 min 15 s». */
  @Test
  fun waitLineIsSpokenInWords() {
    val live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 75)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AnswerHeader(AnswerHeaderState.Status(AssistantTexts.statusLine(live)!!, live))
      }
    }
    rule.mainClock.advanceTimeBy(100)
    assertEquals("Groq ha raggiunto il limite: riprovo fra 1 min 15 s", AssistantTexts.statusLine(live))
    rule.onNode(androidx.compose.ui.test.hasContentDescription("Groq ha raggiunto il limite: riprovo fra 1 minuto e 15 secondi"), useUnmergedTree = true).assertExists()
  }

  /**
   * D6 (collaudo sull'emulatore) · Durante l'attesa dell'engine si vede la riga dei passi (l'orologio e la freccia), non
   * quella di testo: anche lei dice a TalkBack il tempo a parole intere, «16 secondi» e non «16 s».
   */
  @Test
  fun waitStepsLineIsSpokenInWords() {
    val live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 16)
    val step = ChatSteps.stepOf(live) { null }!!
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AnswerHeader(AnswerHeaderState.Status(step.line, live, listOf(step)))
      }
    }
    rule.mainClock.advanceTimeBy(100)
    assertEquals("Groq ha raggiunto il limite: riprovo fra 16 s", step.line)
    val spoken = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
      .flatMap { it.config[SemanticsProperties.ContentDescription] }
    assertTrue("$spoken", "Groq ha raggiunto il limite: riprovo fra 16 secondi" in spoken)
    assertFalse("$spoken", step.line in spoken)
  }

  /** Giro 2 (Sonnet 5) · Gli annunci della chat arrivano a TalkBack solo se e' acceso, e con la chat davanti. */
  @Test
  fun announcerSpeaksOnlyWithTalkBack() {
    val flow = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    var on = false
    val said = mutableListOf<String>()
    rule.setContent { ChatAnnouncer(flow, talkBackOn = { on }, speak = { _, text -> said += text }) }
    rule.waitForIdle()
    flow.tryEmit("Risposta pronta.")
    rule.waitForIdle()
    assertTrue("TalkBack spento: niente", said.isEmpty())
    on = true
    flow.tryEmit("Risposta pronta.")
    rule.waitForIdle()
    assertEquals(listOf("Risposta pronta."), said)
  }

  /**
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 4) · Con la chat dietro (l'attivita' solo `STARTED`: un'altra app o una
   * finestra sopra) TalkBack non parla, anche acceso: la frase la dice la notifica.
   */
  @Test
  fun announcerQuietWithPageBehind() {
    val flow = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val said = mutableListOf<String>()
    val owner = object : androidx.lifecycle.LifecycleOwner {
      val registry = androidx.lifecycle.LifecycleRegistry.createUnsafe(this).also { it.currentState = androidx.lifecycle.Lifecycle.State.STARTED }
      override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
    }
    rule.setContent {
      CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
        ChatAnnouncer(flow, talkBackOn = { true }, speak = { _, text -> said += text })
      }
    }
    rule.waitForIdle()
    flow.tryEmit("Risposta pronta.")
    rule.waitForIdle()
    assertTrue("chat dietro: niente, $said", said.isEmpty())
    rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
    rule.waitForIdle()
    flow.tryEmit("Risposta pronta.")
    rule.waitForIdle()
    assertEquals("davanti di nuovo: si', una volta", listOf("Risposta pronta."), said)
  }

  @Test
  fun reducedMotionSwapsAtOnce() {
    var message by mutableStateOf(ChatVmFixture.answer(11, 10, "Prima versione"))
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          MessageSlot(message, cut = false) { shown -> androidx.compose.material3.Text(shown.text) }
        }
      }
    }
    rule.mainClock.advanceTimeBy(100)
    var together = 0
    change { message = ChatVmFixture.answer(12, 10, "Seconda versione") }
    framesUntil("Seconda versione") { if (texts("Prima versione") > 0 && texts("Seconda versione") > 0) together++ }
    assertEquals(0, together)
    assertEquals(0, texts("Prima versione"))
  }

  @Test
  fun newChatHasBubblePearlAndNoOpenChip() {
    val live = AssistantState.Answering("Che tempo fa domani?", "Domani c'e' il sole. [[segue:Fai", ProviderId.GROQ)
    rule.mainClock.autoAdvance = false
    rule.setContent { PampaiTheme(EngineSettings()) { LiveBubble(live, null, { _, _ -> }, steps = listOf(writeStep())) } }
    rule.mainClock.advanceTimeBy(800)
    assertEquals("la domanda della chat nuova e' la bolla di Aria", 1, bubbleSurfaces().size)
    rule.onNodeWithText("Che tempo fa domani?").assertExists()
    assertEquals(listOf(AriaPearlSpec(dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkDefaults.Small, animated = true, announce = false)), pearls())
    assertTrue("nessun [[ aperto", rule.onAllNodes(androidx.compose.ui.test.hasText("[[", substring = true)).fetchSemanticsNodes().isEmpty())
    val route = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("la chiave dell'item della chat nuova e' turn-0", "fluidChatTurn(scroll, key = turnKey(null))" in route)
  }

  @Test
  fun savedAnswerHidesOpenChipWhileStreaming() {
    val message = ChatVmFixture.answer(11, 10, "", status = MessageStatus.STREAMING)
    val live = AssistantState.Answering("Domanda", "Ecco. [[segue:Fai qual", ProviderId.GROQ)
    rule.mainClock.autoAdvance = false
    rule.setContent { PampaiTheme(EngineSettings()) { AssistantMessage(message, null, live, null, AnswerActions(), liveSteps = listOf(writeStep())) } }
    rule.mainClock.advanceTimeBy(800)
    assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("[[", substring = true)).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun workingStepShowsConnectedAppIcon() {
    // Un'app collegata finta con la sua icona (Robolectric non ne da' una vera alle app che non ci sono).
    val pkg = "dev.pampa.prova.registro"
    val pm = org.robolectric.Shadows.shadowOf(rule.activity.packageManager)
    pm.installPackage(android.content.pm.PackageInfo().apply {
      packageName = pkg
      applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
    })
    pm.setApplicationIcon(pkg, android.graphics.drawable.ColorDrawable(android.graphics.Color.RED))
    val live = AssistantState.Working("Domanda", 1, 6, "voti", 0, ProviderId.GROQ, ModelTier.CHAT)
    val step = ChatSteps.stepOf(live) { null }!!
    val withApp = AiStatusStep(step.kind, "Chiedo all'app di prova", app = pkg, icon = step.icon)
    rule.mainClock.autoAdvance = false
    rule.setContent { PampaiTheme(EngineSettings()) { LiveBubble(live, null, { _, _ -> }, steps = listOf(withApp)) } }
    // L'icona si carica fuori dal filo principale: si fa avanzare l'orologio finche' arriva (la Perla non e' mai ferma).
    var icons = emptyList<String>()
    repeat(50) {
      if (icons.isEmpty()) {
        rule.mainClock.advanceTimeBy(100)
        Thread.sleep(20)
        icons = rule.onAllNodes(SemanticsMatcher.keyIsDefined(FluidAssistantStatusAppIcon), useUnmergedTree = true).fetchSemanticsNodes().map { it.config[FluidAssistantStatusAppIcon] }
      }
    }
    assertEquals(listOf(pkg), icons)
  }

  @Test
  fun doneShowsWorkedForAndQuickHasNone() {
    val run = run(tools = listOf(PampaiToolTrace("meteo_previsioni", "{}", 120, true, 40, "sole")), finished = 8_000L)
    val quick = run(outcome = dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          AssistantMessage(ChatVmFixture.answer(11, 10, "Domani sole"), run, null, null, AnswerActions())
          AssistantMessage(ChatVmFixture.answer(21, 20, "Timer avviato"), quick, null, null, AnswerActions())
        }
      }
    }
    rule.waitForIdle()
    // La riga chiusa dice «Ci ho lavorato 8 s» (la descrizione del tasto che apre i passi).
    assertEquals(1, rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().size)
    assertTrue("nessuna Perla nei messaggi chiusi", pearls().isEmpty())
  }

  @Test
  fun atMostOneAnimatedPearlOnPage() {
    val working = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          AssistantMessage(ChatVmFixture.answer(11, 10, "Risposta di prima"), run(finished = 3_000L), null, null, AnswerActions())
          AssistantMessage(ChatVmFixture.answer(13, 12, "", status = MessageStatus.PENDING), null, working, null, AnswerActions(), liveSteps = listOfNotNull(ChatSteps.stepOf(working) { null }))
        }
      }
    }
    rule.mainClock.advanceTimeBy(500)
    assertEquals(1, pearls().count { it.animated })
  }

  @Test
  fun failedNewChatUsesSamePhrases() {
    val failed = AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)
    rule.setContent { PampaiTheme(EngineSettings()) { LiveBubble(failed, null, { _, _ -> }) } }
    rule.waitForIdle()
    rule.onNodeWithText("Niente rete: controlla la connessione. La domanda resta qui.").assertExists()
  }

  private fun writeStep() = ChatSteps.stepOf(AssistantState.Answering("Domanda", "x", ProviderId.GROQ)) { null }!!

  private fun run(
    tools: List<PampaiToolTrace> = emptyList(),
    finished: Long = 1_000L,
    outcome: String = "ok",
  ) = Run(
    id = 1, conversationId = 1, messageId = 11, startedAtMillis = 0L, finishedAtMillis = finished, steps = 1, provider = ProviderId.GROQ,
    routerModel = null, chatModel = "modello-di-prova", deepModel = null, tierReached = ModelTier.CHAT, groups = emptyList(),
    promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0, tools = tools, outcome = outcome, error = null,
    contextTokens = null, contextWindow = null, models = listOf(RunModel(ProviderId.GROQ, ModelTier.CHAT, "modello-di-prova")),
  )
}
