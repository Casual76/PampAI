package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasContentDescription
import dev.antigravity.fluidengine.foundation.EngineSettings
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHapticTrace
import dev.antigravity.fluidengine.ui.haptics.FluidHapticsImpl
import dev.antigravity.fluidengine.ui.haptics.HapticPort
import dev.antigravity.fluidengine.ui.haptics.HapticPrimitiveStep
import dev.antigravity.fluidengine.ui.haptics.ProvideFluidHapticTrace
import dev.pampa.pampai.core.assistant.settings.TypingHaptics
import dev.pampa.pampai.feature.assistant.settings.TYPING_HAPTICS_TITLE
import dev.pampa.pampai.feature.assistant.settings.TypingHapticsRow
import dev.pampa.pampai.feature.assistant.settings.typingHapticsSubtitle
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.tools.Surface
import io.mockk.coEvery
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import org.robolectric.shadows.ShadowLooper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 7.3–7.4, § 9.5) · L'aptica della chat nel registro dell'engine (`FluidHapticTrace` con
 * `ProvideFluidHapticTrace`): i cancelli del tick per carattere, DC-1b, la riga delle impostazioni e il risparmio energetico
 * col motore vero e una porta finta. Il tempo e' quello finto del `mainClock`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplyHapticsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val texts = MutableStateFlow(ReplySample(ReplyId(), null))
  private var text: String?
    get() = texts.value.text
    set(value) { texts.value = ReplySample(ReplyId(), value) }
  private val events = MutableSharedFlow<FluidHapticEvent>(extraBufferCapacity = 16)

  /** Un proprietario di ciclo di vita a mano: per la chat `STOPPED`. */
  private class Owner : LifecycleOwner {
    val registry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
  }

  /** D7 · Una finestra finta: il fuoco si cambia a mano, come quando in schermo diviso si tocca l'altra app. */
  private class Window(focused: Boolean) : WindowInfo {
    private var focused by mutableStateOf(focused)
    override val isWindowFocused: Boolean get() = focused

    fun focus(value: Boolean) {
      focused = value
      // A orologio fermo la finestra finta deve notificare anche gli osservatori di snapshotFlow.
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
  }

  /** [window] nullo: la finestra vera dell'attivita' di Robolectric (a fuoco). */
  private fun mount(
    typing: TypingHaptics = TypingHaptics.Auto,
    reducedMotion: Boolean = false,
    speaking: Boolean = false,
    screenOn: Boolean = true,
    state: Lifecycle.State = Lifecycle.State.RESUMED,
    window: WindowInfo? = null,
    vm: ChatViewModel? = null,
    owner: Owner = Owner().also { it.registry.currentState = state },
    beforeEvent: suspend () -> Unit = {},
    tickClock: () -> Long = { rule.mainClock.currentTime },
  ): FluidHapticTrace {
    rule.mainClock.autoAdvance = false
    val trace = FluidHapticTrace(clock = { rule.mainClock.currentTime })
    val delivery = (vm?.replyEvents ?: events.map { ReplyEvent(ReplyId(), it) }).onEach { beforeEvent() }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(
          LocalLifecycleOwner provides owner,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
          LocalWindowInfo provides (window ?: LocalWindowInfo.current),
        ) {
          ProvideFluidHapticTrace(trace) {
            ReplyHaptics(
              answering = vm?.replySamples ?: texts, events = delivery, typing = typing,
              speaking = { speaking }, screenOn = { screenOn }, clock = tickClock,
            )
          }
        }
      }
    }
    rule.mainClock.advanceTimeBy(32)
    return trace
  }

  /** Due secondi di risposta al passo di Groq (12 caratteri ogni 15 ms), poi la fine. */
  private fun answer(endEvent: FluidHapticEvent? = FluidHapticEvent.ReplyReady) {
    var shown = ""
    repeat(130) { n ->
      shown += "Testo${n % 10} ab "
      text = shown
      rule.mainClock.advanceTimeBy(15)
    }
    rule.mainClock.advanceTimeBy(600)
    text = null
    endEvent?.let { events.tryEmit(it) }
    rule.mainClock.advanceTimeBy(100)
  }

  private fun FluidHapticTrace.count(event: FluidHapticEvent) = entries.count { it.event == event }

  @Test
  fun ticksAtMostTwelvePerSecondInTrace() {
    val trace = mount()
    answer()
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    assertTrue("ci sono tick: ${ticks.size}", ticks.size >= 12)
    ticks.forEachIndexed { i, at -> assertTrue(ticks.drop(i).takeWhile { it < at + 1_000 }.size <= 12) }
    ticks.zipWithNext().forEach { (a, b) -> assertTrue("$a → $b", b - a >= 84) }
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
    // L'attesa per un limite (decisione del 10/12) segue l'interruttore: qui acceso, il suo tick suona.
    events.tryEmit(FluidHapticEvent.WaitTick)
    rule.mainClock.advanceTimeBy(100)
    assertEquals(1, trace.count(FluidHapticEvent.WaitTick))
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (§ «I tick per carattere») · Con l'interruttore acceso una risposta corta
   * arrivata in un pezzo solo insieme a `Done` vibra: i testi passano da [replyTextOf], come nel ViewModel.
   */
  @Test
  fun shortReplyWithDoneTicks() {
    val trace = mount(typing = TypingHaptics.On)
    val short = "Risposta di prova dopo il limite: il mulino gira anche quando c'e' vento"
    text = replyTextOf(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 1))
    rule.mainClock.advanceTimeBy(32)
    text = replyTextOf(AssistantState.Answering("Domanda", short, ProviderId.GROQ))
    rule.mainClock.advanceTimeBy(16)
    text = replyTextOf(AssistantState.Done("Domanda", short, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 0L))
    events.tryEmit(FluidHapticEvent.ReplyReady)
    rule.mainClock.advanceTimeBy(1_000)
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    assertTrue("la risposta corta ha i suoi tick: $ticks", ticks.isNotEmpty())
    ticks.zipWithNext().forEach { (a, b) -> assertTrue("$a → $b", b - a >= 84) }
  }

  /**
   * Giro 2 (N1) · Nella risposta corta il colpo di fine risposta arriva **dopo** i tick dell'arrivo (che cadono 250 ms dopo
   * il testo), e al piu' mezzo secondo dopo l'evento.
   */
  @Test
  fun replyReadyAfterTheTicks() {
    val trace = mount(typing = TypingHaptics.On)
    val short = "Risposta di prova dopo il limite: il mulino gira anche quando c'e' vento"
    text = replyTextOf(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 1))
    rule.mainClock.advanceTimeBy(32)
    text = replyTextOf(AssistantState.Answering("Domanda", short, ProviderId.GROQ))
    rule.mainClock.advanceTimeBy(16)
    text = replyTextOf(AssistantState.Done("Domanda", short, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 0L))
    val sentAt = rule.mainClock.currentTime
    events.tryEmit(FluidHapticEvent.ReplyReady)
    rule.mainClock.advanceTimeBy(1_000)
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    val ready = trace.entries.single { it.event == FluidHapticEvent.ReplyReady }.atMillis
    assertTrue("ci sono tick: $ticks", ticks.isNotEmpty())
    assertTrue("la fine dopo l'ultimo tick: $ready, tick $ticks", ready >= ticks.last())
    assertTrue("al piu' mezzo secondo dopo l'evento: ${ready - sentAt} ms", ready - sentAt <= ReplyReadyWaitMillis + 20)
  }

  private fun finish(f: ChatVmFixture) {
    f.runtimeState.value = AssistantState.Done(
      "Domanda", "Una risposta breve arrivata in un solo pezzo.", emptyList(), ProviderId.GROQ,
      AskMode.TEXT, null, emptyList(), 900L,
    )
    ShadowLooper.idleMainLooper()
  }

  private fun work(f: ChatVmFixture) {
    f.runtimeState.value = AssistantState.Working(
      "Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT,
    )
    ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeBy(32)
  }

  @Test
  fun idleToDoneIsSilentInTrace() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    finish(f)
    rule.mainClock.advanceTimeBy(1_000)
    assertTrue("rientro: ${trace.entries}", trace.entries.isEmpty())
  }

  @Test
  fun workingDirectToDoneTicksBeforeReady() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    work(f)
    val sentAt = rule.mainClock.currentTime
    finish(f)
    rule.mainClock.advanceTimeBy(1_000)
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }
    val ready = trace.entries.single { it.event == FluidHapticEvent.ReplyReady }
    assertTrue("mancano i tick: ${trace.entries}", ticks.isNotEmpty())
    assertTrue("ordine: ${trace.entries}", trace.entries.last() == ready && ticks.last().atMillis <= ready.atMillis)
    assertTrue("ritardo: ${ready.atMillis - sentAt} ms", ready.atMillis - sentAt <= 500L)
  }

  @Test
  fun changingChatCancelsPendingHaptics() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    work(f)
    finish(f)
    rule.mainClock.advanceTimeBy(80)
    f.showConversation(2L)
    ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeBy(100)
    f.showConversation(1L)
    ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeBy(800)
    assertTrue("cambio chat: ${trace.entries}", trace.entries.isEmpty())
  }

  @Test
  fun focusLossCancelsPendingHaptics() {
    val window = Window(true)
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm, window = window)
    work(f)
    finish(f)
    rule.mainClock.advanceTimeBy(80)
    window.focus(false)
    rule.mainClock.advanceTimeBy(80)
    window.focus(true)
    rule.mainClock.advanceTimeBy(800)
    assertTrue("fuoco perso e ripreso: ${trace.entries}", trace.entries.isEmpty())
  }

  private fun elapse(ms: Long) = rule.mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)

  private fun gapAcrossPause(focus: Boolean) {
    val window = Window(true)
    val owner = Owner().also { it.registry.currentState = Lifecycle.State.RESUMED }
    val trace = mount(typing = TypingHaptics.On, reducedMotion = true, window = window, owner = owner)
    text = "A"
    elapse(16)
    assertEquals(1, trace.count(FluidHapticEvent.FrequentTick))
    if (focus) window.focus(false) else owner.registry.currentState = Lifecycle.State.STARTED
    elapse(16)
    assertEquals(0, texts.subscriptionCount.value)
    if (focus) window.focus(true) else owner.registry.currentState = Lifecycle.State.RESUMED
    elapse(32)
    assertEquals(1, texts.subscriptionCount.value)
    repeat(12) {
      text = text + "x"
      elapse(84)
    }
    val times = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    println("fuoco=$focus tick in ms=$times")
    assertTrue("anche i pezzi nuovi suonano: $times", times.size >= 12)
    times.zipWithNext().forEach { (a, b) -> assertTrue("meno di 84 ms: $times", b - a >= 84) }
    times.forEach { start -> assertTrue("oltre 12 in 1 s: $times", times.count { it in start until start + 1_000 } <= 12) }
  }

  @Test fun focusKeepsTickGap() = gapAcrossPause(focus = true)

  @Test fun lifecycleKeepsTickGap() = gapAcrossPause(focus = false)

  /** F12.pampai.6c (C10) · La domanda che parte dal campo lascia `Confirm` nel registro dell'aptica, una volta. */
  @Test fun confirmLandsInHapticTrace() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    f.vm.onChatVisible()
    assertTrue(runBlocking { f.vm.send("Domanda dal campo") })
    ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeBy(32)
    assertEquals("Confirm all'invio: ${trace.entries}", 1, trace.count(FluidHapticEvent.Confirm))
  }

  @Test
  fun queuedQuestionKeepsBothEnds() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    f.vm.onChatVisible()
    work(f)
    assertTrue(runBlocking { f.vm.send("Domanda") })
    val gate = CompletableDeferred<Unit>()
    var preparing = false
    coEvery { f.engine.preflight(any()) } coAnswers { preparing = true; gate.await() }
    finish(f)
    elapse(80)
    assertTrue(preparing && f.submitted.isEmpty())
    gate.complete(Unit)
    ShadowLooper.idleMainLooper()
    assertEquals("Domanda", f.submitted.single().question)
    work(f)
    elapse(1_000)
    val second = rule.mainClock.currentTime
    finish(f) // Stesso testo, altra risposta.
    elapse(1_000)
    val ready = trace.entries.filter { it.event == FluidHapticEvent.ReplyReady }
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }
    println("coda: fini=${ready.map { it.atMillis }} tick=${ticks.map { it.atMillis }}")
    assertEquals("una fine per risposta: ${trace.entries}", 2, ready.size)
    assertTrue(ready.first().atMillis < second)
    assertTrue("nessun residuo, seconda risposta completa", ticks.isNotEmpty() && ticks.all { it.atMillis in second..ready.last().atMillis })
  }

  private fun partial(f: ChatVmFixture, text: String) {
    f.runtimeState.value = AssistantState.Answering("Domanda", text, ProviderId.GROQ)
    ShadowLooper.idleMainLooper()
  }

  @Test
  fun returningMidAnswerTicksOnlyNewText() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm)
    partial(f, "Ciao")
    elapse(600)
    val count = trace.entries.size
    assertTrue(count > 0)
    f.showConversation(2L)
    ShadowLooper.idleMainLooper()
    elapse(100)
    f.showConversation(1L)
    ShadowLooper.idleMainLooper()
    elapse(600)
    assertEquals("testo già letto: ${trace.entries}", count, trace.entries.size)
    partial(f, "Ciao!")
    elapse(600)
    assertEquals(count + 1, trace.count(FluidHapticEvent.FrequentTick))
  }

  private fun adopt(f: ChatVmFixture, id: Long) {
    f.active.value = id
    f.track.value = f.track.value.copy(app = id, owner = LiveOwner(Surface.APP, id))
    ShadowLooper.idleMainLooper()
  }

  @Test
  fun firstIdKeepsPendingTicksAndEnd() {
    val f = ChatVmFixture(rule.activity, conversationId = null)
    val trace = mount(vm = f.vm)
    work(f)
    partial(f, "Una")
    elapse(80)
    adopt(f, 5L)
    elapse(500)
    assertTrue(trace.count(FluidHapticEvent.FrequentTick) > 0)
    finish(f)
    elapse(600)
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
  }

  @Test
  fun returnFromEmptyChatKeepsTickGap() {
    val f = ChatVmFixture(rule.activity)
    val trace = mount(vm = f.vm, typing = TypingHaptics.On, reducedMotion = true)
    partial(f, "A")
    elapse(16)
    f.showConversation(null)
    ShadowLooper.idleMainLooper()
    elapse(16)
    f.showConversation(1L)
    ShadowLooper.idleMainLooper()
    elapse(32)
    assertEquals("ritorno senza colpi", 1, trace.entries.size)
    partial(f, "AB")
    elapse(150)
    val times = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    assertEquals(2, times.size)
    assertTrue("distacco dopo il cambio: $times", times.last() - times.first() >= 84)
  }

  @Test
  fun firstIdAfterDoneKeepsPendingEnd() {
    val f = ChatVmFixture(rule.activity, conversationId = null)
    val trace = mount(vm = f.vm)
    work(f)
    finish(f)
    elapse(80)
    adopt(f, 5L)
    elapse(600)
    assertTrue("testo nuovo: ${trace.entries}", trace.count(FluidHapticEvent.FrequentTick) > 0)
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
  }

  private fun lateEnd(sameText: Boolean, returnToA: Boolean = false) {
    val f = ChatVmFixture(rule.activity)
    val gate = CompletableDeferred<Unit>()
    var blocked = false
    val trace = mount(vm = f.vm, beforeEvent = { blocked = true; gate.await() })
    work(f)
    finish(f)
    elapse(32)
    assertTrue("fine intercettata prima della consegna", blocked)
    val text = requireNotNull(f.vm.answeringText.value)
    f.showConversation(2L)
    ShadowLooper.idleMainLooper()
    elapse(32)
    assertEquals(null, f.vm.answeringText.value)
    if (returnToA) {
      f.showConversation(1L)
      ShadowLooper.idleMainLooper()
      elapse(32)
    }
    if (sameText) {
      f.runtimeState.value = AssistantState.Idle
      ShadowLooper.idleMainLooper()
      adopt(f, 2L)
      work(f)
      partial(f, text)
      elapse(600)
      assertEquals(text, f.vm.answeringText.value)
      assertTrue("i tick di B restano", trace.count(FluidHapticEvent.FrequentTick) > 0)
    }
    gate.complete(Unit)
    elapse(700)
    assertEquals("nessuna fine dalla visita di A: ${trace.entries}", 0, trace.count(FluidHapticEvent.ReplyReady))
    if (!sameText) assertTrue(trace.entries.isEmpty())
  }

  @Test fun lateEndInEmptyChatIsSilent() = lateEnd(sameText = false)

  @Test fun lateEndWithIdenticalTextIsSilent() = lateEnd(sameText = true)

  @Test fun lateEndAfterAnotherVisitIsSilent() = lateEnd(sameText = false, returnToA = true)

  @Test
  fun timeoutClosesOnlyThatReply() {
    val f = ChatVmFixture(rule.activity)
    // Il tempo del ticker si ferma, quello della consegna di ReplyReady prosegue.
    var frozen = true
    val trace = mount(vm = f.vm, tickClock = { if (frozen) 0L else rule.mainClock.currentTime })
    work(f)
    finish(f)
    elapse(ReplyReadyWaitMillis + 32)
    assertEquals(FluidHapticEvent.ReplyReady, trace.entries.single().event)
    frozen = false
    elapse(600)
    assertEquals("nessun tick dopo la fine", 1, trace.entries.size)
    work(f)
    finish(f)
    elapse(600)
    assertTrue(trace.count(FluidHapticEvent.FrequentTick) > 0)
    assertEquals(2, trace.count(FluidHapticEvent.ReplyReady))
    assertEquals(FluidHapticEvent.ReplyReady, trace.entries.last().event)
  }

  @Test
  fun offSilencesTicksNotTheEnd() {
    val trace = mount(typing = TypingHaptics.Off)
    answer()
    assertEquals(0, trace.count(FluidHapticEvent.FrequentTick))
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
    // Decisione del 10/12: interruttore spento, nessuna vibrazione d'attesa.
    events.tryEmit(FluidHapticEvent.WaitTick)
    rule.mainClock.advanceTimeBy(100)
    assertEquals(0, trace.count(FluidHapticEvent.WaitTick))
  }

  /** Giro 1 (Sonnet M4) · Una chat `STARTED` ma non davanti (un pannello sopra, la finestra non attiva) non vibra. */
  @Test
  fun startedButNotResumedPlaysNothing() {
    val trace = mount(state = Lifecycle.State.STARTED)
    answer(FluidHapticEvent.ReplyReady)
    events.tryEmit(FluidHapticEvent.Error)
    rule.mainClock.advanceTimeBy(100)
    assertTrue("${trace.entries}", trace.entries.isEmpty())
  }

  /** Giro 1 (Sonnet M3) · Con «Riduci animazioni» e l'interruttore su `On` il testo compare intero: il tick parte subito. */
  @Test
  fun reducedMotionOnTicksAtOnce() {
    val trace = mount(typing = TypingHaptics.On, reducedMotion = true)
    val start = rule.mainClock.currentTime
    text = "Ciao a te"
    rule.mainClock.advanceTimeBy(32)
    val first = trace.entries.firstOrNull { it.event == FluidHapticEvent.FrequentTick }?.atMillis
    assertTrue("il primo tick entro due fotogrammi, non dopo 250 ms: $first (da $start)", first != null && first - start <= 32)
  }

  /** Giro 1 (Sonnet 7) · La chat che si ricompone a meta' risposta (rotazione, impostazioni) non fa una raffica di tick. */
  @Test
  fun recomposedMidAnswerNoBurst() {
    text = "Una risposta gia' a meta', con parecchie parole sullo schermo da prima."
    val trace = mount()
    rule.mainClock.advanceTimeBy(600)
    assertEquals("niente tick per il testo che c'era gia'", 0, trace.count(FluidHapticEvent.FrequentTick))
    text = text + " Poi arriva altro."
    rule.mainClock.advanceTimeBy(600)
    assertTrue("i pezzi nuovi suonano", trace.count(FluidHapticEvent.FrequentTick) > 0)
  }

  /**
   * D7 (collaudo sull'emulatore) · In schermo diviso, con il primo piano su un'altra app, la chat resta `RESUMED` ma la sua
   * finestra non ha il fuoco: niente tick, niente colpi, niente righe nel registro.
   */
  @Test
  fun unfocusedWindowPlaysNothing() {
    val trace = mount(window = Window(focused = false))
    answer(FluidHapticEvent.ReplyReady)
    events.tryEmit(FluidHapticEvent.Error)
    events.tryEmit(FluidHapticEvent.WaitTick)
    rule.mainClock.advanceTimeBy(100)
    assertTrue("${trace.entries}", trace.entries.isEmpty())
  }

  /** D7 · Il fuoco che torna a meta' risposta (si tocca di nuovo la chat): i pezzi dopo ticcano e la fine suona. */
  @Test
  fun focusBackMidAnswerTicksAgain() {
    val window = Window(focused = false)
    val trace = mount(window = window)
    var shown = ""
    repeat(40) { n ->
      shown += "Testo${n % 10} ab "
      text = shown
      rule.mainClock.advanceTimeBy(15)
    }
    rule.mainClock.advanceTimeBy(600)
    assertEquals("senza il fuoco nessun tick", 0, trace.count(FluidHapticEvent.FrequentTick))
    window.focus(true)
    answer()
    assertTrue("col fuoco i pezzi nuovi ticcano", trace.count(FluidHapticEvent.FrequentTick) > 0)
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
  }

  @Test
  fun stoppedChatPlaysNothing() {
    val trace = mount(state = Lifecycle.State.CREATED)
    answer(FluidHapticEvent.Error)
    assertTrue(trace.entries.isEmpty())
  }

  @Test
  fun speakingOrScreenOffSilencesTicks() {
    val speaking = mount(speaking = true)
    answer()
    assertEquals(0, speaking.count(FluidHapticEvent.FrequentTick))
    assertEquals(1, speaking.count(FluidHapticEvent.ReplyReady))
  }

  @Test
  fun screenOffSilencesTicks() {
    val trace = mount(screenOn = false)
    answer()
    assertEquals(0, trace.count(FluidHapticEvent.FrequentTick))
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
  }

  @Test
  fun reducedMotionAutoKeepsOnlyMoments() {
    val trace = mount(reducedMotion = true)
    answer(FluidHapticEvent.ReplyReady)
    events.tryEmit(FluidHapticEvent.Error)
    rule.mainClock.advanceTimeBy(100)
    assertEquals(0, trace.count(FluidHapticEvent.FrequentTick))
    assertEquals(1, trace.count(FluidHapticEvent.ReplyReady))
    assertEquals(1, trace.count(FluidHapticEvent.Error))
  }

  @Test
  fun reducedMotionOnBringsTicksBack() {
    val trace = mount(typing = TypingHaptics.On, reducedMotion = true)
    answer()
    val ticks = trace.entries.filter { it.event == FluidHapticEvent.FrequentTick }.map { it.atMillis }
    assertTrue(ticks.isNotEmpty())
    ticks.forEachIndexed { i, at -> assertTrue(ticks.drop(i).takeWhile { it < at + 1_000 }.size <= 12) }
  }

  @Test
  fun settingsRowShowsEffectiveState() {
    var chosen: TypingHaptics? = null
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          TypingHapticsRow(TypingHaptics.Auto) { chosen = it }
        }
      }
    }
    rule.onNodeWithText(TYPING_HAPTICS_TITLE).assertIsOff()
    rule.onNode(hasContentDescription(typingHapticsSubtitle(TypingHaptics.Auto, reducedMotion = true), substring = true)).assertExists()
    rule.onNodeWithText(TYPING_HAPTICS_TITLE).performClick()
    assertEquals(TypingHaptics.On, chosen)
    assertTrue("Riduci animazioni" in typingHapticsSubtitle(TypingHaptics.Auto, true))
    assertFalse("Riduci animazioni" in typingHapticsSubtitle(TypingHaptics.On, true))
    // La riga sta nella sezione «Voce e assistente» delle impostazioni.
    val items = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt").readText()
    assertTrue(items.substringAfter("private fun VoicePreferences").contains("TypingHapticsRow("))
  }

  @Test
  fun settingsRowOnWhenChosen() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          TypingHapticsRow(TypingHaptics.On) {}
        }
      }
    }
    rule.onNodeWithText(TYPING_HAPTICS_TITLE).assertIsOn()
  }

  /** Il risparmio energetico lo fa il motore dell'engine: qui si conta la porta finta, non il registro. */
  @Test
  fun powerSaveMutesOnlyContinuousTicks() {
    val played = mutableListOf<Int>()
    val port = object : HapticPort {
      override val hasVibrator = true
      override fun supportedPrimitives(ids: IntArray): Set<Int> = ids.toSet()
      override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean { played += steps.size; return true }
      override fun platform(type: HapticFeedbackType) = Unit
      override val systemHapticsEnabled = true
      override val powerSave = true
    }
    var now = 0L
    val engine = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    listOf(FluidHapticEvent.FrequentTick, FluidHapticEvent.WaitTick).forEach { now += 500; engine.play(it) }
    assertTrue("i tick continui tacciono", played.isEmpty())
    listOf(FluidHapticEvent.ReplyReady, FluidHapticEvent.Error).forEach { now += 500; engine.play(it) }
    assertEquals(2, played.size)
  }
}
