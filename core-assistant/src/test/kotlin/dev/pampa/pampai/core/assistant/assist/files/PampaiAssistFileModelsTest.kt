package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.4b · Il modello dei file di PampAI ([PampaiAssistFileModels], F9.12): il modello profondo del primo servizio
 * con la chiave verificata nell'ordine dell'utente, quello scelto per la chat se e' ancora valido, mai un modello a
 * pagamento con «Solo modelli gratuiti» acceso, e niente (null) quando nessun servizio e' pronto. Le capacita' vengono
 * dalle API dell'engine (`AiFileReading`, `fileTextChars`, `AiFileCost`, `forModel`).
 */
class PampaiAssistFileModelsTest {

  private val verified = KeyState(present = true, verifiedAtMillis = 1L)
  private val caller = AiAssistCaller("dev.pampa.archive", "Pampa Archive")

  private fun models(
    settings: AiSettings,
    states: Map<ProviderId, KeyState>,
    chat: Pair<String, String>? = null,
    catalogue: (ProviderId) -> ModelCatalogue? = { null },
  ) = PampaiAssistFileModels({ settings }, { states }, { catalogue(it) }, { chat })

  @Test
  fun picksDeepModelOfFirstVerified() = runBlocking {
    val settings = AiSettings(enabled = true, chatOrder = listOf(ProviderId.GROQ, ProviderId.GEMINI), deepModels = mapOf(ProviderId.GEMINI to "gemini-profondo-finto"))
    val models = models(settings, mapOf(ProviderId.GEMINI to verified))
    val choice = models.choose(null)!!
    assertEquals(ProviderId.GEMINI, choice.provider)
    assertEquals("gemini-profondo-finto", choice.model)
    assertNotNull(choice.capabilities.original.type("application/pdf"))
    assertEquals(AiAssistFileCapabilities.CostFree, choice.capabilities.cost)
    assertEquals(choice.capabilities, models.capabilities(caller, null))
  }

  @Test
  fun respectsModelChosenForChat() = runBlocking {
    val settings = AiSettings(enabled = true, chatOrder = listOf(ProviderId.GEMINI, ProviderId.GROQ))
    val states = mapOf(ProviderId.GEMINI to verified, ProviderId.GROQ to verified)
    val chosen = models(settings, states, chat = "GROQ" to "groq-scelto-finto").choose("chatInventataFile01")!!
    assertEquals(ProviderId.GROQ, chosen.provider)
    assertEquals("groq-scelto-finto", chosen.model)
    // Groq non legge i PDF cosi' come sono: solo testo.
    assertNull(chosen.capabilities.original.type("application/pdf"))
    // Una scelta su un servizio non piu' verificato non vale: torna il modello di serie.
    val fallback = models(settings, mapOf(ProviderId.GEMINI to verified), chat = "GROQ" to "groq-scelto-finto").choose("chatInventataFile01")!!
    assertEquals(ProviderId.GEMINI, fallback.provider)
  }

  @Test
  fun freeOnlySkipsPaidOpenRouter() = runBlocking {
    val paid = ModelInfo("anthropic/modello-a-pagamento-finto", "A pagamento", ModelKind.CHAT, contextWindow = 200_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0, fileInput = true)
    val settings = AiSettings(
      enabled = true,
      chatOrder = listOf(ProviderId.OPENROUTER, ProviderId.GEMINI),
      deepModels = mapOf(ProviderId.OPENROUTER to paid.id),
      modelStyle = AiModelStyleChoice(freeOnly = true),
    )
    val states = mapOf(ProviderId.OPENROUTER to verified, ProviderId.GEMINI to verified)
    val catalogue: (ProviderId) -> ModelCatalogue? = { if (it == ProviderId.OPENROUTER) ModelCatalogue(listOf(paid), emptyList()) else null }
    // R1 (L5): catalogo OpenRouter senza gratuiti -> AiFreeOnly.limit.chat == null -> ProviderFactory rifiuterebbe tutto,
    // quindi OpenRouter si salta e si sceglie GEMINI (che funziona e legge PDF e foto).
    assertNull(AiFreeOnly.limit(settings, catalogue(ProviderId.OPENROUTER)).chat)
    val free = models(settings, states, catalogue = catalogue).choose(null)!!
    assertEquals(ProviderId.GEMINI, free.provider)
    // Con solo OpenRouter verificato e catalogo privo di gratuiti, nessun modello usabile (null).
    assertNull(models(settings.copy(chatOrder = listOf(ProviderId.OPENROUTER)), mapOf(ProviderId.OPENROUTER to verified), catalogue = catalogue).choose(null))
    // Spento l'interruttore, il modello profondo di OpenRouter torna buono.
    val open = models(settings.copy(modelStyle = AiModelStyleChoice(freeOnly = false)), states, catalogue = catalogue).choose(null)!!
    assertEquals(ProviderId.OPENROUTER, open.provider)
    assertNotNull(open.capabilities.original.type("application/pdf"))
  }

  /** L5/R1: con OpenRouter verificato e «Solo modelli gratuiti», sceglie un gratuito del catalogo (o il router senza catalogo). */
  @Test
  fun freeOnlyPicksFreeOpenRouterFromCatalog() = runBlocking {
    val paid = ModelInfo("anthropic/modello-a-pagamento-finto", "A pagamento", ModelKind.CHAT, contextWindow = 200_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0, fileInput = true)
    val freeModel = ModelInfo("google/modello-gratuito-finto:free", "Gratuito", ModelKind.CHAT, contextWindow = 128_000, supportsTools = true, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0, fileInput = false)
    val states = mapOf(ProviderId.OPENROUTER to verified)
    val catalogue: (ProviderId) -> ModelCatalogue? = { ModelCatalogue(listOf(paid, freeModel), emptyList()) }
    val withPaidDeep = AiSettings(
      enabled = true, chatOrder = listOf(ProviderId.OPENROUTER),
      deepModels = mapOf(ProviderId.OPENROUTER to paid.id), modelStyle = AiModelStyleChoice(freeOnly = true),
    )
    val chosen = models(withPaidDeep, states, catalogue = catalogue).choose(null)
    assertNotNull("un deep a pagamento ripiega sul modello gratuito del catalogo", chosen)
    assertEquals(ProviderId.OPENROUTER, chosen!!.provider)
    assertTrue(chosen.model, AiFreeOnly.isFree(chosen.model, catalogue(ProviderId.OPENROUTER)))
    assertNotNull("ProviderFactory ha hasFreeChat=true", AiFreeOnly.limit(withPaidDeep, catalogue(ProviderId.OPENROUTER)).chat)
    // Coi default (nessun modello salvato per OpenRouter) e senza catalogo: openrouter/free (hasFreeChat=true).
    val defaults = AiSettings(enabled = true, chatOrder = listOf(ProviderId.OPENROUTER), modelStyle = AiModelStyleChoice(freeOnly = true))
    val plain = models(defaults, states).choose(null)
    assertNotNull("i default nulli senza catalogo usano il router dei gratuiti", plain)
    assertTrue(plain!!.model, AiFreeOnly.isFree(plain.model, null))
    assertNotNull(AiFreeOnly.limit(defaults, null).chat)
    // Senza l'interruttore e senza modelli salvati: la riserva di OpenRouter, come la chat.
    val open = models(defaults.copy(modelStyle = AiModelStyleChoice(freeOnly = false)), states).choose(null)
    assertEquals(ProviderId.OPENROUTER, open!!.provider)
  }

  @Test
  fun noVerifiedProviderGivesNull() = runBlocking {
    val models = models(AiSettings(enabled = true), emptyMap())
    assertNull(models.choose(null))
    assertNull(models.capabilities(caller, null))
  }
}
