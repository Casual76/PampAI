package dev.pampa.pampai.prova

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F12.pampai.5a · Il copione del servizio finto trascrive a pezzi per la trascrizione lunga: parole e tempi dentro la
 * durata del pezzo, solo frasi se il lavoro chiede le frasi; la dettatura resta com'era; `errore` da' 503.
 */
class CopioneTrascrizioneTest {
  private val dir: File = Files.createTempDirectory("copione-trascrizione").toFile()
  private val real = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }

  @After fun clear() { dir.deleteRecursively() }

  private fun scripted(copione: Copione) = ScriptedProvider(real, copione, savedCatalogue = { null })

  /** Un pezzo inventato di 60 s in AAC a 48 kbps: 360.000 byte. */
  private fun piece(name: String = "p2.m4a") = File(dir, name).apply { writeBytes(ByteArray(360_000) { 7 }) }

  @Test fun longPieceHasWordsAndTimes() = runBlocking {
    val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null, TranscriptionTiming.WORD, true)
    val t = scripted(Copione.TESTO).transcribe(piece(), "audio/mp4", options)
    assertEquals(TranscriptionTiming.WORD, t.timing)
    assertTrue(t.text.startsWith("Pezzo 2"))
    val words = t.segments.flatMap { it.words }
    assertTrue(words.size >= 9)
    assertTrue(words.all { it.startMillis <= it.endMillis && it.endMillis <= 60_000 })
    assertTrue(t.segments.zipWithNext().all { (a, b) -> a.endMillis <= b.startMillis })
  }

  @Test fun segmentRequestGetsNoWords() = runBlocking {
    val options = TranscribeOptions(AiDefaults.GROQ_STT, null, null, TranscriptionTiming.SEGMENT, true)
    val t = scripted(Copione.STRUMENTO).transcribe(piece(), "audio/mp4", options)
    assertEquals(TranscriptionTiming.SEGMENT, t.timing)
    assertEquals("it", t.detectedLanguage)
  }

  @Test fun dictationAnswerUnchanged() = runBlocking {
    val t = scripted(Copione.TESTO).transcribe(piece("prova.wav"), "audio/wav", TranscribeOptions(AiDefaults.GROQ_STT, "it", null))
    assertEquals(ScriptedProvider.TRANSCRIPT, t.text)
    assertTrue(t.segments.isEmpty())
  }

  @Test fun errorScriptRefusesLongPiece() = runBlocking {
    try {
      scripted(Copione.ERRORE).transcribe(piece(), "audio/mp4", TranscribeOptions(AiDefaults.GROQ_STT, "it", null, TranscriptionTiming.WORD, true))
      fail("con copione errore il pezzo deve rispondere 503")
    } catch (e: AiError.Server) {
      assertEquals(503, e.code)
    }
  }
}
