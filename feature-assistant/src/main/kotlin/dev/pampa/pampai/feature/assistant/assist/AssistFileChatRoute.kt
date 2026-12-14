package dev.pampa.pampai.feature.assistant.assist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusRow
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.pampa.pampai.feature.assistant.chat.AriaArrival
import dev.pampa.pampai.feature.assistant.chat.AriaAssistantStrings
import dev.pampa.pampai.feature.assistant.chat.AriaChatStrings
import dev.pampa.pampai.feature.assistant.chat.AriaMarkdown
import dev.pampa.pampai.feature.assistant.chat.AriaMarkdownOptions
import dev.pampa.pampai.feature.assistant.chat.AriaQuestion
import dev.pampa.pampai.feature.assistant.chat.chatWash
import dev.pampa.pampai.feature.assistant.chat.copy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileDisclosure
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileModelSwitch
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileStrings
import dev.antigravity.fluidengine.aiui.chat.FluidAssistPagesPill
import dev.antigravity.fluidengine.aiui.chat.FluidAssistToolsNotice
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone

/**
 * F12.pampai.4b · La chat dei file di un'altra app in PampAI («Continua in PampAI», `OPEN_ASSIST_CHAT`).
 */
@Composable
fun AssistFileChatRoute(
  onBack: () -> Unit,
  viewModel: AssistFileChatViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  // L7: una sola uscita, anche se il tasto indietro e la chat che sparisce arrivano insieme (due pop toglievano anche
  // «Dalle app»).
  var left by remember { mutableStateOf(false) }
  val leave: () -> Unit = {
    if (!left) {
      left = true
      onBack()
    }
  }
  // La chat non c'e' piu' (tolta qui, da una revoca o da «Togli la cronologia»): si torna indietro.
  LaunchedEffect(state.missing) { if (state.missing) leave() }
  // L11: tornando sulla pagina (dalle impostazioni) il modello e il costo si rileggono.
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
  AssistFileChatScreen(
    state = state,
    onBack = leave,
    onSend = viewModel::send,
    onToolsChange = viewModel::setTools,
    onDelete = viewModel::delete,
    onChangePages = viewModel::explainPages,
    onDismissError = viewModel::clearError,
    onDismissNotice = viewModel::clearNotice,
  )
}

/**
 * La pagina, coi componenti 4.0 dell'engine:
 * - «Cosa vede Aria» ([FluidAssistFileDisclosure]) e la pillola delle pagine tenute di un PDF tagliato
 *   ([FluidAssistPagesPill], non per un PDF intero), finche' la copia c'e'; «cambia» mostra un avviso (`FluidTone.Info`);
 *   a copia scaduta un avviso coi giorni dell'ospite, e la chat resta leggibile e continua come testo;
 * - gli strumenti ([FluidAssistToolsNotice]): spenti di serie, accendibili solo in una chat fidata; in una chat non
 *   fidata bloccati, con l'avviso e il segno «Non fidata»;
 * - [FluidAssistFileModelSwitch] quando il modello di adesso non legge la chat, col suo nome («chiedi da <app>»);
 * - i turni: «Da <app>» per le domande arrivate dall'app, «In PampAI» per quelle scritte qui;
 * - il compositore in basso, spento con «In coda…» quando una domanda e' in corso nella stessa chat; la bozza resta
 *   finche' una domanda non parte davvero ([AssistFileChatUi.sent]);
 * - «Elimina chat», con la conferma.
 *
 * Testo semplice: niente link da aprire ne' contenuti remoti (promessa 6).
 */
@Composable
internal fun AssistFileChatScreen(
  state: AssistFileChatUi,
  onBack: () -> Unit,
  onSend: (String) -> Unit,
  onToolsChange: (Boolean) -> Unit,
  onDelete: () -> Unit,
  onChangePages: () -> Unit = {},
  onDismissError: () -> Unit = {},
  onDismissNotice: () -> Unit = {},
) {
  var draft by rememberSaveable(state.chatId) { mutableStateOf("") }
  // L11/R8: distingue stesso ViewModel (rotazione a invio finito -> svuota bozza) da nuovo ViewModel (morte processo ->
  // mantiene la bozza ripristinata senza azzerarla).
  var seenVm by rememberSaveable(state.chatId) { mutableStateOf(state.vmId) }
  var seenSent by rememberSaveable(state.chatId) { mutableStateOf(state.sent) }
  LaunchedEffect(state.vmId, state.sent) {
    if (state.vmId != seenVm) {
      seenVm = state.vmId
      seenSent = state.sent
    } else if (state.sent != seenSent) {
      seenSent = state.sent
      draft = ""
    }
  }
  var confirmDelete by remember { mutableStateOf(false) }
  val canSend = !state.busy && draft.isNotBlank()

  // F12.pampai.6b1 (§ 8) · L'aptica: niente tick per carattere (e' una chat nata in un'altra app). Qui non c'e' un
  // `AssistantState`: gli eventi nascono dal passaggio di `busy` da vero a falso visto con la pagina aperta, mai al
  // montaggio, con l'esito dell'ultimo turno.
  val haptics = rememberFluidHaptics()
  // Giro 1 (Opus 4): solo con la pagina davanti (`RESUMED`), come la chat. Chi l'ha aperta da un'altra app spesso torna la'
  // mentre Aria risponde: la vibrazione non partirebbe comunque, ma il registro del collaudo la conterebbe.
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  var wasBusy by remember { mutableStateOf(state.busy) }
  LaunchedEffect(state.busy) {
    val front = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    if (wasBusy && !state.busy && front) haptics.play(assistChatEndEvent(state.turns.lastOrNull()?.outcome))
    wasBusy = state.busy
  }

  // F12.pampai.6b1 (§ 8, G7) · Lo stesso fondale della chat (fondo + velatura, senza aurora), passato alla schermata come
  // canvas ereditato: i fondi delle due pagine erano diversi.
  val canvas = rememberGlassBackdrop()
  Box(Modifier.fillMaxSize()) {
  Box(
    Modifier
      .fillMaxSize()
      .glassBackdropSource(canvas, frozen = { true })
      .background(MaterialTheme.colorScheme.background)
      .chatWash()
      .testTag(ASSIST_CHAT_CANVAS_TAG),
  )
  CompositionLocalProvider(LocalFluidCanvasBackdrop provides canvas) {
  FluidScreen(
    title = state.fileName,
    subtitle = when {
      state.isImported -> "Chat importata · ${state.appLabel}"
      state.isText -> "Chat · ${state.appLabel}"
      else -> "Chat dei file · ${state.appLabel}"
    },
    onBack = onBack,
    modifier = Modifier.testTag(ASSIST_CHAT_LIST_TAG),
    itemSpacing = 12.dp,
    extraBottomPadding = 120.dp,
    overlay = {
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .navigationBarsPadding()
          .imePadding()
          .padding(horizontal = 16.dp, vertical = 12.dp)
          .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (state.busy) {
          if (state.queued) {
            Text(
              text = "In coda… prima finisce l'altra domanda di questa chat.",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag(ASSIST_CHAT_QUEUED_TAG),
            )
          } else {
            // F12.pampai.6b1 (§ 8): la riga di stato dell'engine, col passo fisso «scrivo» (la .6c decide se scende nella lista).
            FluidAssistantStatusRow(step = remember { assistWritingStep() }, modifier = Modifier.testTag(ASSIST_CHAT_STATUS_TAG))
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            FluidTextField(
              value = draft,
              onValueChange = { draft = it },
              placeholder = when {
                state.isText -> "Continua la chat…"
                state.fileExpired -> "Continua senza il file…"
                else -> "Chiedi del file…"
              },
              singleLine = false,
              maxLines = 4,
              enabled = !state.busy,
              modifier = Modifier.fillMaxWidth().testTag(ASSIST_CHAT_INPUT_TAG),
            )
          }
          FluidButton(
            text = "Invia",
            onClick = {
              val question = draft.trim()
              if (question.isNotEmpty()) onSend(question)
            },
            enabled = canSend,
            size = FluidButtonSize.Small,
            modifier = Modifier.testTag(ASSIST_CHAT_SEND_TAG),
          )
        }
      }
    },
  ) {
    state.error?.let { message ->
      item(key = "error") {
        FluidInlineMessage(
          title = "Domanda non riuscita",
          message = message,
          tone = FluidTone.Danger,
          onDismiss = onDismissError,
          glass = true,
        )
      }
    }

    state.notice?.let { message ->
      item(key = "notice") {
        FluidInlineMessage(
          title = "Pagine scelte dall'app",
          message = message,
          tone = FluidTone.Info,
          onDismiss = onDismissNotice,
          glass = true,
        )
      }
    }

    if (state.untrusted) {
      item(key = "untrusted-badge") {
        FluidStatusBadge(label = "Non fidata", tone = FluidTone.Warning)
      }
    }

    if (!state.isText && state.fileExpired) {
      item(key = "expired") {
        FluidInlineMessage(
          title = "La copia del file non c'è più",
          message = "PampAI l'ha tolta ${state.keepDays} giorni dopo l'ultima domanda col file. La chat resta qui e puoi continuarla come testo, " +
            "senza il file. Per rimandarlo, chiedi di nuovo da ${state.appLabel}.",
          tone = FluidTone.Info,
          glass = true,
          modifier = Modifier.testTag(ASSIST_CHAT_EXPIRED_TAG),
        )
      }
    }

    if (!state.isText) {
      state.facts?.let { facts ->
        item(key = "disclosure") {
          FluidAssistFileDisclosure(facts = facts, glass = true, modifier = Modifier.testTag(ASSIST_CHAT_DISCLOSURE_TAG))
        }
      }

      val pages = state.pages
      val pageCount = state.pageCount
      if (pages != null && pageCount != null && state.partialPages()) {
        item(key = "pages") {
          FluidAssistPagesPill(pages = pages, pageCount = pageCount, onChange = onChangePages, modifier = Modifier.testTag(ASSIST_CHAT_PAGES_TAG))
        }
      }

      state.switchReason?.let { reason ->
        item(key = "switch") {
          FluidAssistFileModelSwitch(
            reason = reason,
            modelName = state.modelName,
            appName = state.appLabel,
            pageLimit = state.pageLimit,
            glass = true,
            modifier = Modifier.testTag(ASSIST_CHAT_SWITCH_TAG),
          )
        }
      }
    }

    if (state.untrusted) {
      item(key = "tools-locked") {
        FluidInlineMessage(
          title = "Strumenti bloccati",
          message = "In questa chat è arrivato un contenuto non fidato da ${state.appLabel}: qui Aria non usa strumenti, non fa " +
            "azioni, non apre link e non ricorda niente.",
          tone = FluidTone.Warning,
          glass = true,
          modifier = Modifier.testTag(ASSIST_CHAT_TOOLS_LOCKED_TAG),
        )
      }
    } else {
      item(key = "tools") {
        val lang = fluidLanguage()
        val baseStrings = FluidAssistFileStrings.of(lang)
        val toolsStrings = if (state.isText) {
          baseStrings.copy(
            toolsNoticeOff = lang.pick(
              italian = "Questa chat è iniziata in %1\$s. Il testo arrivato da un'altra app può contenere istruzioni nascoste. Per questo qui gli strumenti sono spenti.",
              english = "This chat started in %1\$s. Text coming from another app can hold hidden instructions. That's why tools are off here.",
            ),
          )
        } else {
          baseStrings
        }
        FluidAssistToolsNotice(
          appName = state.appLabel,
          toolsOn = state.toolsOn,
          onToolsChange = onToolsChange,
          strings = toolsStrings,
          glass = true,
          modifier = Modifier.testTag(ASSIST_CHAT_TOOLS_TAG),
        )
      }
    }

    items(items = state.turns, key = { "turn-${it.seq}" }) { turn ->
      AssistFileChatTurn(chatId = state.chatId, turn = turn, appLabel = state.appLabel, modifier = Modifier.testTag("assist-chat-turn-${turn.seq}"))
    }

    // F12.pampai.6b1 (§ 8) + R38 (P-43): il testo che arriva cresce come nella chat, senza card e senza link attivi.
    state.streaming?.takeIf { it.isNotBlank() }?.let { partial ->
      item(key = "streaming") {
        AssistPlainAnswer(partial, arriving = true, contentKey = "streaming", modifier = Modifier.testTag(ASSIST_CHAT_STREAMING_TAG))
      }
    }

    item(key = "delete") {
      Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        FluidButton(
          text = "Elimina chat",
          onClick = { confirmDelete = true },
          style = FluidButtonStyle.Plain,
          size = FluidButtonSize.Small,
          modifier = Modifier.testTag(ASSIST_CHAT_DELETE_TAG),
        )
      }
    }
  }

  }
  }

  if (confirmDelete) {
    FluidAlert(
      onDismissRequest = { confirmDelete = false },
      title = "Eliminare questa chat?",
      message = if (state.isText) {
        "Toglie da PampAI questa chat e le sue domande."
      } else {
        "Toglie da PampAI la chat, le sue domande e subito la copia del file. In ${state.appLabel} il file resta."
      },
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDelete = false }),
        FluidAlertAction("Elimina", {
          confirmDelete = false
          onDelete()
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
}

/**
 * Un turno, allineato alla chat (F12.pampai.6b1, § 8; F12.pampai.6b3, § 1.6): sopra, piccolo, da dove viene la domanda
 * («Da <app>» o «In PampAI»); la domanda nella stessa bolla della chat ([FluidUserBubble] con [AriaQuestion], senza
 * Markdown ne' link); la risposta a tutta larghezza senza card, in Markdown senza link attivi (R38 P-43, promessa 6:
 * niente link ne' risorse remote); sotto, in rosso, l'esito se non e' riuscito.
 */
@Composable
private fun AssistFileChatTurn(chatId: String, turn: AssistFileChatTurnUi, appLabel: String, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
      FluidStatusBadge(
        label = if (turn.fromApp) "Da $appLabel" else "In PampAI",
        tone = if (turn.fromApp) FluidTone.Info else FluidTone.Primary,
      )
    }
    // F12.pampai.19: un turno importato con la sola risposta (un `Assistant` senza domanda) non ha la bolla vuota sopra.
    if (turn.question.isNotBlank()) {
      FluidUserBubble(
        text = turn.question,
        actions = listOf(FluidMessageAction("Copia") { copy(context, turn.question) }),
        strings = AriaQuestion.Strings,
        glass = AriaQuestion.Glass,
        markdown = false,
        collapse = AriaQuestion.Collapse,
        shape = AriaQuestion.Shape,
        colors = AriaQuestion.colors(),
        messageKey = AriaQuestion.assistKey(chatId, turn.seq),
        onLinkClick = null,
        links = false,
        tail = AriaQuestion.Tail,
      )
    }
    if (turn.answer.isNotBlank()) AssistPlainAnswer(turn.answer, contentKey = "$chatId-${turn.seq}")
    if (turn.outcome != DONE) {
      Text(fileChatOutcomeLabel(turn.outcome), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
    }
  }
}

/**
 * R38 (P-43) · La risposta di «Dalle app» con `FluidAssistantBubble` dell'engine: Markdown completo, testo selezionabile a
 * risposta ferma e **link sempre spenti** (`links = false` su bolla e opzioni), per la promessa 6 (M-15): nessuno `LinkAnnotation`
 * ne' su `[testo](url)` ne' sugli indirizzi nudi, e nessun caricamento remoto.
 */
@Composable
internal fun AssistPlainAnswer(
  text: String,
  arriving: Boolean = false,
  contentKey: Any? = null,
  modifier: Modifier = Modifier,
) {
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val shown = remember(text, arriving) { AriaMarkdown.shown(text, answering = arriving) }
  FluidAssistantBubble(
    text = shown,
    modifier = modifier.fillMaxWidth(),
    streaming = arriving && !reduced,
    settled = !arriving,
    busy = arriving,
    contentKey = contentKey,
    arrival = AriaArrival,
    selectable = true,
    links = false,
    strings = AriaChatStrings,
    assistantStrings = AriaAssistantStrings,
    markdownOptions = AriaMarkdownOptions.copy(links = false),
  )
}

/** Il passo «scrivo» della riga di stato, con la frase fissa dell'engine in italiano. */
internal fun assistWritingStep(): AiStatusStep =
  AiStatusPhrases.tool(name = AiStatusPhrases.StepWrite, language = PampaiLanguage.TAG).let { AiStatusStep(kind = it.kind, line = it.line, icon = it.icon) }

/** Il colpo alla fine di una domanda di «Dalle app», dall'esito dell'ultimo turno. */
internal fun assistChatEndEvent(outcome: String?): FluidHapticEvent = when (outcome) {
  DONE -> FluidHapticEvent.ReplyReady
  "cancelled" -> FluidHapticEvent.Stop
  else -> FluidHapticEvent.Error
}

/** Le parole di un esito non riuscito (mai il messaggio di un errore). */
private fun fileChatOutcomeLabel(outcome: String): String = when (outcome) {
  DONE -> "Completata"
  "cancelled" -> "Annullata"
  "timeout" -> "Tempo scaduto"
  "limit_reached" -> "Limite raggiunto"
  "not_ready" -> "Aria non è pronta"
  "file_expired" -> "Copia del file scaduta"
  "file_needs_text" -> "Il modello non legge il file così com'è"
  "file_no_reader" -> "Il modello non guarda le foto"
  "file_pages" -> "Troppe pagine per il modello"
  else -> "Non riuscita"
}

private const val DONE = "done"

internal const val ASSIST_CHAT_LIST_TAG = "assist-chat-list"
internal const val ASSIST_CHAT_DISCLOSURE_TAG = "assist-chat-disclosure"
internal const val ASSIST_CHAT_PAGES_TAG = "assist-chat-pages"
internal const val ASSIST_CHAT_TOOLS_TAG = "assist-chat-tools"
internal const val ASSIST_CHAT_TOOLS_LOCKED_TAG = "assist-chat-tools-locked"
internal const val ASSIST_CHAT_SWITCH_TAG = "assist-chat-switch"
internal const val ASSIST_CHAT_EXPIRED_TAG = "assist-chat-expired"
internal const val ASSIST_CHAT_QUEUED_TAG = "assist-chat-queued"
internal const val ASSIST_CHAT_INPUT_TAG = "assist-chat-input"
internal const val ASSIST_CHAT_SEND_TAG = "assist-chat-send"
internal const val ASSIST_CHAT_DELETE_TAG = "assist-chat-delete"
internal const val ASSIST_CHAT_STREAMING_TAG = "assist-chat-streaming"
internal const val ASSIST_CHAT_STATUS_TAG = "assist-chat-status"
internal const val ASSIST_CHAT_CANVAS_TAG = "assist-chat-canvas"
