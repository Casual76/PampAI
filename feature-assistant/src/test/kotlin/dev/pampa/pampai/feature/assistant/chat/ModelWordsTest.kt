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
    assertTrue("il prezzo a parole, senza numeri inventati: $detail", italian.costFreeTier in detail || "centesim" in detail)
  }

  @Test
  fun noProviderSlashModelInTheChip() {
    val picker = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ExactModelPicker.kt").readText()
    val chip = picker.substringAfter("AssistantModelControl(").substringBefore(")\n")
    assertFalse("nessun `provider / model` nel chip: $chip", "provider.id} / " in chip)
    assertTrue("modelName(" in chip)
  }
}
