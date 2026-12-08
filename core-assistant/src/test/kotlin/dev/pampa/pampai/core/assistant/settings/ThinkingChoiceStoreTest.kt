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

/** F12.pampai.2a (PA-12) · L'ultima scelta sul ragionamento si salva: esplicita, stile o «Automatico». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThinkingChoiceStoreTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun lastThinkingChoiceIsSaved() = runBlocking {
    val store = PampaiSettingsStore(context)
    store.markThinkingExplicit()
    store.current().let { assertEquals(ThinkingChoice.EXPLICIT, it.thinkingChoice); assertFalse(it.thinkingAuto) }
    store.useStyleThinking()
    store.current().let { assertEquals(ThinkingChoice.STYLE, it.thinkingChoice); assertTrue(it.thinkingAuto) }
    store.setThinkingAuto(false)
    store.current().let { assertEquals(ThinkingChoice.EXPLICIT, it.thinkingChoice); assertFalse(it.thinkingAuto) }
    store.setThinkingAuto(true)
    store.current().let { assertEquals(ThinkingChoice.AUTO, it.thinkingChoice); assertTrue(it.thinkingAuto) }
  }
}
