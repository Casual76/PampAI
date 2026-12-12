package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusShown
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlin.math.abs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Correzioni dopo il collaudo sul Tab S9 (righe 1 e 19) · La riga di stato mentre Aria lavora: ha sempre le sue parole
 * (anche a ogni secondo del conto «riprovo fra N s»), un passo di un attimo non fa lampeggiare l'icona, e la Perla sta al
 * centro della riga. Il testo si guarda sui pixel: la semantica dell'engine dice la frase anche quando non e' disegnata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class StatusRowTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun waitStep(seconds: Int): AiStatusStep {
    val state = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, seconds)
    return ChatSteps.stepOf(state) { null }!!
  }

  private var live by mutableStateOf<AssistantState?>(null)
  private var steps by mutableStateOf<List<AiStatusStep>>(emptyList())

  /**
   * [rowOnly]: solo la riga dei passi, senza la Perla (che e' di vetro: la bitmap disegnata a mano non sa fare i suoi
   * shader), per guardare i pixel del testo.
   */
  private fun mount(rowOnly: Boolean = false) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Box(Modifier.width(380.dp).background(androidx.compose.ui.graphics.Color.White)) {
          if (rowOnly) WorkingSteps(rememberSteadySteps(steps))
          else AnswerHeader(rememberAnswerHeader(live, run = null, provider = ProviderId.GROQ, steps = steps))
        }
      }
    }
    rule.mainClock.advanceTimeBy(1_000)
  }

  /**
   * I pixel dell'intestazione con dell'inchiostro: il testo ne fa la gran parte (l'icona e la freccia sono piccole). La
   * finestra si disegna a mano su una bitmap: con l'orologio fermo (la Perla e' animata) `captureToImage` non arriva mai.
   */
  private fun ink(): Int {
    val node = rule.onNodeWithTag(STATUS_HEADER_TAG, useUnmergedTree = true).fetchSemanticsNode()
    val box = node.boundsInWindow
    val view = rule.activity.window.decorView
    val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    view.draw(android.graphics.Canvas(bitmap))
    var count = 0
    for (x in box.left.toInt().coerceAtLeast(0) until box.right.toInt().coerceAtMost(bitmap.width)) {
      for (y in box.top.toInt().coerceAtLeast(0) until box.bottom.toInt().coerceAtMost(bitmap.height)) {
        val c = bitmap.getPixel(x, y)
        val sum = android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)
        if (sum < 450) count++
      }
    }
    bitmap.recycle()
    return count
  }

  @Test
  fun countdownRowNeverEmptiesEachSecond() {
    live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20)
    steps = listOf(waitStep(20))
    mount(rowOnly = true)
    val full = ink()
    assertTrue("la riga si disegna: $full", full > 200)
    for (left in 19 downTo 15) {
      live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
      steps = listOf(waitStep(left))
      // Il secondo intero, fotogramma per fotogramma: mai una riga senza parole.
      repeat(60) { frame ->
        rule.mainClock.advanceTimeByFrame()
        val now = ink()
        assertTrue("a $left s, fotogramma $frame: $now pixel su $full", now >= full * 0.6)
      }
    }
  }

  @Test
  fun switchingNeverRestoresFirstCount() {
    steps = listOf(waitStep(20))
    mount(rowOnly = true)
    fun shown() = rule.onNode(SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown), useUnmergedTree = true)
      .fetchSemanticsNode().config[FluidAssistantStatusShown]
    for (second in 19 downTo 1) {
      steps = listOf(waitStep(second))
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeBy(1_000)
      assertTrue("conto a $second: ${shown()}", shown() == waitStep(second).line)
    }
    val switch = AssistantState.SwitchingProvider("Domanda", ProviderId.GROQ, ProviderId.GEMINI,
      dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED)
    val next = ChatSteps.stepOf(switch) { null }!!
    steps = steps + next
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    repeat(13) {
      rule.mainClock.advanceTimeByFrame()
      val line = shown()
      assertTrue("fotogramma $it: $line", line == waitStep(1).line || line == next.line)
    }
    assertTrue("il cambio è arrivato", shown() == next.line)
  }

  @Test
  fun phaseChangeKeepsWords() {
    live = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    steps = listOf(ChatSteps.stepOf(live!!) { null }!!)
    mount(rowOnly = true)
    val full = ink()
    live = AssistantState.Answering("Domanda", "", ProviderId.GROQ)
    steps = steps + ChatSteps.stepOf(live!!) { null }!!
    repeat(40) { frame ->
      rule.mainClock.advanceTimeByFrame()
      val now = ink()
      assertTrue("fotogramma $frame: $now pixel su $full", now >= full * 0.4)
    }
  }

  @Test
  fun stepOfAnInstantDoesNotFlash() {
    val thinking = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    live = thinking
    steps = listOf(ChatSteps.stepOf(thinking) { null }!!)
    mount()
    val search = ChatSteps.stepOf(AssistantState.Classifying("Domanda", ProviderId.GROQ)) { null }!!
    val write = ChatSteps.stepOf(AssistantState.Answering("Domanda", "", ProviderId.GROQ)) { null }!!
    val shown = mutableSetOf<String>()
    fun look() {
      rule.onAllNodes(SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown), useUnmergedTree = true).fetchSemanticsNodes()
        .forEach { shown += it.config[FluidAssistantStatusShown] }
    }
    steps = steps + search
    repeat(3) { rule.mainClock.advanceTimeByFrame(); look() }
    steps = steps + write
    repeat(30) { rule.mainClock.advanceTimeByFrame(); look() }
    assertFalse("la lente di un attimo non arriva alla riga: $shown", search.line in shown)
    assertTrue("il passo che resta si', $shown", write.line in shown)
  }

  @Test
  fun pearlCentredOnStatusRow() {
    live = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20)
    steps = listOf(waitStep(20))
    mount()
    val pearl = rule.onNodeWithTag(AriaPearlTags.Status, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val row = rule.onNodeWithTag(STATUS_HEADER_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val pearlCentre = (pearl.top + pearl.bottom) / 2
    val rowCentre = (row.top + row.bottom) / 2
    assertTrue("Perla a $pearlCentre, riga a $rowCentre", abs((pearlCentre - rowCentre).value) <= 1f)
    // Anche la riga senza passi (il testo solo).
    steps = emptyList()
    rule.mainClock.advanceTimeBy(500)
    val pearl2 = rule.onNodeWithTag(AriaPearlTags.Status, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val text = rule.onNodeWithTag(STATUS_TEXT_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val delta = (pearl2.top + pearl2.bottom) / 2 - (text.top + text.bottom) / 2
    assertTrue("Perla e testo: $delta", abs(delta.value) <= 1f)
  }

  @Test
  fun steadyStepsRule() {
    val a = AiStatusStep(AiStatusPhrases.KindThinking, "Frullo le idee…", icon = AiStatusPhrases.IconThinking)
    val b = AiStatusStep(AiStatusPhrases.KindTool, "Cerco gli strumenti", icon = "search")
    assertTrue("il conto che cambia parole passa subito", sameStep(listOf(waitStep(20)), listOf(waitStep(19))))
    assertTrue("il primo passo passa subito", sameStep(emptyList(), listOf(a)))
    assertFalse("un passo nuovo aspetta", sameStep(listOf(a), listOf(a, b)))
  }

  /**
   * Giro 2 (N3) · Un passo nuovo arriva alla riga 120 ms dopo essere comparso anche se le sue parole cambiano ogni 50 ms (il
   * conto di un'attesa che parte): il ritardo si conta dal passo nuovo, non da ogni cambio di parole.
   */
  @Test
  fun newStepWithFastWordsArrives() {
    val a = AiStatusStep(AiStatusPhrases.KindThinking, "Frullo le idee…", icon = AiStatusPhrases.IconThinking)
    var input by mutableStateOf(listOf(a))
    var shown: List<AiStatusStep> = emptyList()
    rule.mainClock.autoAdvance = false
    rule.setContent { shown = rememberSteadySteps(input) }
    rule.mainClock.advanceTimeBy(200)
    assertTrue(shown.last() == a)
    var seconds = 30
    input = listOf(a, waitStep(seconds))
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    var arrivedAt: Int? = null
    for (t in 1..12) {
      rule.mainClock.advanceTimeBy(50, ignoreFrameDuration = true)
      if (arrivedAt == null && shown.last().kind == waitStep(1).kind && shown.last().icon == waitStep(1).icon) arrivedAt = t * 50
      seconds--
      input = listOf(a, waitStep(seconds))
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    assertTrue("il passo nuovo arriva fra 120 e 200 ms, non mai: $arrivedAt", arrivedAt != null && arrivedAt in 120..200)
    assertTrue("e poi le sue parole passano subito: ${shown.last().line}", shown.last().line.contains("${seconds + 1} s") || shown.last().line.contains("$seconds s"))
  }
}
