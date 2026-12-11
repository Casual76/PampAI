package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Correzioni dopo il collaudo sul Tab S9, giro 2 · Il ViewModel in una visita della chat: il testo per il tick (riaprire una
 * chat finita non vibra; `Working → Done` senza `Answering` si'), e l'ora del fallimento presa una volta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LiveVisitTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(Dispatchers.Unconfined)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() {
    scope.cancel()
    Dispatchers.resetMain()
  }

  private val text = "Il mulino ha quattro pale."

  private fun done() = AssistantState.Done("Domanda", text, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 900L)

  private fun texts(f: ChatVmFixture): List<String?> {
    val seen = mutableListOf<String?>()
    scope.launch { f.vm.answeringText.collect { seen += it } }
    return seen
  }

  /**
   * Riaprire una conversazione gia' finita (un'altra aperta e poi questa di nuovo: `Idle → Done`), o un ViewModel che nasce
   * su `Done`, non da' testo al tick: prima suonavano da 1 a 3 tick, ma riaprire non vibra (§ 7.1).
   */
  @Test
  fun reopenedFinishedChatGivesNoTickText() {
    val f = ChatVmFixture(context, initial = done())
    val seen = texts(f)
    f.showConversation(2L)
    f.showConversation(1L)
    assertTrue("nessun testo per il tick: $seen", seen.all { it == null })
  }

  /** Il caso del Tab: `Working → Done` senza `Answering`. Il testo finale arriva al tick (la risposta corta ha i suoi tick). */
  @Test
  fun workingThenDoneGivesTickText() {
    val f = ChatVmFixture(context)
    val seen = texts(f)
    f.runtimeState.value = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    f.runtimeState.value = done()
    assertEquals(text, seen.last())
    // Un'altra conversazione e poi di nuovo questa: niente testo nuovo.
    f.showConversation(2L)
    f.showConversation(1L)
    assertEquals(null, seen.last())
  }

  /** Punto 5 · L'ora del fallimento si prende una volta, al primo `Failed`, e non cambia se l'orologio va avanti. */
  @Test
  fun failedAtTakenOnceInViewModel() {
    val f = ChatVmFixture(context)
    var now = 1_000_000L
    f.vm.wallClock = { now }
    scope.launch { f.vm.state.collect { } }
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf("420")), """{"error":{"message":"tokens per day (TPD)"}}""")
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, error, 420, null, provider = ProviderId.GROQ)
    assertEquals(1_000_000L, f.vm.state.value.liveFailedAtMillis)
    now += 180_000L
    f.messages.value = listOf(ChatVmFixture.question(10))
    assertEquals("la stessa ora anche dopo", 1_000_000L, f.vm.state.value.liveFailedAtMillis)
    f.runtimeState.value = AssistantState.Idle
    assertEquals(null, f.vm.state.value.liveFailedAtMillis)
  }
}
