package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoning
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import kotlinx.coroutines.delay

/**
 * Cosa sta sopra una risposta della chat: mentre lavora la Perla piccola e il passo in corso, a risposta finita
 * «Ci ho lavorato 8 s», che si apre sui passi. Un posto solo per le due, come nella card della sessione, perche' arrivano
 * insieme: a fine risposta lo stato sparisce (`Done` non ne ha) e i passi del run compaiono (la riga del run si scrive alla
 * fine). Due blocchi separati erano un salto doppio del testo sotto.
 *
 * F12.pampai.6b1 (P-05, § 4): il passo in corso e la sequenza sono `FluidAssistantReasoning` dell'engine, coi passi del
 * `ChatViewModel` mentre lavora e quelli del `Run` dopo ([ChatSteps]). `RunSteps` (modelli, gruppi, argomenti) esce dalla
 * chat: resta nel foglio «Dettagli» e nella card della sessione.
 */
@Immutable
internal sealed interface AnswerHeaderState {
  /** Quale posto occupa: il crossfade scatta fra posti diversi, non a ogni nuovo passo. */
  val slot: Int

  /**
   * Mentre lavora. [live]: lo stato dell'assistente, per la Perla piccola accanto (F12.pampai.6a). [steps]: i passi della
   * domanda in corso; vuoti, la riga e' il solo [text].
   */
  data class Status(val text: String, val live: AssistantState? = null, val steps: List<AiStatusStep> = emptyList()) : AnswerHeaderState {
    override val slot = 0
  }

  /** A risposta finita, i passi e il tempo del run o, in attesa, della risposta viva. */
  data class Steps(val steps: List<AiStatusStep>, val workMillis: Long?) : AnswerHeaderState {
    override val slot = 1
  }

  data object None : AnswerHeaderState {
    override val slot = 2
  }
}

/** Lo stato di lavoro piu' recente di una risposta, per tenerlo al suo posto finche' arriva il run. */
private class StatusMemo {
  var last: AnswerHeaderState.Status? = null
}

/**
 * Quale intestazione mostrare. Fra `Done` e la riga del run che arriva da Room passano pochi fotogrammi: l'ultimo stato
 * resta li' (al massimo [RunHoldMillis]) invece di chiudersi e riaprirsi, cosi' il posto non si stringe per poi allargarsi.
 *
 * @param provider chi stava rispondendo, per la riga senza passi («Groq ha raggiunto il limite»).
 * @param steps i passi della domanda in corso (`ChatUiState.liveSteps`).
 * @param runSteps i passi di una risposta salvata, dal suo run ([ChatSteps.fromRun]).
 * @param story la domanda in corso avra' il blocco «Ci ho lavorato» (`ChatUiState.liveStory`, [ChatSteps.storyOf]).
 *
 * Correzioni dopo il collaudo sul Tab S9, giro 2 · **Le righe di testo gia' a schermo non si spostano quando la risposta
 * finisce.** Quasi tutte le risposte non hanno passi da raccontare (niente strumenti, niente ragionamento): prima a `Done`
 * l'intestazione passava a `None` e il testo saliva di 48 dp con la misura animata. Adesso, senza [story], la riga di stato
 * se ne va **al primo testo** (`Answering`), quando sotto non c'e' ancora niente da leggere, o a `Done` se il testo arriva
 * tutto li' (`Working → Done`). Con [story] la riga resta fino al blocco, che e' alto uguale.
 */
@Composable
internal fun rememberAnswerHeader(
  live: AssistantState?,
  run: Run?,
  provider: ProviderId?,
  steps: List<AiStatusStep> = emptyList(),
  runSteps: (Run) -> List<AiStatusStep> = { emptyList() },
  story: Boolean = true,
  message: Message? = null,
): AnswerHeaderState {
  // Senza niente da raccontare la riga di stato lascia il posto al primo testo.
  val busy = live?.takeIf { it.isBusy && !(it is AssistantState.Answering && !story) }
  // Correzioni dopo il collaudo sul Tab S9 (riga 1): un passo che dura un attimo (la lente di «cerco gli strumenti» per
  // 100 ms) non arriva alla riga, cosi' l'icona non lampeggia.
  val steady = rememberSteadySteps(steps)
  val status = busy?.let { working ->
    val text = steady.lastOrNull()?.line ?: AssistantTexts.statusLine(working, provider)
    text?.let { AnswerHeaderState.Status(it, working, steady) }
  }
  val memo = remember(message?.id) { StatusMemo() }
  if (status != null) memo.last = status
  val awaitingRun = live is AssistantState.Done && run == null && story
  var holdOver by remember(awaitingRun) { mutableStateOf(false) }
  LaunchedEffect(awaitingRun) {
    if (!awaitingRun) return@LaunchedEffect
    delay(RunHoldMillis)
    holdOver = true
  }
  // Giro 2: i passi si chiedono al run e basta (una ricerca approfondita non ha strumenti ne' modelli, ma ha il suo passo).
  val saved = if (status == null && run != null) remember(run) { runSteps(run) } else emptyList()
  val last = memo.last
  val writing = last?.live as? AssistantState.Answering
  val interrupted = live is AssistantState.Cancelled || live is AssistantState.Failed ||
    (live == null && (message?.status == MessageStatus.CANCELLED || message?.status == MessageStatus.FAILED))
  return when {
    status != null -> status
    saved.isNotEmpty() -> AnswerHeaderState.Steps(saved, run!!.durationMillis)
    // Il run di un'interruzione può non contenere il livello. Se la persona stava già
    // leggendo una risposta DEEP conserviamo quel fatto, senza lasciare lo stato «scrivo».
    interrupted && writing?.tier == ModelTier.DEEP && writing.partial.isNotBlank() &&
      responseText(message, live).isNotBlank() ->
      AnswerHeaderState.Steps(listOf(ChatSteps.thinkingStep(message?.id.hashCode())), run?.durationMillis)
    awaitingRun && !holdOver && last != null -> last.copy(live = live)
    // La bolla della chat nuova può restare viva oltre i 400 ms. Chiudere qui il posto
    // del ragionamento farebbe risalire il testo di 48 dp, per poi riabbassarlo col run.
    awaitingRun -> {
      val completed = remember(live) { ChatSteps.fromDone(live) }
      if (completed.isEmpty()) AnswerHeaderState.None else AnswerHeaderState.Steps(completed, live.durationMillis)
    }
    else -> AnswerHeaderState.None
  }
}

/**
 * Il posto sopra la risposta. Il passaggio fra il lavoro e i passi e' un crossfade con la misura animata, le stesse molle
 * della card della sessione: il testo sotto scivola, non salta. Con il moto ridotto il cambio e' immediato.
 */
@Composable
internal fun AnswerHeader(header: AnswerHeaderState) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedContent(
    targetState = header,
    contentKey = { it.slot },
    transitionSpec = {
      if (targetState is AnswerHeaderState.None) {
        // Giro 2: il posto che si chiude lo fa di colpo, nello stesso fotogramma in cui il testo ne prende il posto (il primo
        // testo, o il testo intero a `Done`): una misura animata farebbe scivolare il testo che si sta leggendo.
        EnterTransition.None togetherWith ExitTransition.None using SizeTransform(clip = false) { _, _ -> snap() }
      } else if (reducedMotion) {
        EnterTransition.None togetherWith ExitTransition.None
      } else {
        fadeIn(FluidMotion.crossFade()) togetherWith fadeOut(FluidMotion.crossFade()) using
          SizeTransform(clip = false) { _, _ -> FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy) }
      }
    },
    label = "answerHeader",
  ) { shown ->
    // Giro 1 (Sonnet 6): la riga di stato e' una regione viva, ma durante un'attesa per un limite TalkBack la dice solo al
    // primo secondo («Groq ha raggiunto il limite: riprovo fra 20 s»), non a ogni secondo; quando Aria riprova torna a parlare.
    val waitSpeech = remember { WaitSpeech() }
    val speaks = waitSpeech.speaks((shown as? AnswerHeaderState.Status)?.live)
    val liveRegion = if (speaks) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    // Giro 2 (Sonnet 4): l'attesa a parole intere per TalkBack, non «1 min 15 s». F12.pampai.6b1 (D6 del collaudo
    // sull'emulatore): vale per tutte e due le righe, anche per quella dei passi (l'orologio e la freccia), che durante
    // l'attesa dell'engine e' quella che si vede. Sull'intestazione dei passi la descrizione sta in testa alla catena dei
    // modificatori, quindi prende il posto della riga dell'engine («…riprovo fra 16 s»).
    val spoken = (shown as? AnswerHeaderState.Status)?.let { status ->
      AssistantTexts.spokenStatus(status.live ?: AssistantState.Idle)?.let { words -> Modifier.semantics { contentDescription = words } }
    } ?: Modifier
    when (shown) {
      is AnswerHeaderState.Status -> Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // Lo stesso spazio sotto dei passi: scambiandosi, il testo sotto non si muove.
        modifier = Modifier.padding(bottom = 8.dp),
      ) {
        // F12.pampai.6a (PA-07): la Perla piccola, muta (la riga accanto lo dice gia' a TalkBack), animata solo mentre Aria
        // lavora. E' la sola Perla animata della pagina: i messaggi chiusi non hanno la riga di stato.
        // Correzioni dopo il collaudo (riga 19): la Perla sta al centro della riga chiusa (alta 40 dp, come l'intestazione
        // di `FluidAssistantReasoning`), all'altezza dell'icona e del testo; prima stava 7 dp piu' in alto.
        Box(Modifier.heightIn(min = StatusRowHeight), contentAlignment = Alignment.Center) {
          AriaStatusMark(live = shown.live)
        }
        if (shown.steps.isEmpty()) {
          Box(Modifier.heightIn(min = StatusRowHeight), contentAlignment = Alignment.CenterStart) {
            Text(
              text = shown.text,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Medium,
              modifier = Modifier.then(liveRegion).then(spoken).testTag(STATUS_TEXT_TAG),
            )
          }
        } else {
          // Il passo in corso con l'icona dell'app (o il glifo); al tocco si apre la sequenza.
          // Correzioni dopo il collaudo (riga 1): la riga chiusa dell'engine rifa' il testo da vuoto a ogni passo nuovo
          // (`key(text)` e l'arrivo sfocato da zero, `FluidAssistantStatusRow.kt`): per circa 250 ms si vedevano la Perla,
          // l'icona e la freccia senza parole, e durante l'attesa per un limite succedeva **a ogni secondo del conto**.
          // Qui il testo cambia di colpo, senza vuoto: la riga ha sempre le sue parole. Ripiego di PampAI, nota per
          // l'engine nel report (§ 14): l'intestazione dovrebbe tenere la frase vecchia finche' la nuova non e' disegnata.
          WorkingSteps(shown.steps, modifier = Modifier.weight(1f), headerModifier = spoken.then(liveRegion))
        }
      }
      is AnswerHeaderState.Steps -> FluidAssistantReasoning(
        steps = shown.steps,
        working = false,
        workMillis = shown.workMillis,
        modifier = Modifier.padding(bottom = 8.dp),
      )
      AnswerHeaderState.None -> Unit
    }
  }
}

/**
 * F12.pampai.6b1 (giro 1, Sonnet 6) · Quando la riga di stato parla a TalkBack: sempre, tranne durante un'attesa per un
 * limite dopo il suo primo secondo. Un'attesa nuova parla di nuovo. Giro 2 (Sonnet 6): l'attesa nuova si riconosce dal
 * conto che risale rispetto all'**ultimo** valore visto, non al primo: una seconda attesa piu' corta della prima (60 s, poi
 * 30 s, con lo stato in mezzo saltato) parla anche lei.
 */
internal class WaitSpeech {
  private var start: Int? = null
  private var last: Int? = null

  fun speaks(live: AssistantState?): Boolean {
    val waiting = live as? AssistantState.WaitingRateLimit
    if (waiting == null) {
      start = null
      last = null
      return true
    }
    val before = last
    last = waiting.secondsLeft
    if (before == null || waiting.secondsLeft > before) {
      start = waiting.secondsLeft
      return true
    }
    return waiting.secondsLeft == start
  }
}

/**
 * La riga chiusa dei passi mentre Aria lavora (`FluidAssistantReasoning`, `working = true`), col testo che cambia di colpo:
 * vedi il commento in [AnswerHeader] (correzioni dopo il collaudo, riga 1).
 */
@Composable
internal fun WorkingSteps(steps: List<AiStatusStep>, modifier: Modifier = Modifier, headerModifier: Modifier = Modifier) {
  val motion = LocalFluidMotionPolicy.current
  CompositionLocalProvider(LocalFluidMotionPolicy provides motion.copy(durationScale = 0f)) {
    FluidAssistantReasoning(
      steps = steps,
      working = true,
      modifier = modifier,
      headerModifier = headerModifier.testTag(STATUS_HEADER_TAG),
    )
  }
}

/** Quanto lo stato aspetta il run dopo `Done`, prima di chiudersi da solo (come nella sessione). */
private const val RunHoldMillis = 400L

/** L'altezza della riga di stato chiusa: quella dell'intestazione di `FluidAssistantReasoning` (40 dp). */
private val StatusRowHeight = 40.dp

/**
 * Correzioni dopo il collaudo sul Tab S9 (riga 1) · Quanto deve durare un passo **nuovo** prima di arrivare alla riga di
 * stato: un passo piu' breve (la lente di «cerco gli strumenti» fra due «Frullo le idee…», 100 ms nel video) non fa
 * lampeggiare l'icona. Un ritardo di 120 ms su un passo vero non si nota.
 */
internal const val StepSettleMillis = 120L

/**
 * I passi da mostrare nella riga di stato: quelli di adesso, ma un passo **nuovo** (un'altra icona, un'altra app, un altro
 * tipo) arriva solo se resta almeno [StepSettleMillis]. Lo stesso passo che cambia parole (il conto «riprovo fra 19 s»,
 * «18 s»…) e il primo passo di una domanda passano subito; anche la lista vuota passa subito.
 */
@Composable
internal fun rememberSteadySteps(steps: List<AiStatusStep>): List<AiStatusStep> {
  var settled by remember { mutableStateOf(steps) }
  val immediate = sameStep(settled, steps)
  val current by rememberUpdatedState(steps)
  // Anche le parole passate subito diventano l'ultima riga mostrata durante il prossimo ritardo.
  if (immediate) SideEffect { settled = steps }
  // Giro 2 (N3): il ritardo si conta da quando compare un passo **nuovo**, con la chiave sulla sua identita' (tipo, icona,
  // app, e quanti passi ci sono), non a ogni cambio di parole. Prima la chiave era la lista intera: un passo nuovo le cui
  // parole cambiano piu' spesso di 120 ms (il conto di un'attesa che parte) faceva ripartire il ritardo e non arrivava mai.
  val identity = StepIdentity(steps.size, steps.lastOrNull()?.kind, steps.lastOrNull()?.icon, steps.lastOrNull()?.app)
  LaunchedEffect(identity) {
    if (!sameStep(settled, current)) delay(StepSettleMillis)
    settled = current
  }
  return if (immediate) steps else settled
}

/** Chi e' l'ultimo passo, senza le sue parole: la chiave del ritardo di [rememberSteadySteps]. */
private data class StepIdentity(val count: Int, val kind: String?, val icon: String?, val app: String?)

/** Lo stesso passo, magari con parole nuove: subito. Un passo nuovo in coda: aspetta. */
internal fun sameStep(shown: List<AiStatusStep>, next: List<AiStatusStep>): Boolean {
  if (shown.isEmpty() || next.isEmpty()) return true
  if (next.size < shown.size) return true
  if (next.size != shown.size) return false
  val a = shown.last()
  val b = next.last()
  return a.kind == b.kind && a.icon == b.icon && a.app == b.app
}

/** Il tag della riga di stato senza passi (le prove). */
internal const val STATUS_TEXT_TAG = "chat-status-text"

/** Il tag dell'intestazione dei passi mentre Aria lavora (le prove). */
internal const val STATUS_HEADER_TAG = "chat-status-header"
