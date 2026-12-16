package dev.pampa.pampai.prova

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b3 (§ 10.1, § 9.4.5) · I copioni del collaudo della domanda e dello scorrimento: `seguiti` (il blocco finale coi
 * suggerimenti, uno nel codice, uno a meta' frase, uno troppo lungo; niente link), `seguiti_lettura` (prima lo strumento
 * `app_collegate`, poi il testo di `seguiti`) e `lento` (il testo di `lungo` a 12 caratteri ogni 60 ms).
 */
class CopioneSeguitiTest {

  private val real: ChatProvider = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }
  private val pauses = mutableListOf<Long>()

  private fun scripted(copione: Copione) = ScriptedProvider(real, copione, pause = { pauses += it }) { null }

  private fun ask(tools: List<String> = emptyList(), vararg messages: Message) = ChatRequest(
    model = AiDefaults.GROQ_CHAT,
    messages = listOf(Message.User("Ciao Aria")) + messages,
    tools = tools.map { ToolSpec(it, "prova", JsonObject(emptyMap())) },
  )

  private fun streamed(copione: Copione, request: ChatRequest = ask()) = runBlocking { scripted(copione).stream(request).toList() }

  private fun text(deltas: List<ChatDelta>) = deltas.filterIsInstance<ChatDelta.Text>().joinToString("") { it.text }

  @Test
  fun newCopioniHaveTheirWords() {
    assertEquals(Copione.SEGUITI, Copione.of("seguiti"))
    assertEquals(Copione.SEGUITI_LETTURA, Copione.of("seguiti_lettura"))
    assertEquals(Copione.LENTO, Copione.of("lento"))
  }

  /** `seguiti`: sulla R38 dà «Apri Meteo» + i 3 suggerimenti validi (via codice, metà frase e > 60 car.). */
  @Test
  fun followUpsTextEndsWithTheBlock() {
    val raw = text(streamed(Copione.SEGUITI))
    assertEquals(ScriptedProvider.FOLLOW_UPS_TEXT, raw)
    assertTrue("un segue nel codice", "```kotlin\nval nota = \"[[segue:Dentro il codice]]\"\n```" in raw)
    assertTrue("un segue a metà frase", "con [[segue:Nel mezzo]] a metà" in raw)
    assertEquals(
      listOf(
        "[[apri:Meteo]]", "[[segue:Fammi un esempio]]", "[[segue:E per domani?]]", "[[segue:Spiegalo più semplice]]",
        "[[segue:Questo suggerimento è troppo lungo perché supera di molto i sessanta caratteri]]",
      ),
      raw.lines().takeLast(5),
    )
    assertTrue("l'ultimo supera i 60 caratteri", raw.lines().last().removePrefix("[[segue:").removeSuffix("]]").length > 60)
    assertFalse("niente link", "http" in raw || "](" in raw || "www." in raw)
    val parsed = ChipParser.parse(
      raw,
      accept = { dev.pampa.pampai.core.assistant.prompt.AriaChips.accepts(it) },
      followUps = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.COUNT,
    )
    assertEquals(listOf(AnswerChip("apri", "Meteo")), parsed.chips)
    val kept = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.clean(parsed.followUps, "Ciao Aria", emptyList())
    assertEquals(listOf("Fammi un esempio", "E per domani?", "Spiegalo più semplice"), kept.map { it.value })
    assertTrue("nel codice resta", "[[segue:Dentro il codice]]" in parsed.text)
    val proseOnly = parsed.text.replace("[[segue:Dentro il codice]]", "")
    assertFalse("nessun [[segue: fuori dal codice: $proseOnly", "[[segue:" in proseOnly)
  }

  /** `seguiti_lettura`: prima lo strumento `app_collegate` (lettore esterno), poi il testo di `seguiti` → solo «Apri Meteo». */
  @Test
  fun readingFirstThenFollowUps() = runBlocking {
    val provider = scripted(Copione.SEGUITI_LETTURA)
    val first = provider.complete(ask(listOf("aiuto", "app_collegate")))
    assertEquals(FinishReason.TOOL_CALLS, first.finishReason)
    val call = first.message.toolCalls.single()
    assertEquals("app_collegate", call.name)
    assertTrue(dev.pampa.pampai.core.assistant.memory.MemoryProvenance.readsExternal(call.name))
    val second = provider.complete(ask(listOf("app_collegate"), first.message, Message.ToolResult(call.id, "app_collegate", "Nessuna app finta collegata.")))
    assertEquals(FinishReason.STOP, second.finishReason)
    assertEquals(ScriptedProvider.FOLLOW_UPS_TEXT, second.message.text)
    val parsed = ChipParser.parse(
      second.message.text.orEmpty(),
      accept = { dev.pampa.pampai.core.assistant.prompt.AriaChips.accepts(it) },
      followUps = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.COUNT,
    )
    val kept = if (dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.afterTurn(
        before = true,
        facts = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.TurnFacts(externalReads = true),
      )
    ) parsed.followUps else emptyList()
    assertEquals(listOf(AnswerChip("apri", "Meteo")), parsed.chips)
    assertEquals(emptyList<AnswerChip>(), kept)
    val parts = streamed(Copione.SEGUITI_LETTURA, ask(listOf("app_collegate"))).filterIsInstance<ChatDelta.ToolCallPart>()
    assertEquals("app_collegate", parts.single().name)
  }

  /** `lento`: il testo di `lungo`, a pezzi di 12 caratteri, uno ogni 60 ms (circa 20 s in tutto). */
  @Test
  fun slowCopioneSixtyMillisAPiece() {
    val deltas = streamed(Copione.LENTO)
    val pieces = deltas.filterIsInstance<ChatDelta.Text>()
    assertEquals(ScriptedProvider.LONG_TEXT, text(deltas))
    assertTrue(pieces.all { it.text.length <= ScriptedProvider.LONG_PIECE_CHARS })
    assertEquals(pieces.size, pauses.size)
    assertTrue("ogni pezzo 60 ms", pauses.all { it == 60L })
    val total = pauses.sum()
    assertTrue("circa 20 s: $total ms", total in 18_000L..23_000L)
  }

  /** Tre chat col ritardo reale del provider, misurato sullo stesso orologio virtuale. */
  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  @Test fun verySlowChatsOverlap() = runTest {
    val script = requireNotNull(Copione.of("lentissimo"))
    assertEquals("LENTISSIMO", script.name)
    val pieces = ScriptedProvider.LONG_TEXT.chunked(12)
    val streams = (1..3).map { chat ->
      async {
        val provider = ScriptedProvider(real, script) { null }
        val request = ask().copy(messages = listOf(Message.User("Prova $chat")))
        var count = 0
        provider.stream(request).onEach {
          assertEquals(count * 400L, testScheduler.currentTime)
          if (it is ChatDelta.Text) count++
        }.toList()
      }
    }.awaitAll()
    streams.forEach { assertEquals(pieces, it.filterIsInstance<ChatDelta.Text>().map { part -> part.text }) }
    assertEquals(pieces.size * 400L, testScheduler.currentTime)
    assertTrue(testScheduler.currentTime in 110_000L..150_000L)
  }
}
