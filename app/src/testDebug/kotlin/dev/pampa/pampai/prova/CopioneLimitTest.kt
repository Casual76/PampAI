package dev.pampa.pampai.prova

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 10.1) · I copioni del collaudo: `lungo` (circa 4.000 caratteri a pezzi da 12, ogni 15 ms), `limite_breve`
 * (20 s, l'attesa dell'engine), `limite` (75 s, il riprovo di PampAI), `limite_giorno` (sempre il limite del giorno). I
 * copioni del limite contano le chiamate nel `CopioneState`, e il conto riparte a ogni cambio di copione.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CopioneLimitTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val real: ChatProvider = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }
  private val state = CopioneState(context.getSharedPreferences("copione-limite-${System.nanoTime()}", Context.MODE_PRIVATE))
  private val pauses = mutableListOf<Long>()

  private fun scripted(copione: Copione): ChatProvider {
    state.copione = copione
    return ScriptedProvider(real, copione, nextCall = state::nextCall, pause = { pauses += it }) { null }
  }

  private fun ask() = ChatRequest(model = AiDefaults.GROQ_CHAT, messages = listOf(Message.User("Ciao Aria")))

  private fun limitOf(block: () -> Unit): AiError.RateLimited {
    try {
      block()
    } catch (e: AiError.RateLimited) {
      return e
    }
    fail("doveva essere un 429")
    error("irraggiungibile")
  }

  @Test
  fun longArrivesInGroqPieces() = runBlocking {
    val deltas = scripted(Copione.LUNGO).stream(ask()).toList()
    val pieces = deltas.filterIsInstance<ChatDelta.Text>().map { it.text }
    val text = pieces.joinToString("")
    assertEquals(ScriptedProvider.LONG_TEXT, text)
    assertTrue(text.length in 3_900..4_400)
    assertTrue("un elenco", "\n- " in text)
    assertTrue("una tabella", "|---|---|---|" in text)
    assertTrue("un blocco di codice", "```kotlin" in text)
    assertTrue(pieces.dropLast(1).all { it.length == 12 })
    assertTrue(pauses.isNotEmpty() && pauses.all { it == 15L })
  }

  @Test
  fun shortLimitThenAnswer() = runBlocking {
    val provider = scripted(Copione.LIMITE_BREVE)
    val error = limitOf { runBlocking { provider.stream(ask()).toList() } }
    assertEquals(20.0, error.retryAfterSec)
    val failure = AriaFailures.classify(FailureKind.RATE_LIMITED, 20, ProviderId.GROQ, error)
    assertEquals(AriaFailureCase.LIMIT_SHORT, failure.case)
    val second = provider.stream(ask()).toList().filterIsInstance<ChatDelta.Text>().joinToString("") { it.text }
    assertEquals(ScriptedProvider.AFTER_LIMIT_TEXT, second)
  }

  @Test
  fun limitWaitsSeventyFiveThenAnswers() = runBlocking {
    val provider = scripted(Copione.LIMITE)
    val error = limitOf { runBlocking { provider.complete(ask()) } }
    assertEquals(75.0, error.retryAfterSec)
    // Il router (jsonSchema) non conta: la seconda domanda vera e' la risposta.
    provider.complete(ask().copy(jsonSchema = JsonObject(emptyMap())))
    assertEquals(ScriptedProvider.AFTER_LIMIT_TEXT, provider.complete(ask()).message.text)
    assertEquals(2, state.calls)
  }

  @Test
  fun dayLimitIsAlwaysTheDay() = runBlocking {
    val provider = scripted(Copione.LIMITE_GIORNO)
    repeat(3) {
      val error = limitOf { runBlocking { provider.complete(ask()) } }
      val failure = AriaFailures.classify(FailureKind.RATE_LIMITED, null, ProviderId.GROQ, error)
      assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
      assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 minuti. Puoi aspettare, o aggiungere la chiave di un altro servizio.", AriaFailures.text(failure))
    }
  }

  /** Giro 1 · I copioni per il collaudo degli errori: chiave rifiutata (401), rete assente, modello senza chiave. */
  @Test
  fun keyNetworkAndNoKeyScripts() = runBlocking {
    val key = runCatching { scripted(Copione.CHIAVE).complete(ask()) }.exceptionOrNull()
    assertTrue("$key", key is AiError.Unauthorized)
    assertEquals(AriaFailureCase.KEY_REFUSED, AriaFailures.classify(FailureKind.UNAUTHORIZED, null, ProviderId.GROQ, key as AiError).case)
    val network = runCatching { scripted(Copione.RETE).stream(ask()).toList() }.exceptionOrNull()
    assertTrue("$network", network is AiError.Network)
    val none = runCatching { scripted(Copione.SENZA_CHIAVE).complete(ask()) }.exceptionOrNull()
    assertEquals(FailureKind.NO_KEYS, (none as dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure).kind)
    assertTrue("«Apri le chiavi»", AriaFailures.classify(FailureKind.NO_KEYS).offersKeys)
    assertEquals(Copione.SENZA_CHIAVE, Copione.of("senza_chiave"))
    assertEquals(Copione.CHIAVE, Copione.of("chiave"))
    assertEquals(Copione.RETE, Copione.of("rete"))
  }

  @Test
  fun callCounterResetsOnScriptChange() = runBlocking {
    val provider = scripted(Copione.LIMITE)
    limitOf { runBlocking { provider.complete(ask()) } }
    assertEquals(1, state.calls)
    state.copione = Copione.LIMITE_BREVE
    assertEquals(0, state.calls)
    state.copione = Copione.LIMITE
    assertEquals(0, state.calls)
    val again = ScriptedProvider(real, Copione.LIMITE, nextCall = state::nextCall) { null }
    limitOf { runBlocking { again.complete(ask()) } }
    assertEquals(1, state.calls)
  }
}
