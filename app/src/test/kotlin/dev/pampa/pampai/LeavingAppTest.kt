package dev.pampa.pampai

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import dev.pampa.pampai.assist.AssistTestApp
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.OnScreen
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
  private val onScreen = OnScreen()
  private val offer = mockk<AlertsOffer>(relaxed = true)
  private val assistant = mockk<AssistantRuntime>(relaxed = true) {
    every { chatAnswering } answers { answering }
    every { scope } returns CoroutineScope(Dispatchers.Unconfined)
    every { appInForeground } answers { onScreen.any }
    every { appShown(any(), any()) } answers { onScreen.set(firstArg(), secondArg()) }
  }
  private val controller = Robolectric.buildActivity(MainActivity::class.java)
  private val activity = controller.get()

  private var usable = true

  private val gate = PermissionGate(activity)

  private fun wire(activity: MainActivity) {
    activity.dataStartup = mockk { every { usable } answers { this@LeavingAppTest.usable } }
    activity.runtime = dagger.Lazy { assistant }
    activity.permissions = gate
    activity.alertsOffer = offer
  }

  @Before fun open() {
    wire(activity)
    controller.start().resume()
  }

  private fun offers(times: Int) {
    coVerify(exactly = times) { offer.left(true) }
    coVerify(exactly = times) { offer.left(any()) }
  }

  @Test fun homeDuringReplyOffers() {
    controller.pause().stop()
    offers(1)
  }

  /** Non chiede niente, ma è un'uscita: una riga già vista finisce. */
  @Test fun homeWithoutRepliesOnlyEndsRow() {
    answering = false
    controller.pause().stop()
    coVerify(exactly = 1) { offer.left(false) }
    coVerify(exactly = 0) { offer.left(true) }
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

  /** Un foglio che ne apre un altro appena risponde: anche il secondo non è un'uscita. */
  @Test fun secondPickerDoesNotEither() {
    val registry = activity.activityResultRegistry
    val second = registry.register("second", ActivityResultContracts.OpenMultipleDocuments()) {}
    val first = registry.register("first", ActivityResultContracts.GetContent()) { second.launch(arrayOf("*/*")) }
    first.launch("image/*")
    val sent = shadowOf(activity).peekNextStartedActivityForResult()
    shadowOf(activity).receiveResult(sent.intent, android.app.Activity.RESULT_CANCELED, null)
    controller.pause().stop()
    offers(0)
  }

  /**
   * PampAI chiusa con Indietro e riaperta subito, o riaperta da fuori con `CLEAR_TASK`: per un attimo le Activity sono due, e la
   * vecchia si ferma dopo che la nuova è partita. In PampAI si è ancora: né uscita né notifiche, e i permessi si chiedono.
   */
  @Test fun oldActivityStopsAfterNew() {
    val next = Robolectric.buildActivity(MainActivity::class.java).also { wire(it.get()) }
    controller.pause()
    next.start().resume()
    controller.stop()
    assertTrue(onScreen.any)
    assertTrue(gate.handlerAttached)
    offers(0)
    verify(exactly = 0) { assistant.alertsTurnedOn() }
    next.pause().stop()
    assertFalse(onScreen.any)
    assertFalse(gate.handlerAttached)
    offers(1)
  }

  @Test fun destroyedWithoutStopIsGone() {
    controller.destroy()
    assertFalse(onScreen.any)
    assertFalse(gate.handlerAttached)
  }

  /** Già dalla pausa: quello che finisce prima dell'arresto deve avere il suo avviso. Ma non è ancora un'uscita. */
  @Test fun pausedIsNoLongerInFront() {
    controller.pause()
    assertFalse(onScreen.any)
    offers(0)
    controller.resume()
    assertTrue(onScreen.any)
  }

  @Test fun returningIsInFrontAgain() {
    controller.pause().stop()
    assertFalse(onScreen.any)
    controller.restart().start().resume()
    assertTrue(onScreen.any)
  }

  /** Con i dati non ancora pronti il runtime non si crea: leggerebbe il database. */
  @Test fun unreadyDataDoesNothing() {
    usable = false
    activity.runtime = dagger.Lazy { error("runtime creato") }
    controller.pause().stop()
    offers(0)
  }

  /** R4 · Notifiche accese dalle impostazioni di PampAI e poi subito Home: l'avanzamento si rimanda uscendo. */
  @Test fun leavingRenewsProgress() {
    controller.pause().stop()
    verify(exactly = 1) { assistant.alertsTurnedOn() }
  }

  @Test fun openingLinkIsLeaving() {
    activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.invalid")))
    controller.pause().stop()
    offers(1)
  }
}
