package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.media.FluidAttachmentPanelTags
import dev.antigravity.fluidengine.ui.fluid.*
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il composer è sopra la pagina registrata, come in ChatRoute. Un velo che la ridisegna copre il campo.
 *
 * F12.pampai.6c («ibrido pulito») · Restano le prove del vetro del composer (aria-icone-vetro: il disco di Invio da 34 dp
 * nel bersaglio da 48, la tinta della barra quando c'e' qualcosa da inviare), del contesto e dei due tocchi su Invio; il «+»
 * apre il pannello di `engine-media` al posto della tastiera ([ChatPlusHost], come in ChatRoute): la bozza resta, Strumenti
 * ha la sua pagina con Indietro, il «+» aperto dice che chiude e Tab ci entra, il pannello e' della chat aperta. Il raggio
 * di 32 dp, il menu sopra la barra alzata e fermo durante il volo erano del menu di vetro di prima, che il pannello sostituisce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposerPopoverTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val draft = ComposerState("E per il ritorno?")
  private var sent = 0
  private val notices = mutableListOf<String>()
  private var plugin: String? = null
  private var camera: CameraShot? = null
  private val chat = androidx.compose.runtime.mutableStateOf<ChatUiState?>(null)
  private val raised = androidx.compose.runtime.mutableIntStateOf(0)
  private var inputModes: androidx.compose.ui.input.InputModeManager? = null
  private var modalHost: FluidGlassModalHostState? = null
  private var send: suspend (String) -> Boolean = { sent++; true }

  private fun chatState(id: Long, dark: Boolean = false) = ChatUiState(
    conversation = ChatVmFixture.conversation(id),
    messages = listOf(ChatVmFixture.question(1L).copy(conversationId = id)),
    settings = AiSettings(enabled = true),
    keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L)),
    context = ContextEstimate(32_000, 128_000, measured = !dark),
  )

  private fun show(dark: Boolean = false, scale: Float = 1f, reduced: Boolean = false, lift: Int = 0) {
    chat.value = chatState(1L, dark)
    raised.intValue = lift
    val model = ComposerModel(plugins = listOf(PluginOption("viaggio", "Viaggio", "Spostamenti e percorsi")))
    val actions = ComposerActions(onSend = { send(it) }, onPlugin = { plugin = it }, onNotice = { notices += it }, camera = camera)
    rule.setContent {
      val state = requireNotNull(chat.value)
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
        PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
          val host = rememberFluidGlassModalHostState()
          modalHost = host
          inputModes = androidx.compose.ui.platform.LocalInputModeManager.current
          val backdrop = rememberGlassBackdrop()
          CompositionLocalProvider(
            LocalFluidGlassModalHostState provides host,
            LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          ) {
            val plus = rememberChatPlus(actions)
            Box(Modifier.fillMaxSize().testTag("pagina-e-menu")) {
              ChatPlusHost(plus, state, model, actions, mediaSources = { emptyList() }) {
              Box(Modifier.fillMaxSize().testTag("pagina").fluidGlassModalObscured()) {
                Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)
                  .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(24.dp)) {
                  Spacer(Modifier.height(64.dp))
                  dev.antigravity.fluidengine.aiui.chat.FluidUserBubble(
                    text = "Domani vado a Bologna in treno.",
                    strings = AriaQuestion.Strings,
                    glass = AriaQuestion.Glass,
                    markdown = true,
                    collapse = AriaQuestion.Collapse,
                    shape = AriaQuestion.Shape,
                    colors = AriaQuestion.colors(),
                    tail = AriaQuestion.Tail,
                  )
                  Spacer(Modifier.height(24.dp))
                  Text("A che ora parti?", style = MaterialTheme.typography.bodyLarge)
                }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = raised.intValue.dp).padding(horizontal = 12.dp, vertical = 20.dp)) {
                  Composer(backdrop, state, draft, model = model, actions = actions, plus = plus)
                }
              }
              }
              FluidGlassModalHost(host, backdrop)
            }
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun capture(name: String) {
    System.getenv("SCREENSHOT_DIR")?.let { dir ->
      rule.onNodeWithTag("pagina-e-menu", useUnmergedTree = true)
        .captureRoboImage(File(dir, "aria-menu-$name.png").absolutePath)
    }
  }

  private fun back() {
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
  }

  private fun assertPageVisible() {
    val page = rule.onNodeWithTag("pagina", useUnmergedTree = true).fetchSemanticsNode()
    assertFalse("la pagina sotto rimane accessibile", SemanticsProperties.HideFromAccessibility in page.config)
    rule.onNodeWithText("E per il ritorno?", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithContentDescription("Invia").assertIsDisplayed()
    rule.onNode(hasContentDescription(PLUS_LABEL) or hasContentDescription(PLUS_CLOSE_LABEL)).assertIsDisplayed()
    assertEquals("E per il ritorno?", draft.text)
    assertEquals(0, sent)
  }

  @Test fun fullTrayStopsCameraBeforePermissionOrCapture() {
    show()
    val files = List(5) { PendingAttachment(AttachmentKind.DOCUMENT, "text/plain", "nota-$it.txt", byteArrayOf(1)) }
    rule.runOnIdle { chat.value = chatState(1L).copy(attachments = files) }
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.onNodeWithText("Fotocamera").performClick()
    rule.runOnIdle {
      assertEquals(listOf("Al massimo 5 allegati per messaggio."), notices)
      assertTrue(File(rule.activity.cacheDir, "camera").listFiles().isNullOrEmpty())
    }
  }

  /** Processo chiuso o schermo diviso: la fotocamera non ha mai risposto, e il tasto deve aprirla di nuovo. */
  @Test fun aShotWithoutAnswerDoesNotBlockTheNextOne() {
    shadowOf(rule.activity.application).grantPermissions(Manifest.permission.CAMERA)
    val lost = AttachmentFiles.newCameraCapture(rule.activity)
    val shot = CameraShot(CoroutineScope(Dispatchers.Unconfined), SavedStateHandle()) { true }
    shot.start(lost)
    camera = shot
    show()
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.onNodeWithText("Fotocamera").performClick()
    rule.runOnIdle {
      assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, shadowOf(rule.activity).nextStartedActivityForResult?.intent?.action)
      assertFalse(lost.file.exists())
      assertTrue(shot.pending)
      assertTrue(notices.isEmpty())
      shot.discard()
    }
  }

  @Test fun sendDiscIsSmallerThanItsTouchTargetAndGoesAwayWithTheDraft() {
    show()
    val disc = rule.onNodeWithTag("aria-send-fill", useUnmergedTree = true)
    val target = rule.onNodeWithTag("aria-final-action", useUnmergedTree = true)
    target.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    disc.assertWidthIsEqualTo(34.dp).assertHeightIsEqualTo(34.dp)
    capture("invio")
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performTextClearance()
    disc.assertDoesNotExist()
    target.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    capture("vuoto")
    field.performTextInput("Di nuovo")
    disc.assertIsDisplayed()
    assertEquals(0, sent)
  }

  @Test fun contextKeepsFocusAndBarVisible() {
    show(dark = true)
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performClick()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    capture("contesto-scuro")
    assertPageVisible()
    field.assertIsFocused()
    back()
    rule.onNodeWithText("25%", substring = true).assertDoesNotExist()
    assertPageVisible()
  }

  /**
   * Verifica 1 (chat, rilievo 3) · Il pannello del contesto e quello del «+» sono della chat aperta: se cambia, si chiudono
   * (F12.pampai.6c: il pannello del «+» lo chiude il suo host, `panel.close()`).
   */
  @Test fun panelsCloseWhenTheChatChanges() {
    show()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    rule.runOnIdle { chat.value = chatState(2L) }
    rule.waitForIdle()
    rule.onNodeWithText("25%", substring = true).assertDoesNotExist()
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { chat.value = chatState(3L) }
    rule.waitForIdle()
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    rule.onNodeWithContentDescription(PLUS_LABEL).assertIsDisplayed()
  }

  /**
   * F12.pampai.6c · Il «+» apre il pannello di engine-media al posto della tastiera: la pagina resta accessibile, il composer
   * resta tutto in vista sopra il pannello con la sua bozza, e Invio col pannello aperto manda la domanda e lo chiude.
   */
  @Test fun plusKeepsDraftAndSendCloses() {
    show()
    val closed = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertIsDisplayed()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    capture("pannello")
    assertPageVisible()
    val open = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val panel = rule.onNodeWithTag(FluidAttachmentPanelTags.Panel, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("il composer sta sopra il pannello: $open $panel", open.bottom <= panel.top + 1f)
    assertEquals("il composer non cambia misura", closed.height, open.height, 1f)
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.waitForIdle()
    assertEquals(1, sent)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
  }

  /** F12.pampai.6c · Strumenti ha la sua pagina nel pannello, Indietro torna, la scelta chiude e la bozza resta. */
  @Test fun pluginPageAndBackReturns() {
    show(dark = true)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Strumenti").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Viaggio").assertIsDisplayed()
    capture("plugin")
    back()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithText("Strumenti").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Viaggio").performClick()
    rule.waitForIdle()
    assertEquals("viaggio", plugin)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    assertPageVisible()
  }

  /** C1 · Premere Indietro di sistema sul pannello del «+» (pagina principale) chiude il pannello senza uscire dalla chat. */
  @Test fun backClosesPlusPanelOnMainPage() {
    show()
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(600)
    rule.waitForIdle()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertIsDisplayed()
    back()
    rule.mainClock.advanceTimeBy(600)
    rule.waitForIdle()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    assertPageVisible()
  }

  /** Testo al 200 % e «Riduci movimento»: il pannello del «+» e quello del contesto scorrono fino in fondo. */
  @Test fun reducedLargePanelsRemainScrollable() {
    show(scale = 2f, reduced = true)
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    capture("testo-grande")
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).performScrollTo().assertIsDisplayed()
    capture("contesto-grande")
    back()
    assertPageVisible()
  }

  /**
   * Verifica 1 (chat, rilievo 5) · A pannello aperto il «+» dice che chiude il menu, e con la tastiera fisica Tab dal «+» entra
   * nel pannello (che sta dopo tutta la pagina e altrimenti arriverebbe per ultimo).
   */
  @Test fun plusSaysItClosesAndTabEntersPanel() {
    show()
    rule.onNode(hasSetTextAction(), useUnmergedTree = true).performClick()
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithContentDescription("Allega o scegli").assertDoesNotExist()
    val plus = rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL)
    plus.assertIsDisplayed()
    // La tastiera fisica: il fuoco sul «+» (in modo tastiera, come dopo un Tab), poi Tab entra nel menu.
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    rule.runOnIdle { requireNotNull(inputModes).requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
    plus.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
    plus.assertIsFocused()
    // I tasti vanno alla radice della pagina, dove sta il fuoco.
    val page = rule.onAllNodes(isRoot()).onFirst()
    page.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Tab) }
    rule.waitForIdle()
    rule.onNode(isFocused() and (hasText("Fotocamera") or hasAnyDescendant(hasText("Fotocamera"))), useUnmergedTree = true)
      .assertExists()
    plus.performClick()
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
    rule.onNodeWithContentDescription("Allega o scegli").assertIsDisplayed()
  }

  /**
   * Verifica 1 (chat, rilievo 7) · Due tocchi rapidi su Invio: il secondo cade sullo Stop comparso al suo posto e non annulla la
   * domanda appena partita. Passati STOP_GUARD_MS lo Stop torna a fermare.
   */
  @Test fun quickSecondTapOnSendDoesNotStopTheQuestion() {
    val gate = kotlinx.coroutines.CompletableDeferred<Boolean>()
    var cancelled = 0
    send = {
      sent++
      try { gate.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled++; throw e }
    }
    show()
    val target = rule.onNodeWithTag("aria-final-action", useUnmergedTree = true)
    target.performClick()
    rule.waitForIdle()
    assertEquals(1, sent)
    target.performClick()
    rule.waitForIdle()
    assertEquals("il secondo tocco ravvicinato non ferma", 0, cancelled)
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(STOP_GUARD_MS + 50))
    target.performClick()
    rule.waitForIdle()
    assertEquals("dopo la pausa lo Stop ferma davvero", 1, cancelled)
    assertEquals(1, sent)
  }

  /**
   * Verifica 1 (chat, rilievo 4) · Con qualcosa da inviare tutta la barra prende la tinta dell'accento (16%), anche coi soli
   * allegati; svuotata torna neutra. Si legge il colore della capsula vicino al bordo basso, lontano da testo e tasti.
   */
  @Test fun wholeBarTintsWhenThereIsSomethingToSend() {
    draft.text = ""
    show(reduced = true)
    fun sample(): FloatArray {
      val file = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots", "aria-tinta-${System.nanoTime()}.png")
      file.parentFile?.mkdirs()
      rule.onNodeWithTag("aria-composer").captureRoboImage(file.absolutePath)
      val image = requireNotNull(android.graphics.BitmapFactory.decodeFile(file.absolutePath))
      file.delete()
      val sum = FloatArray(3)
      var n = 0
      for (y in image.height - 7 until image.height - 3) for (x in (image.width * 0.35f).toInt() until (image.width * 0.45f).toInt()) {
        val c = image.getPixel(x, y)
        sum[0] += (c shr 16 and 0xFF).toFloat(); sum[1] += (c shr 8 and 0xFF).toFloat(); sum[2] += (c and 0xFF).toFloat(); n++
      }
      return FloatArray(3) { sum[it] / n }
    }
    fun distance(a: FloatArray, b: FloatArray) = kotlin.math.sqrt((0..2).sumOf { ((a[it] - b[it]) * (a[it] - b[it])).toDouble() })
    val empty = sample()
    // Il testo si scrive nello stato e non col dito: col campo a fuoco il cursore lampeggia e la cattura non trova mai la quiete.
    rule.runOnIdle { draft.text = "Da mandare" }
    rule.waitForIdle()
    val text = sample()
    rule.runOnIdle { draft.text = "" }
    rule.runOnIdle {
      chat.value = requireNotNull(chat.value).copy(attachments = listOf(
        dev.pampa.pampai.core.assistant.attachments.PendingAttachment(
          dev.pampa.pampai.core.assistant.db.AttachmentKind.IMAGE, "image/png", "foto-di-prova.png", ByteArray(4))))
    }
    rule.waitForIdle()
    val attachments = sample()
    rule.runOnIdle { chat.value = requireNotNull(chat.value).copy(attachments = emptyList()) }
    rule.waitForIdle()
    val cleared = sample()
    assertTrue("il testo cambia la barra: ${empty.toList()} → ${text.toList()}", distance(empty, text) > 6.0)
    assertTrue("i soli allegati la tingono come il testo: ${attachments.toList()}", distance(attachments, text) < distance(attachments, empty))
    assertTrue("svuotata torna neutra: ${cleared.toList()}", distance(cleared, empty) < 2.0)
  }


}
