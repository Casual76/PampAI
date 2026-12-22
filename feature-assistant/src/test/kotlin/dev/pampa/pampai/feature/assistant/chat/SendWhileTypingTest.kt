package dev.pampa.pampai.feature.assistant.chat

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Chi manda e continua a scrivere, con la connessione vera fra tastiera e campo. La domanda resta nel campo finché non è accettata;
 * poi se ne va lei, e nessuna lettera scritta dopo si perde. Nel dubbio resta un pezzo in più.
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

  private fun chat(draft: ComposerState = ComposerState("")) {
    rule.setContent {
      view = LocalView.current
      ComposerTestHost(composerChat(1L), draft, actions = remember { ComposerActions(onSend = { sent += it; answer.await() }) })
    }
    field.performClick()
    rule.waitForIdle()
    rule.runOnUiThread { keyboard = checkNotNull(view.onCreateInputConnection(EditorInfo())) }
  }

  private fun written() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
  private fun cursor() = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
  private fun enter() = view.press { realKey(KeyEvent.KEYCODE_ENTER, it) }

  /** Un tocco sulla freccia, senza aspettare che lo schermo si ridisegni. */
  private fun arrow() = checkNotNull(rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.OnClick].action)

  /** [steps] nello stesso fotogramma, e poi lo schermo si ridisegna. */
  private fun frame(steps: () -> Unit) {
    rule.runOnUiThread(steps)
    rule.waitForIdle()
  }

  private fun accept(yes: Boolean = true) = frame { answer.complete(yes) }

  /** La parola [word] è ancora in composizione quando si tocca la freccia; [then] arriva nello stesso fotogramma. */
  private fun arrowOn(word: String, then: () -> Unit) {
    chat()
    frame { keyboard.setComposingText(word, 1) }
    val tap = arrow()
    frame { tap(); then() }
    accept()
    assertEquals(listOf(word), sent)
  }

  @Test fun aNewWordAfterTheArrow() {
    arrowOn("cia") { keyboard.finishComposingText(); keyboard.commitText("Nuovo", 1) }
    assertEquals("Nuovo", written())
  }

  @Test fun theSentWordGetsACapitalAndTheNextBegins() {
    arrowOn("ciao") { keyboard.commitText("Ciao ", 1); keyboard.setComposingText("come", 1) }
    assertEquals("come", written())
  }

  @Test fun theSentWordIsReplacedByTheNextOne() {
    arrowOn("cia") { keyboard.setComposingText("ciao", 1); keyboard.commitText(" bene", 1) }
    assertEquals(" bene", written())
  }

  @Test fun aPasteOverTheSentWord() {
    arrowOn("Ciao") { keyboard.commitText("Testo incollato lungo", 1) }
    assertEquals("Testo incollato lungo", written())
  }

  /** La tastiera finisce la parola nello stesso fotogramma: la coda resta, perché potrebbe essere una lettera nuova. */
  @Test fun theSentWordIsFinishedAtOnce() {
    arrowOn("cia") { keyboard.commitText("ciao", 1) }
    assertEquals("o", written())
  }

  /** La correzione arriva sulla connessione vecchia a campo ridisegnato: la parola inviata non si tocca, e niente si perde. */
  @Test fun aLateCorrectionOnTheOldConnection() {
    chat()
    frame { keyboard.setComposingText("cia", 1) }
    val tap = arrow()
    frame { tap() }
    frame { keyboard.commitText("ciao", 1) }
    accept()
    assertEquals(listOf("cia"), sent)
    assertEquals("ciao", written())
  }

  /** Alla partenza la parola è confermata: se la domanda non parte, il primo Invio di una tastiera vera la rimanda. */
  @Test fun theLastWordIsConfirmedAsItLeaves() {
    chat()
    frame { keyboard.setComposingText("cia", 1) }
    val tap = arrow()
    frame { tap() }
    accept(false)
    assertEquals("cia", written())
    answer = CompletableDeferred(true)
    frame { enter() }
    assertEquals(listOf("cia", "cia"), sent)
    assertEquals("", written())
  }

  @Test fun deletingAndWritingRightAfterEnter() {
    chat()
    frame { keyboard.commitText("Ciao", 1) }
    frame { enter(); keyboard.deleteSurroundingText(1, 0); keyboard.commitText("Si", 1) }
    accept()
    assertEquals(listOf("Ciao"), sent)
    assertEquals("CiaSi", written())
  }

  @Test fun deletingOneLetterWhileItLeaves() {
    chat()
    frame { keyboard.commitText("Ciao", 1) }
    frame { enter() }
    frame { keyboard.deleteSurroundingText(1, 0) }
    accept()
    assertEquals(listOf("Ciao"), sent)
    assertEquals("Cia", written())
  }

  /** Cambiare l'ultima parola può voler dire un'altra domanda: resta. */
  @Test fun anotherLastWordStays() {
    chat()
    frame { keyboard.commitText("Chiama Paolo", 1) }
    frame { enter() }
    frame { keyboard.deleteSurroundingText(1, 0); keyboard.commitText("a", 1) }
    accept()
    assertEquals(listOf("Chiama Paolo"), sent)
    assertEquals("Chiama Paola", written())
  }

  @Test fun whatIsWrittenMeanwhileIsTheNextSentence() {
    chat()
    frame { keyboard.commitText("Ciao", 1) }
    frame { keyboard.commitText("!", 1); enter(); keyboard.commitText(" Aria", 1) }
    frame { keyboard.commitText(", ci sei?", 1) }
    accept()
    assertEquals(listOf("Ciao!"), sent)
    assertEquals("Aria, ci sei?", written())
    answer = CompletableDeferred(true)
    frame { enter() }
    assertEquals(listOf("Ciao!", "Aria, ci sei?"), sent)
    assertEquals("", written())
  }

  /** Rifiutata prima che lo schermo si ridisegni, mentre si scrive. */
  @Test fun aRefusalInTheSameFrameLosesNothing() {
    chat(ComposerState("Uno"))
    rule.runOnUiThread { enter(); keyboard.commitText("Due", 1); answer.complete(false) }
    shadowOf(Looper.getMainLooper()).idle()
    frame { keyboard.commitText("!", 1) }
    assertEquals(listOf("Uno"), sent)
    assertEquals("UnoDue!", written())
  }

  @Test fun aRefusalInTheMiddleOfAWordLosesNothing() {
    chat(ComposerState("Uno"))
    frame { enter() }
    frame { keyboard.setComposingText("Dop", 1) }
    rule.runOnUiThread { answer.complete(false) }
    shadowOf(Looper.getMainLooper()).idle()
    frame { keyboard.setComposingText("Dopo", 1) }
    assertEquals(listOf("Uno"), sent)
    assertEquals("UnoDopo", written())
  }

  /** «Modifica» sullo stesso testo che c'è già: si continua dalla fine, e la parola a metà è dimenticata. */
  @Test fun editingTheSameWordsStartsFromTheEnd() {
    val draft = ComposerState("Domanda uguale")
    chat(draft)
    frame { keyboard.setSelection(3, 3); keyboard.setComposingRegion(0, 7) }
    assertEquals(TextRange(3), cursor())
    frame { draft.startEditing(ChatVmFixture.question(1, "Domanda uguale")) }
    assertEquals(TextRange(14), cursor())
    answer.complete(true)
    frame { enter() }
    assertEquals("il primo Invio manda", listOf("Domanda uguale"), sent)
    assertNull("la modifica è finita", draft.editing)
  }

  /** Quello che resta nel campo quando [sent] è partita e intanto c'è scritto [now]. */
  private fun left(sent: String, now: String) = ComposerState(now).apply { sent(sent) }.text

  @Test fun onlyTheSentSentenceGoesAway() {
    assertEquals("", left("Ciao Aria", "Ciao Aria"))
    assertEquals("Poi", left("Ciao Aria", "Ciao Aria\n\nPoi"))
    assertEquals("spazio in fondo", "", left("Ciao ", "Ciao"))
    assertEquals("accenti e maiuscole", "E poi?", left("perche piove", "Perché piove E poi?"))
    for (now in listOf("Ciao Mario", "Ciaone Aria", "Tutt'altro", "Ciao", "")) assertEquals(now, left("Ciao Aria", now))
    assertEquals("un'altra parola", "Cittadina", left("città", "Cittadina"))
  }
}
