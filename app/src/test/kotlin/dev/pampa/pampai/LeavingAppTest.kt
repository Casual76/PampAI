package dev.pampa.pampai

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import dev.pampa.pampai.assist.AssistTestApp
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * F12.pampai.6d · Cosa vale come «sei uscito da PampAI mentre Aria risponde», sulla [MainActivity] vera. Niente `onCreate`
 * (vorrebbe il grafo di Hilt): i campi si danno a mano e si muove solo il ciclo di vita.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class LeavingAppTest {
  private var answering = true
  private val offer = mockk<AlertsOffer>(relaxed = true)
  private val assistant = mockk<AssistantRuntime>(relaxed = true) {
    every { chatAnswering } answers { answering }
    every { scope } returns CoroutineScope(Dispatchers.Unconfined)
  }
  private val controller = Robolectric.buildActivity(MainActivity::class.java)
  private val activity = controller.get()

  @Before fun open() {
    activity.dataStartup = mockk { every { usable } returns true }
    activity.runtime = dagger.Lazy { assistant }
    activity.permissions = PermissionGate(activity)
    activity.alertsOffer = offer
    controller.start().resume()
  }

  private fun offers(times: Int) = coVerify(exactly = times) { offer.left() }

  @Test fun homeDuringReplyOffers() {
    controller.pause().stop()
    offers(1)
  }

  @Test fun homeWithoutRepliesDoesNot() {
    answering = false
    controller.pause().stop()
    offers(0)
  }

  @Test fun rotationDoesNot() {
    ReflectionHelpers.setField(activity, "mChangingConfigurations", true)
    controller.pause().stop()
    offers(0)
  }

  /** Il dialogo dei permessi e il pop-up di Aria stanno sopra: l'Activity va in pausa e resta visibile. */
  @Test fun dialogOnTopDoesNot() {
    controller.pause().resume()
    offers(0)
  }

  /** Se il telefono copre tutto lo schermo con il dialogo dei permessi, `onStop` arriva lo stesso. */
  @Test fun permissionInProgressDoesNot() {
    ReflectionHelpers.setField(activity, "pendingPermissionId", 7L)
    controller.pause().stop()
    offers(0)
  }

  @Test fun filePickerDoesNotThenHomeDoes() {
    val picker = activity.activityResultRegistry.register("file", ActivityResultContracts.OpenMultipleDocuments()) {}
    picker.launch(arrayOf("*/*"))
    controller.pause().stop()
    offers(0)
    val sent = shadowOf(activity).peekNextStartedActivityForResult()
    controller.restart()
    shadowOf(activity).receiveResult(sent.intent, android.app.Activity.RESULT_CANCELED, null)
    controller.resume().pause().stop()
    offers(1)
  }

  @Test fun openingLinkIsLeaving() {
    activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.invalid")))
    controller.pause().stop()
    offers(1)
  }
}
