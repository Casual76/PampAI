package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandMore
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Stop
import dev.antigravity.fluidengine.ui.fluid.icons.VolumeUp
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.STOPPED_OUTCOME

/**
 * Cosa si puo' fare con una risposta: callback e stato della conversazione, in un oggetto solo.
 * Prima erano dieci parametri, e ogni azione nuova rompeva ogni chiamata (anche negli screenshot).
 *
 * @param regenerateWith i servizi con una chiave verificata, per «Chiedi a…» ([askOthers]).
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
  /** «Tutta la chat», dopo la domanda di «Condividi» ([ShareChoiceSheet]). */
  val onShare: (Message) -> Unit = {},
  val onVersion: (Long) -> Unit = {},
  val onDetails: (FluidFailureReport) -> Unit = {},
  val onUndoMemory: (Long, String) -> Unit = { _, _ -> },
  val onAnswerMemory: (Long, String, Boolean) -> Unit = { _, _, _ -> },
  val onOpenMemory: () -> Unit = {},
  /** F12.pampai.20a · «Annulla» sulla card «Ho cambiato la mia personalità» (messaggio, card). */
  val onUndoPersonality: (Long, String) -> Unit = { _, _ -> },
  /** F12.pampai.20a · «Personalità» sulla card: apre «La personalità di Aria». */
  val onOpenPersonality: () -> Unit = {},
  /** F12.pampai.20b · «Annulla» sulla card «Ho cambiato un'impostazione» (messaggio, card). */
  val onUndoSetting: (Long, String) -> Unit = { _, _ -> },
  /** F12.pampai.20b · «Chiudi» sulla card persistente di un cambio (messaggio, card). */
  val onDismissSetting: (Long, String) -> Unit = { _, _ -> },
  /** F12.pampai.20b · «Cronologia» sulla card: apre «Cosa ho cambiato». */
  val onOpenSettingChanges: () -> Unit = {},
  val regenerateWith: List<ProviderId> = emptyList(),
  val locked: Boolean = false,
  val versionsLocked: Boolean = locked,
  /** F12.pampai.6b1 (C3) · «Apri le chiavi» sotto un limite del giorno o una chiave rifiutata. */
  val onOpenKeys: () -> Unit = {},
  /** «Scegli il modello» sotto una risposta fallita perche' il modello non c'e' piu'. */
  val onOpenModels: () -> Unit = {},
  /** Il servizio da proporre con «Usa ‹servizio›» per un fallimento e i servizi gia' provati ([alternativeProvider]). */
  val alternativeFor: (AriaFailure?, List<ProviderId>) -> ProviderId? = { _, _ -> null },
  /** «Annulla» sotto il conto del riprovo da solo. */
  val onCancelAutoRetry: () -> Unit = {},
  /** F12.pampai.6b1 (§ 4.2) · I passi di una risposta salvata, dal suo run ([ChatSteps.fromRun]). */
  val runSteps: (Run) -> List<AiStatusStep> = { run -> ChatSteps.fromRun(run) { null } },
  /** F12.pampai.6b2 (§ 2.2) · «Copia come testo semplice». */
  val onCopyPlain: (Message) -> Unit = {},
  /** F12.pampai.6b2 (§ 1.2) · La chat ha almeno una risposta finita: «Condividi» c'e'. */
  val canShare: Boolean = true,
  /** F12.pampai.6b2 (§ 2.4) · Il file della chat si sta preparando: «Condividi» e' spento. */
  val sharing: Boolean = false,
  /** F12.pampai.6b2 (§ 4) · La risposta che si sta leggendo ad alta voce (`ChatViewModel.reading`), o null. */
  val reading: Long? = null,
  /** «Leggi ad alta voce». */
  val onRead: (Message) -> Unit = {},
  /** «Ferma la lettura». */
  val onStopReading: () -> Unit = {},
  /** F12.pampai.6b2 (§ 5) · Una variante di «Rigenera ▾»: «Più breve», «Più dettagliata», «Più semplice», «Più formale». */
  val onRewrite: (Message, dev.pampa.pampai.core.assistant.runtime.AnswerRewrite) -> Unit = { _, _ -> },
  /** F12.pampai.6b2-bis (§ 6) · «Nuova chat da qui»: una chat nuova col ramo mostrato fino a questa risposta. */
  val onNewChatFromHere: (Message) -> Unit = {},
  /** F12.pampai.6b2-bis (§ 6.7) · Una copia e' in corso (`ChatViewModel.copying`): la voce «Nuova chat da qui» e' spenta. */
  val copying: Boolean = false,
  /** F12.pampai.6b3 (tappa 8, § 3.6, P-46) · Tocco su un suggerimento di seguito sotto l'ultima risposta. */
  val onFollowUp: (String) -> Unit = {},
)

/**
 * F12.pampai.6b2 (§ 1.5, G4 della `.6a`) · L'alfa di `onSurface` per le icone sotto la risposta: la piu' bassa che tiene il
 * colore dichiarato ad almeno [target] sul fondale della chat, mai sotto [floor]. [target] e' 7:1 e non il 4,5:1 del
 * criterio [O]: il tratto delle icone e' sottile, e l'antialiasing ne schiarisce i pixel; con 7:1 sul colore dichiarato il
 * pixel piu' scuro del tratto resta sopra il 4,5:1 (si misura nel collaudo, § 10.2 passo A1 e § 10.3 passo B5).
 */
internal fun answerActionAlpha(onSurface: Color, background: Color, target: Double = 7.0, floor: Float = 0.72f): Float {
  var alpha = floor
  while (alpha < 1f && contrastRatio(onSurface.copy(alpha = alpha).compositeOver(background), background) < target) alpha += 0.02f
  return alpha.coerceAtMost(1f)
}

/** Il rapporto di contrasto WCAG fra due colori opachi. */
internal fun contrastRatio(a: Color, b: Color): Double {
  val la = a.luminance().toDouble()
  val lb = b.luminance().toDouble()
  return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/** Il fondale della chat (`ChatRoute`, la sorgente del vetro): quello contro cui si misura il contrasto delle icone. */
@Composable
internal fun chatBackground(): Color = MaterialTheme.colorScheme.surfaceContainerLowest

/** Il colore delle icone sotto la risposta: `onSurface` con l'alfa di [answerActionAlpha]; spento, 0,38 come l'engine. */
@Composable
internal fun answerActionTint(enabled: Boolean): Color {
  val onSurface = MaterialTheme.colorScheme.onSurface
  return if (enabled) onSurface.copy(alpha = answerActionAlpha(onSurface, chatBackground())) else onSurface.copy(alpha = 0.38f)
}

/**
 * F12.pampai.6b2 (§ 1.5) · Un tasto sotto la risposta: bersaglio di 48 dp come `FluidSmallAction` dell'engine, ma l'icona
 * di 20 dp (non 18) e il colore di [answerActionTint] (non `onSurfaceVariant`, circa 3:1 sul fondale della chat). La nota per
 * l'engine: `FluidSmallAction` senza colore ne' misura (ACT:43–63).
 */
@Composable
internal fun AnswerAction(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  description: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  trailing: (@Composable () -> Unit)? = null,
) {
  val tint = answerActionTint(enabled)
  Box(
    modifier = modifier
      .size(48.dp)
      .holdsTapWhenOff(!enabled)
      .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button, haptic = null)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp).semantics { answerActionTintKey = tint })
    trailing?.invoke()
  }
}

/**
 * F12.pampai.6b2, giro 1 di correzioni (rilievo 2 della verifica dell'interfaccia) · Un tasto **spento** prende comunque il
 * tocco, che non arriva alla bolla (chiuderebbe la riga): «Rigenera» mentre Aria lavora, «Condividi» mentre il file si
 * prepara, le frecce delle versioni ferme. Il § 1.1 vuole che un tocco su un tasto faccia solo la sua azione, e uno spento
 * nessuna. Si consuma solo il rilascio: lo scorrimento che parte da un tasto spento resta della pagina, e la pressione lunga
 * resta della bolla.
 *
 * Con Compose 1.11.4, sotto Robolectric, il tocco sul `clickable` spento di `fluidPressable` non arriva comunque alla bolla:
 * la mutazione che toglie questo modificatore lascia verde `offButtonKeepsTheRow`. Il rilievo partiva dall'idea contraria
 * (non provata); questo modificatore tiene la regola anche se il `clickable` cambia, e il collaudo A1 la guarda sul Tab.
 */
internal fun Modifier.holdsTapWhenOff(off: Boolean): Modifier = if (!off) this else pointerInput(Unit) {
  awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    waitForUpOrCancellation()?.consume()
  }
}

/** Il colore dell'icona di un [AnswerAction], per le prove del contrasto. */
internal val AnswerActionTint = androidx.compose.ui.semantics.SemanticsPropertyKey<Color>("AnswerActionTint")
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.answerActionTintKey by AnswerActionTint

/**
 * F12.pampai.6b2 (§ 1.2) · **Rigenera ▾**: l'icona e una freccina accanto, e il tocco apre il menu delle varianti
 * ([regenerateMenu]). Non `FluidSplitButton`: e' una capsula di vetro da barra, troppo pesante sotto una risposta.
 */
@Composable
internal fun RegenerateMenuButton(actions: () -> List<FluidContextAction>, enabled: Boolean) {
  val menu = rememberFluidContextMenu(actions = actions)
  AnswerAction(
    icon = Icons.Rounded.Refresh,
    description = REGENERATE_LABEL,
    onClick = { menu.open() },
    enabled = enabled,
    modifier = Modifier.fluidContextMenuAnchor(menu).testTag(REGENERATE_TAG),
    trailing = {
      Icon(
        FluidIcons.ExpandMore, contentDescription = null, tint = answerActionTint(enabled),
        modifier = Modifier.size(12.dp).offset(x = 12.dp, y = 8.dp),
      )
    },
  )
}

/** F12.pampai.6b2 (§ 1.3) · **⋯**: apre il menu delle azioni secondarie ([answerMenu]). */
@Composable
internal fun MoreActionsButton(actions: () -> List<FluidContextAction>) {
  val menu = rememberFluidContextMenu(actions = actions)
  AnswerAction(FluidIcons.MoreHoriz, MORE_LABEL, onClick = { menu.open() }, modifier = Modifier.fluidContextMenuAnchor(menu).testTag(MORE_TAG))
}

/**
 * F12.pampai.6b2 (§ 5.1) · Le voci di **Rigenera ▾**: «Di nuovo» e, con due o piu' servizi pronti, una sezione «Chiedi a
 * ‹servizio›» per ogni altro servizio ([askOthers]); con piu' di tre, una voce sola con i servizi come sottomenu.
 */
internal fun regenerateMenu(
  message: Message,
  answering: ProviderId?,
  actions: AnswerActions,
  /** § 5.4 · Una risposta della ricerca nelle fonti: la domanda ripartirebbe dalla ricerca, che non legge il contesto in coda. */
  research: Boolean = false,
): List<FluidContextAction> {
  val again = FluidContextAction("Di nuovo", Icons.Rounded.Refresh) { actions.onRegenerate(message) }
  val variants = if (research) emptyList() else dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.entries.map { rewrite ->
    FluidContextAction(rewrite.label) { actions.onRewrite(message, rewrite) }
  }
  return listOf(again) + variants + askOthersMenu(message, answering, actions)
}

/** La sezione «Chiedi a ‹servizio›» di [regenerateMenu] e del menu di «Riprova». */
internal fun askOthersMenu(message: Message, answering: ProviderId?, actions: AnswerActions): List<FluidContextAction> {
  if (actions.regenerateWith.size < 2) return emptyList()
  val others = actions.regenerateWith.filter { it != answering }
  if (others.isEmpty()) return emptyList()
  val entries = others.map { provider -> FluidContextAction("Chiedi a ${provider.label}", Icons.Rounded.SwapHoriz) { actions.onRegenerateWith(message, provider) } }
  return if (entries.size > 3) {
    listOf(FluidContextAction("Chiedi a un altro servizio", Icons.Rounded.SwapHoriz, startsSection = true, children = entries) {})
  } else {
    entries.mapIndexed { index, entry -> if (index == 0) entry.copy(startsSection = true) else entry }
  }
}

/**
 * I servizi per «Chiedi a…»: quelli con una chiave verificata, nell'ordine dell'utente; con «Solo modelli gratuiti» acceso
 * solo quelli con un modello gratuito (PA-06, la regola di «Usa ‹servizio›» della `.6b1`, [alternativeProvider]).
 */
internal fun askableProviders(ready: List<ProviderId>, settings: AiSettings, catalogues: Map<ProviderId, ModelCatalogue>): List<ProviderId> =
  ready.filter { !AiFreeOnly.applies(settings, it) || AiFreeOnly.limit(settings, catalogues[it]).chat != null }

/**
 * F12.pampai.6b2 (§ 1.3) + R38 (P-43) · Le voci di **⋯**: Copia come testo semplice, Leggi ad alta voce / Ferma la lettura,
 * Nuova chat da qui (`.6b2-bis`). La selezione del testo ora e' nativa nella bolla (`FluidAssistantBubble(selectable = true)`).
 */
internal fun answerMenu(message: Message, actions: AnswerActions): List<FluidContextAction> = buildList {
  add(FluidContextAction(COPY_PLAIN_LABEL, FluidIcons.ContentCopy) { actions.onCopyPlain(message) })
  readAction(message, actions).let { (label, run) -> add(FluidContextAction(label, if (actions.reading == message.id) FluidIcons.Stop else FluidIcons.VolumeUp, onClick = run)) }
  // `FluidIcons` non ha un'icona per il ramo (nota per l'engine): quella di Material.
  if (canBranch(message, actions)) add(FluidContextAction(NEW_CHAT_LABEL, Icons.AutoMirrored.Rounded.CallSplit, enabled = !actions.copying) { actions.onNewChatFromHere(message) })
}

/**
 * R38 (P-43) · Le voci dell'app nel menu della selezione nativa (`FluidAssistantBubble.selectionActions`), aggiunte accanto
 * a Copia e Seleziona tutto di Android su una risposta finita con testo.
 */
internal fun answerSelectionActions(message: Message, actions: AnswerActions): List<FluidMessageAction> = buildList {
  add(FluidMessageAction(COPY_PLAIN_LABEL, FluidIcons.ContentCopy) { actions.onCopyPlain(message) })
  readAction(message, actions).let { (label, run) -> add(FluidMessageAction(label, if (actions.reading == message.id) FluidIcons.Stop else FluidIcons.VolumeUp, onClick = run)) }
  if (canBranch(message, actions) && !actions.copying) add(FluidMessageAction(NEW_CHAT_LABEL, Icons.AutoMirrored.Rounded.CallSplit) { actions.onNewChatFromHere(message) })
}

/**
 * F12.pampai.6b2-bis (§ 1.3, § 6.1) · «Nuova chat da qui» c'e' solo su una risposta **riuscita**, e non mentre Aria lavora su
 * questa conversazione ([AnswerActions.versionsLocked]: la domanda in corso si attacca al ramo di adesso). Con Aria al lavoro
 * altrove (l'overlay) c'e': la copia non tocca quel lavoro.
 */
internal fun canBranch(message: Message, actions: AnswerActions): Boolean =
  message.status == MessageStatus.DONE && !actions.versionsLocked

/** «Leggi ad alta voce», o «Ferma la lettura» se si sta leggendo [message]: l'etichetta e cosa fa. */
internal fun readAction(message: Message, actions: AnswerActions): Pair<String, () -> Unit> =
  if (actions.reading == message.id) STOP_READING_LABEL to actions.onStopReading else READ_LABEL to { actions.onRead(message) }

/**
 * F12.pampai.6b2 (§ 1.4) · Le azioni di TalkBack di ogni risposta finita, anche senza la riga: chi usa TalkBack non deve
 * passare dal tocco che apre la riga.
 *
 * Giro 1 di correzioni (nota 3 dell'interfaccia): su una risposta fallita, fermata o vuota ([retry]) l'azione si chiama
 * «Riprova», come il menu che apre ([retryMenu]); prima diceva «Rigenera: apre le varianti».
 */
internal fun answerAccessibilityActions(
  message: Message,
  hasText: Boolean,
  regenerable: Boolean,
  actions: AnswerActions,
  openRegenerate: () -> Unit,
  retry: Boolean = false,
  /** «Condividi» apre la domanda, come il tasto. */
  askShare: () -> Unit = {},
): List<CustomAccessibilityAction> = buildList {
  if (hasText) {
    add(CustomAccessibilityAction(COPY_LABEL) { actions.onCopy(message); true })
    add(CustomAccessibilityAction(COPY_PLAIN_LABEL) { actions.onCopyPlain(message); true })
    // Su una risposta da riprovare la riga non ha «Leggi» (sta nel menu): TalkBack invece si', ha il testo.
    readAction(message, actions).let { (label, run) -> add(CustomAccessibilityAction(label) { run(); true }) }
  }
  if (regenerable && !actions.locked) add(CustomAccessibilityAction(if (retry) RETRY_LABEL else REGENERATE_LABEL) { openRegenerate(); true })
  if (actions.canShare && !actions.sharing) add(CustomAccessibilityAction(SHARE_LABEL) { askShare(); true })
  // F12.pampai.6b2-bis (§ 1.4) · «Nuova chat da qui», alle stesse condizioni della voce del menu ([canBranch]).
  if (hasText && canBranch(message, actions) && !actions.copying) add(CustomAccessibilityAction(NEW_CHAT_LABEL) { actions.onNewChatFromHere(message); true })
}

/**
 * La riga sotto una risposta finita.
 *
 * F12.pampai.6b2 (§ 1.1, § 1.2) · Su una risposta riuscita: **Copia · Rigenera ▾ · Condividi · ⋯**, in una `FlowRow` coi
 * bersagli uno accanto all'altro (`spacedBy(0.dp)`: al 200 % o su un telefono stretto la riga va a capo, una `Row` sforava).
 * La mostra il tocco sulla risposta; le frecce delle versioni no, stanno sempre fuori ([versions]). Una risposta fallita,
 * fermata o vuota ha sempre la sua riga: Copia (se c'e' del testo), «Riprova» in parole (col menu «Chiedi a…» con piu'
 * servizi), Condividi e, se e' fallita, «Dettagli». Un comando rapido (o il kill switch) non si rigenera: rifarlo con il
 * modello sarebbe un secondo timer.
 */
@Composable
internal fun AnswerActionRow(
  message: Message,
  run: Run?,
  text: String,
  failed: Boolean,
  retry: Boolean,
  answering: ProviderId?,
  /** Falso con la riga chiusa: restano solo le frecce delle versioni. */
  open: Boolean,
  onDetails: () -> Unit,
  actions: AnswerActions,
  askShare: () -> Unit,
) {
  if (!open && message.version == null) return
  FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
    message.version?.let { version -> VersionSwitcher(version, enabled = !actions.versionsLocked, onSelect = actions.onVersion) }
    if (open) AnswerButtons(message, run, text, failed, retry, answering, onDetails, actions, askShare)
  }
}

/** I tasti della riga, dopo le frecce: in un gruppo, cosi' le prove li trovano insieme ([ANSWER_ACTIONS_TAG]). */
@Composable
private fun AnswerButtons(
  message: Message,
  run: Run?,
  text: String,
  failed: Boolean,
  retry: Boolean,
  answering: ProviderId?,
  onDetails: () -> Unit,
  actions: AnswerActions,
  askShare: () -> Unit,
) {
  FlowRow(Modifier.testTag(ANSWER_ACTIONS_TAG), horizontalArrangement = Arrangement.spacedBy(0.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
    val local = run?.outcome == LOCAL_OUTCOME || run?.outcome == STOPPED_OUTCOME
    val hasText = text.isNotBlank()
    if (hasText) AnswerAction(FluidIcons.ContentCopy, COPY_LABEL, { actions.onCopy(message) }, modifier = Modifier.testTag(COPY_TAG))
    // § 4.2 · «Leggi» diventa «Ferma» per la risposta che si sta leggendo. Su una risposta da riprovare non c'e' (sta nel menu).
    if (hasText && !retry) {
      val readingThis = actions.reading == message.id
      AnswerAction(
        if (readingThis) FluidIcons.Stop else FluidIcons.VolumeUp,
        if (readingThis) STOP_READING_LABEL else READ_LABEL,
        { if (readingThis) actions.onStopReading() else actions.onRead(message) },
        modifier = Modifier.testTag(READ_TAG),
      )
    }
    when {
      retry -> RetryAction(message, answering, actions)
      !local -> RegenerateMenuButton({ regenerateMenu(message, answering, actions, research = run?.outcome == RESEARCH_OUTCOME) }, enabled = !actions.locked)
    }
    if (actions.canShare) AnswerAction(FluidIcons.Share, SHARE_LABEL, askShare, modifier = Modifier.testTag(SHARE_TAG), enabled = !actions.sharing)
    if (!retry && hasText) MoreActionsButton { answerMenu(message, actions) }
    if (failed) {
      Spacer(Modifier.width(4.dp))
      FluidPillAction(Icons.Rounded.Info, "Dettagli", onClick = onDetails)
    }
  }
}

/**
 * «Riprova» su una risposta fallita, fermata o vuota: la pillola in parole, che riprova subito; con piu' servizi il tocco
 * apre il menu «Riprova» e «Chiedi a ‹servizio›». Niente varianti: non c'e' un testo da riscrivere.
 */
@Composable
private fun RetryAction(message: Message, answering: ProviderId?, actions: AnswerActions) {
  val others = askOthersMenu(message, answering, actions)
  val menu = rememberFluidContextMenu(actions = { retryMenu(message, answering, actions) })
  val several = others.isNotEmpty()
  FluidPillAction(
    Icons.Rounded.Refresh, "Riprova",
    onClick = if (several) ({ menu.open(); Unit }) else ({ actions.onRegenerate(message) }),
    modifier = if (several) Modifier.fluidContextMenuAnchor(menu) else Modifier,
    enabled = !actions.locked,
  )
}

/** Il menu di «Riprova» su una risposta fallita, fermata o vuota: «Riprova» e «Chiedi a ‹servizio›». Niente varianti. */
internal fun retryMenu(message: Message, answering: ProviderId?, actions: AnswerActions): List<FluidContextAction> =
  listOf(FluidContextAction(RETRY_LABEL, Icons.Rounded.Refresh) { actions.onRegenerate(message) }) + askOthersMenu(message, answering, actions)

/**
 * F12.pampai.6b2 (§ 1.3) · Il menu della pressione lunga solleva l'elemento: con una risposta di trenta righe la card
 * sollevata copriva lo schermo. Oltre [LONG_ANSWER_CHARS] caratteri si solleva un'anteprima corta: le prime tre righe del
 * testo semplice [O].
 *
 * Giro 1 di correzioni (N-A del collaudo): anche una risposta breve si solleva come anteprima, intera e col suo Markdown
 * (le stesse regole della bolla, [AriaMarkdown.shown]), ma dentro un margine suo ([PREVIEW_PADDING]). Sollevata cosi' com'e',
 * la bolla (testo a tutta larghezza, senza margine) toccava il bordo della card, e l'angolo tondo tagliava la prima lettera.
 * Null senza testo.
 */
internal fun liftPreview(text: String): (@Composable () -> Unit)? {
  if (text.isBlank()) return null
  liftPreviewBuilds.incrementAndGet()
  if (text.length <= LONG_ANSWER_CHARS) {
    val shown = AriaMarkdown.shown(text, answering = false)
    return {
      Box(Modifier.testTag(LIFT_PREVIEW_TAG).widthIn(max = 340.dp).padding(PREVIEW_PADDING)) {
        dev.antigravity.fluidengine.ui.fluid.FluidMarkdown(markdown = shown, options = AriaMarkdownOptions)
      }
    }
  }
  val lines = AriaPlainText.of(text).lines().filter { it.isNotBlank() }.take(3).joinToString("\n")
  return {
    Box(Modifier.testTag(LIFT_PREVIEW_TAG).width(320.dp).padding(PREVIEW_PADDING)) {
      androidx.compose.material3.Text(
        lines, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/** Per le prove: quante anteprime [liftPreview] ha costruito (la verifica 2 del giro 1: mai mentre Aria scrive). */
internal val liftPreviewBuilds = java.util.concurrent.atomic.AtomicInteger(0)

/** Il margine del testo dentro l'anteprima sollevata (N-A). */
internal val PREVIEW_PADDING = 16.dp

internal const val LIFT_PREVIEW_TAG = "chat-answer-lift-preview"

/** Oltre questi caratteri il menu della pressione lunga solleva l'anteprima corta ([liftPreview]). */
internal const val LONG_ANSWER_CHARS = 600

internal const val COPY_LABEL = "Copia"
internal const val COPY_PLAIN_LABEL = "Copia come testo semplice"
internal const val REGENERATE_LABEL = "Rigenera: apre le varianti"
/** «Riprova» su una risposta fallita, fermata o vuota (la pillola, il suo menu e l'azione di TalkBack). */
internal const val RETRY_LABEL = "Riprova"
/** «Condividi» chiede ogni volta: questa risposta o tutta la chat ([ShareChoiceSheet]). */
internal const val SHARE_LABEL = "Condividi"
internal const val MORE_LABEL = "Altre azioni"
/** F12.pampai.6b2-bis (§ 1.3, § 6) · La voce del menu e l'azione di TalkBack. */
internal const val NEW_CHAT_LABEL = "Nuova chat da qui"
internal const val READ_LABEL = "Leggi ad alta voce"
internal const val STOP_READING_LABEL = "Ferma la lettura"

internal const val ANSWER_ACTIONS_TAG = "chat-answer-actions"
internal const val COPY_TAG = "chat-answer-copy"
internal const val REGENERATE_TAG = "chat-answer-regenerate"
internal const val SHARE_TAG = "chat-answer-share"
internal const val MORE_TAG = "chat-answer-more"
internal const val READ_TAG = "chat-answer-read"
