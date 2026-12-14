package dev.pampa.pampai.assist

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F12.pampai.8a (P-80, vincolo 1) · La finestra del pop-up non si ridimensiona con la tastiera: resta a tutta altezza e
 * copre la zona dei tasti che la Fluid Keyboard lascia a PampAI in dettatura. Su Android 10, dove gli inset della
 * tastiera arrivano solo ridimensionando, si ridimensiona (e la zona, non coperta, va in ripiego P4).
 */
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
}
