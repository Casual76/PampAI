package dev.pampa.pampai.assist

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.8a (P-80, vincolo 1) · La finestra del pop-up non si ridimensiona ne' si sposta con la tastiera: resta a
 * tutta altezza e copre la zona dei tasti che la Fluid Keyboard lascia a PampAI in dettatura. Il modo va fissato anche
 * in `Theme.PampAI.Session` (`values-v30/themes.xml`) prima di `VoiceInteractionSession.ensureWindowCreated()`, altrimenti
 * `ViewRootImpl` fissa `UNSPECIFIED` in `setView()` e lo sovrascrive con `adjustPan`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SessionWindowModeTest {

  @Test fun popupWindowIsNotResizedByTheIme() {
    for (sdk in 30..36) {
      assertEquals("API $sdk", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING, PampaiSession.sessionSoftInputMode(sdk))
    }
  }

  @Suppress("DEPRECATION")
  @Test fun android10KeepsResizeForImeInsets() {
    assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, PampaiSession.sessionSoftInputMode(29))
  }

  @Test fun sessionThemeSetsAdjustNothingOnApi30Plus() {
    val themed = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_PampAI_Session)
    val attrs = themed.obtainStyledAttributes(intArrayOf(android.R.attr.windowSoftInputMode))
    val mode = try {
      attrs.getInt(0, WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED)
    } finally {
      attrs.recycle()
    }
    assertEquals(
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
      mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST,
    )
  }
}
