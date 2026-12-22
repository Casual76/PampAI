package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.session.PampaiSessionOverlay
import dev.pampa.pampai.feature.assistant.session.SessionActions
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionRig
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lo schermo resta acceso solo mentre Aria ascolta o legge ad alta voce, nella chat e nel pop-up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class ScreenAwakeTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val awake get() = view.keepScreenOn

  private fun tick(millis: Long = 500) {
    repeat((millis / 100).toInt()) {
      Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeBy(100, ignoreFrameDuration = true)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
    }
  }

  private var page by mutableStateOf(true)

  private fun chat(): ChatVmFixture {
    val f = ChatVmFixture(ApplicationProvider.getApplicationContext<Context>(), verifiedForLayout = true)
    f.messages.value = listOf(ChatVmFixture.question(10, "Leggimi la risposta"), ChatVmFixture.answer(11, 10, "Una risposta lunga da ascoltare."))
    rule.mainClock.autoAdvance = false
    rule.setContent {
      view = LocalView.current
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          if (page) ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    tick()
    return f
  }

  @Test fun onlyWhileReading() {
    val f = chat()
    assertFalse("a riposo", awake)
    f.speaking.value = true
    tick()
    assertTrue("mentre legge", awake)
    f.speaking.value = false
    tick()
    assertFalse("alla fine o con «Ferma»", awake)
  }

  @Test fun onlyWhileListening() {
    val f = chat()
    f.runtimeState.value = AssistantState.Listening(0L)
    tick()
    assertTrue("mentre ascolta", awake)
    f.runtimeState.value = AssistantState.Transcribing
    tick()
    assertFalse("mentre scrive quello che ha sentito", awake)
    f.runtimeState.value = AssistantState.Listening(0L)
    tick()
    f.runtimeState.value = AssistantState.Failed("Prova", FailureKind.NETWORK, null, null, null)
    tick()
    assertFalse("dopo un errore", awake)
  }

  /** La voce rimasta appesa (il motore che non dice più niente) non consuma la batteria; se riparte, si riaccende. */
  @Test fun aStuckVoiceLetsTheScreenGo() {
    val f = chat()
    f.speaking.value = true
    tick(ChatViewModel.READ_STALL_MS - 1_000)
    assertTrue(awake)
    f.voiceSigns.value++
    tick(ChatViewModel.READ_STALL_MS - 1_000)
    assertTrue("ha appena dato un segno", awake)
    tick(2_000)
    assertFalse("nessun segno per troppo tempo", awake)
    f.voiceSigns.value++
    tick()
    assertTrue("ha ripreso", awake)
  }

  @Test fun leavingThePageOrTheAppLetsTheScreenGo() {
    val f = chat()
    f.speaking.value = true
    tick()
    assertTrue(awake)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    assertFalse("con l'app dietro", awake)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    f.speaking.value = true
    tick()
    assertTrue("di nuovo davanti", awake)
    page = false
    tick()
    assertFalse("su un'altra pagina", awake)
  }

  @Test fun theSameInThePopUp() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val rig = SessionRig(scope)
      rig.controller.onShow(startVoice = false)
      rule.mainClock.autoAdvance = false
      rule.setContent {
        view = LocalView.current
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
          SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {})) }
        }
      }
      tick()
      assertFalse(awake)
      rig.state.value = AssistantState.Listening(0L)
      tick()
      assertTrue("ascolta", awake)
      rig.state.value = AssistantState.Idle
      tick()
      assertFalse(awake)
      rig.speaking.value = true
      tick()
      assertTrue("legge", awake)
      rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
      assertFalse("chiuso", awake)
    } finally {
      scope.cancel()
    }
  }
}
