package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

  /** Con la cronologia se ne vanno anche le domande non inviate: il foglio di Aria le conta. */
  @Test fun deleteHistoryNamesTheUnsentQuestions() = runBlocking {
    val lost = mapOf(0 to "", 1 to "Se ne va anche 1 domanda in coda o non inviata. ", 3 to "Se ne vanno anche 3 domande in coda o non inviate. ")
    for ((count, words) in lost) SettingWorld(denied.first()).use { w ->
      w.cleanup.unsent = count
      val chat = w.chat()
      assertTrue(w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "cancella_cronologia").notConfirmed())
      assertEquals("${words}Non si potrà annullare.", w.asked.single().second)
    }
  }

  /** 2.0.1 · G1: le cancellazioni totali non si annullano, quindi un si' detto a voce non basta. E nessuna fonte inventata. */
  @Test fun totalDeletionsNeedTheScreen() = runBlocking {
    for (key in listOf("cancella_cronologia", "cancella_ricordi", "cancella_dalle_app")) SettingWorld(ConfirmationOutcome.REJECTED).use { w ->
      val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
      val turn = gate.forTurn()
      val chat = w.chat()
      val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat), gate = gate)
      val out = async { withContext(turn) { w.impose(ctx, key, "tutto") } }
      val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
      assertTrue("$key: solo col tocco", turn.touchOnly(pending))
      assertFalse("$key: ${pending.detail}", pending.detail.orEmpty().contains("letto"))
      turn.gate.resolve(pending.id, false)
      assertTrue(out.await().notConfirmed())
    }
  }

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
    applied = { assertEquals(listOf("microfono" to Surface.APP), ports.system) },
  )

  @Test fun undoClassBNeedsTap() = runBlocking {
    // B-1: annullare via `imposta(azione=annulla)` una voce il cui ripristino tocca soldi o permessi richiede il tocco.
    val cases: List<Pair<String, suspend SettingWorld.(Long) -> Unit>> = listOf(
      "solo_gratuiti" to { chat ->
        SettingComponents(pampai, ai, engine, ports).write("freeOnly", "false")
        assertFalse(impose(ctx(conversationId = chat, messageId = answer(chat)), "solo_gratuiti", "on").refused())
      },
      "tetto_spesa" to { chat ->
        val before = pampai.current().spendCapDailyRequests
        val target = if (before == 40) 60 else 40
        assertFalse(impose(ctx(conversationId = chat, messageId = answer(chat)), "tetto_spesa", target.toString()).refused())
      },
      "modello" to { chat ->
        SettingComponents(pampai, ai, engine, ports).write("freeOnly", "false")
        ai.setChatModel(ProviderId.OPENROUTER, "anthropic/costoso-1")
        assertFalse(impose(ctx(conversationId = chat, messageId = answer(chat)), "modello", "Llama Gratis", scope = "predefinito").refused())
      },
      "consenso_app" to { chat ->
        ports.consents["com.example.posta"] = AiAssistConsentState.Allowed
        assertFalse(impose(ctx(conversationId = chat, messageId = answer(chat)), "consenso_app", "Posta di prova:blocca").refused())
      },
    )
    val initialCap = SettingWorld().use { it.pampai.current().spendCapDailyRequests }
    try {
      for ((key, prepare) in cases) {
        SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
          val chat = w.chat("B1 $key")
          w.prepare(chat)
          w.asked.clear()
          val deniedCtx = w.ctx(conversationId = chat, messageId = w.answer(chat))
          val rejectCtx = dev.pampa.pampai.core.assistant.tools.PampaiToolContext(
            deniedCtx.app, deniedCtx.zone, deniedCtx.locale, deniedCtx.now, deniedCtx.surface, deniedCtx.mode, deniedCtx.actionsEnabled,
            deniedCtx.gate, deniedCtx.memory, deniedCtx.conversations, deniedCtx.settings, deniedCtx.http, deniedCtx.provider,
            deniedCtx.deepCapabilities, deniedCtx.conversationId, permissions = deniedCtx.permissions, reminders = deniedCtx.reminders,
            fluidify = deniedCtx.fluidify, usage = deniedCtx.usage, aiSettings = deniedCtx.aiSettings,
            confirmOverride = { _, title, detail -> w.asked += title to detail; ConfirmationOutcome.REJECTED },
            personality = deniedCtx.personality, messageId = deniedCtx.messageId, settingChanges = w.executor,
          )
          val deniedOut = w.impose(rejectCtx, key, action = "annulla")
          assertTrue("$key: annulla deve chiedere il tocco", deniedOut.notConfirmed())
          assertEquals("$key: una conferma chiesta", 1, w.asked.size)
          assertFalse("$key: cambio non annullato se negato", w.changes.all().first().undone)

          val okOut = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), key, action = "annulla")
          assertFalse("$key: ${okOut.text}", okOut.refused() || okOut.notConfirmed())
          assertTrue("$key: cambio annullato dopo il tocco", w.changes.all().first().undone)
        }
      }
    } finally {
      SettingWorld().use { it.pampai.setSpendCapDailyRequests(initialCap) }
    }
  }

  @Test fun spendCapSyncsCoordinatorAndLedger() = runBlocking {
    // B-2: `tetto_spesa` aggiorna davvero SpendCapCoordinator + BudgetLedger in-process, sia su imposta che su Annulla.
    SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
      val ledger = dev.pampa.pampai.core.assistant.durable.BudgetLedger(w.db)
      val budgets = dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator(ledger, w.db)
      val spendCap = dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator(w.pampai, budgets, { w.db.durable() })
      val initial = w.pampai.current().spendCapDailyRequests
      try {
        spendCap.setDailyRequestCap(null)
        w.ports.onSpendCap = { limit -> spendCap.setDailyRequestCap(limit); true }
        val chat = w.chat("SpendCap B2")
        val out = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "tetto_spesa", "12")
        assertFalse(out.text, out.refused())
        assertEquals(12, w.pampai.current().spendCapDailyRequests)
        assertEquals(
          12L,
          w.db.durable().caps().firstOrNull { it.id == dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator.SPEND_CAP_ID }?.requests,
        )
        assertTrue(w.executor.undo(w.changes.all().first().id) is SettingUndoResult.Undone)
        assertNull(w.pampai.current().spendCapDailyRequests)
        assertNull(
          w.db.durable().caps().firstOrNull { it.id == dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator.SPEND_CAP_ID },
        )
      } finally {
        spendCap.setDailyRequestCap(initial)
      }
    }
  }

  @Test fun appConsentUnblockUsesNotAskedK7() = classB(
    setup = { ports.consents["com.example.posta"] = AiAssistConsentState.Denied },
    case = { impose(it, "consenso_app", "Posta di prova:sblocca") },
    unchanged = { assertEquals(AiAssistConsentState.Denied, ports.consents["com.example.posta"]) },
    applied = { assertEquals(AiAssistConsentState.NotAsked, ports.consents["com.example.posta"]) },
  )

  @Test fun sessionAndroidPermissionEmitsSystemBus() = runBlocking {
    // C-3: dal pop-up `Surface.SESSION`, `openSystemPage` passa dal bus `SettingsPageRequests` con prefisso `system:`.
    SettingWorld(ConfirmationOutcome.CONFIRMED).use { w ->
      val received = mutableListOf<SettingsPageRequest>()
      val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
        SettingsPageRequests.requests.collect { received += it }
      }
      try {
        val ports = AppSettingPorts(
          w.app,
          io.mockk.mockk(relaxed = true),
          io.mockk.mockk(relaxed = true),
          lazyMock(),
          lazyMock(),
          lazyMock(),
          lazyMock(),
          lazyMock(),
          lazyMock(),
        )
        assertTrue(ports.openSystemPage("microfono", Surface.SESSION))
        assertEquals(listOf(SettingsPageRequest(SettingsPageRequests.SYSTEM_PREFIX + "microfono", Surface.SESSION)), received)
      } finally {
        job.cancel()
      }
    }
  }

  private inline fun <reified T : Any> lazyMock(): dagger.Lazy<T> = dagger.Lazy { io.mockk.mockk<T>(relaxed = true) }
}
