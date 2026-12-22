package dev.pampa.pampai.assist

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.MainActivity
import dev.pampa.pampai.feature.assistant.session.DraftHandoff
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** «Apri le chiavi» dal pop-up a telefono bloccato: prima lo sblocco, poi la pagina; senza sblocco non si apre niente. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class SbloccaPrimaActivityTest {

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val keyguard get() = shadowOf(app.getSystemService(KeyguardManager::class.java))
  private val token = DraftHandoffs.put(DraftHandoff(7L, "Bozza di prova", emptyList(), null))

  private fun open(): SbloccaPrimaActivity {
    val verso = Intent(app, MainActivity::class.java).putExtra(DraftHandoffs.EXTRA, token).putExtra(DraftHandoffs.SETTINGS_EXTRA, "chiavi")
    return Robolectric.buildActivity(SbloccaPrimaActivity::class.java, SbloccaPrimaActivity.intent(app, verso)).setup().get()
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

  @Test
  fun onlyPampaiCanOpenIt() {
    assertFalse(app.packageManager.getActivityInfo(ComponentName(app, SbloccaPrimaActivity::class.java), 0).exported)
  }
}
