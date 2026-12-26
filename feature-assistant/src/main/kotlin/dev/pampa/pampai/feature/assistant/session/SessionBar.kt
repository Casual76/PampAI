package dev.pampa.pampai.feature.assistant.session

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.aiui.voice.rememberFluidDictationGlowHalo
import dev.antigravity.fluidengine.imelink.FluidImeLink
import dev.antigravity.fluidengine.imelink.FluidImeLinkHost
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.pampa.pampai.feature.assistant.chat.AriaChatStrings
import dev.pampa.pampai.feature.assistant.chat.COMPOSER_MAX_LINES
import dev.pampa.pampai.feature.assistant.chat.ComposerField
import dev.pampa.pampai.feature.assistant.chat.FinalActionSymbol
import dev.pampa.pampai.feature.assistant.chat.LINKED_FIELD_TAG
import dev.pampa.pampai.feature.assistant.chat.LineKeyboard
import dev.pampa.pampai.feature.assistant.chat.SENT_HOLD_MS
import dev.pampa.pampai.feature.assistant.chat.dictationHaloInside
import dev.pampa.pampai.feature.assistant.chat.finalActionTarget
import dev.pampa.pampai.feature.assistant.chat.leftAfter
import dev.pampa.pampai.feature.assistant.chat.rememberFinalActionTap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Il segnaposto del campo del pop-up (P-80: la proposta della tastiera, decisa nella .8a), e quello sotto una risposta. */
internal const val SessionPlaceholder = "Scrivi ad Aria…"
internal const val SessionFollowUpPlaceholder = "Chiedi altro…"

/** Gli stessi, quando il testo è così grande che andrebbero a capo e il campo vuoto si aprirebbe su due righe. */
internal const val SessionPlaceholderShort = "Scrivi…"
internal const val SessionFollowUpPlaceholderShort = "Altro…"

/** Il raggio della capsula: mezza riga, così con un rigo solo le punte sono tonde; con la foto resta un riquadro morbido. */
internal val SessionFieldRadius: Dp = 28.dp

/** I margini sopra e sotto i tasti dentro la capsula: 48 dp di bersaglio in 56 di campo. */
internal val SessionFieldInset: Dp = 4.dp

/**
 * 2.0.2 · Il campo del pop-up come «Scrivi a Siri»: una capsula chiara accesa dalla luce di Aria ([fieldAura]), con la Perla
 * dentro a sinistra ([pearl]), «Allega lo schermo» e il tasto finale a destra. Con un allegato la sua miniatura sta **dentro** il
 * campo: sopra il testo ([tray], [trayShown]), o in riga col testo quando c'è poco posto ([inline]).
 *
 * F12.pampai.8a:
 * - il campo si dichiara alla Fluid Keyboard ([imeLink]): aspetto «modo Aria» e dettatura in sincronia;
 * - **il campo resta fermo** mentre si detta o si chiede a voce: le parole grandi le mostra il pop-up (`FluidLiveDictationText`
 *   nella zona dei tasti o sopra il campo), qui c'è solo la luce del fascio (P-78) **dentro** la capsula;
 * - il microfono a tastiera aperta detta nel campo ([onDictate]); a tastiera chiusa chiede ad Aria a voce ([onVoice]), come
 *   prima.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SessionBar(
  stamp: Long,
  text: String,
  currentText: () -> String,
  onTextChange: (String) -> Unit,
  state: AssistantState,
  textMode: Boolean,
  speaking: Boolean,
  hasAttachments: Boolean,
  light: SessionLight,
  glow: () -> Float,
  micLevel: StateFlow<MicLevel>,
  onAsk: suspend (String) -> Boolean,
  onVoice: () -> Unit,
  onStopVoice: () -> Unit,
  onStop: () -> Unit,
  onStopSpeaking: () -> Unit,
  /** Null quando lo schermo è già allegato: il tasto lascia il posto al testo. */
  onAttachScreen: (() -> Unit)?,
  pearl: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  /** Le foto sopra il testo, e se adesso ci sono: quando la domanda parte se ne vanno chiudendosi, non spariscono. */
  tray: @Composable () -> Unit = {},
  trayShown: Boolean = false,
  inline: (@Composable RowScope.() -> Unit)? = null,
  placeholder: String = SessionPlaceholder,
  /** Quello da mostrare appena la domanda è partita: la scheda arriva un attimo dopo, e il primo tornerebbe a farsi vedere. */
  nextPlaceholder: String = placeholder,
  preparingVoice: Boolean = false,
  imeLink: FluidImeLink? = null,
  onDictate: (() -> Unit)? = null,
  keyboardOpen: Boolean = WindowInsets.isImeVisible,
  /** Quanto è alto un rigo coi suoi margini: Perla e tasti stanno a metà di lui, anche col testo grande. */
  rowHeight: Dp = 48.dp,
  /** Quante righe può prendere il campo prima di scorrere dentro: le conta il pop-up, che sa quanto posto ha. */
  maxLines: Int = COMPOSER_MAX_LINES,
) {
  val listening = state is AssistantState.Listening
  val transcribing = state is AssistantState.Transcribing
  val focus = remember { FocusRequester() }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
  val keyboard = LocalSoftwareKeyboardController.current
  // P-78 · Il fascio sul campo: sale col livello della voce, scorre mentre trascrive, ritagliato dentro la capsula.
  val halo = rememberFluidDictationGlowHalo(
    level = { micLevel.value.level },
    processing = transcribing,
    active = listening || transcribing,
    darkTheme = dark,
    reducedMotion = reducedMotion,
  )
  LaunchedEffect(stamp, textMode, listening) {
    if (textMode && !listening) runCatching { focus.requestFocus() }
  }
  val sendScope = rememberCoroutineScope()
  var preparing by remember { mutableStateOf(false) }
  var preparation by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  // Come nella chat (D-H): fra l'invio riuscito e il primo stato al lavoro passano alcuni fotogrammi, e il tasto tornava microfono.
  var sentHold by remember { mutableStateOf(false) }
  var sentIn by remember { mutableStateOf<AssistantState?>(null) }
  LaunchedEffect(sentHold, state) {
    if (!sentHold) return@LaunchedEffect
    if (!state.isBusy && state == sentIn) delay(SENT_HOLD_MS)
    sentHold = false
  }
  fun submit() {
    // Il testo di adesso: [text] è quello dell'ultimo disegno.
    val captured = currentText()
    // SessionController has no queue contract. Keep the draft while the current request runs.
    if (state.isBusy || (captured.isBlank() && !hasAttachments)) return
    if (preparing || preparingVoice || sentHold) return
    preparing = true
    preparation = sendScope.launch {
      try {
        if (onAsk(captured)) {
          sentIn = state
          sentHold = true
          // Partita: i tasti scendono e lasciano il posto alla luce. Se intanto si scriveva già altro, la tastiera resta.
          val left = leftAfter(captured, currentText())
          left?.let(onTextChange)
          if (currentText().isBlank()) keyboard?.hide()
        }
      } finally { preparing = false; preparation = null }
    }
  }
  // A tastiera aperta (o con qualcosa da completare) il microfono detta nel campo; a tastiera chiusa chiede ad Aria.
  val voice: () -> Unit = { if (onDictate != null && (keyboardOpen || text.isNotBlank())) onDictate() else onVoice() }
  val waiting = preparing || preparingVoice || sentHold
  val action = if (waiting) FluidComposerAction.Stop else fluidComposerAction(hasInput = text.isNotBlank() || hasAttachments,
    busy = state.isBusy, listening = listening || transcribing, speaking = speaking)
    .let { if (it == FluidComposerAction.StopAndQueue) FluidComposerAction.Stop else it }
  val strings = AriaChatStrings
  // Partendo con la freccia la parola in composizione si conferma, come nella chat.
  val confirm = remember { arrayOf({}) }
  val finalTap = rememberFinalActionTap(action) {
    when (action) {
      FluidComposerAction.StopListening -> if (transcribing) onStop() else onStopVoice()
      FluidComposerAction.Stop -> if (preparing) preparation?.cancel() else onStop()
      FluidComposerAction.Mute -> onStopSpeaking()
      FluidComposerAction.Voice -> voice()
      FluidComposerAction.StopAndQueue, FluidComposerAction.Send -> { confirm[0](); submit() }
    }
  }
  val shape = remember { ContinuousCornerShape(SessionFieldRadius) }
  Box(modifier.fillMaxWidth().testTag(SESSION_FIELD_TAG)) {
    // La luce gira a ogni fotogramma: su un livello suo, così testo e icone non si ridisegnano con lei.
    Spacer(Modifier.matchParentSize().graphicsLayer { }.fieldAura(light, SessionFieldRadius, dark, glow))
    Column(
      Modifier
        .fillMaxWidth()
        .graphicsLayer { }
        .dictationHaloInside(halo, shape),
    ) {
      // La capsula cresce **verso l'alto**: Perla, testo e tasto stanno fermi in basso, e la foto si scopre e si richiude da
      // sopra di loro. La luce la segue perché è grande quanto lei.
      val step = FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)
      AnimatedVisibility(
        visible = trayShown,
        enter = if (reducedMotion) EnterTransition.None else expandVertically(step, expandFrom = Alignment.Bottom) + fadeIn(FluidMotion.fadeIn()),
        exit = if (reducedMotion) ExitTransition.None else shrinkVertically(step, shrinkTowards = Alignment.Bottom) + fadeOut(FluidMotion.fadeOut(90)),
      ) { tray() }
      Row(
        Modifier.fillMaxWidth().then(if (reducedMotion) Modifier else Modifier.animateContentSize(FluidMotion.snappy(), Alignment.BottomStart))
          .heightIn(min = rowHeight + SessionFieldInset * 2).padding(SessionFieldInset),
        verticalAlignment = Alignment.Bottom,
      ) {
        Box(Modifier.height(rowHeight), contentAlignment = Alignment.Center) { pearl() }
        if (inline != null) Row(Modifier.height(rowHeight), verticalAlignment = Alignment.CenterVertically) { inline() }
        Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
          val hint = when {
            listening -> "Ti ascolto…"
            transcribing -> "Scrivo…"
            waiting -> nextPlaceholder
            else -> placeholder
          }
          val input = Modifier.fillMaxWidth().focusRequester(focus)
          // «Preparo la richiesta» lo dicono lo Stop e la luce che accelera; TalkBack lo sente da qui.
          if (waiting) Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Preparo la richiesta…" })
          if (imeLink != null) FluidImeLinkHost(imeLink) {
            ComposerField(text, onTextChange, hint, { submit() }, maxLines, input.testTag(LINKED_FIELD_TAG), imeLink.keyboardOptions(LineKeyboard), confirm, 0)
          } else ComposerField(text, onTextChange, hint, { submit() }, maxLines, input, LineKeyboard, confirm, 0)
        }
        if (onAttachScreen != null && !listening && !transcribing) {
          SessionFieldButton("Allega lo schermo", onAttachScreen, Modifier.padding(vertical = (rowHeight - 48.dp) / 2)) {
            Icon(Icons.Rounded.CenterFocusWeak, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f), modifier = Modifier.size(24.dp))
          }
        }
        Box(Modifier.padding(vertical = (rowHeight - 48.dp) / 2).finalActionTarget(finalTap), contentAlignment = Alignment.Center) {
          val solid = action != FluidComposerAction.Voice && action != FluidComposerAction.Mute
          val disc by animateFloatAsState(if (solid) 1f else 0f, if (reducedMotion) snap() else FluidMotion.fluid(), label = "Disco del tasto")
          Box(
            Modifier.size(40.dp).graphicsLayer { scaleX = 0.4f + 0.6f * disc; scaleY = scaleX; alpha = disc.coerceIn(0f, 1f) }
              .background(ariaAccent(dark), FluidCapsuleShape),
          )
          FinalActionSymbol(action, strings, tint = if (solid) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f), size = if (solid) 21.dp else 23.dp)
        }
      }
    }
  }
}

/** Un tasto senza fondo dentro il campo: 48 dp di bersaglio e il suo nome per TalkBack. */
@Composable
internal fun SessionFieldButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Box(
    modifier.size(48.dp).fluidPressable(onClick = onClick, role = Role.Button, focusShape = FluidCapsuleShape).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) { content() }
}

/** Il viola di Aria nel pop-up: lo stesso `accent` che il campo chiede alla Fluid Keyboard (P-80). Il bianco ci si legge. */
internal fun ariaAccent(dark: Boolean): Color = if (dark) Color(0xFF7E66FF) else Color(0xFF6A4DF5)

internal const val SESSION_FIELD_TAG = "aria-session-field"
