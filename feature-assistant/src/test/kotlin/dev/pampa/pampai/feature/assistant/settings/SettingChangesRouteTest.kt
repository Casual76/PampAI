package dev.pampa.pampai.feature.assistant.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.settings.SettingChangeRecord
import dev.pampa.pampai.core.assistant.settings.SettingChangesSnapshot
import dev.pampa.pampai.core.assistant.settings.SettingChangesStore
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.SETTING_CARD_CLOSE_TAG
import dev.pampa.pampai.feature.assistant.chat.SETTING_CARD_HISTORY_TAG
import dev.pampa.pampai.feature.assistant.chat.SETTING_CARD_UNDO_TAG
import dev.pampa.pampai.feature.assistant.session.Exchange
import dev.pampa.pampai.feature.assistant.session.SessionCard
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionSettingActions
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.20b · «Cosa ho cambiato» (§ 7.2.2): la voce in «Aria e tu» e nella ricerca, la lista dei cambi con «Annulla»,
 * lo stato vuoto, la cassaforte illeggibile con «Riprova»; e nel pop-up sbloccato la card del cambio con Annulla e Chiudi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class SettingChangesRouteTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val rome = ZoneId.of("Europe/Rome")
  private var opened = ""

  private fun record(id: String, title: String, before: String, after: String, at: Long) = SettingChangeRecord(
    id = id, key = "chiave-$id", title = title, summary = "Cambio $id", beforeLabel = before, afterLabel = after, atMillis = at,
  )

  private fun hub() {
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SettingsPageContent(
          SettingsPage.HUB, onBack = {}, onOpenSection = { opened = it }, onOpenUsage = { opened = "consumi" },
          onOpenPersonality = { opened = "personalita" }, onOpenSettingChanges = { opened = "cambi" },
          state = AssistantSettingsUiState(settings = AiSettings(enabled = true)),
        )
      }
    }
    rule.waitForIdle()
  }

  private fun page(state: SettingChangesSnapshot, undone: MutableList<String> = mutableListOf(), retried: IntArray = IntArray(1)) {
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SettingChangesScreen(state = state, onBack = {}, onUndo = { undone += it }, onRetry = { retried[0]++ }, zone = rome)
      }
    }
    rule.waitForIdle()
  }

  @Test fun pageSitsUnderAriaAndYou() {
    hub()
    rule.onNodeWithText(ARIA_AND_YOU, ignoreCase = true).assertExists()
    rule.onNodeWithTag("settings-cambi").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText(SETTING_CHANGES_SUBTITLE).assertExists()
    rule.onNodeWithTag("settings-cambi").performClick()
    assertEquals("cambi", opened)
  }

  @Test fun searchFindsSettingChanges() {
    hub()
    val field = rule.onNode(hasSetTextAction())
    for (query in listOf("cambi", "cosa ho cambiato")) {
      opened = ""
      field.performTextReplacement(query)
      rule.waitForIdle()
      rule.onNodeWithTag("settings-cambi").performScrollTo().performClick()
      assertEquals(query, "cambi", opened)
    }
    val links = settingsLinks(null, null, hasMemories = true, hasReminders = true, hasAssistApps = true)
    assertEquals("cambi", searchSettings(links.values, "cosa ho cambiato").first().section)
  }

  @Test fun listShowsChangesWithUndo() {
    val undone = mutableListOf<String>()
    val changes = listOf(
      record("b", "Tema", "Sistema", "Scuro", 1_765_810_000_000L).copy(sourceLabel = "una pagina web", sticky = true),
      record("a", "Suggerimenti dopo la risposta", "Acceso", "Spento", 1_765_800_000_000L).copy(undone = true),
      record("c", "Cancella tutti i ricordi", "Tutti i ricordi", "Cancellati", 1_765_700_000_000L).copy(reversible = false),
      record("d", "Ricorda da solo", "Acceso", "Spento", 1_765_600_000_000L)
        .copy(stale = true, statusNote = "Nel frattempo questa impostazione è già cambiata di nuovo."),
    )
    page(SettingChangesSnapshot(changes, null, loaded = true), undone)
    // Il titolo grande e quello della barra: almeno uno si vede.
    rule.onAllNodesWithText(SettingChangesTexts.TITLE).onFirst().assertIsDisplayed()
    rule.onNodeWithText(SettingChangesTexts.SUBTITLE).assertIsDisplayed()
    rule.onNodeWithTag(settingChangeTag("b")).assertIsDisplayed()
    rule.onNodeWithText("Sistema → Scuro", substring = true).assertExists()
    rule.onNodeWithText("Dopo aver letto una pagina web", substring = true).assertExists()
    rule.onNodeWithText(settingChangeDate(1_765_810_000_000L, rome)).assertExists()
    rule.onNodeWithText(SettingChangesTexts.UNDONE).assertExists()
    rule.onNodeWithText(SettingChangesTexts.NOT_REVERSIBLE).assertExists()
    rule.onNodeWithText(SettingChangesTexts.STALE).assertExists()
    // Annulla solo dove si puo' ancora.
    rule.onNodeWithTag(settingChangeUndoTag("a")).assertDoesNotExist()
    rule.onNodeWithTag(settingChangeUndoTag("c")).assertDoesNotExist()
    rule.onNodeWithTag(settingChangeUndoTag("d")).assertDoesNotExist()
    rule.onNodeWithTag(settingChangeUndoTag("b")).performScrollTo().performClick()
    rule.runOnIdle { assertEquals(listOf("b"), undone) }
  }

  @Test
  @Config(qualifiers = "w800dp-h1280dp-xhdpi")
  fun tabletCentersChangesWithInlineUndo() {
    val change = record("a", "Suggerimenti dopo la risposta", "Acceso", "Spento", 1_765_800_000_000L)
    page(SettingChangesSnapshot(listOf(change), null, loaded = true))
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val row = rule.onNodeWithTag(settingChangeTag("a")).fetchSemanticsNode().boundsInRoot
    val title = rule.onNodeWithText(change.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val undo = rule.onNodeWithTag(settingChangeUndoTag("a")).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    assertEquals(600f, row.width / rule.density.density, 1f)
    assertEquals(screen.center.x, row.center.x, 1f)
    assertTrue("Annulla a lato del titolo", undo.left >= title.right && undo.top < title.bottom && undo.bottom > title.top)
  }

  @Test
  @Config(qualifiers = "w320dp-h800dp-xhdpi")
  fun narrowChangeKeepsUndoBelow() {
    val change = record("a", "Suggerimenti dopo la risposta", "Acceso", "Spento", 1_765_800_000_000L)
    page(SettingChangesSnapshot(listOf(change), null, loaded = true))
    val value = rule.onNodeWithText("Acceso → Spento", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val undo = rule.onNodeWithTag(settingChangeUndoTag("a")).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    assertTrue(undo.top >= value.bottom)
  }

  @Test fun emptyPageSaysNoChanges() {
    page(SettingChangesSnapshot(emptyList(), null, loaded = true))
    rule.onNodeWithTag(SETTING_CHANGES_EMPTY_TAG).assertIsDisplayed()
    rule.onNodeWithText(SettingChangesTexts.EMPTY_TITLE).assertIsDisplayed()
  }

  @Test fun unreadableVaultOffersRetry() {
    val retried = IntArray(1)
    page(SettingChangesSnapshot(emptyList(), SettingChangesStore.UNREADABLE_MESSAGE, loaded = true), retried = retried)
    rule.onNodeWithTag(SETTING_CHANGES_UNREADABLE_TAG).assertIsDisplayed()
    rule.onNodeWithText(SettingChangesStore.UNREADABLE_MESSAGE).assertIsDisplayed()
    rule.onNodeWithTag(SETTING_CHANGES_EMPTY_TAG).assertDoesNotExist()
    rule.onNodeWithText(SettingChangesTexts.RETRY).performClick()
    rule.runOnIdle { assertEquals(1, retried[0]) }
  }

  @Test fun sessionCardShowsUndoAndClose() {
    val card = PersistedMemoryNotice(
      id = "setting-c1", kind = PersistedMemoryNotice.KIND_SETTING_CHANGED, text = "Ho spento i suggerimenti", atMillis = 1L,
      settingChangeId = "c1", settingKey = "suggerimenti", settingBefore = "Acceso", settingAfter = "Spento",
      settingSource = "le notifiche", settingSticky = true,
    )
    val answer = ChatVmFixture.answer(21, 20, "Fatto.").copy(memoryNotices = listOf(card))
    val undone = mutableListOf<Pair<Long, String>>()
    val dismissed = mutableListOf<Pair<Long, String>>()
    var history = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          SessionCard(
            exchange = Exchange("m20", "Spegni i suggerimenti", assistant = answer),
            live = null, pending = null, orb = false, maxHeight = 600.dp, backdrop = rememberGlassBackdrop(),
            onResolve = { _, _ -> }, onChip = {}, onExpand = {},
            settingActions = SessionSettingActions(
              onUndo = { id, notice -> undone += id to notice },
              onDismiss = { id, notice -> dismissed += id to notice },
              onOpenHistory = { history++ },
            ),
          )
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Ho spento i suggerimenti", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Dopo aver letto le notifiche", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(SETTING_CARD_UNDO_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(SETTING_CARD_CLOSE_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(SETTING_CARD_HISTORY_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle {
      assertEquals(listOf(21L to "setting-c1"), undone)
      assertEquals(listOf(21L to "setting-c1"), dismissed)
      assertEquals(1, history)
    }
  }
}
