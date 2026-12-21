package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAdmission
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.net.AiError
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.Usage
import kotlinx.coroutines.currentCoroutineContext
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Il lavoro durevole della trascrizione lunga sui pezzi di PampAI (brief .5a e Allegato B § 10): l'audio
 * oltre i 5 minuti, l'URI perso e concesso di nuovo, il processo fermato in ogni fase, l'annullamento, la revoca, i tempi
 * per parola nel formato che legge Notes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeDurableTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val kit = TranscribeKit(app, disk = true)

  @After fun close() = kit.close()

  private fun jobDir(id: String) = File(File(kit.root, "transcribe"), PampaiTranscribeTemps.key(NOTES, id))

  @Test fun statusSkipsWordPagesAfterRestart() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(2)
    kit.restart()
    // Le pagine dei segmenti sono illeggibili. Solo un parziale deve accorgersene.
    kit.db.openHelper.writableDatabase.execSQL("UPDATE assist_transcribe_pieces SET payload = X'FF' WHERE page >= 0")
    val status = kit.status(id)
    assertEquals(1L, status.long("chunksDone"))
    assertEquals(600_000L, status.long("coveredMillis"))
    // La seconda lettura allo stesso avanzamento riusa anche i testi semplici.
    kit.db.openHelper.writableDatabase.execSQL("UPDATE assist_transcribe_pieces SET payload = X'FF' WHERE page < 0")
    assertEquals(1L, kit.status(id).long("chunksDone"))
    val row = kit.jobs.all().single()
    assertEquals(1, row.chunks.count { it.status == "done" })
    assertEquals(600_000L, row.chunks.last().endMillis)
    assertTrue(runCatching { row.segments.first() }.isFailure)
  }

  @Test fun revokeWithoutPartsStillSavesDenial() {
    val revoke = AssistRevocationCoordinator({ kit.host }, mockk(relaxed = true), mockk(relaxed = true), {},
      transcription = { null })
    runBlocking { revoke.changeAppConsent(NOTES, AiAssistConsentState.Denied) }
    assertEquals(AiAssistConsentState.Denied, kit.host.consents.appConsent(NOTES))
  }

  @Test fun schedulerFailureKeepsAcceptedJob() {
    kit.schedulerAvailable = false
    val id = AiAssistDictation.newOpId()
    assertEquals("preparing", kit.transcribe(id).str("state"))
    assertTrue(kit.scheduled.isEmpty())
    kit.schedulerAvailable = true
    kit.restart()
    kit.drive()
    kit.assertDone(id)
    assertEquals(3, kit.groq.calls.size)
  }

  @Test fun longAudioBecomesThreeContiguousPieces() {
    kit.codec.silences = listOf(590_000L, 1_195_000L)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val done = kit.status(id)
    assertEquals("done", done.str("state"))
    assertEquals(3L, done.long("chunksTotal"))
    val result = kit.result(done)
    assertTrue(result.complete)
    assertEquals(listOf(0L, 590_000L, 1_195_000L), result.chunks.map { it.startMillis })
    assertEquals(25 * 60_000L, result.chunks.last().endMillis)
    result.chunks.zipWithNext().forEach { (a, b) -> assertEquals(a.endMillis, b.startMillis) }
    assertEquals(3, kit.groq.calls.size)
    assertTrue("audio_released", done.str("audioReleased") == "true")
    // Niente in «Dalle app»: la trascrizione non e' una domanda.
    assertEquals(0, runBlocking { kit.db.assistHistory().count() })
  }

  @Test fun uriLostThenGrantedResumesFromCut() {
    val audio = kit.audio()
    val id = AiAssistDictation.newOpId()
    kit.lost = true
    kit.transcribe(id, uriAndFile = audio)
    kit.drive(3)
    assertEquals("uri_lost", kit.status(id).str("reason"))
    assertEquals(0, kit.groq.calls.size)
    kit.lost = false
    kit.resume(id, ""","uri":"${audio.first}"""")
    kit.drive()
    kit.assertDone(id)
    assertEquals(3, kit.codec.encodes)
    assertEquals(3, kit.groq.calls.size)
  }

  @Test fun changedFileOnRenewalFailsWithoutSpend() {
    val audio = kit.audio()
    val id = AiAssistDictation.newOpId()
    kit.lost = true
    kit.transcribe(id, uriAndFile = audio)
    kit.drive(2)
    kit.lost = false
    audio.second.writeBytes(ByteArray(audio.second.length().toInt() + 10) { 9 })
    kit.resume(id, ""","uri":"${audio.first}"""")
    kit.drive()
    val status = kit.status(id)
    assertEquals("failed", status.str("state"))
    assertEquals("audio_changed", status.str("reason"))
    assertEquals(0, kit.groq.calls.size)
    assertEquals(0L, kit.jobs.budget(NOTES, null).spentMicros)
  }

  @Test fun processKilledBetweenPiecesNoRepay() {
    kit.services = listOf(kit.mistral)
    kit.observed(kit.mistral, 600)
    kit.mistral.handler = { n, o -> FakeStt.words("pezzo$n", o.language, 0.006) }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment"""")
    kit.step()
    kit.step()
    assertEquals(1L, kit.status(id).long("chunksDone"))
    kit.restart()
    kit.drive()
    kit.assertDone(id)
    assertEquals(listOf("p0.m4a", "p1.m4a", "p2.m4a"), kit.mistral.files)
    assertEquals(18_000L, kit.jobs.budget(NOTES, null).spentMicros)
  }

  @Test fun processKilledDuringPreparationResumes() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.checkpoint = true
    kit.step()
    assertEquals(1, kit.jobs.get(NOTES, id)!!.parts.size)
    kit.restart()
    kit.drive()
    kit.assertDone(id)
    assertEquals(3, kit.codec.encodes)
  }

  @Test fun onlyRoomBeforeAndAfterDispatch() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    for (sent in listOf(false, true)) {
      val id = AiAssistDictation.newOpId()
      kit.transcribe(id, extra = ""","timestamps":"segment"""")
      kit.step()
      val j = kit.jobs.get(NOTES, id)!!
      val service = kit.transcriber.capabilities(NOTES).services.single()
      val a = AiAssistTranscribeAttempt(AiAssistDictation.newOpId(), NOTES, id, 0, j.parts.first(), service, 6000, j.request!!)
      val pending = j.copy(state = "transcribing", attempt = a, receipt = j.receipt.copy(reservedMicros = 6000))
      assertEquals(AiAssistAdmission.Committed, kit.jobs.reserve(pending))
      if (sent) kit.jobs.put(pending.copy(attempt = a.copy(dispatched = true)))
      val old = kit.db
      val calls = kit.mistral.calls.size
      kit.restart()
      assertFalse(old.isOpen)
      kit.drive()
      if (sent) {
        assertEquals("uncertain_spend", kit.jobs.get(NOTES, id)!!.reason)
        assertEquals("uncertain", kit.db.transcribeSpend().get(a.attemptId)!!.outcome)
        assertEquals(calls, kit.mistral.calls.size)
      } else {
        kit.assertDone(id)
        assertEquals("not_dispatched", kit.db.transcribeSpend().get(a.attemptId)!!.outcome)
        assertEquals(3, kit.mistral.calls.size)
      }
    }
  }

  /** F12.pampai.27a · Il pezzo pagato resta al processo finche' Room non lo salva: si ripete la scrittura, mai l'invio. */
  @Test fun paidPieceSurvivesUnwrittenSave() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    kit.mistral.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language, costUsd = 0.006) }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment"""")
    kit.step()
    kit.db.openHelper.writableDatabase.execSQL(
      "CREATE TRIGGER guasto BEFORE INSERT ON assist_transcribe_pieces BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
    repeat(3) { runCatching { kit.step() } }
    assertEquals(1, kit.mistral.calls.size)
    kit.db.openHelper.writableDatabase.execSQL("DROP TRIGGER guasto")
    kit.drive()
    kit.assertDone(id)
    assertEquals("tre pezzi, tre invii", 3, kit.mistral.calls.size)
    assertTrue(kit.result(kit.status(id)).text.startsWith("parola1"))
  }

  @Test fun killedAfterDispatchIsUncertainNoResend() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment"""")
    kit.step()
    val sent = CountDownLatch(1)
    kit.mistral.handler = { _, _ -> sent.countDown(); awaitCancellation() }
    runBlocking { withTimeoutOrNull(2_000) { kit.tx.step() } }
    assertTrue(sent.await(1, TimeUnit.SECONDS))
    kit.restart()
    kit.mistral.handler = { n, o -> FakeStt.words("parola$n prova$n", o.language, costUsd = 0.006) }
    kit.drive(5)
    assertEquals("uncertain_spend", kit.status(id).str("reason"))
    assertEquals(1, kit.mistral.calls.size)
    kit.tx.choose(NOTES, id, "retry", kit.status(id).str("decisionId"))
    kit.drive()
    kit.assertDone(id)
    assertEquals(4, kit.mistral.calls.size)
  }

  @Test fun cancelInAnyStateTwiceLeavesNothing() {
    val queued = AiAssistDictation.newOpId()
    kit.transcribe(queued)
    repeat(2) { kit.cancel(queued) }
    assertEquals("cancelled", kit.status(queued).str("state"))
    val running = AiAssistDictation.newOpId()
    kit.transcribe(running)
    kit.step()
    kit.step()
    repeat(2) { kit.cancel(running) }
    val status = kit.status(running)
    assertEquals("cancelled", status.str("state"))
    assertFalse(status.containsKey("result"))
    assertFalse(jobDir(running).exists() && jobDir(running).list()!!.isNotEmpty())
    kit.drive()
    assertEquals(1, kit.groq.calls.size)
  }

  @Test fun settingsRetirePartialAndKeepLateCharge() = runBlocking {
    val strict = withContext(Dispatchers.IO) { TranscribeKit(app, disk = true, strict = true) }
    try {
      val revoke = AssistRevocationCoordinator({ strict.host }, mockk(relaxed = true), mockk(relaxed = true), {},
        transcription = { strict.parts })
      val id = AiAssistDictation.newOpId()
      val sent = CompletableDeferred<Unit>()
      val reply = CompletableDeferred<Unit>()
      val ref = withContext(Dispatchers.IO) {
        strict.services = listOf(strict.mistral)
        strict.observed(strict.mistral, 600)
        strict.mistral.handler = { n, o ->
          if (n == 2) withContext(NonCancellable) {
            sent.complete(Unit)
            reply.await()
          }
          FakeStt.words("testo di prova", o.language, 0.006)
        }
        strict.transcribe(id, extra = ""","timestamps":"segment"""")
        strict.tx.step()
        strict.tx.step()
        strict.status(id, true)["result"]!!.jsonObject.str("id")!!
      }
      val step = async(Dispatchers.IO) { runCatching { strict.tx.step() } }
      withTimeout(10_000) { sent.await() }
      try {
        assertTrue(revoke.warning(NOTES)!!.contains("0,006 USD"))
        revoke.changeAppConsent(NOTES, AiAssistConsentState.Denied)
        withContext(Dispatchers.IO) {
          assertTrue(runCatching { strict.registry.open(ref, NOTES_UID) }.isFailure)
          assertTrue(strict.jobs.get(NOTES, id)!!.released)
          assertTrue(strict.index.all().isEmpty())
          assertFalse(File(strict.root, "transcribe/${PampaiTranscribeTemps.key(NOTES, id)}").exists())
        }
      } finally { reply.complete(Unit) }
      step.await()
      withContext(Dispatchers.IO) {
        assertEquals(12_000L, strict.jobs.budget(NOTES, null).spentMicros)
        assertEquals("consent_revoked", strict.jobs.get(NOTES, id)!!.reason)
        strict.db.modelApprovals().upsert(AssistModelApprovalEntity(NOTES, "groq", "finto", T0))
      }
      revoke.forgetApp(NOTES)
      withContext(Dispatchers.IO) { assertTrue(strict.db.modelApprovals().all().isEmpty()) }
    } finally { withContext(Dispatchers.IO) { strict.close() } }
  }

  @Test fun consentRevokedCancelsAndCleans() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.step()
    kit.host.setNeedConsent(NOTES, "transcribe", AiAssistConsentState.Denied)
    val status = kit.status(id)
    assertEquals("consent_revoked", status.str("reason"))
    kit.drive()
    assertEquals(0, kit.groq.calls.size)
    assertFalse(jobDir(id).exists() && jobDir(id).list()!!.isNotEmpty())
  }

  @Test fun rebootRegrantsSameResultWithoutSending() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val first = kit.status(id)
    val token = first["result"]!!.jsonObject.str("id")!!
    val text = kit.result(first).text
    kit.now.addAndGet(11 * 60_000L)
    kit.restart()
    assertTrue(runCatching { kit.registry.open(token, NOTES_UID) }.isFailure)
    val again = kit.status(id)
    assertEquals(token, again["result"]!!.jsonObject.str("id"))
    assertEquals(text, kit.result(again).text)
    assertTrue(runCatching { kit.registry.open(token, NOTES_UID + 1) }.isFailure)
    assertEquals(3, kit.groq.calls.size)
  }

  @Test fun sixHoursPartialFromDiskThenCancel() {
    val id = AiAssistDictation.newOpId()
    val duration = 37 * 600_000L
    kit.transcribe(id, durationMillis = duration)
    val j = kit.jobs.get(NOTES, id)!!
    val chunks = List(36) {
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk(it, it * 600_000L, (it + 1) * 600_000L,
        "done", "groq", "finto", "word", " parola".repeat(1500))
    }
    val segments = chunks.map { c ->
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedSegment(c.startMillis, c.endMillis, c.text!!,
        List(1500) { i ->
          val start = c.startMillis + i * 400L
          dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedWord(" parola", start, start + 375)
        }, chunk = c.index)
    }
    val parts = List(37) {
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribePart(it * 600_000L, (it + 1) * 600_000L, 100)
    }
    kit.jobs.put(j.copy(chunks = chunks, segments = segments, parts = parts, audioReleased = true, state = "transcribing"))
    kit.restart()
    val other = AiAssistDictation.newOpId()
    kit.transcribe(other)
    val partial = kit.result(kit.status(id, true))
    assertFalse(partial.complete)
    assertEquals(54_000, partial.segments.sumOf { it.words.size })
    assertEquals(segments.last().words.last(), partial.segments.last().words.last())
    kit.cancel(id)
    assertTrue(kit.db.transcribeJobs().pieces(NOTES, id, j.createdAt).isEmpty())
    kit.drive()
    kit.assertDone(other)
  }

  @Test fun wordTimingsInNotesResultFormat() {
    kit.codec.silences = listOf(600_000L, 1_200_000L)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    val json = kit.resultJson(kit.status(id))
    assertEquals("1", json.str("version"))
    assertEquals("word", json.str("timing"))
    val segments = json["segments"] as JsonArray
    assertEquals(3, segments.size)
    val last = segments.last().jsonObject
    assertEquals("2", last.str("chunk"))
    val words = last["words"] as JsonArray
    assertEquals(1_200_000L, words.first().jsonObject.long("startMillis"))
    assertEquals(1_201_800L, words.last().jsonObject.long("endMillis"))
    assertNotNull(words.first().jsonObject.str("text"))
    assertFalse(kit.result(kit.status(id)).toString().contains("parola"))
  }

  @Test fun noSpaceRefusedBeforeOpeningUri() {
    kit.space = 0
    val refused = kit.transcribe(AiAssistDictation.newOpId())
    assertEquals("no_space", refused.error() ?: refused.str("reason"))
    assertEquals(0L, kit.opens.get())
  }

  @Test fun workerAskedForEveryAcceptedJob() {
    kit.transcribe(AiAssistDictation.newOpId())
    assertTrue(kit.scheduled.isNotEmpty())
    assertTrue(kit.scheduled.all { it >= 0 })
  }

  @Test fun serverErrorKeepsPaidPiece() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    kit.mistral.handler = { n, o ->
      if (n == 2) throw AiError.Server(503, "occupato")
      FakeStt.words("primo pezzo", o.language, 0.006)
    }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment"""")
    kit.drive()
    kit.restart()
    kit.drive()
    assertEquals("uncertain_spend", kit.status(id).str("reason"))
    assertEquals("primo pezzo", kit.result(kit.status(id, true)).chunks.single().text)
    assertEquals(12_000L, kit.jobs.budget(NOTES, null).spentMicros)
    assertEquals(listOf("p0.m4a", "p1.m4a"), kit.mistral.files)
  }

  @Test fun billed413CannotSplitPaidAudio() {
    val stt = kit.openRouter
    kit.observed(stt, 600)
    kit.services = listOf(stt)
    stt.handler = { _, _ -> throw AiError.BadRequest(413, "troppo grande") }
    stt.settlement = { attempt ->
      currentCoroutineContext()[ProviderExecutionContext]!!.lifecycle.afterAttempt(
        ProviderSettlement(attempt, ProviderAttemptOutcome.FAILED, ProviderDispatchCertainty.RESPONSE_RECEIVED,
          Usage(0, 0, 0, costUsd = 0.000007), RateLimitInfo.EMPTY, 413, null, "BadRequest", false))
    }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment"""")
    kit.drive()
    assertEquals(1, stt.calls.size)
    assertEquals(3, kit.codec.encodes)
    assertEquals(7L, kit.jobs.budget(NOTES, null).spentMicros)
    assertEquals(600L, TranscribeWiring.observedPrice(kit.db, stt.id.id, stt.model))
  }

  @Test fun paidQuotaKeepsCostAndNeverRetries() {
    val stt = kit.openRouter
    kit.observed(stt, 600)
    kit.services = listOf(stt)
    stt.handler = { _, _ -> throw AiError.RateLimited(70.0, RateLimitInfo.EMPTY, message = "quota") }
    stt.settlement = { attempt ->
      currentCoroutineContext()[ProviderExecutionContext]!!.lifecycle.afterAttempt(
        ProviderSettlement(attempt, ProviderAttemptOutcome.FAILED, ProviderDispatchCertainty.RESPONSE_RECEIVED,
          Usage(0, 0, 0, costUsd = 0.000007), RateLimitInfo.EMPTY, 200, 70.0, "RateLimited", false, 429))
    }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = ""","timestamps":"segment","onWordsQuota":"wait"""")
    kit.drive()
    kit.restart()
    assertEquals(T0 + 70_000, kit.jobs.get(NOTES, id)!!.control.quotas.values.single().eligibleAt)
    kit.now.addAndGet(71_000)
    kit.drive()
    assertEquals(1, stt.calls.size)
    assertEquals(7L, kit.status(id).long("spentMicros"))
    assertEquals(7L, kit.jobs.budget(NOTES, null).spentMicros)
  }

  @Test fun billedKeysUseActualThenEstimatedCost() {
    kit.codec.durationMillis = 600_000L
    for (stt in listOf(kit.groq, kit.gemini)) {
      kit.services = listOf(stt)
      for (billing in listOf(AiKeyBilling.Billing, AiKeyBilling.BillingAssumed)) {
        stt.billing = billing
        stt.handler = { _, o -> FakeStt.words("prova", o.language, if (billing == AiKeyBilling.Billing) 0.006 else null) }
        val id = AiAssistDictation.newOpId()
        kit.transcribe(id, budget = """"key":"cartella-prova"""")
        kit.drive()
        val job = kit.jobs.get(NOTES, id)!!
        assertEquals("price_confirm", job.reason)
        kit.tx.confirmPrice(NOTES, id, true, job.control.decisionId)
        kit.drive()
        kit.assertDone(id)
        assertEquals(6_000L, kit.status(id).long("spentMicros"))
        val row = kit.db.transcribeSpend().forApp(NOTES).single { it.jobId == id }
        assertEquals(if (billing == AiKeyBilling.Billing) 6_000L else null, row.chargedMicros)
        assertEquals(600L, TranscribeWiring.observedPrice(kit.db, stt.id.id, stt.model))
      }
    }
    assertEquals(24_000L, kit.jobs.budget(NOTES, "cartella-prova").spentMicros)
  }

  @Test fun provenNoSendBeatsMarkerEvenOnCancel() {
    val stt = kit.groq
    stt.handler = { _, _ -> throw kotlinx.coroutines.CancellationException("prova") }
    stt.settlement = { attempt ->
      currentCoroutineContext()[ProviderExecutionContext]!!.lifecycle.afterAttempt(
        ProviderSettlement(attempt, ProviderAttemptOutcome.NOT_DISPATCHED, ProviderDispatchCertainty.NOT_DISPATCHED,
          null, RateLimitInfo.EMPTY, null, null, null, false))
    }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.step()
    kit.step()
    assertEquals("not_dispatched", kit.db.transcribeSpend().forApp(NOTES).single().outcome)
    assertEquals("not_ready", kit.jobs.get(NOTES, id)!!.reason)
  }

  @Test fun billedParseIsNotFree() {
    val stt = kit.gemini
    stt.billing = AiKeyBilling.BillingAssumed
    kit.services = listOf(stt)
    stt.handler = { _, _ -> throw AiError.Parse("risposta illeggibile") }
    val id = AiAssistDictation.newOpId()
    val decision = kit.transcribe(id).str("decisionId")
    kit.tx.confirmPrice(NOTES, id, true, decision)
    kit.drive()
    assertEquals("uncertain_spend", kit.jobs.get(NOTES, id)!!.reason)
    assertEquals("uncertain", kit.db.transcribeSpend().forApp(NOTES).single().outcome)
    assertEquals(1, stt.calls.size)
  }

  @Test fun unknownAmountCannotSeedPriceOrCap() {
    val stt = kit.groq
    stt.billing = AiKeyBilling.Billing
    kit.codec.durationMillis = 600_000L
    val id = AiAssistDictation.newOpId()
    kit.tx.confirmPrice(NOTES, id, true, kit.transcribe(id).str("decisionId"))
    kit.drive()
    val receipt = kit.jobs.get(NOTES, id)!!.receipt
    assertEquals("unknown", receipt.cost)
    assertEquals(null, kit.db.transcribeSpend().forApp(NOTES).single().chargedMicros)
    assertEquals(null, TranscribeWiring.observedPrice(kit.db, stt.id.id, stt.model))
    kit.restart()
    val capped = kit.transcribe(budget = """"maxMicros":8000,"currency":"USD"""")
    assertEquals("price_unknown_with_cap", capped.error() ?: capped.str("reason"))
    assertEquals(1, stt.calls.size)
  }

  @Test fun languageRefusalKept() {
    kit.groq.handler = { _, _ -> throw AiError.BadRequest(400, "language_unsupported") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive()
    assertEquals("language_unsupported", kit.status(id).str("reason"))
  }

  @Test fun missingPieceAfterReleaseStopsBeforeCloud() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.step()
    assertTrue(kit.jobs.get(NOTES, id)!!.audioReleased)
    kit.lost = true
    assertTrue(File(jobDir(id), "p0.m4a").delete())
    kit.restart()
    kit.step()
    assertEquals("not_ready", kit.jobs.get(NOTES, id)!!.reason)
    assertEquals(0, kit.groq.calls.size)
  }

  @Test fun corruptPieceNeverReachesProvider() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.step()
    val file = File(jobDir(id), "p0.m4a")
    file.writeBytes(ByteArray(file.length().toInt()) { 9 })
    kit.lost = true
    kit.step()
    assertEquals(0, kit.groq.calls.size)
    assertEquals(0L, kit.jobs.budget(NOTES, null).spentMicros)
  }
}
