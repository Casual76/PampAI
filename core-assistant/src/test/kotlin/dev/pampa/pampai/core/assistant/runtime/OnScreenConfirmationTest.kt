package dev.pampa.pampai.core.assistant.runtime

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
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
import dev.pampa.pampai.core.assistant.tools.aria.DimenticaTool
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import dev.pampa.pampai.core.assistant.tools.device.ChiamaTool
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 2.0.1 · G1: chi puo' dire si' a voce e chi solo col tocco. Le azioni nelle altre app non dicono se si annullano: tocco. */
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

  /** In macchina si chiama a voce: la domanda, che Aria legge, dice chi, e il si' e' quello stretto di `YesNo`. */
  @Test
  fun callsTakeTheVoiceAndSayWho() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CALL_PHONE)
    val (pending, touchOnly, out) = asked(false) { ChiamaTool().run(buildJsonObject { put("numero", "333 000 0000") }, it) }
    assertFalse(touchOnly)
    assertTrue(pending.title, pending.title.contains("333 000 0000"))
    assertNotNull("ha detto no: non parte niente", out)
  }

  @Test
  fun touchLetsItThrough() {
    assertNull(asked(true) { it.confirmOnScreen("prova_invia", "Inviare?", null) }.third)
    assertNotNull(asked(false) { it.confirmOnScreen("prova_invia", "Inviare?", null) }.third)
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
    for ((key, value) in listOf("cancella_cronologia" to "tutto", "cancella_ricordi" to "tutto", "cancella_dalle_app" to "tutto", "consenso_app" to "Posta di prova:dimentica")) {
      val (pending, touchOnly, out) = asked(false) { ImpostaTool().run(args(key, value), it) }
      assertTrue("$key: solo col tocco", touchOnly)
      assertFalse("$key: ${pending.detail}", pending.detail.orEmpty().contains("letto"))
      assertNotNull(out)
    }
  }

  /** Ogni «Dimentica» vuole il tocco, e la domanda mostra il ricordo; uno che sembra riservato non si mostra e non si cancella. */
  @Test
  fun forgettingWaitsForTheScreen() {
    val (one, touchOnly, _) = asked(false) {
      it.memory.add("Abita a Lecce inventata", null, 1L)
      DimenticaTool().run(buildJsonObject { put("testo", "Lecce") }, it)
    }
    assertTrue(touchOnly)
    assertTrue(one.title, one.title.contains("Abita a Lecce inventata"))
    assertTrue(asked(false) { DimenticaTool().run(buildJsonObject { put("tutto", true) }, it) }.second)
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
