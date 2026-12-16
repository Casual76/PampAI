package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAdmission
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedSegment
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedWord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAudio
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeBudget
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribePart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeService
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionReceipt
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.TranscribeCapEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Gli adattatori di Room della trascrizione lunga: il codice del lavoro (andata e ritorno), la prenotazione
 * atomica coi tetti e la spesa incerta, il saldo dei tentativi nel registro delle spese, la tariffa osservata, lo stato
 * delle chiavi, la lettura chiusa prima dei dati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeAdaptersTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).allowMainThreadQueries().build()
  private var now = T0
  private val jobs = PampaiTranscribeJobs({ db }, clock = { now })
  private val paid = AiAssistTranscribeService("mistral", "modello-di-prova", "segment", "paid", auto = true, microsPerMinute = 600)
  private val free = AiAssistTranscribeService("groq", "whisper-di-prova", "word", "free", auto = true, billing = AiKeyBilling.Free)

  @After fun close() = db.close()

  private fun job(id: String = AiAssistDictation.newOpId(), folder: String? = null): AiAssistTranscribeJob {
    val request = AiAssistTranscribeRequest(id, "audio/mp4", budget = AiAssistTranscribeBudget(key = folder))
    val audio = AiAssistTranscribeAudio("content://$NOTES.ai.attach/j/${AiAssistDictation.newOpId()}", 4_096, "a".repeat(64))
    return AiAssistTranscribeJob(NOTES, id, T0, request = request, audio = audio, receipt = AiAssistTranscriptionReceipt("USD"),
      state = "queued", audioReleased = true, parts = listOf(AiAssistTranscribePart(0, 600_000, 100, "p0.m4a")))
      .also { jobs.put(it) }
  }

  private fun attempt(j: AiAssistTranscribeJob, service: AiAssistTranscribeService, micros: Long, index: Int = 0) =
    AiAssistTranscribeAttempt(AiAssistDictation.newOpId(), j.packageName, j.jobId, index,
      AiAssistTranscribePart(index * 600_000L, (index + 1) * 600_000L, 100, "p$index.m4a"), service, micros, j.request!!)

  @Test fun codecRoundTripKeepsWholeJob() {
    val base = job(folder = "cartella-prova")
    val withParts = base.copy(
      parts = listOf(AiAssistTranscribePart(0, 600_000, 100, "p0.m4a", "b".repeat(64)), AiAssistTranscribePart(600_000, 900_000, 50, "p1.m4a", "c".repeat(64), split = true)),
    )
    val a = attempt(withParts, paid, 6_000).copy(dispatched = true)
    val job = withParts.copy(attempt = a, reason = "uncertain_spend", state = "paused")
    val back = TranscribeJobCodec.decode(TranscribeJobCodec.encode(job))
    assertEquals(job, back)
    assertFalse(TranscribeJobCodec.encode(job).contains("parola"))
  }

  @Test fun codecKeepsSegmentsAndWords() {
    val job = job()
    val segment = AiAssistTimedSegment(0, 1_000, "parola prova", listOf(AiAssistTimedWord("parola", 0, 400, 0.9)), chunk = 0)
    val encoded = TranscribeJobCodec.encode(job.copy(segments = listOf(segment)))
    assertEquals(listOf(segment), TranscribeJobCodec.decode(encoded).segments)
  }

  @Test fun reserveRefusedOverAppCap() {
    db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, "", 5_000, "USD", T0))
    val j = job()
    assertTrue(jobs.reserve(j.copy(attempt = attempt(j, paid, 6_000))) is AiAssistAdmission.Refused)
    assertEquals(j, jobs.get(NOTES, j.jobId))
    assertTrue(db.transcribeSpend().all().isEmpty())
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(j.copy(attempt = attempt(j, paid, 4_000))))
    assertEquals(1, db.transcribeSpend().all().size)
  }

  @Test fun reserveRefusedOverFolderCap() {
    db.transcribeCaps().upsert(TranscribeCapEntity(NOTES, "cartella-prova", 5_000, "USD", T0))
    val first = job(folder = "cartella-prova")
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(first.copy(attempt = attempt(first, paid, 4_000))))
    val second = job(folder = "cartella-prova")
    val refused = jobs.reserve(second.copy(attempt = attempt(second, paid, 2_000)))
    assertEquals("budget", (refused as AiAssistAdmission.Refused).reason)
    val elsewhere = job(folder = "altra-cartella")
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(elsewhere.copy(attempt = attempt(elsewhere, paid, 2_000))))
  }

  @Test fun uncertainSpendBlocksOnlyPaidReserve() {
    val stuck = job()
    jobs.put(stuck.copy(state = "paused", reason = "uncertain_spend"), null)
    val other = job()
    val refused = jobs.reserve(other.copy(attempt = attempt(other, paid, 1_000)))
    assertEquals("charge_unresolved", (refused as AiAssistAdmission.Refused).reason)
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(other.copy(attempt = attempt(other, free, 0))))
  }

  @Test fun settlementWritesChargedOrUncertain() {
    val j = job()
    val first = attempt(j, paid, 6_000)
    jobs.reserve(j.copy(attempt = first))
    jobs.put(j.copy(attempt = first.copy(dispatched = true)), null)
    assertEquals(PampaiTranscribeJobs.DISPATCHED, db.transcribeSpend().get(first.attemptId)!!.outcome)
    val charged = j.copy(attempt = null, receipt = j.receipt.copy(spentMicros = 5_500))
    jobs.put(charged, PampaiTranscribeJobs.SETTLED_RESPONSE)
    assertEquals(5_500L, db.transcribeSpend().get(first.attemptId)!!.chargedMicros)
    val second = attempt(j, paid, 6_000)
    jobs.reserve(charged.copy(attempt = second))
    jobs.put(charged.copy(attempt = second.copy(dispatched = true)), null)
    jobs.put(charged.copy(attempt = null), PampaiTranscribeJobs.SETTLED_MAYBE)
    assertEquals(PampaiTranscribeJobs.UNCERTAIN, db.transcribeSpend().get(second.attemptId)!!.outcome)
    assertEquals(11_500L, jobs.budget(NOTES, null).spentMicros)
    val third = attempt(j, paid, 6_000)
    jobs.reserve(charged.copy(attempt = third))
    jobs.put(charged.copy(attempt = null), PampaiTranscribeJobs.SETTLED_NOT_DISPATCHED)
    assertEquals(0L, db.transcribeSpend().get(third.attemptId)!!.chargedMicros)
    assertEquals(11_500L, jobs.budget(NOTES, null).spentMicros)
  }

  @Test fun freeInterruptedRemovalCostsZero() {
    val j = job()
    val a = attempt(j, free, 0)
    jobs.reserve(j.copy(attempt = a))
    jobs.put(j.copy(attempt = a.copy(dispatched = true)), null)
    jobs.remove(NOTES, j.jobId)
    val row = db.transcribeSpend().get(a.attemptId)!!
    assertEquals("uncertain", row.outcome)
    assertEquals(0L, row.chargedMicros)
  }

  @Test fun removeClosesOpenAttempt() {
    val j = job()
    val reserved = attempt(j, paid, 6_000)
    jobs.reserve(j.copy(attempt = reserved))
    jobs.remove(NOTES, j.jobId)
    assertNull(jobs.get(NOTES, j.jobId))
    assertEquals(PampaiTranscribeJobs.NOT_DISPATCHED, db.transcribeSpend().get(reserved.attemptId)!!.outcome)
  }

  @Test fun readsFailClosedBeforeDataReady() {
    val closed = PampaiTranscribeJobs({ db }, usable = { false })
    assertThrows(IllegalStateException::class.java) { closed.all() }
    assertThrows(IllegalStateException::class.java) { PampaiResultIndex({ db }, usable = { false }).all() }
  }

  @Test fun observedPriceFromChargedPiecesOnly() {
    assertNull(TranscribeWiring.observedPrice(db, "mistral", "modello-di-prova"))
    val j = job()
    val a = attempt(j, paid, 6_000)
    jobs.reserve(j.copy(attempt = a))
    jobs.put(j.copy(attempt = a.copy(dispatched = true)), null)
    jobs.attest(a.attemptId, 3_000, true)
    jobs.put(j.copy(attempt = null, receipt = j.receipt.copy(spentMicros = 3_000)), PampaiTranscribeJobs.SETTLED_RESPONSE)
    assertEquals(300L, TranscribeWiring.observedPrice(db, "mistral", "modello-di-prova"))
  }

  @Test fun newKeyBumpsRevisionKeepsBilling() {
    val states = PampaiKeyStates({ db }, clock = { now })
    val first = states.observe(ProviderId.GROQ, "impronta-di-prova-uno", AiKeyBilling.Free)
    assertEquals(first, states.observe(ProviderId.GROQ, "impronta-di-prova-uno", AiKeyBilling.Free))
    val second = states.observe(ProviderId.GROQ, "impronta-di-prova-due", AiKeyBilling.Unknown)
    assertEquals(first.revision + 1, second.revision)
    assertEquals(AiKeyBilling.Unknown, second.billing)
    val gemini = states.observe(ProviderId.GEMINI, "impronta-di-prova-uno", AiKeyBilling.Free)
    assertEquals(1L, gemini.revision)
    assertEquals(second.revision, db.aiKeyStates().get(ProviderId.GROQ.id)!!.keyRevision)
    assertFalse(db.aiKeyStates().all().any { it.keyPrint.contains("impronta") })
  }

  @Test fun oldDeadlineWinsAtCommit() {
    val base = job().copy(expiresAt = T0 + 1)
    jobs.put(base)
    val a = attempt(base, paid, 600)
    jobs.reserve(base.copy(attempt = a))
    jobs.put(base.copy(attempt = a.copy(dispatched = true)))
    now++
    jobs.put(base.copy(expiresAt = now + 60_000, receipt = base.receipt.copy(spentMicros = 600)), "RESPONSE_RECEIVED")
    assertEquals(now, jobs.get(NOTES, base.jobId)!!.expiresAt)
    assertEquals(600L, jobs.budget(NOTES, null).spentMicros)
    assertTrue(jobs.reserve(base.copy(attempt = attempt(base, paid, 100))) is AiAssistAdmission.Refused)
  }

  @Test fun wrongGenerationCannotReserve() {
    val source = job()
    val a = attempt(source, paid, 600)
    assertTrue(jobs.reserve(source.copy(createdAt = T0 + 1, attempt = a)) is AiAssistAdmission.Refused)
    assertTrue(jobs.reserve(source.copy(attempt = a.copy(index = 1))) is AiAssistAdmission.Refused)
    jobs.remove(NOTES, source.jobId)
    assertTrue(jobs.reserve(source.copy(attempt = a)) is AiAssistAdmission.Refused)
    assertTrue(db.transcribeSpend().all().isEmpty())
  }

  @Test fun cannotReopenSettledAttempt() {
    val j = job()
    val reserved = j.copy(attempt = attempt(j, paid, 100))
    jobs.put(j)
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(reserved))
    assertEquals(AiAssistAdmission.Committed, jobs.reserve(reserved))
    jobs.put(j, "NOT_DISPATCHED")
    assertTrue(jobs.reserve(reserved) is AiAssistAdmission.Refused)
    assertEquals("not_dispatched", db.transcribeSpend().all().single().outcome)
  }

  @Test fun progressHeaderKeepsTimesWithoutText() {
    val chunk = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk(
      0, 0, 600_000L, "done", "groq", "finto", "word", "testo inventato".repeat(25_000))
    val j = job().copy(chunks = listOf(chunk, chunk.copy(index = 1, startMillis = 600_000, endMillis = 900_000,
      status = "skipped", text = null)))
    jobs.put(j)
    val body = db.transcribeJobs().get(NOTES, j.jobId)!!.body
    assertFalse(body.contains("inventato"))
    val small = TranscribeJobCodec.decode(body)
    assertEquals(1, small.chunks.count { it.status == "done" })
    assertEquals(900_000L, small.chunks.last().endMillis)
    assertEquals(j.chunks, jobs.get(NOTES, j.jobId)!!.chunks)
  }

  @Test fun oldAndNewPiecesCanCoexist() {
    val j = job()
    val old = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk(
      0, 0, 600_000L, "done", "groq", "finto", "word", "prima")
    val segment = AiAssistTimedSegment(0, 1_000, "prima", listOf(AiAssistTimedWord("prima", 0, 400)), chunk = 0)
    val dao = db.transcribeJobs()
    dao.upsert(dao.get(NOTES, j.jobId)!!.copy(chunksDone = 1, segmentCount = 1))
    dao.append(listOf(dev.pampa.pampai.core.assistant.db.TranscribePieceEntity(
      NOTES, j.jobId, T0, 0, 0, TranscribeJobCodec.encodePiece(old, listOf(segment)))))
    val resumed = jobs.get(NOTES, j.jobId)!!
    val chunks = resumed.chunks + old.copy(index = 1, startMillis = 600_000L, endMillis = 900_000L, text = "dopo")
    jobs.put(resumed.copy(chunks = chunks))
    val reopened = PampaiTranscribeJobs({ db }).get(NOTES, j.jobId)!!
    assertEquals(listOf("prima", "dopo"), reopened.chunks.map { it.text })
    assertEquals(listOf(segment), reopened.segments)
  }

  @Test fun sixHoursFitCursorWindow() {
    val chunks = List(36) {
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk(it, it * 600_000L, (it + 1) * 600_000L,
        "done", "groq", "finto", "word", " parola".repeat(1500))
    }
    val j = job().copy(chunks = chunks, segments = List(36) { chunk ->
      val start = chunk * 600_000L
      AiAssistTimedSegment(start, start + 600_000, " parola".repeat(1500), List(1500) {
        AiAssistTimedWord(" parola", start + it * 400, start + it * 400 + 375)
      }, chunk = chunk)
    })
    jobs.put(j)
    val other = job()
    jobs.put(other)
    assertTrue(db.transcribeJobs().get(NOTES, j.jobId)!!.body.toByteArray().size < 2 * 1024 * 1024)
    assertEquals(j.segments, jobs.get(NOTES, j.jobId)!!.segments)
    assertEquals(chunks, jobs.get(NOTES, j.jobId)!!.chunks)
    assertTrue(db.transcribeJobs().pieces(NOTES, j.jobId, T0).all { it.payload.size <= 128 * 1024 })
    assertEquals(2, jobs.all().size)
    jobs.remove(NOTES, j.jobId)
    assertEquals(other, jobs.all().single())
  }
}
