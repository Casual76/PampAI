package dev.pampa.pampai.feature.assistant.history

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La ricerca nelle conversazioni dice sempre il vero: fra una lettera e l'altra restano i risultati di prima con la loro
 * parola, e una ricerca non riuscita non diventa «Niente per…».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class HistorySearchHonestyTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val now = System.currentTimeMillis()
  private val chats = listOf(
    Conversation(1L, "Viaggio a Lisbona", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true),
    Conversation(2L, "Viaggetto al lago", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true),
  )
  private fun hit(chat: Conversation, message: Long, text: String) = SearchHit(chat.id, chat.title, message, MessageRole.ASSISTANT, text, now)

  private var query by mutableStateOf("viag")
  private var results by mutableStateOf(HistorySearch("viag", listOf(hit(chats[0], 11L, "il viaggio dura tre ore"))))
  private val opened = mutableListOf<Long>()
  private var retries = 0

  private fun show() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          PhoneHistoryPage(query, { query = it }, onBack = {}, onNewChat = {}, menu = { emptyList() }) {
            drawerHistory(chats, 1L, query, results,
              DrawerRowActions(open = { opened += it }, rename = {}, delete = {}, pin = {}, openHit = { opened += it.conversationId }, retrySearch = { retries++ }),
              cards = true, showDeleteAll = false)
          }
        }
      }
    }
    rule.waitForIdle()
  }

  @Test fun resultsStayWithTheirWordUntilTheNewOnesArrive() {
    show()
    rule.onNodeWithText("Risultati per «viag»").assertIsDisplayed()
    rule.runOnIdle { query = "viagge" }
    rule.waitForIdle()
    // Ancora quelli di prima, e la riga in cima dice di quale parola sono.
    rule.onNodeWithTag(DrawerTags.hitTitle(1L)).assertIsDisplayed()
    rule.onNodeWithText("Risultati per «viag»").assertIsDisplayed()
    rule.onNodeWithText("Risultati per «viagge»").assertDoesNotExist()
    // Chi tocca apre quello che legge.
    rule.onNodeWithTag(DrawerTags.hitTitle(1L)).performClick()
    rule.runOnIdle { assertEquals(listOf(1L), opened) }
    rule.runOnIdle { results = HistorySearch("viagge", listOf(hit(chats[1], 21L, "un viaggetto breve"))) }
    rule.waitForIdle()
    rule.onNodeWithText("Risultati per «viagge»").assertIsDisplayed()
    rule.onNodeWithTag(DrawerTags.hitTitle(1L)).assertDoesNotExist()
    rule.onNodeWithTag(DrawerTags.hit(21L)).performClick()
    rule.runOnIdle { assertEquals(listOf(1L, 2L), opened) }
  }

  @Test fun waitingAndEmptyAreDifferentThings() {
    results = HistorySearch()
    show()
    rule.onNodeWithText("Cerco «viag»…").assertIsDisplayed()
    rule.onNodeWithText("Niente per", substring = true).assertDoesNotExist()
    rule.runOnIdle { results = HistorySearch("viag") }
    rule.waitForIdle()
    rule.onNodeWithText("Niente per «viag»").assertIsDisplayed()
  }

  @Test fun failureHasItsOwnWordsAndRetry() {
    results = HistorySearch("viag", failed = true)
    show()
    rule.onNodeWithText("Non sono riuscita a cercare. Le tue conversazioni ci sono ancora.").assertIsDisplayed()
    rule.onNodeWithText("Niente per", substring = true).assertDoesNotExist()
    rule.onNodeWithText("Riprova").assertIsDisplayed().performClick()
    rule.runOnIdle { assertEquals(1, retries) }
  }

  /** Dal ViewModel vero: l'errore si vede come errore, e «Riprova» cerca di nuovo la stessa parola. */
  @Test fun viewModelReportsFailureAndRetries() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val found = listOf(hit(chats[0], 11L, "il viaggio dura tre ore"))
    var broken = true
    val f = ChatVmFixture(context) { repo ->
      coEvery { repo.search(any(), any(), any()) } answers { if (broken) throw IllegalStateException("indice di prova rotto") else found }
    }
    val history = HistoryViewModel(f.conversations, f.runtime, f.engine)
    fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SearchDebounceMillis + 50))
    settle()
    history.setQuery("viag")
    settle()
    assertEquals(HistorySearch("viag", failed = true), history.results.value)
    broken = false
    history.retrySearch()
    settle()
    assertEquals(HistorySearch("viag", found), history.results.value)
    coVerify(exactly = 2) { f.conversations.search("viag", any(), any()) }
  }

  @Test fun largeTextUsesOneColumn() {
    assertTrue(historyInTwoColumns(360, 1f))
    assertTrue(historyInTwoColumns(400, 1.15f))
    assertFalse(historyInTwoColumns(360, 1.15f))
    assertFalse(historyInTwoColumns(412, 1.3f))
    assertFalse(historyInTwoColumns(400, 2f))
    assertFalse(historyInTwoColumns(320, 1f))
  }

  @Test fun deleteAllCountsProperly() {
    assertEquals("L'unica conversazione che hai, con messaggi e allegati. Non si può annullare.", deleteAllMessage(1))
    assertEquals("Tutte le 3 conversazioni, con messaggi e allegati. Non si può annullare.", deleteAllMessage(3))
  }
}
