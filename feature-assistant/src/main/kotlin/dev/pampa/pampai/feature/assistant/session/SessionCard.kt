package dev.pampa.pampai.feature.assistant.session

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.feature.assistant.chat.AnswerEvidence
import dev.pampa.pampai.feature.assistant.chat.ChatSteps
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoning
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.aiui.overlay.FluidConfirmationRow
import dev.pampa.pampai.feature.assistant.chat.AriaAssistantStrings
import coil.compose.AsyncImage
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.fluidToneColor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.feature.assistant.chat.AssistantTexts
import dev.pampa.pampai.feature.assistant.chat.OPEN_KEYS_LABEL
import dev.pampa.pampai.feature.assistant.chat.PersonalityNoticeCard
import dev.pampa.pampai.feature.assistant.chat.RETRY_LABEL
import dev.pampa.pampai.feature.assistant.chat.SettingNoticeCards
import dev.pampa.pampai.feature.assistant.chat.ariaFailureOf
import dev.pampa.pampai.feature.assistant.chat.visibleSettingNotices
import dev.pampa.pampai.feature.assistant.chat.ResponseBody
import dev.pampa.pampai.feature.assistant.chat.ResponseMemo
import dev.pampa.pampai.feature.assistant.chat.responseText
import dev.pampa.pampai.feature.assistant.theme.scrollSign
import kotlinx.coroutines.delay

/**
 * Uno scambio: la domanda e la risposta che le corrisponde, con la sua traccia.
 *
 * [key] e' l'identita' per il crossfade: cambia quando cambia la domanda, e solo allora. La
 * risposta che si forma dentro lo stesso scambio non deve far ripartire niente.
 */
internal class Exchange(
  val key: String,
  val question: String,
  val assistant: Message? = null,
  val run: Run? = null,
  /** 2.0.2 · La foto mandata con la domanda (lo schermo, un ritaglio): la sua miniatura sta accanto alle parole. */
  val photo: String? = null,
)

/**
 * Lo scambio da mostrare: l'ultima domanda dell'utente e la prima risposta che la segue.
 *
 * Si guarda il disco per primo, non lo stato vivo: durante un ascolto nuovo lo stato non porta
 * nessuna domanda, e cosi' resta a schermo la risposta di prima — come fa Siri, che non si svuota
 * appena la si richiama. Quando la domanda nuova arriva su disco (o, per una conversazione appena
 * nata, quando lo stato passa a `Working`) la chiave cambia e la card fa il crossfade.
 */
internal fun currentExchange(messages: List<Message>, runs: List<Run>, live: AssistantState?): Exchange? {
  val lastUser = messages.indexOfLast { it.role == MessageRole.USER }
  if (lastUser >= 0) {
    val user = messages[lastUser]
    val assistant = messages.drop(lastUser + 1).firstOrNull { it.role == MessageRole.ASSISTANT }
    return Exchange(
      key = "m${user.id}",
      question = user.text,
      assistant = assistant,
      run = assistant?.let { answer -> runs.firstOrNull { it.messageId == answer.id } },
      photo = user.attachments.firstOrNull { it.kind == AttachmentKind.IMAGE }?.path,
    )
  }
  // Niente su disco: la domanda esiste solo dentro lo stato (la riga la scrive il runtime poco dopo).
  return live?.question()?.let { Exchange(key = LiveKey, question = it) }
}

/** Quante domande vengono prima di quella in mostra: la pillola "N precedenti". */
internal fun earlierExchanges(messages: List<Message>): Int =
  (messages.count { it.role == MessageRole.USER } - 1).coerceAtLeast(0)

/**
 * Lo stato vivo che riguarda lo scambio in mostra. Un errore o una fermata senza domanda (l'ascolto non e' partito) non e' di
 * questa risposta: lo dice [SessionNotice], una volta sola.
 */
internal fun AssistantState.forCard(): AssistantState? =
  takeUnless { (it is AssistantState.Failed || it is AssistantState.Cancelled) && it.question() == null }

/** La risposta salvata in mostra e' gia' fallita per la stessa ragione di [live]: dirlo due volte non serve. */
internal fun Exchange?.alreadySays(live: AssistantState?): Boolean =
  live is AssistantState.Failed && live.question == null && this?.assistant?.failureKind == live.kind

/** La domanda che uno stato porta con se', se la porta (in ascolto e in trascrizione non c'e'). */
private fun AssistantState.question(): String? = when (this) {
  is AssistantState.Classifying -> question
  is AssistantState.Working -> question
  is AssistantState.WaitingRateLimit -> question
  is AssistantState.SwitchingProvider -> question
  is AssistantState.Answering -> question
  is AssistantState.AwaitingConfirmation -> question
  is AssistantState.Done -> question
  is AssistantState.Failed -> question
  is AssistantState.Cancelled -> question
  else -> null
}

/** La chiave dello scambio che esiste solo nello stato vivo. */
private const val LiveKey = "live"

/**
 * La chiave del crossfade, ferma quando lo scambio nato dallo stato arriva su disco.
 *
 * In una conversazione nuova la prima domanda compare con la chiave [LiveKey] e, un attimo dopo,
 * con quella del messaggio salvato: e' **lo stesso scambio**, e un crossfade fra due corpi
 * identici si vede come un calo di contrasto (e butta via lo scorrimento e la memoria della
 * risposta). Qui la chiave del disco viene adottata come alias di [LiveKey] finche' la domanda
 * e' quella; alla domanda successiva le chiavi tornano quelle vere.
 */
private class ExchangeKeys {
  private var liveQuestion: String? = null
  private var adopted: String? = null

  fun of(exchange: Exchange): String {
    val key = exchange.key
    return when {
      key == LiveKey -> {
        liveQuestion = exchange.question
        adopted = null
        LiveKey
      }
      key == adopted -> LiveKey
      adopted == null && liveQuestion != null && exchange.question == liveQuestion -> {
        adopted = key
        LiveKey
      }
      else -> {
        liveQuestion = null
        key
      }
    }
  }
}

/** Content-sized answer viewport. Its parent measures the fixed controls before this region. */
@Composable
internal fun SessionCard(
  exchange: Exchange,
  live: AssistantState?,
  pending: PendingConfirmation?,
  orb: Boolean,
  maxHeight: Dp,
  backdrop: GlassBackdropState,
  onResolve: (Long, Boolean) -> Unit,
  onChip: (AnswerChip) -> Unit,
  onExpand: () -> Unit,
  onUndoPersonality: (Long, String) -> Unit = { _, _ -> },
  onOpenPersonality: () -> Unit = {},
  /** F12.pampai.20b · Le card «Ho cambiato un'impostazione» nel pop-up sbloccato: Annulla, Chiudi, Cronologia. */
  settingActions: SessionSettingActions = SessionSettingActions(),
  /**
   * F12.pampai.7a · Il pacchetto di un'app collegata dal suo nome (`PampaiToolTrace.app`), per l'icona vera nei passi: solo
   * dalle app del ponte verificate (`SessionController.connectedApps`).
   */
  appPackage: (String) -> String? = { null },
  /** F12.pampai.7a · Telefono bloccato: sotto la risposta niente cartolina ne' app, solo le pagine web. */
  locked: Boolean = false,
  remedies: SessionRemedies = SessionRemedies(),
  /** 2.0.2 · Il posto che la domanda lascia in fondo alla sua riga: lì c'è «Apri», nell'angolo della scheda. */
  endRoom: Dp = 0.dp,
) {
  val keys = remember { ExchangeKeys() }
  val keyed = Exchange(keys.of(exchange), exchange.question, exchange.assistant, exchange.run, exchange.photo)
  val own = live?.forCard()
  // Sotto un errore i tasti stanno fermi in fondo e scorre tutto il resto, domanda compresa: in poco spazio contano loro.
  val remedy = remedyFor(keyed, own)
  Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
    if (remedy == null) ExchangeQuestion(keyed, Modifier.padding(horizontal = CardInset), endRoom)
    // The parent reserves the header and composer first; only the answer scrolls.
    Box(Modifier.weight(1f, fill = false)) {
      key(keyed.key) {
        ExchangeBody(keyed, own, pending, onResolve, onChip, onUndoPersonality, onOpenPersonality, settingActions, appPackage, locked, failed = remedy != null, endRoom)
      }
    }
    if (remedy != null) SessionFailureActions(remedy, remedies)
  }
}

@Composable
private fun ExchangeQuestion(exchange: Exchange, modifier: Modifier = Modifier, endRoom: Dp = 0.dp) {
  Row(modifier.fillMaxWidth().padding(top = 4.dp, end = endRoom).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    exchange.photo?.let { path ->
      AsyncImage(
        model = java.io.File(path),
        contentDescription = "Foto allegata",
        contentScale = ContentScale.Crop,
        modifier = Modifier.padding(end = 10.dp).size(width = 30.dp, height = 38.dp).clip(ContinuousCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
          // Una pagina bianca su una scheda bianca: senza un filo la miniatura non si vede.
          .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), ContinuousCornerShape(8.dp)),
      )
    }
    Text(exchange.question, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
      overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 6.dp))
  }
}

/**
 * Cosa sta sopra la risposta: la riga di stato mentre lavora, poi la traccia di cosa ha fatto.
 *
 * Un posto solo per le due, perche' arrivano insieme: a fine risposta la riga di stato sparisce
 * (`Done` non ne ha) e la traccia compare (la riga del run si scrive alla fine). Due blocchi
 * separati erano un salto doppio del testo sotto — su di una riga, giu' di un chip.
 */
private sealed interface Header {
  /** Quale posto occupa: il crossfade scatta fra posti diversi, non a ogni nuovo testo di stato. */
  val slot: Int

  data class Status(val text: String, val error: Boolean) : Header {
    override val slot = 0
  }

  data class Steps(val run: Run) : Header {
    override val slot = 1
  }

  data object None : Header {
    override val slot = 2
  }
}

/** Il testo di stato piu' recente di uno scambio, per tenerlo al suo posto finche' arriva la traccia. */
private class StatusMemo {
  var last: String? = null
}

/**
 * Il corpo di uno scambio: la riga di stato (o la traccia), la conferma, la risposta, i chip.
 *
 * La risposta passa da [ResponseBody] con [responseText], gli stessi della chat: a `Done` il testo
 * e' quello dello stato, non `message.text` — che per un fotogramma e' ancora il parziale salvato
 * fino a 300 ms prima, e a fine risposta le ultime parole sparivano e ricomparivano (o, in una
 * conversazione nuova senza messaggio su disco, spariva tutto). I blocchi dello streaming li
 * ricorda [ResponseBody]: non si rianalizzano a ogni ricomposizione.
 *
 * Il fondo ha venti dp d'aria: con meno l'ultima riga toccherebbe la curva della scheda.
 */
@Composable
private fun ExchangeBody(
  exchange: Exchange,
  live: AssistantState?,
  pending: PendingConfirmation?,
  onResolve: (Long, Boolean) -> Unit,
  onChip: (AnswerChip) -> Unit,
  onUndoPersonality: (Long, String) -> Unit,
  onOpenPersonality: () -> Unit,
  settingActions: SessionSettingActions,
  appPackage: (String) -> String?,
  locked: Boolean,
  /** Sotto ci sono i rimedi di un errore: la domanda sta qui dentro e scorre col testo. */
  failed: Boolean,
  endRoom: Dp,
) {
  val scheme = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val scroll = rememberScrollState()
  val answer = exchange.assistant
  val busy = live?.isBusy == true
  val text = responseText(answer, live)
  val memo = remember { ResponseMemo(freshStart = text.isBlank()) }
  val status = live?.let { state ->
    AssistantTexts.statusLine(state, exchange.run?.provider)
      ?.takeIf { state.isBusy || state is AssistantState.Failed }
  }

  // Fra `Done` e la riga del run che arriva da Room passano pochi fotogrammi: la riga di stato
  // resta li' (al massimo RunHoldMillis) invece di chiudersi e riaprirsi come traccia.
  val statusMemo = remember { StatusMemo() }
  if (status != null) statusMemo.last = status
  val awaitingRun = live is AssistantState.Done && exchange.run == null
  var holdOver by remember { mutableStateOf(false) }
  LaunchedEffect(awaitingRun) {
    if (!awaitingRun) return@LaunchedEffect
    delay(RunHoldMillis)
    holdOver = true
  }
  val header = when {
    status != null -> Header.Status(status, error = live is AssistantState.Failed)
    exchange.run != null -> Header.Steps(exchange.run)
    awaitingRun && !holdOver -> statusMemo.last?.let { Header.Status(it, error = false) } ?: Header.None
    else -> Header.None
  }

  FollowAnswer(scroll, following = busy)

  Column(
    Modifier
      .then(if (LocalFluidMotionPolicy.current.reducedMotion) Modifier else Modifier.animateContentSize(FluidMotion.snappy()))
      .scrollSign(scroll, outset = (-5).dp)
      .verticalScroll(scroll)
      .padding(horizontal = CardInset)
      .padding(bottom = if (failed) 6.dp else 20.dp),
  ) {
    if (failed) ExchangeQuestion(exchange, endRoom = endRoom)
    ExchangeHeader(header, appPackage)
    if (pending != null && live is AssistantState.AwaitingConfirmation) FluidConfirmationRow(pending, onConfirm = { onResolve(pending.id, it) }, strings = AriaAssistantStrings, modifier = Modifier.padding(top = 8.dp))
    // `live = false`: la crescita la anima gia' la colonna qui sopra; una seconda molla dentro la
    // prima farebbe inseguire alla card un'altezza che si muove, e la card resterebbe indietro.
    if (text.isNotBlank()) ResponseBody(text, streaming = live is AssistantState.Answering, live = false, memo = memo)
    // Come e' finita. Un errore lo dice gia' la riga sopra; «Fermata» sta sempre qui, prima e dopo che la risposta e' salvata.
    if (live is AssistantState.Cancelled) StoppedLine() else if (live !is AssistantState.Failed) when (answer?.status) {
      MessageStatus.FAILED -> Text(
        text = answer.failureKind?.let { AssistantTexts.failure(it, provider = exchange.run?.provider, limited = AssistantTexts.limited(exchange.run?.switches.orEmpty())) } ?: "Qualcosa è andato storto.",
        style = typography.bodyMedium,
        color = popupErrorInk(),
      )
      MessageStatus.CANCELLED -> StoppedLine()
      else -> Unit
    }
    // I chip arrivano con il messaggio finale: sfumano dentro invece di comparire di colpo. "Zitta"
    // non sta qui: e' il tasto tondo della barra, uno solo.
    // F12.pampai.7a · Come in chat, in forma compatta: la cartolina (piu' bassa) → le ricevute → le fonti.
    // Il registro prenota anche prima del sì. Dopo uno stop, invece, l'esito mancante va mostrato.
    val receipts = if (busy && answer != null && (answer.status == MessageStatus.PENDING || answer.status == MessageStatus.STREAMING)) {
      answer.receipts.filter { it.settled || (it.messageId != null && it.messageId != answer.id) }
    } else answer?.receipts.orEmpty()
    AnswerEvidence(receipts, exchange.run?.sources ?: AnswerSourceSet.EMPTY, compact = true, locked = locked)
    // F12.pampai.20a (B1, DC-9/10): nel pop-up sbloccato `aggiorna_personalita` mostra subito la card con Annulla e fonte.
    val personalityNotices = answer?.memoryNotices.orEmpty().filter { it.isPersonality }
    if (answer != null && personalityNotices.isNotEmpty()) {
      Spacer(Modifier.height(10.dp))
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        personalityNotices.forEach { card ->
          PersonalityNoticeCard(
            notice = card,
            onUndo = { onUndoPersonality(answer.id, card.id) },
            onOpen = onOpenPersonality,
          )
        }
      }
    }
    // F12.pampai.20b · Come in chat: una card per cambio di impostazione (al piu' 3), con Annulla e la fonte se c'e'.
    if (answer != null && visibleSettingNotices(answer.memoryNotices).isNotEmpty()) {
      Spacer(Modifier.height(10.dp))
      SettingNoticeCards(
        notices = answer.memoryNotices,
        onUndo = { noticeId -> settingActions.onUndo(answer.id, noticeId) },
        onOpenHistory = settingActions.onOpenHistory,
        onDismiss = { noticeId -> settingActions.onDismiss(answer.id, noticeId) },
      )
    }
    val chips = answer?.chips.orEmpty()
    // F12.pampai.8a · Col movimento ridotto i chip compaiono e spariscono di colpo.
    val reducedChips = LocalFluidMotionPolicy.current.reducedMotion
    AnimatedVisibility(
      visible = chips.isNotEmpty(),
      enter = if (reducedChips) EnterTransition.None else fadeIn(FluidMotion.fadeIn()),
      exit = if (reducedChips) ExitTransition.None else fadeOut(FluidMotion.fadeOut()),
    ) {
      Column {
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          chips.forEach { chip -> FluidChip(label = AssistantTexts.chipLabel(chip), selected = false, onClick = { onChip(chip) }) }
        }
      }
    }
  }
}

/**
 * Il posto sopra la risposta. Il passaggio fra stato e traccia e' un crossfade con la misura
 * animata: il testo sotto scivola di quanto il chip e' piu' alto della riga, non ci salta.
 */
@Composable
private fun ExchangeHeader(header: Header, appPackage: (String) -> String?) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val scheme = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  AnimatedContent(
    targetState = header,
    contentKey = { it.slot },
    transitionSpec = {
      if (reducedMotion) {
        EnterTransition.None togetherWith ExitTransition.None
      } else {
        fadeIn(FluidMotion.crossFade()) togetherWith fadeOut(FluidMotion.crossFade()) using
          SizeTransform(clip = false) { _, _ -> FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy) }
      }
    },
    label = "exchangeHeader",
  ) { shown ->
    when (shown) {
      is Header.Status -> Text(
        text = shown.text,
        style = typography.bodyMedium,
        color = when {
          shown.error -> popupErrorInk()
          else -> scheme.primary
        },
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
      )
      // F12.pampai.7a · La stessa riga pulita della chat (icona dell'app, niente router/modelli/ms/argomenti): `RunSteps`
      // resta solo per il foglio «Dettagli».
      is Header.Steps -> SessionSteps(shown.run, appPackage)
      Header.None -> Unit
    }
  }
}

/** F12.pampai.7a · I passi di una risposta finita nel pop-up: `FluidAssistantReasoning` coi passi di [ChatSteps.fromRun]. */
@Composable
private fun SessionSteps(run: Run, appPackage: (String) -> String?) {
  val steps = remember(run, appPackage) { ChatSteps.fromRun(run, appPackage) }
  FluidAssistantReasoning(
    steps = steps,
    working = false,
    workMillis = run.durationMillis,
    modifier = Modifier.padding(bottom = 6.dp).testTag(SESSION_STEPS_TAG),
  )
}

internal const val SESSION_STEPS_TAG = "session-steps"

/**
 * Il corpo che segue la risposta mentre si forma: ogni [FollowIntervalMillis] torna in fondo, ma
 * solo se ci si era. Chi e' risalito a rileggere resta dov'e' e si riaggancia quando torna lui in
 * fondo — la stessa regola della lista della chat, con lo scroll di una colonna invece che di una
 * `LazyColumn`.
 */
@Composable
private fun FollowAnswer(scroll: ScrollState, following: Boolean) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  LaunchedEffect(scroll, following, reducedMotion) {
    if (!following) return@LaunchedEffect
    var follow = true
    var last = scroll.value
    while (true) {
      delay(FollowIntervalMillis)
      if (scroll.value < last - FollowSlackPx) follow = false
      if (scroll.value >= scroll.maxValue - FollowSlackPx) follow = true
      if (follow && scroll.value < scroll.maxValue) {
        if (reducedMotion) scroll.scrollTo(scroll.maxValue) else scroll.animateScrollTo(scroll.maxValue, FluidMotion.snappy())
      }
      last = scroll.value
    }
  }
}

/** Il margine del testo dentro la scheda: fuori dalla curva dei suoi angoli. */
private val CardInset = 18.dp

/** Ogni quanto si torna in fondo, e quanti pixel di gioco prima di dire "l'utente e' risalito". */
private const val FollowIntervalMillis = 120L
private const val FollowSlackPx = 24

/** Quanto la riga di stato aspetta la traccia dopo `Done`, prima di chiudersi da sola. */
private const val RunHoldMillis = 400L

/** I rimedi sotto un errore del pop-up, gli stessi della chat: la domanda di nuovo, e la pagina delle chiavi. */
@androidx.compose.runtime.Immutable
internal class SessionRemedies(val onRetry: () -> Unit = {}, val onOpenKeys: () -> Unit = {})

/** Quali tasti stanno sotto una risposta fallita. */
private class Remedy(val retry: Boolean, val keys: Boolean)

/**
 * «Apri le chiavi» quando il rimedio e' una chiave ([AriaFailure.offersKeys]); «Riprova» negli altri casi: senza una chiave
 * buona la stessa domanda fallirebbe ancora. Null se la risposta non e' fallita, o non c'e' niente da fare.
 */
private fun remedyFor(exchange: Exchange, live: AssistantState?): Remedy? {
  if (live?.isBusy == true) return null
  val failure = ariaFailureOf(exchange.assistant, exchange.run, live, exchange.run?.provider) ?: return null
  return Remedy(retry = retriesFromPopup(failure, exchange, live), keys = failure.offersKeys).takeIf { it.retry || it.keys }
}

@Composable
private fun SessionFailureActions(remedy: Remedy, remedies: SessionRemedies) {
  FlowRow(
    modifier = Modifier.fillMaxWidth().padding(horizontal = CardInset).padding(bottom = 12.dp).testTag(SESSION_REMEDIES_TAG),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (remedy.retry) FluidPillAction(Icons.Rounded.Refresh, RETRY_LABEL, onClick = remedies.onRetry)
    if (remedy.keys) FluidPillAction(Icons.Rounded.Key, OPEN_KEYS_LABEL, onClick = remedies.onOpenKeys)
  }
}

/** Un ascolto fallito non ha una domanda da ripetere: si riprova dal microfono. */
internal fun retriesFromPopup(failure: AriaFailure, exchange: Exchange, live: AssistantState?): Boolean = when {
  failure.kind == FailureKind.NO_KEYS || failure.case == AriaFailureCase.KEY_REFUSED -> false
  live is AssistantState.Failed -> live.question != null
  else -> exchange.assistant?.status == MessageStatus.FAILED
}

internal const val SESSION_REMEDIES_TAG = "session-remedies"

/** Il rosso degli errori dell'engine, un filo piu' marcato: sul fondo lilla del pop-up chiaro da solo resta appena sotto 4,5:1. */
@Composable
private fun popupErrorInk(): Color = lerp(fluidToneColor(FluidTone.Danger).onContainer, MaterialTheme.colorScheme.onSurface, 0.1f)

@Composable
private fun StoppedLine() = Text(
  AriaAssistantStrings.stopped,
  style = MaterialTheme.typography.bodyMedium,
  color = MaterialTheme.colorScheme.onSurface.copy(alpha = STOPPED_INK),
  modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

/** L'inchiostro di «Fermata»: il grigio e l'accento del tema, sul fondo lilla del pop-up chiaro, scendono sotto 4,5:1. */
private const val STOPPED_INK = 0.85f

/** F12.pampai.20b · I tasti delle card dei cambi di impostazione nel pop-up: (messaggio, card) per Annulla e Chiudi. */
@androidx.compose.runtime.Immutable
internal class SessionSettingActions(
  val onUndo: (Long, String) -> Unit = { _, _ -> },
  val onDismiss: (Long, String) -> Unit = { _, _ -> },
  val onOpenHistory: () -> Unit = {},
)
