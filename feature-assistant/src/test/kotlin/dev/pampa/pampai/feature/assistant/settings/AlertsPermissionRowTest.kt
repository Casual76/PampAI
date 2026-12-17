package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** F12.pampai.6d · La riga «Notifiche» nella pagina dei permessi: lo stato vero di Android e il tasto giusto. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AlertsPermissionRowTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val app: Application get() = ApplicationProvider.getApplicationContext()
  private val permission = Manifest.permission.POST_NOTIFICATIONS
  private var settings by mutableStateOf(PampaiSettings())
  private var asked = 0
  private var reply: () -> Boolean = { false }

  private fun show() {
    val registry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
        asked++
        dispatchResult(requestCode, mapOf(permission to reply()))
      }
    }
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
          Box(Modifier.verticalScroll(rememberScrollState())) {
            PermissionsSection(settings, onAlertsDenied = { settings = settings.copy(alertsAnswer = AlertsAnswer.Denied) })
          }
        }
      }
    }
  }

  /** R7 · A cosa serve davvero il permesso. */
  private fun row(state: String) = rule.onNodeWithText("$state · Per le risposte di Aria, le conferme e i promemoria.", substring = true)

  @Test fun allowAsksAndroid() {
    show()
    row("Spente").assertIsDisplayed()
    reply = { shadowOf(app).grantPermissions(permission); true }
    row("Spente").performClick()
    assertEquals(1, asked)
    // Chiuso il dialogo, l'Activity torna davanti.
    rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    row("Attive").assertIsDisplayed()
    rule.onNodeWithText("Apri le impostazioni", substring = true).performClick()
    assertEquals(1, asked)
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity.action)
  }

  @Test fun refusalLeadsToAndroidSettings() {
    show()
    reply = { shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, true); false }
    row("Spente").performClick()
    assertEquals(AlertsAnswer.Denied, settings.alertsAnswer)
    assertNull(shadowOf(app).nextStartedActivity)
    rule.onNodeWithText("Apri le impostazioni", substring = true).assertIsDisplayed().performClick()
    assertEquals("nessun secondo dialogo", 1, asked)
    val opened = shadowOf(app).nextStartedActivity
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.action)
    assertEquals(app.packageName, opened.getStringExtra(Settings.EXTRA_APP_PACKAGE))
  }

  /** Il «No» in chat non è un rifiuto di Android: da qui il dialogo si può ancora chiedere. */
  @Test fun noInChatStillAllowsDialog() {
    settings = PampaiSettings(alertsAnswer = AlertsAnswer.No)
    show()
    row("Spente").performClick()
    assertEquals(1, asked)
  }

  @Test fun rowFollowsAndroidOnReturn() {
    show()
    row("Spente").assertIsDisplayed()
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    shadowOf(app).grantPermissions(permission)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    row("Attive").assertIsDisplayed()
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    shadowOf(app).denyPermissions(permission)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    row("Spente").assertIsDisplayed()
  }

  /** R7, R8 · Spento solo il canale delle risposte: conferme e promemoria arrivano ancora, e la riga non dice «Spente». */
  @Test fun blockedRepliesChannelIsTold() {
    shadowOf(app).grantPermissions(permission)
    app.getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel("aria_risposte", "Risposte di Aria", NotificationManager.IMPORTANCE_NONE))
    show()
    rule.onNodeWithText("Attive · Gli avvisi delle risposte sono spenti nelle impostazioni di Android.", substring = true).assertIsDisplayed()
  }

  /** R2 · Anche «Consenti» apre sempre qualcosa. */
  @Test fun silentRefusalOpensSettings() {
    show()
    reply = { ShadowSystemClock.advanceBy(Duration.ofMillis(700)); false }
    row("Spente").performClick()
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity?.action)
    assertNull(settings.alertsAnswer)
  }

  @Test fun repliesSwitchedOffIsTold() {
    shadowOf(app).grantPermissions(permission)
    settings = PampaiSettings(replyNotifications = false)
    show()
    rule.onNodeWithText("Gli avvisi delle risposte sono spenti", substring = true).assertIsDisplayed()
  }

  @Test fun twoNamesAreDistinct() {
    show()
    row("Spente").assertIsDisplayed()
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage(File(it, "avvisi-permessi.png").absolutePath) }
    rule.onNodeWithText("Notifiche delle altre app e musica", substring = true).performScrollTo().assertIsDisplayed()
  }
}
