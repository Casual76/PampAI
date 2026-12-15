package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.settings.SettingChangeRecord
import dev.pampa.pampai.core.assistant.settings.SettingChangesSnapshot
import dev.pampa.pampai.feature.assistant.theme.PampaiReadingWidth
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val SETTING_CHANGES_EMPTY_TAG = "setting-changes-empty"
internal const val SETTING_CHANGES_UNREADABLE_TAG = "setting-changes-unreadable"
internal fun settingChangeTag(id: String) = "setting-change-$id"
internal fun settingChangeUndoTag(id: String) = "setting-change-undo-$id"

/**
 * F12.pampai.20b · «Cosa ho cambiato», sotto «Aria e tu»: ogni cambio di impostazione fatto da Aria con titolo, `prima → dopo`,
 * data e ora, «Dopo aver letto …» se viene da una lettura, lo stato (Annullato / Superato / Non annullabile) e **Annulla**
 * finche' si puo'. Gli esiti arrivano come notifica di vetro, come «La personalità di Aria».
 */
@Composable
fun SettingChangesRoute(onBack: () -> Unit, viewModel: SettingChangesViewModel = hiltViewModel()) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val notifications = LocalFluidNotificationHostState.current
  val context = LocalContext.current
  LaunchedEffect(viewModel) {
    viewModel.messages.collect { text ->
      val host = notifications
      if (host != null) {
        host.show(
          FluidNotification(
            id = "setting-changes-${System.nanoTime()}",
            title = SettingChangesTexts.TITLE,
            message = text,
            tone = FluidNotificationTone.Info,
            durationMillis = 4_500L,
            replaceGroup = "pampai-setting-changes",
          ),
        )
      } else {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
      }
    }
  }
  SettingChangesScreen(state = state, onBack = onBack, onUndo = viewModel::undo, onRetry = viewModel::retry)
}

/** La pagina senza ViewModel, per le prove: [state] dalla cassaforte dei cambi, le azioni passate da fuori. */
@Composable
internal fun SettingChangesScreen(
  state: SettingChangesSnapshot,
  onBack: () -> Unit,
  onUndo: (String) -> Unit,
  onRetry: () -> Unit = {},
  zone: ZoneId = ZoneId.systemDefault(),
) {
  val problem = state.readOnlyProblem
  val metrics = rememberFluidScreenMetrics()
  FluidScreen(
    title = SettingChangesTexts.TITLE,
    subtitle = SettingChangesTexts.SUBTITLE,
    onBack = onBack,
    ambient = FluidAmbient(tone = FluidHeroTone.Primary),
    itemSpacing = FluidMetrics.GroupSpacing,
    contentMaxWidth = PampaiReadingWidth,
    metrics = metrics,
  ) {
    when {
      problem != null -> item(key = "unreadable") {
        FluidInlineMessage(
          title = SettingChangesTexts.UNREADABLE_TITLE,
          message = problem,
          tone = FluidTone.Warning,
          glass = true,
          action = SettingChangesTexts.RETRY,
          onClick = onRetry,
          modifier = Modifier.testTag(SETTING_CHANGES_UNREADABLE_TAG),
        )
      }
      state.loaded && state.changes.isEmpty() -> item(key = "empty") {
        FluidInlineMessage(
          title = SettingChangesTexts.EMPTY_TITLE,
          message = SettingChangesTexts.EMPTY_MESSAGE,
          tone = FluidTone.Neutral,
          glass = true,
          modifier = Modifier.testTag(SETTING_CHANGES_EMPTY_TAG),
        )
      }
      else -> state.changes.forEach { record ->
        item(key = "change-${record.id}") {
          val inline = metrics.contentWidth >= FluidColumnsDefaults.MinColumn * metrics.fontScale.coerceAtLeast(1f)
          SettingChangeRow(record, zone, inline) { onUndo(record.id) }
        }
      }
    }
  }
}

@Composable
private fun SettingChangeRow(record: SettingChangeRecord, zone: ZoneId, inline: Boolean, onUndo: () -> Unit) {
  val undo: (@Composable () -> Unit)? = if (!record.canUndo) null else ({
    FluidButton(
      text = SettingChangesTexts.UNDO,
      onClick = onUndo,
      style = FluidButtonStyle.Tinted,
      size = FluidButtonSize.Medium,
      grip = FluidPressGrip.YieldsToScroll,
      modifier = Modifier
        .testTag(settingChangeUndoTag(record.id))
        .semantics { contentDescription = "Annulla cambio: ${record.title}" },
    )
  })
  FluidListGroup(glass = true, modifier = Modifier.testTag(settingChangeTag(record.id))) {
    FluidListRow(
      title = record.title,
      subtitle = settingChangeLines(record).joinToString("\n"),
      eyebrow = settingChangeDate(record.atMillis, zone),
      meta = settingChangeStatus(record),
      badge = if (inline) undo else null,
      disclosure = false,
    )
    if (!inline && undo != null) {
      Row(
        Modifier.fillMaxWidth().padding(end = FluidMetrics.ScreenEdgeMargin, bottom = FluidMetrics.GroupSpacing),
        horizontalArrangement = Arrangement.End,
      ) {
        undo()
      }
    }
  }
}

/** Le righe sotto il titolo: cosa e' cambiato, `prima → dopo`, la fonte se c'e' e la nota di stato. */
internal fun settingChangeLines(record: SettingChangeRecord): List<String> = listOfNotNull(
  record.summary.takeIf { it.isNotBlank() },
  SettingChangesTexts.beforeAfter(record.beforeLabel, record.afterLabel),
  record.sourceLabel?.takeIf { it.isNotBlank() }?.let(SettingChangesTexts::source),
  record.statusNote?.takeIf { it.isNotBlank() },
)

/** «Annullato», «Superato», «Non annullabile», o niente se si puo' ancora annullare. */
internal fun settingChangeStatus(record: SettingChangeRecord): String? = when {
  record.undone -> SettingChangesTexts.UNDONE
  record.stale -> SettingChangesTexts.STALE
  !record.reversible -> SettingChangesTexts.NOT_REVERSIBLE
  else -> null
}

private val settingChangeDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN)

internal fun settingChangeDate(atMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
  settingChangeDateFormat.format(Instant.ofEpochMilli(atMillis).atZone(zone))
