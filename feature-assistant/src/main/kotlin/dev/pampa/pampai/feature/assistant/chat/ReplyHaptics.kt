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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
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
  answering: Flow<String?>,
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
  val currentTicks by rememberUpdatedState(ticks)
  // Giro 2 (N1): vero quando il tick per carattere non ha piu' tick dovuti.
  val tickIdle = remember { MutableStateFlow(true) }
  LaunchedEffect(events, lifecycle, haptics) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      events.collect { event ->
        // Giro 2 (N1): nelle risposte corte il colpo di fine risposta suonava prima dei tick dell'arrivo (che cadono 250 ms
        // dopo il testo). Adesso `ReplyReady` aspetta che il tick per carattere abbia finito, al piu' mezzo secondo.
        if (event == FluidHapticEvent.ReplyReady && currentTicks) {
          yield() // il testo finale di `Done` arriva al ticker insieme all'evento: prima lo si lascia contare
          withTimeoutOrNull(ReplyReadyWaitMillis) { tickIdle.first { it } }
        }
        // Decisione di Alessio (10/12): anche i due tick dell'attesa (quando comincia e quando Aria riprova) seguono
        // l'interruttore «Vibrazione mentre scrive»: spento, nessuna vibrazione d'attesa.
        if (window.isWindowFocused && (event != FluidHapticEvent.WaitTick || currentTicks)) haptics.play(event)
      }
    }
  }
  LaunchedEffect(answering, ticks, reducedMotion, lifecycle, haptics) {
    tickIdle.value = true
    if (!ticks) return@LaunchedEffect
    runReplyTicks(
      texts = answering,
      ticker = ReplyTicker(),
      immediate = reducedMotion,
      clock = clock,
      allowed = { lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && currentScreenOn() && !currentSpeaking() },
      play = { haptics.play(FluidHapticEvent.FrequentTick) },
      idle = { tickIdle.value = it },
    )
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
 * Correzioni dopo il collaudo sul Tab S9, giro 2 (Sonnet) · I testi per il tick da una sequenza di stati: come [replyTextOf],
 * ma il testo di `Done` passa **solo se in questa visita si e' visto uno stato occupato** (`isBusy`: Aria lavorava o
 * scriveva) prima di lui. Riaprendo una conversazione gia' finita lo stato passa `Idle → Done(testo)` (o nasce `Done`):
 * senza questa regola il ticker contava tutto il testo come nuovo e suonavano da 1 a 3 tick, ma riaprire non vibra (§ 7.1).
 * Un `Done` ripetuto resta armato; `Idle`, un errore o uno stop disarmano.
 */
internal fun replyTexts(
  states: kotlinx.coroutines.flow.Flow<dev.antigravity.fluidengine.ai.orchestrator.AssistantState>,
): kotlinx.coroutines.flow.Flow<String?> = kotlinx.coroutines.flow.flow {
  var armed = false
  states.collect { state ->
    val text = when (state) {
      is dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Done -> if (armed) state.answer else null
      else -> replyTextOf(state)
    }
    armed = when {
      state.isBusy -> true
      state is dev.antigravity.fluidengine.ai.orchestrator.AssistantState.Done -> armed
      else -> false
    }
    emit(text)
  }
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
  /** Giro 2 (N1): vero quando non ci sono piu' tick dovuti, falso quando ce ne sono. */
  idle: (Boolean) -> Unit = {},
) = coroutineScope {
  val wake = Channel<Unit>(Channel.CONFLATED)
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
      idle(ticker.pending == 0)
      wake.trySend(Unit)
    }
  }
  while (true) {
    val at = ticker.nextWakeAt()
    idle(at == null)
    if (at == null) {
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
