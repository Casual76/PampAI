package dev.pampa.pampai.core.assistant.service

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.runtime.PageId
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** F12.pampai.6d · Quando c'è la riga «Vuoi che ti avvisi quando ho finito?», e quando non torna più. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertsOfferTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val settings = MutableStateFlow(PampaiSettings())
  private val store = mockk<PampaiSettingsStore>().also { store ->
    every { store.settings } returns settings
    coEvery { store.setAlertsAnswer(any()) } answers { settings.value = settings.value.copy(alertsAnswer = firstArg()) }
    coEvery { store.countAlertsOffer() } answers { settings.value = settings.value.copy(alertsOffers = settings.value.alertsOffers + 1) }
  }
  private val offer = AlertsOffer(app, store)
  private val manager = app.getSystemService(NotificationManager::class.java)
  private val chat = PageId(1, null)

  private suspend fun shown() = offer.row.first()

  @Test fun leavingWithoutPermissionOffers() = runBlocking {
    assertNull(shown())
    offer.left()
    assertEquals(AlertsOffer.Row(), shown())
  }

  @Test fun permissionAlreadyGivenNeverOffers() = runBlocking {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    offer.left()
    assertNull(shown())
  }

  @Test fun silencedAppOffersToo() = runBlocking {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    shadowOf(manager).setNotificationsEnabled(false)
    offer.left()
    assertNotNull(shown())
  }

  @Test @Config(sdk = [31]) fun beforeAndroid13OnlyIfSilenced() = runBlocking {
    offer.left()
    assertNull("accese di serie", shown())
    shadowOf(manager).setNotificationsEnabled(false)
    offer.left()
    assertNotNull(shown())
  }

  @Test fun repliesSwitchedOffNeverOffer() = runBlocking {
    settings.value = PampaiSettings(replyNotifications = false)
    offer.left()
    assertNull(shown())
    settings.value = PampaiSettings()
    assertNull("riaccenderle non la fa nascere", shown())
    offer.left()
    assertNotNull(shown())
    settings.value = PampaiSettings(replyNotifications = false)
    assertNull("spente con la riga a schermo", shown())
  }

  @Test fun anyAnswerIsForever() = runBlocking {
    AlertsAnswer.entries.forEach { answer ->
      settings.value = PampaiSettings()
      offer.left()
      offer.answer(answer)
      assertNull(shown())
      offer.left()
      assertNull("dopo $answer", shown())
      assertEquals(answer, settings.value.alertsAnswer)
    }
  }

  @Test fun ignoredRowComesBackOnce() = runBlocking {
    offer.left()
    offer.opened(chat)
    offer.seen(chat, "turn-0")
    offer.seen(chat, "turn-0")
    offer.left()
    assertEquals("resta finché la chat è aperta", AlertsOffer.Row(chat, "turn-0"), shown())
    assertEquals(1, settings.value.alertsOffers)
    offer.opened(PageId(2, null))
    assertNull("un'altra chat", shown())
    assertNull("ignorarla non è un no", settings.value.alertsAnswer)
    offer.left()
    offer.seen(PageId(2, null), "turn-0")
    assertNotNull("un'altra volta", shown())
    offer.opened(chat)
    offer.left()
    assertNull("poi basta", shown())
    assertEquals(2, settings.value.alertsOffers)
  }

  @Test fun unseenRowWaitsForTheOpenChat() = runBlocking {
    offer.left()
    offer.opened(PageId(2, null))
    assertNotNull(shown())
    assertEquals(0, settings.value.alertsOffers)
  }

  @Test fun newChatKeepsRowWhenSaved() = runBlocking {
    offer.left()
    offer.seen(PageId(-7, null), "pagina-nuova")
    offer.opened(PageId(40, -7))
    offer.opened(PageId(40, 40))
    assertNotNull("la stessa chat, ora in Room", shown())
  }

  @Test fun permissionArrivesOnce() = runBlocking {
    offer.left()
    assertFalse(offer.refresh())
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    assertTrue("appena acceso", offer.refresh())
    assertNull(shown())
    assertFalse(offer.refresh())
  }

  /** Il DataStore vero: un'istanza nuova, come dopo un riavvio, ritrova il «No» e il conto. */
  @Test fun noSurvivesRestart() = runBlocking {
    val disk = PampaiSettingsStore(app)
    val before = disk.current()
    val first = AlertsOffer(app, disk)
    first.left()
    assertNotNull(first.row.first())
    first.seen(chat, "turn-0")
    first.answer(AlertsAnswer.No)
    val restarted = AlertsOffer(app, PampaiSettingsStore(app))
    restarted.left()
    assertNull(restarted.row.first())
    assertEquals(before.copy(alertsAnswer = AlertsAnswer.No, alertsOffers = 1), PampaiSettingsStore(app).current())
  }

  @Test fun blockedChannelIsNotDelivered() {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    assertTrue(AssistantNotifications.delivered(app))
    manager.createNotificationChannel(NotificationChannel(AssistantNotifications.CHANNEL_ID, "Aria", NotificationManager.IMPORTANCE_NONE))
    assertFalse(AssistantNotifications.delivered(app))
    assertTrue("il permesso c'è", AssistantNotifications.allowed(app))
  }
}
