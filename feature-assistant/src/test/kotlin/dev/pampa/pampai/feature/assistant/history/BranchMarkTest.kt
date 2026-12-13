package dev.pampa.pampai.feature.assistant.history

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2-bis (§ 6.8, § 9.5.12) · Il segno del ramo nel cassetto: sulla riga di una chat nata con «Nuova chat da qui»
 * (letto dalla lista, `forkedFromTitle`), anche a chat di partenza cancellata, e non sulle altre; il testo delle righe non si
 * sposta; nelle schede del telefono e nei risultati della ricerca, lo stesso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class BranchMarkTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val now = System.currentTimeMillis()
  private val chats = listOf(
    Conversation(1, "Gita finta al lago", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true),
    Conversation(2, "Gita finta al lago", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true, forkedFromId = 1, forkedFromTitle = "Gita finta al lago"),
    // D-5 · La chat di partenza cancellata: resta un ramo.
    Conversation(3, "Ricetta finta", now, now, null, "app", pinned = false, loadedGroups = emptyList(), autoTitled = true, forkedFromId = null, forkedFromTitle = ""),
  )

  private fun show(cards: Boolean = false, query: String = "", results: HistorySearch = HistorySearch()) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        LazyColumn {
          drawerHistory(items = chats, active = null, query = query, results = results, actions = DrawerRowActions({}, {}, {}, {}), cards = cards)
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun branchRowsCarryTheMark() {
    show()
    rule.onNodeWithTag(DrawerTags.branch(2), useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(DrawerTags.branch(3), useUnmergedTree = true).assertExists()
    assertTrue("non sulle altre", rule.onAllNodesWithTag(DrawerTags.branch(1), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    rule.onNodeWithContentDescription("Continuata da «Gita finta al lago»", useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription("Continuata da «una chat senza titolo»", useUnmergedTree = true).assertExists()
    // Il testo della riga del ramo comincia dove comincia quello delle altre.
    val lefts = rule.onAllNodesWithTag(DrawerTags.conversation(1)).fetchSemanticsNodes().single().boundsInRoot.left to
      rule.onAllNodesWithTag(DrawerTags.conversation(2)).fetchSemanticsNodes().single().boundsInRoot.left
    assertEquals(lefts.first, lefts.second)
    val titles = rule.onAllNodesWithText("Gita finta al lago", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.left }
    assertEquals("il testo non si sposta: $titles", 1, titles.distinct().size)
  }

  @Test
  fun phoneCardsCarryTheMark() {
    show(cards = true)
    rule.onNodeWithTag(DrawerTags.branch(2), useUnmergedTree = true).assertExists()
    assertTrue(rule.onAllNodesWithTag(DrawerTags.branch(1), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
  }

  /**
   * Giro 3 (N-I) · Nella scheda del ramo il titolo non scende: il segno accanto alla data non alza la sua riga, e il titolo sta
   * alla stessa distanza dalla cima della scheda che nelle altre.
   */
  @Test
  fun branchCardTitleDoesNotDrop() {
    show(cards = true)
    fun titleOffset(id: Long): Float {
      val card = rule.onNodeWithTag(DrawerTags.conversation(id)).fetchSemanticsNode().boundsInRoot
      val title = rule.onAllNodesWithText("Gita finta al lago", useUnmergedTree = true).fetchSemanticsNodes()
        .map { it.boundsInRoot }.single { it.top >= card.top && it.bottom <= card.bottom && it.left >= card.left && it.right <= card.right }
      return title.top - card.top
    }
    assertEquals("il titolo del ramo alla stessa altezza", titleOffset(1), titleOffset(2), 0.5f)
  }

  @Test
  fun searchResultsCarryTheMark() {
    val hits = listOf(
      SearchHit(2, "Gita finta al lago", 21, MessageRole.ASSISTANT, "andiamo al lago finto", now, forkedFromId = 1, forkedFromTitle = "Gita finta al lago"),
      SearchHit(1, "Gita finta al lago", 11, MessageRole.ASSISTANT, "andiamo al lago finto", now),
    )
    show(query = "lago", results = HistorySearch("lago", hits))
    rule.onNodeWithTag(DrawerTags.branch(2), useUnmergedTree = true).assertExists()
    assertTrue(rule.onAllNodesWithTag(DrawerTags.branch(1), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
  }
}
