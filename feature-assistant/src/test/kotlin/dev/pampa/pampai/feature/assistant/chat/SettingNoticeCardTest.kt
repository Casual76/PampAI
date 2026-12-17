package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.20b · La card «Ho cambiato un'impostazione» in chat (§ 7.2.1): da sola con Annulla e Cronologia; annullata;
 * persistente dopo una lettura («Dopo aver letto …», Annulla e Chiudi); mai raggruppata con i ricordi in «N cambi»; tre
 * cambi nello stesso messaggio fanno tre card, ognuna col suo Annulla.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class SettingNoticeCardTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun setting(id: String, text: String, before: String, after: String, source: String? = null) = PersistedMemoryNotice(
    id = "setting-$id",
    kind = PersistedMemoryNotice.KIND_SETTING_CHANGED,
    text = text,
    atMillis = 1L,
    settingChangeId = id,
    settingKey = "suggerimenti",
    settingBefore = before,
    settingAfter = after,
    settingSource = source,
    settingSticky = source != null,
  )

  private val followUps = setting("c1", "Ho spento i suggerimenti", "Acceso", "Spento")
  private val theme = setting("c2", "Ho messo il tema scuro", "Sistema", "Scuro")
  private val haptics = setting("c3", "Ho messo l'aptica: forte", "Normale", "Forte")
  private val remembered = PersistedMemoryNotice("n1", AiMemoryNotice.KindRemembered, memoryId = "m1", text = "Ricordo di prova: ama il mare", atMillis = 1L)

  private val undone = mutableListOf<Pair<Long, String>>()
  private val dismissed = mutableListOf<Pair<Long, String>>()
  private var history = 0

  private fun show(notices: List<PersistedMemoryNotice>) {
    val message: Message = ChatVmFixture.answer(11, 10, "Risposta di prova finita.").copy(memoryNotices = notices)
    val actions = AnswerActions(
      onUndoSetting = { messageId, id -> undone += messageId to id },
      onDismissSetting = { messageId, id -> dismissed += messageId to id },
      onOpenSettingChanges = { history++ },
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            AssistantMessage(message, null, null, null, actions, expandedAnswer = remember { mutableStateOf(message.id) }, tip = null)
          }
        }
      }
    }
    rule.waitForIdle()
  }

  @Test fun normalCardUndoesAndOpensHistory() {
    show(listOf(followUps))
    rule.onNodeWithText("Ho spento i suggerimenti", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Acceso → Spento", useUnmergedTree = true).assertIsDisplayed()
    val card = rule.onNodeWithTag(SETTING_CARD_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val title = rule.onNodeWithText(followUps.text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val undo = rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals("Margini verticali della scheda", title.top - card.top, card.bottom - undo.bottom, 1f)
    rule.onNodeWithTag(SETTING_CARD_SOURCE_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(SETTING_CARD_CLOSE_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(SETTING_CARD_HISTORY_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle {
      assertEquals(listOf(11L to "setting-c1"), undone)
      assertEquals(1, history)
    }
  }

  @Test fun undoneCardSaysSoAndCloses() {
    show(listOf(followUps.copy(undone = true)))
    rule.onNodeWithText(SettingCardTexts.UNDONE, useUnmergedTree = true).assertIsDisplayed()
    val restored = "Valore ripristinato: Acceso"
    val title = rule.onNodeWithText(followUps.text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val value = rule.onNodeWithText(restored, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    assertTrue(title.bottom <= value.top)
    rule.onNodeWithText("Acceso → Spento", useUnmergedTree = true).assertDoesNotExist()
    val spoken = rule.onNodeWithTag(SETTING_CARD_TAG).fetchSemanticsNode().config[SemanticsProperties.Text]
    assertEquals(listOf(followUps.text, SettingCardTexts.UNDONE, restored), spoken.map { it.text })
    rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(SETTING_CARD_CLOSE_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle { assertEquals(listOf(11L to "setting-c1"), dismissed) }
  }

  @Test fun undoWithoutOldValueHidesNewValue() {
    show(listOf(followUps.copy(undone = true, settingBefore = null)))
    rule.onNodeWithText(SettingCardTexts.UNDONE, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Spento", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test fun stickyCardShowsSourceUndoClose() {
    show(listOf(followUps.copy(settingSource = "una pagina web", settingSticky = true)))
    rule.onNodeWithText("Dopo aver letto una pagina web", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(SETTING_CARD_CLOSE_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle { assertEquals(listOf(11L to "setting-c1"), dismissed) }
  }

  @Test fun stickyCardsNeverGroupWithMemories() {
    val sticky = listOf(followUps, theme).map { it.copy(settingSource = "le notifiche", settingSticky = true) }
    show(listOf(remembered) + sticky)
    rule.onAllNodesWithTag(SETTING_CARD_TAG, useUnmergedTree = true).assertCountEquals(2)
    rule.onAllNodesWithTag(SETTING_CARD_CLOSE_TAG, useUnmergedTree = true).assertCountEquals(2)
    // Il ricordo resta da solo: niente «3 cambi» che nasconde i cambi di impostazione.
    rule.onNodeWithTag(MEMORY_CHANGES_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Ricordo di prova: ama il mare", substring = true, useUnmergedTree = true).assertExists()
  }

  @Test fun threeChangesMakeThreeCards() {
    show(listOf(followUps, theme, haptics))
    rule.onAllNodesWithTag(SETTING_CARD_TAG, useUnmergedTree = true).assertCountEquals(3)
    rule.onNodeWithTag(MEMORY_CHANGES_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithText("Sistema → Scuro", useUnmergedTree = true).assertIsDisplayed()
    val undos = rule.onAllNodesWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true)
    undos.assertCountEquals(3)
    undos[2].performClick()
    undos[0].performClick()
    rule.runOnIdle { assertEquals(listOf(11L to "setting-c3", 11L to "setting-c1"), undone) }
  }

  @Test fun dismissedCardIsGone() {
    show(listOf(followUps.copy(settingDismissed = true), theme))
    rule.onAllNodesWithTag(SETTING_CARD_TAG, useUnmergedTree = true).assertCountEquals(1)
    rule.onNodeWithText("Ho spento i suggerimenti", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test fun irreversibleCardHasNoUndo() {
    show(listOf(setting("c9", "Ho cancellato tutti i ricordi", "Tutti i ricordi", "Cancellati").copy(settingReversible = false)))
    rule.onNodeWithText(SettingCardTexts.NOT_REVERSIBLE, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(SETTING_CARD_HISTORY_TAG, useUnmergedTree = true).assertExists()
  }
}
