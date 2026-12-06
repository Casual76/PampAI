package dev.pampa.pampai.core.assistant.runtime

import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.orchestrator.Exchange
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il contatore del contesto pezzo per pezzo: la riga, le foto, i PDF, la finestra, il conto del servizio. */
class ContextMeterTest {

  private val vision = ModelCapabilities(vision = true, documents = true)
  private val textOnly = ModelCapabilities.TEXT_ONLY

  private fun ready(id: ProviderId, model: String, window: Int?, vararg others: ModelInfo): ReadyProvider {
    val provider = mockk<ChatProvider>().also { every { it.id } returns id }
    val catalogue = ModelCatalogue(listOf(ModelInfo(model, model, ModelKind.CHAT, contextWindow = window, supportsVision = true, supportsDocuments = true, visionVerified = true)) + others, emptyList())
    return ReadyProvider(provider, model, "unused", null, catalogue = catalogue)
  }

  private fun png(width: Int, height: Int): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52))
    listOf(width, height).forEach { v -> out.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())) }
    out.write(ByteArray(16))
    return out.toByteArray()
  }

  /** Un JPEG come lo scrive AttachmentReader: SOI, APP0, poi il frame con altezza e larghezza. */
  private fun jpeg(width: Int, height: Int): ByteArray = byteArrayOf(
    0xFF.toByte(), 0xD8.toByte(),
    0xFF.toByte(), 0xE0.toByte(), 0, 16, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0,
    0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, (height ushr 8).toByte(), height.toByte(), (width ushr 8).toByte(), width.toByte(), 3,
  ) + ByteArray(32)

  private fun pdf(pages: Int) = buildString {
    append("%PDF-1.4\n2 0 obj << /Type /Pages /Count $pages >> endobj\n")
    repeat(pages) { append("${it + 3} 0 obj << /Type /Page /Parent 2 0 R >> endobj\n") }
  }.toByteArray(Charsets.ISO_8859_1)

  @Test fun `la riga non arrotonda a zero e dice se e' una stima`() {
    assertEquals("contesto ~7,9k di 1M · <1%", ContextMeter.label(ContextEstimate(7_900, 1_048_576)))
    assertEquals("contesto 13k di 131k · 10%", ContextMeter.label(ContextEstimate(13_000, 131_072, measured = true)))
    assertEquals("contesto 950 di 33k · 3%",ContextMeter.label(ContextEstimate(950, 32_768, measured = true)))
    assertEquals("contesto ~2,1k token · finestra del modello non nota", ContextMeter.label(ContextEstimate(2_100, null)))
  }

  @Test fun `percentuali ai bordi`() {
    assertEquals("0%", ContextMeter.percent(0, 1_000))
    assertEquals("<1%", ContextMeter.percent(1, 1_048_576))
    assertEquals("<1%", ContextMeter.percent(10_485, 1_048_576))
    assertEquals("1%", ContextMeter.percent(10_486, 1_048_576))
    assertEquals("2%", ContextMeter.percent(1_500, 100_000))
    assertEquals("99%", ContextMeter.percent(99_990, 100_000))
    assertEquals("100%", ContextMeter.percent(100_000, 100_000))
    assertEquals("100%", ContextMeter.percent(150_000, 100_000))
  }

  @Test fun `numeri corti`() {
    assertEquals("950", ContextMeter.compact(950))
    assertEquals("7,9k", ContextMeter.compact(7_900))
    assertEquals("10k", ContextMeter.compact(9_960))
    assertEquals("128k", ContextMeter.compact(128_000))
    assertEquals("1M", ContextMeter.compact(999_600))
    assertEquals("1M", ContextMeter.compact(1_048_576))
    assertEquals("2M", ContextMeter.compact(2_000_000))
    assertEquals("1,2M", ContextMeter.compact(1_234_567))
  }

  @Test fun `le dimensioni di una foto dalla sua intestazione`() {
    assertEquals(1600 to 1200, ImageSize.of(png(1600, 1200)))
    assertEquals(1600 to 1200, ImageSize.of(jpeg(1600, 1200)))
    val gif = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x40, 0x01, 0xF0.toByte(), 0x00, 0, 0)
    assertEquals(320 to 240, ImageSize.of(gif))
    val webp = "RIFF".toByteArray() + ByteArray(4) + "WEBPVP8X".toByteArray() + ByteArray(8) + byteArrayOf(0x3F, 0x06, 0, 0xAF.toByte(), 0x04, 0)
    assertEquals(1600 to 1200, ImageSize.of(webp))
    assertNull(ImageSize.of(byteArrayOf(1, 2, 3)))
  }

  @Test fun `una foto pesa per servizio e per dimensione`() {
    val photo = png(1600, 1200)
    // Gemini 3: la risoluzione di serie, 1.120 token a immagine.
    assertEquals(1_120, AttachmentTokens.of(ContentPart.Image(photo, "image/png"), ProviderId.GEMINI, "gemini-3.5-flash", vision))
    // Gemini 2: tasselli da 768 (qui 3 x 2), 258 token l'uno.
    assertEquals(6 * 258, AttachmentTokens.of(ContentPart.Image(photo, "image/png"), ProviderId.GEMINI, "gemini-2.5-flash", vision))
    // Le API alla OpenAI: portata a 1024 x 768, quattro tasselli da 512.
    assertEquals(85 + 170 * 4, AttachmentTokens.of(ContentPart.Image(photo, "image/png"), ProviderId.GROQ, "meta-llama/llama-4-scout", vision))
    // Senza intestazione leggibile resta la stima di prima; un modello che non vede riceve solo una riga.
    assertEquals(AttachmentTokens.UNKNOWN_IMAGE, AttachmentTokens.of(ContentPart.Image(byteArrayOf(1), "image/png"), ProviderId.GEMINI, "gemini-3.5-flash", vision))
    assertEquals(AttachmentTokens.UNREADABLE_NOTE, AttachmentTokens.of(ContentPart.Image(photo, "image/png"), ProviderId.GROQ, "llama-3.3-70b", textOnly))
  }

  @Test fun `un pdf pesa per pagine, o per il testo che ne fa l'app`() {
    val doc = ContentPart.Document(pdf(30), "application/pdf", "relazione.pdf")
    assertEquals(30, PdfPages.count(doc.bytes))
    assertEquals(30 * 560, AttachmentTokens.of(doc, ProviderId.GEMINI, "gemini-3.5-flash", vision))
    assertEquals(30 * 258, AttachmentTokens.of(doc, ProviderId.GEMINI, "gemini-2.5-flash", vision))
    // Groq non legge i PDF: l'app ne estrae il testo, al massimo 12.000 caratteri.
    assertEquals((12_000 / 3.5).toInt() + 20, AttachmentTokens.of(doc, ProviderId.GROQ, "llama-3.3-70b", textOnly))
    // Oggetti compressi: vale il conto dell'albero delle pagine.
    assertEquals(12, PdfPages.count("%PDF-1.7\n<< /Type /Pages /Count 12 >>".toByteArray()))
    val text = ContentPart.Document(ByteArray(7_000) { 'a'.code.toByte() }, "text/plain", "note.txt")
    assertEquals(2_000, AttachmentTokens.of(text, ProviderId.GEMINI, "gemini-3.5-flash", vision))
  }

  @Test fun `la foto della domanda prima si rimanda e si conta`() {
    val gemini = ready(ProviderId.GEMINI, "gemini-3.5-flash", 1_048_576)
    val conversation = Conversation(1, 0)
    conversation.exchanges += Exchange("Cosa c'e' qui?", "Un gatto.", emptyList(), ProviderId.GEMINI, 0, listOf(ContentPart.Image(png(1600, 1200), "image/png")))
    val parts = ContextMeter.parts("istruzioni", conversation, "e il colore?", emptyList(), emptyList(), gemini)
    assertEquals(1_120, parts.historyAttachments)
    assertTrue(parts.question > 0)
    assertTrue(parts.history > 0)
    assertEquals(parts.total, ContextMeter.estimate("istruzioni", conversation, "e il colore?", emptyList(), emptyList(), gemini).tokens)
  }

  @Test fun `la finestra viene dal catalogo, mai inventata`() {
    val gemini = ready(ProviderId.GEMINI, "gemini-3.5-flash", 1_048_576)
    assertEquals(1_048_576, ContextMeter.window(gemini))
    assertNull(ContextMeter.window(gemini, "gemini-fuori-catalogo"))
    assertNull(ContextMeter.window(ready(ProviderId.GEMINI, "senza-finestra", null)))
    val router = ready(ProviderId.OPENROUTER, "openrouter/free", 200_000, ModelInfo("vendor/gratuito:free", "g", ModelKind.CHAT, contextWindow = 65_536))
    assertNull(ContextMeter.window(router))
    assertEquals(65_536, ContextMeter.window(router, "vendor/gratuito:free"))
  }

  @Test fun `il conto del servizio e' letto piu' scritto`() {
    val measured = ContextMeter.measured(Usage(12_345, 655, 13_000), "gemini-3.5-flash", 1_048_576)!!
    assertEquals(13_000, measured.tokens)
    assertTrue(measured.measured)
    assertNull(ContextMeter.measured(null, "m", 1_000))
    assertNull(ContextMeter.measured(Usage(0, 0, 0), "m", 1_000))
  }
}
