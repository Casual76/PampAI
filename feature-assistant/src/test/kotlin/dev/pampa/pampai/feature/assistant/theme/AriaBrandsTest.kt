package dev.pampa.pampai.feature.assistant.theme

import dev.antigravity.fluidengine.ai.provider.ProviderId
import org.junit.Assert.*
import org.junit.Test

class AriaBrandsTest {
  @Test fun familiesUseCatalogIds() {
    mapOf(
      "qwen/qwen3.8-27b" to AriaBrand.Qwen,
      "openai/gpt-oss-120b" to AriaBrand.OpenAI,
      "gpt-4o" to AriaBrand.OpenAI,
      "anthropic/claude-sonnet-4" to AriaBrand.Claude,
      "models/gemini-2.5-flash" to AriaBrand.Gemini,
      "google/gemma-3-27b-it:free" to AriaBrand.Gemma,
      "LLAMA-3.3-70b-versatile" to AriaBrand.Meta,
      "deepseek/deepseek-r1:free" to AriaBrand.DeepSeek,
      "openrouter/free" to AriaBrand.OpenRouter,
      "groq/compound" to AriaBrand.Groq,
    ).forEach { (id, brand) -> assertEquals(id, brand, modelBrand(id)) }
  }

  @Test fun unknownModelsKeepGenericIcon() {
    for (id in listOf("", "forme/superqwen", "other/gptish", "company/new-model")) assertNull(id, modelBrand(id))
  }

  @Test fun providerAndFamilyAreDifferent() {
    assertEquals(AriaBrand.Google, ProviderId.GEMINI.brand)
    assertEquals(AriaBrand.Groq, ProviderId.GROQ.brand)
    assertEquals(AriaBrand.OpenRouter, ProviderId.OPENROUTER.brand)
    assertNotEquals(ProviderId.GEMINI.brand, modelBrand("gemini-2.5-flash"))
  }

  /**
   * Verifica 1 (impostazioni, rilievo 7) · Un produttore conosciuto nel prefisso vince sul nome del modello; con
   * un'organizzazione sconosciuta decide il nome. Grok (il modello di xAI) e Groq (il servizio) restano distinti.
   */
  @Test fun knownOwnerWinsOverModelName() {
    mapOf(
      "nvidia/llama-3.3-nemotron-super-49b-v1" to AriaBrand.Nvidia,
      "nvidia/nemotron-nano-9b-v2:free" to AriaBrand.Nvidia,
      "tngtech/deepseek-r1t2-chimera:free" to AriaBrand.DeepSeek,
      "x-ai/grok-4-fast" to AriaBrand.Grok,
      "grok-3-mini" to AriaBrand.Grok,
      "moonshotai/kimi-k2-instruct" to AriaBrand.Kimi,
      "moonshotai/kimi-k2:free" to AriaBrand.Kimi,
      "z-ai/glm-4.6" to AriaBrand.Zai,
      "google/gemma-3-27b-it" to AriaBrand.Gemma,
      "google/gemini-2.5-flash" to AriaBrand.Gemini,
      "google/learnlm-2.0" to AriaBrand.Google,
      "meta-llama/llama-4-scout-17b-16e-instruct" to AriaBrand.Meta,
      "microsoft/phi-4" to AriaBrand.Microsoft,
      "openai/gpt-oss-20b" to AriaBrand.OpenAI,
      "groq/compound-mini" to AriaBrand.Groq,
    ).forEach { (id, brand) -> assertEquals(id, brand, modelBrand(id)) }
    assertEquals(AriaBrand.Groq, ProviderId.GROQ.brand)
    assertNotEquals("grok il modello non e' Groq il servizio", ProviderId.GROQ.brand, modelBrand("x-ai/grok-4"))
    assertNotEquals(modelBrand("google/gemma-3-4b-it"), modelBrand("google/gemini-2.5-pro"))
  }

  /**
   * Verifica 1 (impostazioni, rilievo 2) · I 19 loghi sono WebP senza perdita (VP8L) con la trasparenza, a 96 px: il disegno più
   * grande è 26,6 dp (il 74% del marchio da 36 dp) × 3,5 = 93 px, arrotondato al multiplo di 8. Prima erano PNG da 640 px.
   */
  @Test fun logosAreSmallLosslessWebp() {
    val folder = java.io.File("src/main/res/drawable-nodpi")
    val files = folder.listFiles { f -> f.name.startsWith("aria_logo_") }.orEmpty().sortedBy { it.name }
    assertEquals(AriaBrand.entries.size, files.size)
    for (file in files) {
      assertTrue(file.name, file.name.endsWith(".webp"))
      val b = file.readBytes()
      assertEquals(file.name, "RIFF", String(b, 0, 4, Charsets.US_ASCII))
      assertEquals(file.name, "WEBPVP8L", String(b, 8, 8, Charsets.US_ASCII))
      assertEquals(file.name, 0x2f, b[20].toInt() and 0xFF)
      val bits = (b[21].toLong() and 0xFF) or ((b[22].toLong() and 0xFF) shl 8) or ((b[23].toLong() and 0xFF) shl 16) or ((b[24].toLong() and 0xFF) shl 24)
      val width = (bits and 0x3FFF).toInt() + 1
      val height = ((bits shr 14) and 0x3FFF).toInt() + 1
      val alpha = (bits shr 28) and 1L
      assertEquals(file.name, 96, width)
      assertEquals(file.name, 96, height)
      assertEquals("${file.name} ha la trasparenza", 1L, alpha)
    }
  }
}
