package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.feature.assistant.personality.PersonalityTexts

internal const val PERSONALITY_CARD_TAG = "chat-personality-card"
internal const val PERSONALITY_CARD_UNDO_TAG = "chat-personality-undo"
internal const val PERSONALITY_CARD_OPEN_TAG = "chat-personality-open"

/**
 * F12.pampai.20a · **«Ho cambiato la mia personalità»** sotto la risposta (DC-9/10): il cambio (`prima → dopo`, o
 * «Aggiunto in …»), il perché e, se viene da una lettura, «Dopo aver letto …»; sotto, **Annulla** e **Personalità** (apre la
 * pagina). Dopo Annulla: «Cambio di personalità annullato», senza piu' il tasto. Persistita in `messages.memoryNoticesJson`
 * come le card dei ricordi, conta per la regola «al più una card» di [AnswerCard].
 *
 * Come la card dei ricordi dell'engine: un nodo TalkBack che si annuncia quando compare, con le azioni «Annulla» e
 * «Personalità»; i tasti restano da 48 dp.
 */
@Composable
internal fun PersonalityNoticeCard(
  notice: PersistedMemoryNotice,
  onUndo: () -> Unit,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val canUndo = !notice.undone && !notice.stale && notice.personalityVersionId != null
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val actions = remember(canUndo, onUndo, onOpen) {
    listOfNotNull(
      CustomAccessibilityAction(PersonalityTexts.CARD_UNDO) { onUndo(); true }.takeIf { canUndo },
      CustomAccessibilityAction(PersonalityTexts.CARD_OPEN) { onOpen(); true },
    )
  }
  val quiet = notice.undone
  // C6: `onClick = onOpen` fonde i `Text` figli in un solo nodo TalkBack (niente doppia lettura con `contentDescription`),
  // lasciando separati e da 48 dp i due `FluidPillAction`; `animateContent` rispetta «Riduci movimento».
  FluidCard(
    modifier = modifier.testTag(PERSONALITY_CARD_TAG).semantics {
      liveRegion = LiveRegionMode.Polite
      customActions = actions
    },
    onClick = onOpen,
    animateContent = !reduced,
    glass = false,
  ) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidIcon(
        imageVector = Icons.Rounded.Face,
        contentDescription = null,
        tint = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = if (quiet) PersonalityTexts.CARD_TITLE_UNDONE else PersonalityTexts.CARD_TITLE,
          style = MaterialTheme.typography.labelLarge,
          color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
        PersonalityTexts.cardLines(notice).forEachIndexed { index, line ->
          Text(
            text = line,
            style = if (index == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            color = if (index == 0 && !quiet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (canUndo) {
            FluidPillAction(
              icon = FluidIcons.Undo,
              label = PersonalityTexts.CARD_UNDO,
              onClick = onUndo,
              modifier = Modifier.testTag(PERSONALITY_CARD_UNDO_TAG),
            )
          }
          FluidPillAction(
            icon = Icons.Rounded.Face,
            label = PersonalityTexts.CARD_OPEN,
            onClick = onOpen,
            modifier = Modifier.testTag(PERSONALITY_CARD_OPEN_TAG),
          )
        }
      }
    }
  }
}
