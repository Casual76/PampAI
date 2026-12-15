package dev.pampa.pampai.core.assistant.prompt

import dev.antigravity.fluidengine.ai.orchestrator.AiPrompts
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
import dev.pampa.pampai.core.assistant.personality.AriaPersonalityResources
import dev.pampa.pampai.core.assistant.personality.PersonalityPolicy
import dev.pampa.pampai.core.assistant.personality.PersonalityText
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.20a · La regola dei gettoni (piano § 1527, brief § 1.5): **una domanda tipica con due strumenti su Groq
 * gratuito**, prima e dopo, stimata con `HistoryCompactor.estimateTokens` (3,5 caratteri a gettone). «Prima» e' il prompt
 * di sistema salvato prima della `.20a` (`sistema-base-TEXT.txt`); «dopo» quello nuovo, con `soul.md` di partenza e la
 * riga di `aggiorna_personalita`. Le due definizioni sono quelle vere di `cerca_web` e `calcola`, nella forma che parte
 * verso Groq (`OpenAiCompatCodec.tools`); la domanda porta il suo contesto in coda. La crescita resta entro il +25%.
 */
class PromptTokenBudgetTest {

  private val home = RegistryHolder().catalog.value.summary

  private val apps = listOf(
    "ClasseViva Expressive: voti, medie, compiti, verifiche, assenze, agenda, orario, circolari",
    "Fluid Weather: previsioni di oggi e dei prossimi giorni, pioggia, temperature, allerte",
    "Fluid Transit: fermate, passaggi in tempo reale, linee, orari, come arrivare",
    "Convert to it!: convertire file (documenti, immagini, audio, video)",
    "Pampa Store: installare e aggiornare le app Pampa",
    "Fluidify: storia degli ascolti, playlist, artisti",
    "Pampa Mail: leggere, cercare e preparare la posta",
  )

  private fun context() = PromptContext(
    nowLabel = "2026-12-08 (mar), martedi' 8 dicembre 2026, ore 10:41, fuso Europe/Rome",
    language = "it",
    memoryBlock = "",
    connectedApps = home,
    surface = Surface.APP,
    mode = AskMode.TEXT,
    actionsEnabled = true,
    loadedCategories = emptyList(),
    maxSteps = 8,
    screenNote = null,
    attachmentsNote = null,
    conversationTitle = null,
    reachableApps = apps,
    soulBlock = AriaPersonalityResources.defaultSoul(),
    personalityTool = true,
    // F12.pampai.20b · Con la riga di `impostazioni_pampai` e `imposta`: il conto resta entro il +25%.
    settingsTool = true,
  )

  private fun before(): String = checkNotNull(javaClass.getResource("/prompt/sistema-base-TEXT.txt")).readText(Charsets.UTF_8).replace("\r\n", "\n")

  private fun tokens(text: String) = HistoryCompactor.estimateTokens(text)

  @Test fun resourceSizesWithinBudget() {
    val base = tokens(AriaPersonalityResources.basePrompt())
    val baseApp = tokens(AriaPersonalityResources.externalAppBasePrompt())
    val soul = AriaPersonalityResources.defaultSoul()
    println("base.md: $base gettoni (${AriaPersonalityResources.basePrompt().length} caratteri)")
    println("base-app.md: $baseApp gettoni (${AriaPersonalityResources.externalAppBasePrompt().length} caratteri)")
    println("soul-default.md: ${soul.length} caratteri, ${tokens(soul)} gettoni")
    assertTrue("base.md al piu' 300 gettoni: $base", base <= 300)
    assertTrue("base-app.md al piu' 80 gettoni: $baseApp", baseApp <= 80)
    assertTrue("soul-default.md al piu' 1.500 caratteri", soul.length <= PersonalityPolicy.MAX_SOUL_CHARS)
    assertTrue("le tre sezioni canoniche", PersonalityText.hasCanonicalSections(soul))
    assertEquals("gia' canonico", PersonalityText.canonicalize(soul), soul)
  }

  @Test fun typicalTwoToolQuestionGrowsAtMost25() {
    val registry = RegistryHolder().catalog.value.registry
    val specs = listOf("cerca_web", "calcola").map { name -> checkNotNull(registry.find(name)) { "manca $name" }.spec }
    val toolsJson = OpenAiCompatCodec.tools(specs).toString()
    val question = "Quanto costa oggi un biglietto del treno Firenze-Roma, e quanto risparmio col 20% di sconto?"
    val turn = question + AiPrompts.turnContext("it", PromptBuilder.buildTurnContext(context()))
    val oldSystem = before()
    val newSystem = PromptBuilder.buildSystem(context())
    val fixed = tokens(toolsJson) + tokens(turn)
    val beforeTotal = tokens(oldSystem) + fixed
    val afterTotal = tokens(newSystem) + fixed
    val growth = (afterTotal - beforeTotal) * 100.0 / beforeTotal
    println("prompt di sistema prima: ${tokens(oldSystem)} gettoni (${oldSystem.length} caratteri)")
    println("prompt di sistema dopo: ${tokens(newSystem)} gettoni (${newSystem.length} caratteri)")
    println("due strumenti (cerca_web + calcola): ${tokens(toolsJson)} gettoni; domanda col contesto: ${tokens(turn)} gettoni")
    println("domanda tipica con due strumenti: prima $beforeTotal gettoni, dopo $afterTotal gettoni, crescita %.1f%%".format(growth))
    assertTrue("crescita oltre il +25%%: %.1f%%".format(growth), growth <= 25.0)
  }
}
