package dev.pampa.pampai.feature.assistant.chat

import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Invio nella chat e nella chat dei file: sullo schermo va a capo; con una tastiera vera manda, e con Maiusc va a capo. */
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
  private fun cursor() = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

  private val info = EditorInfo()

  /** Quello che scrive la tastiera, sulla sua connessione vera col campo. */
  private fun type(keys: InputConnection.() -> Unit) {
    // La selezione appena scelta arriva al campo col fotogramma dopo.
    rule.waitForIdle()
    rule.runOnUiThread { checkNotNull(view.onCreateInputConnection(info)).keys() }
    rule.waitForIdle()
  }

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

  private var files by mutableStateOf(AssistFileChatUi(chatId = "prova", app = "dev.pampa.prova", appLabel = "Pampa Prova", fileName = "prova.pdf"))

  private fun fileChat() {
    rule.setContent {
      view = LocalView.current
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) { AssistFileChatScreen(state = files, onBack = {}, onSend = { sent += it }, onToolsChange = {}, onDelete = {}) }
      }
    }
    field.performClick()
    rule.waitForIdle()
  }

  @Test fun fileChatFollowsTheSameRule() {
    fileChat()
    field.performTextReplacement("Una domanda")
    field.performTextInputSelection(TextRange(11))
    press { realKey(KeyEvent.KEYCODE_ENTER, it, KeyEvent.META_SHIFT_ON) }
    assertEquals("Una domanda\n", written())
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("Una domanda"), sent)
    // Mentre Aria risponde si scrive la prossima, ma non parte.
    files = files.copy(busy = true)
    rule.waitForIdle()
    field.performTextReplacement("La prossima")
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(1, sent.size)
    assertEquals("La prossima", written())
  }

  @Test fun theScreenKeyboardBreaksTheLineInTheChat() {
    chat(ComposerState(""))
    onlyTheArrowSends()
  }

  @Test fun theScreenKeyboardBreaksTheLineInTheFileChat() {
    fileChat()
    onlyTheArrowSends()
  }

  /** La tastiera legge «più righe» e nessun «Invia»: il suo Invio va a capo, e si manda solo con la freccia. */
  private fun onlyTheArrowSends() {
    type {
      commitText("Ciao", 1)
      commitText("\n", 1)
      commitText("Aria", 1)
      performEditorAction(EditorInfo.IME_ACTION_SEND)
    }
    assertEquals("più righe", InputType.TYPE_TEXT_FLAG_MULTI_LINE, info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    assertTrue("Invio non è un comando", info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0)
    assertNotEquals("niente «Invia»", EditorInfo.IME_ACTION_SEND, info.imeOptions and EditorInfo.IME_MASK_ACTION)
    assertTrue("mandato dalla tastiera: $sent", sent.isEmpty())
    assertEquals("Ciao\nAria", written())
    rule.onNodeWithContentDescription(AriaChatStrings.send).performClick()
    rule.waitForIdle()
    assertEquals(listOf("Ciao\nAria"), sent)
  }

  @Test fun halfAWordIsNeverSentFromTheChat() {
    chat(ComposerState(""))
    halfAWordIsNeverSent()
  }

  @Test fun halfAWordIsNeverSentFromTheFileChat() {
    fileChat()
    halfAWordIsNeverSent()
  }

  /** Una parola che la tastiera sta ancora componendo: il primo Invio la conferma, il secondo manda. */
  private fun halfAWordIsNeverSent() {
    type {
      commitText("Che tempo ", 1)
      setComposingText("fa", 1)
    }
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertTrue("mandato a metà parola: $sent", sent.isEmpty())
    assertEquals("la parola si conferma", "Che tempo fa", written())
    press { realKey(KeyEvent.KEYCODE_ENTER, it, KeyEvent.META_SHIFT_ON) }
    assertEquals("Che tempo fa\n", written())
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("Che tempo fa"), sent)
    assertEquals("", written())
  }

  /** Una bozza rimessa, la dettatura e «Modifica» si continuano dalla fine; chi scrive in mezzo resta in mezzo. */
  @Test fun theCursorIsWhereOneGoesOnWriting() {
    val draft = ComposerState("Bozza rimessa")
    rule.setContent {
      view = LocalView.current
      ComposerTestHost(composerChat(1L), draft, actions = androidx.compose.runtime.remember { ComposerActions(onSend = { sent += it; true }) })
    }
    field.requestFocus()
    rule.waitForIdle()
    assertEquals("bozza rimessa", TextRange(13), cursor())

    field.performTextInputSelection(TextRange(5))
    type { commitText(" quasi", 1) }
    assertEquals("Bozza quasi rimessa", draft.text)
    assertEquals("scrivendo in mezzo", TextRange(11), cursor())

    rule.runOnUiThread { draft.fill("E poi dettata") }
    rule.waitForIdle()
    assertEquals("dettatura", TextRange(draft.text.length), cursor())
    type { commitText("!", 1) }
    assertEquals("Bozza quasi rimessa\n\nE poi dettata!", draft.text)

    // «Modifica» a metà parola: la parola di prima è dimenticata, e il primo Invio manda.
    type { setComposingText(" ancor", 1) }
    rule.runOnUiThread { draft.startEditing(ChatVmFixture.question(1, "La domanda di prima")) }
    rule.waitForIdle()
    assertEquals("La domanda di prima", written())
    assertEquals("«Modifica»", TextRange(19), cursor())
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("La domanda di prima"), sent)
  }

  /** Una lettera scritta e cancellata nello stesso fotogramma non resta, nemmeno a metà di una parola. */
  @Test fun aLetterTakenBackAtOnceIsGone() {
    val draft = ComposerState("")
    chat(draft)
    type { commitText("ciao", 1) }
    type { commitText("a", 1); deleteSurroundingText(1, 0) }
    assertEquals("ciao", draft.text)
    type { setComposingText(" mam", 1) }
    type { setComposingText(" mamm", 1); setComposingText(" mam", 1) }
    assertEquals("ciao mam", draft.text)
    assertEquals("ciao mam", written())
    // La parola è ancora in composizione: la tastiera la sostituisce per intero, e il primo Invio la conferma soltanto.
    type { setComposingText(" mamma", 1) }
    assertEquals("ciao mamma", draft.text)
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertTrue(sent.isEmpty())
  }

  /** Il campo cresce riga dopo riga: il testo resta intero e il cursore dov'era, anche tornando a scrivere in alto. */
  @Test fun theGrowingFieldKeepsTextAndCursor() {
    val draft = ComposerState("")
    chat(draft)
    val before = field.fetchSemanticsNode().size.height
    repeat(20) { type { commitText("Riga ${it + 1}\n", 1) } }
    assertTrue("il campo è cresciuto", field.fetchSemanticsNode().size.height > before)
    assertEquals((1..20).joinToString("") { "Riga $it\n" }, draft.text)
    assertEquals(TextRange(draft.text.length), cursor())
    field.performTextInputSelection(TextRange(6))
    type { commitText(" bis", 1) }
    assertTrue(draft.text, draft.text.startsWith("Riga 1 bis\nRiga 2\n"))
    assertEquals(TextRange(10), cursor())
  }

  private fun key(code: Int, unicode: Int = 0, action: Int = KeyEvent.ACTION_DOWN) = mockk<KeyEvent> {
    every { keyCode } returns code
    every { this@mockk.action } returns action
    every { unicodeChar } returns unicode
    every { flags } returns KeyEvent.FLAG_FROM_SYSTEM
    every { deviceId } returns 7
    every { isShiftPressed } returns false
    every { isAltPressed } returns false
    every { isCtrlPressed } returns false
    every { isMetaPressed } returns false
    every { repeatCount } returns 0
  }

  /** Con Alt, Ctrl o Meta non è l'Invio di chi manda; e un dispositivo 0 non è una tastiera vera. */
  @Test fun onlyThePlainEnterOfARealKeyboardSends() {
    chat(ComposerState("Ciao"))
    for (meta in listOf(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON, KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON)) {
      press { realKey(KeyEvent.KEYCODE_ENTER, it, meta) }
    }
    assertTrue("$sent", sent.isEmpty())
    val unknown = key(KeyEvent.KEYCODE_ENTER)
    every { unknown.deviceId } returns 0
    assertFalse(HardwareEnter().handle(unknown, composing = false, onConfirmWord = {}, onSend = { sent += "dispositivo 0" }))
    assertTrue("$sent", sent.isEmpty())
    field.performTextReplacement("Ciao")
    press { realKey(KeyEvent.KEYCODE_ENTER, it) }
    assertEquals(listOf("Ciao"), sent)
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
