package dev.pampa.pampai.feature.assistant.personality

import android.content.Context
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Con un testo cambiato e non salvato, uscire chiede prima: dalla freccia, col gesto Indietro e durante la sua anteprima. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h2400dp-xxhdpi")
class PersonalityLeaveTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val files = InMemoryPersonalityFiles()
  private val store = PersonalityStore(files, Dispatchers.Unconfined)
  private lateinit var vm: PersonalityViewModel
  private lateinit var nav: NavHostController

  private fun show() {
    runBlocking { store.ensureLoaded() }
    vm = PersonalityViewModel(ApplicationProvider.getApplicationContext<Context>(), store, PersonalityWrites())
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          nav = rememberNavController()
          FluidNavHost(navController = nav, startDestination = "prima") {
            composable("prima") { Text("La pagina di prima") }
            composable("personalita") {
              PersonalityScreen(
                state = vm.state.collectAsState().value, onBack = { nav.popBackStack() }, onSave = { vm.save(it) },
                onRestoreDefault = {}, onRestoreVersion = {}, saving = vm.saving.collectAsState().value,
              )
            }
          }
        }
      }
    }
    rule.waitForIdle()
    rule.runOnUiThread { nav.navigate("personalita") }
    settle()
  }

  private fun settle() {
    rule.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    rule.waitForIdle()
  }

  private fun write(text: String = "Ti do del tu e scherzo un po'.") {
    rule.onNode(hasSetTextAction()).performTextReplacement(text)
    settle()
  }

  private fun route() = rule.runOnIdle { nav.currentDestination?.route }
  private fun asked() = rule.onNodeWithText(PersonalityTexts.LEAVE_TITLE)
  private fun arrow() {
    rule.onNodeWithContentDescription("Indietro").performClick()
    settle()
  }
  private fun systemBack() {
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
  }

  @Test fun arrowAsksAndStayingKeepsTheDraft() {
    show()
    write()
    arrow()
    asked().assertIsDisplayed()
    assertEquals("personalita", route())
    rule.onNodeWithText(PersonalityTexts.LEAVE_STAY).performClick()
    settle()
    asked().assertDoesNotExist()
    rule.onNodeWithText("Ti do del tu e scherzo un po'.").assertExists()
    arrow()
    rule.onNodeWithText(PersonalityTexts.LEAVE_CONFIRM).performClick()
    settle()
    assertEquals("prima", route())
  }

  @Test fun systemBackAsksToo() {
    show()
    write()
    systemBack()
    asked().assertIsDisplayed()
    assertEquals("personalita", route())
  }

  /** Il dito che trascina non fa vedere la pagina di prima come se si stesse gia' uscendo. */
  @Test fun backPreviewDoesNotLeave() {
    show()
    write()
    fun event(progress: Float) = BackEventCompat(progress * 300f, 600f, progress, BackEventCompat.EDGE_LEFT)
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackStarted(event(0f)) }
    settle()
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackProgressed(event(0.7f)) }
    settle()
    rule.onNodeWithText("La pagina di prima").assertDoesNotExist()
    systemBack()
    asked().assertIsDisplayed()
    assertEquals("personalita", route())
  }

  @Test fun nothingToLoseNothingToAsk() {
    show()
    arrow()
    assertEquals("prima", route())
  }

  @Test fun textPutBackAsItWasDoesNotAsk() {
    show()
    write()
    write(store.state.value.soulText)
    systemBack()
    assertEquals("prima", route())
  }

  @Test fun afterSavingItLeaves() {
    show()
    write()
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).performScrollTo().performClick()
    settle()
    arrow()
    asked().assertDoesNotExist()
    assertEquals("prima", route())
  }

  /** Il salvataggio non riesce: la bozza e' ancora da perdere, e la domanda torna. */
  @Test fun failedSaveStillAsks() {
    show()
    write()
    files.writeFailure = IllegalStateException("disco di prova pieno")
    rule.onNodeWithTag(PERSONALITY_SAVE_TAG).performScrollTo().performClick()
    settle()
    arrow()
    asked().assertIsDisplayed()
    assertEquals("personalita", route())
  }
}
