package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAudio
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionReceipt
import dev.pampa.pampai.core.assistant.assist.transcribe.AndroidTranscribeCodec.CodecDeadline
import dev.pampa.pampai.core.assistant.assist.transcribe.AndroidTranscribeCodec.Output
import java.io.File
import java.io.IOException
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.5a · Il preparatore della trascrizione lunga (Allegato B § 4 e § 10, «Taglio e cucitura»): tagli nei silenzi
 * entro ±30 s, nessun pezzo sotto i 60 s salvo l'ultimo, niente sovrapposizioni, checkpoint cumulativo, divisione in due
 * una volta sola, cartelle orfane, impronta come quella dell'engine. Codec finto, audio inventato.
 */
class TranscribeTempsTest {
  private val root: File = Files.createTempDirectory("preparatore").toFile()
  private val audio = File(root, "audio-inventato.m4a").apply { writeBytes(ByteArray(3 * 1_048_576 + 17) { (it % 251).toByte() }) }
  private val codec = FakeTranscribeCodec(25 * 60_000L)
  private var clock = 0L
  private var tick = 0L

  @After fun clear() { root.deleteRecursively() }

  private fun temps(budget: Long = 60_000) = PampaiTranscribeTemps(
    root = File(root, "transcribe"),
    codec = codec,
    open = { FileInputStream(audio).let { s -> TranscribeAudioSource(s.fd, audio.length()) { s.close() } } },
    space = { Long.MAX_VALUE },
    io = Dispatchers.Unconfined,
    budgetMillis = budget,
    monotonic = { clock += tick; clock },
  )

  private fun job(fingerprint: String? = null, id: String = AiAssistDictation.newOpId()) = AiAssistTranscribeJob(
    NOTES, id, T0,
    request = AiAssistTranscribeRequest(id, "audio/mp4"),
    audio = AiAssistTranscribeAudio("content://$NOTES.ai.attach/j/${AiAssistDictation.newOpId()}", audio.length(), fingerprint),
    receipt = AiAssistTranscriptionReceipt("USD"),
  )

  @Test fun aacEndImmediateDeferredOrAbsent() {
    for (waits in listOf(0, 3)) {
      var reads = 0
      val guard = CodecDeadline({}, { reads * 10L })
      guard.finish { if (reads++ < waits) Output.WAIT else Output.END }
      guard.finish { error("seconda fine") }
      assertEquals(waits + 1, reads)
    }
    var now = 0L
    val timeout = CodecDeadline({}, { now })
    assertThrows(IOException::class.java) { timeout.finish { now += 100; Output.WAIT } }
    assertEquals(5_000L, now)
    val cancel = CodecDeadline({ throw kotlinx.coroutines.CancellationException() })
    assertThrows(kotlinx.coroutines.CancellationException::class.java) { cancel.finish { Output.END } }
  }

  @Test fun slowSeekIsNotACodecStall() {
    var now = 0L
    val guard = CodecDeadline({}, { now })
    now = 6_000 // apertura e seek, prima della prima richiesta al decoder
    guard.checkTime()
    now += 5_000
    assertThrows(IOException::class.java) { guard.checkTime() }
    now = 110_000
    guard.progress()
    assertThrows(IOException::class.java) { guard.checkTime() }
  }

  @Test fun largePcmBufferKeepsSampleCount() {
    val sampler = AndroidTranscribeCodec.Resampler()
    sampler.configure(48_000, 1, false)
    val frames = 144_000
    val pcm = ByteBuffer.allocate(frames * 2)
    repeat(frames) { pcm.putShort(1234) }
    pcm.rewind()
    val samples = sampler.process(pcm, 0, 0)
    assertEquals(48_001, samples.size)
    assertEquals(1234, samples.last().toInt())
  }

  @Test fun noSyntheticTailOrDeclaredDuration() {
    codec.durationMillis = 60_000
    codec.actualEnd = 59_800
    val prepared = runBlocking { temps().prepare(job()) }
    assertEquals(59_800L, prepared.durationMillis)
    assertEquals(1, prepared.parts.size)
    codec.actualEnd = 0
    assertThrows(AiAssistException::class.java) { runBlocking { temps().prepare(job()) } }
    codec.durationMillis = -1
    val j = job()
    assertThrows(AiAssistException::class.java) {
      runBlocking { temps().prepare(j.copy(request = j.request!!.copy(durationMillis = 60_000))) }
    }
    assertFalse(AndroidTranscribeCodec.matchesContainer("OggS".toByteArray(), "audio/mp4"))
    assertTrue(AndroidTranscribeCodec.matchesContainer("....ftyp".toByteArray(), "audio/mp4"))
    codec.compatible = false
    codec.durationMillis = 60_000
    codec.actualEnd = null
    assertThrows(AiAssistException::class.java) { runBlocking { temps().prepare(job()) } }
  }

  @Test fun cutsLandInSilencesWithinWindow() {
    codec.silences = listOf(10_000L, 580_000L, 1_210_000L)
    val prepared = runBlocking { temps().prepare(job()) }
    assertTrue(prepared.complete)
    assertEquals(listOf(580_000L, 1_210_000L, 1_500_000L), prepared.parts.map { it.endMillis })
    prepared.parts.zipWithNext().forEach { (a, b) -> assertEquals(a.endMillis, b.startMillis) }
    assertTrue(prepared.parts.dropLast(1).all { it.endMillis - it.startMillis >= 60_000 })
    assertEquals(64, prepared.parts.first().sha256.length)
  }

  @Test fun withoutSilenceCutsEveryTenMinutes() {
    val prepared = runBlocking { temps().prepare(job()) }
    assertEquals(listOf(600_000L, 1_200_000L, 1_500_000L), prepared.parts.map { it.endMillis })
    assertEquals(25 * 60_000L, prepared.durationMillis)
  }

  @Test fun checkpointResumesFromLastPiece() {
    tick = 40_000
    val temps = temps()
    val first = job()
    val partial = runBlocking { temps.prepare(first) }
    assertFalse(partial.complete)
    assertEquals(2, partial.parts.size)
    val encodes = codec.encodes
    val done = runBlocking { temps.prepare(first.copy(parts = partial.parts)) }
    assertTrue(done.complete)
    assertEquals(3, done.parts.size)
    assertEquals(encodes + 1, codec.encodes)
    assertEquals(partial.parts, done.parts.take(2))
  }

  @Test fun splitMakesTwoHalvesOnlyOnce() {
    val temps = temps()
    val j = job()
    val prepared = runBlocking { temps.prepare(j) }
    val withParts = j.copy(parts = prepared.parts)
    val halves = temps.split(withParts, prepared.parts.first())
    assertEquals(2, halves.size)
    assertEquals(0L, halves[0].startMillis)
    assertEquals(halves[0].endMillis, halves[1].startMillis)
    assertEquals(600_000L, halves[1].endMillis)
    assertTrue(halves.all { it.split })
    assertTrue(temps.split(withParts, halves[0]).isEmpty())
  }

  @Test fun orphanFoldersGoLiveOnesStay() {
    val temps = temps()
    val live = job()
    val gone = job()
    runBlocking { temps.prepare(live); temps.prepare(gone) }
    temps.cleanOrphans(listOf(live))
    val dirs = File(root, "transcribe").list()!!.toSet()
    assertEquals(setOf(PampaiTranscribeTemps.key(NOTES, live.jobId)), dirs)
    temps.delete(live, null)
    assertTrue(File(root, "transcribe").list()!!.isEmpty())
  }

  @Test fun fingerprintFollowsEngineRule() {
    val sha = MessageDigest.getInstance("SHA-256")
    val bytes = audio.readBytes()
    sha.update(bytes, 0, 1_048_576)
    sha.update(bytes, bytes.size - 1_048_576, 1_048_576)
    val expected = sha.digest(ByteBuffer.allocate(8).putLong(bytes.size.toLong()).array()).joinToString("") { "%02x".format(it) }
    assertEquals(expected, PampaiTranscribeTemps.fingerprint(RandomAccessFile(audio, "r").channel))
    assertEquals(expected, runBlocking { temps().prepare(job(expected)) }.fingerprint)
  }

  @Test fun changedAudioIsRefused() {
    val error = assertThrows(AiAssistException::class.java) { runBlocking { temps().prepare(job("a".repeat(64))) } }
    assertEquals("audio_changed", error.error.code)
    assertEquals(0, codec.encodes)
  }

  @Test fun jobFolderNameHidesAppAndJob() {
    val key = PampaiTranscribeTemps.key(NOTES, "lavoro-di-prova")
    assertEquals(32, key.length)
    assertFalse(key.contains("pampanotes") || key.contains("lavoro"))
  }
}
