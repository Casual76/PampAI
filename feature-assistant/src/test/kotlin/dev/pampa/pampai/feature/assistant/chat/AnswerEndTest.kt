package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.RunModel
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.robolectric.shadows.ShadowLooper
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Correzioni dopo il collaudo sul Tab S9, giro 2 · La fine di una risposta: le righe di testo gia' a schermo non si spostano
 * quando la risposta finisce (sulla chat salvata e sulla chat nuova); `Working → Done` senza `Answering` (il caso visto sul
 * Tab) ha la riga di stato e poi il blocco «Ci ho lavorato»; il ritorno stimato di un limite del giorno non riparte quando
 * la riga si ricompone da zero.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AnswerEndTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val answer = "Prima riga della risposta di prova, abbastanza lunga da andare a capo almeno una volta sullo schermo."

  private var live by mutableStateOf<AssistantState?>(null)
  private var message by mutableStateOf(ChatVmFixture.answer(11, 10, "", status = MessageStatus.STREAMING))
  private var run by mutableStateOf<Run?>(null)
  private var steps by mutableStateOf<List<AiStatusStep>>(emptyList())
  private var story by mutableStateOf(false)

  private fun mountSaved() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column(Modifier.width(400.dp)) {
          AssistantMessage(message, run, live, null, AnswerActions(), liveSteps = steps, liveStory = story)
        }
      }
    }
  }

  private fun mountNew() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column(Modifier.width(400.dp)) { live?.let { LiveBubble(it, null, { _, _ -> }, steps = steps, story = story) } }
      }
    }
  }

  private fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)

  /** Il bordo alto della prima riga del testo della risposta. */
  private fun textTop(): Dp {
    val node = rule.onAllNodes(hasText("Prima riga", substring = true), useUnmergedTree = true).fetchSemanticsNodes().first()
    return with(rule.density) { node.boundsInRoot.top.toDp() }
  }

  private fun assertSame(what: String, a: Dp, b: Dp) = assertTrue("$what: $a contro $b", abs((a - b).value) <= 1f)

  private fun answering() = AssistantState.Answering("Domanda", answer, ProviderId.GROQ)

  private fun done(tier: ModelTier = ModelTier.CHAT, tools: List<String> = emptyList()) =
    AssistantState.Done("Domanda", answer, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, tools, 900L, tierReached = tier)

  private fun savedRun(tier: ModelTier = ModelTier.CHAT) = Run(
    id = 1, conversationId = 1, messageId = 11, startedAtMillis = 0L, finishedAtMillis = 2_000L, steps = 1, provider = ProviderId.GROQ,
    routerModel = null, chatModel = "modello-di-prova", deepModel = if (tier == ModelTier.DEEP) "modello-che-ragiona" else null,
    tierReached = tier, groups = emptyList(), promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0,
    tools = emptyList(), outcome = "ok", error = null, contextTokens = null, contextWindow = null,
    models = listOf(RunModel(ProviderId.GROQ, tier, "modello-di-prova")),
  )

  private fun writeStep() = ChatSteps.stepOf(answering()) { null }!!

  /** Attraversa davvero il cambio di visita. La colonna fissa isola il testo dal movimento della lista. */
  private fun toolOnReturn(runFirst: Boolean) {
    val f = ChatVmFixture(rule.activity)
    f.messages.value = listOf(ChatVmFixture.question(10), message)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      val ui by f.vm.state.collectAsState()
      PampaiTheme(EngineSettings()) {
        Column(Modifier.width(400.dp)) {
          if (ui.conversation?.id == 1L) {
            AssistantMessage(ui.messages.last(), ui.runs[11L], ui.live, null, AnswerActions(),
              liveSteps = ui.liveSteps, liveStory = ui.liveStory)
          }
        }
      }
    }
    fun settle() {
      // I 66 ms del ViewModel girano sul Looper di Android, non sull'orologio di Compose.
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120))
      advance(120)
    }
    val tool = "meteo_previsioni"
    // Come in ChatStepsTest, il costruttore con toolName è interno all'engine.
    val ctor = AssistantState.Working::class.java.declaredConstructors.single { it.parameterTypes.lastOrNull() == List::class.java }
    ctor.isAccessible = true
    f.runtimeState.value = ctor.newInstance("Domanda", 1, 6, "meteo", 0, ProviderId.GROQ, ModelTier.CHAT, tool, emptyList<Any>()) as AssistantState.Working
    settle()
    f.runtimeState.value = answering().copy(partial = answer.take(35))
    settle()
    assertTrue(f.vm.state.value.liveStory)
    f.showConversation(2L)
    settle()
    assertEquals(null, f.vm.state.value.live)
    f.showConversation(1L)
    settle()
    f.runtimeState.value = answering()
    settle()
    advance(1_000)
    assertEquals(answering(), f.vm.state.value.live)
    val reading = textTop()
    fun checkFrames(label: String) {
      println("run prima=$runFirst passaggio=$label posizione=$reading")
      ShadowLooper.idleMainLooper()
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      repeat(40) {
        rule.mainClock.advanceTimeByFrame()
        assertSame("$label, fotogramma $it", reading, textTop())
      }
    }
    fun deliverRun() {
      f.runs.value = listOf(savedRun().copy(tools = listOf(PampaiToolTrace(tool, "{}", 100, true, 10, ""))))
      checkFrames("run")
      assertTrue(11L in f.vm.state.value.runs)
    }
    if (runFirst) deliverRun()
    f.runtimeState.value = done(tools = listOf(tool))
    f.messages.value = listOf(ChatVmFixture.question(10), message.copy(status = MessageStatus.DONE, text = answer))
    checkFrames("Done")
    if (!runFirst) deliverRun()
    assertEquals(1, rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().size)
    f.runtimeState.value = answering()
    settle()
    assertTrue("un'altra risposta CHAT non ha strumenti", !f.vm.state.value.liveStory)
  }

  @Test fun toolReturnBeforeRun() = toolOnReturn(runFirst = false)

  @Test fun toolReturnBeforeDone() = toolOnReturn(runFirst = true)

  private fun interruptedDeep(newChat: Boolean, failed: Boolean) {
    live = answering().copy(tier = ModelTier.DEEP)
    story = ChatSteps.storyOf(live!!)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    message = message.copy(text = answer)
    if (newChat) mountNew() else mountSaved()
    advance(1_000)
    val reading = textTop()
    live = if (failed) AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, answer, ProviderId.GROQ)
      else AssistantState.Cancelled("Domanda", answer)
    steps = emptyList()
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    repeat(75) {
      if (!newChat && it == 32) {
        message = message.copy(status = if (failed) MessageStatus.FAILED else MessageStatus.CANCELLED)
        run = savedRun().copy(outcome = if (failed) "failed" else "cancelled", tierReached = null, models = emptyList())
      }
      rule.mainClock.advanceTimeByFrame()
      assertSame("interruzione, fotogramma $it", reading, textTop())
    }
    assertTrue("nessuno stato di lavoro rimasto", rule.onAllNodes(androidx.compose.ui.test.hasTestTag(STATUS_HEADER_TAG),
      useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
  }

  @Test fun deepStopKeepsPartial() = interruptedDeep(newChat = false, failed = false)

  @Test fun deepFailureKeepsPartial() = interruptedDeep(newChat = false, failed = true)

  @Test fun deepStopKeepsNewBubble() = interruptedDeep(newChat = true, failed = false)

  @Test fun deepFailureKeepsNewBubble() = interruptedDeep(newChat = true, failed = true)

  /** Chat salvata: la risposta arriva (`Answering`), finisce (`Done`), arriva il run senza niente da raccontare. */
  @Test
  fun firstLineStaysAtDoneSavedChat() {
    live = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    mountSaved()
    advance(500)
    live = answering()
    steps = steps + writeStep()
    message = message.copy(text = answer)
    advance(1_000)
    val writing = textTop()
    live = done()
    steps = emptyList()
    message = message.copy(status = MessageStatus.DONE)
    advance(100)
    assertSame("a Done", writing, textTop())
    run = savedRun()
    advance(1_000)
    assertSame("col run", writing, textTop())
  }

  /** Chat nuova (la bolla viva, il run non arriva): la prima riga resta dov'era anche dopo la tenuta di 400 ms. */
  @Test
  fun firstLineStaysAtDoneNewChat() {
    live = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    mountNew()
    advance(500)
    live = answering()
    steps = steps + writeStep()
    advance(1_000)
    val writing = textTop()
    live = done()
    steps = emptyList()
    advance(100)
    assertSame("a Done", writing, textTop())
    advance(1_000)
    assertSame("dopo la tenuta", writing, textTop())
  }

  /** Se il run tarda oltre la tenuta, la bolla viva non deve perdere i 48 dp del ragionamento. */
  @Test
  fun deepInNewChatKeepsFirstLineAfterHold() {
    live = answering().copy(tier = ModelTier.DEEP)
    story = ChatSteps.storyOf(live!!)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    mountNew()
    advance(1_000)
    val writing = textTop()
    live = done(ModelTier.DEEP)
    steps = emptyList()
    advance(100)
    assertSame("a Done", writing, textTop())
    advance(1_000)
    assertSame("dopo i 400 ms", writing, textTop())
    assertEquals(1, rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().size)
  }

  @Test
  fun researchKeepsFirstLineUntilLateRun() {
    live = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    mountSaved()
    advance(500)
    live = done(tools = listOf("fonti_leggi"))
    story = ChatSteps.storyOf(live!!)
    message = message.copy(text = answer, status = MessageStatus.DONE)
    steps = emptyList()
    advance(100)
    val atDone = textTop()
    advance(1_000)
    assertSame("prima del run", atDone, textTop())
    run = savedRun().copy(outcome = "research", chatModel = null, tierReached = null, models = emptyList())
    advance(1_000)
    assertSame("col run di ricerca", atDone, textTop())
    assertEquals(1, rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().size)
  }

  /**
   * `Working → Done` senza `Answering`, come sul Tab: col modello che ragiona la riga di stato c'e' finche' lavora, poi il
   * blocco «Ci ho lavorato», alto uguale, quindi il testo arrivato a `Done` non si muove quando arriva il run.
   */
  @Test
  fun workingToDoneShowsRowThenBlock() {
    live = AssistantState.Working("Domanda", 1, 6, "deep_model", 0, ProviderId.GROQ, ModelTier.DEEP)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    story = ChatSteps.storyOf(live!!)
    assertTrue("il modello che ragiona ha la sua storia", story)
    mountSaved()
    advance(500)
    assertTrue("ancora niente blocco", rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().isEmpty())
    assertTrue("la riga di stato", rule.onAllNodes(androidx.compose.ui.test.hasTestTag(STATUS_HEADER_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    live = done(tier = ModelTier.DEEP)
    steps = emptyList()
    message = message.copy(text = answer, status = MessageStatus.DONE)
    advance(100)
    val atDone = textTop()
    run = savedRun(ModelTier.DEEP)
    advance(1_000)
    assertEquals("il blocco", 1, rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().size)
    assertSame("il testo resta col blocco", atDone, textTop())
  }

  /** `Working → Done` del solo modello: la riga se ne va a `Done`, il testo ne prende il posto e non si muove piu'. */
  @Test
  fun workingToDonePlainLeavesNoGap() {
    live = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    steps = listOfNotNull(ChatSteps.stepOf(live!!) { null })
    mountSaved()
    advance(500)
    live = done()
    steps = emptyList()
    message = message.copy(text = answer, status = MessageStatus.DONE)
    advance(100)
    val atDone = textTop()
    run = savedRun()
    advance(1_000)
    assertSame("col run", atDone, textTop())
    assertTrue("niente blocco", rule.onAllNodes(hasContentDescription("Ci ho lavorato", substring = true)).fetchSemanticsNodes().isEmpty())
  }

  /**
   * Punto 5 · Il ritorno stimato da viva si conta dall'istante del ViewModel: una riga ricomposta da zero (uscita dalla lista
   * e tornata) dice ancora quanto manca davvero, non riparte dall'attesa intera.
   */
  @Test
  fun dayReturnKeptWhenRowRecomposes() {
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf("420")), """{"error":{"message":"tokens per day (TPD)"}}""")
    val failed = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, error, 420, null, provider = ProviderId.GROQ)
    val failedAt = System.currentTimeMillis() - 3 * 60_000L
    var epoch by mutableIntStateOf(0)
    val failedMessage: Message = ChatVmFixture.answer(11, 10, "", status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column(Modifier.width(400.dp)) {
          key(epoch) { AssistantMessage(failedMessage, null, failed, null, AnswerActions(), failedAtMillis = failedAt) }
        }
      }
    }
    rule.waitForIdle()
    fun says(minutes: Int) = rule.onAllNodes(hasText("Tornano fra circa $minutes minuti", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    assertTrue("mancano circa 4 minuti", says(4))
    epoch++
    rule.waitForIdle()
    assertTrue("ricomposta da zero, ancora 4 minuti (non 7)", says(4))
  }
}
