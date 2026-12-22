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
import io.mockk.every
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
import org.robolectric.Shadows.shadowOf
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
    assertEquals("", written())
  }

  @Test fun aWordAndEnterInTheSameFrame() {
    val ic = open()
    rule.runOnUiThread { ic.commitText("Ciao", 1); press() }
    advance()
    assertEquals(listOf("Ciao"), questions())
    assertEquals("", written())
  }

  /** Mentre la domanda parte si scrive già la prossima: nel campo resta solo lei. */
  @Test fun whatIsWrittenMeanwhileIsTheNextSentence() {
    val ic = open()
    ic.commitText("Ciao", 1)
    advance()
    val gate = hold()
    rule.runOnUiThread { press() }
    advance()
    ic.commitText(" Aria", 1)
    advance()
    gate.complete(Unit)
    advance()
    assertEquals(listOf("Ciao"), questions())
    assertEquals("Aria", written())
  }

  /** Rifiutata prima che lo schermo si ridisegni, mentre si scrive. */
  @Test fun aRefusalInTheSameFrameLosesNothing() {
    val ic = open()
    ic.commitText("Uno", 1)
    advance()
    val gate = hold()
    every { rig.runtime.submitIfCurrent(any(), any(), any()) } returns false
    rule.runOnUiThread { press(); ic.commitText("Due", 1); gate.complete(Unit) }
    shadowOf(android.os.Looper.getMainLooper()).idle()
    rule.runOnUiThread { ic.commitText("!", 1) }
    advance()
    assertEquals(listOf("Uno"), questions())
    assertEquals("UnoDue!", written())
  }

  /** La voce e la dettatura chieste da fuori aspettano che la domanda sia partita, e non ne prendono lo schermo allegato. */
  @Test fun theVoiceDoesNotInterruptAQuestionLeaving() {
    val ic = open()
    rig.screen.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
    rig.screen.setScreenshot(android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888))
    assertTrue(rig.controller.attachScreen())
    ic.commitText("Che cos'è?", 1)
    advance()
    val screen = rig.controller.attachments.value
    assertEquals(1, screen.size)
    val gate = hold()
    rule.runOnUiThread { press() }
    advance()
    rig.controller.startVoice()
    assertEquals(DictationStartResult.Busy, rig.controller.startDictation())
    advance()
    assertEquals(screen, rig.controller.attachments.value)
    gate.complete(Unit)
    advance()
    verify(exactly = 0) { rig.runtime.startListening(any(), any(), any(), any(), any(), any(), any()) }
    assertEquals(listOf("Che cos'è?"), questions())
    assertEquals("partita, si può dettare", DictationStartResult.Started, rig.controller.startDictation())
  }

  /** Riaperto con la voce, il pop-up ha già annullato l'invio: la domanda resta scritta e la voce parte. */
  @Test fun aSecondPressStillStartsTheVoice() {
    val ic = open()
    ic.commitText("Ciao", 1)
    advance()
    val gate = hold()
    rule.runOnUiThread { press() }
    advance()
    rig.controller.begin(rig.controller.onShow(startVoice = true), startVoice = true, startInText = false)
    gate.complete(Unit)
    advance()
    verify(exactly = 1) { rig.runtime.startListening(any(), any(), any(), any(), any(), any(), any()) }
    sends(0)
    assertEquals("Ciao", rig.controller.draft.value)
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
