package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto

@Stable
internal class PhotoNotificationsState(
  val enabled: Boolean,
  val requestOrOpen: () -> Unit,
)

/**
 * Stato vivo delle notifiche per le conferme delle modifiche foto (`NotificheFoto`), condiviso tra
 * «Impostazioni → Modifica delle foto» e «App che usano PampAI»:
 * - va invocato fuori da `LazyColumn` / `FluidScreen`, così scorrimento e ricomposizione non smontano launcher e stato;
 * - controlla permesso Android 13+, notifiche app e canale `pampai_assist_photo_confirm`;
 * - chiede `POST_NOTIFICATIONS` con `RequestMultiplePermissions` (distinguendo Indietro / `grantResults` vuoto dal
 *   rifiuto esplicito), conserva `permanentlyDenied` con `rememberSaveable` attraverso rotazioni, non apre mai di
 *   colpo le Impostazioni dalla callback e apre le impostazioni solo su tocco esplicito quando il prompt non può più
 *   comparire o il canale/app è spento;
 * - ricontrolla automaticamente ad ogni `Lifecycle.Event.ON_RESUME`.
 */
@Composable
internal fun rememberPhotoNotificationsState(): PhotoNotificationsState {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var enabled by remember(context) { mutableStateOf(NotificheFoto.attive(context)) }
  var permanentlyDenied by rememberSaveable { mutableStateOf(false) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { result ->
    enabled = NotificheFoto.attive(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (NotificheFoto.haPermesso(context)) {
        permanentlyDenied = false
      } else if (Manifest.permission.POST_NOTIFICATIONS in result) {
        // Mai aprire di colpo le Impostazioni qui: su 1° rifiuto esplicito (`rationale == true`) il tocco successivo
        // ripropone il 2° prompt nativo OS; su 2° rifiuto o `USER_FIXED` (`rationale == false`) il tocco esplicito
        // successivo aprirà le Impostazioni di sistema. Su `result` vuoto (Indietro/interruzione) lo stato non cambia.
        val rationale = context.findActivity()
          ?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
        permanentlyDenied = !rationale
      }
    }
  }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        enabled = NotificheFoto.attive(context)
        if (NotificheFoto.haPermesso(context)) {
          permanentlyDenied = false
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val action = remember(context, permissionLauncher, permanentlyDenied) {
    {
      val status = NotificheFoto.stato(context)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.permesso && !permanentlyDenied) {
        runCatching {
          permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }.onFailure {
          NotificheFoto.apriImpostazioni(context)
        }
      } else {
        NotificheFoto.apriImpostazioni(context)
      }
      enabled = NotificheFoto.attive(context)
    }
  }

  return PhotoNotificationsState(enabled = enabled, requestOrOpen = action)
}

@Composable
internal fun PhotoNotificationsBanner(
  notifications: PhotoNotificationsState,
  modifier: Modifier = Modifier,
  glass: Boolean = true,
) {
  if (notifications.enabled) return
  FluidInlineMessage(
    title = "Notifiche spente",
    message = NotificheFoto.AVVISO_NOTIFICHE,
    tone = FluidTone.Warning,
    action = NotificheFoto.AZIONE_NOTIFICHE,
    onClick = notifications.requestOrOpen,
    glass = glass,
    modifier = modifier.testTag("photo-notifications-banner"),
  )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
