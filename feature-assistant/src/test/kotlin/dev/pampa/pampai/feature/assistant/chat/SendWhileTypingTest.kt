package dev.pampa.pampai.feature.assistant.chat

import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatScreen
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatUi
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Chi manda e continua a scrivere. Parte il testo che c'è in quel momento, il campo si svuota subito, e quello che arriva dopo è
 * una frase nuova; se la domanda non parte, torna davanti. Con la connessione vera fra tastiera e campo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class SendWhileTypingTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var keyboard: InputConnection
  private val sent = mutableListOf<String>()

  /** La domanda resta in partenza finché la prova non dice se è stata accettata. */
  private var answer = CompletableDeferred<Boolean>()
  private val field get() = rule.onNode(hasSetTextAction())

  private fun chat(draft: ComposerState) {
    rule.setContent {
      view = LocalView.current
      ComposerTestHost(composerChat(1L), draft, actions = remember { ComposerActions(onSend = { sent += it; answer.await() }) })
    }
    focus()
  }

  private fun focus() {
    field.performClick()
    rule.waitForIdle()
    rule.runOnUiThread { keyboard = checkNotNull(view.onCreateInputConnection(EditorInfo())) }
  }

  private fun written() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
  private fun cursor() = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
  private fun enter() = view.press { realKey(KeyEvent.KEYCODE_ENTER, it) }

  /** Un tocco sulla freccia, senza aspettare che lo schermo si ridisegni. */
  private fun arrow() = checkNotNull(rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.OnClick].action)

  /** [first] e [then] nello stesso fotogramma, o con uno in mezzo. */
  private fun inARow(sameFrame: Boolean, first: () -> Unit, then: () -> Unit) {
    if (sameFrame) rule.runOnUiThread { first(); then() }
    else {
      rule.runOnUiThread(first)
      rule.waitForIdle()
      rule.runOnUiThread(then)
    }
    rule.waitForIdle()
  }

  private fun accept(yes: Boolean = true) {
    answer.complete(yes)
    rule.waitForIdle()
  }

  @Test fun whatIsWrittenAfterEnterIsANewSentenceAtOnce() = whatIsWrittenAfterEnterIsANewSentence(sameFrame = true)
  @Test fun whatIsWrittenAfterEnterIsANewSentenceLater() = whatIsWrittenAfterEnterIsANewSentence(sameFrame = false)

  private fun whatIsWrittenAfterEnterIsANewSentence(sameFrame: Boolean) {
    chat(ComposerState(""))
    // La lettera appena scritta parte con le altre, anche se lo schermo non l'ha ancora disegnata.
    rule.runOnUiThread { keyboard.commitText("Ciao", 1) }
    rule.waitForIdle()
    rule.runOnUiThread { keyboard.commitText("!", 1) }
    inARow(sameFrame, { enter() }, { keyboard.commitText(" Aria", 1) })
    assertEquals(listOf("Ciao!"), sent)
    assertEquals("il campo si è svuotato subito", "Aria", written().trim())
    rule.runOnUiThread { keyboard.commitText(", ci", 1) }
    rule.waitForIdle()
    rule.runOnUiThread { keyboard.commitText(" sei?", 1) }
    accept()
    assertEquals("Aria, ci sei?", written())
    rule.runOnUiThread { keyboard.commitText("!", 1) }
    rule.waitForIdle()
    assertEquals("Aria, ci sei?!", written())
  }

  @Test fun aCorrectionOfTheSentWordIsLostAtOnce() = aCorrectionOfTheSentWordIsLost(sameFrame = true)
  @Test fun aCorrectionOfTheSentWordIsLostLater() = aCorrectionOfTheSentWordIsLost(sameFrame = false)

  /** La tastiera corregge la parola appena mandata: riguarda quella domanda, e non lascia monconi. */
  private fun aCorrectionOfTheSentWordIsLost(sameFrame: Boolean) {
    chat(ComposerState(""))
    rule.runOnUiThread { keyboard.setComposingText("cia", 1) }
    rule.waitForIdle()
    val tap = arrow()
    // Ridisegnato il campo, Android dà alla tastiera una connessione nuova: quella di prima non scrive più.
    inARow(sameFrame, { tap() }, { if (sameFrame) keyboard.commitText("ciao", 1) else keyboard = checkNotNull(view.onCreateInputConnection(EditorInfo())) })
    accept()
    assertEquals(listOf("cia"), sent)
    assertEquals("", written())
    rule.runOnUiThread { keyboard.commitText("Poi", 1) }
    rule.waitForIdle()
    assertEquals("Poi", written())
  }

  @Test fun deletingAfterTheSendTouchesNothingAtOnce() = deletingAfterTheSendTouchesNothing(sameFrame = true)
  @Test fun deletingAfterTheSendTouchesNothingLater() = deletingAfterTheSendTouchesNothing(sameFrame = false)

  private fun deletingAfterTheSendTouchesNothing(sameFrame: Boolean) {
    val draft = ComposerState("")
    chat(draft)
    rule.runOnUiThread { draft.startEditing(ChatVmFixture.question(1, "Ciao")) }
    rule.waitForIdle()
    inARow(sameFrame, { enter() }, { keyboard.deleteSurroundingText(1, 0) })
    accept()
    assertEquals(listOf("Ciao"), sent)
    assertEquals("", written())
    assertEquals("la modifica è finita", null, draft.editing)
  }

  /** Non accettata: torna davanti a quello scritto dopo, con «Modifica» e la provenienza, e si continua dalla fine. */
  @Test fun aRefusedQuestionComesBackInFront() {
    val draft = ComposerState("")
    chat(draft)
    rule.runOnUiThread {
      draft.startEditing(ChatVmFixture.question(7, "La domanda"), shared = true)
    }
    rule.waitForIdle()
    inARow(false, { enter() }, { keyboard.commitText("Poi altro", 1) })
    assertEquals("Poi altro", written())
    accept(false)
    assertEquals("La domanda\n\nPoi altro", written())
    assertEquals(TextRange(written().length), cursor())
    assertEquals(ComposerState.Edit(1, 7), draft.editing)
    assertEquals(ComposerState.SOURCE_SHARE, draft.source)
  }

  /** Rifiutata sul momento (Aria spenta): il campo non si muove, nemmeno il cursore. */
  @Test fun aQuestionRefusedAtOnceStaysWhereItWas() {
    chat(ComposerState("Ciao Aria"))
    field.performTextInputSelection(TextRange(4))
    rule.waitForIdle()
    answer.complete(false)
    rule.runOnUiThread { enter() }
    rule.waitForIdle()
    assertEquals("Ciao Aria", written())
    assertEquals(TextRange(4), cursor())
  }

  /** Due invii veloci: la seconda frase aspetta nel campo che la prima sia partita, e nessuna va due volte. */
  @Test fun twoQuickSendsLoseNothing() {
    chat(ComposerState("Uno"))
    rule.runOnUiThread { enter(); enter(); keyboard.commitText("Due", 1); enter() }
    rule.waitForIdle()
    assertEquals(listOf("Uno"), sent)
    assertEquals("Due", written())
    accept()
    assertEquals("Due", written())
    answer = CompletableDeferred(true)
    rule.runOnUiThread { enter() }
    rule.waitForIdle()
    assertEquals(listOf("Uno", "Due"), sent)
    assertEquals("", written())
  }

  /** «Modifica» sullo stesso testo che c'è già: si continua dalla fine, e la parola a metà è dimenticata. */
  @Test fun editingTheSameWordsStartsFromTheEnd() {
    val draft = ComposerState("Domanda uguale")
    chat(draft)
    rule.runOnUiThread { keyboard.setSelection(3, 3); keyboard.setComposingRegion(0, 7) }
    rule.waitForIdle()
    assertEquals(TextRange(3), cursor())
    rule.runOnUiThread { draft.startEditing(ChatVmFixture.question(1, "Domanda uguale")) }
    rule.waitForIdle()
    assertEquals(TextRange(14), cursor())
    answer.complete(true)
    rule.runOnUiThread { enter() }
    rule.waitForIdle()
    assertEquals("il primo Invio manda", listOf("Domanda uguale"), sent)
  }

  /** Lo stesso nella chat dei file, dove una domanda che non parte torna dal disco. */
  @Test fun theFileChatFollowsTheSameRule() {
    var files by mutableStateOf(AssistFileChatUi(chatId = "prova", app = "dev.pampa.prova", appLabel = "Pampa Prova", fileName = "prova.pdf"))
    rule.setContent {
      view = LocalView.current
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) { AssistFileChatScreen(state = files, onBack = {}, onSend = { sent += it }, onToolsChange = {}, onDelete = {}) }
      }
    }
    focus()
    rule.runOnUiThread { keyboard.commitText("Prima", 1); enter(); keyboard.commitText("Dopo", 1) }
    rule.waitForIdle()
    assertEquals(listOf("Prima"), sent)
    assertEquals("Dopo", written())
    files = files.copy(returned = "Prima", returnedCount = 1)
    rule.waitForIdle()
    assertEquals("Prima\n\nDopo", written())
    assertTrue(cursor() == TextRange(written().length))
  }
}
