package dev.pampa.pampai.core.assistant.assist.transcribe

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.pampa.pampai.core.assistant.db.TranscribeCapEntity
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Le scelte della trascrizione lunga (P-36 § 15, prove 5–14 e 16–19, tranne la 11 che sta in
 * [TranscribeWorkerTest]) sull'ospite vero dell'engine coi pezzi di PampAI: Room, registro delle spese, stato delle chiavi,
 * sì per modello, notifiche. Servizi di voce finti, audio inventato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeChoicesTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val kit = TranscribeKit(app)

  @After fun close() = kit.close()

  private fun notices(): Int = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    .count { it.channelId == TranscribeNotifications.CHOICE_CHANNEL }

  private fun allowNotices() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

  private fun advance(minutes: Int) {
    kit.elapsed.addAndGet(minutes * 60_000L)
    kit.now.addAndGet(minutes * 60_000L)
    kit.tx.sweep()
  }

  private fun anHourOfScreen() {
    kit.screenOn = true
    kit.screen.millis()
    advance(60)
  }

  /** Mistral da' i tempi per frase: chi lo usa chiede le frasi, altrimenti l'engine offre la scelta delle parole. */
  private val SEGMENTS = ""","timestamps":"segment""""

  private fun paidUnknown() {
    kit.services = listOf(kit.mistral)
  }

  @Test fun p5PriceConfirmAtAcceptPerModel() {
    paidUnknown()
    val first = AiAssistDictation.newOpId()
    val front = AiAssistDictation.newOpId()
    kit.transcribe(front, extra = SEGMENTS)
    kit.now.incrementAndGet()
    val accepted = kit.transcribe(first, extra = SEGMENTS)
    assertTrue(accepted.long("position")!! > 1)
    assertEquals("price_confirm", accepted.str("reason"))
    assertEquals("pampai", accepted.str("answerIn"))
    assertNotNull(accepted.long("position"))
    kit.drive()
    assertEquals(0, kit.mistral.calls.size)
    assertEquals(0L, kit.jobs.budget(NOTES, null).spentMicros)
    kit.cancel(front)
    val choices = TranscribeChoices({ kit.parts }, { "Pampa Notes" })
    kotlinx.coroutines.runBlocking {
      val shown = choices.sheet(ChoiceAddress.of(kit.jobs.get(NOTES, first)!!)!!)!!
      assertTrue(choices.answer(shown, "remember"))
    }
    kit.drive()
    kit.assertDone(first)
    assertTrue(kit.mistral.calls.isNotEmpty())
    val second = AiAssistDictation.newOpId()
    assertNotEquals("price_confirm", kit.transcribe(second, extra = SEGMENTS).str("reason"))
    kit.services = listOf(kit.openRouter)
    val other = AiAssistDictation.newOpId()
    assertEquals("price_confirm", kit.transcribe(other, extra = SEGMENTS).str("reason"))
  }

  @Test fun p6PriceRefusedZeroSpendNoNotice() {
    allowNotices()
    paidUnknown()
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS, choices = "app")
    kit.status(id)
    anHourOfScreen()
    assertEquals(0, notices())
    kit.tx.confirmPrice(NOTES, id, false, kit.status(id).str("decisionId"))
    val status = kit.status(id)
    assertEquals("cancelled", status.str("state"))
    assertEquals("price_refused", status.str("reason"))
    assertEquals(0L, status.long("spentMicros"))
    assertEquals(0, kit.mistral.calls.size)
    assertEquals(0, notices())
  }

  @Test fun p7WordsQuotaChoicesAndAppNoNotice() {
    allowNotices()
    kit.services = listOf(kit.groq, kit.gemini)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, choices = "app")
    kit.drive(4)
    val paused = kit.status(id)
    assertEquals("words_quota", paused.str("reason"))
    assertEquals("true", paused.str("needsChoice"))
    assertTrue(paused.strings("choices").containsAll(listOf("wait", "continue_without_words")))
    assertFalse("device" in paused.strings("choices"))
    anHourOfScreen()
    assertEquals(0, notices())
    val groqCalls = kit.groq.calls.size
    assertTrue("other_service" in paused.strings("choices"))
    kit.resume(id, ""","words":"other_service","decisionId":"${paused.str("decisionId")}"""")
    kit.drive()
    kit.assertDone(id)
    assertEquals(groqCalls, kit.groq.calls.size)
    assertTrue(kit.gemini.calls.isNotEmpty())
  }

  @Test fun p7WordsQuotaWaitHonoursRetryAfter() {
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    val paused = kit.status(id)
    kit.tx.choose(NOTES, id, "wait", paused.str("decisionId"))
    kit.groq.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language) }
    val calls = kit.groq.calls.size
    kit.drive(3)
    assertEquals("waiting_quota", kit.status(id).str("reason"))
    assertEquals(calls, kit.groq.calls.size)
    kit.now.addAndGet(31_000)
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun p7ContinueUsesOfferedSegments() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.groq, kit.mistral)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(30.0, RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val waiting = kit.jobs.get(NOTES, id)!!
    assertEquals("words_quota", waiting.reason)
    kit.tx.choose(NOTES, id, "continue_without_words", waiting.control.decisionId)
    kit.drive()
    kit.assertDone(id)
    assertEquals(1, kit.groq.calls.size)
    assertEquals(3, kit.mistral.calls.size)
    assertTrue(kit.mistral.calls.all { it.timestamps.name == "SEGMENT" })
    assertEquals("segment", kit.result(kit.status(id)).timing)
  }

  @Test fun p8UncertainStopHaltsPaidJobsOfApp() {
    kit.observed(kit.mistral, 600)
    paidUnknown()
    kit.mistral.handler = { _, _ -> throw AiError.Network("rete caduta") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    kit.drive(6)
    val paused = kit.status(id)
    assertEquals("uncertain_spend", paused.str("reason"))
    assertTrue(paused.long("uncertainMicros")!! > 0)
    assertTrue(kit.jobs.budget(NOTES, null).spentMicros >= paused.long("uncertainMicros")!!)
    assertEquals(1, kit.mistral.calls.size)
    val other = AiAssistDictation.newOpId()
    kit.transcribe(other, extra = SEGMENTS)
    kit.drive(6)
    assertEquals("charge_unresolved", kit.status(other).str("reason"))
    assertEquals(1, kit.mistral.calls.size)
    kit.restart()
    kit.drive(6)
    assertEquals(1, kit.mistral.calls.size)
    kit.services = listOf(kit.groq)
    val free = AiAssistDictation.newOpId()
    kit.transcribe(free)
    kit.drive()
    kit.assertDone(free)
    assertEquals(1, kit.mistral.calls.size)
    kit.mistral.handler = { _, o -> FakeStt.words("prova", o.language, 0.006) }
    paidUnknown()
    kit.tx.choose(NOTES, id, "skip", paused.str("decisionId"))
    kit.drive()
    kit.assertDone(other)
    kit.assertDone(id)
  }

  @Test fun p9UncertainContinueEndsUnresolved() {
    kit.observed(kit.mistral, 600)
    paidUnknown()
    kit.mistral.handler = { n, o -> if (n == 1) throw AiError.Network("rete caduta") else FakeStt.words("parola$n prova$n", o.language, costUsd = 0.006) }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS, budget = """"onUnknownCharge":"continue"""")
    kit.drive()
    val done = kit.status(id)
    assertEquals("done", done.str("state"))
    assertEquals(3, kit.mistral.calls.size)
    val result = kit.result(done)
    assertEquals("unresolved", result.chunks.first().status)
    assertEquals(0L, result.chunks.first().startMillis)
    assertEquals(600_000L, result.chunks.first().endMillis)
    assertEquals(listOf("p0.m4a", "p1.m4a", "p2.m4a"), kit.mistral.files)
    assertEquals(1L, done.long("uncertainChunks"))
  }

  @Test fun p10LowestBudgetWinsAndCurrency() {
    kit.observed(kit.mistral, 600)
    paidUnknown()
    kit.db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, "cartella-prova", 1_000_000, "USD", T0))
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS, budget = """"key":"cartella-prova","maxMicros":10,"currency":"USD"""")
    kit.drive(4)
    assertEquals("budget", kit.status(id).str("reason"))
    assertEquals(0, kit.mistral.calls.size)
    kit.db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, "cartella-stretta", 10, "USD", T0))
    val other = AiAssistDictation.newOpId()
    kit.transcribe(other, extra = SEGMENTS, budget = """"key":"cartella-stretta","maxMicros":1000000,"currency":"USD"""")
    kit.drive(4)
    assertEquals("budget", kit.status(other).str("reason"))
    assertEquals(0, kit.mistral.calls.size)
    val wrong = kit.transcribe(AiAssistDictation.newOpId(), budget = """"maxMicros":10,"currency":"EUR"""")
    assertEquals("budget_invalid", wrong.error())
    assertEquals("USD", wrong.str("expectedCurrency"))
  }

  @Test fun p12CapAndUnpricedRouterNoNetwork() {
    kit.services = listOf(kit.openRouter)
    kit.db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, "cartella-prova", 1_000_000, "USD", T0))
    val id = AiAssistDictation.newOpId()
    val refused = kit.transcribe(id, budget = """"key":"cartella-prova"""")
    assertEquals("price_unknown_with_cap", refused.error() ?: refused.str("reason"))
    kit.drive(3)
    assertEquals(0, kit.openRouter.calls.size)
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.openRouter, kit.mistral)
    val priced = AiAssistDictation.newOpId()
    kit.transcribe(priced, extra = SEGMENTS, budget = """"key":"cartella-prova"""")
    kit.drive()
    kit.assertDone(priced)
    assertEquals(0, kit.openRouter.calls.size)
    assertTrue(kit.mistral.calls.isNotEmpty())
  }

  @Test fun p13GeminiBilledFreeOnlyNeverCalled() {
    kit.settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
    kit.gemini.billing = AiKeyBilling.Billing
    kit.services = listOf(kit.gemini, kit.groq)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    kit.assertDone(id)
    assertEquals(0, kit.gemini.calls.size)
    assertTrue(kit.groq.calls.isNotEmpty())
  }

  @Test fun p13GroqUndeclaredAsksBeforeSpending() {
    kit.groq.billing = AiKeyBilling.Unknown
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    assertEquals("key_billing", kit.status(id).str("reason"))
    assertEquals(0, kit.groq.calls.size)
    // «No»: la chiave non ha la fatturazione, il lavoro riparte.
    kit.groq.billing = AiKeyBilling.Free
    kit.keyStates.recordBilling(kit.groq.id, "impronta-di-prova-groq", AiKeyBilling.Free)
    kit.tx.billingChanged(NOTES, id)
    kit.drive()
    kit.assertDone(id)
    val revision = kit.keyStates.observe(kit.groq.id, "impronta-di-prova-groq", AiKeyBilling.Free).revision
    assertEquals(revision + 1, kit.keyStates.observe(kit.groq.id, "un-altra-impronta-di-prova", AiKeyBilling.Unknown).revision)
  }

  @Test fun p13DontKnowIsPaidAndFreeOnlyMoves() {
    kit.settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))
    kit.groq.billing = AiKeyBilling.Unknown
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    assertEquals("key_billing", kit.status(id).str("reason"))
    // «Non lo so»: la chiave conta a pagamento; con «Solo gratuiti» il lavoro passa a Gemini gratuito (H5).
    kit.groq.billing = AiKeyBilling.BillingAssumed
    kit.services = listOf(kit.groq, kit.gemini)
    kit.tx.billingChanged(NOTES, id)
    kit.drive()
    kit.assertDone(id)
    assertEquals(0, kit.groq.calls.size)
    assertTrue(kit.gemini.calls.isNotEmpty())
    val again = AiAssistDictation.newOpId()
    kit.transcribe(again)
    kit.drive()
    kit.assertDone(again)
    assertEquals(0, kit.groq.calls.size)
    // Senza «Solo gratuiti» la stessa chiave chiede la conferma del prezzo prima di spendere.
    kit.settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false))
    kit.services = listOf(kit.groq)
    val paid = AiAssistDictation.newOpId()
    assertEquals("price_confirm", kit.transcribe(paid).str("reason"))
    kit.drive(3)
    assertEquals(0, kit.groq.calls.size)
  }

  @Test fun noticeRecoversAndEndsWithPause() {
    paidUnknown()
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    assertEquals(0, notices())
    allowNotices()
    kit.events.reconcile()
    val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
    val n = manager.allNotifications.single()
    assertEquals(0, n.flags and android.app.Notification.FLAG_AUTO_CANCEL)
    val open = shadowOf(n.contentIntent).savedIntent
    assertNotNull(open.component)
    assertEquals(kit.events.confirmUri(NOTES, id), open.dataString)
    kit.events.reconcile()
    assertEquals(1, kit.publications)
    kit.cancel(id)
    assertEquals(0, notices())
  }

  @Test fun ledgerReopensDismissedDecision() = runBlocking {
    allowNotices()
    kit.observed(kit.mistral, 600)
    paidUnknown()
    kit.mistral.handler = { _, _ -> throw AiError.Network("rete di prova") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    kit.drive()
    assertEquals(1, notices())
    app.getSystemService(NotificationManager::class.java)!!.cancelAll()
    kit.restart()
    kit.events.reconcile()
    assertEquals(0, notices())
    val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
    val entry = settings.read().single { it.pkg == NOTES }.folders.single().jobs.single()
    val address = requireNotNull(entry.choice)
    val choices = TranscribeChoices({ kit.parts }, { "Pampa Notes" })
    val sheet = requireNotNull(choices.sheet(address))
    assertEquals("uncertain_spend", sheet.reason)
    assertTrue(choices.answer(sheet, "skip"))
    assertNull(choices.sheet(address))
  }

  @Test fun ledgerRespectsWhereToAnswer() = runBlocking {
    val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
    paidUnknown()
    val first = AiAssistDictation.newOpId()
    kit.transcribe(first, extra = SEGMENTS, choices = "app")
    val price = settings.read().single().folders.single().jobs.single()
    assertEquals("price_confirm", price.reason)
    assertNotNull(price.choice)
    kit.cancel(first)
    kit.observed(kit.mistral, 600)
    kit.mistral.handler = { _, _ -> throw AiError.Network("rete di prova") }
    kit.transcribe(extra = SEGMENTS, choices = "app")
    kit.drive()
    val jobs = settings.read().single { it.pkg == NOTES }.folders.single().jobs
    assertNull(jobs.single { it.reason == "uncertain_spend" }.choice)
  }

  @Test fun paidFailureWarnsOfDoubleCharge() = runBlocking {
    allowNotices()
    paidUnknown()
    kit.observed(kit.mistral, 600)
    kit.mistral.handler = { _, _ -> throw AiError.Network("rete di prova") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    kit.drive()
    val address = requireNotNull(ChoiceAddress.of(kit.jobs.get(NOTES, id)!!))
    val sheet = TranscribeChoices({ kit.parts }, { "Pampa Notes" }).sheet(address)!!
    assertTrue(sheet.message.contains("pagare due volte"))
    val notice = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
    assertEquals(sheet.message, notice.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
  }

  @Test fun freeFailureDoesNotWarnOfDoubleCharge() = runBlocking {
    allowNotices()
    kit.groq.handler = { _, _ -> throw AiError.Server(503, "occupato") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val address = requireNotNull(ChoiceAddress.of(kit.jobs.get(NOTES, id)!!))
    val sheet = TranscribeChoices({ kit.parts }, { "Pampa Notes" }).sheet(address)!!
    assertTrue(sheet.message.contains("gratuito"))
    val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
    val entry = settings.read().single().folders.single().jobs.single()
    assertTrue(entry.freePiece)
    assertFalse(entry.spend.unknown)
    val notice = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
    assertFalse(notice.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().contains("addebit"))
  }

  @Test fun higherAppCapDoesNotRepeatFolderAlert() = runBlocking {
    allowNotices()
    paidUnknown()
    kit.observed(kit.mistral, 600)
    val settings = TranscriptionSettings({ kit.db }, { kit.parts }, { "Pampa Notes" })
    settings.setCap(NOTES, null, 20_000)
    settings.setCap(NOTES, "corso", 10)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS, budget = """"key":"corso","currency":"USD"""")
    kit.drive()
    assertEquals("budget", kit.jobs.get(NOTES, id)?.reason)
    assertEquals(1, kit.publications)
    kit.scheduled.clear()
    settings.setCap(NOTES, "altra", 1)
    settings.setCap(NOTES, "altra", 2)
    assertTrue(kit.scheduled.isEmpty())
    settings.setCap(NOTES, null, 30_000)
    kit.drive()
    assertEquals(1, kit.publications)
    assertTrue(kit.mistral.calls.isEmpty())
    settings.setCap(NOTES, "corso", 25_000)
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun dismissedChoiceStaysDismissed() {
    allowNotices()
    paidUnknown()
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    assertEquals(1, kit.publications)
    app.getSystemService(NotificationManager::class.java)!!.cancelAll()
    kit.restart()
    repeat(2) { kit.events.reconcile() }
    assertEquals(1, kit.publications)
    assertEquals(0, notices())
    kit.cancel(id)
    kit.transcribe(extra = SEGMENTS)
    assertEquals(2, kit.publications)
  }

  @Test fun screenReserveSurvivesProcessDeath() {
    allowNotices()
    paidUnknown()
    kit.screenOn = true
    kit.transcribe(extra = SEGMENTS, choices = "app")
    advance(15)
    repeat(3) {
      kit.elapsed.addAndGet(15 * 60_000L)
      kit.now.addAndGet(15 * 60_000L)
      assertEquals(0, kit.publications)
      kit.restart()
      kit.tx.sweep()
    }
    assertEquals(1, kit.publications)
    kit.restart()
    assertEquals(1, kit.publications)
  }

  @Test fun p14OneNoticeAfterHourOfScreen() {
    allowNotices()
    paidUnknown()
    // ui.choices = app col campanello: Notes ha un'ora di schermo acceso; poi una sola notifica di PampAI.
    val unread = AiAssistDictation.newOpId()
    kit.transcribe(unread, extra = SEGMENTS, choices = "app")
    assertEquals(0, notices())
    kit.screenOn = true
    kit.screen.millis()
    advance(30)
    kit.screenOn = false
    kit.screen.millis()
    advance(90)
    kit.screenOn = true
    kit.screen.millis()
    advance(29)
    assertEquals(0, kit.publications)
    advance(1)
    assertEquals(1, notices())
    advance(1)
    kit.events.reconcile()
    assertEquals(1, kit.publications)
    assertEquals(1, notices())
    // ui.choices = pampai: la notifica subito, una sola.
    val pampai = AiAssistDictation.newOpId()
    kit.transcribe(pampai, extra = SEGMENTS)
    assertEquals(2, notices())
    anHourOfScreen()
    assertEquals(2, notices())
    // ui.choices = app senza campanello: come pampai.
    val quiet = AiAssistDictation.newOpId()
    kit.transcribe(quiet, extra = SEGMENTS, choices = "app", bell = false)
    assertEquals(3, notices())
  }

  @Test fun p16WordsQuotaLetsNextJobRun() {
    kit.services = listOf(kit.groq, kit.gemini)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val first = AiAssistDictation.newOpId()
    kit.transcribe(first)
    kit.drive(4)
    assertEquals("words_quota", kit.status(first).str("reason"))
    kit.groq.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language) }
    val second = AiAssistDictation.newOpId()
    kit.transcribe(second)
    kit.drive(3)
    assertTrue(kit.status(second).long("chunksDone")!! > 0)
    kit.tx.choose(NOTES, first, "other_service", kit.status(first).str("decisionId"))
    val before = kit.status(first).long("chunksDone")!!
    kit.step()
    assertTrue(kit.status(first).long("chunksDone")!! > before)
  }

  @Test fun p17ExpiryCountsFromLastProgress() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(2)
    kit.groq.handler = { _, _ -> throw AiError.Network("rete caduta") }
    kit.online = false
    kit.now.addAndGet(6 * 86_400_000L)
    kit.online = true
    kit.groq.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language) }
    kit.step()
    kit.online = false
    kit.now.addAndGet(2 * 86_400_000L)
    kit.tx.sweep()
    val living = kit.jobs.get(NOTES, id)!!
    assertFalse(living.finished)
    assertEquals(T0 + 13 * 86_400_000L, living.expiresAt)
    kit.now.set(living.expiresAt)
    kit.tx.sweep()
    val expired = kit.status(id, partial = true)
    assertEquals("failed", expired.str("state"))
    assertEquals("expired", expired.str("reason"))
    val result = kit.result(expired)
    assertFalse(result.complete)
    assertEquals(listOf("done", "done", "missing"), result.chunks.map { it.status })
    assertTrue(result.chunks.first().text!!.contains("parola1"))
  }

  @Test fun p18EstimateAndBudgetMatchReceipt() {
    kit.observed(kit.mistral, 600)
    paidUnknown()
    // Il servizio finto fattura la tariffa osservata: 10 + 10 + 5 minuti a 600 micro al minuto.
    kit.mistral.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language, costUsd = if (n == 3) 0.003 else 0.006) }
    val estimate = kit.estimate(25 * 60_000L)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = SEGMENTS)
    kit.drive()
    val done = kit.status(id)
    assertEquals("done", done.str("state"))
    val spent = done.long("spentMicros")!!
    assertTrue("spesa $spent, stima $estimate", spent in estimate.long("minMicros")!!..estimate.long("maxMicros")!!)
    assertEquals(15_000L, spent)
    assertEquals(spent, kit.budget().long("spentMicros"))
  }

  @Test fun p19LanguageSourceServiceOrRequested() {
    kit.groq.handler = { n, _ -> FakeStt.words("parola$n prova$n", null, detected = "it") }
    val auto = AiAssistDictation.newOpId()
    kit.transcribe(auto, language = "auto")
    kit.drive()
    assertEquals("service", kit.result(kit.status(auto)).languageSource)
    val asked = AiAssistDictation.newOpId()
    kit.transcribe(asked)
    kit.drive()
    val result = kit.result(kit.status(asked))
    assertEquals("requested", result.languageSource)
    assertEquals("it", result.language)
    assertNull(kit.status(asked).str("reason"))
  }
}
