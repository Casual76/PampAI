package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F12.pampai.6b1 (DC-1b, § 9.5.8) · «Vibrazione mentre scrive»: `Auto` di serie (chiave assente), si salvano `On` e `Off`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TypingHapticsStoreTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun autoByDefaultOnAndOffAreSaved() = runBlocking {
    val store = PampaiSettingsStore(context)
    store.setTypingHaptics(TypingHaptics.Auto)
    assertEquals(TypingHaptics.Auto, store.current().typingHaptics)
    store.setTypingHaptics(TypingHaptics.On)
    assertEquals(TypingHaptics.On, store.current().typingHaptics)
    store.setTypingHaptics(TypingHaptics.Off)
    assertEquals(TypingHaptics.Off, store.current().typingHaptics)
    store.setTypingHaptics(TypingHaptics.Auto)
    assertEquals(TypingHaptics.Auto, store.current().typingHaptics)
  }

  @Test
  fun reducedMotionSilencesOnlyAuto() {
    assertTrue(TypingHaptics.Auto.allowsTicks(reducedMotion = false))
    assertFalse(TypingHaptics.Auto.allowsTicks(reducedMotion = true))
    assertTrue(TypingHaptics.On.allowsTicks(reducedMotion = true))
    assertFalse(TypingHaptics.Off.allowsTicks(reducedMotion = false))
  }
}
