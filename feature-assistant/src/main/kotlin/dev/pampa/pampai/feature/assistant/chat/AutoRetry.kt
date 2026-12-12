package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * F12.pampai.6b1 (C3, § 6.3) · Il riprovo da solo di PampAI, per le attese che l'engine lascia.
 *
 * L'engine aspetta gia' da solo quando non c'e' un altro servizio: fino a 60 s, al piu' due volte (`FailoverPolicy`,
 * `maxWaits = 2`, `maxWaitSec = 60`), mostrando `WaitingRateLimit`. Fallisce con `RATE_LIMITED` solo se l'attesa supera i
 * 60 s o dopo le due attese. PampAI aggiunge **un** riprovo:
 * - per il limite **breve** o **di tipo non noto** (mai quello del giorno), con l'attesa detta dal servizio;
 * - se l'attesa e' fra 61 e 90 s, oppure fino a 90 s **dopo le due attese dell'engine**;
 * - con la chat aperta e davanti, senza nessuna azione nella domanda fallita, una volta sola per domanda.
 */
internal object AutoRetryPolicy {
  /** L'attesa piu' lunga che l'engine fa da solo (`FailoverPolicy.maxWaitSec`). */
  const val ENGINE_MAX_WAIT_SEC = 60

  /** Quante volte l'engine aspetta da solo (`FailoverPolicy.maxWaits`). */
  const val ENGINE_MAX_WAITS = 2

  /** Oltre questa attesa PampAI non riprova: si aspetta troppo con la chat aperta. */
  const val MAX_SEC = 90

  /**
   * I secondi da aspettare prima di riprovare, o null se non si riprova.
   *
   * @param engineWaits quante attese `WaitingRateLimit` ha fatto l'engine in questa domanda.
   * @param acted la domanda ha fatto un'azione (una ricevuta, uno strumento che scrive, una conferma chiesta).
   * @param visible la chat e' aperta e l'app davanti.
   * @param retried questa domanda e' gia' stata riprovata da sola.
   */
  fun delaySec(failure: AriaFailure, engineWaits: Int, acted: Boolean, visible: Boolean, retried: Boolean): Int? {
    if (!visible || acted || retried) return null
    if (failure.case != AriaFailureCase.LIMIT_SHORT && failure.case != AriaFailureCase.LIMIT_UNKNOWN) return null
    val wait = failure.retryAfterSec ?: return null
    return when {
      wait > MAX_SEC -> null
      wait > ENGINE_MAX_WAIT_SEC -> wait
      engineWaits >= ENGINE_MAX_WAITS -> wait.coerceAtLeast(1)
      // Sotto i 60 s l'engine aspetta da solo: se e' fallito lo stesso, non e' un'attesa che PampAI deve rifare.
      else -> null
    }
  }
}

/**
 * I fatti della domanda in corso che contano dopo, quando finisce: le attese dell'engine, la conferma chiesta, gli
 * strumenti usati. Si azzera quando parte una domanda nuova (uno stato al lavoro dopo uno a riposo).
 */
internal class LiveQuestionFacts {
  var engineWaits: Int = 0
    private set
  var confirmationAsked: Boolean = false
    private set
  private val toolNames = LinkedHashSet<String>()
  val tools: Set<String> get() = toolNames

  private var busy = false
  private var lastWaitSecond: Int? = null

  fun onState(state: AssistantState) {
    if (state.isBusy && !busy) reset()
    busy = state.isBusy
    if (state is AssistantState.WaitingRateLimit) {
      // Un'attesa nuova comincia quando prima non si aspettava, o quando il conto riparte da piu' in alto: fra due attese
      // l'engine passa per altri stati, ma uno StateFlow puo' saltarli.
      val previous = lastWaitSecond
      if (previous == null || state.secondsLeft > previous) engineWaits++
      lastWaitSecond = state.secondsLeft
    } else {
      lastWaitSecond = null
    }
    if (state is AssistantState.AwaitingConfirmation) confirmationAsked = true
    (state as? AssistantState.Working)?.toolName?.let { toolNames += it }
  }

  private fun reset() {
    engineWaits = 0
    confirmationAsked = false
    toolNames.clear()
    lastWaitSecond = null
  }
}

/**
 * Il conto alla rovescia del riprovo, sotto la risposta fallita [messageId]. Giro 2 (Opus 5): porta con se' la domanda
 * ([questionId]) che «Annulla» segna come gia' riprovata: quando il conto si ferma, se ne va insieme a lui.
 */
data class AutoRetryCountdown(val messageId: Long, val secondsLeft: Int, val questionId: Long? = null)

/**
 * L'orologio del riprovo: conta i secondi e chiama [onFire] a zero. [pause] si inietta nelle prove (il conto vero e' di 75 s).
 *
 * F12.pampai.6b1 (giro 1) · Il conto **si mette in pausa** quando la chat si ricrea (rotazione, tema chiaro/scuro, finestra
 * allargata sul Tab: [hold]) e **riparte da dove era** quando la chat torna davanti ([resume]). Si ferma davvero solo con
 * [cancel]. Niente tick a ogni secondo: decisione di Alessio del 10/12 (un tick quando l'attesa comincia e uno quando Aria
 * riprova, li suona il `ChatViewModel`).
 */
internal class AutoRetryClock(
  private val scope: CoroutineScope,
  private val pause: suspend (Long) -> Unit = { delay(it) },
) {
  private val current = MutableStateFlow<AutoRetryCountdown?>(null)
  val state: StateFlow<AutoRetryCountdown?> = current.asStateFlow()
  private var job: Job? = null
  private var fire: (() -> Unit)? = null
  private var held = false

  fun start(messageId: Long, seconds: Int, questionId: Long? = null, onFire: () -> Unit) {
    cancel()
    fire = onFire
    current.value = AutoRetryCountdown(messageId, seconds, questionId)
    run(seconds)
  }

  private fun run(seconds: Int) {
    job = scope.launch {
      var left = seconds
      while (left > 0) {
        pause(1_000L)
        left--
        if (left > 0) current.value = current.value?.copy(secondsLeft = left)
      }
      current.value = null
      job = null
      val onFire = fire
      fire = null
      onFire?.invoke()
    }
  }

  /** La chat si sta ricreando: il conto resta com'e', fermo, finche' non torna davanti ([resume]). */
  fun hold() {
    if (job == null) return
    job?.cancel()
    job = null
    held = true
  }

  /** La chat e' di nuovo davanti: un conto messo in pausa riparte dal secondo dov'era. */
  fun resume() {
    if (!held) return
    held = false
    val countdown = current.value ?: return
    run(countdown.secondsLeft)
  }

  /** Ferma il conto: Annulla, una domanda nuova, l'uscita vera dalla chat, un tocco su «Riprova». */
  fun cancel() {
    job?.cancel()
    job = null
    held = false
    fire = null
    current.value = null
  }
}
