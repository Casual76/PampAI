package dev.pampa.pampai.feature.assistant.chat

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
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il composer è sopra la pagina registrata, come in ChatRoute. Un velo che la ridisegna copre il campo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposerPopoverTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val draft = ComposerState("E per il ritorno?")
  private var sent = 0
  private var plugin: String? = null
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
            Box(Modifier.fillMaxSize().testTag("pagina-e-menu")) {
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
                  Composer(
                    backdrop, state, draft,
                    model = ComposerModel(plugins = listOf(PluginOption("viaggio", "Viaggio", "Spostamenti e percorsi"))),
                    actions = ComposerActions(onSend = { send(it) }, onPlugin = { plugin = it }),
                  )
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

  @Test fun plusLeavesDraftVisibleAndOutsideTapOnlyCloses() {
    show()
    val field = rule.onNode(hasSetTextAction(), useUnmergedTree = true)
    field.performClick()
    capture("chiuso")
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).assertWidthIsAtLeast(330.dp)
    for (art in listOf("Camera", "Photos", "Files")) {
      rule.onNodeWithTag("aria-art-$art", useUnmergedTree = true).assertIsDisplayed()
    }
    capture("allegati")
    assertPageVisible()
    field.assertIsFocused()
    val composer = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val last = rule.onNodeWithText("Nuova chat temporanea").fetchSemanticsNode().boundsInRoot
    assertTrue("il menu è sopra la bozza", last.bottom < composer.top)
    // Un tocco vero sopra Invio attraverserebbe un pannello passante.
    rule.onNodeWithContentDescription("Invia").performTouchInput { click() }
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
    assertPageVisible()
  }

  @Test fun pluginClosesOnSelectionAndBackReturns() {
    show(dark = true)
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    capture("allegati-scuro")
    rule.onNodeWithText("Strumenti").performClick()
    rule.onNodeWithText("Viaggio").assertIsDisplayed()
    capture("plugin")
    back()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithText("Strumenti").performClick()
    rule.onNodeWithText("Viaggio").performClick()
    rule.onNodeWithText("Viaggio").assertDoesNotExist()
    assertEquals("viaggio", plugin)
    assertPageVisible()
  }

  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun raisedComposerKeepsMenuAboveField() {
    draft.text = "Prima riga\nSeconda riga\nTerza riga\nQuarta riga"
    show(lift = 24)
    val bar = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    val panel = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    capture("orizzontale")
    assertTrue("pannello $panel, barra $bar", panel.bottom <= bar.top)
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    val info = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("pannello $info, barra $bar", info.bottom <= bar.top)
  }

  @Test fun draftDoesNotMoveDuringMenuFlight() {
    show()
    fun bar() = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val before = bar()
    rule.mainClock.autoAdvance = false
    fun frames(stage: String) {
      repeat(24) { frame ->
        rule.mainClock.advanceTimeByFrame()
        assertPageVisible()
        assertEquals("$stage, fotogramma $frame", before, bar())
        if (frame == 4 || frame == 10) capture("$stage-$frame")
      }
    }
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    frames("apertura")
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    frames("chiusura")
    rule.mainClock.autoAdvance = true
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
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

  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun reducedLargeMenusRemainScrollable() {
    show(scale = 2f, reduced = true)
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    capture("testo-grande")
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.onNodeWithText("25%", substring = true).performScrollTo().assertIsDisplayed()
    capture("contesto-grande")
    back()
    assertPageVisible()
  }

  /**
   * Verifica 1 (chat, rilievo 2) · In orizzontale con la tastiera aperta e quattro righe di bozza la barra arriva in alto: sopra
   * resta meno di due tasti. Il pannello non scende piu' sopra il «+» (cioe' sulla bozza): si accorcia sopra la barra e scorre.
   * Robolectric non ha la tastiera: la barra si alza a mano finche' il suo bordo e' a 100 dp dall'alto.
   */
  @Test @Config(qualifiers = "w640dp-h340dp-land-xxhdpi")
  fun keyboardRaisedDraftStaysVisibleUnderShortenedPanel() {
    draft.text = "Prima riga\nSeconda riga\nTerza riga\nQuarta riga"
    show(lift = 0)
    fun bar() = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val density = rule.density.density
    // Giro 3, punto 1: il campo non sale piu' sotto il velo della barra in alto (`topOverlayInset`, 110,4 dp qui), quindi
    // con il bordo a 100 dp dall'alto le quattro righe non ci sono piu': il campo ne tiene una, alta 48 dp, e il resto
    // della bozza scorre dentro. Si porta il fondo della barra a 148 dp.
    val bottom = bar().bottom / density
    rule.runOnIdle { raised.intValue = (bottom - 148f).toInt() }
    rule.waitForIdle()
    val raisedBar = bar()
    assertTrue("barra alzata: ${raisedBar.top / density} dp", raisedBar.top / density in 95f..105f)
    for (open in listOf<() -> Unit>(
      { rule.onNodeWithContentDescription("Allega o scegli").performClick() },
      { rule.onNodeWithTag(ContextRingTag).performClick() },
    )) {
      open()
      rule.waitForIdle()
      val panel = rule.onNodeWithTag("aria-composer-popover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      capture("tastiera-${panel.height.toInt()}")
      assertTrue("pannello $panel, barra $raisedBar", panel.bottom <= raisedBar.top + 1f)
      rule.onNodeWithText("Quarta riga", substring = true, useUnmergedTree = true).assertIsDisplayed()
      back()
    }
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
  }

  /** Verifica 1 (chat, rilievo 3) · Il pannello del contesto e il menu del «+» sono della chat aperta: se cambia, si chiudono. */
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
  }

  /**
   * Verifica 1 (chat, rilievo 5) · A menu aperto il «+» dice che chiude il menu, e con la tastiera fisica Tab dal «+» entra nel
   * menu (il contenuto vive nell'host alla radice e altrimenti arriverebbe per ultimo).
   */
  @Test fun plusSaysItClosesAndTabEntersTheMenu() {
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
    // Il pannello parallelo ha una finestra sua: i tasti vanno alla radice della pagina, dove sta il fuoco.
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

  /** R38 (P-71) · Il menu «+» passa `popoverRadius = 32.dp` al portale; il ring del contesto resta sul raggio di serie (null). */
  @Test fun plusPopoverUses32dpRadius() {
    show(reduced = true)
    fun activeRadius(): androidx.compose.ui.unit.Dp? {
      val host = requireNotNull(modalHost)
      val entriesField = host.javaClass.getDeclaredField("entries").apply { isAccessible = true }
      val entries = entriesField.get(host) as List<*>
      val active = entries.lastOrNull { entry ->
        if (entry == null) return@lastOrNull false
        val getVisible = entry.javaClass.declaredMethods.first { it.name.startsWith("getVisible") && it.parameterCount == 0 }
        getVisible.isAccessible = true
        getVisible.invoke(entry) == true
      } ?: error("nessun modale attivo")
      val getRadius = active.javaClass.declaredMethods.first { it.name.startsWith("getPopoverRadius") && it.parameterCount == 0 }
      getRadius.isAccessible = true
      return getRadius.invoke(active) as? androidx.compose.ui.unit.Dp
    }
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    assertEquals(32.dp, activeRadius())
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    assertNull("il ring del contesto usa il raggio di serie (22 dp)", activeRadius())
  }
}
