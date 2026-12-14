package dev.pampa.pampai.feature.assistant.session

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.imelink.FluidVoiceCanvas
import dev.antigravity.fluidengine.imelink.FluidVoiceError
import dev.antigravity.fluidengine.imelink.FluidVoiceLink
import dev.antigravity.fluidengine.imelink.FluidVoiceState

/**
 * F12.pampai.8a · Il filo fra la Fluid Keyboard e il pop-up (`dev.pampa.voice=1`, contratto «Tastiera su misura» v1.1,
 * P-80): i comandi della tastiera diventano la dettatura **unica** del [SessionController], e lo stato del pop-up torna
 * alla tastiera. Il microfono è sempre e solo quello di PampAI.
 *
 * - `listen` apre la dettatura nel campo, o continua l'ascolto che c'è già (nessun secondo microfono). Senza permesso,
 *   con Aria al lavoro o col pop-up nascosto risponde `error` col suo codice, subito (la tastiera aspetta 1 s);
 * - `stop` chiude la cattura e trascrive: il testo va nella bozza, poi `done`;
 * - `cancel` butta via l'ascolto, la bozza resta: `idle`;
 * - il tocco sulle parole dal vivo ([commit], P5) scrive il testo così com'è e manda `done`, anche da `listening`;
 * - [sync] porta lo stato del pop-up alla tastiera: `listening`, `processing`, poi `done`/`error`
 *   ([SessionController.dictationOutcome]) o `idle`. Uno `idle` non copre mai un `done` o un `error` appena mandati.
 *
 * Tutto dal filo principale, come il modulo.
 */
internal class SessionVoiceBridge(private val controller: SessionController) : FluidVoiceLink.Listener {

  /** Il collegamento della tastiera, dato dalla composizione appena c'è. */
  var link: FluidVoiceLink? = null

  /** La zona dei tasti che la tastiera lascia a PampAI (o no): la tiene la composizione. */
  var onCanvas: (FluidVoiceCanvas) -> Unit = {}

  private var seenOutcome = controller.dictationOutcome.value.serial

  override fun onListen() {
    val link = link ?: return
    reply(link, controller.startDictation(incognito = link.incognito))
  }

  override fun onStop() {
    controller.stopVoice()
  }

  override fun onCancel() {
    controller.cancelDictation()
    link?.let { if (it.state != FluidVoiceState.Idle) it.setState(FluidVoiceState.Idle) }
  }

  override fun onCanvasChanged(canvas: FluidVoiceCanvas) {
    onCanvas(canvas)
  }

  /**
   * Il microfono del campo a tastiera aperta (o con una bozza): la stessa dettatura del tasto della tastiera, così una
   * tastiera Pampa la mostra nella sua barra.
   */
  fun dictateFromField(): DictationStartResult {
    val result = controller.startDictation(incognito = link?.incognito == true)
    link?.let { reply(it, result) }
    return result
  }

  private fun reply(link: FluidVoiceLink, result: DictationStartResult) {
    when (result) {
      DictationStartResult.Started -> if (link.state != FluidVoiceState.Listening) link.setState(FluidVoiceState.Listening)
      // B-2: su `AlreadyListening` risponde sempre con lo stato vero (`listening` o `processing`), così la tastiera non
      // scade mai dopo 1 s (in `Listening` gia' attivo il modulo rimanda lo stato se `setState` non cambia nulla).
      DictationStartResult.AlreadyListening -> when (controller.liveState()) {
        is AssistantState.Listening -> if (link.state != FluidVoiceState.Listening) link.setState(FluidVoiceState.Listening)
        AssistantState.Transcribing -> link.setState(FluidVoiceState.Processing)
        else -> link.setState(FluidVoiceState.Error, FluidVoiceError.Unavailable)
      }
      DictationStartResult.MicDenied -> link.setState(FluidVoiceState.Error, FluidVoiceError.MicDenied)
      DictationStartResult.Busy -> link.setState(FluidVoiceState.Error, FluidVoiceError.Busy)
      DictationStartResult.Hidden -> link.setState(FluidVoiceState.Error, FluidVoiceError.Unavailable)
    }
  }

  /** Lo stato del pop-up ([state], quello di [SessionController.state]) verso la tastiera. */
  fun sync(state: AssistantState, dictationActive: Boolean) {
    val link = link ?: return
    when {
      state is AssistantState.Listening -> if (link.state != FluidVoiceState.Listening) link.setState(FluidVoiceState.Listening)
      // Solo dopo l'ascolto: un `processing` in ritardo non torna sopra un `done` gia' mandato.
      state == AssistantState.Transcribing -> if (link.state == FluidVoiceState.Listening) link.setState(FluidVoiceState.Processing)
      else -> {
        if (consumeOutcome()) return
        if (!dictationActive && (link.state == FluidVoiceState.Listening || link.state == FluidVoiceState.Processing)) {
          link.setState(FluidVoiceState.Idle)
        }
      }
    }
  }

  /** Una dettatura appena finita ([SessionController.dictationOutcome]): `done` o `error`, una volta sola. */
  fun consumeOutcome(): Boolean {
    val outcome = controller.dictationOutcome.value
    if (outcome.serial == seenOutcome) return false
    seenOutcome = outcome.serial
    val link = link ?: return true
    val error = outcome.error
    if (error == null) link.setState(FluidVoiceState.Done) else link.setState(FluidVoiceState.Error, error)
    return true
  }

  /** P5 · Il tocco sulle parole dal vivo: il testo così com'è nella bozza, e `done` subito. */
  fun commit(): Boolean {
    if (!controller.commitLiveDictation()) return false
    link?.setState(FluidVoiceState.Done)
    return true
  }

  /** Il livello della voce verso la tastiera: il modulo lo manda solo in `listening` e al più 20 volte al secondo. */
  fun level(value: Float) {
    link?.sendLevel(value)
  }

  /**
   * B-4 · Il pop-up si chiude (`onHide` / dispose) prima che l'IME si stacchi: se eravamo in `listening` o `processing`
   * manda subito `idle` in modo sincrono, così la tastiera torna ai tasti senza restare bloccata.
   */
  fun onSessionClosing() {
    val current = link ?: return
    if (current.state == FluidVoiceState.Listening || current.state == FluidVoiceState.Processing) {
      current.setState(FluidVoiceState.Idle)
    }
  }
}

/** Dove sta il fascio della voce (P-78) nel pop-up. */
internal enum class GlowPlace {
  /** Nessun fascio di PampAI. */
  None,

  /** Sotto la tastiera trasparente, spento fino al `top` della zona dei tasti (P7, `ceiling`). */
  Keyboard,

  /** Dal fondo della finestra, a tastiera chiusa: segue la voce e scorre mentre Aria elabora. */
  Sheet,
}

/** Dove stanno le parole dal vivo (K-14). */
internal enum class WordsPlace {
  None,

  /** Nella zona dei tasti che la tastiera lascia a PampAI (`canvas: true`). */
  Keyboard,

  /** Nel pop-up, sopra il campo (P4: tastiera coprente, incognito, vecchia, non Pampa, o chiusa). */
  AboveField,
}

/**
 * F12.pampai.8a · Cosa disegna il pop-up per la voce, deciso in un posto solo e senza Compose (le prove lo leggono).
 *
 * - **tastiera trasparente con la zona dei tasti** ([canvas]): fascio sotto la tastiera col tetto (P7) e parole nella
 *   zona, mentre ascolta o trascrive;
 * - **tastiera aperta senza zona** (coprente, incognito, v1.0, non Pampa, fluttuante): **nessun** fascio di PampAI sotto
 *   la tastiera — lo disegna la tastiera col livello che le manda PampAI — e parole sopra il campo (P4);
 * - **tastiera chiusa**: fascio dal fondo mentre ascolta, trascrive o Aria elabora (`processing` scorre da un lato
 *   all'altro), parole sopra il campo.
 */
@Immutable
internal data class SessionVoicePlan(val glow: GlowPlace, val processing: Boolean, val words: WordsPlace) {
  companion object {
    fun of(state: AssistantState, imeVisible: Boolean, canvas: Boolean, hasWords: Boolean): SessionVoicePlan {
      val listening = state is AssistantState.Listening
      val transcribing = state == AssistantState.Transcribing
      val voice = listening || transcribing
      val thinking = state is AssistantState.Classifying || state is AssistantState.Working ||
        state is AssistantState.WaitingRateLimit || state is AssistantState.SwitchingProvider
      val inCanvas = imeVisible && canvas
      val glow = when {
        imeVisible -> if (inCanvas && voice) GlowPlace.Keyboard else GlowPlace.None
        voice || thinking -> GlowPlace.Sheet
        else -> GlowPlace.None
      }
      val processing = when (glow) {
        GlowPlace.Keyboard -> transcribing
        GlowPlace.Sheet -> transcribing || thinking
        GlowPlace.None -> false
      }
      val words = when {
        !voice || !hasWords -> WordsPlace.None
        inCanvas -> WordsPlace.Keyboard
        else -> WordsPlace.AboveField
      }
      return SessionVoicePlan(glow, processing, words)
    }
  }
}
