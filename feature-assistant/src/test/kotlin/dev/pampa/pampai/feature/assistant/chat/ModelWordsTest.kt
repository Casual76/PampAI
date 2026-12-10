package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.ImageCapability
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b1 (§ 5.1, § 9.3.4) · Il modello in parole: il chip dice il nome umano, il foglio il nome in grande con i
 * tratti e il prezzo a parole, e il codice `provider/model` solo in coda alla riga piccola. In italiano (PA-08).
 */
class ModelWordsTest {

  private val qwen = ExactModel(ProviderId.GROQ, "qwen/qwen3.8-27b")
  private val catalogues = mapOf(
    ProviderId.GROQ to ModelCatalogue(
      chat = listOf(ModelInfo("qwen/qwen3.8-27b", "Qwen 3.8 27B", ModelKind.CHAT, supportsReasoning = true)),
      stt = emptyList(),
    ),
  )
  private val italian = FluidAiSettingsStrings.of(FluidLanguage.Italian)

  @Test
  fun chipSaysTheHumanName() {
    assertEquals("Qwen 3.8 27B", modelName(qwen, catalogues))
    assertFalse("/" in modelName(qwen, catalogues))
    assertEquals(italian.nameFreeRouter, modelName(ExactModel(ProviderId.OPENROUTER, AiDefaults.OPENROUTER_FREE_ROUTER), emptyMap()))
  }

  @Test
  fun sheetRowHasTraitsCostAndCodeLast() {
    val detail = modelDetail(qwen, ImageCapability.NO, catalogues)
    assertTrue(detail, detail.endsWith("groq/qwen/qwen3.8-27b"))
    assertTrue(detail, italian.traitThinks in detail)
    // Qwen sta nel catalogo di Groq, senza prezzo: la chiave gratuita di Groq ha un tetto al giorno (la regola dell'engine).
    assertTrue("il prezzo a parole: $detail", italian.costFreeTier in detail)
  }

  /**
   * Giro 1 (Sonnet 3) · Un modello senza dati di prezzo non si dice «gratis»: catalogo non caricato, modello fuori catalogo,
   * un modello di OpenRouter senza prezzo. Con un prezzo, le parole dell'engine; un modello che il catalogo dice gratuito,
   * gratis.
   */
  @Test
  fun noPriceDataIsNeverFree() {
    listOf(
      modelDetail(qwen, ImageCapability.NO, emptyMap()),
      modelDetail(ExactModel(ProviderId.GROQ, "fuori-catalogo"), ImageCapability.NO, catalogues),
      modelDetail(ExactModel(ProviderId.OPENROUTER, "vendor/senza-prezzo"), ImageCapability.NO, openRouter),
    ).forEach { detail ->
      assertFalse("niente gratuita' inventata: $detail", italian.costFreeTier in detail)
      assertTrue(detail, MODEL_PRICE_UNKNOWN in detail)
    }
    val paid = modelDetail(ExactModel(ProviderId.OPENROUTER, "vendor/a-pagamento"), ImageCapability.NO, openRouter)
    assertTrue(paid, "centesim" in paid)
    val free = modelDetail(ExactModel(ProviderId.OPENROUTER, "vendor/gratuito:free"), ImageCapability.NO, openRouter)
    assertTrue(free, italian.costFreeTier in free)    // Giro 2 (Sonnet 8, N2): un modello del catalogo di Gemini senza prezzo ha la chiave gratuita con un tetto al giorno,
    // come Groq.
    val gemini = modelDetail(ExactModel(ProviderId.GEMINI, "gemini-di-prova"), ImageCapability.NO, mapOf(
      ProviderId.GEMINI to ModelCatalogue(chat = listOf(ModelInfo("gemini-di-prova", "Gemini di prova", ModelKind.CHAT)), stt = emptyList()),
    ))
    assertTrue(gemini, italian.costFreeTier in gemini)
    assertFalse(gemini, MODEL_PRICE_UNKNOWN in gemini)
  }

  private val openRouter = mapOf(
    ProviderId.OPENROUTER to ModelCatalogue(
      chat = listOf(
        ModelInfo("vendor/senza-prezzo", "Senza prezzo", ModelKind.CHAT),
        ModelInfo("vendor/a-pagamento", "A pagamento", ModelKind.CHAT, pricePromptPerM = 0.5, priceCompletionPerM = 1.5),
        ModelInfo("vendor/gratuito:free", "Gratuito", ModelKind.CHAT, free = true),
      ),
      stt = emptyList(),
    ),
  )

  @Test
  fun noProviderSlashModelInTheChip() {
    val picker = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ExactModelPicker.kt").readText()
    val chip = picker.substringAfter("AssistantModelControl(").substringBefore(")\n")
    assertFalse("nessun `provider / model` nel chip: $chip", "provider.id} / " in chip)
    assertTrue("modelName(" in chip)
  }
}
