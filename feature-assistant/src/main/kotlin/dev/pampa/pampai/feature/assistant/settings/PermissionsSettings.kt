package dev.pampa.pampai.feature.assistant.settings

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.permissions.SpecialAccess
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.chat.rememberAlertsRequest

/** Un permesso a runtime con le parole per spiegarlo. */
private data class RuntimePermission(val title: String, val why: String, val permissions: List<String>)

private val RuntimePermissions = listOf(
  RuntimePermission("Calendario", "Per leggere e modificare gli eventi.", listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)),
  RuntimePermission("Contatti", "Per trovare numeri e indirizzi email.", listOf(Manifest.permission.READ_CONTACTS)),
  RuntimePermission("Telefono", "Per chiamare dopo la tua conferma.", listOf(Manifest.permission.CALL_PHONE)),
  RuntimePermission("Posizione", "Per dire dove ti trovi e usare la posizione nelle app.", listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)),
)

/** Rilegge lo stato dei permessi ogni volta che la schermata torna davanti (si cambiano nelle impostazioni di sistema). */
@Composable
private fun rememberResumeEpoch(): Int {
  var epoch by remember { mutableIntStateOf(0) }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  DisposableEffect(lifecycle) {
    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) epoch++ }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }
  return epoch
}

/** Un tocco apre un solo percorso. Un rifiuto del calendario non influenza i contatti. */
@Composable
internal fun RuntimePermissionRow(title: String, why: String, permissions: List<String>) {
  val context = LocalContext.current
  val resume = rememberResumeEpoch()
  var epoch by remember { mutableIntStateOf(0) }
  // Verifica 1 (impostazioni, rilievo 9): «gia' chiesto» resta dopo una rotazione. Se no, dopo un rifiuto definitivo, il
  // primo tocco su «Consenti» non apriva niente di visibile.
  var asked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    asked = true
    epoch++
  }
  val granted = remember(permissions, epoch, resume) {
    permissions.count { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
  }
  val state = when (granted) {
    permissions.size -> "Concesso"
    0 -> "Non concesso"
    else -> "Accesso parziale"
  }
  val openSettings = asked || granted == permissions.size
  FluidListRow(
    title = title,
    subtitle = "$state · $why",
    meta = if (openSettings) "Gestisci" else null,
    // F6b1, giro 2, punto 9 (N-6, cattura 83): «Consenti» era il `meta` grigio della riga e non sembrava un'azione. E' l'azione
    // della riga: il colore d'accento e il peso dei comandi. «Gestisci» porta fuori dall'app e resta un'indicazione.
    badge = if (openSettings) null else ({ PermissionAction(ALLOW_ACTION) }),
    onClick = {
      if (openSettings) {
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
      } else {
        launcher.launch(permissions.toTypedArray())
      }
    },
  )
}

/** L'etichetta dell'azione di una riga dei permessi. */
internal const val ALLOW_ACTION = "Consenti"

@Composable
private fun PermissionAction(text: String) {
  Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    maxLines = 1,
  )
}

/**
 * F12.pampai.6d · Le notifiche di PampAI, da non confondere con «Notifiche delle altre app e musica» qui sotto. Lo stato si
 * rilegge da Android a ogni ritorno. Dopo un rifiuto Android può non mostrare più il dialogo: si va alle sue impostazioni.
 */
@Composable
internal fun AlertsPermissionRow(settings: PampaiSettings, onDenied: () -> Unit) {
  val context = LocalContext.current
  val resume = rememberResumeEpoch()
  val on = remember(resume) { AssistantNotifications.allowed(context) }
  val replies = remember(resume) { AssistantNotifications.delivered(context) }
  val denied = settings.alertsAnswer == AlertsAnswer.Denied
  val request = rememberAlertsRequest(denied, onDenied)
  // Con il permesso già dato (app o canale spenti) il dialogo non c'è.
  val dialog = !denied && Build.VERSION.SDK_INT >= 33 &&
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
  FluidListRow(
    title = "Notifiche",
    subtitle = when {
      !on -> "Spente · $ALERTS_WHY"
      !replies -> "Attive · Gli avvisi delle risposte sono spenti nelle impostazioni di Android."
      // Si spegne e si riaccende parlando con Aria («Notifiche delle risposte»).
      !settings.replyNotifications -> "Attive · Gli avvisi delle risposte sono spenti. Per riaccenderli, chiedilo ad Aria."
      else -> "Attive · $ALERTS_WHY"
    },
    meta = if (dialog) null else OPEN_SETTINGS_ACTION,
    badge = if (dialog) ({ PermissionAction(ALLOW_ACTION) }) else null,
    onClick = request,
  )
}

private const val ALERTS_WHY = "Per le risposte di Aria, le conferme e i promemoria."
internal const val OPEN_SETTINGS_ACTION = "Apri le impostazioni"

@Composable
internal fun PermissionsSection(settings: PampaiSettings, onAlertsDenied: () -> Unit) {
  val context = LocalContext.current
  val resume = rememberResumeEpoch()
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSectionHeader("Dati e funzioni del telefono")
    FluidListGroup(glass = true) {
      RuntimePermissions.forEachIndexed { index, permission ->
        if (index > 0) FluidListDivider()
        RuntimePermissionRow(permission.title, permission.why, permission.permissions)
      }
      FluidListDivider()
      AlertsPermissionRow(settings, onAlertsDenied)
    }
    FluidSectionHeader("Accessi speciali", detail = "Si gestiscono nelle impostazioni di Android.")
    FluidListGroup(glass = true) {
      SpecialAccess.entries.forEachIndexed { index, access ->
        if (index > 0) FluidListDivider()
        val granted = remember(access, resume) { access.granted(context) }
        val (title, detail) = when (access) {
          SpecialAccess.NOTIFICATIONS -> "Notifiche delle altre app e musica" to "Leggere e chiudere le notifiche e controllare la musica di altre app."
          SpecialAccess.WRITE_SETTINGS -> "Schermo" to "Cambiare la luminosità e la rotazione."
          SpecialAccess.DND -> "Non disturbare" to "Attivare Non disturbare e silenziare la suoneria."
          SpecialAccess.EXACT_ALARM -> "Promemoria puntuali" to if (granted) "Far suonare i promemoria al minuto." else "I promemoria potrebbero arrivare in ritardo."
        }
        FluidListRow(
          title = title,
          subtitle = (if (granted) "Attivo · " else "Non attivo · ") + detail,
          onClick = { runCatching { context.startActivity(access.intent(context)) } },
        )
      }
    }
  }
}

@Composable
fun TrustedActionsSection(viewModel: AssistantSettingsViewModel, state: AssistantSettingsUiState) {
  val trustable by viewModel.trustable.collectAsStateWithLifecycle()
  TrustedActionRows(trustable, state.pampai.trustedActions, viewModel::setTrusted)
}

internal fun trustedLabel(name: String): String = when (name) {
  "sveglia_disattiva" -> "Disattivare una sveglia"
  "evento_crea" -> "Creare un evento"
  "evento_modifica" -> "Modificare un evento"
  else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** Il perimetro è sempre quello del registro filtrato dal ViewModel. La scrittura usa l'id originale. */
@Composable
internal fun TrustedActionRows(
  trustable: List<Pair<String, String>>,
  trusted: Set<String>,
  onChange: (String, Boolean) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSectionHeader(
      title = "Senza chiedere conferma",
      detail = "Aria può eseguire subito le azioni attive. Chiamate, installazioni e cancellazioni richiedono sempre conferma.",
    )
    if (trustable.isEmpty()) {
      FluidListGroup(glass = true) {
        FluidListRow(title = "Nessuna azione disponibile", subtitle = "Qui compaiono solo le azioni per cui puoi disattivare la conferma.")
      }
    }
    trustable.chunked(8).forEach { group ->
      FluidListGroup(glass = true) {
        group.forEachIndexed { index, (name, _) ->
          if (index > 0) FluidListDivider()
          FluidToggleRow(
            title = trustedLabel(name),
            checked = name in trusted,
            onCheckedChange = { onChange(name, it) },
          )
        }
      }
    }
  }
}
