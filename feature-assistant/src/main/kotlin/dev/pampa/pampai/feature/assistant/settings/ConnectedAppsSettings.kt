package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.pampa.pampai.core.assistant.bridge.CatalogIssue
import dev.pampa.pampai.core.assistant.bridge.ConnectedApp
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

/**
 * Le app Pampa collegate attraverso il bridge: quali rispondono, quanti strumenti portano, e
 * perche' una non risponde (firma diversa, da aggiornare, non pronta). "Aggiorna" rifa' la
 * ricerca; succede da solo anche quando un'app si installa o si aggiorna.
 */
@Composable
fun ConnectedAppsSection(viewModel: AssistantSettingsViewModel) {
  val apps by viewModel.connected.collectAsStateWithLifecycle()
  val refreshing by viewModel.connectedRefreshing.collectAsStateWithLifecycle()
  val (ready, other) = apps.partition { it.readyForAria }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (ready.isNotEmpty()) ConnectedAppGroup("Disponibili per Aria", ready)
    if (other.isNotEmpty()) ConnectedAppGroup("Da controllare", other)
    FluidListGroup(glass = true) {
      if (apps.isEmpty() && !refreshing) {
        FluidListRow(
          title = "Nessuna app collegata",
          subtitle = "Installa o aggiorna le app Pampa dal Pampa Store, poi ripeti la ricerca.",
        )
        FluidListDivider()
      }
      FluidListRow(
        title = if (refreshing) "Ricerca in corso…" else "Cerca di nuovo",
        subtitle = "Aria controlla quali app le permettono di usare le loro funzioni.",
        onClick = if (refreshing) null else ({ viewModel.refreshConnected() }),
        disclosure = false,
      )
    }
  }
}

@Composable
private fun ConnectedAppGroup(title: String, apps: List<ConnectedApp>) {
  FluidSectionHeader(title = title)
  apps.chunked(8).forEach { group ->
    FluidListGroup(glass = true) {
      group.forEachIndexed { index, app ->
        if (index > 0) FluidListDivider()
        FluidListRow(title = app.label, subtitle = connectedAppDetail(app))
      }
    }
  }
}

private const val NO_TOOLS = "Nessuno strumento utilizzabile da Aria."

internal fun connectedAppDetail(app: ConnectedApp): String = when (app.catalogIssue) {
  CatalogIssue.UNREADABLE -> "L’elenco degli strumenti manca o non è compatibile con PampAI."
  CatalogIssue.EMPTY -> NO_TOOLS
  CatalogIssue.CONFLICT -> "Aria usa già strumenti con gli stessi nomi."
  CatalogIssue.INVALID -> "L’elenco degli strumenti contiene dati non validi."
  null -> when (app.availability) {
    RemoteAvailability.INSTALLED_OK -> if (!app.readyForAria) NO_TOOLS else listOfNotNull(
      if (app.toolCount == 1) "1 strumento" else "${app.toolCount} strumenti",
      app.hint?.takeIf { it.isNotBlank() },
      app.version.takeIf { it.isNotBlank() }?.let { "v$it" },
    ).joinToString(" · ")
    RemoteAvailability.NOT_READY -> "Apri l’app e completa l’accesso, poi ripeti la ricerca."
    RemoteAvailability.NEEDS_UPDATE -> "Aggiorna l’app dal Pampa Store per collegarla ad Aria."
    RemoteAvailability.NO_PERMISSION -> "Accesso negato. Per collegarsi, le app devono avere la stessa firma e il permesso di comunicare. Verifica gli aggiornamenti nel Pampa Store."
    RemoteAvailability.NOT_INSTALLED -> "L’app non è installata."
  }
}
