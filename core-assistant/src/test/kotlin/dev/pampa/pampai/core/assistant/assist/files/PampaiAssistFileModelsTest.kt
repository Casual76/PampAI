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
    // L5: OpenRouter resta il primo nell'ordine, ma mai col modello a pagamento: il router dei gratuiti.
    val free = models(settings, states, catalogue = catalogue).choose(null)!!
    assertEquals(ProviderId.OPENROUTER, free.provider)
    assertTrue(free.model, AiFreeOnly.isFree(free.model, catalogue(ProviderId.OPENROUTER)))
    // Spento l'interruttore, il modello profondo di OpenRouter torna buono.
    val open = models(settings.copy(modelStyle = AiModelStyleChoice(freeOnly = false)), states, catalogue = catalogue).choose(null)!!
    assertEquals(ProviderId.OPENROUTER, open.provider)
    assertNotNull(open.capabilities.original.type("application/pdf"))
  }

  /** L5: con solo OpenRouter verificato e «Solo modelli gratuiti», c'e' sempre un modello gratuito (come `ProviderFactory`). */
  @Test
  fun freeOnlyOpenRouterFindsFreeModel() = runBlocking {
    val paid = ModelInfo("anthropic/modello-a-pagamento-finto", "A pagamento", ModelKind.CHAT, contextWindow = 200_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0, fileInput = true)
    val states = mapOf(ProviderId.OPENROUTER to verified)
    val catalogue: (ProviderId) -> ModelCatalogue? = { ModelCatalogue(listOf(paid), emptyList()) }
    val withPaidDeep = AiSettings(
      enabled = true, chatOrder = listOf(ProviderId.OPENROUTER),
      deepModels = mapOf(ProviderId.OPENROUTER to paid.id), modelStyle = AiModelStyleChoice(freeOnly = true),
    )
    val chosen = models(withPaidDeep, states, catalogue = catalogue).choose(null)
    assertNotNull("un deep a pagamento non lascia senza modello", chosen)
    assertEquals(ProviderId.OPENROUTER, chosen!!.provider)
    assertTrue(chosen.model, AiFreeOnly.isFree(chosen.model, catalogue(ProviderId.OPENROUTER)))
    // Coi default (nessun modello salvato per OpenRouter) e senza catalogo.
    val defaults = AiSettings(enabled = true, chatOrder = listOf(ProviderId.OPENROUTER), modelStyle = AiModelStyleChoice(freeOnly = true))
    val plain = models(defaults, states).choose(null)
    assertNotNull("i default nulli non lasciano senza modello", plain)
    assertTrue(plain!!.model, AiFreeOnly.isFree(plain.model, null))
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
