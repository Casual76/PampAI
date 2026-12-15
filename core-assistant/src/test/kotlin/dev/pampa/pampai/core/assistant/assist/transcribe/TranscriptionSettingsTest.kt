package dev.pampa.pampai.core.assistant.assist.transcribe

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.TranscribeSpendEntity
import dev.pampa.pampai.core.assistant.db.TranscribeCapEntity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscriptionSettingsTest {
  private val kit = TranscribeKit(ApplicationProvider.getApplicationContext())
  private val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
  private val folder = "Corso di prova"
  private val segments = ""","timestamps":"segment""""
  private val key = """"key":"$folder","currency":"USD""""

  @After fun close() = kit.close()

  private fun billing(): TranscriptionBilling {
    val keys = mockk<AiKeyStore>()
    val groq = kit.groq
    groq.billing = AiKeyBilling.Unknown
    kit.keyPrints[groq.id] = "impronta-di-prova"
    coEvery { keys.fingerprint(groq.id) } answers { kit.keyPrints[groq.id] }
    coEvery { keys.billing(groq.id) } answers { groq.billing }
    coEvery { keys.setBilling(groq.id, any(), any()) } answers {
      groq.billing = secondArg()
      true
    }
    return TranscriptionBilling(keys, kit.keyStates) { kit.parts }
  }

  @Test fun folderAndDurationSurviveRelease() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, budget = key + ""","label":"Storia di prova"""")
    kit.drive()
    kit.assertDone(id)
    kit.call("transcribe_release", """{"protocol":5,"jobId":"$id"}""")
    assertTrue(kit.jobs.get(NOTES, id)?.released != false)
    kit.jobs.remove(NOTES, id)
    kit.db.openHelper.readableDatabase.query(
      "SELECT folderLabel, jobDurationMillis FROM assist_transcribe_spend"
    ).use {
      assertTrue(it.moveToFirst())
      assertEquals("Storia di prova", it.getString(0))
      assertEquals(kit.codec.durationMillis, it.getLong(1))
    }
  }

  @Test fun billingMovesWaitingToFreeService() = runBlocking {
    val billing = billing()
    kit.settings = kit.settings.copy(modelStyle = AiModelStyleChoice(freeOnly = true))
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    assertEquals("key_billing", kit.status(id).str("reason"))
    kit.services = listOf(kit.groq, kit.gemini)
    val service = ProviderId.GROQ
    for (answer in listOf(AiKeyBilling.BillingAssumed, AiKeyBilling.Billing)) {
      val shown = requireNotNull(billing.current(service))
      assertTrue(billing.set(shown, answer))
      assertEquals(answer.id, kit.db.aiKeyStates().get(service.id)?.billing)
      kit.drive()
      kit.assertDone(id)
      val next = AiAssistDictation.newOpId()
      kit.transcribe(next)
      kit.drive()
      kit.assertDone(next)
      assertTrue(kit.groq.calls.isEmpty())
      assertTrue(kit.gemini.calls.isNotEmpty())
    }
  }

  @Test fun newKeyRejectsOldAnswerAndAsksAgain() = runBlocking {
    val billing = billing()
    val service = kit.groq.id
    val first = requireNotNull(billing.current(service))
    assertTrue(billing.set(first, AiKeyBilling.BillingAssumed))
    assertEquals("price_confirm", kit.transcribe().str("reason"))
    val old = requireNotNull(billing.current(service))
    kit.keyPrints[service] = "altra-impronta-di-prova"
    kit.groq.billing = AiKeyBilling.Unknown
    assertFalse(billing.set(old, AiKeyBilling.Free))
    assertEquals(AiKeyBilling.Unknown, billing.current(service)?.billing)
    assertEquals(AiKeyBilling.Unknown.id, kit.db.aiKeyStates().get(service.id)?.billing)
    assertEquals("key_billing", kit.transcribe().str("reason"))
  }

  @Test fun revokeOneAsksAgainOnlyForThatModel() = runBlocking {
    kit.services = listOf(kit.mistral)
    val dao = kit.db.modelApprovals()
    val now = System.currentTimeMillis()
    val first = AssistModelApprovalEntity(NOTES, kit.mistral.id.id, kit.mistral.model, now)
    val second = first.copy(service = kit.openRouter.id.id, model = kit.openRouter.model)
    dao.upsert(first)
    dao.upsert(second)
    dao.upsert(first.copy(packageName = "altra.app"))
    val id = AiAssistDictation.newOpId()
    assertNotEquals("price_confirm", kit.transcribe(id, extra = segments).str("reason"))
    kit.cancel(id)
    val selected = settings.approvals().single { it.pkg == NOTES && it.service == first.service }
    settings.revoke(selected)
    assertEquals("price_confirm", kit.transcribe(extra = segments).str("reason"))
    assertTrue(dao.approved(NOTES, second.service, second.model))
    assertTrue(dao.approved("altra.app", first.service, first.model))
  }

  @Test fun uncertainWithoutAmountIsNotZero() {
    kit.db.transcribeSpend().upsert(TranscribeSpendEntity("tentativo-finto", NOTES, folder, "lavoro-finto",
      "mistral", "modello-finto", outcome = "uncertain", createdAtMillis = T0))
    kit.db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, folder, 1_000_000, "USD", T0))
    kit.services = listOf(kit.mistral)
    kit.observed(kit.mistral, 600)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments, budget = key)
    kit.drive(5)
    assertTrue(kit.mistral.calls.isEmpty())
    assertEquals("budget", kit.status(id).str("reason"))
  }

  @Test fun lowerFolderCapStopsBeforeSending() = runBlocking {
    kit.services = listOf(kit.mistral)
    kit.observed(kit.mistral, 600)
    settings.setCap(NOTES, null, 2_000_000)
    settings.setCap(NOTES, folder, 1_000_000)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments, budget = key)
    settings.setCap(NOTES, folder, 10)
    kit.drive(5)
    assertEquals("budget", kit.status(id).str("reason"))
    assertTrue(kit.mistral.calls.isEmpty())
    assertEquals(10L, kit.budget(folder).long("capMicros"))
    val account = settings.read().single { it.pkg == NOTES }
    assertEquals(2_000_000L, account.cap)
    assertEquals(10L, account.folders.single().cap)
    settings.setCap(NOTES, folder, null)
    assertNull(kit.budget(folder).long("capMicros"))
    assertEquals(2_000_000L, kit.budget().long("capMicros"))
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun uncertainCountedOnceAndBlockedVisible() = runBlocking {
    kit.services = listOf(kit.mistral)
    kit.observed(kit.mistral, 600)
    kit.mistral.handler = { _, _ -> throw AiError.Network("rete di prova") }
    kit.transcribe(extra = segments, budget = key + ""","onUnknownCharge":"stop"""")
    kit.drive(6)
    kit.transcribe(extra = segments, budget = key)
    kit.drive(6)
    val account = settings.read().single { it.pkg == NOTES }
    val group = account.folders.single()
    assertEquals(folder, group.key)
    assertEquals(setOf("uncertain_spend", "charge_unresolved"), group.jobs.map { it.reason }.toSet())
    assertTrue(group.spend.uncertain > 0)
    assertEquals(group.spend.uncertain, account.spend.spent)
    assertEquals(kit.budget().long("spentMicros"), group.spend.spent)
    assertEquals(1, kit.mistral.calls.size)
  }

  @Test fun ledgerIncludesRetiredUnknownAndMonthly() = runBlocking {
    val now = System.currentTimeMillis()
    val row = TranscribeSpendEntity("prova", NOTES, folder, "lavoro-privato", "mistral", "modello",
      durationMillis = 15_000, outcome = "charged", createdAtMillis = now, settledAtMillis = now)
    kit.db.transcribeSpend().upsert(row)
    kit.db.transcribeSpend().upsert(row.copy(attemptId = "prima", chargedMicros = 123,
      createdAtMillis = now - 40L * 86_400_000, settledAtMillis = now - 40L * 86_400_000))
    kit.db.modelApprovals().upsert(AssistModelApprovalEntity(NOTES, row.service, row.model, now))
    val account = settings.read().single { it.pkg == NOTES }
    assertEquals(123L, account.spend.spent)
    assertTrue(account.spend.unknown)
    assertFalse(account.toString().contains(row.jobId))
    val month = settings.approvals().single().monthly
    assertTrue(month.unknown)
    assertEquals(0L, month.spent)
  }
}
