package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · I fogli di PampAI (P-36 § 4–7) sopra l'ospite vero: prezzo sconosciuto con «Non chiedere più» per
 * modello, fatturazione della chiave con «Sì», «No» e «Non lo so», quota delle parole, pezzo forse pagato. Solo il nome
 * dell'app, nessun importo, nessun titolo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeChoicesSheetTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val kit = TranscribeKit(app)
  private val segments = ""","timestamps":"segment""""
  private val choices = TranscribeChoices(
    parts = { kit.parts },
    labelOf = { "Pampa Notes" },
    io = Dispatchers.Unconfined,
  )

  @After fun close() = kit.close()

  private fun sheet(id: String) = runBlocking { kit.jobs.get(NOTES, id)?.let(ChoiceAddress::of)?.let { choices.sheet(it) } }
  private fun answer(sheet: TranscribeChoices.Sheet, option: String) = runBlocking { choices.answer(sheet, option) }

  @Test fun lateTapCannotApproveNewQuote() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    val old = sheet(id)!!
    assertTrue(answer(old, "confirm"))
    kit.services = listOf(kit.openRouter)
    kit.drive()
    assertNotEquals(old.decisionId, sheet(id)!!.decisionId)
    assertFalse(answer(old, "remember"))
    assertFalse(kit.db.modelApprovals().approved(NOTES, kit.openRouter.id.id, kit.openRouter.model))
  }

  @Test fun priceSheetRememberAppliesToModel() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    val sheet = sheet(id)!!
    assertEquals(listOf("confirm", "cancel"), sheet.options.map { it.id })
    assertTrue(sheet.rememberWarning!!.contains("limite"))
    assertTrue(sheet.message.contains("Dopo il primo uso"))
    assertTrue(sheet.title.startsWith("Pampa Notes"))
    assertTrue(sheet.message.contains(kit.mistral.model))
    assertTrue(answer(sheet, "remember"))
    kit.drive()
    kit.assertDone(id)
    val next = AiAssistDictation.newOpId()
    assertNotEquals("price_confirm", kit.transcribe(next, extra = segments).str("reason"))
    assertNull(sheet(next))
  }

  @Test fun priceSheetCancelRefusesWithoutSpend() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    assertTrue(answer(sheet(id)!!, "cancel"))
    assertEquals("price_refused", kit.status(id).str("reason"))
    assertEquals(0, kit.mistral.calls.size)
    assertNull(sheet(id))
  }

  @Test fun billingSheetNoLetsJobRun() {
    kit.groq.billing = AiKeyBilling.Unknown
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(3)
    val sheet = sheet(id)!!
    assertEquals(listOf("billing", "free", "billing_assumed"), sheet.options.map { it.id })
    assertEquals(listOf("Sì", "No", "Non lo so"), sheet.options.map { it.label })
    assertTrue(sheet.message.contains("Groq"))
    assertTrue(answer(sheet, "free"))
    assertEquals(AiKeyBilling.Free, kit.groq.billing)
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun wordsSheetOffersOtherService() {
    kit.services = listOf(kit.groq, kit.gemini)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    val sheet = sheet(id)!!
    assertEquals(listOf("wait", "continue_without_words", "other_service"), sheet.options.map { it.id })
    assertTrue(answer(sheet, "other_service"))
    kit.drive()
    kit.assertDone(id)
    assertTrue(kit.gemini.calls.isNotEmpty())
  }

  /** R39 · La proposta cambia a foglio aperto: il tocco non vale per quella nuova, e il foglio non dice «fatto». */
  private fun changedOffer(option: String) {
    kit.services = listOf(kit.groq, kit.gemini)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    val old = sheet(id)!!
    kit.keyPrints[kit.gemini.id] = "altra-impronta-di-prova"
    assertFalse(answer(old, option))
    assertEquals(TranscribeChoices.WORDS, kit.status(id).str("reason"))
    val again = sheet(id)!!
    assertNotEquals("la domanda e' stata rifatta con una decisione nuova", old.decisionId, again.decisionId)
    assertTrue("la stessa risposta vale per la proposta nuova", answer(again, option))
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun changedOfferIsNotAnAcceptedService() = changedOffer("other_service")
  @Test fun changedOfferIsNotAcceptedWithoutWords() = changedOffer("continue_without_words")

  @Test fun uncertainSheetSkipLeavesGap() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    kit.mistral.handler = { n, o -> if (n == 1) throw AiError.Network("rete caduta") else FakeStt.words("parola$n prova$n", o.language, costUsd = 0.006) }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    kit.drive(6)
    val sheet = sheet(id)!!
    assertEquals(listOf("retry", "skip"), sheet.options.map { it.id })
    assertFalse(answer(sheet, "inventata"))
    assertTrue(answer(sheet, "skip"))
    kit.drive()
    kit.assertDone(id)
    assertEquals("skipped", kit.result(kit.status(id)).chunks.first().status)
    assertEquals(3, kit.mistral.calls.size)
  }

  @Test fun noSheetForRunningOrUnknownJob() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    assertNull(sheet(id))
    assertNull(sheet(AiAssistDictation.newOpId()))
  }

  @Test fun confirmUriParsedStrictly() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    val uri = kit.transcribe(id, extra = segments).str("confirmUri")!!
    val address = ChoiceAddress.parse(android.net.Uri.parse(uri))!!
    assertEquals(NOTES, address.owner)
    assertEquals(id, address.job)
    assertEquals(sheet(id)!!.decisionId, address.decision)
    assertNull(ChoiceAddress.parse(android.net.Uri.parse("pampai://transcribe/confirm/$id")))
    assertNull(runBlocking { choices.sheet(address.copy(owner = "$NOTES.debug")) })
    assertNull(runBlocking { choices.sheet(address.copy(decision = AiAssistDictation.newOpId())) })
  }

  @Test fun billingTargetSurvivesReorderAndRestart() {
    kit.groq.billing = AiKeyBilling.Unknown
    kit.gemini.billing = AiKeyBilling.Unknown
    kit.services = listOf(kit.gemini, kit.groq)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.services = listOf(kit.groq, kit.gemini)
    kit.restart()
    kit.drive()
    val shown = sheet(id)!!
    assertEquals(ProviderId.GEMINI, shown.key!!.provider)
    assertTrue(answer(shown, "free"))
    assertEquals(AiKeyBilling.Unknown, kit.groq.billing)
    assertEquals(AiKeyBilling.Free, kit.gemini.billing)
  }

  @Test fun billingLockedToAskedKeyAndDecision() {
    kit.groq.billing = AiKeyBilling.Unknown
    kit.services = listOf(kit.mistral, kit.groq)
    val ids = List(2) { AiAssistDictation.newOpId().also { id -> kit.transcribe(id) } }
    val old = sheet(ids.first())!!
    assertEquals(ProviderId.GROQ, old.key!!.provider)
    kit.keyPrints[ProviderId.GROQ] = "altra-impronta-finta"
    assertFalse(answer(old, "free"))
    assertEquals(AiKeyBilling.Unknown, kit.groq.billing)
    kit.drive()
    val current = sheet(ids.first())!!
    val late = sheet(ids.last())!!
    assertTrue(answer(current, "billing_assumed"))
    assertFalse(answer(late, "free"))
    assertEquals(AiKeyBilling.BillingAssumed, kit.groq.billing)
    ids.forEach { assertNotEquals("key_billing", kit.jobs.get(NOTES, it)!!.reason) }
  }

  /** R39 · La fatturazione e' salvata ma il risveglio e' mancato a tutti: riaprire una richiesta fa ripartire anche l'altra. */
  @Test fun reopeningOneWakesEveryBilledJob() {
    kit.groq.billing = AiKeyBilling.Unknown
    kit.services = listOf(kit.mistral, kit.groq)
    val ids = List(2) { AiAssistDictation.newOpId().also { id -> kit.transcribe(id) } }
    ids.forEach { assertEquals(TranscribeChoices.BILLING, kit.jobs.get(NOTES, it)!!.reason) }
    kit.groq.billing = AiKeyBilling.Free
    assertNull(sheet(ids.first()))
    ids.forEach { assertNotEquals(TranscribeChoices.BILLING, kit.jobs.get(NOTES, it)!!.reason) }
  }

  /** Con Aria spenta nessuna domanda ha avuto risposta: riaprirne una non fa decadere le altre. */
  @Test fun missingServiceLeavesOtherQuestionsAlone() {
    kit.groq.billing = AiKeyBilling.Unknown
    kit.services = listOf(kit.mistral, kit.groq)
    val ids = List(2) { AiAssistDictation.newOpId().also { id -> kit.transcribe(id) } }
    val asked = kit.jobs.get(NOTES, ids.last())!!.control.decisionId
    kit.services = emptyList()
    assertNull(sheet(ids.first()))
    val other = kit.jobs.get(NOTES, ids.last())!!
    assertEquals(TranscribeChoices.BILLING, other.reason)
    assertEquals(asked, other.control.decisionId)
    kit.services = listOf(kit.mistral, kit.groq)
    assertNotNull(sheet(ids.last()))
  }

  @Test fun knownQuoteShowsMoneyAndDuration() {
    kit.groq.billing = AiKeyBilling.Billing
    kit.observed(kit.groq, 600)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val job = kit.jobs.get(NOTES, id)!!
    kit.jobs.put(job.copy(receipt = job.receipt.copy(spent = true, spentMicros = 7)))
    val shown = sheet(id)!!
    assertTrue(shown.message.contains("25 min"))
    assertTrue(shown.message.contains("0,015 USD"))
    assertTrue(shown.message.contains("0,000007 USD"))
    assertFalse(shown.title.contains("sconosciuto"))
    assertNull(shown.rememberWarning)
    assertFalse(answer(shown, "remember"))
  }

  @Test fun approvalAndWakeRollBackTogether() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    val shown = sheet(id)!!
    kit.db.openHelper.writableDatabase.execSQL(
      "CREATE TRIGGER stop_approval BEFORE INSERT ON assist_model_approvals BEGIN SELECT RAISE(ABORT, 'prova'); END")
    assertFalse(answer(shown, "remember"))
    assertEquals(shown.decisionId, sheet(id)!!.decisionId)
    assertTrue(kit.db.modelApprovals().all().isEmpty())
  }

  @Test fun modelChangeAndRevocationForgetYes() {
    kit.services = listOf(kit.mistral)
    val first = AiAssistDictation.newOpId()
    kit.transcribe(first, extra = segments)
    assertTrue(answer(sheet(first)!!, "remember"))
    kit.services = listOf(FakeStt(ProviderId.MISTRAL, "altro-modello-finto"))
    val second = AiAssistDictation.newOpId()
    kit.transcribe(second, extra = segments)
    assertTrue(sheet(second)!!.message.contains("altro-modello-finto"))
    kit.services = listOf(kit.mistral)
    val third = AiAssistDictation.newOpId()
    kit.transcribe(third, extra = segments)
    assertTrue(answer(sheet(third)!!, "remember"))
    kit.host.setNeedConsent(NOTES, "transcribe", dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.Denied)
    assertTrue(kit.db.modelApprovals().all().isEmpty())
  }
}
