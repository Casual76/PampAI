package dev.pampa.pampai.prova

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaChips
import dev.pampa.pampai.core.assistant.runtime.AnswerRewrite
import dev.pampa.pampai.core.assistant.voice.PlainText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2 (§ 10.1) · I copioni del collaudo delle azioni: `codice` (le parentesi quadre doppie e il chip in fondo,
 * niente link), `varianti` (la riga che dice la variante letta nel contesto) e `link` (solo per l'emulatore).
 */
class CopioneAzioniTest {

  private val real: ChatProvider = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }
  private var calls = 0

  private fun scripted(copione: Copione) = ScriptedProvider(real, copione, nextCall = { ++calls }) { null }

  private fun ask(vararg messages: Message) = ChatRequest(model = AiDefaults.GROQ_CHAT, messages = messages.toList())

  private fun answer(copione: Copione, request: ChatRequest): String = runBlocking {
    scripted(copione).stream(request).toList().filterIsInstance<ChatDelta.Text>().joinToString("") { it.text }
  }

  @Test
  fun newCopioniHaveTheirWords() {
    assertEquals(Copione.CODICE, Copione.of("codice"))
    assertEquals(Copione.VARIANTI, Copione.of("varianti"))
    assertEquals(Copione.LINK, Copione.of("link"))
  }

  @Test
  fun codeCopioneSurvivesTheChipCleaning() {
    val raw = answer(Copione.CODICE, ask(Message.User("Ciao Aria")))
    assertEquals(ScriptedProvider.CODE_TEXT, raw)
    assertTrue("due righe vuote fra le funzioni", "    return [[0] * 3 for _ in range(3)]\n\n\ndef prima_riga" in raw)
    assertTrue("il chip in fondo, su una riga da solo", raw.endsWith("\n\n[[apri:Meteo]]"))
    // Lo stesso giro della risposta vera: l'orchestratore toglie i chip, il ripiego di P-60 rimette il codice.
    val (cleaned, chips) = ChipParser.extract(raw, { dev.pampa.pampai.core.assistant.prompt.AriaChips.accepts(it) })
    val repaired = AriaChips.repair(cleaned, raw, chips)
    listOf("np.array([[1, 2]])", "grid[[0]]", "[[0] * 3 for _ in range(3)]").forEach {
      assertTrue("$it nel testo salvato", it in repaired.text)
    }
    assertEquals(listOf(AnswerChip("apri", "Meteo")), repaired.chips)
    val reading = PlainText.reading(repaired.text)
    assertEquals("«Leggi» salta il blocco", 1, reading.codeBlocks)
  }

  @Test
  fun variantsSayWhatTheyRead() {
    val first = answer(Copione.VARIANTI, ask(Message.User("Ciao Aria")))
    assertTrue(first, first.startsWith("Versione: la prima"))
    assertTrue("un blocco di codice da saltare", "```kotlin" in first)

    val shorter = answer(Copione.VARIANTI, ask(Message.User("Ciao Aria\n\nContesto:\n" + AnswerRewrite.SHORTER.line)))
    assertTrue(shorter, shorter.startsWith("Versione: più breve"))

    // La variante di una domanda di prima, rimasta nella storia, non conta: conta solo l'ultima domanda.
    val again = answer(
      Copione.VARIANTI,
      ask(Message.User("Ciao\n\n" + AnswerRewrite.FORMAL.line), Message.Assistant("Prima risposta"), Message.User("Ciao Aria")),
    )
    assertTrue(again, again.startsWith("Versione: di nuovo"))
  }

  @Test
  fun onlyTheLinkCopioneHasLinks() {
    val link = answer(Copione.LINK, ask(Message.User("Ciao Aria")))
    assertTrue("un link Markdown", "](https://" in link)
    assertTrue("un indirizzo nudo", " https://example.org/" in link)
    // Sul Tab si toccano solo i copioni senza link.
    listOf(ScriptedProvider.TEXT, ScriptedProvider.LONG_TEXT, ScriptedProvider.CODE_TEXT, ScriptedProvider.VARIANT_BODY).forEach {
      assertFalse("niente link", "http" in it || "](" in it || "www." in it)
    }
  }
}
