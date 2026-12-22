package dev.pampa.pampai.feature.assistant.session

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.chat.LINKED_FIELD_TAG
import dev.pampa.pampai.feature.assistant.chat.press
import dev.pampa.pampai.feature.assistant.chat.realKey
import dev.pampa.pampai.feature.assistant.chat.screenKey
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il campo del pop-up: con la tastiera sullo schermo Invio va a capo, con una vera manda; e cresce quando c'è posto. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class SessionFieldTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private lateinit var rig: SessionRig
  private lateinit var view: View
  private val info = EditorInfo()

  @After fun tearDown() = scope.cancel()

  private fun advance(ms: Long = 160) {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(ms)
    rule.waitForIdle()
  }

  private fun open(keyboardDp: Int = 300): InputConnection {
    rig = SessionRig(scope)
    rig.controller.onShow(startVoice = false)
    rule.mainClock.autoAdvance = false
    val metrics = rule.activity.resources.displayMetrics
    val window = SessionWindowGeometry(0, 0, metrics.widthPixels, metrics.heightPixels, metrics.widthPixels, metrics.heightPixels,
      imeBottom = (keyboardDp * metrics.density).toInt())
    rule.setContent {
      view = LocalView.current
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {}), testWindow = window) }
      }
    }
    advance()
    rule.onNodeWithTag(LINKED_FIELD_TAG).performClick()
    advance()
    return checkNotNull(view.onCreateInputConnection(info))
  }

  private fun written() = rule.onNodeWithTag(LINKED_FIELD_TAG).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
  private fun sends(times: Int) = verify(exactly = times) { rig.runtime.submitIfCurrent(any(), any(), any()) }

  /** Quello che la tastiera legge per scegliere il suo tasto: più righe, e nessun «Invia». */
  @Test fun theScreenKeyboardIsAskedForNewLines() {
    val ic = open()
    assertEquals("più righe", InputType.TYPE_TEXT_FLAG_MULTI_LINE, info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    assertTrue("Invio non è un comando", info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0)
    assertTrue("niente «Invia»", info.imeOptions and EditorInfo.IME_MASK_ACTION != EditorInfo.IME_ACTION_SEND)
    ic.commitText("Ciao", 1)
    ic.commitText("\n", 1)
    ic.commitText("Aria", 1)
    ic.performEditorAction(EditorInfo.IME_ACTION_UNSPECIFIED)
    advance()
    assertEquals("Ciao\nAria", rig.controller.draft.value)
    rule.runOnUiThread { view.press { screenKey(KeyEvent.KEYCODE_ENTER, it) } }
    advance()
    assertEquals("Ciao\nAria\n", written())
    sends(0)
  }

  @Test fun aRealKeyboardSendsButNotHalfAWord() {
    val ic = open()
    ic.commitText("Che tempo ", 1)
    ic.setComposingText("fa", 1)
    advance()
    fun enter(meta: Int = 0) {
      rule.runOnUiThread { view.press { realKey(KeyEvent.KEYCODE_ENTER, it, meta) } }
      advance()
    }
    enter()
    assertEquals("la parola si conferma", "Che tempo fa", written())
    sends(0)
    enter(KeyEvent.META_SHIFT_ON)
    assertEquals("Che tempo fa\n", written())
    sends(0)
    enter()
    sends(1)
  }

  private fun questions(): List<String> {
    val asked = mutableListOf<dev.pampa.pampai.core.assistant.runtime.AssistantRequest>()
    verify { rig.runtime.submitIfCurrent(capture(asked), any(), any()) }
    return asked.map { it.question }
  }

  /** La domanda resta in partenza finché la prova non la lascia andare. */
  private fun hold() = CompletableDeferred<Unit>().also { gate -> coEvery { rig.runtime.preflight(any()) } coAnswers { gate.await() } }
  private fun press() = view.press { realKey(KeyEvent.KEYCODE_ENTER, it) }

  /** Parte il testo che c'è adesso, anche se lo schermo non l'ha ancora disegnato, e non resta anche nel campo. */
  @Test fun theLastLetterLeavesWithTheOthers() {
    val ic = open()
    ic.commitText("Ciao", 1)
    advance()
    rule.runOnUiThread { ic.commitText("!", 1); press() }
    advance()
    assertEquals(listOf("Ciao!"), questions())
    assertEquals("", rig.controller.draft.value)
    assertEquals("", written())
  }

  @Test fun aWordAndEnterInTheSameFrame() {
    val ic = open()
    rule.runOnUiThread { ic.commitText("Ciao", 1); press() }
    advance()
    assertEquals(listOf("Ciao"), questions())
    assertEquals("", rig.controller.draft.value)
  }

  /** Mentre la domanda parte si scrive già la prossima. */
  @Test fun whatIsWrittenMeanwhileIsANewSentence() {
    val ic = open()
    ic.commitText("Ciao", 1)
    advance()
    val gate = hold()
    rule.runOnUiThread { press(); ic.commitText(" Ar", 1) }
    advance()
    ic.commitText("ia", 1)
    advance()
    assertEquals("Aria", rig.controller.draft.value.trim())
    gate.complete(Unit)
    advance()
    assertEquals(listOf("Ciao"), questions())
    assertEquals("Aria", rig.controller.draft.value)
    assertEquals("Aria", written())
  }

  /** Il pop-up non ha una coda: una domanda che non parte torna davanti a quella nuova. */
  @Test fun aRefusedQuestionComesBackInFront() {
    val ic = open()
    ic.commitText("Ciao", 1)
    advance()
    val gate = hold()
    io.mockk.every { rig.runtime.submitIfCurrent(any(), any(), any()) } returns false
    rule.runOnUiThread { press() }
    advance()
    ic.commitText("Poi", 1)
    rule.runOnUiThread { press() }
    advance()
    assertEquals("Poi", written())
    gate.complete(Unit)
    advance()
    assertEquals("Ciao\n\nPoi", written())
    assertEquals(listOf("Ciao"), questions())
  }

  /** Il pop-up si chiude, passa la mano all'app o arriva sul telefono bloccato mentre la domanda sta partendo. */
  @Test fun leavingMeanwhileKeepsTheQuestionInOnePlace() {
    open()
    /** [text] sta partendo, succede [then], e solo dopo il controllo finisce. Torna quello che resta nel campo. */
    fun departing(text: String, then: () -> Unit): String {
      val gate = hold()
      rig.controller.draft.value = text
      advance()
      rule.runOnUiThread { press() }
      advance()
      assertEquals("", rig.controller.draft.value)
      then()
      val left = rig.controller.draft.value
      gate.complete(Unit)
      advance()
      assertEquals("$text: una volta sola", left, rig.controller.draft.value)
      return left
    }
    assertEquals("Chiuso", departing("Chiuso") { rig.controller.onHide() })
    rig.controller.onShow(startVoice = false)
    assertEquals("riaperto subito, è ancora lì", "Chiuso", rig.controller.draft.value)

    departing("Nell'app") { assertEquals("Nell'app", checkNotNull(DraftHandoffs.consume(rig.controller.handoff(null), null)).text) }

    assertEquals("mai sul telefono bloccato", "", departing("Privato") { rig.controller.onShow(startVoice = false, locked = true) })
    sends(0)
  }

  /** Svuotato da fuori a metà parola (la freccia), il campo ricomincia: il testo dopo parte col primo Invio. */
  @Test fun aClearedFieldForgetsTheWord() {
    val ic = open()
    ic.setComposingText("Che temp", 1)
    advance()
    rig.controller.draft.value = ""
    advance()
    rig.controller.draft.value = "Dettato dopo"
    advance()
    assertEquals("si continua dalla fine", TextRange(12), rule.onNodeWithTag(LINKED_FIELD_TAG).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    rule.runOnUiThread { view.press { realKey(KeyEvent.KEYCODE_ENTER, it) } }
    advance()
    sends(1)
  }

  /** Chi torna a scrivere in mezzo resta in mezzo: la bozza passa dal pop-up e torna al campo senza spostarlo. */
  @Test fun writingInTheMiddleStaysInTheMiddle() {
    val ic = open()
    ic.commitText("Ciao Aria", 1)
    advance()
    ic.setSelection(4, 4)
    advance()
    ic.commitText(" cara", 1)
    advance()
    ic.commitText(",", 1)
    advance()
    assertEquals("Ciao cara, Aria", rig.controller.draft.value)
    assertEquals(TextRange(10), rule.onNodeWithTag(LINKED_FIELD_TAG).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
  }

  /** Una lettera scritta e cancellata nello stesso fotogramma non resta, nemmeno a metà di una parola. */
  @Test fun aLetterTakenBackAtOnceIsGone() {
    val ic = open()
    ic.commitText("ciao", 1)
    advance()
    ic.commitText("a", 1)
    ic.deleteSurroundingText(1, 0)
    advance()
    assertEquals("ciao", rig.controller.draft.value)
    ic.setComposingText(" mam", 1)
    advance()
    ic.setComposingText(" mamm", 1)
    ic.setComposingText(" mam", 1)
    advance()
    assertEquals("ciao mam", rig.controller.draft.value)
    ic.setComposingText(" mamma", 1)
    advance()
    assertEquals("ciao mamma", written())
  }

  @Test fun theFieldGrowsWithRoomAndScrollsInside() {
    val ic = open()
    ic.commitText((1..20).joinToString("\n") { "Riga $it" }, 1)
    advance(600)
    val density = rule.activity.resources.displayMetrics.density
    val field = rule.onNodeWithTag(LINKED_FIELD_TAG).fetchSemanticsNode()
    val height = field.size.height / density
    assertTrue("più di quattro righe: $height dp", height > 4 * 24 + 24 + 10)
    val sheet = rule.onNodeWithTag(SessionOverlayTags.Sheet).fetchSemanticsNode().size.height / density
    assertTrue("il campo ($height dp) lascia metà del foglio ($sheet dp al più ${560 * 0.85f})", height <= 560 * 0.85f / 2)
    assertEquals(20, rig.controller.draft.value.lines().size)
  }
}
