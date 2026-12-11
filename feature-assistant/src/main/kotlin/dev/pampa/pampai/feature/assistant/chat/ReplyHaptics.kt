package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHapticTrace
import dev.antigravity.fluidengine.ui.haptics.FluidHapticTraceEntry
import dev.antigravity.fluidengine.ui.haptics.ProvideFluidHapticTrace
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.pampa.pampai.core.assistant.settings.TypingHaptics
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.6b1 (C10, DC-1, DC-1b, § 7) · L'aptica della risposta nella chat: un effetto accanto alla lista.
 *
 * - **Gli eventi** del `ChatViewModel` ([events]: fine, errore, attesa, cambio di servizio, stop, conferme, ascolto) suonano
 *   solo con la chat almeno `RESUMED` e con la sua finestra a fuoco (fuori c'e' la notifica); anche con «Riduci
 *   animazioni» acceso (DC-1b). Il
 *   `WaitTick` dell'attesa per un limite (uno quando comincia, uno quando Aria riprova: decisione del 10/12) segue invece
 *   l'interruttore, come il tick per carattere.
 * - **Il tick per carattere** ([answering], il testo di `Answering.partial`, null quando non risponde) passa da
 *   [ReplyTicker] e suona solo se l'interruttore lo vuole ([TypingHaptics.allowsTicks], DC-1b), la chat e' `RESUMED` con
 *   la finestra a fuoco, lo schermo e' acceso ([screenOn], letto al tick) e Aria non legge ad alta voce ([speaking]).
 * - **Il fuoco della finestra** (D7 del collaudo sull'emulatore, decisione dell'orchestratore): in schermo diviso, da
 *   Android 10, tutte e due le app restano `RESUMED`; cambia solo chi ha il primo piano. Con il primo piano su un'altra app
 *   la chat si vede ma non vibra: ne' i tick ne' i colpi degli eventi. Si legge da `LocalWindowInfo.isWindowFocused`, come
 *   fa la notifica dell'engine (`FluidNotification`).
 * - Il risparmio energetico lo controlla l'engine (`FrequentTick` e `WaitTick` sono continui e li tace da solo), come
 *   l'aptica di sistema spenta (la decide Android): PampAI non li ricontrolla.
 *
 * Gli eventi passano da `rememberFluidHaptics()`, l'aptica del tema con l'interruttore dell'app di `EngineSettings`.
 */
@Composable
internal fun ReplyHaptics(
  answering: StateFlow<String?>,
  events: Flow<FluidHapticEvent>,
  typing: TypingHaptics,
  speaking: () -> Boolean,
  screenOn: () -> Boolean = rememberScreenOn(),
  clock: () -> Long = { SystemClock.uptimeMillis() },
) {
  val haptics = rememberFluidHaptics()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // D7: la finestra della chat a fuoco, letta al momento di suonare (e' uno stato di Compose, sempre aggiornato).
  val window by rememberUpdatedState(LocalWindowInfo.current)
  val currentSpeaking by rememberUpdatedState(speaking)
  val currentScreenOn by rememberUpdatedState(screenOn)
  val ticks = typing.allowsTicks(reducedMotion)
  LaunchedEffect(answering, events, lifecycle, haptics, ticks, reducedMotion) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      // Uscire dal primo piano cancella anche le attese. Rientrando, il primo testo e' gia' visto.
      snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
        if (!focused) return@collectLatest
        coroutineScope {
          val settled = MutableStateFlow<String?>(null)
          if (ticks) launch {
            runReplyTicks(
              texts = answering,
              ticker = ReplyTicker(),
              immediate = reducedMotion,
              clock = clock,
              allowed = { window.isWindowFocused && currentScreenOn() && !currentSpeaking() },
              play = { haptics.play(FluidHapticEvent.FrequentTick) },
              settled = { settled.value = it },
            )
          }
          events.collect { event ->
            if (!window.isWindowFocused || (event == FluidHapticEvent.WaitTick && !ticks)) return@collect
            val finalText = answering.value
            if (event == FluidHapticEvent.ReplyReady && ticks && finalText != null) {
              // Il ticker potrebbe non aver ancora ricevuto Done. Aspettiamo proprio quel testo,
              // senza bloccare gli altri eventi. Una chat diversa o una nuova domanda lo annullano.
              launch {
                withTimeoutOrNull(ReplyReadyWaitMillis) {
                  combine(settled, answering) { done, text -> done == finalText || text != finalText }.first { it }
                }
                if (window.isWindowFocused && answering.value == finalText) haptics.play(event)
              }
            } else {
              haptics.play(event)
            }
          }
        }
      }
    }
  }
}

/** Giro 2 (N1) · Quanto `ReplyReady` aspetta al piu' che il tick per carattere finisca. */
internal const val ReplyReadyWaitMillis = 500L

/**
 * Correzioni dopo il collaudo sul Tab S9 (§ «I tick per carattere») · Il testo che il tick segue per uno stato: il pezzo di
 * `Answering` e **anche il testo finale di `Done`**. Prima `Done` dava null, cioe' «niente piu' tick»: una risposta corta
 * arrivata in un pezzo solo insieme a `Done` (70 caratteri del limite breve) perdeva tutti i tick dovuti, che cadono 250 ms
 * dopo. Adesso i caratteri del testo finale non ancora contati sono dovuti come gli altri; il null (e lo stop dei dovuti)
 * arriva con la domanda dopo, o con un errore o uno stop.
 */
internal fun replyTextOf(state: dev.antigravity.fluidengine.ai.orchestrator.AssistantState): String? = when (state) {
  is dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Answering -> state.partial
  is dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Done -> state.answer
  else -> null
}

/**
 * Il giro del tick per carattere: una coroutine che dorme fino al prossimo tick dovuto (o a un pezzo nuovo), mai un ciclo
 * di fotogrammi. Pura quanto basta per provarla col tempo finto.
 */
internal suspend fun runReplyTicks(
  texts: Flow<String?>,
  ticker: ReplyTicker,
  immediate: Boolean,
  clock: () -> Long,
  allowed: () -> Boolean,
  play: () -> Unit,
  /** L'ultimo testo di cui sono finiti i tick, null durante l'arrivo o al cambio di domanda. */
  settled: (String?) -> Unit = {},
) = coroutineScope {
  val wake = Channel<Unit>(Channel.CONFLATED)
  var currentText: String? = null
  launch {
    // F12.pampai.6b1 (giro 1, Sonnet 7): il primo valore e' il testo di adesso, gia' sullo schermo (la chat si e' ricomposta
    // a meta' risposta): si segna come visto, senza tick. Suonano solo i pezzi che arrivano dopo.
    var first = true
    texts.collect { text ->
      when {
        text == null -> ticker.reset()
        first -> ticker.skip(text)
        else -> ticker.onText(text, clock(), immediate)
      }
      first = false
      currentText = text
      settled(if (ticker.pending == 0) text else null)
      wake.trySend(Unit)
    }
  }
  while (true) {
    val at = ticker.nextWakeAt()
    if (at == null) {
      settled(currentText)
      wake.receive()
      continue
    }
    val wait = at - clock()
    if (wait > 0) {
      withTimeoutOrNull(wait) { wake.receive() }
      continue
    }
    if (ticker.poll(clock()) && allowed()) play()
  }
}

/** Lo schermo acceso (`PowerManager.isInteractive`), letto a ogni tick. */
@Composable
internal fun rememberScreenOn(): () -> Boolean {
  val context = LocalContext.current
  return remember(context) {
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    { power?.isInteractive != false }
  }
}

/**
 * F12.pampai.6b1 (§ 10.1) · Il registro dell'aptica nel logcat, **solo nelle build di prova** (`debug` e `prova`): ogni
 * evento chiesto al vibratore, con l'ora e l'esito stimato dal `FluidHapticTrace` dell'engine, sotto il tag `AriaHaptics`,
 * senza contenuto. E' la misura principale delle vibrazioni nel collaudo (`dumpsys vibrator_manager` il controllo
 * incrociato). Spento ([enabled] falso, la release) non costruisce niente.
 */
@Composable
fun AriaHapticLog(enabled: Boolean, content: @Composable () -> Unit) {
  if (!enabled) {
    content()
    return
  }
  val trace = remember { FluidHapticTrace(capacity = 512) }
  LaunchedEffect(trace) {
    var last: FluidHapticTraceEntry? = null
    snapshotFlow { trace.entries }.collect { entries ->
      val start = last?.let { seen -> entries.indexOfLast { it === seen } + 1 } ?: 0
      entries.drop(start.coerceAtLeast(0)).forEach { entry ->
        runCatching { Log.i(HAPTIC_LOG_TAG, hapticLogLine(entry)) }
      }
      last = entries.lastOrNull() ?: last
    }
  }
  ProvideFluidHapticTrace(trace) { content() }
}

/** La riga del registro: l'ora (monotona, in ms), l'evento e l'esito. Mai testo della chat. */
internal fun hapticLogLine(entry: FluidHapticTraceEntry): String =
  "t=${entry.atMillis} evento=${entry.event?.name ?: "grana"} esito=${entry.outcome.name}"

/** Il tag del registro dell'aptica nel logcat delle build di prova. */
const val HAPTIC_LOG_TAG = "AriaHaptics"
