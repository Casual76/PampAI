package dev.pampa.pampai.core.assistant.screen

import android.graphics.Bitmap
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2.0.2 · Quando il telefono si blocca, la foto dello schermo e il testo delle finestre di prima se ne vanno subito. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenLockTest {
  private val store = ScreenContextStore()
  private fun page() = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888)

  @Test fun lockingClearsWhatWasOnScreen() {
    store.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
    val page = page()
    store.setScreenshot(page)
    store.addWindow(null, "app.di.prova")
    assertNotNull(store.screenshotJpeg())
    store.setLockscreen(true)
    assertTrue(store.current.lockscreen)
    assertFalse("un altro filo la puo' ancora comprimere: si lascia, non si ricicla", page.isRecycled)
    assertNull(store.current.screenshot)
    assertNull(store.current.foregroundPackage)
    assertNull(store.screenshotJpeg())
    assertNull(store.cropJpeg(Rect(0, 0, 20, 20)))
  }

  /** Android può consegnare foto e testo dopo il blocco: non si tengono, ma chi li aspettava sa che sono arrivati. */
  @Test fun whatArrivesLateIsNotKept() {
    store.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
    store.setLockscreen(true)
    val late = page()
    store.setScreenshot(late)
    store.addWindow(null, "app.di.prova")
    assertNull(store.current.screenshot)
    assertTrue(late.isRecycled)
    assertTrue(store.current.windows.isEmpty())
    assertTrue(store.current.assistArrived)
  }

  @Test fun anUnlockedShowKeepsWorking() {
    store.setLockscreen(true)
    store.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
    val page = page()
    store.setScreenshot(page)
    store.addWindow(null, "app.di.prova")
    assertFalse(page.isRecycled)
    assertEquals("app.di.prova", store.current.foregroundPackage)
    assertNotNull(store.screenshotJpeg())
  }
}
