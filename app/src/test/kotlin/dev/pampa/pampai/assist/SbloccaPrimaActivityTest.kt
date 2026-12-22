package dev.pampa.pampai.assist

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.MainActivity
import dev.pampa.pampai.feature.assistant.session.DraftHandoff
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowKeyguardManager
import org.robolectric.util.ReflectionHelpers

/** «Apri le chiavi» dal pop-up a telefono bloccato: prima lo sblocco, poi la pagina; senza sblocco non si apre niente. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class SbloccaPrimaActivityTest {

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val keyguard get() = shadowOf(app.getSystemService(KeyguardManager::class.java))
  private val token = DraftHandoffs.put(DraftHandoff(7L, "Bozza di prova", emptyList(), null))

  private fun open(): SbloccaPrimaActivity = launch().get()

  private fun launch(): ActivityController<SbloccaPrimaActivity> {
    val verso = Intent(app, MainActivity::class.java).putExtra(DraftHandoffs.EXTRA, token).putExtra(DraftHandoffs.SETTINGS_EXTRA, "chiavi")
    return Robolectric.buildActivity(SbloccaPrimaActivity::class.java, SbloccaPrimaActivity.intent(app, verso)).setup()
      .also { shadowOf(Looper.getMainLooper()).idle() }
  }

  @Test
  fun lockedPhoneOpensNothingUntilUnlocked() {
    keyguard.setKeyguardLocked(true)
    val activity = open()
    assertNull("ancora bloccato: niente si apre", shadowOf(activity).nextStartedActivity)
    assertFalse(activity.isFinishing)
    keyguard.setKeyguardLocked(false)
    shadowOf(Looper.getMainLooper()).idle()
    val aperta = shadowOf(activity).nextStartedActivity
    assertEquals(MainActivity::class.java.name, aperta.component?.className)
    assertEquals("chiavi", aperta.getStringExtra(DraftHandoffs.SETTINGS_EXTRA))
    assertTrue(DraftHandoffs.canClaim(aperta.getStringExtra(DraftHandoffs.EXTRA)!!, 7L))
    assertTrue(activity.isFinishing)
  }

  @Test
  fun givingUpUnlockingDropsTheDraft() {
    keyguard.setKeyguardLocked(true)
    val activity = open()
    keyguard.setKeyguardLocked(true)
    shadowOf(Looper.getMainLooper()).idle()
    assertNull(shadowOf(activity).nextStartedActivity)
    assertTrue(activity.isFinishing)
    assertFalse("la bozza affidata si butta", DraftHandoffs.canClaim(token, 7L))
  }

  @Test
  fun unlockedPhoneOpensAtOnce() {
    keyguard.setKeyguardLocked(false)
    val activity = open()
    assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity?.component?.className)
    assertTrue(activity.isFinishing)
  }

  /** Rifatta da Android mentre chiede lo sblocco: il «no» che arriva a quella vecchia non butta la bozza di quella nuova. */
  @Test
  fun lateRefusalAfterARecreationKeepsTheDraft() {
    keyguard.setKeyguardLocked(true)
    val controller = launch()
    val old: KeyguardManager.KeyguardDismissCallback = ReflectionHelpers.getStaticField(ShadowKeyguardManager::class.java, "callback")
    ReflectionHelpers.setStaticField(ShadowKeyguardManager::class.java, "callback", null)
    controller.recreate()
    shadowOf(Looper.getMainLooper()).idle()
    old.onDismissCancelled()
    assertTrue(DraftHandoffs.canClaim(token, 7L))
    keyguard.setKeyguardLocked(false)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(MainActivity::class.java.name, shadowOf(controller.get()).nextStartedActivity?.component?.className)
  }

  /** Schermo spento senza una risposta, poi il telefono si sblocca per conto suo: tornando davanti apre, non resta li' vuota. */
  @Test
  fun comingBackUnlockedOpens() {
    val controller = stoppedWithoutAnswer()
    keyguard.setKeyguardLocked(false)
    controller.restart().resume()
    assertEquals(MainActivity::class.java.name, shadowOf(controller.get()).nextStartedActivity?.component?.className)
    assertTrue(controller.get().isFinishing)
  }

  /** Lo stesso, ma ancora bloccato: lo sblocco si chiede di nuovo. */
  @Test
  fun comingBackLockedAsksAgain() {
    val controller = stoppedWithoutAnswer()
    controller.restart().resume()
    shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
    assertNull(shadowOf(controller.get()).nextStartedActivity)
    keyguard.setKeyguardLocked(false)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(MainActivity::class.java.name, shadowOf(controller.get()).nextStartedActivity?.component?.className)
  }

  private fun stoppedWithoutAnswer(): ActivityController<SbloccaPrimaActivity> {
    keyguard.setKeyguardLocked(true)
    val controller = launch()
    controller.pause().stop()
    ReflectionHelpers.setStaticField(ShadowKeyguardManager::class.java, "callback", null)
    return controller
  }

  @Test
  fun onlyPampaiCanOpenIt() {
    assertFalse(app.packageManager.getActivityInfo(ComponentName(app, SbloccaPrimaActivity::class.java), 0).exported)
  }
}
