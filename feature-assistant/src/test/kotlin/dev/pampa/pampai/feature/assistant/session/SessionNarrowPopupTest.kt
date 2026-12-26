package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.chat.ATTACHMENT_TAG
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.photoThumbnail
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il pop-up intero su un telefono stretto col testo al 200 %: i rimedi sotto un errore si vedono senza scorrere, una volta sola. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w320dp-h640dp-xhdpi")
class SessionNarrowPopupTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  @After fun tearDown() = scope.cancel()

  private fun mount(state: AssistantState, messages: List<Message> = emptyList(), attachments: List<PendingAttachment> = emptyList(), scale: Float = 2f, keyboardDp: Int? = null): SessionRig {
    val rig = SessionRig(scope)
    every { rig.conversations.observeMessages(any()) } returns flowOf(messages)
    rig.controller.onShow(startVoice = false)
    if (messages.isNotEmpty()) rig.conversation.value = 1L
    (rig.controller.attachments as MutableStateFlow).value = attachments
    rig.state.value = state
    rule.mainClock.autoAdvance = false
    val metrics = rule.activity.resources.displayMetrics
    val window = keyboardDp?.let {
      SessionWindowGeometry(0, 0, metrics.widthPixels, metrics.heightPixels, metrics.widthPixels, metrics.heightPixels, imeBottom = (it * metrics.density).toInt())
    }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
          SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {}), testWindow = window) }
        }
      }
    }
    settle()
    return rig
  }

  private fun settle() {
    repeat(6) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(250) }
    rule.waitForIdle()
  }

  /** Tutto il tasto sta dentro la parte che si vede. */
  private fun SemanticsNodeInteraction.assertWholeOnScreen() {
    val node = fetchSemanticsNode()
    val seen = node.boundsInRoot
    assertEquals("in vista per intero", node.size.height.toFloat(), seen.height, 1f)
    assertEquals(node.size.width.toFloat(), seen.width, 1f)
  }

  @Test
  fun limitErrorKeepsBothButtonsOnScreen() {
    mount(AssistantState.Failed("Che tempo fa domani a Firenze?", FailureKind.RATE_LIMITED, null, 3_600, null, ProviderId.GROQ))
    rule.onNodeWithText("Riprova").assertWholeOnScreen()
    rule.onNodeWithText("Apri le chiavi").assertWholeOnScreen()
  }

  /** La nota col suo tasto: il testo si legge per intero sopra il tasto, e il campo resta. */
  @Test
  fun noteWithItsButtonIsReadable() {
    val rig = mount(AssistantState.Idle)
    rule.runOnUiThread { rig.controller.notice.value = "Nessuno screenshot: attivalo nelle impostazioni dell'assistente." }
    settle()
    val text = rule.onNodeWithText("Nessuno screenshot", substring = true).apply { assertWholeOnScreen() }.fetchSemanticsNode().boundsInRoot
    val button = rule.onNodeWithText("Impostazioni assistente").apply { assertWholeOnScreen() }.fetchSemanticsNode().boundsInRoot
    assertTrue("il tasto sta sotto: $text $button", button.top >= text.bottom)
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage("$it/nota-popup-200.png") }
  }

  /** L'ascolto non riuscito sotto una risposta di prima: un errore solo, e un tasto solo. */
  @Test
  fun voiceErrorIsSaidOnceUnderAnOldAnswer() {
    mount(AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null), listOf(ChatVmFixture.question(1, "Che ore sono?"), ChatVmFixture.answer(2, 1, text = "Le tre.")), scale = 1f)
    assertEquals(1, rule.onAllNodesWithText("Apri le chiavi").fetchSemanticsNodes().size)
  }

  /** La risposta di prima e' fallita per la stessa ragione: basta dirlo li'. */
  @Test
  fun sameErrorIsNotSaidTwice() {
    val failed = ChatVmFixture.answer(2, 1, status = MessageStatus.FAILED, failureKind = FailureKind.NO_KEYS)
    mount(AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null), listOf(ChatVmFixture.question(1, "Che ore sono?"), failed), scale = 1f)
    assertEquals(1, rule.onAllNodesWithText("Apri le chiavi").fetchSemanticsNodes().size)
    rule.onNodeWithTag(SessionNoticeTag).assertDoesNotExist()
  }

  /** Per TalkBack un tasto non sta mai dentro un altro, e una nota che non si puo' mandare via non sembra un tasto. */
  @Test
  fun noteIsNeverAButtonAroundAButton() {
    val rig = mount(AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null), scale = 1f)
    val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    val inNote = hasAnyAncestor(hasTestTag(SessionNoticeTag))
    rule.onNode(inNote and hasText("Nessuna chiave", substring = true) and hasClickAction(), useUnmergedTree = true).assertDoesNotExist()
    rule.onAllNodes(inNote and button).assertCountEquals(1)

    rule.runOnUiThread { rig.controller.notice.value = "Nessuno screenshot: attivalo nelle impostazioni dell'assistente." }
    settle()
    rule.onNode(button and hasAnyAncestor(button), useUnmergedTree = true).assertDoesNotExist()
    rule.onNode(inNote and hasText("Nessuno screenshot", substring = true)).performClick()
    assertNull("il tocco sul testo la manda via", rig.controller.notice.value)
  }

  /** Molti allegati: si leggono solo quelli in vista, e il nome di una foto resta intero per TalkBack. */
  @Test
  fun onlyVisibleAttachmentsAreDrawn() {
    val photos = (1..12).map { PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto-di-prova-con-un-nome-piu-lungo-di-quaranta-lettere-$it.jpg", testJpeg(400, 300)) }
    mount(AssistantState.Idle, attachments = photos, scale = 1f)
    val drawn = rule.onAllNodesWithTag(ATTACHMENT_TAG).fetchSemanticsNodes().size
    assertTrue("$drawn", drawn in 1..6)
    rule.onNodeWithContentDescription("Togli ${photos.last().name}").assertIsDisplayed()

    // Tornando indietro la fila resta dove la si lascia: i riquadri che rientrano a meta' non la spostano.
    val row = rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasTestTag(ATTACHMENT_TAG))).fetchSemanticsNode()
    rule.runOnUiThread { row.config[SemanticsActions.ScrollToIndex].action!!(4) }
    settle()
    val fifth = rule.onNode(hasTestTag(ATTACHMENT_TAG) and hasAnyDescendant(hasContentDescription("Togli ${photos[4].name}"))).fetchSemanticsNode()
    assertEquals(with(rule.density) { 16.dp.toPx() }, fifth.positionInRoot.x - row.positionInRoot.x, 1f)
  }

  /** Una foto da 48 megapixel diventa una miniatura della misura del riquadro. */
  @Test
  fun hugePhotoIsReadAtTheSizeOfItsTile() {
    val small = photoThumbnail(testJpeg(8_000, 6_000), height = 128)!!
    assertTrue("${small.width}x${small.height}", small.height in 128..255 && small.width in 128..400)
    assertNull(photoThumbnail(ByteArray(0), height = 128))
  }

  private fun testJpeg(width: Int, height: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 60, it); bitmap.recycle() }.toByteArray()
  }

  /** Telefono girato e testo grande: sotto l'errore della voce il campo resta intero. */
  @Test
  @Config(qualifiers = "it-rIT-w640dp-h360dp-land-xhdpi")
  fun voiceErrorNeverPushesTheFieldOut() {
    mount(AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null))
    rule.onNodeWithText("Apri le chiavi").assertWholeOnScreen()
    rule.onNode(hasSetTextAction()).assertWholeOnScreen()
  }

  private val screenshot get() = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo.jpg", testJpeg(1_280, 576))

  private fun dp(px: Float) = px / rule.activity.resources.displayMetrics.density

  /** Il campo ha almeno un rigo e il tasto finale i suoi 48 dp, interi e sopra la tastiera. */
  private fun assertBarIsWhole(keyboardDp: Int, scale: Float) {
    val metrics = rule.activity.resources.displayMetrics
    val keys = metrics.heightPixels - keyboardDp * metrics.density
    // Il nodo del campo è il testo, senza i margini della capsula.
    val line = with(Density(metrics.density, scale)) { 17.sp.toDp() }
    val field = rule.onNode(hasSetTextAction()).apply { assertWholeOnScreen() }.fetchSemanticsNode().boundsInRoot
    assertTrue("un rigo nel campo: ${dp(field.height)} dp", dp(field.height) >= line.value)
    val action = rule.onNodeWithTag("aria-final-action").apply { assertWholeOnScreen() }.fetchSemanticsNode().boundsInRoot
    assertEquals("il tasto è alto 48 dp", 48f, dp(action.height), 0.5f)
    assertTrue("sopra la tastiera: $field $action, tasti da $keys", maxOf(field.bottom, action.bottom) <= keys + 1f)
  }

  /** D4 · Telefono girato, tastiera, testo al 200 % e schermo allegato: la foto va in riga col testo, il campo resta. */
  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun attachedScreenNeverPushesTheFieldOut() {
    val rig = mount(AssistantState.Idle, attachments = listOf(screenshot), keyboardDp = 200)
    assertBarIsWhole(200, 2f)
    val pearl = rule.onNodeWithTag(SessionOverlayTags.Menu).apply { assertWholeOnScreen() }.fetchSemanticsNode()
    assertEquals("la Perla col suo menu", 48f, dp(pearl.size.height.toFloat()), 0.5f)
    rule.onNodeWithContentDescription("Togli schermo.jpg").assertWholeOnScreen()
    rule.runOnUiThread { rig.controller.draft.value = (1..8).joinToString("\n") { "Riga $it" } }
    settle()
    assertBarIsWhole(200, 2f)
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage("$it/popup-orizzontale-tastiera-allegato-200.png") }

    // Mentre la domanda parte, il tasto resta intero.
    val gate = CompletableDeferred<Unit>()
    coEvery { rig.runtime.preflight(any()) } coAnswers { gate.await() }
    rule.onNodeWithTag("aria-final-action").performClick()
    settle()
    assertBarIsWhole(200, 2f)
    verify(exactly = 0) { rig.runtime.submitIfCurrent(any(), any(), any()) }
    gate.complete(Unit)
    settle()
    verify(exactly = 1) { rig.runtime.submitIfCurrent(match { it.attachments.size == 1 }, any(), any()) }
  }

  /** D4 · Anche lì l'allegato si toglie, con un bersaglio di 48 dp. */
  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun attachedScreenCanStillBeRemoved() {
    val rig = mount(AssistantState.Idle, attachments = listOf(screenshot), keyboardDp = 200)
    val remove = rule.onNodeWithContentDescription("Togli schermo.jpg")
    val seen = remove.fetchSemanticsNode().boundsInRoot
    assertTrue("${dp(seen.width)} × ${dp(seen.height)}", dp(seen.width) >= 47.5f && dp(seen.height) >= 47.5f)
    remove.performClick()
    settle()
    assertTrue(rig.controller.attachments.value.isEmpty())
    assertBarIsWhole(200, 2f)
  }

  /** D4 · Una nota lunga cede il posto alla fila degli allegati e al campo. */
  @Test
  @Config(qualifiers = "it-rIT-w640dp-h360dp-land-xhdpi")
  fun noteNeverCoversTheAttachmentOrTheField() {
    val rig = mount(AssistantState.Idle, attachments = listOf(screenshot), keyboardDp = 0)
    rule.runOnUiThread { rig.controller.notice.value = "Nessuno screenshot: attivalo nelle impostazioni dell'assistente." }
    settle()
    assertBarIsWhole(0, 2f)
    rule.onNodeWithContentDescription("Togli schermo.jpg").assertWholeOnScreen()
    // Il suo tasto si raggiunge scorrendo.
    // `performScrollTo` con l'orologio fermo riprova per sempre: si scorre una volta, e il tempo lo fa andare [settle].
    rule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("Impostazioni assistente"))).onLast()
      .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1_000f) }
    settle()
    rule.onNodeWithText("Impostazioni assistente").assertIsDisplayed()
  }

  private fun field() = rule.onNodeWithTag(SESSION_FIELD_TAG).fetchSemanticsNode().boundsInRoot

  /** Il campo: una capsula da 56 dp; con una foto cresce sopra il testo, e la foto ci sta dentro con la sua X. */
  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun thePhotoSitsInsideTheField() {
    val rig = mount(AssistantState.Idle, attachments = listOf(screenshot), scale = 1f, keyboardDp = 0)
    val withPhoto = field()
    val tile = rule.onNodeWithTag(ATTACHMENT_TAG).fetchSemanticsNode()
    assertEquals(56f + 96f, dp(withPhoto.height), 1f)
    assertEquals("18 dp sopra la foto, per la X", 18f, dp(tile.boundsInRoot.top - withPhoto.top), 1f)
    assertEquals("16 di lato", 16f, dp(tile.boundsInRoot.left - withPhoto.left), 1f)
    assertEquals(74f, dp(tile.size.height.toFloat()), 0.5f)
    val remove = rule.onNodeWithContentDescription("Togli schermo.jpg").apply { assertWholeOnScreen() }.fetchSemanticsNode().boundsInRoot
    assertTrue("la X si tocca su 48 dp, tutta dentro il campo: $remove $withPhoto", dp(remove.height) >= 47.5f && remove.top >= withPhoto.top - 1f)

    rule.runOnUiThread { (rig.controller.attachments as MutableStateFlow).value = emptyList() }
    settle()
    assertEquals(56f, dp(field().height), 1f)
    assertEquals("il bordo basso non si muove", withPhoto.bottom, field().bottom, 1f)
  }

  /** I suggerimenti non tolgono mai il posto al campo: dove ne sta una riga sola stanno in fila sopra di lui. */
  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun suggestionsNeverPushTheFieldOut() {
    mount(AssistantState.Idle, scale = 1f, keyboardDp = 200)
    assertBarIsWhole(200, 1f)
    val row = rule.onNodeWithTag(SessionSuggestionTags.Row).fetchSemanticsNode().boundsInRoot
    assertTrue("in fila: ${dp(row.height)} dp", dp(row.height) < 70f)
    assertTrue("sopra il campo e dentro lo schermo: $row ${field()}", row.bottom <= field().top && row.top >= 0f)
  }

  /** Testo doppio e tastiera girata: se non ci sta una bolla intera non ce n'è nessuna. */
  @Test
  @Config(qualifiers = "it-rIT-w640dp-h360dp-land-xhdpi")
  fun noHalfBubbles() {
    mount(AssistantState.Idle, scale = 2f, keyboardDp = 230)
    assertBarIsWhole(230, 2f)
    rule.onNodeWithTag(SessionSuggestionTags.Row).assertDoesNotExist()
  }

  /** Con la tastiera, una bozza e nessun allegato il campo è la capsula di sempre, 8 dp sopra i tasti. */
  @Test
  @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi")
  fun normalTextWithTheKeyboardKeepsItsMeasures() {
    val rig = mount(AssistantState.Idle, scale = 1f, keyboardDp = 200)
    rule.runOnUiThread { rig.controller.draft.value = "Ciao" }
    settle()
    assertEquals(56f, dp(field().height), 1f)
    assertEquals(8f, 360f - 200f - dp(field().bottom), 1f)
    rule.onNodeWithTag(SessionSuggestionTags.Row).assertDoesNotExist()
    assertBarIsWhole(200, 1f)
  }

  /** Una foto che non si legge dice almeno come si chiama. */
  @Test
  fun unreadablePhotoShowsItsName() {
    mount(AssistantState.Idle, attachments = listOf(PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo-ritaglio.jpg", ByteArray(0))), scale = 1f)
    rule.onNodeWithText("schermo-ritaglio.jpg").assertExists()
  }

  /** «Fermata» sta sotto le parole arrivate, prima e dopo la rilettura della chat. */
  @Test
  fun stoppedIsAlwaysUnderTheText() {
    mount(AssistantState.Cancelled("Che tempo fa?", "Domani a Firenze"), scale = 1f)
    val text = rule.onNodeWithText("Domani a Firenze").fetchSemanticsNode().boundsInRoot
    val stopped = rule.onNodeWithText("Fermata").fetchSemanticsNode().boundsInRoot
    assertTrue("$stopped sotto $text", stopped.top >= text.bottom - 1f)
  }
}
