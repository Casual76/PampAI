package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.EntryRequest
import dev.pampa.pampai.feature.assistant.EntryRequestEffect
import dev.pampa.pampai.feature.assistant.session.SessionController
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * PA-04 · Il microfono. Dalla 4.0 l'engine non dichiara piu' `RECORD_AUDIO`: lo dichiara PampAI (il manifest finale lo
 * controlla la verifica degli APK). Qui: in chat il tasto della voce **chiede** il permesso; un «no» non fa partire la voce e
 * lo dice; un «si'» la fa partire. Nell'overlay, dove non si puo' chiedere, senza permesso la voce non parte e l'overlay dice
 * dove darlo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MicrophonePermissionTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  /** Il registro delle richieste di Android, finto: registra cosa si chiede e risponde [answer]. */
  private class Registry(private val answer: Boolean) : ActivityResultRegistry() {
    val asked = mutableListOf<Any?>()
    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
      asked += input
      dispatchResult(requestCode, answer)
    }
  }

  private fun chat(answer: Boolean): Triple<Registry, MutableList<String>, () -> Unit> {
    shadowOf(rule.activity.application).denyPermissions(Manifest.permission.RECORD_AUDIO)
    val registry = Registry(answer)
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry: ActivityResultRegistry = registry }
    val events = mutableListOf<String>()
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        PampaiTheme(EngineSettings()) {
          AssistantComposer(
            value = "",
            onValueChange = {},
            backdrop = rememberGlassBackdrop(),
            action = FluidComposerAction.Voice,
            onSend = {},
            onVoice = { events += "voce" },
            onMicDenied = { events += "negato" },
          )
        }
      }
    }
    return Triple(registry, events) { rule.onNodeWithContentDescription(FluidChatStrings().voiceStart).performClick(); rule.waitForIdle() }
  }

  @Test fun `in chat la voce chiede il permesso del microfono, e un no non la fa partire`() {
    val (registry, events, tap) = chat(answer = false)
    tap()
    assertEquals("il tasto chiede proprio il microfono", listOf<Any?>(Manifest.permission.RECORD_AUDIO), registry.asked)
    assertEquals(listOf("negato"), events)
  }

  @Test fun `in chat un si' al permesso fa partire la voce`() {
    val (registry, events, tap) = chat(answer = true)
    tap()
    assertEquals(listOf<Any?>(Manifest.permission.RECORD_AUDIO), registry.asked)
    assertEquals(listOf("voce"), events)
  }

  @Test fun `C6 - revoca del permesso tra composizione e clic fa richiedere RECORD_AUDIO al clic`() {
    shadowOf(rule.activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    val registry = Registry(answer = false)
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry: ActivityResultRegistry = registry }
    val events = mutableListOf<String>()
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        PampaiTheme(EngineSettings()) {
          AssistantComposer(
            value = "",
            onValueChange = {},
            backdrop = rememberGlassBackdrop(),
            action = FluidComposerAction.Voice,
            onSend = {},
            onVoice = { events += "voce" },
            onMicDenied = { events += "negato" },
          )
        }
      }
    }
    rule.waitForIdle()
    // Il permesso viene revocato dalle impostazioni di sistema senza ricomporre il composer.
    shadowOf(rule.activity.application).denyPermissions(Manifest.permission.RECORD_AUDIO)
    rule.onNodeWithContentDescription(FluidChatStrings().voiceStart).performClick()
    rule.waitForIdle()
    assertEquals("al clic deve rileggere il permesso e chiederlo", listOf<Any?>(Manifest.permission.RECORD_AUDIO), registry.asked)
    assertEquals(listOf("negato"), events)
  }

  @Test fun `C6 - avvio vocale da EntryRequest senza permesso chiede RECORD_AUDIO e su rifiuto segnala negato`() {
    shadowOf(rule.activity.application).denyPermissions(Manifest.permission.RECORD_AUDIO)
    val registry = Registry(answer = false)
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry: ActivityResultRegistry = registry }
    val events = mutableListOf<String>()
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        EntryRequestEffect(
          entry = EntryRequest(voice = true, stamp = 101L),
          onConsumed = {},
          startVoice = { events += "voce" },
          onMicDenied = { events += "negato" },
        )
      }
    }
    rule.waitForIdle()
    assertEquals("EntryRequest(voice=true) senza permesso deve chiedere RECORD_AUDIO", listOf<Any?>(Manifest.permission.RECORD_AUDIO), registry.asked)
    assertEquals(listOf("negato"), events)
  }

  @Test fun `C6 - avvio vocale da EntryRequest con si' al permesso fa partire la voce`() {
    shadowOf(rule.activity.application).denyPermissions(Manifest.permission.RECORD_AUDIO)
    val registry = Registry(answer = true)
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry: ActivityResultRegistry = registry }
    val events = mutableListOf<String>()
    rule.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        EntryRequestEffect(
          entry = EntryRequest(voice = true, stamp = 102L),
          onConsumed = {},
          startVoice = { events += "voce" },
          onMicDenied = { events += "negato" },
        )
      }
    }
    rule.waitForIdle()
    assertEquals(listOf<Any?>(Manifest.permission.RECORD_AUDIO), registry.asked)
    assertEquals(listOf("voce"), events)
  }

  @Test fun `nell'overlay senza permesso la voce non parte e si dice dove darlo`() = overlay(granted = false) { runtime, controller ->
    assertEquals(Microphone.DENIED_SESSION, controller.notice.value)
    assertTrue("si torna al testo", controller.textMode.value)
    assertEquals(false, controller.preparingVoice.value)
    coVerify(exactly = 0) { runtime.preflight(any()) }
    verify(exactly = 0) { runtime.startListening(any(), any(), any(), any(), any(), any()) }
  }

  @Test fun `nell'overlay col permesso la voce parte come prima`() = overlay(granted = true) { runtime, controller ->
    assertEquals(null, controller.notice.value)
    coVerify(exactly = 1) { runtime.preflight(any()) }
  }

  private fun overlay(granted: Boolean, check: (AssistantRuntime, SessionController) -> Unit) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      val selection = mockk<ModelSelection>(relaxed = true)
      every { runtime.sessionState } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
      every { runtime.sessionAttempt } returns MutableStateFlow(null)
      every { runtime.liveOwner } returns MutableStateFlow(LiveOwner(Surface.APP, null))
      every { runtime.sessionConversationId } returns MutableStateFlow<Long?>(null)
      every { runtime.voiceEvents } returns MutableSharedFlow()
      every { runtime.modelSelection } returns selection
      every { runtime.sessionBusy } returns false
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      every { selection.loaded } returns MutableStateFlow(true)
      val controller = SessionController(runtime, mockk<ConversationsRepository>(relaxed = true), ScreenContextStore(), scope,
        microphoneGranted = { granted })
      controller.onShow(startVoice = true)
      controller.startVoice()
      check(runtime, controller)
    } finally {
      scope.cancel()
    }
  }
}
