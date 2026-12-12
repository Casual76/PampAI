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
}
