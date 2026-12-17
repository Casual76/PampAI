package dev.pampa.pampai.core.assistant.service

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
      store.setAlertsAnswer(answer)
      assertNull(shown())
      offer.left()
      assertNull("dopo $answer", shown())
    }
  }

  @Test fun ignoredRowComesBackOnce() = runBlocking {
    offer.left()
    offer.left()
    assertEquals("mai vista, mai contata", 0, settings.value.alertsOffers)
    offer.seen("turn-0")
    offer.seen("turn-4")
    assertEquals("resta, nel turno dove si vede", AlertsOffer.Row("turn-4"), shown())
    assertEquals(1, settings.value.alertsOffers)
    offer.left()
    assertEquals("un'altra volta", AlertsOffer.Row(), shown())
    offer.seen("turn-4")
    assertEquals(2, settings.value.alertsOffers)
    offer.left()
    assertNull("poi basta", shown())
    assertNull("ignorarla non è un no", settings.value.alertsAnswer)
  }

  @Test fun permissionEndsTheRow() = runBlocking {
    offer.left()
    offer.refresh()
    assertNotNull(shown())
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    offer.refresh()
    assertNull(shown())
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    offer.refresh()
    assertNull("spente di nuovo: serve un'altra uscita", shown())
  }

  /** R8 · Spento solo il canale delle risposte: gli avvisi promessi non arriverebbero, e la riga lo chiede. */
  @Test fun blockedRepliesChannelOffersToo() = runBlocking {
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    manager.createNotificationChannel(NotificationChannel(AssistantNotifications.REPLIES_CHANNEL_ID, "Risposte", NotificationManager.IMPORTANCE_NONE))
    offer.left()
    assertNotNull(shown())
  }

  /** Il DataStore vero: un'istanza nuova, come dopo un riavvio, ritrova il «No» e il conto. */
  @Test fun noSurvivesRestart() = runBlocking {
    val disk = PampaiSettingsStore(app)
    val before = disk.current()
    val first = AlertsOffer(app, disk)
    first.left()
    assertNotNull(first.row.first())
    first.seen("turn-0")
    disk.setAlertsAnswer(AlertsAnswer.No)
    val restarted = AlertsOffer(app, PampaiSettingsStore(app))
    restarted.left()
    assertNull(restarted.row.first())
    assertEquals(before.copy(alertsAnswer = AlertsAnswer.No, alertsOffers = 1), PampaiSettingsStore(app).current())
  }
}
