package dev.pampa.pampai.feature.assistant.personality

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
 * Quello che la persona ha scritto non si perde: con la cassaforte lenta, con un salvataggio non riuscito, con l'app ricreata
 * da Android e con un cambio arrivato da fuori. Si passa dalla pagina vera, col suo ViewModel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h2400dp-xxhdpi")
class PersonalityDraftTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  /** La cassaforte, che si puo' tenere ferma a meta' di una scrittura. */
  private class SlowFiles(val disk: InMemoryPersonalityFiles = InMemoryPersonalityFiles()) : PersonalityFiles {
    @Volatile var gate: CompletableDeferred<Unit>? = null
    override suspend fun read(name: String): String? = disk.read(name)
    override suspend fun write(name: String, text: String) {
      gate?.await()
      disk.write(name, text)
    }
  }

  private val files = SlowFiles()
  private lateinit var store: PersonalityStore
  private lateinit var vm: PersonalityViewModel
  private lateinit var owner: ViewModelStore
  private val restoration = StateRestorationTester(rule)
  private var left = 0

  private fun openVault() {
    store = PersonalityStore(files, Dispatchers.Unconfined)
    vm = PersonalityViewModel(ApplicationProvider.getApplicationContext<Context>(), store)
    owner = ViewModelStore().apply { put("personalita", vm) }
  }

  private fun show() {
    openVault()
    restoration.setContent {
      PampaiTheme(EngineSettings()) { SessionModalRoot(1L) { PersonalityRoute(onBack = { left++ }, viewModel = vm) } }
    }
    settle()
  }

  private fun settle() {
    repeat(3) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }
    rule.waitForIdle()
  }

  /** Android chiude l'app e la riapre: ViewModel e cassaforte sono nuovi, resta solo quello che la pagina ha salvato. */
  private fun recreate() {
    owner.clear()
    openVault()
    restoration.emulateSavedInstanceStateRestore()
    settle()
  }

  private fun write(text: String) {
    rule.onNode(hasSetTextAction()).performTextReplacement(text)
    settle()
  }
  private fun save() {
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).performScrollTo().performClick()
    settle()
  }
  private fun arrow() {
    rule.onNodeWithContentDescription("Indietro").performClick()
    settle()
  }
  /** Il cambio di qualcun altro: Aria da un'altra chat, o un «Annulla» dalla card. */
  private fun changeFromOutside(text: String) {
    rule.runOnUiThread { runBlocking { store.applyUserEdit(text, 9_000L) } }
    settle()
  }
  private fun inEditor(text: String) = rule.onNode(hasSetTextAction() and hasText(text, substring = true)).assertExists()
  private fun asked() = rule.onNodeWithText(PersonalityTexts.LEAVE_TITLE)
  private fun saved(): String = files.disk.peek("soul.md").orEmpty()

  private fun restoreDefault() {
    rule.onNodeWithTag(PERSONALITY_DEFAULT_TAG).performScrollTo().performClick()
    settle()
  }
  private fun confirmDefault() {
    rule.onAllNodesWithText(PersonalityTexts.RESTORE_DEFAULT, useUnmergedTree = true).onLast().performClick()
    settle()
  }

  // ---- Uscita durante un salvataggio lento

  @Test fun leavingDuringASlowSaveStillSaves() {
    show()
    write(DRAFT)
    files.gate = CompletableDeferred()
    save()
    arrow()
    // La cassaforte e' lenta davvero: la pagina lo dice, e si puo' uscire lo stesso.
    rule.mainClock.advanceTimeBy(1_500)
    settle()
    if (left == 0) rule.onNodeWithText("Esci").performClick()
    settle()
    assertEquals(1, left)
    rule.runOnUiThread { owner.clear() }
    files.gate?.complete(Unit)
    settle()
    assertTrue("il testo e' in cassaforte: «${saved()}»", saved().contains(DRAFT))
  }

  /** Un attimo di attesa non e' una domanda: si esce appena il testo e' al sicuro, e non prima. */
  @Test fun leavingWaitsForTheTextToBeSafe() {
    show()
    write(DRAFT)
    files.gate = CompletableDeferred()
    save()
    arrow()
    assertEquals("non si esce prima che il testo sia salvato", 0, left)
    files.gate?.complete(Unit)
    settle()
    asked().assertDoesNotExist()
    assertEquals(1, left)
    assertTrue(saved().contains(DRAFT))
  }

  @Test fun slowSaveThatFailsStaysAndAsks() {
    show()
    write(DRAFT)
    files.gate = CompletableDeferred()
    save()
    arrow()
    files.disk.writeFailure = IllegalStateException("disco di prova pieno")
    files.gate?.complete(Unit)
    settle()
    assertEquals(0, left)
    asked().assertIsDisplayed()
    inEditor(DRAFT)
  }

  // ---- Salvataggio non riuscito, poi app ricreata

  @Test fun failedSaveThenRecreatedKeepsTheDraft() {
    show()
    write(DRAFT)
    files.disk.writeFailure = IllegalStateException("disco di prova pieno")
    save()
    recreate()
    inEditor(DRAFT)
    arrow()
    asked().assertIsDisplayed()
    assertEquals(0, left)
  }

  /** Android chiude l'app mentre la cassaforte scrive: alla riapertura «Salva» funziona ancora e il testo c'e'. */
  @Test fun recreatedDuringASlowSaveKeepsTheDraft() {
    show()
    write(DRAFT)
    files.gate = CompletableDeferred()
    save()
    recreate()
    inEditor(DRAFT)
    arrow()
    asked().assertIsDisplayed()
    rule.onNodeWithText(PersonalityTexts.LEAVE_STAY).performClick()
    files.gate = null
    save()
    assertTrue(saved().contains(DRAFT))
    arrow()
    assertEquals(1, left)
  }

  // ---- Un cambio da fuori con la bozza aperta

  @Test fun outsideChangeNeverReplacesAFailedDraft() {
    show()
    write(DRAFT)
    files.disk.writeFailure = IllegalStateException("disco di prova pieno")
    save()
    files.disk.writeFailure = null
    changeFromOutside("Il cambio arrivato da fuori.")
    inEditor(DRAFT)
    arrow()
    asked().assertIsDisplayed()
  }

  @Test fun outsideChangeShowsUpWithoutADraft() {
    show()
    changeFromOutside("Il cambio arrivato da fuori.")
    inEditor("Il cambio arrivato da fuori.")
    arrow()
    assertEquals(1, left)
  }

  // ---- Tornare a un testo di prima

  /** La bozza non salvata non e' in cronologia: la domanda lo dice. */
  @Test fun restoringSaysThatTheDraftIsLost() {
    show()
    write("Una versione salvata.")
    save()
    restoreDefault()
    rule.onAllNodesWithText(NOT_SAVED, substring = true).assertCountIs(0)
    rule.onNodeWithText("Annulla").performClick()
    settle()
    write(DRAFT)
    restoreDefault()
    rule.onNodeWithText(NOT_SAVED, substring = true).assertIsDisplayed()
    confirmDefault()
    assertFalse(store.state.value.soulText.contains("versione salvata"))
    rule.onNode(hasSetTextAction() and hasText(DRAFT, substring = true)).assertDoesNotExist()
    arrow()
    assertEquals("la persona ha detto si': non c'e' piu' niente da perdere", 1, left)
  }

  @Test fun restoringAVersionSaysItToo() {
    show()
    write("Una versione salvata.")
    save()
    write(DRAFT)
    val original = store.state.value.history.last().id
    rule.onNodeWithTag(personalityRestoreTag(original), useUnmergedTree = true).performScrollTo().performClick()
    settle()
    rule.onNodeWithText(NOT_SAVED, substring = true).assertIsDisplayed()
  }

  /** Se tornare all'originale non riesce, la bozza c'e' ancora, anche dopo che l'app e' stata ricreata. */
  @Test fun failedRestoreKeepsTheDraft() {
    show()
    write("Una versione salvata.")
    save()
    write(DRAFT)
    files.disk.writeFailure = IllegalStateException("disco di prova pieno")
    restoreDefault()
    confirmDefault()
    recreate()
    inEditor(DRAFT)
    arrow()
    asked().assertIsDisplayed()
  }

  /** Salvato, tornati all'originale, riscritto uguale: e' di nuovo una bozza da salvare. */
  @Test fun sameTextWrittenAgainIsADraftAgain() {
    show()
    write(DRAFT)
    save()
    restoreDefault()
    confirmDefault()
    write(DRAFT)
    arrow()
    asked().assertIsDisplayed()
    assertEquals(0, left)
  }

  private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountIs(n: Int) =
    assertEquals(n, fetchSemanticsNodes().size)

  private companion object {
    const val DRAFT = "Ti do del tu e scherzo un po'."
    const val NOT_SAVED = "non hai salvato"
  }
}
