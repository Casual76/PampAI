package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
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
import dev.antigravity.fluidengine.aiui.chat.fluidCopyToClipboard
import dev.antigravity.fluidengine.aiui.chat.fluidShareText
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
import dev.pampa.pampai.core.assistant.chat.Greetings
import dev.pampa.pampai.core.assistant.db.Attachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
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
  onSuggestion: (String) -> Unit = {},
) {
  val greeting = remember(hour) { Greetings.greeting(hour = hour, pick = Random.nextLong()) }
  val suggestions = remember(hour) { Greetings.suggestions(Greetings.band(hour)) }
  Box(Modifier.fillMaxWidth().testTag(EMPTY_GREETING_TAG), contentAlignment = Alignment.Center) {
    Spacer(Modifier.fillParentMaxHeight())
    Column(Modifier.padding(bottom = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
        // F6b1, giro 2, punto 10 (N-10, cattura 121): la capsula Compact e' alta 40 dp e al 200 % la riga di testo e' alta
        // quanto lei, cosi' le lettere toccavano il bordo. L'altezza minima segue la riga: una riga piu' 10 dp sopra e sotto.
        val line = MaterialTheme.typography.bodyMedium.lineHeight
        val chipHeight = if (line.isSp) with(LocalDensity.current) { line.toDp() } + 20.dp else 40.dp
        suggestions.forEach { suggestion ->
          FluidGlassButton(
            text = suggestion,
            onClick = { onSuggestion(suggestion) },
            modifier = Modifier.heightIn(min = chipHeight).testTag(SUGGESTION_TAG),
            size = FluidGlassSize.Compact,
            grip = FluidPressGrip.YieldsToScroll,
          )
        }
      }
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
  onOpenAttachment: (Attachment) -> Unit = {},
  showEdit: Boolean = true,
  /** Falso mentre Aria lavora su questa conversazione: frecce e modifica aspettano. */
  versionsEnabled: Boolean = true,
  onVersion: (Long) -> Unit = {},
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  AriaUserBubble(
    text = message.text,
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
      androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        message.version?.let { version -> VersionSwitcher(version, enabled = versionsEnabled, onSelect = onVersion) }
        if (showEdit) FluidSmallAction(FluidIcons.Edit, "Modifica e rinvia", onEdit, modifier = Modifier.testTag(EDIT_QUESTION_TAG))
      }
    }),
  )
}

/** Il tag della matita «Modifica e rinvia» sotto l'ultima domanda. */
internal const val EDIT_QUESTION_TAG = "chat-edit-question"

/** Il tag del saluto della chat vuota (D4: la sua riga e' alta almeno quanto la lista). */
internal const val EMPTY_GREETING_TAG = "chat-empty-greeting"

/** Un suggerimento della chat vuota. */
internal const val SUGGESTION_TAG = "chat-suggestion"

/**
 * Una domanda scritta mentre Aria lavorava, che aspetta il suo turno: la bolla della domanda, piu'
 * tenue, con sotto "In coda" e la X che la riporta nel campo. Parte da sola quando Aria finisce.
 */
@Composable
internal fun QueuedBubble(question: QueuedQuestion, onCancel: () -> Unit) {
  FluidQueuedBubble(text = question.text, onCancel = onCancel, attachmentCount = question.attachments.size, strings = AriaChatStrings)
}

/**
 * Cosa si puo' fare con una risposta: callback e stato della conversazione, in un oggetto solo.
 * Prima erano dieci parametri, e ogni azione nuova rompeva ogni chiamata (anche negli screenshot).
 *
 * @param regenerateWith i servizi con una chiave verificata, per "Rigenera con…": con meno di due
 *   il tasto rigenera e basta.
 * @param locked Aria sta lavorando, qui o altrove: "rigenera" aspetta, perche' partirebbe fermando
 *   il lavoro in corso (anche quello dell'overlay).
 * @param versionsLocked Aria sta lavorando su questa conversazione: le frecce aspettano, perche' la
 *   domanda in corso si attacca al ramo di adesso.
 */
@Stable
internal class AnswerActions(
  val onResolve: (Long, Boolean) -> Unit = { _, _ -> },
  val onChip: (AnswerChip) -> Unit = {},
  val onRegenerate: (Message) -> Unit = {},
  val onRegenerateWith: (Message, ProviderId) -> Unit = { _, _ -> },
  val onCopy: (Message) -> Unit = {},
  val onShare: (Message) -> Unit = {},
  val onVersion: (Long) -> Unit = {},
  val onDetails: (FluidFailureReport) -> Unit = {},
  val onUndoMemory: (Long, String) -> Unit = { _, _ -> },
  val onAnswerMemory: (Long, String, Boolean) -> Unit = { _, _, _ -> },
  val onOpenMemory: () -> Unit = {},
  val regenerateWith: List<ProviderId> = emptyList(),
  val locked: Boolean = false,
  val versionsLocked: Boolean = locked,
  /** F12.pampai.6b1 (C3) · «Apri le chiavi» sotto un limite del giorno o una chiave rifiutata. */
  val onOpenKeys: () -> Unit = {},
  /** Il servizio da proporre con «Usa ‹servizio›» per un fallimento e i servizi gia' provati ([alternativeProvider]). */
  val alternativeFor: (AriaFailure?, List<ProviderId>) -> ProviderId? = { _, _ -> null },
  /** «Annulla» sotto il conto del riprovo da solo. */
  val onCancelAutoRetry: () -> Unit = {},
  /** F12.pampai.6b1 (§ 4.2) · I passi di una risposta salvata, dal suo run ([ChatSteps.fromRun]). */
  val runSteps: (Run) -> List<AiStatusStep> = { run -> ChatSteps.fromRun(run) { null } },
)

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
  // Solo il testo concluso può nascondere le azioni. Errori, consenso e varianti restano raggiungibili.
  val expandable = settled && !failed && !cancelled && text.isNotBlank() && message.version == null
  val expanded = expandedAnswer ?: remember(message.id) { mutableStateOf<Long?>(null) }
  val actionsOpen = expanded.value == message.id
  // Il tocco non comprime il testo. Anche la tastiera fisica e TalkBack possono aprire la riga.
  val actionToggle = if (!expandable) Modifier else Modifier.clickable(
    interactionSource = null, indication = null,
    onClickLabel = if (actionsOpen) "Nascondi azioni" else "Mostra azioni",
  ) { expanded.value = if (actionsOpen) null else message.id }
  FluidAssistantBubble(
    text = shown,
    modifier = modifier.then(actionToggle).semantics { customActions = versionAccessibilityActions(message.version, !actions.versionsLocked, actions.onVersion) },
    streaming = live is AssistantState.Answering && !dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion,
    settled = settled,
    // Una per messaggio: una versione vecchia ritrovata con le frecce e' gia' letta, non si rivela.
    contentKey = message.id,
    arrival = AriaArrival,
    header = { AnswerHeader(header) },
    confirmation = pending.takeIf { live is AssistantState.AwaitingConfirmation },
    onConfirm = actions.onResolve,
    outcome = outcome,
    busy = busy,
    chips = message.chips,
    chipLabel = AssistantTexts::chipLabel,
    onChip = actions.onChip,
    switchLine = switchLine,
    actions = {
      // Lo slot dell'engine e' una riga: le card, i tasti dell'errore e la riga delle azioni stanno uno sotto l'altro
      // (F12.pampai.6b1: in una riga il primo pezzo a tutta larghezza lasciava zero spazio agli altri).
      Column(Modifier.fillMaxWidth()) {
      ToolResultCards(message.receipts)
      MemoryNoticeCards(
        messageId = message.id,
        notices = message.memoryNotices,
        onUndo = { noticeId -> actions.onUndoMemory(message.id, noticeId) },
        onAnswer = { noticeId, accept -> actions.onAnswerMemory(message.id, noticeId, accept) },
        onOpen = actions.onOpenMemory,
      )
      tip?.invoke()
      if (failed) {
        FailureActionRow(
          failure = failure,
          alternative = actions.alternativeFor(failure, tried),
          autoRetry = autoRetry,
          enabled = !actions.locked,
          onUse = { provider -> actions.onRegenerateWith(message, provider) },
          onKeys = actions.onOpenKeys,
          onCancel = actions.onCancelAutoRetry,
        )
      }
      // Solo l'altezza della riga si muove. Un'azione richiusa non resta toccabile durante l'uscita.
      val reduced = LocalFluidMotionPolicy.current.reducedMotion
      Box(if (expandable && !reduced) Modifier.fillMaxWidth().animateContentSize(
        FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy),
      ) else Modifier) {
        if (!expandable || actionsOpen) AnswerActionRow(
          message = message,
          run = run,
          text = text,
          failed = failed,
          retry = failed || cancelled || text.isBlank(),
          onDetails = { actions.onDetails(failureReportOf(message, run, live)) },
          actions = actions,
        )
      }
      }
    },
    animateSize = live != null && !dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current.reducedMotion,
    strings = AriaChatStrings,
    assistantStrings = AriaAssistantStrings,
  )
}

/**
 * La riga sotto una risposta finita.
 *
 * Nell'ordine: le versioni (se ce n'e' piu' d'una), Copia e Condividi (se c'e' del testo), poi
 * "Rigenera" su ogni risposta — non solo sull'ultima: rigenerarne una vecchia fa una versione
 * nuova in quel punto, e le altre restano — e la telemetria. Una risposta fallita, fermata o vuota
 * al posto di "Rigenera" ha "Riprova", in parole e non solo in icona, e se e' fallita "Dettagli".
 * Un comando rapido (o il kill switch) non si rigenera: rifarlo con il modello sarebbe un secondo
 * timer.
 */
@Composable
internal fun MemoryNoticeCards(
  messageId: Long,
  notices: List<PersistedMemoryNotice>,
  onUndo: (String) -> Unit,
  onAnswer: (String, Boolean) -> Unit,
  onOpen: () -> Unit,
) {
  if (notices.isEmpty()) return
  val strings = FluidMemoryStrings.of(fluidLanguage())
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    notices.forEach { item ->
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FluidMemoryNoticeCard(
          notice = item.toNotice(),
          onUndo = { onUndo(item.id) },
          strings = strings,
          onOpen = onOpen,
          onAnswer = { accept -> onAnswer(item.id, accept) },
        )
        item.statusNote?.takeIf { it.isNotBlank() }?.let { note ->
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

@Composable
private fun AnswerActionRow(
  message: Message,
  run: Run?,
  text: String,
  failed: Boolean,
  retry: Boolean,
  onDetails: () -> Unit,
  actions: AnswerActions,
) {
  FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
  val local = run?.outcome == LOCAL_OUTCOME || run?.outcome == STOPPED_OUTCOME
  val hasText = text.isNotBlank()
  message.version?.let { version -> VersionSwitcher(version, enabled = !actions.versionsLocked, onSelect = actions.onVersion) }
  // Una risposta fallita con qualcosa di scritto tiene Copia; Condividi resta a quelle riuscite,
  // cosi' con le frecce, "Riprova" e "Dettagli" la riga ci sta ancora su un telefono stretto.
  if (hasText && !(retry && message.version != null)) FluidSmallAction(Icons.Rounded.ContentCopy, "Copia", { actions.onCopy(message) })
  if (hasText && !retry) FluidSmallAction(Icons.Rounded.Share, "Condividi", { actions.onShare(message) })
  when {
    retry -> RegenerateAction("Riprova", actions.regenerateWith, !actions.locked, pill = true, onRegenerate = { actions.onRegenerate(message) }, onRegenerateWith = { actions.onRegenerateWith(message, it) })
    !local -> RegenerateAction("Rigenera", actions.regenerateWith, !actions.locked, pill = false, onRegenerate = { actions.onRegenerate(message) }, onRegenerateWith = { actions.onRegenerateWith(message, it) })
  }
  if (failed) {
    Spacer(Modifier.width(4.dp))
    FluidPillAction(Icons.Rounded.Info, "Dettagli", onClick = onDetails)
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
) {
  val keys = failure?.offersKeys == true
  if (autoRetry == null && alternative == null && !keys) return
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
  Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
    live.questionOrNull()?.takeIf { it.isNotBlank() }?.let { question ->
      AriaUserBubble(
        text = question,
        actions = listOf(FluidMessageAction("Copia", Icons.Rounded.ContentCopy) { copy(context, question) }),
      )
    }
    FluidAssistantBubble(
      text = shown,
      contentKey = "live",
      arrival = AriaArrival,
      streaming = answeringNow && !reduced,
      settled = !live.isBusy,
      busy = live.isBusy,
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

/**
 * Rigenera (o Riprova), e "…con…": con piu' di un servizio pronto il tocco apre un menu con lo
 * stesso servizio e gli altri. Una risposta sbagliata di un modello e' spesso giusta per un altro,
 * e prima per provarlo bisognava cambiare l'ordine nelle impostazioni.
 *
 * @param pill con la parola accanto ("Riprova"), per le risposte fallite; altrimenti solo l'icona.
 */
@Composable
private fun RegenerateAction(
  label: String,
  providers: List<ProviderId>,
  enabled: Boolean,
  pill: Boolean,
  onRegenerate: () -> Unit,
  onRegenerateWith: (ProviderId) -> Unit,
) {
  val several = providers.size >= 2
  val menu = rememberFluidContextMenu(actions = {
    listOf(FluidContextAction(label, Icons.Rounded.Refresh, onClick = onRegenerate)) +
      providers.map { provider -> FluidContextAction("$label con ${provider.label}", Icons.Rounded.SwapHoriz) { onRegenerateWith(provider) } }
  })
  val onClick = if (several) ({ menu.open(); Unit }) else onRegenerate
  val anchor = if (several) Modifier.fluidContextMenuAnchor(menu) else Modifier
  val description = if (several) "$label, anche con un altro servizio" else label
  if (pill) {
    FluidPillAction(Icons.Rounded.Refresh, label, onClick = onClick, modifier = anchor, enabled = enabled)
  } else {
    FluidSmallAction(Icons.Rounded.Refresh, description, onClick = onClick, modifier = anchor, enabled = enabled)
  }
}

internal fun copy(context: android.content.Context, text: String) = fluidCopyToClipboard(context, text, label = "Aria", confirmation = "Copiato")

/** Condivide la risposta come testo semplice: gli asterischi e i cancelletti del Markdown in un messaggio sono rumore. */
internal fun share(context: android.content.Context, text: String) = fluidShareText(context, text, chooserTitle = "Condividi la risposta")
