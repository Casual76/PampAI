package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice

internal const val SETTING_CARD_TAG = "chat-setting-card"
internal const val SETTING_CARD_UNDO_TAG = "chat-setting-undo"
internal const val SETTING_CARD_HISTORY_TAG = "chat-setting-history"
internal const val SETTING_CARD_CLOSE_TAG = "chat-setting-close"
internal const val SETTING_CARD_SOURCE_TAG = "chat-setting-source"

/** F12.pampai.20b · Le parole della card «Ho cambiato un'impostazione». */
internal object SettingCardTexts {
  const val UNDO = "Annulla"
  const val HISTORY = "Cronologia"
  const val CLOSE = "Chiudi"
  const val UNDONE = "Cambio annullato"
  const val NOT_REVERSIBLE = "Non si può annullare"

  fun source(label: String): String = "Dopo aver letto $label"

  /** Dopo Annulla conta solo il valore ripristinato, anche per TalkBack. */
  fun valueLine(notice: PersistedMemoryNotice): String? {
    val before = notice.settingBefore?.takeIf { it.isNotBlank() && it != "—" }
    if (notice.undone) return before?.let { "Valore ripristinato: $it" }
    val after = notice.settingAfter?.takeIf { it.isNotBlank() && it != "—" }
    return when {
      before != null && after != null -> "$before → $after"
      after != null -> after
      else -> null
    }
  }

  fun canUndo(notice: PersistedMemoryNotice): Boolean =
    notice.settingReversible && !notice.undone && !notice.stale && notice.settingChangeId != null

  /** Chiudi: sulla card persistente dopo una lettura (che resta finche' non si chiude) e su un cambio gia' annullato. */
  fun canClose(notice: PersistedMemoryNotice): Boolean = notice.settingSticky || notice.undone
}

/**
 * F12.pampai.20b · **«Ho cambiato un'impostazione»** sotto la risposta (A3): una card per cambio, mai raggruppata con i
 * ricordi. Il cambio in breve («Ho spento i suggerimenti»), `prima → dopo`, e sotto **Annulla** (se si puo') e **Cronologia**
 * (apre «Cosa ho cambiato»). Dopo una lettura esterna la card dice **«Dopo aver letto ‹fonte›»** e resta finche' l'utente non
 * tocca **Chiudi**, anche dopo un riavvio. Dopo Annulla: «Cambio annullato», con Chiudi.
 *
 * Un nodo TalkBack che si annuncia quando compare, con le azioni dei tasti; i tasti restano da 48 dp.
 */
@Composable
internal fun SettingNoticeCard(
  notice: PersistedMemoryNotice,
  onUndo: () -> Unit,
  onOpenHistory: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val canUndo = SettingCardTexts.canUndo(notice)
  val canClose = SettingCardTexts.canClose(notice)
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val actions = remember(canUndo, canClose, onUndo, onOpenHistory, onDismiss) {
    listOfNotNull(
      CustomAccessibilityAction(SettingCardTexts.UNDO) { onUndo(); true }.takeIf { canUndo },
      CustomAccessibilityAction(SettingCardTexts.HISTORY) { onOpenHistory(); true },
      CustomAccessibilityAction(SettingCardTexts.CLOSE) { onDismiss(); true }.takeIf { canClose },
    )
  }
  val quiet = notice.undone || notice.stale
  FluidCard(
    modifier = modifier.testTag(SETTING_CARD_TAG).semantics(mergeDescendants = true) {
      liveRegion = LiveRegionMode.Polite
      customActions = actions
    },
    onClick = onOpenHistory,
    animateContent = !reduced,
    glass = !LocalChatAuroraPresent.current,
  ) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GroupSpacing)) {
      FluidIcon(
        imageVector = FluidIcons.Settings,
        contentDescription = null,
        tint = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingCardLines(notice, quiet)
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing)) {
          if (canUndo) {
            FluidPillAction(icon = FluidIcons.Undo, label = SettingCardTexts.UNDO, onClick = onUndo, modifier = Modifier.testTag(SETTING_CARD_UNDO_TAG))
          }
          FluidPillAction(
            icon = FluidIcons.History,
            label = SettingCardTexts.HISTORY,
            onClick = onOpenHistory,
            modifier = Modifier.testTag(SETTING_CARD_HISTORY_TAG),
          )
          if (canClose) {
            FluidPillAction(icon = FluidIcons.Close, label = SettingCardTexts.CLOSE, onClick = onDismiss, modifier = Modifier.testTag(SETTING_CARD_CLOSE_TAG))
          }
        }
      }
    }
  }
}

@Composable
private fun SettingCardLines(notice: PersistedMemoryNotice, quiet: Boolean) {
  Text(
    text = notice.text,
    style = MaterialTheme.typography.titleMedium,
    color = if (quiet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
  )
  if (notice.undone) {
    Text(SettingCardTexts.UNDONE, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
  }
  SettingCardTexts.valueLine(notice)?.let {
    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  notice.settingSource?.takeIf { notice.settingSticky && it.isNotBlank() }?.let { source ->
    Text(
      text = SettingCardTexts.source(source),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.tertiary,
      modifier = Modifier.testTag(SETTING_CARD_SOURCE_TAG),
    )
  }
  notice.statusNote?.takeIf { it.isNotBlank() }?.let {
    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  if (!notice.settingReversible) {
    Text(SettingCardTexts.NOT_REVERSIBLE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** F12.pampai.20b · Le card dei cambi di impostazione di un messaggio: una per cambio, al piu' tre, senza quelle chiuse. */
@Composable
internal fun SettingNoticeCards(
  notices: List<PersistedMemoryNotice>,
  onUndo: (String) -> Unit,
  onOpenHistory: () -> Unit,
  onDismiss: (String) -> Unit,
) {
  val shown = visibleSettingNotices(notices)
  if (shown.isEmpty()) return
  Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    shown.forEach { item ->
      SettingNoticeCard(item, onUndo = { onUndo(item.id) }, onOpenHistory = onOpenHistory, onDismiss = { onDismiss(item.id) })
    }
  }
}

/** Le card dei cambi da mostrare: quelle non chiuse, al piu' tre (il tetto di `imposta` per messaggio). */
internal fun visibleSettingNotices(notices: List<PersistedMemoryNotice>): List<PersistedMemoryNotice> =
  notices.filter { it.isSettingChange && !it.settingDismissed }.take(3)
