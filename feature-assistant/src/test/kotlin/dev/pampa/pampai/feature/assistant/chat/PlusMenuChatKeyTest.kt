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
 * primo invio (da nessun id a un id): e' la stessa chat, e il menu resta.
 *
 * F6b1, giro 3, punto 3 (verifica 3, rilievo 3) · Ogni altro cambio chiude menu e pannelli, compreso il passaggio da una
 * conversazione a una chat nuova (da un id a nessuno): prima la chiave non cambiava e il menu restava aperto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PlusMenuChatKeyTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val chat = mutableStateOf(composerChat(null))
  private val draft = ComposerState("")

  @Test fun chatSwitchKeepsOnlyTheFirstIdOfANewChat() {
    val switch = ChatSwitch()
    assertEquals(0, switch.keyFor(null))
    assertEquals("la chat nuova riceve il suo id", 0, switch.keyFor(7L))
    assertEquals("la stessa chat", 0, switch.keyFor(7L))
    assertEquals("un'altra conversazione", 1, switch.keyFor(8L))
    assertEquals("da una conversazione a una chat nuova", 2, switch.keyFor(null))
    assertEquals("la stessa chat nuova", 2, switch.keyFor(null))
    assertEquals("la chat nuova riceve il suo id", 2, switch.keyFor(9L))
    val opened = ChatSwitch()
    assertEquals("si parte da una conversazione", 0, opened.keyFor(5L))
    assertEquals("e si passa a una chat nuova", 1, opened.keyFor(null))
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

  /** Giro 3, punto 3 · Nella chat 8 si apre il «+»; una richiesta da fuori porta la Home su una chat nuova: il menu si chiude. */
  @Test fun menuClosesWhenTheConversationBecomesANewChat() {
    chat.value = composerChat(8L)
    rule.setContent { ComposerTestHost(chat.value, draft) }
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    rule.onNodeWithText("Fotocamera").assertIsDisplayed()
    rule.runOnIdle { chat.value = composerChat(null) }
    rule.waitForIdle()
    rule.onNodeWithText("Fotocamera").assertDoesNotExist()
  }
}
