package dev.pampa.pampai.prova

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.7a · I copioni del collaudo senza rete: `imposta` (spegne i suggerimenti con `imposta`, poi lo conferma), `fonti`
 * (`cerca_web` su Firenze; la ricerca del provider torna tre fonti fisse, una col rinvio di Gemini «ansa.it») e `luogo`
 * (`posizione`, che nelle build di prova legge il luogo fisso della piazza). Solo `app/src/diProva`, mai in release.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CopioneFontiTest {

  private val real: ChatProvider = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }

  private fun scripted(copione: Copione) = ScriptedProvider(real, copione) { null }

  private fun ask(tools: List<String> = emptyList(), vararg messages: Message, webSearch: Boolean = false) = ChatRequest(
    model = AiDefaults.GROQ_CHAT,
    messages = listOf(Message.User("Prova del copione")) + messages,
    tools = tools.map { ToolSpec(it, "prova", JsonObject(emptyMap())) },
    webSearch = webSearch,
  )

  @Test
  fun newCopioniHaveTheirWords() {
    assertEquals(Copione.IMPOSTA, Copione.of("imposta"))
    assertEquals(Copione.FONTI, Copione.of("fonti"))
    assertEquals(Copione.LUOGO, Copione.of("luogo"))
  }

  @Test
  fun impostaTurnsOffSuggestionsThenConfirms() = runBlocking {
    val provider = scripted(Copione.IMPOSTA)
    val first = provider.complete(ask(listOf("imposta", "aiuto")))
    assertEquals(FinishReason.TOOL_CALLS, first.finishReason)
    val call = first.message.toolCalls.single()
    assertEquals("imposta", call.name)
    assertEquals("suggerimenti", call.arguments["chiave"]?.jsonPrimitive?.content)
    assertEquals("spento", call.arguments["valore"]?.jsonPrimitive?.content)
    val second = provider.complete(ask(listOf("imposta"), first.message, Message.ToolResult(call.id, "imposta", "Fatto.")))
    assertEquals(FinishReason.STOP, second.finishReason)
    assertEquals(ScriptedProvider.IMPOSTA_DONE_TEXT, second.message.text)
    val parts = provider.stream(ask(listOf("imposta"))).toList().filterIsInstance<ChatDelta.ToolCallPart>()
    assertEquals("""{"chiave":"suggerimenti","valore":"spento"}""", parts.single().argumentsFragment)
  }

  @Test
  fun impostaWithoutToolSaysSo() = runBlocking {
    val text = scripted(Copione.IMPOSTA).complete(ask(listOf("aiuto"))).message.text.orEmpty()
    assertTrue(text, "imposta" in text && "non e' fra quelli offerti" in text)
  }

  @Test
  fun fontiSearchGivesThreeFixedSources() = runBlocking {
    val provider = scripted(Copione.FONTI)
    val search = provider.complete(ask(webSearch = true))
    assertEquals(ScriptedProvider.FONTI_SEARCH_TEXT, search.message.text)
    assertEquals(3, search.citations.size)
    val streamed = provider.stream(ask(webSearch = true)).toList().filterIsInstance<ChatDelta.Finish>().single()
    assertEquals(search.citations, streamed.citations)
    // Come le legge `cerca_web`: tre pagine, il rinvio di Gemini col dominio del titolo.
    val sources = AnswerSources.fromCitations(search.citations, "gemini")
    assertEquals(3, sources.size)
    val redirect = sources.single { it.isGroundingRedirect }
    assertEquals("ansa.it", redirect.domain)
    assertEquals(listOf("wikipedia.org", "ansa.it", "openfreemap.org"), sources.map { it.domain })
  }

  @Test
  fun fontiCallsCercaWebThenAnswers() = runBlocking {
    val provider = scripted(Copione.FONTI)
    val first = provider.complete(ask(listOf("cerca_web")))
    val call = first.message.toolCalls.single()
    assertEquals("cerca_web", call.name)
    assertEquals("Firenze", call.arguments["domanda"]?.jsonPrimitive?.content)
    val second = provider.complete(ask(listOf("cerca_web"), first.message, Message.ToolResult(call.id, "cerca_web", "Risultati.")))
    assertEquals(ScriptedProvider.FONTI_DONE_TEXT, second.message.text)
    assertTrue("niente numeri sintetici", second.message.text.orEmpty().none { it in "¹²³" })
  }

  @Test
  fun luogoCallsPosizioneThenAnswers() = runBlocking {
    val provider = scripted(Copione.LUOGO)
    val first = provider.complete(ask(listOf("posizione")))
    val call = first.message.toolCalls.single()
    assertEquals("posizione", call.name)
    val second = provider.complete(ask(listOf("posizione"), first.message, Message.ToolResult(call.id, "posizione", "coordinate: …")))
    assertEquals(ScriptedProvider.LUOGO_DONE_TEXT, second.message.text)
  }

  @Test
  fun placeSourceOnlyForLuogoAndFonti() {
    val context: Context = ApplicationProvider.getApplicationContext()
    val state = CopioneState(context.getSharedPreferences("copione-luogo", Context.MODE_PRIVATE))
    val source = CopionePlaceSource(CopioneAi(state) { null })
    state.copione = null
    assertNull(source.place())
    state.copione = Copione.TESTO
    assertNull(source.place())
    state.copione = Copione.LUOGO
    assertEquals(CopionePlaceSource.PLACE, source.place())
    state.copione = Copione.FONTI
    assertEquals(43.7696, source.place()!!.lat, 0.0)
    assertEquals(11.2558, source.place()!!.lon, 0.0)
    assertEquals("Piazza della Signoria, Firenze", source.place()!!.title)
  }
}
