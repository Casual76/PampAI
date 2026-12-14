package dev.pampa.pampai.feature.assistant.chat

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.antigravity.fluidengine.media.FluidAttachmentPanelTags
import dev.antigravity.fluidengine.media.FluidFakeMediaSource
import dev.pampa.pampai.core.assistant.chat.ComposerActionKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6c («ibrido pulito») · Le novita' del campo sul composer aria-minimale: il «+» apre il pannello di
 * `engine-media` con le fonti (foto, file, scanner, la sorgente di un'altra app) e la fila «Cosa vuoi fare» (C7, senza
 * «Pensa di più»); la pillola «Cerca sul web» che si toglie con la X; il suggerimento della prima volta; l'anello nella
 * capsula prima di Invio che non invia; il tasto incolla che compare solo con un link o un'immagine negli appunti. Dati
 * inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FieldC6cTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val draft = ComposerState("")
  private val web = mutableListOf<Boolean>()
  private var hints = 0
  private val sent = mutableListOf<String>()
  private val attached = mutableListOf<Uri>()

  private fun actions() = ComposerActions(
    onSend = { sent += it; true },
    onWebSearch = { web += it },
    onActionsHintShown = { hints++ },
    attach = { attached += it; true },
  )

  private fun show(
    state: ChatUiState = composerChat(1L),
    model: ComposerModel = ComposerModel(),
    sources: List<dev.antigravity.fluidengine.media.FluidMediaSource> = emptyList(),
  ) {
    val actions = actions()
    rule.setContent { ComposerTestHost(state, draft, actions = actions, model = model, mediaSources = { sources }) }
    rule.waitForIdle()
  }

  private fun openPlus() {
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(800)
    rule.waitForIdle()
  }

  @Test fun plusOpensSourcesAndWhatToDo() {
    show(sources = listOf(FluidFakeMediaSource.sample(count = 6)))
    openPlus()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertIsDisplayed()
    listOf("camera", "photos", "files", SCAN_SOURCE_ID).forEach { id ->
      rule.onNodeWithTag(FluidAttachmentPanelTags.source(id), useUnmergedTree = true).assertExists()
    }
    // La sorgente di un'altra app (Gallery) entra da sola come striscia delle foto.
    rule.onNodeWithTag(FluidAttachmentPanelTags.Recents, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(WHAT_TO_DO_LABEL).performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag(whatToDoTag(ComposerActionKind.WebSearch)).assertExists()
    // Il «+» aperto dice che chiude.
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).assertExists()
  }

  @Test fun webActionArmsPillAndCloses() {
    show()
    openPlus()
    rule.onNodeWithTag(whatToDoTag(ComposerActionKind.WebSearch)).performScrollTo().performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(800)
    rule.waitForIdle()
    assertEquals(listOf(true), web)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
  }

  @Test fun webPillShowsAndRemovesWithX() {
    show(model = ComposerModel(webSearch = true))
    rule.onNodeWithTag(WEB_PILL_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(WEB_PILL_TAG).performClick()
    rule.waitForIdle()
    assertEquals(listOf(false), web)
  }

  @Test fun panelHasNoThinkMore() {
    show()
    openPlus()
    rule.onAllNodes(hasText("Pensa", substring = true, ignoreCase = true), useUnmergedTree = true).fetchSemanticsNodes().let {
      assertTrue("niente «Pensa di più» nel pannello (DC-3): $it", it.isEmpty())
    }
    // Solo le azioni accese oggi: nessuna voce finta per Grafico, Pagina, Immagine o Parla dal vivo.
    ComposerActionKind.entries.filterNot { it.shipped }.forEach { kind ->
      rule.onNodeWithTag(whatToDoTag(kind)).assertDoesNotExist()
    }
  }

  @Test fun hintShownOnceAndMarkedSeen() {
    show(model = ComposerModel(actionsHintSeen = false))
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertExists()
    assertEquals("segnato una volta", 1, hints)
    // Aprendo il «+» il suggerimento ha fatto il suo lavoro.
    openPlus()
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(1, hints)
  }

  @Test fun hintAbsentWhenAlreadySeen() {
    show(model = ComposerModel(actionsHintSeen = true))
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(0, hints)
  }

  @Test fun ringBeforeSendNeverSends() {
    draft.text = "Una bozza da tenere"
    show()
    val ring = rule.onNodeWithTag(ContextRingTag).fetchSemanticsNode().boundsInRoot
    val density = rule.activity.resources.displayMetrics.density
    assertEquals("bersaglio da 48 dp", 48f, ring.width / density, 1f)
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val send = rule.onNodeWithContentDescription("Invia").fetchSemanticsNode().boundsInRoot
    assertTrue("l'anello sta subito prima di Invio: $ring $send", ring.right <= send.left + 1f)
    rule.onNodeWithTag(ContextRingTag).assertExists()
    assertFalse("l'anello non copre il testo: $ring $field", ring.overlaps(field.shrink(2f)))
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.waitForIdle()
    assertTrue("l'anello non invia", sent.isEmpty())
    assertEquals("la bozza resta", "Una bozza da tenere", draft.text)
  }

  @Test fun pasteLinkOnlyWithLinkInClipboard() {
    val clipboard = rule.activity.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("nota", "una frase qualunque"))
    draft.text = "Guarda qui"
    show()
    rule.onNodeWithTag(PASTE_LINK_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(PASTE_IMAGE_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.runOnUiThread {
      clipboard.setPrimaryClip(ClipData(ClipDescription("link", arrayOf(ClipDescription.MIMETYPE_TEXT_URILIST)),
        ClipData.Item(Uri.parse("https://esempio.invalid/gita"))))
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(500)
    rule.waitForIdle()
    rule.onNodeWithTag(PASTE_IMAGE_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(PASTE_LINK_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Incolla il link", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals("Guarda qui https://esempio.invalid/gita", draft.text)
  }

  @Test fun pasteImageAttachesWithDelivery() {
    val file = File(rule.activity.cacheDir, "incolla-prova.png").apply { writeBytes(ByteArray(64) { 7 }) }
    val clipboard = rule.activity.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData(ClipDescription("foto", arrayOf("image/png")), ClipData.Item(Uri.fromFile(file))))
    show()
    rule.onNodeWithTag(PASTE_LINK_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(PASTE_IMAGE_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Incolla l'immagine", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf(Uri.fromFile(file)), attached)
  }

  private fun Rect.shrink(by: Float) = Rect(left + by, top + by, right - by, bottom - by)

  @Test fun fieldRestsOnOneLine() {
    show()
    val field = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val density = rule.activity.resources.displayMetrics.density
    assertTrue("una riga a riposo: ${field.height / density} dp", field.height / density < 64f)
    rule.onNode(hasSetTextAction(), useUnmergedTree = true).assertExists()
    assertNotNull(rule.onNodeWithTag(PLUS_TAG, useUnmergedTree = true).fetchSemanticsNode())
  }
}
