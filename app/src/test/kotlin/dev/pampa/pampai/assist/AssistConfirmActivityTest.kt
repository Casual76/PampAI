package dev.pampa.pampai.assist

import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationPresenter
import dev.pampa.pampai.core.assistant.assist.AssistPendingConfirmation
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * F12.pampai.4d (P-02) · La finestra del sì sopra l'app che chiede ([AssistConfirmActivity]), i tasti della notifica
 * ([AssistConfirmActionReceiver]) e il ripiego della notifica ([AndroidAssistConfirmationPresenter]). Il broker e' quello
 * vero; tutto gira sul filo principale di Robolectric (la domanda in `runBlocking`, la finestra coi suoi controller).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class AssistConfirmActivityTest {

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()

  /** L'ospite concede sempre l'attesa del sì, e conta le attese chiuse. */
  private class GrantingSink : AiAssistSink {
    val done = AtomicInteger()

    @Deprecated("non usato")
    override fun status(line: String, app: String?) = Unit
    override fun text(delta: String) = Unit
    override fun receipt(receipt: AiAssistReceipt) = Unit
    override fun awaitingConfirmation(): Boolean = true
    override fun confirmationDone() {
      done.incrementAndGet()
    }
  }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  /** Una domanda che chiede il sì al [broker], avviata sul filo principale; torna quando la richiesta e' attiva. */
  private suspend fun CoroutineScope.ask(
    broker: AssistConfirmationBroker,
    shown: () -> List<AssistPendingConfirmation>,
  ): Pair<Deferred<ConfirmationOutcome>, AssistPendingConfirmation> {
    val before = shown().size
    val asked = async { broker.ask(GrantingSink(), MAIL, MAIL_LABEL, "mail_crea_bozza", TITLE, DETAIL) }
    var spins = 0
    while (shown().size == before && spins++ < 1_000) yield()
    return asked to shown().last()
  }

  private fun open(intent: Intent): ActivityController<AssistConfirmActivity> =
    Robolectric.buildActivity(AssistConfirmActivity::class.java, intent).create().start().resume()

  @Test
  fun confirmClickResolvesAndCloses() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    val dialog = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
    assertTrue(dialog.isShowing)
    assertEquals("$MAIL_LABEL: conferma", shadowOf(dialog).title.toString())
    val message = shadowOf(dialog).message.toString()
    assertTrue(message, message.contains(TITLE) && message.contains(DETAIL))
    // La finestra si vede: il ripiego della notifica non parte.
    delay(400)
    assertTrue("vista: niente notifica", app.confirmPresenter.fallbacks.isEmpty())
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    idle()
    assertTrue(controller.get().isFinishing)
    assertEquals(ConfirmationOutcome.CONFIRMED, asked.await())
    assertNull(app.confirmations.active.value)
  }

  @Test
  fun cancelClickResolvesNo() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    (ShadowAlertDialog.getLatestAlertDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
    idle()
    assertTrue(controller.get().isFinishing)
    assertEquals(ConfirmationOutcome.REJECTED, asked.await())
  }

  @Test
  fun badOrReusedTokenClosesAtOnce() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val bad = listOf(
      Intent(app, AssistConfirmActivity::class.java),
      AssistConfirmActivity.intent(app, request.id, "gettone-sbagliato"),
      AssistConfirmActivity.intent(app, request.id + 1, request.token),
    )
    bad.forEach { intent ->
      val activity = Robolectric.buildActivity(AssistConfirmActivity::class.java, intent).create().get()
      assertTrue("si chiude subito", activity.isFinishing)
      assertNull("non mostra niente", ShadowAlertDialog.getLatestAlertDialog())
    }
    assertNotNull("la richiesta e' ancora li'", app.confirmations.active.value)
    assertTrue(app.confirmations.resolve(request.id, request.token, false))
    assertEquals(ConfirmationOutcome.REJECTED, asked.await())
    val reused = Robolectric.buildActivity(AssistConfirmActivity::class.java, AssistConfirmActivity.intent(app, request.id, request.token)).create().get()
    assertTrue("un gettone gia' usato non apre niente", reused.isFinishing)
    assertNull(ShadowAlertDialog.getLatestAlertDialog())
  }

  @Test
  fun notificationAnswerClosesWindow() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    assertFalse(controller.get().isFinishing)
    AssistConfirmActionReceiver().onReceive(app, AssistConfirmActionReceiver.intent(app, request.id, request.token, confirmed = true))
    assertEquals(ConfirmationOutcome.CONFIRMED, asked.await())
    idle()
    assertTrue("decisa dalla notifica: la finestra se ne va", controller.get().isFinishing)
  }

  @Test
  fun receiverNeedsValidIdAndToken() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val receiver = AssistConfirmActionReceiver()
    receiver.onReceive(app, AssistConfirmActionReceiver.intent(app, request.id, "gettone-sbagliato", confirmed = true))
    receiver.onReceive(app, AssistConfirmActionReceiver.intent(app, request.id + 1, request.token, confirmed = true))
    receiver.onReceive(app, Intent(app, AssistConfirmActionReceiver::class.java))
    receiver.onReceive(app, null)
    assertFalse("niente deciso", asked.isCompleted)
    assertNotNull(app.confirmations.active.value)
    receiver.onReceive(app, AssistConfirmActionReceiver.intent(app, request.id, request.token, confirmed = false))
    assertEquals(ConfirmationOutcome.REJECTED, asked.await())
    assertFalse("una volta sola", app.confirmations.resolve(request.id, request.token, true))
  }

  @Test
  fun fallbackNotificationAndDismiss() = runBlocking {
    val presenter = AndroidAssistConfirmationPresenter(app)
    val broker = AssistConfirmationBroker(presenter, 10_000L, 100L)
    val shown = mutableListOf<AssistPendingConfirmation>()
    val asked = async { broker.ask(GrantingSink(), MAIL, MAIL_LABEL, "mail_crea_bozza", TITLE, DETAIL) }
    yield()
    broker.active.value?.let { shown += it }
    val request = shown.single()
    // La finestra (bloccata in Robolectric: nessuno la mostra) con l'id e il gettone e basta.
    val started = shadowOf(app).nextStartedActivity
    assertEquals(AssistConfirmActivity::class.java.name, started.component?.className)
    assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    assertEquals(setOf(AssistConfirmActivity.EXTRA_ID, AssistConfirmActivity.EXTRA_TOKEN), started.extras!!.keySet())
    delay(400)
    val manager = app.getSystemService(NotificationManager::class.java)
    val channel = manager.getNotificationChannel(AndroidAssistConfirmationPresenter.CHANNEL_ID)
    assertNotNull(channel)
    assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    val posted = shadowOf(manager).allNotifications
    assertEquals(1, posted.size)
    val notification = posted.single()
    assertEquals(AndroidAssistConfirmationPresenter.CHANNEL_ID, notification.channelId)
    assertEquals(listOf("Conferma", "Annulla"), notification.actions.map { it.title.toString() })
    notification.actions.forEach { action ->
      val saved = shadowOf(action.actionIntent).savedIntent
      assertEquals(AssistConfirmActionReceiver::class.java.name, saved.component?.className)
      assertEquals(
        "SEC-35: solo id, gettone e scelta",
        setOf(AssistConfirmActionReceiver.EXTRA_ID, AssistConfirmActionReceiver.EXTRA_TOKEN, AssistConfirmActionReceiver.EXTRA_CONFIRMED),
        saved.extras!!.keySet(),
      )
    }
    val content = shadowOf(notification.contentIntent).savedIntent
    assertEquals(AssistConfirmActivity::class.java.name, content.component?.className)
    assertEquals(setOf(AssistConfirmActivity.EXTRA_ID, AssistConfirmActivity.EXTRA_TOKEN), content.extras!!.keySet())
    assertTrue(broker.resolve(request.id, request.token, true))
    assertEquals(ConfirmationOutcome.CONFIRMED, asked.await())
    assertTrue("via la notifica", shadowOf(manager).allNotifications.isEmpty())
  }

  @Test
  fun confirmComponentsNotExported() {
    val pm = app.packageManager
    val activity = pm.getActivityInfo(ComponentName(app, AssistConfirmActivity::class.java), 0)
    assertFalse(activity.exported)
    assertTrue("fuori dai recenti", activity.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    assertTrue("senza storia", activity.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
    val receiver = pm.getReceiverInfo(ComponentName(app, AssistConfirmActionReceiver::class.java), 0)
    assertFalse(receiver.exported)
    val found = pm.queryIntentActivities(Intent("dev.prova.QUALUNQUE").setPackage(app.packageName), 0)
    assertTrue(found.none { it.activityInfo.name == AssistConfirmActivity::class.java.name })
  }

  @Test
  fun rotationKeepsDialogAndTapjackingGuard() = runBlocking {
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    val first = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
    assertTrue("N-6: difesa tapjacking sul sì", first.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured)
    assertFalse("N-3: tocco fuori non annulla", shadowOf(first).isCancelableOnTouchOutside)

    val turned = Configuration(controller.get().resources.configuration).apply {
      orientation = Configuration.ORIENTATION_LANDSCAPE
    }
    controller.configurationChange(turned)
    idle()
    assertFalse("N1: la finestra sopravvive alla rotazione", controller.get().isFinishing)
    assertTrue("la rotazione non apre la notifica di ripiego", app.confirmPresenter.fallbacks.isEmpty())
    val rotated = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
    assertTrue(rotated.isShowing)
    rotated.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    idle()
    assertEquals(ConfirmationOutcome.CONFIRMED, asked.await())
  }

  @Test
  fun homeReopensFallbackAndSwipeRejects() = runBlocking {
    // 1) Tasto Home (onStop senza cambio configurazione) -> riapre il ripiego notifica (N-3).
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    assertTrue(app.confirmPresenter.fallbacks.isEmpty())
    controller.pause().stop()
    idle()
    assertEquals("N-3: Home ripropone la notifica di ripiego", listOf(request.id), app.confirmPresenter.fallbacks.map { it.id })
    assertTrue(app.confirmations.resolve(request.id, request.token, false))
    assertEquals(ConfirmationOutcome.REJECTED, asked.await())

    // 2) Swipe-to-dismiss sulla notifica reale (deleteIntent) -> risolve REJECTED subito (N4).
    val presenter = AndroidAssistConfirmationPresenter(app)
    val broker = AssistConfirmationBroker(presenter, 10_000L, 60L)
    val asked2 = async { broker.ask(GrantingSink(), MAIL, MAIL_LABEL, "mail_crea_bozza", TITLE, DETAIL) }
    yield()
    val req2 = broker.active.value!!
    delay(250)
    val manager = app.getSystemService(NotificationManager::class.java)
    val notif = shadowOf(manager).allNotifications.single()
    assertNotNull("N4: deleteIntent presente", notif.deleteIntent)
    val deleteSaved = shadowOf(notif.deleteIntent).savedIntent
    assertEquals(AssistConfirmActionReceiver::class.java.name, deleteSaved.component?.className)
    assertFalse(deleteSaved.getBooleanExtra(AssistConfirmActionReceiver.EXTRA_CONFIRMED, true))
    assertTrue(broker.resolve(req2.id, req2.token, false))
    assertEquals(ConfirmationOutcome.REJECTED, asked2.await())
    assertTrue(shadowOf(manager).allNotifications.isEmpty())
  }

  @Test
  fun backCancelsAndDisabledNotifRejects() = runBlocking {
    // 1) Tasto Indietro (dialog.cancel) -> REJECTED.
    val (asked, request) = ask(app.confirmations) { app.confirmPresenter.presented }
    val controller = open(AssistConfirmActivity.intent(app, request.id, request.token))
    (ShadowAlertDialog.getLatestAlertDialog() as AlertDialog).cancel()
    idle()
    assertTrue(controller.get().isFinishing)
    assertEquals(ConfirmationOutcome.REJECTED, asked.await())

    // 2) Finestra bloccata (BAL) + notifiche spente -> rifiuto rapido senza attendere 10 s (N-4).
    var fallbackCalled = false
    val silent = object : AssistConfirmationPresenter {
      override fun present(request: AssistPendingConfirmation, onShown: () -> Unit) = Unit
      override fun notificationsEnabled(): Boolean = false
      override fun showFallbackNotification(request: AssistPendingConfirmation) {
        fallbackCalled = true
      }
      override fun dismiss(request: AssistPendingConfirmation) = Unit
    }
    val broker = AssistConfirmationBroker(silent, timeoutMillis = 10_000L, fallbackDelayMillis = 40L)
    val started = System.nanoTime()
    val outcome = broker.ask(GrantingSink(), MAIL, MAIL_LABEL, "mail_crea_bozza", TITLE, DETAIL)
    val elapsedMs = (System.nanoTime() - started) / 1_000_000L
    assertEquals(ConfirmationOutcome.REJECTED, outcome)
    assertFalse("con notifiche spente non tenta notify", fallbackCalled)
    assertTrue("rifiuto rapido (${elapsedMs}ms < 2000ms)", elapsedMs < 2_000L)
  }

  private companion object {
    const val MAIL = "dev.pampa.mail.debug"
    const val MAIL_LABEL = "Pampa Mail"
    const val TITLE = "Crea bozza: Riunione"
    const val DETAIL = "A: anna@example.invalid"
  }
}
