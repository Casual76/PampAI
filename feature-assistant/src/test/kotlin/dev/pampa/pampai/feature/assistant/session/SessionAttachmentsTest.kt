package dev.pampa.pampai.feature.assistant.session

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gli allegati in attesa nel pop-up sono quelli della chat: si tolgono solo dalla X, che per TalkBack ha un nome. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SessionAttachmentsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val rig = SessionRig(scope)
  private val document = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "relazione-molto-lunga-di-prova.pdf", ByteArray(4))

  @After fun tearDown() = scope.cancel()

  private val chips = mutableListOf<AnswerChip>()

  private fun mount() {
    rig.controller.onShow(startVoice = false)
    (rig.controller.attachments as MutableStateFlow).value = listOf(document)
    rule.mainClock.autoAdvance = false
    val actions = SessionActions(hide = {}, expand = {}, openAssistSettings = {}, chip = { chips += it })
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(rig.controller.shownStamp) {
          PampaiSessionOverlay(rig.controller, actions, testWindow = SessionWindowGeometry(0, 0, 1200, 2580, 1200, 2580, imeBottom = 0))
        }
      }
    }
    repeat(3) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(160) }
    rule.waitForIdle()
  }

  @Test
  fun removeButtonSaysWhatItRemoves() {
    mount()
    rule.onNodeWithContentDescription("Togli relazione-molto-lunga-di-prova.pdf").assertHasClickAction()
  }

  @Test
  fun onlyTheXRemoves() {
    mount()
    rule.onNodeWithText(document.name).performClick()
    assertEquals("toccare il nome non toglie niente", listOf(document), rig.controller.attachments.value)
    rule.onNodeWithContentDescription("Togli ${document.name}").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
    assertTrue(rig.controller.attachments.value.isEmpty())
  }

  /** «Apri le chiavi» passa dalla stessa strada degli altri tasti: a telefono bloccato e' chi ospita il pop-up a chiedere lo sblocco. */
  @Test
  fun keysButtonAsksTheHostForTheKeysPage() {
    mount()
    rig.state.value = AssistantState.Failed("Domanda di prova", FailureKind.NO_KEYS, null, null, null)
    repeat(3) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(200) }
    rule.onNodeWithText("Apri le chiavi").performClick()
    assertEquals(listOf(AriaChips.SETTINGS to "chiavi"), chips.map { it.id to it.value })
  }
}
