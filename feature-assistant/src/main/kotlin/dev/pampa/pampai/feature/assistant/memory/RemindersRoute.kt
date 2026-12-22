package dev.pampa.pampai.feature.assistant.memory

import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.reminders.ReminderRepeat
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal const val REMINDERS_PAGE_TAG = "reminders-page"

@HiltViewModel
class RemindersViewModel @Inject constructor(
  private val reminders: ReminderRepository,
) : ViewModel() {

  val upcoming: StateFlow<List<ReminderEntity>?> = reminders.observeAll()
    .survivingDatabaseErrors(emptyList(), "promemoria")
    .map { list -> list.filter { it.enabled }.sortedBy { it.atMillis } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  fun removeReminder(id: Long) = viewModelScope.launch { reminders.remove(id) }
}

/** Pagina dedicata ai promemoria (separata da «Cosa ricordo di te»). */
@Composable
fun RemindersRoute(onBack: () -> Unit, viewModel: RemindersViewModel = hiltViewModel()) {
  val upcoming by viewModel.upcoming.collectAsStateWithLifecycle()
  RemindersScreen(
    upcoming = upcoming,
    onBack = onBack,
    onRemoveReminder = viewModel::removeReminder,
  )
}

@Composable
internal fun RemindersScreen(
  upcoming: List<ReminderEntity>?,
  onBack: () -> Unit,
  onRemoveReminder: (Long) -> Unit,
) {
  var deletingReminder by remember { mutableStateOf<Long?>(null) }

  FluidScreen(
    ambient = FluidAmbient(tone = FluidHeroTone.Primary),
    title = "Promemoria",
    subtitle = "Quelli ancora da suonare. \"Ricordami alle 18 di…\" per crearne uno.",
    onBack = onBack,
    modifier = Modifier.testTag(REMINDERS_PAGE_TAG),
    itemSpacing = 12.dp,
  ) {
    when {
      upcoming == null -> Unit
      upcoming.isEmpty() -> item(key = "vuoto") {
        FluidInlineMessage(
          title = "Nessun promemoria",
          message = "Quando ne chiedi uno ad Aria compare qui.",
          tone = FluidTone.Info,
          glass = true,
        )
      }
      else -> item(key = "elenco") {
        FluidListGroup(glass = true) {
          upcoming.forEachIndexed { index, reminder ->
            if (index > 0) FluidListDivider()
            val repeat = runCatching { ReminderRepeat.valueOf(reminder.repeat) }.getOrDefault(ReminderRepeat.NONE)
            FluidListRow(
              title = reminder.text,
              subtitle = whenLabel(reminder.atMillis) + if (repeat != ReminderRepeat.NONE) " · ${repeat.label}" else "",
              contextActions = {
                listOf(FluidContextAction("Elimina", Icons.Rounded.Delete, destructive = true) { deletingReminder = reminder.id })
              },
              onClick = { deletingReminder = reminder.id },
              // Toccare la riga elimina, non apre: il cestino al posto della freccia.
              disclosure = false,
              badge = {
                Icon(Icons.Rounded.Delete, contentDescription = "Elimina", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
              },
            )
          }
        }
      }
    }
  }

  deletingReminder?.let { id ->
    FluidAlert(
      onDismissRequest = { deletingReminder = null },
      title = "Eliminare il promemoria?",
      message = upcoming?.firstOrNull { it.id == id }?.text,
      actions = listOf(
        FluidAlertAction("Annulla", { deletingReminder = null }),
        FluidAlertAction("Elimina", { onRemoveReminder(id); deletingReminder = null }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
}

private val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)

/** "Oggi alle 18:00", "Domani alle 8:00", "Giovedì 3 ottobre alle 9:30". */
private fun whenLabel(millis: Long): String {
  val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
  val today = LocalDate.now(at.zone)
  val day = when (at.toLocalDate()) {
    today -> "Oggi"
    today.plusDays(1) -> "Domani"
    else -> at.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN)).replaceFirstChar { it.uppercase() }
  }
  return "$day alle ${at.format(clockFormat)}"
}
