package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Notifications
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.pampa.pampai.core.assistant.service.AlertsOffer

internal const val ALERTS_QUESTION = "Vuoi che ti avvisi quando ho finito?"
internal const val ALERTS_YES = "Sì, avvisami"
internal const val ALERTS_NO = "No"
internal const val ALERTS_ROW_TAG = "chat-alerts-offer"

/** Il posto della riga quando la pagina non ha ancora un turno: la chat nuova. */
internal const val ALERTS_EMPTY_PAGE = "pagina-nuova"

/** Dopo questo tempo la riga conta come vista. Prima, la chat aperta può ancora cambiare (una notifica, una scorciatoia). */
internal const val ALERTS_SEEN_MS = 600L

/** Se Android risponde no così in fretta, il dialogo non si è visto: le notifiche erano già state negate. */
private const val SILENT_ANSWER_MS = 500L

/**
 * In quale turno va la riga: quello dove si è già vista, se c'è ancora; altrimenti l'ultimo. Sta in fondo al turno, sotto
 * la risposta: il testo sopra non si muove, e una risposta nuova non se la porta dietro.
 */
internal fun alertsPlace(row: AlertsOffer.Row?, state: ChatUiState, turns: List<ChatTurn>): String? {
  if (row == null) return null
  val keys = when {
    turns.isNotEmpty() -> turns.map { it.key }
    state.live != null -> listOf(turnKey(null))
    // I messaggi di una chat salvata si stanno ancora leggendo.
    state.conversation != null -> return null
    else -> return ALERTS_EMPTY_PAGE
  }
  return row.turn?.takeIf { it in keys } ?: keys.last()
}

/** «Vuoi che ti avvisi quando ho finito?», con la forma del consiglio del modello ([ModelTipCard]). */
@Composable
internal fun AlertsOfferCard(onYes: () -> Unit, onNo: () -> Unit, modifier: Modifier = Modifier) {
  FluidCard(modifier = modifier.testTag(ALERTS_ROW_TAG), glass = !LocalChatAuroraPresent.current) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidIcon(
        imageVector = FluidIcons.Notifications,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(Modifier.weight(1f)) {
        Text(
          ALERTS_QUESTION,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TipAction(icon = FluidIcons.Check, label = ALERTS_YES, onClick = onYes)
          TipAction(icon = FluidIcons.Close, label = ALERTS_NO, onClick = onNo)
        }
      }
    }
  }
}

/**
 * Accende le notifiche di PampAI, dalla riga in chat e dalle impostazioni: il dialogo di Android, o le impostazioni delle
 * notifiche se il dialogo non può più comparire ([denied], o un no di cui PampAI non sapeva) o non esiste (prima di
 * Android 13). [onAnswer] riceve vero per un sì e falso per un rifiuto. Un dialogo chiuso senza scegliere non è una risposta.
 */
@Composable
internal fun rememberAlertsRequest(denied: Boolean = false, onAnswer: (Boolean) -> Unit): () -> Unit {
  val context = LocalContext.current
  val answer by rememberUpdatedState(onAnswer)
  // Android può ricreare la pagina sotto il suo dialogo.
  var askedAt by rememberSaveable { mutableLongStateOf(0L) }
  var refusedBefore by rememberSaveable { mutableStateOf(false) }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
    // Senza risposta: c'era già un altro dialogo, o la richiesta è stata interrotta.
    val granted = result[Manifest.permission.POST_NOTIFICATIONS] ?: return@rememberLauncherForActivityResult
    val refused = context.refusedAlerts()
    val silent = SystemClock.elapsedRealtime() - askedAt < SILENT_ANSWER_MS && refused == refusedBefore
    when {
      granted -> answer(true)
      silent -> {
        answer(false)
        openAlertsSettings(context)
      }
      refused || refusedBefore -> answer(false)
    }
  }
  return {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || denied || context.hasAlertsPermission()) {
      openAlertsSettings(context)
    } else {
      askedAt = SystemClock.elapsedRealtime()
      refusedBefore = context.refusedAlerts()
      launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }
  }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.hasAlertsPermission(): Boolean =
  checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Android lo dice solo dopo un primo rifiuto e finché può mostrare ancora il dialogo. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.refusedAlerts(): Boolean =
  findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true

/** Le impostazioni delle notifiche di PampAI; se il telefono non ha quella pagina, la scheda dell'app. */
internal fun openAlertsSettings(context: Context) {
  runCatching {
    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
  }.onFailure {
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
  }
}
