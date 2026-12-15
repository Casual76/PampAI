package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20b · La Classe B (§ 7.1.2): soldi, chiavi, cancellazioni e permessi **non partono** se il tocco e' negato o
 * scade, e partono solo dopo il tocco. Un mondo nuovo per ogni esito, cosi' niente passa da una prova all'altra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImpostaConfirmationClassTest {

  private val denied = listOf(ConfirmationOutcome.REJECTED, ConfirmationOutcome.TIMEOUT)

  /** [case] con ogni esito negato (niente deve cambiare, [unchanged]) e poi confermato ([applied]). */
  private fun classB(
    setup: suspend SettingWorld.() -> Unit = {},
    case: suspend SettingWorld.(PampaiToolContext) -> dev.antigravity.fluidengine.ai.tools.ToolOutput,
    unchanged: suspend SettingWorld.() -> Unit,
    applied: suspend SettingWorld.() -> Unit,
  ) = runBlocking {
    for (outcome in denied) {
      SettingWorld(outcome).use { w ->
        w.setup()
        val chat = w.chat()
        val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat))
        val out = w.case(ctx)
        assertTrue("$outcome: ${out.text}", out.notConfirmed())
        assertEquals("$outcome: il foglio di conferma c'era", 1, w.asked.size)
        ctx.drainAfterTurn().forEach { it() }
        w.unchanged()
        assertEquals("$outcome: niente in cronologia", 0, w.files.writes)
        assertTrue("$outcome: nessuna card", ctx.settingNotices.isEmpty())
      }
    }
    SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
      w.setup()
      val chat = w.chat()
      val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat))
      val out = w.case(ctx)
      assertFalse(out.text, out.refused() || out.notConfirmed())
      assertEquals(1, w.asked.size)
      ctx.drainAfterTurn().forEach { it() }
      w.applied()
    }
  }

  // ── soldi ────────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun freeOnlyOffNeedsTap() = classB(
    setup = { SettingComponents(pampai, ai, engine, ports).write("freeOnly", "true") },
    case = { impose(it, "solo_gratuiti", "off") },
    unchanged = { assertTrue(ai.current().modelStyle.freeOnly) },
    applied = { assertFalse(ai.current().modelStyle.freeOnly) },
  )

  @Test fun paidModelNeedsTap() = classB(
    setup = { SettingComponents(pampai, ai, engine, ports).write("freeOnly", "false") },
    case = { impose(it, "modello", "Costoso Uno", scope = "predefinito") },
    unchanged = { assertFalse(ai.current().chatModels[ProviderId.OPENROUTER] == "anthropic/costoso-1") },
    applied = { assertEquals("anthropic/costoso-1", ai.current().chatModels[ProviderId.OPENROUTER]) },
  )

  @Test fun spendCapNeedsTap() = runBlocking {
    val before = SettingWorld().use { it.pampai.current().spendCapDailyRequests }
    val target = if (before == 50) 70 else 50
    classB(
      case = { impose(it, "tetto_spesa", target.toString()) },
      unchanged = { assertEquals(before, pampai.current().spendCapDailyRequests) },
      applied = {
        assertEquals(target, pampai.current().spendCapDailyRequests)
        // Torna com'era: le preferenze di PampAI sono del processo.
        assertTrue(executor.undo(changes.all().first().id) is SettingUndoResult.Undone)
        assertEquals(before, pampai.current().spendCapDailyRequests)
      },
    )
  }

  @Test fun paidModelTurnsFreeOnlyOffAndBack() = runBlocking {
    SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
      SettingComponents(w.pampai, w.ai, w.engine, w.ports).write("freeOnly", "true")
      val before = w.ai.current().chatModels[ProviderId.OPENROUTER]
      val chat = w.chat()
      val out = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "modello", "Caro Due", scope = "predefinito")
      assertFalse(out.text, out.refused())
      assertTrue(w.asked.single().second!!.contains("Solo modelli gratuiti"))
      assertFalse(w.ai.current().modelStyle.freeOnly)
      assertEquals("openai/caro-2", w.ai.current().chatModels[ProviderId.OPENROUTER])
      assertTrue(w.executor.undo(w.changes.all().first().id) is SettingUndoResult.Undone)
      assertTrue("Annulla rimette «Solo modelli gratuiti»", w.ai.current().modelStyle.freeOnly)
      assertEquals(before, w.ai.current().chatModels[ProviderId.OPENROUTER])
    }
  }

  // ── chiavi ───────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun keysPageOpensOnlyAfterTap() = classB(
    case = { impose(it, "chiavi") },
    unchanged = { assertTrue(ports.opened.isEmpty()) },
    applied = {
      assertEquals(listOf("chiavi" to Surface.APP), ports.opened)
      assertEquals("aprire una pagina non e' un cambio: niente cronologia", 0, files.writes)
    },
  )

  @Test fun pastedKeyIsRefusedNotSaved() = runBlocking {
    SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
      val secret = "sk-or-v1-0123456789abcdef0123456789abcdef0123456789abcdef"
      for (key in listOf("chiavi", "come_risponde", "tetto_spesa")) {
        val out = w.impose(w.ctx(), key, secret)
        assertTrue("$key: ${out.text}", out.refused())
        assertFalse("$key: la chiave non torna al modello", out.text.contains(secret))
      }
      assertTrue(w.asked.isEmpty())
      assertTrue(w.ports.opened.isEmpty())
      assertEquals(0, w.files.writes)
      assertFalse(w.personality.currentSoulForPrompt().contains(secret))
    }
  }

  // ── cancellazioni ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun deleteChatNeedsTap() = runBlocking {
    for (outcome in denied + ConfirmationOutcome.CONFIRMED) {
      SettingWorld(outcome).use { w ->
        val chat = w.chat("Da cancellare")
        val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat))
        val out = w.impose(ctx, "cancella_chat", "corrente")
        ctx.drainAfterTurn().forEach { it() }
        if (outcome == ConfirmationOutcome.CONFIRMED) {
          assertFalse(out.text, out.refused())
          assertEquals("la chat in corso si cancella a risposta chiusa", listOf(chat), w.cleanup.deleted)
          assertNull(w.conversations.conversation(chat))
          assertFalse(w.changes.all().single().reversible)
        } else {
          assertTrue(out.notConfirmed())
          assertNotNull(w.conversations.conversation(chat))
          assertTrue(w.cleanup.deleted.isEmpty())
        }
      }
    }
  }

  @Test fun deleteHistoryNeedsTap() = classB(
    case = { impose(it, "cancella_cronologia") },
    unchanged = { assertEquals(0, cleanup.deletedAll) },
    applied = { assertEquals(1, cleanup.deletedAll) },
  )

  @Test fun forgetMemoriesNeedsTap() = classB(
    case = { impose(it, "cancella_ricordi") },
    unchanged = { assertEquals(0, ports.forgotAll) },
    applied = { assertEquals(1, ports.forgotAll) },
  )

  @Test fun clearFromAppsNeedsTap() = classB(
    case = { impose(it, "cancella_dalle_app", "Posta di prova") },
    unchanged = { assertTrue(ports.cleared.isEmpty()) },
    applied = { assertEquals(listOf<String?>("com.example.posta"), ports.cleared) },
  )

  // ── permessi ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun appConsentNeedsTapAndUndoes() = classB(
    case = { impose(it, "consenso_app", "Posta di prova:blocca") },
    unchanged = { assertNull(ports.consents["com.example.posta"]) },
    applied = {
      assertEquals(AiAssistConsentState.Denied, ports.consents["com.example.posta"])
      assertTrue(executor.undo(changes.all().first().id) is SettingUndoResult.Undone)
      assertEquals(AiAssistConsentState.NotAsked, ports.consents["com.example.posta"])
    },
  )

  @Test fun forgetAppNeedsTap() = classB(
    case = { impose(it, "consenso_app", "Posta di prova:dimentica") },
    unchanged = { assertTrue(ports.forgotten.isEmpty()) },
    applied = { assertEquals(listOf("com.example.posta"), ports.forgotten) },
  )

  @Test fun androidPermissionNeedsTap() = classB(
    case = { impose(it, "permesso_android", "microfono") },
    unchanged = { assertTrue(ports.system.isEmpty()) },
    applied = { assertEquals(listOf("microfono"), ports.system) },
  )
}
