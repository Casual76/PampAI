package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.net.AiError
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
  private val kit = TranscribeKit(app)

  @After fun close() = kit.close()

  private fun jobDir(id: String) = File(File(kit.root, "transcribe"), PampaiTranscribeTemps.key(NOTES, id))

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
    audio.second.writeBytes(ByteArray(audio.second.length().toInt()) { 9 })
    val fingerprint = PampaiTranscribeTemps.fingerprint(java.io.RandomAccessFile(audio.second, "r").channel)
    assertEquals(64, fingerprint.length)
    kit.resume(id, ""","uri":"${audio.first}"""")
    kit.drive()
    val status = kit.status(id)
    assertTrue(status.str("state") == "done" || status.str("reason") == "audio_changed")
    assertEquals(0L, kit.jobs.budget(NOTES, null).spentMicros)
  }

  @Test fun processKilledBetweenPiecesNoRepay() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.step()
    kit.step()
    assertEquals(1L, kit.status(id).long("chunksDone"))
    kit.restart()
    kit.drive()
    kit.assertDone(id)
    assertEquals(3, kit.groq.calls.size)
  }

  @Test fun processKilledDuringPreparationResumes() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.restart()
    kit.drive()
    kit.assertDone(id)
    assertEquals(3, kit.codec.encodes)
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

  @Test fun pieceRefusedByServiceErrorIsNotRetriedBlind() {
    kit.groq.handler = { _, _ -> throw AiError.Server(500, "errore del servizio finto") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(6)
    val status = kit.status(id)
    assertTrue(status.str("state") != "done")
    assertEquals(0L, kit.jobs.budget(NOTES, null).spentMicros)
  }
}
