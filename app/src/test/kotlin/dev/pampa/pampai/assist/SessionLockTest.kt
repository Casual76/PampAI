package dev.pampa.pampai.assist

import android.app.Application
import android.app.KeyguardManager
import android.graphics.Bitmap
import android.service.voice.VoiceInteractionSession
import androidx.test.core.app.ApplicationProvider
import dagger.Lazy
import dagger.hilt.internal.GeneratedComponent
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.startup.DataStartup
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Le porte della sessione senza Hilt e senza archivio: l'avvio dei dati non e' ancora pronto, lo schermo e' quello vero. */
class SessionLockApp : Application(), GeneratedComponent, SessionEntryPoint {
  private val store = ScreenContextStore()
  private val startup = mockk<DataStartup> { every { usable } returns false }
  override fun dataStartup(): DataStartup = startup
  override fun screen(): ScreenContextStore = store
  override fun runtime(): Lazy<AssistantRuntime> = never()
  override fun conversations(): Lazy<ConversationsRepository> = never()
  override fun engine(): Lazy<AssistantEngine> = never()
  override fun personality(): Lazy<PersonalityStore> = never()
  override fun settingChanges(): Lazy<SettingChangeExecutor> = never()
  override fun pampaiSettings(): PampaiSettingsStore = error("non serve")
  override fun engineSettings(): EngineSettingsStore = error("non serve")
  override fun remote(): RemoteSwitches = error("non serve")
  override fun remoteCatalogs(): RemoteCatalogs = error("non serve")
  private fun <T> never(): Lazy<T> = Lazy { error("a dati non pronti non si tocca") }
}

/**
 * 2.0.2 · Il telefono si blocca col pop-up aperto. Visto sull'emulatore con la 2.0.1: la pagina di sotto restava leggibile sopra il
 * blocco, e si poteva ritagliare e allegare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SessionLockApp::class)
class SessionLockTest {
  private val app: SessionLockApp = ApplicationProvider.getApplicationContext()

  private fun keyguard(locked: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(locked)

  private fun show(session: PampaiSession, locked: Boolean) {
    keyguard(locked)
    session.onShow(null, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
  }

  /** Blocca, e dice se la sessione ha chiesto di chiudersi: qui il sistema non l'ha creata, e `hide()` si ferma dicendolo. */
  private fun lockCloses(session: PampaiSession): Boolean {
    keyguard(true)
    val stop = runCatching { session.onLockscreenShown() }.exceptionOrNull() ?: return false
    assertTrue("$stop", stop is IllegalStateException && stop.message.orEmpty().contains("onCreate"))
    return true
  }

  @Test fun openedUnlockedClosesAndForgetsThePage() {
    val session = PampaiSession(app)
    show(session, locked = false)
    val page = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888)
    session.onHandleScreenshot(page)
    assertTrue(lockCloses(session))
    assertNull(app.screen().current.screenshot)
    assertTrue(page.isRecycled)
  }

  /** Dal blocco Aria si usa: l'avviso del sistema, che puo' arrivare subito dopo l'apertura, non la chiude. */
  @Test fun openedFromTheLockscreenStays() {
    val session = PampaiSession(app)
    show(session, locked = true)
    assertFalse(lockCloses(session))
    assertTrue(app.screen().current.lockscreen)
  }

  /** Aperta da bloccato, sbloccata, riaperta sopra una pagina: adesso e' una sessione da sbloccato. */
  @Test fun reopenedAfterUnlockingClosesToo() {
    val session = PampaiSession(app)
    show(session, locked = true)
    show(session, locked = false)
    assertTrue(lockCloses(session))
  }

  @Test fun hiddenDoesNothing() {
    assertFalse(lockCloses(PampaiSession(app)))
  }
}
