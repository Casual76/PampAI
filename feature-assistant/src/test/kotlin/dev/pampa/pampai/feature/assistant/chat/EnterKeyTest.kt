package dev.pampa.pampai.feature.assistant.chat

import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatScreen
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatUi
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Invio con una tastiera vera, nella chat e nella chat dei file: manda, con Maiusc va a capo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class EnterKeyTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val sent = mutableListOf<String>()
  private val field get() = rule.onNode(hasSetTextAction())

  private fun press(key: (Int) -> KeyEvent) {
    rule.runOnUiThread { view.press(key) }
    rule.waitForIdle()
  }

  private fun written() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

  private fun chat(draft: ComposerState) {
    rule.setContent {
      view = LocalView.current
      ComposerTestHost(composerChat(1L), draft, actions = androidx.compose.runtime.remember { ComposerActions(onSend = { sent += it; true }) })
    }
    field.performClick()
    rule.waitForIdle()
  }

  @Test fun enterSendsAndShiftEnterBreaksTheLine() {
    chat(ComposerState("Prima riga"))
    field.performTextInputSelection(TextRange(10))
    press { realKey(KeyEvent.KEYCODE_ENTER, it, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON) }
    assertEquals("Maiusc+Invio va a capo", "Prima riga\n", written())
    assertTrue(sent.isEmpty())
    field.performTextReplacement("Prima riga\nseconda")
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("Prima riga\nseconda"), sent)
    assertEquals("il campo è vuoto, senza un a capo rimasto", "", written())
  }

  @Test fun numpadEnterSendsTooAndHoldingSendsOnce() {
    chat(ComposerState("Ciao"))
    rule.runOnUiThread {
      view.dispatchKeyEvent(realKey(KeyEvent.KEYCODE_NUMPAD_ENTER))
      repeat(4) { view.dispatchKeyEvent(realKey(KeyEvent.KEYCODE_NUMPAD_ENTER, repeat = it + 1)) }
      view.dispatchKeyEvent(realKey(KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.ACTION_UP))
    }
    rule.waitForIdle()
    assertEquals(listOf("Ciao"), sent)
    assertEquals("", written())
  }

  /** Alcune tastiere sullo schermo mandano Invio come un tasto: va a capo, non manda. */
  @Test fun enterFromTheScreenNeverSends() {
    chat(ComposerState("Ciao"))
    field.performTextInputSelection(TextRange(4))
    press { screenKey(KeyEvent.KEYCODE_ENTER, it) }
    assertTrue(sent.isEmpty())
    assertEquals("Ciao\n", written())
  }

  @Test fun emptyFieldStaysEmpty() {
    chat(ComposerState(""))
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertTrue(sent.isEmpty())
    assertEquals("", written())
  }

  /** Quello che aspetta sopra il campo può arrivare dopo: Invio guarda com'è adesso, non com'era all'inizio. */
  @Test fun enterSeesTheTextThatArrivedLater() {
    var model by mutableStateOf(ComposerModel())
    rule.setContent {
      view = LocalView.current
      ComposerTestHost(composerChat(1L), ComposerState(""), model = model,
        actions = androidx.compose.runtime.remember { ComposerActions(onSend = { sent += it; true }) })
    }
    field.performClick()
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertTrue(sent.isEmpty())
    model = ComposerModel(shared = SharedText("Una frase di un'altra app"))
    rule.waitForIdle()
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf(""), sent)
  }

  @Test fun fileChatFollowsTheSameRule() {
    var state by mutableStateOf(AssistFileChatUi(chatId = "prova", app = "dev.pampa.prova", appLabel = "Pampa Prova", fileName = "prova.pdf"))
    rule.setContent {
      view = LocalView.current
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) { AssistFileChatScreen(state = state, onBack = {}, onSend = { sent += it }, onToolsChange = {}, onDelete = {}) }
      }
    }
    field.performClick()
    field.performTextReplacement("Una domanda")
    field.performTextInputSelection(TextRange(11))
    press { realKey(KeyEvent.KEYCODE_ENTER, it, KeyEvent.META_SHIFT_ON) }
    assertEquals("Una domanda\n", written())
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("Una domanda"), sent)
    // Mentre Aria risponde si scrive la prossima, ma non parte.
    state = state.copy(busy = true)
    rule.waitForIdle()
    field.performTextReplacement("La prossima")
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(1, sent.size)
    assertEquals("La prossima", written())
  }

  private fun key(code: Int, unicode: Int = 0, action: Int = KeyEvent.ACTION_DOWN) = mockk<KeyEvent> {
    every { keyCode } returns code
    every { this@mockk.action } returns action
    every { unicodeChar } returns unicode
    every { flags } returns KeyEvent.FLAG_FROM_SYSTEM
    every { deviceId } returns 7
    every { isShiftPressed } returns false
    every { repeatCount } returns 0
  }

  @Test fun wordsBeingComposedAreNeverSent() {
    val enter = HardwareEnter()
    var sends = 0
    var confirms = 0
    fun press(event: KeyEvent, composing: Boolean = false) = enter.handle(event, composing, { confirms++ }, { sends++ })
    val enterKey = key(KeyEvent.KEYCODE_ENTER)

    // Un accento premuto da solo aspetta la sua lettera.
    assertFalse(press(key(KeyEvent.KEYCODE_APOSTROPHE, KeyCharacterMap.COMBINING_ACCENT or '´'.code)))
    assertFalse("un tasto come Maiusc non conta", press(key(KeyEvent.KEYCODE_SHIFT_LEFT)))
    assertTrue(press(enterKey))
    assertEquals("accento sospeso", 0, sends)
    assertFalse(press(key(KeyEvent.KEYCODE_E, 'e'.code)))
    assertTrue(press(enterKey))
    assertEquals("la parola è finita", 1, sends)

    // La tastiera sta componendo: Invio conferma la parola, il secondo manda.
    assertTrue(press(enterKey, composing = true))
    assertEquals(1, confirms)
    assertEquals(1, sends)
    assertTrue(press(enterKey))
    assertEquals(2, sends)
    assertTrue("il rilascio non arriva al campo", press(key(KeyEvent.KEYCODE_ENTER, action = KeyEvent.ACTION_UP)))
  }
}
