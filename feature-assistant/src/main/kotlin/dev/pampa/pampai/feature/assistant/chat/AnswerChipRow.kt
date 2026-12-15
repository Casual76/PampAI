package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice

/**
 * F12.pampai.6b3 (§ 3.6, § 5, piano § .6, P-46) · **La fila unica dei chip** sotto una risposta, in fondo alla colonna di
 * `actions` (E-4): prima i chip d'azione ([chips]), poi i suggerimenti di seguito ([followUps]), al piu' [ANSWER_CHIPS_MAX]
 * in tutto (i suggerimenti non tolgono mai posto ai chip d'azione).
 *
 * I suggerimenti compaiono solo se [showFollowUps] (letto via `derivedStateOf` solo qui, cosi' scrivere nel campo non ricompone
 * la lista ne' gli item precedenti) e' vero, entrano con la dissolvenza di `settled` ed escono con quella di `FluidMotion`
 * (istantanea con «Riduci movimento»), senza vibrazioni.
 */
@Composable
internal fun AnswerChipRow(
  chips: List<AnswerChip>,
  chipLabel: (AnswerChip) -> String,
  onChip: (AnswerChip) -> Unit,
  modifier: Modifier = Modifier,
  followUps: List<AnswerChip> = emptyList(),
  showFollowUps: () -> Boolean = { true },
  onFollowUp: (String) -> Unit = {},
) {
  val shownChips = chips.take(ANSWER_CHIPS_MAX)
  val remaining = (ANSWER_CHIPS_MAX - shownChips.size).coerceAtLeast(0)
  val shownFollowUps = remember(followUps, remaining) {
    followUps.asSequence()
      .mapNotNull { it.value?.trim()?.takeIf(String::isNotEmpty) }
      .take(remaining)
      .toList()
  }
  if (shownChips.isEmpty() && shownFollowUps.isEmpty()) return
  val followUpsVisible by remember(shownFollowUps, showFollowUps) {
    derivedStateOf { shownFollowUps.isNotEmpty() && showFollowUps() }
  }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val enter = if (reduced) EnterTransition.None else fadeIn(FluidMotion.fadeIn())
  val exit = if (reduced) ExitTransition.None else fadeOut(FluidMotion.fadeOut())
  if (shownChips.isEmpty()) {
    AnimatedVisibility(visible = followUpsVisible, enter = enter, exit = exit, modifier = modifier.fillMaxWidth()) {
      Column(Modifier.fillMaxWidth().testTag(ANSWER_CHIP_ROW_TAG)) {
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          shownFollowUps.forEach { text -> FollowUpChip(text = text, onClick = { onFollowUp(text) }) }
        }
      }
    }
    return
  }
  Column(modifier.fillMaxWidth().testTag(ANSWER_CHIP_ROW_TAG)) {
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      shownChips.forEach { chip -> FluidChip(label = chipLabel(chip), selected = false, onClick = { onChip(chip) }) }
      shownFollowUps.forEach { text ->
        AnimatedVisibility(visible = followUpsVisible, enter = enter, exit = exit) {
          FollowUpChip(text = text, onClick = { onFollowUp(text) })
        }
      }
    }
  }
}

/**
 * F12.pampai.6b3 (§ 3.6) · Un suggerimento di seguito nella fila sotto l'ultima risposta: `FluidChip` come i chip d'azione
 * (niente vetro), con la freccina `SubdirectoryArrowRight` senza descrizione, specchiata a mano in RTL, e descrizione TalkBack
 * «Suggerimento: ‹testo›» con ruolo pulsante.
 */
@Composable
private fun FollowUpChip(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  // F12.pampai.6b3 (DC-V2) · `Box` esterno con `mergeDescendants = true` dichiara descrizione, ruolo e click (impedendo
  // alla bolla padre `combinedClickable` di inglobare il chip), mentre `clearAndSetSemantics {}` su `FluidChip` rimuove
  // il `Text` interno e `selected = false`: TalkBack legge un nodo pulsante autonomo con la sola frase «Suggerimento: ‹testo›».
  Box(
    modifier = modifier
      .testTag(FOLLOW_UP_CHIP_TAG)
      .semantics(mergeDescendants = true) {
        contentDescription = followUpSpoken(text)
        role = Role.Button
        onClick {
          onClick()
          true
        }
      },
  ) {
    FluidChip(
      label = text,
      selected = false,
      onClick = onClick,
      modifier = Modifier.clearAndSetSemantics {},
      leading = {
        Icon(
          imageVector = Icons.Rounded.SubdirectoryArrowRight,
          contentDescription = null,
          modifier = Modifier
            .size(15.dp)
            .testTag(FOLLOW_UP_ICON_TAG)
            .graphicsLayer { scaleX = if (isRtl) -1f else 1f },
        )
      },
    )
  }
}

/** Etichetta TalkBack per un chip di suggerimento di seguito (§ 3.6, § 9.8.10). */
internal fun followUpSpoken(text: String): String = "Suggerimento: $text"

/** Al piu' quattro chip nella fila sotto una risposta (piano § .6). */
internal const val ANSWER_CHIPS_MAX = 4

/** Il tag della fila dei chip sotto una risposta. */
internal const val ANSWER_CHIP_ROW_TAG = "chat-answer-chips"

/** Il tag di un chip suggerimento di seguito. */
internal const val FOLLOW_UP_CHIP_TAG = "chat-follow-up-chip"

/** Il tag della freccina di un suggerimento di seguito (per le prove RTL e TalkBack). */
internal const val FOLLOW_UP_ICON_TAG = "chat-follow-up-icon"

/**
 * F12.pampai.6b3 (§ 5, punto 4) · **Al piu' una card** sotto una risposta: la card del ricordo (`MemoryNoticeCards`) o il
 * consiglio del modello ([tip]), mai tutti e due (il consiglio aspetta la risposta dopo, come gia' `modelTipMessageId`). Con
 * **due o piu'** card dei ricordi una card sola, «N cambi · Vedi» (con «· 1 da confermare» se una aspetta il si': una
 * proposta «Vuoi che lo ricordi?» non si nasconde senza dirlo), che apre un foglio con le card intere, ognuna coi suoi tasti
 * come prima. Con una card sola, la card com'e'.
 */
@Composable
internal fun AnswerCard(
  messageId: Long,
  notices: List<PersistedMemoryNotice>,
  onUndo: (String) -> Unit,
  onAnswer: (String, Boolean) -> Unit,
  onOpen: () -> Unit,
  tip: (@Composable () -> Unit)?,
  /** F12.pampai.20a · «Annulla» e «Personalità» della card «Ho cambiato la mia personalità», che conta come le altre. */
  onUndoPersonality: (String) -> Unit = {},
  onOpenPersonality: () -> Unit = {},
  /**
   * F12.pampai.20b · Le card «Ho cambiato un'impostazione»: una per cambio (al piu' 3), mai dentro il raggruppamento dei
   * ricordi; «Annulla», «Chiudi» e «Cronologia» (apre «Cosa ho cambiato»).
   */
  onUndoSetting: (String) -> Unit = {},
  onDismissSetting: (String) -> Unit = {},
  onOpenSettingChanges: () -> Unit = {},
) {
  val settings = visibleSettingNotices(notices)
  val others = notices.filterNot { it.isSettingChange }
  if (settings.isEmpty() && others.isEmpty()) {
    // Una card del cambio chiusa con «Chiudi» non riporta il consiglio del modello: c'era gia' qualcosa da dire.
    if (notices.isEmpty()) tip?.invoke()
    return
  }
  Column {
    if (settings.isNotEmpty()) SettingNoticeCards(settings, onUndoSetting, onOpenSettingChanges, onDismissSetting)
    when {
      others.size >= 2 -> MemoryChangesCard(messageId, others, onUndo, onAnswer, onOpen, onUndoPersonality, onOpenPersonality)
      others.isNotEmpty() -> MemoryNoticeCards(messageId, others, onUndo, onAnswer, onOpen, onUndoPersonality, onOpenPersonality)
    }
  }
}

/** «2 cambi», «3 cambi · 1 da confermare»: le parole della card che raggruppa le card dei ricordi. */
internal fun memoryChangesLabel(notices: List<PersistedMemoryNotice>): String {
  val asking = notices.count { it.toNotice().asking }
  return listOfNotNull("${notices.size} cambi", "$asking da confermare".takeIf { asking > 0 }).joinToString(" · ")
}

/** La card che raggruppa due o piu' card dei ricordi: «N cambi · Vedi», e il foglio con le card intere. */
@Composable
private fun MemoryChangesCard(
  messageId: Long,
  notices: List<PersistedMemoryNotice>,
  onUndo: (String) -> Unit,
  onAnswer: (String, Boolean) -> Unit,
  onOpen: () -> Unit,
  onUndoPersonality: (String) -> Unit,
  onOpenPersonality: () -> Unit,
) {
  var open by rememberSaveable(messageId) { mutableStateOf(false) }
  val label = memoryChangesLabel(notices)
  // DC-2: confine semantico proprio (come ModelTip), cosi' la bolla della risposta non assorbe «N cambi»
  // e TalkBack legge la card e il pulsante «Vedi» con il contesto completo.
  FluidCard(
    modifier = Modifier.padding(vertical = 4.dp).testTag(MEMORY_CHANGES_TAG).semantics(mergeDescendants = true) {},
    glass = false,
  ) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
      FluidButton(
        text = MEMORY_CHANGES_OPEN,
        onClick = { open = true },
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
        modifier = Modifier.testTag(MEMORY_CHANGES_OPEN_TAG).semantics { contentDescription = "$MEMORY_CHANGES_OPEN, $label" },
      )
    }
  }
  FluidGlassSheet(visible = open, onDismissRequest = { open = false }, paneTitle = label) {
    Column(
      Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = FluidMetrics.ScreenEdgeMargin)
        .padding(bottom = 12.dp)
        .testTag(MEMORY_CHANGES_SHEET_TAG),
    ) {
      // DC-1: chiude il foglio prima di aprire «Ricordi», se no il foglio (sopra FluidNavHost) resta aperto sopra la nuova pagina.
      MemoryNoticeCards(
        messageId, notices, onUndo, onAnswer, onOpen = { open = false; onOpen() },
        onUndoPersonality = onUndoPersonality, onOpenPersonality = { open = false; onOpenPersonality() },
      )
    }
  }
}

/** La parola del tasto che apre il foglio coi cambi della memoria. */
internal const val MEMORY_CHANGES_OPEN = "Vedi"
internal const val MEMORY_CHANGES_TAG = "chat-memory-changes"
internal const val MEMORY_CHANGES_OPEN_TAG = "chat-memory-changes-open"
internal const val MEMORY_CHANGES_SHEET_TAG = "chat-memory-changes-sheet"
