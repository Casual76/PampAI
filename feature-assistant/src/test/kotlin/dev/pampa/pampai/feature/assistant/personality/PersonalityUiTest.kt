package dev.pampa.pampai.feature.assistant.personality

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityApplyResult
import dev.pampa.pampai.core.assistant.personality.PersonalityAuthor
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalitySnapshot
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.20a · La pagina «La personalità di Aria»: la base in sola lettura, `soul.md` con contatore e «Salva», «Torna
 * all'originale» con conferma, la cronologia con «Torna a questa versione», la cassaforte in sola lettura, «Scarica
 * `soul.md`» (il file Markdown nella cartella di condivisione dell'engine, senza permessi nuovi).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2400dp-xxhdpi")
class PersonalityUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val rome = ZoneId.of("Europe/Rome")

  private fun storeWithAriaChange(): Pair<PersonalityStore, PersonalityApplyResult.Applied> {
    val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
    val applied = runBlocking {
      store.applyAriaChange(PersonalitySection.IMPARATO, "", "Ti piace il jazz.", "me l'hai detto tu", "una pagina web", 1_000L, rome)
    } as PersonalityApplyResult.Applied
    return store to applied
  }

  private val saved = mutableListOf<String>()
  private val restoredVersions = mutableListOf<String>()
  private var restoredDefault = 0

  private fun show(state: PersonalitySnapshot) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          PersonalityScreen(
            state = state,
            onBack = {},
            onSave = { saved += it },
            onRestoreDefault = { restoredDefault++ },
            onRestoreVersion = { restoredVersions += it },
          )
        }
      }
    }
    rule.waitForIdle()
  }

  @Test fun pageShowsBaseSoulAndHistory() {
    val (store, applied) = storeWithAriaChange()
    val state = store.state.value
    show(state)
    rule.onNodeWithText(PersonalityTexts.BASE_TITLE, ignoreCase = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(state.baseText, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(PersonalityTexts.counter(state.soulText.length), useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).assertIsNotEnabled()
    // La cronologia: la versione di Aria (in uso) e l'originale, con «Torna a questa versione».
    rule.onNodeWithText("Aggiunto in «Cose che ho imparato»: Ti piace il jazz. · me l'hai detto tu · Dopo aver letto una pagina web", useUnmergedTree = true)
      .performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag(personalityRestoreTag(applied.versionId), useUnmergedTree = true).assertDoesNotExist()
    val original = state.history.last { it.author == PersonalityAuthor.ORIGINAL }
    rule.onNodeWithTag(personalityRestoreTag(original.id), useUnmergedTree = true).performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("${PersonalityTexts.RESTORE_VERSION}?").assertIsDisplayed()
    // Il tasto della conferma (l'ultimo: il modale sta sopra la pagina, dove c'e' anche il tasto della riga).
    rule.onAllNodesWithText(PersonalityTexts.RESTORE_VERSION, useUnmergedTree = true).onLast().performClick()
    rule.runOnIdle { assertEquals(listOf(original.id), restoredVersions) }
  }

  @Test fun saveEnabledOnlyWhenChangedAndShort() {
    val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
    runBlocking { store.ensureLoaded() }
    show(store.state.value)
    rule.onNodeWithTag(PERSONALITY_EDITOR_TAG).assertExists()
    val editor = rule.onNode(hasSetTextAction())
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).assertIsNotEnabled()
    editor.performTextInput("Mi piace il mare. ")
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).assertIsEnabled().performClick()
    rule.runOnIdle { assertTrue(saved.single().contains("Mi piace il mare.")) }
    editor.performTextReplacement("x".repeat(1_501))
    rule.onNodeWithText(PersonalityTexts.counter(1_501), useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).assertIsNotEnabled()
  }

  @Test fun restoreDefaultAsksFirst() {
    val (store, _) = storeWithAriaChange()
    show(store.state.value)
    rule.onNodeWithTag(PERSONALITY_DEFAULT_TAG).performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithText("${PersonalityTexts.RESTORE_DEFAULT}?").assertIsDisplayed()
    rule.runOnIdle { assertEquals(0, restoredDefault) }
    rule.onAllNodesWithText(PersonalityTexts.RESTORE_DEFAULT, useUnmergedTree = true).onLast().performClick()
    rule.runOnIdle { assertEquals(1, restoredDefault) }
  }

  @Test fun readOnlyVaultShowsBannerNoSave() {
    val files = InMemoryPersonalityFiles().apply { readFailure = IllegalStateException("decifratura") }
    val store = PersonalityStore(files, Dispatchers.Unconfined)
    runBlocking { store.ensureLoaded() }
    show(store.state.value)
    rule.onNodeWithTag(PERSONALITY_READ_ONLY_TAG, useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText(PersonalityTexts.READ_ONLY_MESSAGE, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).assertIsNotEnabled()
    rule.onNodeWithText(store.state.value.baseText, useUnmergedTree = true).assertExists()
  }

  @Test fun viewModelSavesAndExportsMarkdown() {
    val context: Context = ApplicationProvider.getApplicationContext()
    val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
    val vm = PersonalityViewModel(context, store).also { it.clock = { 5_000L } }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by vm.state.collectAsState()
        assertNotNull(state)
      }
    }
    repeat(5) { shadowOf(Looper.getMainLooper()).idle() }
    vm.save("## Il mio carattere\nSono asciutta.\n## Con te\nTi chiamo Capo.\n## Cose che ho imparato")
    repeat(5) { shadowOf(Looper.getMainLooper()).idle() }
    assertEquals(PersonalityAuthor.USER, store.state.value.history.first().author)
    val file = runBlocking { vm.exportFile() }
    assertNotNull(file)
    assertTrue("nella cartella di condivisione dell'engine: ${file!!.path}", file.path.contains("fluid-share"))
    assertEquals("soul.md", file.name)
    assertEquals(store.state.value.soulText + "\n", file.readText())
  }
}
