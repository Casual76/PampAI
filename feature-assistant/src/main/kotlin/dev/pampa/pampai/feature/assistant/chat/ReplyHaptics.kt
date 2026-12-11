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

/** La visita cambia anche tornando alla stessa chat. Nella visita possono finire più risposte identiche. */
internal data class ReplyId(val visit: Long = 0, val turn: Long = 0)
internal data class ReplyEvent(val id: ReplyId, val event: FluidHapticEvent)

internal data class ReplySample(val id: ReplyId, val text: String?, val seenOnEntry: String? = null) {
  // La base di lettura viaggia anche coi pezzi successivi: StateFlow può saltare il
  // primo campione della visita se arriva subito un altro pezzo.
  fun next(text: String?, switched: Boolean, newTurn: Boolean): ReplySample = when {
    switched -> ReplySample(ReplyId(visit = id.visit + 1), text, seenOnEntry = text)
    newTurn -> ReplySample(id.copy(turn = id.turn + 1), text)
    else -> ReplySample(id, text, seenOnEntry.takeIf { text != null })
  }
}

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
  answering: StateFlow<ReplySample>,
  events: Flow<ReplyEvent>,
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
  // Il limite di 84 ms appartiene alla pagina. La cancellazione azzera solo i dovuti.
  val ticker = remember { ReplyTicker() }
  LaunchedEffect(answering, events, lifecycle, haptics, ticks, reducedMotion) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
        if (!focused) return@collectLatest
        coroutineScope {
          val settled = MutableStateFlow<ReplySample?>(null)
          var closed: ReplyId? = null
          fun foreground() = window.isWindowFocused && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
          if (ticks) launch {
            runReplyTicks(
              texts = answering,
              ticker = ticker,
              immediate = reducedMotion,
              clock = clock,
              allowed = { id ->
                val now = answering.value
                now.id == id && now.text != null && closed != id && foreground() && currentScreenOn() && !currentSpeaking()
              },
              play = { haptics.play(FluidHapticEvent.FrequentTick) },
              settled = { settled.value = it },
            )
          }
          events.collect { (id, event) ->
            if (!foreground() || id.visit != answering.value.id.visit) return@collect
            if (event == FluidHapticEvent.WaitTick && !ticks) return@collect
            if (event != FluidHapticEvent.ReplyReady || !ticks) {
              haptics.play(event)
              return@collect
            }
            // La domanda in coda chiude subito i tick precedenti, ma nella stessa visita
            // la fine è ancora dovuta. Il campione finale può precedere il risveglio del ticker.
            launch {
              withTimeoutOrNull(ReplyReadyWaitMillis) {
                combine(settled, answering) { done, now ->
                  now.id != id || now.text == null || done === now
                }.first { it }
              }
              val now = answering.value
              if (foreground() && id.visit == now.id.visit) {
                // Anche allo scadere dei 500 ms la fine è l'ultimo colpo di questa risposta.
                if (now.id == id) closed = id
                haptics.play(event)
              }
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
  texts: Flow<ReplySample>,
  ticker: ReplyTicker,
  immediate: Boolean,
  clock: () -> Long,
  allowed: (ReplyId) -> Boolean,
  play: () -> Unit,
  /** L'ultimo campione di cui sono finiti i tick. */
  settled: (ReplySample?) -> Unit = {},
) = coroutineScope {
  val wake = Channel<Unit>(Channel.CONFLATED)
  var current: ReplySample? = null
  ticker.reset()
  launch {
    texts.collect { sample ->
      val previous = current
      val text = sample.text
      // Al ritorno del fuoco tutto il primo campione è già visibile. Al cambio di
      // visita si saltano solo le parole presenti quando il ViewModel ha riaperto la chat.
      when {
        text == null -> ticker.reset()
        previous == null -> ticker.skip(text)
        else -> {
          if (previous.id != sample.id) {
            ticker.reset()
            sample.seenOnEntry?.let(ticker::skip)
          }
          ticker.onText(text, clock(), immediate)
        }
      }
      current = sample
      settled(if (ticker.pending == 0) sample else null)
      wake.trySend(Unit)
    }
  }
  while (true) {
    val at = ticker.nextWakeAt()
    if (at == null) {
      settled(current)
      wake.receive()
      continue
    }
    val wait = at - clock()
    if (wait > 0) {
      withTimeoutOrNull(wait) { wake.receive() }
      continue
    }
    if (ticker.poll(clock()) && allowed(checkNotNull(current).id)) play()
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
