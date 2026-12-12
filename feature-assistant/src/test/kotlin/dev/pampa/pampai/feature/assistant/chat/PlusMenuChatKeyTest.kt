package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 2, punto 8 (verifica 2, nota 4) · Il menu «+» si chiudeva anche quando la chat nuova riceveva il suo id al
 * primo invio (da nessun id a un id): e' la stessa chat. Si chiude solo passando da una conversazione esistente a un'altra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PlusMenuChatKeyTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val chat = mutableStateOf(composerChat(null))
  private val draft = ComposerState("")

  @Test fun chatSwitchCountsOnlyExistingConversations() {
    val switch = ChatSwitch()
    assertEquals(0, switch.keyFor(null))
    assertEquals("la chat nuova riceve il suo id", 0, switch.keyFor(7L))
    assertEquals("la stessa chat", 0, switch.keyFor(7L))
    assertEquals("un'altra conversazione", 1, switch.keyFor(8L))
    assertEquals("una chat nuova", 1, switch.keyFor(null))
    assertEquals("che riceve il suo id", 1, switch.keyFor(9L))
  }

  @Test fun menuStaysOpenWhenTheNewChatIsSaved() {
    rule.setContent { ComposerTestHost(chat.value, draft) }
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { chat.value = composerChat(5L) }
    rule.waitForIdle()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { chat.value = composerChat(6L) }
    rule.waitForIdle()
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
  }
}
