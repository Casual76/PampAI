package dev.pampa.pampai.core.assistant.service

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.runtime.ExecutionResult
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import io.mockk.coEvery
import io.mockk.mockk
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** F12.pampai.6d, R8 · Decisione di Alessio (17/12): la risposta «si fa sentire, se sei via da un po'». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplySoundTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val manager = app.getSystemService(NotificationManager::class.java)
  private val store = mockk<PampaiSettingsStore> { coEvery { current() } returns PampaiSettings() }
  private val notifications = AssistantNotifications(app, store)

  @Before fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

  private fun pass(seconds: Long) = passMillis(seconds * 1_000)
  private fun passMillis(millis: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(millis))

  /** `setSilent` mette la notifica nel gruppo «silent», dove suona solo il riassunto che non c'è. */
  private val Notification.muted get() = groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY
  private val Notification.sounds get() = channelId == "aria_risposte" && !muted

  private fun posted(chat: Long) = manager.activeNotifications.single { it.tag == "chat-$chat" }.notification

  private fun reply(chat: Long, sound: Boolean = true): Boolean = runBlocking {
    notifications.showResult(ExecutionResult(chat, "Domanda", "Risposta.", null, false), sound)
    posted(chat).sounds
  }

  private fun importance(id: String) = manager.getNotificationChannel(id)?.importance

  @Test fun nineteenSecondsIsSilent() {
    notifications.appVisible(true)
    notifications.appVisible(false)
    pass(19)
    assertFalse(reply(1))
    assertEquals("aria_risposte", posted(1).channelId)
  }

  @Test fun twentyOneSecondsSounds() {
    notifications.appVisible(true)
    notifications.appVisible(false)
    pass(21)
    assertTrue(reply(1))
  }

  /** Il confine esatto, con il telefono che intanto dorme: il sonno conta. */
  @Test fun soundStartsAtTwentySeconds() {
    notifications.appVisible(false)
    ShadowSystemClock.simulateDeepSleep(Duration.ofMillis(19_900))
    assertFalse(reply(1))
    ShadowSystemClock.simulateDeepSleep(Duration.ofMillis(100))
    assertTrue(reply(2))
  }

  /** R1 · Dopo un suono si torna in PampAI e si esce di nuovo: a 21 secondi dalla nuova uscita si sente. */
  @Test fun newExitAfterSoundSounds() {
    notifications.appVisible(false)
    pass(25)
    assertTrue(reply(1))
    pass(2)
    notifications.appVisible(true)
    pass(4)
    notifications.appVisible(false)
    pass(21)
    assertTrue(reply(2))
  }

  /** Una rotazione o un dialogo con PampAI già via non fanno ripartire il conto; tornare davanti sì. */
  @Test fun onlyReturningResetsTheCount() {
    notifications.appVisible(false)
    pass(15)
    notifications.appVisible(false)
    pass(6)
    assertTrue(reply(1))
    pass(60)
    notifications.appVisible(true)
    notifications.appVisible(false)
    pass(5)
    assertFalse(reply(2))
  }

  @Test fun closeRepliesSoundOnce() {
    notifications.appVisible(false)
    pass(25)
    assertTrue(reply(1))
    pass(3)
    assertFalse("un'altra chat", reply(2))
    assertFalse("la stessa chat", reply(1))
    passMillis(26_900)
    assertFalse("29,9 secondi dopo il suono", reply(2))
    passMillis(100)
    assertTrue("30 secondi dopo", reply(3))
  }

  /** La notifica muta di una chat, aggiornata da una risposta che deve sentirsi: niente «avvisa una volta sola». */
  @Test fun updatedNotificationSoundsToo() {
    notifications.appVisible(false)
    pass(5)
    assertFalse(reply(1))
    pass(20)
    assertTrue(reply(1))
    assertEquals(0, posted(1).flags and Notification.FLAG_ONLY_ALERT_ONCE)
  }

  /** Aria finisce prima dei 20 secondi in una chat e dopo in un'altra: la prima, muta, non consuma il suono. */
  @Test fun silentReplyKeepsTheSound() {
    notifications.appVisible(false)
    pass(19)
    assertFalse(reply(1))
    pass(2)
    assertTrue(reply(2))
  }

  @Test fun errorsFollowTheSameRule() {
    notifications.appVisible(false)
    notifications.showNotStarted("Domanda")
    fun notStarted() = manager.activeNotifications.single { it.tag == null && it.id == AssistantNotifications.RESULT_ID }.notification
    assertFalse(notStarted().sounds)
    pass(21)
    notifications.showNotStarted("Domanda")
    assertTrue(notStarted().sounds)
  }

  /** Rimasta come bolla, la domanda ha la notifica della sua chat: la apre, e se ne va con lei. Senza bolla resta quella di prima. */
  @Test fun notStartedPointsToItsBubble() {
    val main = android.content.ComponentName(app, "dev.pampa.pampai.MainActivity")
    shadowOf(app.packageManager).addActivityIfNotPresent(main)
    shadowOf(app.packageManager).addIntentFilterForActivity(main, android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply {
      addCategory(android.content.Intent.CATEGORY_LAUNCHER)
    })
    notifications.showNotStarted("Domanda", chat = 7)
    val bubble = manager.activeNotifications.single { it.tag == "chat-7" }.notification
    assertTrue(bubble.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().endsWith("È rimasta nella chat: tocca Riprova quando vuoi. Se non la trovi, chiedimelo di nuovo."))
    assertEquals(7L, shadowOf(bubble.contentIntent).savedIntent.getLongExtra(AssistantNotifications.EXTRA_CONVERSATION, -1L))
    notifications.cancelResult(7)
    assertTrue(manager.activeNotifications.none { it.id == AssistantNotifications.RESULT_ID })
    notifications.showNotStarted("Domanda")
    val gone = manager.activeNotifications.single { it.tag == null && it.id == AssistantNotifications.RESULT_ID }.notification
    assertTrue(gone.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().endsWith("riapri Aria e chiedimelo di nuovo."))
    assertFalse(shadowOf(gone.contentIntent).savedIntent.hasExtra(AssistantNotifications.EXTRA_CONVERSATION))
  }

  /** Il pop-up può essere ancora a schermo, e chi non ha mai aperto PampAI non ne è uscito. */
  @Test fun popupRepliesStaySilent() {
    assertFalse(reply(1))
    notifications.appVisible(false)
    pass(60)
    assertFalse(reply(2, sound = false))
    assertTrue("e non consuma il suono", reply(3))
  }

  @Test fun progressIsAlwaysMuted() {
    notifications.appVisible(false)
    pass(60)
    notifications.updateProgress(1)
    val progress = manager.activeNotifications.single { it.id == AssistantNotifications.PROGRESS_ID }.notification
    assertEquals("aria", progress.channelId)
    assertTrue("muto anche se «Aria» è stato alzato a mano", progress.muted)
    assertEquals(NotificationManager.IMPORTANCE_LOW, importance("aria"))
  }

  /** Chi aggiorna PampAI ha già «Aria», basso: resta com'è, e le risposte passano al canale nuovo. */
  @Test fun updateKeepsOldChannel() {
    manager.createNotificationChannel(NotificationChannel("aria", "Aria", NotificationManager.IMPORTANCE_LOW))
    assertTrue(AssistantNotifications.delivered(app))
    notifications.ensureChannel()
    assertEquals(NotificationManager.IMPORTANCE_LOW, importance("aria"))
    assertEquals(NotificationManager.IMPORTANCE_DEFAULT, importance("aria_risposte"))
    assertTrue(AssistantNotifications.delivered(app))
  }

  @Test fun blockedOldChannelStaysRespected() {
    manager.createNotificationChannel(NotificationChannel("aria", "Aria", NotificationManager.IMPORTANCE_NONE))
    assertFalse("prima che nasca il canale nuovo", AssistantNotifications.delivered(app))
    notifications.ensureChannel()
    assertEquals(NotificationManager.IMPORTANCE_NONE, importance("aria"))
    assertEquals(NotificationManager.IMPORTANCE_NONE, importance("aria_risposte"))
    assertFalse(AssistantNotifications.delivered(app))
    assertTrue("il permesso c'è", AssistantNotifications.allowed(app))
  }

  /** Spento «Aria» dopo: muto solo l'avanzamento, le risposte restano. */
  @Test fun laterBlockOnlyMutesProgress() {
    notifications.ensureChannel()
    manager.getNotificationChannel("aria").importance = NotificationManager.IMPORTANCE_NONE
    notifications.ensureChannel()
    assertEquals(NotificationManager.IMPORTANCE_DEFAULT, importance("aria_risposte"))
    assertTrue(AssistantNotifications.delivered(app))
  }
}
