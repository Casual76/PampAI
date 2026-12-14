package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il «+» e il contesto del campo. F12.pampai.6c: il «+» apre il pannello di `engine-media` al posto della tastiera (non piu'
 * il menu di vetro sopra la barra): la bozza resta, Strumenti ha la sua pagina con Indietro, il contesto apre il suo pannello
 * dall'anello; tutti e due sono della chat aperta. Le prove del menu di prima che parlavano del suo vetro (il disco di
 * Invio, la tinta della barra, il raggio di 32 dp del menu, il menu sopra la barra alzata) non hanno piu' oggetto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ComposerPopoverTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val draft = ComposerState("E per il ritorno?")
  private var sent = 0
  private var plugin: String? = null
  private val chat = mutableStateOf<ChatUiState?>(null)
  private var send: suspend (String) -> Boolean = { sent++; true }

  private fun chatState(id: Long) = ChatUiState(
    conversation = ChatVmFixture.conversation(id),
    messages = listOf(ChatVmFixture.question(1L).copy(conversationId = id)),
    settings = AiSettings(enabled = true),
    keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L)),
    context = ContextEstimate(32_000, 128_000, measured = true),
  )

  private fun show(scale: Float = 1f, reduced: Boolean = false) {
    chat.value = chatState(1L)
    val actions = ComposerActions(onSend = { send(it) }, onPlugin = { plugin = it })
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
        ComposerTestHost(
          requireNotNull(chat.value), draft, actions = actions, reduced = reduced,
          model = ComposerModel(plugins = listOf(PluginOption("viaggio", "Viaggio", "Spostamenti e percorsi"))),
        )
      }
    }
    rule.waitForIdle()
  }

  private fun settle() {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(800)
    rule.waitForIdle()
  }

  private fun back() {
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
  }

  private fun openPlus() {
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    settle()
  }

  @Test fun plusKeepsDraftAndSendCloses() {
    show()
    openPlus()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithText("E per il ritorno?", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).assertIsDisplayed()
    assertEquals("E per il ritorno?", draft.text)
    // Invio dal campo col pannello aperto: parte e il pannello si chiude.
    rule.onNodeWithContentDescription("Invia").performClick()
    settle()
    assertEquals(1, sent)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
  }

  @Test fun pluginPageAndBackReturns() {
    show()
    openPlus()
    rule.onNodeWithText("Strumenti").performScrollTo().performClick()
    settle()
    rule.onNodeWithText("Viaggio").assertIsDisplayed()
    back()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.onNodeWithText("Strumenti").performScrollTo().performClick()
    settle()
    rule.onNodeWithText("Viaggio").performClick()
    settle()
    assertEquals("viaggio", plugin)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    assertEquals("E per il ritorno?", draft.text)
    assertEquals(0, sent)
  }

  @Test fun contextKeepsDraftAndBackCloses() {
    show()
    rule.onNodeWithTag(ContextRingTag).performClick()
    settle()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    rule.onNodeWithText("E per il ritorno?", useUnmergedTree = true).assertIsDisplayed()
    back()
    rule.onNodeWithText("25%", substring = true).assertDoesNotExist()
    assertEquals("E per il ritorno?", draft.text)
    assertEquals(0, sent)
  }

  @Test fun reducedLargePanelScrolls() {
    show(scale = 2f, reduced = true)
    openPlus()
    rule.onNodeWithText("Nuova chat temporanea").performScrollTo().assertIsDisplayed()
    back()
    rule.onNodeWithTag(ContextRingTag).performClick()
    settle()
    rule.onNodeWithText("25%", substring = true).performScrollTo().assertIsDisplayed()
  }

  /** Verifica 1 (chat, rilievo 3) · Il pannello del contesto e quello del «+» sono della chat aperta: se cambia, si chiudono. */
  @Test fun panelsCloseWhenTheChatChanges() {
    show()
    rule.onNodeWithTag(ContextRingTag).performClick()
    settle()
    rule.onNodeWithText("25%", substring = true).assertIsDisplayed()
    rule.runOnIdle { chat.value = chatState(2L) }
    settle()
    rule.onNodeWithText("25%", substring = true).assertDoesNotExist()
    openPlus()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { chat.value = chatState(3L) }
    settle()
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
  }

  /**
   * Verifica 1 (chat, rilievo 7) · Due tocchi rapidi su Invio: il secondo cade sullo Stop comparso al suo posto e non annulla la
   * domanda appena partita. Passati STOP_GUARD_MS (e la finestra del cancello dell'engine) lo Stop torna a fermare.
   */
  @Test fun quickSecondTapOnSendDoesNotStop() {
    val gate = kotlinx.coroutines.CompletableDeferred<Boolean>()
    var cancelled = 0
    send = {
      sent++
      try { gate.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled++; throw e }
    }
    show()
    rule.onNodeWithContentDescription("Invia").performClick()
    rule.waitForIdle()
    assertEquals(1, sent)
    rule.onNodeWithContentDescription(AriaChatStrings.stop).performClick()
    rule.waitForIdle()
    assertEquals("il secondo tocco ravvicinato non ferma", 0, cancelled)
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(STOP_GUARD_MS + 50))
    Thread.sleep(FIELD_GATE_MS)
    rule.onNodeWithContentDescription(AriaChatStrings.stop).performClick()
    rule.waitForIdle()
    assertEquals("dopo la pausa lo Stop ferma davvero", 1, cancelled)
    assertEquals(1, sent)
  }
}
