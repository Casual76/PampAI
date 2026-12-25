package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.assist.CALLER
import dev.pampa.pampai.core.assistant.assist.CALLER_AUTH
import dev.pampa.pampai.core.assistant.assist.CALLER_LABEL
import dev.pampa.pampai.core.assistant.assist.FakeBridge
import dev.pampa.pampai.core.assistant.assist.appSet
import dev.pampa.pampai.core.assistant.bridge.AriaRemoteToolHost
import dev.pampa.pampai.core.assistant.settings.SettingWorld
import dev.pampa.pampai.core.assistant.settings.args
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2.0.1 · G1: una chiamata e le azioni nelle altre app non si annullano da qui, quindi un si' a voce non basta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnScreenConfirmationTest {

  /** Fa [block] col cancello vero della chat, risponde [answer] alla domanda e dice com'era. */
  private fun asked(
    answer: Boolean,
    block: suspend (dev.pampa.pampai.core.assistant.tools.PampaiToolContext) -> ToolOutput?,
  ): Triple<PendingConfirmation, Boolean, ToolOutput?> = runBlocking {
    SettingWorld(ConfirmationOutcome.REJECTED).use { w ->
      val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
      val turn = gate.forTurn()
      val out = async { withContext(turn) { block(w.ctx(gate = gate)) } }
      val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
      val touchOnly = turn.touchOnly(pending)
      turn.gate.resolve(pending.id, answer)
      Triple(pending, touchOnly, out.await())
    }
  }

  @Test
  fun callsWaitForTheScreen() {
    val (_, touchOnly, yes) = asked(true) { it.confirmOnScreen("chiama", "Chiamare Mario Prova?", "333") }
    assertTrue(touchOnly)
    assertNull("col tocco si procede", yes)
    assertNotNull(asked(false) { it.confirmOnScreen("chiama", "Chiamare Mario Prova?", "333") }.third)
  }

  @Test
  fun actionsInOtherAppsWaitForTheScreen() {
    val bridge = FakeBridge()
    val tool = appSet(CALLER, CALLER_AUTH, "meteo", CALLER_LABEL, bridge, AriaRemoteToolHost).tools.first { it.needsConfirmation }
    val (_, touchOnly, _) = asked(false) { tool.run(JsonObject(emptyMap()), it, ToolExecution("op-prova")) }
    assertTrue(touchOnly)
    assertTrue("ha detto no: non parte niente", bridge.runs.isEmpty())
  }

  /** Le cancellazioni totali di `imposta` non si annullano: solo col tocco. E il foglio non inventa una fonte letta. */
  @Test
  fun totalDeletionsWaitForTheScreen() {
    for (key in listOf("cancella_cronologia", "cancella_ricordi", "cancella_dalle_app")) {
      val (pending, touchOnly, out) = asked(false) { ImpostaTool().run(args(key, "tutto"), it) }
      assertTrue("$key: solo col tocco", touchOnly)
      assertFalse("$key: ${pending.detail}", pending.detail.orEmpty().contains("letto"))
      assertNotNull(out)
    }
  }

  /** Quello che resta sul telefono e si puo' rifare si conferma ancora a voce. */
  @Test
  fun ordinaryConfirmationsStillTakeTheVoice() {
    assertFalse(asked(true) { it.confirm("evento_crea", "Creare l'evento?", null) }.second)
  }

  /** Un'azione fidata non chiede, come prima; quelle che non si possono fidare chiedono lo stesso. */
  @Test
  fun trustedActionsStillDoNotAsk() = runBlocking {
    SettingWorld(ConfirmationOutcome.REJECTED).use { w ->
      w.pampai.setTrustedActions(setOf("meteo_avvisa", "chiama"))
      val gate = PampaiConfirmationGate(AiConfirmationGate(timeoutMillis = 50), w.pampai)
      assertEquals(ConfirmationOutcome.CONFIRMED, gate.askOnScreen("meteo_avvisa", "Avvisare?", null))
      assertEquals(ConfirmationOutcome.TIMEOUT, gate.askOnScreen("chiama", "Chiamare?", null))
      w.pampai.setTrustedActions(emptySet())
    }
  }
}
