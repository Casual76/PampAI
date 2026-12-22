package dev.pampa.pampai.feature.assistant.chat

import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.animation.animateContentSize
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.providerOrNull
import dev.antigravity.fluidengine.ai.orchestrator.questionOrNull
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleOutcome
import dev.antigravity.fluidengine.aiui.chat.FluidEmptyGreeting
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.aiui.chat.FluidQueuedBubble
import dev.antigravity.fluidengine.aiui.chat.FluidSmallAction
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.aiui.chat.fluidCopyToClipboard
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryNoticeCard
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryStrings
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.chat.EmptySuggestion
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.core.assistant.chat.Greetings
import dev.pampa.pampai.core.assistant.db.Attachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.STOPPED_OUTCOME
import java.time.LocalTime
import kotlin.random.Random

/**
 * La pagina vuota di una chat gia' aperta altre volte: il nome al centro e una frase sotto.
 *
 * La frase si sceglie una volta per apertura (`remember` senza chiave): rigenerarla a ogni
 * ricomposizione la farebbe cambiare mentre si scrive, che e' esattamente il contrario di un saluto.
 *
 * F12.pampai.6b1 (D4 del collaudo sull'emulatore): l'altezza della lista e' il **minimo**, non una misura fissa. Prima il
 * saluto aveva esattamente l'altezza della lista (`fillParentMaxHeight`): al 200 %, o con il composer cresciuto per una
 * domanda lunga, il contenuto non ci stava e restavano tagliati il primo suggerimento e il saluto sotto «Aria». Ora, se
 * serve piu' spazio, la riga cresce e la lista scorre; quando ci sta, il saluto e' al centro come prima (lo `Spacer` alto
 * quanto la lista e il saluto stanno tutti e due al centro dello stesso `Box`).
 */
@Composable
internal fun LazyItemScope.EmptyGreeting(
  hour: Int = remember { LocalTime.now().hour },
  /** F12.pampai.6b3 (§ 4) · I domini delle app collegate, per il terzo suggerimento. */
  domains: List<String> = emptyList(),
  /** F12.pampai.6b3 (§ 4) · C'e' una chat da riprendere: il quarto suggerimento, «Riprendi l'ultima chat». */
  hasLastChat: Boolean = false,
  onResumeLast: () -> Unit = {},
  hasRecent: Boolean = false,
  onSuggestion: (String) -> Unit = {},
) {
  val greeting = remember(hour) { Greetings.greeting(hour = hour, pick = Random.nextLong()) }
  // F12.pampai.6b3 (§ 4, C6): due generali per l'ora, uno dalle app collegate e «Riprendi l'ultima chat», senza titoli ne'
  // ricordi. L'ora si sceglie una volta per apertura, come la frase.
  val suggestions = remember(hour, domains, hasLastChat) { Greetings.emptyPage(Greetings.band(hour), domains, hasLastChat) }
  Box(Modifier.fillMaxWidth().testTag(EMPTY_GREETING_TAG), contentAlignment = Alignment.Center) {
    if (!hasRecent) Spacer(Modifier.fillParentMaxHeight())
    Column(Modifier.padding(top = if (hasRecent) 16.dp else 0.dp, bottom = if (hasRecent) 12.dp else 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      FluidEmptyGreeting(
        title = "Aria",
        greeting = greeting,
        suggestions = emptyList(),
        onSuggestion = onSuggestion,
        mark = { AriaGreetingMark() },
        bottomInset = 24.dp,
      )
      // I chip del saluto R36 hanno una sola riga. Prima di inviare al tocco si deve
      // poter leggere la frase completa anche con caratteri grandi o in finestra stretta.
      FlowRow(
        modifier = Modifier.padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // F6b1, giro 2, punto 10 (N-10, cattura 121) + F6b3 D8 / DC-3: l'altezza minima della capsula segue il testo reale
        // (una o piu' righe, a qualunque scala di testo da 100 % a 200 %), sempre con 10 dp di respiro sopra e sotto.
        val labelStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
        val textMeasurer = rememberTextMeasurer()
        suggestions.forEach { suggestion ->
          FluidGlassButton(
            text = suggestion.label,
            onClick = {
              when (suggestion) {
                is EmptySuggestion.Ask -> onSuggestion(suggestion.text)
                EmptySuggestion.ResumeLast -> onResumeLast()
              }
            },
            modifier = Modifier.suggestionCapsule(suggestion.label, labelStyle, textMeasurer).testTag(SUGGESTION_TAG),
            size = FluidGlassSize.Compact,
            grip = FluidPressGrip.YieldsToScroll,
          )
        }
      }
    }
  }
}

/**
 * La pagina vuota mentre un testo di un'altra app aspetta sopra il campo: solo il saluto, al centro dello spazio che resta fra la
 * barra in alto e il campo, tastiera compresa. Se non ci sta intero non si vede: mai tagliato a metà.
 */
@Composable
internal fun LazyItemScope.LoneGreeting(hour: Int = remember { LocalTime.now().hour }) {
  val greeting = remember(hour) { Greetings.greeting(hour = hour, pick = Random.nextLong()) }
  Box(
    Modifier.fillMaxWidth().fillParentMaxHeight()
      .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
      .testTag(EMPTY_GREETING_TAG),
    contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.layout { measurable, constraints ->
      val whole = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
      if (whole.height > constraints.maxHeight) layout(whole.width, 0) {} else layout(whole.width, whole.height) { whole.place(0, 0) }
    }) {
      FluidEmptyGreeting(title = "Aria", greeting = greeting, suggestions = emptyList(), onSuggestion = {}, mark = { AriaGreetingMark() }, bottomInset = 0.dp)
    }
  }
}

/**
 * La domanda in una bolla neutra a destra.
 *
 * Non e' una card di vetro a tutta larghezza. In una conversazione le due voci si distinguono per
 * forma prima che per etichetta, e una domanda che occupa la riga intera quanto la risposta toglie
 * proprio quel segnale.
 *
 * La matita è accanto alle frecce dell’ultima domanda con versioni ([showEdit]). Una matita accanto a
 * ogni bolla era rumore. Ma "modifica e rinvia" non cancella piu' niente (fa una versione nuova, e
 * le frecce riportano a quella di prima), quindi vale per ogni domanda: sta nella pressione lunga
 * sulla bolla (Copia, Modifica e rinvia), che TalkBack elenca fra le azioni insieme alle versioni.
 *
 * Con piu' versioni, sotto la bolla, a destra, le frecce "‹ 2/3 ›" ([VersionSwitcher]).
 */
@Composable
internal fun UserBubble(
  message: Message,
  onEdit: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenAttachment: (Attachment) -> Unit = {},
  showEdit: Boolean = true,
  /** Falso mentre Aria lavora su questa conversazione: frecce e modifica aspettano. */
  versionsEnabled: Boolean = true,
  onVersion: (Long) -> Unit = {},
  /** Una domanda lunga aperta o chiusa da chi la mostra; null: ci pensa la bolla. */
  expanded: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  FluidUserBubble(
    text = message.text,
    modifier = modifier,
    expanded = expanded,
    onExpandedChange = onExpandedChange,
    actions = listOf(
      FluidMessageAction("Copia", Icons.Rounded.ContentCopy) { copy(context, message.text) },
      FluidMessageAction("Modifica e rinvia", Icons.Rounded.Edit, onEdit),
    ),
    extraAccessibilityActions = versionAccessibilityActions(message.version, versionsEnabled, onVersion),
    attachments = if (message.attachments.isEmpty()) null else ({
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        message.attachments.forEach { attachment ->
          if (attachment.kind == AttachmentKind.IMAGE) {
            // La foto si vede: una miniatura vera, e un tocco la apre grande.
            AsyncImage(
              model = java.io.File(attachment.path),
              contentDescription = "Immagine allegata: ${attachment.name}",
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .size(88.dp)
                .clip(ContinuousCornerShape(FluidRadius.Control))
                .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f))
                .fluidPressable(onClick = { onOpenAttachment(attachment) }, role = Role.Image, haptic = null),
            )
          } else {
            FluidChip(
              label = attachment.name.take(28),
              selected = false,
              onClick = { onOpenAttachment(attachment) },
              leading = { Icon(Icons.Rounded.AttachFile, contentDescription = "Documento", modifier = Modifier.size(16.dp)) },
            )
          }
        }
      }
    }),
    below = if (message.version == null && !showEdit) null else ({
      // F12.pampai.6b3 (§ 1.5, nota 17 del Tab S9 della `.6b1`) · Il disegno dell'ultima icona (la matita, o la freccia ›)
      // finisce al bordo della bolla: la riga va verso la fine di (48 − 18) / 2 dp, specchiata in RTL (`offset` segue il
      // verso). Il bersaglio resta di 48 dp e sporge nel margine della pagina.
      androidx.compose.foundation.layout.Row(
        Modifier.offset(x = BELOW_OUTDENT),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
      ) {
        message.version?.let { version -> VersionSwitcher(version, enabled = versionsEnabled, onSelect = onVersion) }
        if (showEdit) FluidSmallAction(FluidIcons.Edit, "Modifica e rinvia", onEdit, modifier = Modifier.testTag(EDIT_QUESTION_TAG))
      }
    }),
    strings = AriaQuestion.Strings,
    glass = AriaQuestion.Glass,
    markdown = true,
    collapse = AriaQuestion.Collapse,
    shape = AriaQuestion.Shape,
    colors = AriaQuestion.colors(),
    messageKey = AriaQuestion.messageKey(message.conversationId, message.id),
    onLinkClick = null,
    links = true,
    tail = AriaQuestion.Tail,
  )
}

/**
 * F12.pampai.6b3 (§ 6, D8, DC-3) · Il respiro della capsula di un suggerimento della pagina vuota. Su una riga resta quello
 * della `.6b1` (N-10): la riga piu' 10 dp sopra e sotto. Su piu' righe — anche a testo 100 %–115 %, dove il pavimento 48 dp di
 * `fluidTouchTarget` mascherava `minIntrinsicHeight` — misura l'altezza del paragrafo sul vincolo disponibile (e prende il
 * massimo con `minIntrinsicHeight` quando supera i 48 dp, cosi' tiene conto anche della curva della capsula al 200 %) e
 * aggiunge sempre [breath] (20 dp: 10 sopra e 10 sotto).
 */
private fun Modifier.suggestionCapsule(
  text: String,
  style: TextStyle,
  measurer: TextMeasurer,
  sidePadding: androidx.compose.ui.unit.Dp = 16.dp,
  breath: androidx.compose.ui.unit.Dp = 20.dp,
): Modifier =
  layout { measurable, constraints ->
    val maxTextWidth = if (constraints.hasBoundedWidth) {
      (constraints.maxWidth - 2 * sidePadding.roundToPx()).coerceAtLeast(1)
    } else {
      Constraints.Infinity
    }
    val measured = measurer.measure(
      text = text,
      style = style,
      constraints = Constraints(maxWidth = maxTextWidth),
    )
    val touchFloor = 48.dp.roundToPx()
    val natural = if (constraints.hasBoundedWidth) measurable.minIntrinsicHeight(constraints.maxWidth) else 0
    val contentHeight = maxOf(measured.size.height, if (natural > touchFloor) natural else 0)
    val wanted = contentHeight + breath.roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = constraints.constrainHeight(maxOf(constraints.minHeight, wanted))))
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
  }

/** Il tag della matita «Modifica e rinvia» sotto l'ultima domanda. */
internal const val EDIT_QUESTION_TAG = "chat-edit-question"

/**
 * F12.pampai.6b3 (§ 1.5) · Di quanto la riga sotto la domanda va verso la fine: il margine fra il bersaglio di 48 dp di
 * `FluidSmallAction` e la sua icona di 18 dp, cosi' il disegno dell'ultima icona finisce al bordo della bolla.
 */
internal val BELOW_OUTDENT = ((48 - 18) / 2).dp

/** Il tag del saluto della chat vuota (D4: la sua riga e' alta almeno quanto la lista). */
internal const val EMPTY_GREETING_TAG = "chat-empty-greeting"

/** Un suggerimento della chat vuota. */
internal const val SUGGESTION_TAG = "chat-suggestion"

/** Cosa si legge sotto una domanda rimasta nella chat senza partire: cos'è successo, e il motivo se è fallita. */
internal fun unsentLine(question: QueuedQuestion): String {
  val edit = question.request?.anchor is dev.pampa.pampai.core.assistant.db.Anchor.Edit
  if (question.ended is AssistantState.Cancelled) return if (edit) "Modifica fermata" else "Fermata"
  val why = (question.ended as? AssistantState.Failed)?.let { " " + AssistantTexts.failure(AriaFailures.classify(it), inChat = true) }
  return (if (edit) "La modifica non è partita." else "Non è partita.") + why.orEmpty()
}

/**
 * Una domanda scritta mentre Aria lavorava, che aspetta il suo turno: la bolla della domanda, piu'
 * tenue, con sotto "In coda" e la X che la riporta nel campo. Parte da sola quando Aria finisce.
 *
 * F12.pampai.6d · Se non è partita ([QueuedQuestion.ended]) la stessa bolla resta lì, con il motivo, «Riprova» e la stessa X.
 */
@Composable
internal fun QueuedBubble(
  question: QueuedQuestion,
  onCancel: () -> Unit,
  onRetry: () -> Unit = {},
  conversationId: Long? = question.conversationId,
  index: Int = 0,
) {
  if (question.ended != null) FluidUserBubble(
    text = question.text,
    strings = AriaQuestion.Strings,
    markdown = true,
    collapse = AriaQuestion.Collapse,
    shape = AriaQuestion.Shape,
    colors = AriaQuestion.colors(),
    messageKey = AriaQuestion.queuedKey(conversationId, index),
    glass = AriaQuestion.Glass,
    tail = AriaQuestion.Tail,
    attachments = if (question.attachments.isEmpty()) null else ({
      val count = question.attachments.size
      Text(if (count == 1) "1 allegato" else "$count allegati", style = MaterialTheme.typography.labelSmall, color = AriaQuestion.colors().content)
    }),
    below = {
      Column(Modifier.padding(top = 4.dp), horizontalAlignment = Alignment.End) {
        Text(
          unsentLine(question),
          style = MaterialTheme.typography.bodySmall,
          color = if (question.ended is AssistantState.Cancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
          textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          FluidPillAction(Icons.Rounded.Refresh, "Riprova", onClick = onRetry)
          FluidSmallAction(Icons.Rounded.Close, "Riporta nel campo", onCancel)
        }
      }
    },
  ) else FluidQueuedBubble(
    text = question.text,
    onCancel = onCancel,
    attachmentCount = question.attachments.size,
    strings = AriaQuestion.Strings,
    markdown = true,
    collapse = AriaQuestion.Collapse,
    shape = AriaQuestion.Shape,
    colors = AriaQuestion.colors(),
    messageKey = AriaQuestion.queuedKey(conversationId, index),
    glass = AriaQuestion.Glass,
    onLinkClick = null,
    links = true,
    tail = AriaQuestion.Tail,
  )
}

/**
 * La risposta: testo a tutta larghezza, senza card.
 *
 * Una risposta chiusa in un riquadro si legge come una scheda; una conversazione vuole che le
 * parole stiano sulla pagina. Sopra, quando c'e' stato del lavoro, una riga richiudibile dice cosa
 * ha fatto; sotto stanno le azioni e la telemetria, in piccolo, per chi la va a cercare.
 *
 * La fine della risposta e' **un** movimento, non cinque. Prima, al `Done`, la riga di stato
 * spariva di colpo, la traccia compariva, i paragrafi diventavano Markdown, la riga delle azioni
 * spuntava e la misura animata si spegneva a meta'. Adesso: stato e traccia si scambiano nello
 * stesso posto ([AnswerHeader], come nella card della sessione), le azioni sfumano dentro, e la
 * colonna intera anima la sua misura finche' la risposta e' viva — [live] resta lo stato `Done`
 * finche' non comincia la domanda dopo (vedi `ChatRoute`), cosi' la molla arriva in fondo.
 *
 * @param live lo stato del runtime se riguarda questa risposta: in corso, o appena finita.
 */
@Composable
internal fun AssistantMessage(
  message: Message,
  run: Run?,
  live: AssistantState?,
  pending: PendingConfirmation?,
  actions: AnswerActions,
  modifier: Modifier = Modifier,
  /** F12.pampai.6b1 (§ 6.3) · Il conto del riprovo da solo, se e' di questa risposta. */
  autoRetry: AutoRetryCountdown? = null,
  /** F12.pampai.6b1 (§ 4.1) · I passi della domanda in corso, se e' questa la risposta viva. */
  liveSteps: List<AiStatusStep> = emptyList(),
  /** Giro 2 · La domanda in corso avra' il blocco «Ci ho lavorato» (`ChatUiState.liveStory`), se e' questa la risposta viva. */
  liveStory: Boolean = true,
  /** Giro 2 · Quando la chat ha visto fallire la domanda viva (`ChatUiState.liveFailedAtMillis`), se e' questa la risposta viva. */
  failedAtMillis: Long? = null,
  /** F12.pampai.6b1 (§ 5.2) · Il consiglio del modello sotto questa risposta (dopo le card della memoria), o null. */
  tip: (@Composable () -> Unit)? = null,
  /**
   * Giro 1 (Sonnet 4) · Gli altri servizi gia' al limite per questa domanda, anche nelle versioni sorelle
   * (`ChatViewModel.limitedProviders`): «Usa ‹servizio›» non li propone, e la frase li nomina solo se e' vero.
   */
  limited: Set<ProviderId> = emptySet(),
  expandedAnswer: MutableState<Long?>? = null,
  /** F12.pampai.6b3 (tappa 8, § 3.6, P-46) · Vero solo per l'ultima risposta del cammino (i seguiti si vedono solo qui). */
  isLastAnswer: Boolean = false,
  /** F12.pampai.6b3 (tappa 8, § 3.6) · Stato «campo vuoto e interruttore acceso», letto via `derivedStateOf` solo nella fila. */
  showFollowUps: () -> Boolean = { true },
) {
  val busy = live?.isBusy == true
  // Chi stava rispondendo: l'ultimo modello che ha parlato, o il servizio del passaggio. Serve a
  // nominarlo in un fallimento ("OpenRouter e' al limite"): con la 2.8.0 lo porta anche `Failed`.
  val answering = run?.failure?.provider ?: (live as? AssistantState.Failed)?.provider ?: run?.models?.lastOrNull()?.provider ?: run?.provider
  val text = responseText(message, live)
  val header = rememberAnswerHeader(live, run, answering, liveSteps, actions.runSteps, story = liveStory, message = message)
  // Finita: nessun lavoro in corso su di lei. Una risposta rimasta aperta su disco senza nessuno
  // che la scriva (l'app chiusa a meta') e' finita anche lei, e ha "Riprova".
  val settled = !busy
  val failureKind = message.failureKind ?: (live as? AssistantState.Failed)?.kind
  val failed = message.status == MessageStatus.FAILED || live is AssistantState.Failed
  val cancelled = message.status == MessageStatus.CANCELLED || live is AssistantState.Cancelled
  // Le formule LaTeX si riscrivono in testo prima del Markdown, e mentre il testo arriva un `[[` aperto in coda non si
  // vede (AriaMarkdown, § 3.2).
  val answeringNow = live is AssistantState.Answering
  val shown = remember(text, answeringNow) { AriaMarkdown.shown(text, answering = answeringNow) }
  // Come finisce una risposta senza (o oltre) il suo testo; la tabella dei casi e' `fluidOutcomeLines`.
  // C3: il fallimento classificato (limite breve, del giorno, di tipo non noto, chiave, rete) e la sua frase, dalla
  // tabella unica di AriaFailures: la stessa della notifica.
  // Giro 1: «X e Y hanno raggiunto il limite» solo coi servizi davvero al limite. Giro 2 (Sonnet 1): nella chat la frase dei
  // limiti non dice mai l'attesa (il numero che scende sta nella riga del conto, quando c'e'), cosi' non resta un numero falso
  // dopo «Annulla» o Home e la frase non cambia quando il conto parte.
  val switches = run?.switches.orEmpty()
  val limitedHere = remember(limited, switches) { (limited + AssistantTexts.limited(switches)).distinct() }
  val tried = remember(switches, limitedHere) { (AssistantTexts.tried(switches) + limitedHere).distinct() }
  val failure = if (failed) ariaFailureOf(message, run, live, answering, failedAtMillis) else null
  val now = rememberWallMinute(failure?.takeIf { it.case == dev.pampa.pampai.core.assistant.chat.AriaFailureCase.LIMIT_DAY }?.retryAtMillis)
  val outcome = answerOutcome(failed, failure?.let { AssistantTexts.failure(it, limitedHere, inChat = true, nowMillis = now) }, failureKind, cancelled, live, message.status)
  val switchLine = answerSwitchLine(busy, failed, text, run, live)
  // F12.pampai.6b2 (§ 1.1): ogni risposta riuscita, anche l'ultima e anche con piu' versioni, parte con la riga chiusa; un
  // tocco la apre. Le frecce delle versioni, gli errori, «Riprova» e «Dettagli» restano sempre in vista.
  val hasText = text.isNotBlank()
  val retry = failed || cancelled || !hasText
  val expandable = settled && !retry
  val expanded = expandedAnswer ?: remember(message.id) { mutableStateOf<Long?>(null) }
  val actionsOpen = expanded.value == message.id
  val local = run?.outcome == LOCAL_OUTCOME || run?.outcome == STOPPED_OUTCOME
  // R38 (P-43) · Su una risposta finita la pressione lunga sul testo attiva la selezione nativa dell'engine
  // (`selectable = true`, `selectionActions`), senza `onLongClick` ne' ancora del menu sulla bolla
  // che ruberebbero il gesto al `SelectionContainer`. Il tasto «⋯» apre `answerMenu`, il tocco singolo apre/chiude la riga
  // azioni, e TalkBack conserva tutte le azioni personalizzate (piu' l'ancora alta zero di «Rigenera»).
  // .6b2-bis (verifica 2 del giro 1, punto 2): l'anteprima sollevata si calcola solo a risposta finita.
  val preview = remember(text, settled) { if (settled) liftPreview(text) else null }
  val regenerateController = if (settled && !local) rememberFluidContextMenu(actions = {
    if (retry) retryMenu(message, answering, actions)
    else regenerateMenu(message, answering, actions, research = run?.outcome == RESEARCH_OUTCOME)
  }, preview = preview) else null
  // In navigazione da tastiera (`InputMode.Keyboard`, Tab/Invio) il `SelectionContainer` interno a `FluidMarkdown`
  // assorbirebbe il fuoco del contenitore `clickable` impedendo a Tab+Invio di aprire la riga azioni; in modalita'
  // tocco (predefinita, incluso `Ctrl+C` da tastiera fisica) la selezione nativa resta sempre attiva.
  val keyboardNav = LocalInputModeManager.current.inputMode == InputMode.Keyboard
  val selectionActions = if (settled && hasText && !keyboardNav) answerSelectionActions(message, actions) else emptyList()
  // Il tocco non comprime il testo. Anche la tastiera fisica e TalkBack possono aprire la riga. Un tocco su un link, su un
  // chip, sull'intestazione o su un tasto lo prende lui: qui arriva solo quello che nessuno ha preso.
  val interaction = when {
    expandable -> Modifier.clickable(
      interactionSource = null, indication = null,
      onClickLabel = if (actionsOpen) "Nascondi azioni" else "Mostra azioni",
      onClick = { expanded.value = if (actionsOpen) null else message.id },
    )
    // Giro 1 di correzioni (nota 3): una risposta fallita o fermata col suo testo non ha la riga a richiesta (la sua c'e'
    // sempre). Niente tocco, quindi TalkBack non annuncia un «tocca due volte» che non fa niente; il nodo unisce comunque
    // testo e azioni personalizzate per TalkBack.
    settled && hasText -> Modifier.semantics(mergeDescendants = true) {}
    else -> Modifier
  }
  // «Condividi» chiede ogni volta che cosa mandare. La domanda sta qui, con la sua risposta; il foglio si compone solo dopo il
  // primo tocco, e se la risposta riparte si chiude.
  var sharing by rememberSaveable(message.id) { mutableStateOf(false) }
  var shareOpened by remember { mutableStateOf(sharing) }
  val askShare = { shareOpened = true; sharing = true }
  if (shareOpened) {
    val context = LocalContext.current
    val sources = run?.sources ?: AnswerSourceSet.EMPTY
    val shareText = remember(message, sources) { AnswerShare.text(message, sources) }
    ShareChoiceSheet(
      visible = sharing && settled,
      canShareAnswer = shareText != null,
      hasSources = sources.count > 0,
      onAnswer = {
        if (sharing && shareText != null) {
          sharing = false
          if (!AnswerShare.send(context, shareText)) android.widget.Toast.makeText(context, AnswerShare.NOT_SENT, android.widget.Toast.LENGTH_LONG).show()
        }
      },
      onChat = { if (sharing) { sharing = false; actions.onShare(message) } },
      onDismiss = { sharing = false },
    )
  }
  val talkBack = if (!settled) emptyList() else answerAccessibilityActions(
    message, hasText, regenerable = regenerateController != null, actions = actions, retry = retry, askShare = askShare,
    openRegenerate = {
      // Una «Riprova» con un servizio solo riprova subito, come la pillola; con piu' servizi apre il suo menu.
      if (retry && askOthersMenu(message, answering, actions).isEmpty()) actions.onRegenerate(message) else regenerateController?.open()
    },
  )
  FluidAssistantBubble(
    text = shown,
    modifier = modifier.then(interaction).semantics {
      customActions = talkBack + versionAccessibilityActions(message.version, !actions.versionsLocked, actions.onVersion)
    },
    streaming = live is AssistantState.Answering && !dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion,
    settled = settled,
    selectable = !keyboardNav,
    selectionActions = selectionActions,
    // Una per messaggio: una versione vecchia ritrovata con le frecce e' gia' letta, non si rivela.
    contentKey = message.id,
    arrival = AriaArrival,
    header = { AnswerHeader(header) },
    confirmation = pending.takeIf { live is AssistantState.AwaitingConfirmation },
    onConfirm = actions.onResolve,
    outcome = outcome,
    busy = busy,
    // F12.pampai.6b3 (§ 5) · I chip non stanno piu' nella bolla: la fila la disegna PampAI in fondo, dopo azioni e card.
    chips = emptyList(),
    switchLine = switchLine,
    actions = {
      // Lo slot dell'engine e' una riga: le card, i tasti dell'errore e la riga delle azioni stanno uno sotto l'altro
      // (F12.pampai.6b1: in una riga il primo pezzo a tutta larghezza lasciava zero spazio agli altri).
      // F12.pampai.6b3 (§ 5, piano § .6) · Sotto una risposta l'ordine e' sempre lo stesso: il testo (con la riga d'esito e
      // quella del servizio, nella bolla) → (F12.pampai.7a) la cartolina della mappa → le ricevute e le fonti → le azioni (la riga d'errore, la riga a richiesta) → al piu' una
      // card (un ricordo, o «N cambi · Vedi», o il consiglio del modello) → la fila dei chip. TalkBack legge nello stesso ordine.
      Column(Modifier.fillMaxWidth()) {
      regenerateController?.let { RegenerateTalkBackAnchor(it) }
      // F12.pampai.7a · La cartolina della mappa → le ricevute → le fonti (app e «Fonti · N»), poi le azioni.
      AnswerEvidence(message.receipts, run?.sources ?: AnswerSourceSet.EMPTY)
      if (failed) {
        FailureActionRow(
          failure = failure,
          alternative = actions.alternativeFor(failure, tried),
          autoRetry = autoRetry,
          enabled = !actions.locked,
          onUse = { provider -> actions.onRegenerateWith(message, provider) },
          onKeys = actions.onOpenKeys,
          onCancel = actions.onCancelAutoRetry,
          onModels = actions.onOpenModels,
        )
      }
      // Solo l'altezza della riga si muove. Un'azione richiusa non resta toccabile durante l'uscita.
      val reduced = LocalFluidMotionPolicy.current.reducedMotion
      // Giro 3 (N-T3) · La riga che si apre sotto il campo diventa visibile: finita l'apertura la pagina scorre fino a
      // metterla sopra il campo; con «Riduci movimento» subito, con un salto (ChatReveal.kt).
      val revealOnOpen = rememberRevealOnOpen(open = actionsOpen && expandable, key = message.id, reduced = reduced)
      Box((if (expandable && !reduced) Modifier.fillMaxWidth().animateContentSize(
        FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy),
      ) else Modifier).then(revealOnOpen.outer)) {
        if (settled) Box(revealOnOpen.inner) {
         AnswerActionRow(
          message = message,
          run = run,
          text = text,
          failed = failed,
          retry = retry,
          answering = answering,
          open = !expandable || actionsOpen,
          onDetails = { actions.onDetails(failureReportOf(message, run, live).withMeaning()) },
          actions = actions,
          askShare = askShare,
         )
        }
      }
      AnswerCard(
        messageId = message.id,
        notices = message.memoryNotices,
        onUndo = { noticeId -> actions.onUndoMemory(message.id, noticeId) },
        onAnswer = { noticeId, accept -> actions.onAnswerMemory(message.id, noticeId, accept) },
        onOpen = actions.onOpenMemory,
        tip = tip,
        onUndoPersonality = { noticeId -> actions.onUndoPersonality(message.id, noticeId) },
        onOpenPersonality = actions.onOpenPersonality,
        onUndoSetting = { noticeId -> actions.onUndoSetting(message.id, noticeId) },
        onDismissSetting = { noticeId -> actions.onDismissSetting(message.id, noticeId) },
        onOpenSettingChanges = actions.onOpenSettingChanges,
      )
      val followUps = if (isLastAnswer && settled && message.status == MessageStatus.DONE && !failed && !cancelled) {
        message.followUps
      } else {
        emptyList()
      }
      AnswerChipRow(
        chips = message.chips,
        chipLabel = AssistantTexts::chipLabel,
        onChip = actions.onChip,
        followUps = followUps,
        showFollowUps = showFollowUps,
        onFollowUp = actions.onFollowUp,
      )
      }
    },
    animateSize = live != null && !dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion,
    strings = AriaChatStrings,
    assistantStrings = AriaAssistantStrings,
    markdownOptions = fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT),
  )
}

/**
 * F12.pampai.6b2, giro 1 di correzioni (rilievo 1 della verifica dell'interfaccia) · L'ancora del menu di «Rigenera» (o di
 * «Riprova») che TalkBack apre dalla risposta con la riga chiusa: un nodo alto zero in cima alle azioni, cioe' sotto il testo.
 * Non e' la bolla, che ha gia' l'ancora di «⋯»; non si tocca (non ha altezza), quindi non si accende ne' si gonfia.
 */
@Composable
private fun RegenerateTalkBackAnchor(controller: dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController) {
  Box(Modifier.fillMaxWidth().height(0.dp).fluidContextMenuAnchor(controller).testTag(REGENERATE_TALKBACK_ANCHOR_TAG))
}

internal const val REGENERATE_TALKBACK_ANCHOR_TAG = "chat-answer-regenerate-talkback"

@Composable
internal fun MemoryNoticeCards(
  messageId: Long,
  notices: List<PersistedMemoryNotice>,
  onUndo: (String) -> Unit,
  onAnswer: (String, Boolean) -> Unit,
  onOpen: () -> Unit,
  onUndoPersonality: (String) -> Unit = {},
  onOpenPersonality: () -> Unit = {},
) {
  // F12.pampai.20b · Le card dei cambi di impostazione hanno la loro colonna ([SettingNoticeCards]), mai qui.
  val shown = notices.filterNot { it.isSettingChange }
  if (shown.isEmpty()) return
  val strings = FluidMemoryStrings.of(fluidLanguage())
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    shown.forEach { item ->
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // F12.pampai.20a · La card «Ho cambiato la mia personalità» sta nella stessa colonna dei ricordi (Room v15).
        if (item.isPersonality) {
          PersonalityNoticeCard(item, onUndo = { onUndoPersonality(item.id) }, onOpen = onOpenPersonality)
        } else FluidMemoryNoticeCard(
          notice = item.toNotice(),
          onUndo = { onUndo(item.id) },
          strings = strings,
          onOpen = onOpen,
          onAnswer = { accept -> onAnswer(item.id, accept) },
        )
        // Le card della personalità mostrano già `statusNote` dentro la card (anche nel foglio e nel pop-up).
        if (!item.isPersonality) item.statusNote?.takeIf { it.isNotBlank() }?.let { note ->
          Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
          )
        }
      }
    }
  }
}

/**
 * F12.pampai.6b1 (C3) · I tasti di una risposta fallita, sopra la riga di sempre: il conto del riprovo da solo con
 * «Annulla» (§ 6.3), «Usa ‹servizio›» per il limite del giorno o di tipo non noto, «Apri le chiavi» per il limite del
 * giorno e la chiave rifiutata. Niente se non c'e' niente da proporre.
 */
@Composable
internal fun FailureActionRow(
  failure: AriaFailure?,
  alternative: ProviderId?,
  autoRetry: AutoRetryCountdown?,
  enabled: Boolean,
  onUse: (ProviderId) -> Unit,
  onKeys: () -> Unit,
  onCancel: () -> Unit,
  /** Apre la scelta del modello di questa chat, quando la frase dice «scegline un altro». */
  onModels: (() -> Unit)? = null,
) {
  val keys = failure?.offersKeys == true
  val models = onModels?.takeIf { failure?.kind == dev.antigravity.fluidengine.ai.orchestrator.FailureKind.MODEL_UNAVAILABLE }
  if (autoRetry == null && alternative == null && !keys && models == null) return
  FlowRow(
    modifier = Modifier.fillMaxWidth().testTag(FAILURE_ACTIONS_TAG),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (autoRetry != null) {
      // Giro 2 (Sonnet 4, 5): il conto non e' una regione viva. Lo annuncia una volta il ViewModel quando comincia
      // (`ChatViewModel.announcements`, dopo la frase dell'errore); qui TalkBack legge, a chi ci arriva, il tempo che manca
      // davvero, a parole intere. Il numero che scende si vede e basta: nessun annuncio a ogni secondo.
      // Correzioni dopo il collaudo sul Tab S9 (riga 4): il conto ha le cifre tabulari e la larghezza della frase piu'
      // larga che puo' dire (al piu' 90 s), cosi' «Annulla» accanto resta fermo mentre il conto scende; prima passando da
      // «1 min 14 s» a «38 s» saltava di 35 dp a sinistra, sotto il dito.
      val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
      Text(
        text = autoRetryLine(autoRetry.secondsLeft),
        style = style,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
          .align(androidx.compose.ui.Alignment.CenterVertically)
          .then(rememberAutoRetrySlot(style))
          .testTag(AUTO_RETRY_TAG)
          .clearAndSetSemantics { contentDescription = autoRetrySpoken(autoRetry.secondsLeft) },
      )
      FluidPillAction(
        Icons.Rounded.Close,
        "Annulla",
        onClick = onCancel,
        modifier = Modifier.semantics { contentDescription = AUTO_RETRY_CANCEL },
      )
    }
    if (alternative != null) FluidPillAction(Icons.Rounded.SwapHoriz, "Usa ${alternative.label}", onClick = { onUse(alternative) }, enabled = enabled)
    if (keys) FluidPillAction(Icons.Rounded.Key, "Apri le chiavi", onClick = onKeys)
    if (models != null) FluidPillAction(Icons.Rounded.SwapHoriz, "Scegli il modello", onClick = models)
  }
}

/**
 * F12.pampai.6b1 (§ 5.2) · Sotto quale risposta va il consiglio del modello: l'ultima, finita bene, mai mentre Aria scrive;
 * se sotto quella c'e' gia' una card della memoria («Ho ricordato…») il consiglio aspetta la risposta dopo (una card per
 * risposta). Null: da nessuna parte.
 */
internal fun modelTipMessageId(messages: List<Message>, live: AssistantState?): Long? {
  if (live?.isBusy == true) return null
  val last = messages.lastOrNull { it.role == dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT } ?: return null
  if (last.status != MessageStatus.DONE || last.text.isBlank() || last.memoryNotices.isNotEmpty()) return null
  return last.id
}

/**
 * Il posto del conto: largo quanto la frase piu' larga che si puo' vedere (da 1 a [AutoRetryPolicy.MAX_SEC] secondi) e, in
 * una riga piu' stretta di lei (il testo grande, al 200 %), alto quanto la frase che va a capo su piu' righe. Misure fatte
 * con lo stile e la densita' di adesso, una volta per larghezza. Cosi' «Annulla», accanto o sotto, resta fermo mentre il
 * conto scende. Giro 2: il conto non ha piu' `maxLines = 1`, che al 200 % in una riga stretta tagliava il numero.
 */
@Composable
private fun rememberAutoRetrySlot(style: androidx.compose.ui.text.TextStyle): Modifier {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val density = androidx.compose.ui.platform.LocalDensity.current
  return remember(style, density, measurer) {
    val widest = (1..AutoRetryPolicy.MAX_SEC).maxOf { measurer.measure(autoRetryLine(it), style, maxLines = 1).size.width }
    val tallest = HashMap<Int, Int>()
    Modifier.layout { measurable, constraints ->
      val width = widest.coerceIn(constraints.minWidth, constraints.maxWidth)
      val placeable = measurable.measure(constraints.copy(minWidth = width))
      val tall = if (widest <= constraints.maxWidth) placeable.height else tallest.getOrPut(constraints.maxWidth) {
        val wrap = androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth)
        (1..AutoRetryPolicy.MAX_SEC).maxOf { measurer.measure(autoRetryLine(it), style, constraints = wrap).size.height }
      }
      val height = maxOf(placeable.height, tall).coerceIn(constraints.minHeight, constraints.maxHeight)
      layout(placeable.width, height) { placeable.place(0, 0) }
    }
  }
}

/**
 * Correzioni dopo il collaudo sul Tab S9 (riga 5) · Sotto quale risposta sta il consiglio: quella dove e' gia' comparso
 * ([anchor]) finche' c'e', altrimenti la prima scelta di [modelTipMessageId]. Non passa mai a una risposta nuova.
 */
internal fun modelTipTarget(show: Boolean, anchor: Long?, messages: List<Message>, live: AssistantState?): Long? = when {
  !show -> null
  anchor != null -> anchor
  else -> modelTipMessageId(messages, live)
}

/** La riga del conto del riprovo da solo: «Riprovo fra 1 min 15 s». */
internal fun autoRetryLine(secondsLeft: Int): String = "Riprovo fra ${dev.pampa.pampai.core.assistant.chat.AriaFailures.waitWords(secondsLeft)}"

/** Cosa dice TalkBack del conto: il tempo che manca a parole intere, e che si puo' annullare. */
internal fun autoRetrySpoken(seconds: Int): String =
  "Riprovo da sola fra ${dev.pampa.pampai.core.assistant.chat.AriaFailures.spokenWait(seconds)}. Puoi annullare."

/** Il nome di «Annulla» per TalkBack: annulla il riprovo, non la domanda. */
internal const val AUTO_RETRY_CANCEL = "Annulla il riprovo"

/** Il tag della riga dei tasti di una risposta fallita. */
internal const val FAILURE_ACTIONS_TAG = "chat-failure-actions"

/** Il tag del conto del riprovo da solo. */
internal const val AUTO_RETRY_TAG = "chat-auto-retry"

/**
 * La risposta in corso quando la conversazione e' nuova e non c'e' ancora un messaggio su disco:
 * la domanda (dallo stato, finche' la riga non arriva) e sotto la riga di stato. Mostra anche il
 * testo di `Done`, `Failed` e `Cancelled`: fra la fine della risposta e il primo messaggio emesso
 * da Room passa un fotogramma, e in quel fotogramma il testo non deve sparire. E' la bolla viva
 * dell'engine, con le parole di Aria.
 */
@Composable
internal fun LiveBubble(
  live: AssistantState,
  pending: PendingConfirmation?,
  onResolve: (Long, Boolean) -> Unit,
  onChip: (AnswerChip) -> Unit = {},
  /** F12.pampai.6b1 (§ 2.4) · I passi della domanda in corso, come per le risposte salvate. */
  steps: List<AiStatusStep> = emptyList(),
  /** Giro 2 · La domanda in corso avra' il blocco «Ci ho lavorato» (`ChatUiState.liveStory`). */
  story: Boolean = true,
  /** Giro 2 · Quando la chat ha visto fallire la domanda (`ChatUiState.liveFailedAtMillis`). */
  failedAtMillis: Long? = null,
  /** F12.pampai.6b3 (E-8) · Conversazione corrente per rendere univoca `messageKey` della domanda viva. */
  conversationId: Long? = null,
  questionModifier: Modifier = Modifier,
) {
  // F12.pampai.6b1 (R-2, § 2.4): non piu' `FluidLiveBubble` (la domanda opaca a 18 dp per tutta la prima risposta, il testo
  // senza il taglio del `[[`, niente Perla ne' passi), ma gli stessi pezzi dei messaggi salvati. La chiave dell'item resta
  // "live", quindi il seguito e le chiavi della lista non cambiano.
  val reduced = dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion
  val context = androidx.compose.ui.platform.LocalContext.current
  val provider = live.providerOrNull()
  val text = responseText(null, live)
  val answeringNow = live is AssistantState.Answering
  val shown = remember(text, answeringNow) { AriaMarkdown.shown(text, answering = answeringNow) }
  val failed = live is AssistantState.Failed
  val failure = (live as? AssistantState.Failed)?.let { ariaFailureOf(null, null, it, provider, failedAtMillis) }
  val now = rememberWallMinute(failure?.takeIf { it.case == dev.pampa.pampai.core.assistant.chat.AriaFailureCase.LIMIT_DAY }?.retryAtMillis)
  Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
    live.questionOrNull()?.takeIf { it.isNotBlank() }?.let { question ->
      Box(questionModifier) { FluidUserBubble(
        text = question,
        actions = listOf(FluidMessageAction("Copia", Icons.Rounded.ContentCopy) { copy(context, question) }),
        strings = AriaQuestion.Strings,
        glass = AriaQuestion.Glass,
        markdown = true,
        collapse = AriaQuestion.Collapse,
        shape = AriaQuestion.Shape,
        colors = AriaQuestion.colors(),
        messageKey = AriaQuestion.liveKey(conversationId),
        onLinkClick = null,
        links = true,
        tail = AriaQuestion.Tail,
      ) }
    }
    FluidAssistantBubble(
      text = shown,
      contentKey = "live",
      arrival = AriaArrival,
      streaming = answeringNow && !reduced,
      settled = !live.isBusy,
      busy = live.isBusy,
      selectable = true,
      header = { AnswerHeader(rememberAnswerHeader(live, run = null, provider = provider, steps = steps, story = story)) },
      confirmation = pending.takeIf { live is AssistantState.AwaitingConfirmation },
      onConfirm = onResolve,
      outcome = answerOutcome(failed, failure?.let { AssistantTexts.failure(it, nowMillis = now) }, (live as? AssistantState.Failed)?.kind, live is AssistantState.Cancelled, live, stored = null),
      chips = (live as? AssistantState.Done)?.chips.orEmpty(),
      chipLabel = AssistantTexts::chipLabel,
      onChip = onChip,
      switchLine = answerSwitchLine(live.isBusy, failed, text, run = null, live = live),
      animateSize = !reduced,
      strings = AriaChatStrings,
      assistantStrings = AriaAssistantStrings,
      markdownOptions = fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT),
    )
  }
}

/**
 * F12.pampai.6b1 (§ 2.4) · Come finisce una risposta senza (o oltre) il suo testo, per le risposte salvate e per la chat
 * nuova: la tabella dei casi e' `fluidOutcomeLines` dell'engine. [stored] e' lo stato su disco (null per la chat nuova).
 */
internal fun answerOutcome(
  failed: Boolean,
  failureText: String?,
  failureKind: dev.antigravity.fluidengine.ai.orchestrator.FailureKind?,
  cancelled: Boolean,
  live: AssistantState?,
  stored: MessageStatus?,
): FluidBubbleOutcome = when {
  failed -> FluidBubbleOutcome.Failed(failureText ?: AssistantTexts.failure(failureKind ?: dev.antigravity.fluidengine.ai.orchestrator.FailureKind.UNKNOWN))
  cancelled -> FluidBubbleOutcome.Cancelled
  // Ancora niente testo: lo dice la riga di stato nell'intestazione.
  live != null -> FluidBubbleOutcome.None
  stored == MessageStatus.DONE -> FluidBubbleOutcome.Empty
  else -> FluidBubbleOutcome.Interrupted
}

/**
 * La riga sotto una risposta arrivata da un servizio diverso da quello di partenza. La riserva automatica e' accesa di
 * default: un servizio diverso da quello scelto che risponde senza dirlo e' un modello che cambia in silenzio. Dal `Done`
 * (i cambi li porta lo stato) prima ancora che arrivi la riga del run, poi da quella.
 */
internal fun answerSwitchLine(busy: Boolean, failed: Boolean, text: String, run: Run?, live: AssistantState?): String? {
  val switches = run?.switches?.takeIf { it.isNotEmpty() } ?: (live as? AssistantState.Done)?.switches.orEmpty()
  return if (!busy && !failed && text.isNotBlank()) AssistantTexts.switchLine(switches) else null
}

internal fun copy(context: android.content.Context, text: String) = fluidCopyToClipboard(context, text, label = "Aria", confirmation = "Copiato")


