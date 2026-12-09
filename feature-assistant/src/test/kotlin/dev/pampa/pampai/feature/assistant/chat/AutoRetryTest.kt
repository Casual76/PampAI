package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 6.3, § 9.4.5) · Il riprovo da solo di PampAI: solo per le attese che l'engine lascia (61–90 s, o fino a
 * 90 s dopo le sue due attese), una volta per domanda, con la chat davanti, senza azioni; a zero la stessa strada di
 * «Riprova». Il secondo del conto e' un canale: la prova lo fa avanzare a mano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AutoRetryTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val seconds = Channel<Unit>(Channel.UNLIMITED)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() = Dispatchers.resetMain()

  private fun limit(seconds: Int, body: String = MINUTE): AssistantState.Failed {
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf(seconds.toString())), body) as AiError.RateLimited
    return AssistantState.Failed("Domanda di prova", FailureKind.RATE_LIMITED, error, seconds, null, provider = ProviderId.GROQ)
  }

  private fun working() = AssistantState.Working("Domanda di prova", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)

  /** Una chat con la domanda 10 e la risposta 11 fallita; la VM e' davanti. */
  private fun fixture(receipts: Boolean = false): ChatVmFixture {
    val f = ChatVmFixture(context)
    val failed = ChatVmFixture.answer(11, parentId = 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED)
    f.messages.value = listOf(
      ChatVmFixture.question(10),
      if (receipts) failed.copy(receipts = listOf(ToolReceipt("op-1", "sveglia_imposta", "Sveglia alle 7", ToolResultDetails(ToolOutcome.COMPLETED), 1L))) else failed,
    )
    f.vm.autoRetryPause = { seconds.receive() }
    f.vm.onChatVisible()
    return f
  }

  private fun fail(f: ChatVmFixture, failed: AssistantState.Failed, waits: Int = 0) {
    f.runtimeState.value = working()
    repeat(waits) {
      for (left in 20 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda di prova", ProviderId.GROQ, left)
      f.runtimeState.value = working()
    }
    f.runtimeState.value = failed
  }

  private fun tick(n: Int) = repeat(n) { seconds.trySend(Unit) }

  @Test
  fun retriesOnceAfterTheCountdown() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    assertEquals(AutoRetryCountdown(11, 75), f.vm.autoRetry.value)
    tick(1)
    assertEquals(AutoRetryCountdown(11, 74), f.vm.autoRetry.value)
    tick(74)
    withTimeout(2_000) { while (f.submitted.isEmpty()) kotlinx.coroutines.delay(5) }
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
    assertEquals(Anchor.Regenerate(11), f.submitted.single().anchor)
    // Fallisce di nuovo: una volta sola per domanda.
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
  }

  @Test
  fun cancelStopsTheCountdown() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    tick(3)
    assertEquals(72, f.vm.autoRetry.value?.secondsLeft)
    f.vm.cancelAutoRetry()
    assertNull(f.vm.autoRetry.value)
    tick(80)
    kotlinx.coroutines.delay(50)
    assertTrue(f.submitted.isEmpty())
  }

  @Test
  fun tapOnRetryOrNewQuestionStopsIt() = runBlocking {
    val f = fixture()
    fail(f, limit(80))
    f.vm.regenerate(f.messages.value.last()).join()
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
    tick(90)
    kotlinx.coroutines.delay(50)
    assertEquals("il tocco su «Riprova» e' la sola domanda partita", 1, f.submitted.size)
  }

  @Test
  fun noRetryAtThirtySeconds() {
    val f = fixture()
    fail(f, limit(30))
    assertNull("sotto i 60 s ha gia' aspettato l'engine", f.vm.autoRetry.value)
  }

  @Test
  fun noRetryBeyondNinetySeconds() {
    val f = fixture()
    fail(f, limit(120))
    assertNull(f.vm.autoRetry.value)
  }

  @Test
  fun noRetryForTheDayLimit() {
    val f = fixture()
    fail(f, limit(75, DAY))
    assertNull(f.vm.autoRetry.value)
  }

  @Test
  fun noRetryAfterAnAction() {
    val f = fixture(receipts = true)
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
  }

  @Test
  fun noRetryWithTheChatInBackground() {
    val f = fixture()
    f.vm.onChatHidden()
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
    val g = fixture()
    g.foreground = false
    fail(g, limit(75))
    assertNull(g.vm.autoRetry.value)
  }

  @Test
  fun retriesThirtyAfterTwoEngineWaits() {
    val f = fixture()
    fail(f, limit(30), waits = 2)
    assertEquals(AutoRetryCountdown(11, 30), f.vm.autoRetry.value)
    val g = fixture()
    fail(g, limit(30), waits = 1)
    assertNull(g.vm.autoRetry.value)
  }

  @Test
  fun firstStateSeenNeverRetries() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    f.runtimeState.value = limit(75)
    f.vm.onChatVisible()
    assertNull("una risposta fallita prima di aprire la chat non riparte", f.vm.autoRetry.value)
  }

  @Test
  fun policyTable() {
    fun short(sec: Int?) = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, sec)
    assertEquals(61, AutoRetryPolicy.delaySec(short(61), 0, acted = false, visible = true, retried = false))
    assertEquals(90, AutoRetryPolicy.delaySec(short(90), 0, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(60), 0, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(91), 2, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(null), 2, acted = false, visible = true, retried = false))
    assertEquals(5, AutoRetryPolicy.delaySec(short(5), 2, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = true, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = false, visible = false, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = false, visible = true, retried = true))
    val unknown = short(75).copy(case = AriaFailureCase.LIMIT_UNKNOWN)
    assertEquals(75, AutoRetryPolicy.delaySec(unknown, 0, acted = false, visible = true, retried = false))
    listOf(AriaFailureCase.LIMIT_DAY, AriaFailureCase.KEY_REFUSED, AriaFailureCase.OFFLINE, AriaFailureCase.OTHER).forEach { case ->
      assertNull("$case", AutoRetryPolicy.delaySec(short(75).copy(case = case), 2, acted = false, visible = true, retried = false))
    }
  }

  /** La domanda riprovata passa da `regenerate`, cioe' dall'`AskInput` del motore, che ha sempre la validazione stretta. */
  @Test
  fun retriedAskKeepsStrictToolExecution() {
    val engine = File("../core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt").readText()
    val ask = engine.substringAfter("val input = AskInput(", "").ifEmpty { engine.substringAfter("AskInput(") }
    assertTrue("l'AskInput della chat ha strictToolExecution = true", "strictToolExecution = true," in ask.take(4_000))
    val vm = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt").readText()
    assertTrue("il riprovo da solo chiama la strada di «Riprova»", "regenerateNow(message)" in vm.substringAfter("private fun considerAutoRetry"))
  }

  private companion object {
    const val MINUTE = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per minute (RPM): Limit 30, Used 30, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
    const val DAY = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per day (RPD): Limit 1000, Used 1000, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
  }
}
