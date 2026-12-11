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
import java.io.File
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

  private val texts = MutableStateFlow<String?>(null)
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
  ): FluidHapticTrace {
    rule.mainClock.autoAdvance = false
    val trace = FluidHapticTrace(clock = { rule.mainClock.currentTime })
    val owner = Owner().also { it.registry.currentState = state }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(
          LocalLifecycleOwner provides owner,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
          LocalWindowInfo provides (window ?: LocalWindowInfo.current),
        ) {
          ProvideFluidHapticTrace(trace) {
            ReplyHaptics(answering = vm?.answeringText ?: texts, events = vm?.hapticEvents ?: events, typing = typing, speaking = { speaking }, screenOn = { screenOn },
              clock = { rule.mainClock.currentTime })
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
      texts.value = shown
      rule.mainClock.advanceTimeBy(15)
    }
    rule.mainClock.advanceTimeBy(600)
    texts.value = null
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
    texts.value = replyTextOf(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 1))
    rule.mainClock.advanceTimeBy(32)
    texts.value = replyTextOf(AssistantState.Answering("Domanda", short, ProviderId.GROQ))
    rule.mainClock.advanceTimeBy(16)
    texts.value = replyTextOf(AssistantState.Done("Domanda", short, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 0L))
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
    texts.value = replyTextOf(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 1))
    rule.mainClock.advanceTimeBy(32)
    texts.value = replyTextOf(AssistantState.Answering("Domanda", short, ProviderId.GROQ))
    rule.mainClock.advanceTimeBy(16)
    texts.value = replyTextOf(AssistantState.Done("Domanda", short, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 0L))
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
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
  }

  private fun work(f: ChatVmFixture) {
    f.runtimeState.value = AssistantState.Working(
      "Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT,
    )
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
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
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeBy(100)
    f.showConversation(1L)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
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
    texts.value = "Ciao a te"
    rule.mainClock.advanceTimeBy(32)
    val first = trace.entries.firstOrNull { it.event == FluidHapticEvent.FrequentTick }?.atMillis
    assertTrue("il primo tick entro due fotogrammi, non dopo 250 ms: $first (da $start)", first != null && first - start <= 32)
  }

  /** Giro 1 (Sonnet 7) · La chat che si ricompone a meta' risposta (rotazione, impostazioni) non fa una raffica di tick. */
  @Test
  fun recomposedMidAnswerNoBurst() {
    texts.value = "Una risposta gia' a meta', con parecchie parole sullo schermo da prima."
    val trace = mount()
    rule.mainClock.advanceTimeBy(600)
    assertEquals("niente tick per il testo che c'era gia'", 0, trace.count(FluidHapticEvent.FrequentTick))
    texts.value = texts.value + " Poi arriva altro."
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
      texts.value = shown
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
