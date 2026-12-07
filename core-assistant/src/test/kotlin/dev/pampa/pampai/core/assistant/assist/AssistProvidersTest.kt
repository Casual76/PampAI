package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.OpenRouterProvider
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import java.io.File
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C2: i fornitori delle domande delle app come li costruisce PampAI in produzione
 * ([AssistExecutor.providersFor]): il `ProviderFactory` vero dell'engine, il client OpenRouter vero
 * ([OpenRouterProvider], spostato su un server HTTP locale) con le riserve `openRouterFallbacks` configurate, la guardia
 * «Solo modelli gratuiti» ([FreeOnlyGuard]) e lo stesso [RuntimeBudgetCoordinator] della chat. Nessuna rete esterna,
 * nessuna chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistProvidersTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val dir = File(context.cacheDir, "assist-providers-${UUID.randomUUID()}").also { it.mkdirs() }
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val server = TinyHttpServer()
  private val bodies = Collections.synchronizedList(mutableListOf<JsonObject>())

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
  private val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") }))
  private val catalogs = ModelCatalogStore(File(dir, "models"))

  /** Il client OpenRouter vero, con l'indirizzo del server locale al posto di quello di OpenRouter. */
  private fun local(client: ChatProvider): ChatProvider {
    if (client is OpenRouterProvider) {
      OpenAiCompatProvider::class.java.getDeclaredField("baseUrl").apply { isAccessible = true }.set(client, server.base)
    }
    return client
  }

  private val factory = ProviderFactory(AiHttp("prova"), keys, settings, "https://example.invalid", "PampAI prove", catalogs, decorate = ::local)

  @After fun close() {
    server.close()
    db.close()
    scope.cancel()
    dir.deleteRecursively()
  }

  private fun answerOk() = server.handle("/chat/completions") { req, r ->
    bodies += Json.parseToJsonElement(String(req.body, Charsets.UTF_8)).jsonObject
    r.begin(200, mapOf("Content-Type" to "text/event-stream"))
    r.write(
      "data: {\"choices\":[{\"delta\":{\"content\":\"Risposta da OpenRouter.\"},\"finish_reason\":null}]}\n\n" +
        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":4,\"total_tokens\":11}}\n\n" +
        "data: [DONE]\n\n",
    )
  }

  private suspend fun setUp(freeOnly: Boolean, catalogue: ModelCatalogue) {
    keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
    keys.markVerified(ProviderId.OPENROUTER, 1L)
    settings.setEnabled(true)
    settings.setChatOrder(listOf(ProviderId.OPENROUTER))
    settings.setChatModel(ProviderId.OPENROUTER, PAID)
    settings.setOpenRouterFallbacks(listOf(FALLBACK))
    settings.setModelStyle(AiModelStyleChoice(freeOnly = freeOnly))
    catalogs.save(ProviderId.OPENROUTER, catalogue)
  }

  /** L'esecutore coi fornitori di produzione e il coordinatore della spesa della chat (anche lui con la guardia). */
  private fun kit(): ExecutorKit {
    val freeOnly = FreeOnlyGuard(settings, catalogs)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = SourceProofValidator.Deny), db, freeOnly)
    return ExecutorKit(context, db, scope, budgets = budgets, providers = {
      AssistExecutor.providersFor(factory, keys, settings.current(), freeOnly)
    })
  }

  private suspend fun outcome(kit: ExecutorKit, sink: RecordingSink): String? = try {
    kit.executor.execute(assistCall(tools = AiAssistRequest.ToolsNone), sink)
    null
  } catch (e: AiAssistException) {
    e.error.code
  }

  @Test
  fun openRouterFallbacksStillAnswer() = runBlocking {
    answerOk()
    setUp(freeOnly = false, catalogue = PAID_ONLY)
    val sink = RecordingSink()
    assertNull("la domanda riesce anche con le riserve di OpenRouter configurate", outcome(kit(), sink))
    assertEquals("Risposta da OpenRouter.", sink.text)
    assertEquals(1, bodies.size)
    assertFalse("nessuna riserva `models` nella richiesta: ${bodies.single()}", bodies.single().containsKey("models"))
    assertEquals(PAID, bodies.single()["model"].toString().trim('"'))
  }

  @Test
  fun freeOnlyBlocksPaidBeforeNetwork() = runBlocking {
    answerOk()
    setUp(freeOnly = true, catalogue = PAID_ONLY)
    assertEquals(AiAssistError.NotReady, outcome(kit(), RecordingSink()))
    assertTrue("nessuna richiesta parte: $bodies", bodies.isEmpty())
  }

  @Test
  fun freeOnlyOffLetsPaidThrough() = runBlocking {
    answerOk()
    setUp(freeOnly = false, catalogue = PAID_ONLY)
    val sink = RecordingSink()
    assertNull(outcome(kit(), sink))
    assertEquals(listOf(PAID), bodies.map { it["model"].toString().trim('"') })
  }

  private companion object {
    const val PAID = "vendor/costoso"
    const val FALLBACK = "vendor/riserva"

    /** Un catalogo senza modelli gratuiti: con «Solo modelli gratuiti» non c'e' niente che possa partire. */
    val PAID_ONLY = ModelCatalogue(listOf(
      ModelInfo(PAID, "Costoso", ModelKind.CHAT, contextWindow = 128_000, maxOutputTokens = 8_000, pricePromptPerM = 3.0, priceCompletionPerM = 15.0),
      ModelInfo(FALLBACK, "Riserva", ModelKind.CHAT, contextWindow = 128_000, maxOutputTokens = 8_000, pricePromptPerM = 1.0, priceCompletionPerM = 2.0),
    ), emptyList())
  }
}
