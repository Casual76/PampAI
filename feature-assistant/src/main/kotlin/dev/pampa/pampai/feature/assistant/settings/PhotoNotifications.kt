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
 * - controlla permesso Android 13+, notifiche app e canale `pampai_assist_photo_confirm`;
 * - chiede `POST_NOTIFICATIONS` dove possibile o apre le impostazioni del canale / dell'app;
 * - ricontrolla automaticamente ad ogni `Lifecycle.Event.ON_RESUME`.
 */
@Composable
internal fun rememberPhotoNotificationsState(): PhotoNotificationsState {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var enabled by remember(context) { mutableStateOf(NotificheFoto.attive(context)) }
  var askedOnce by remember { mutableStateOf(false) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ ->
    val nowEnabled = NotificheFoto.attive(context)
    enabled = nowEnabled
    if (!nowEnabled) {
      askedOnce = true
      val activity = context.findActivity()
      val canAskAgain = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
      if (!canAskAgain) {
        NotificheFoto.apriImpostazioni(context)
      }
    }
  }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        enabled = NotificheFoto.attive(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val action = remember(context, permissionLauncher, askedOnce) {
    {
      val status = NotificheFoto.stato(context)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.permesso && !askedOnce) {
        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
) {
  if (notifications.enabled) return
  FluidInlineMessage(
    title = "Notifiche spente",
    message = NotificheFoto.AVVISO_NOTIFICHE,
    tone = FluidTone.Warning,
    action = NotificheFoto.AZIONE_NOTIFICHE,
    onClick = notifications.requestOrOpen,
    glass = true,
    modifier = modifier.testTag("photo-notifications-banner"),
  )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
