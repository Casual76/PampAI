package dev.pampa.pampai.assist

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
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
import java.time.Duration
import org.junit.After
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
  private val sessions = mutableListOf<PampaiSession>()

  private fun newSession() = PampaiSession(app).also { sessions += it }

  /** Come fa il sistema quando ha finito: ferma anche il filo che guarda il blocco. */
  @After fun endSessions() = sessions.forEach { it.onDestroy() }

  private fun keyguard(locked: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(locked)

  private fun show(session: PampaiSession, locked: Boolean) {
    keyguard(locked)
    session.onShow(null, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
  }

  /** I fili che guardano il blocco vanno avanti di [millis]; quello principale resta fermo. */
  private fun watchFor(millis: Long) = Thread.getAllStackTraces().keys.filterIsInstance<HandlerThread>().filter { it.name == "aria-blocco" }
    .forEach { thread -> thread.looper?.let { shadowOf(it).idleFor(Duration.ofMillis(millis)) } }

  /** Vero se [event] fa chiedere alla sessione di chiudersi: qui il sistema non l'ha creata, e `hide()` si ferma dicendolo. */
  private fun closes(event: () -> Unit): Boolean {
    val stop = runCatching { event(); watchFor(3_000); shadowOf(Looper.getMainLooper()).idle() }.exceptionOrNull() ?: return false
    assertTrue("$stop", generateSequence(stop) { it.cause }.any { it is IllegalStateException && it.message.orEmpty().contains("onCreate") })
    return true
  }

  private fun lockCloses(session: PampaiSession): Boolean {
    keyguard(true)
    return closes { session.onLockscreenShown() }
  }

  private fun screenEvent(action: String) = closes { app.sendBroadcast(Intent(action)) }

  private fun page() = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888)

  @Test fun openedUnlockedClosesAndForgetsThePage() {
    val session = newSession()
    show(session, locked = false)
    session.onHandleScreenshot(page())
    assertNotNull(app.screen().current.screenshot)
    assertTrue(lockCloses(session))
    assertNull(app.screen().current.screenshot)
  }

  /** Dal blocco Aria si usa: l'avviso del sistema, che puo' arrivare subito dopo l'apertura, non la chiude. */
  @Test fun openedFromTheLockscreenStays() {
    val session = newSession()
    show(session, locked = true)
    assertFalse(lockCloses(session))
    assertTrue(app.screen().current.lockscreen)
  }

  /** Aperta da bloccato, sbloccata, riaperta sopra una pagina: adesso e' una sessione da sbloccato. */
  @Test fun reopenedAfterUnlockingClosesToo() {
    val session = newSession()
    show(session, locked = true)
    show(session, locked = false)
    assertTrue(lockCloses(session))
  }

  /** Aperta da bloccato, sbloccata senza chiuderla: chi scrive crede di essere sbloccato, e il blocco dopo la chiude. */
  @Test fun unlockedWhileOpenClosesOnTheNextLock() {
    val session = newSession()
    show(session, locked = true)
    keyguard(false)
    assertFalse(screenEvent(Intent.ACTION_USER_PRESENT))
    assertTrue(lockCloses(session))
  }

  /** Lo sblocco lo annuncia SystemUI, che non e' il sistema: a un ricevitore chiuso agli altri non arriverebbe mai. */
  @Test fun theUnlockNoticeIsAllowedIn() {
    show(newSession(), locked = true)
    val mine = shadowOf(app).registeredReceivers.single { it.intentFilter.hasAction(Intent.ACTION_USER_PRESENT) }
    assertTrue(mine.flags and Context.RECEIVER_EXPORTED != 0)
  }

  /** Un telefono che non manda l'avviso del blocco: la chiude lo schermo, quando si spegne o si riaccende bloccato. */
  @Test fun withoutTheSystemNoticeTheScreenCloses() {
    for (event in listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON)) {
      val session = newSession()
      show(session, locked = false)
      assertFalse("da sbloccato lo schermo non la chiude: $event", screenEvent(event))
      session.onHandleScreenshot(page())
      keyguard(true)
      assertTrue(event, screenEvent(event))
      assertNull(app.screen().current.screenshot)
      session.onHide()
    }
  }

  /** Lo schermo si spegne un attimo prima che il blocco ci sia: Aria lo vede da sola, senza aspettare l'avviso del sistema. */
  @Test fun theLockThatComesJustAfterTheScreenGoesOffCloses() {
    val session = newSession()
    show(session, locked = false)
    session.onHandleScreenshot(page())
    app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    watchFor(500)
    shadowOf(Looper.getMainLooper()).idle()
    assertNotNull(app.screen().current.screenshot)
    keyguard(true)
    assertTrue(closes { })
    assertNull(app.screen().current.screenshot)
  }

  /** Si riguarda per poco: un telefono spento e non bloccato non tiene sveglio un filo. */
  @Test fun aScreenOffWithoutALockIsNotWatchedForever() {
    show(newSession(), locked = false)
    assertFalse(screenEvent(Intent.ACTION_SCREEN_OFF))
    keyguard(true)
    assertFalse(closes { })
  }

  /** La chiusura passa davanti a quello che il filo principale ha in coda: li' c'e' il disegno del pop-up, che puo' essere lento. */
  @Test fun closingGoesBeforeWhateverIsQueued() {
    val session = newSession()
    show(session, locked = false)
    session.onHandleScreenshot(page())
    shadowOf(Looper.getMainLooper()).idle()
    val seen = mutableListOf<Boolean>()
    Handler(Looper.getMainLooper()).post { seen += app.screen().current.screenshot != null }
    assertTrue(lockedByTheScreen())
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(listOf(false), seen)
  }

  /** Una chiusura gia' in coda quando la sessione finisce non fa piu' niente: le rifarebbe una finestra. */
  @Test fun aSessionThatEndedDoesNotCloseAnyMore() {
    val session = newSession()
    show(session, locked = false)
    keyguard(true)
    app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    watchFor(500)
    session.onDestroy()
    assertFalse(closes { })
  }

  /** Il telefono va a dormire (tasto premuto, schermo ancora acceso che sfuma), con o senza PIN. */
  private fun sleeps(withPin: Boolean): Boolean {
    shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(withPin)
    return closes { shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false) }
  }

  /** Aria se ne va appena il telefono va a dormire: prima che lo schermo sia spento, del blocco e di qualunque avviso. */
  @Test fun goingToSleepClosesBeforeAnyNotice() {
    val session = newSession()
    show(session, locked = false)
    assertTrue(sleeps(withPin = true))
    // Non e' ancora il blocco: e' una chiusura come le altre, e la conversazione non si butta.
    assertFalse(app.screen().current.lockscreen)
  }

  /** Il blocco che arriva mentre se ne sta gia' andando svuota lo stesso, e non chiede di chiudere un'altra volta. */
  @Test fun theLockThatComesWhileLeavingStillForgetsThePage() {
    val session = newSession()
    show(session, locked = false)
    session.onHandleScreenshot(page())
    assertTrue(sleeps(withPin = true))
    assertFalse(lockCloses(session))
    assertTrue(app.screen().current.lockscreen)
    assertNull(app.screen().current.screenshot)
  }

  /** Sbloccata a pop-up aperto, da li' si guarda anche il sonno. */
  @Test fun unlockedWhileOpenItWatchesTheSleep() {
    show(newSession(), locked = true)
    keyguard(false)
    assertFalse(screenEvent(Intent.ACTION_USER_PRESENT))
    assertTrue(sleeps(withPin = true))
  }

  /** Senza PIN spegnere lo schermo non nasconde niente: Aria resta dov'era, come prima. */
  @Test fun goingToSleepWithoutAPinStays() {
    show(newSession(), locked = false)
    assertFalse(sleeps(withPin = false))
  }

  /** Dal blocco si puo' spegnere e riaccendere senza perderla. */
  @Test fun goingToSleepFromTheLockscreenStays() {
    show(newSession(), locked = true)
    assertFalse(sleeps(withPin = true))
  }

  /** Riaperta dopo una chiusura, si guarda ancora. */
  @Test fun reopenedItStillWatchesTheSleep() {
    val session = newSession()
    show(session, locked = false)
    session.onHide()
    watchFor(3_000)
    show(session, locked = false)
    assertTrue(sleeps(withPin = true))
  }

  private fun lockedByTheScreen(): Boolean {
    keyguard(true)
    return screenEvent(Intent.ACTION_SCREEN_OFF)
  }

  @Test fun openedFromTheLockscreenSurvivesTheScreen() {
    val session = newSession()
    show(session, locked = true)
    assertFalse(screenEvent(Intent.ACTION_SCREEN_ON))
    assertFalse(screenEvent(Intent.ACTION_SCREEN_OFF))
  }

  /** Chiusa, non reagisce piu' a niente. */
  @Test fun hiddenDoesNothing() {
    val session = newSession()
    show(session, locked = false)
    session.onHide()
    assertFalse(lockCloses(session))
    assertFalse(screenEvent(Intent.ACTION_SCREEN_OFF))
  }

  /** La pagina che arriva quando il pop-up e' gia' chiuso non si tiene. Senza blocchi in mezzo: li' la scarterebbe gia' lo store. */
  @Test fun whatArrivesAfterClosingIsNotKept() {
    val session = newSession()
    show(session, locked = false)
    session.onHide()
    session.onHandleScreenshot(page())
    assertNull(app.screen().current.screenshot)
  }

  @Test fun neverShownDoesNothing() {
    assertFalse(lockCloses(newSession()))
  }
}
