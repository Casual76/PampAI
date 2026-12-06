package dev.pampa.pampai.debug

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * F12.pampai.1b, punto 12 · `op=status` del caricatore delle chiavi: per ogni servizio solo «presente» o «assente», mai un
 * valore; il file rimasto si cancella come con le altre operazioni; e la protezione B4 resta (uno `status` durante una
 * verifica non cooperativa risponde, ma una scrittura subito dopo viene ancora rifiutata). Chiavi finte senza la forma di
 * una chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KeysImportStatusTest {

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  /** Lo store vero dell'engine, come nell'app (`EngineKeyTools`). */
  private class Tools(val keys: AiKeyStore) : KeyTools {
    override suspend fun save(provider: ProviderId, key: String?) = keys.set(provider, key)
    override suspend fun verify(provider: ProviderId): String = "verificata"
    override suspend fun present(provider: ProviderId): Boolean = keys.currentStates()[provider]?.present == true
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var tools: Tools
  private val file: File get() = KeysImportReceiver.importFile(context)

  @Before fun prepara() {
    ShadowLog.reset()
    val dir = Files.createTempDirectory("chiavi-di-prova").toFile()
    tools = Tools(AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai_keys_prova.preferences_pb") }), FakeCipher()))
    file.parentFile?.mkdirs()
    file.delete()
  }

  @After fun chiudi() {
    scope.cancel()
    file.delete()
  }

  private fun handle(op: String) = runBlocking { KeysImportReceiver.handle(context, op) { tools } }

  private fun expected(present: Set<ProviderId>) =
    "chiavi: " + ProviderId.entries.joinToString(", ") { "${it.id} ${if (it in present) "presente" else "assente"}" }

  private fun assertNoKeyAnywhere(text: String) {
    assertFalse(text, text.contains("chiave-di-prova"))
    ShadowLog.getLogs().forEach { assertFalse("chiave nel registro: ${it.tag}", it.msg.orEmpty().contains("chiave-di-prova")) }
  }

  @Test fun `status dice solo presente o assente, mai un valore`() {
    file.writeText("""{"groq": "chiave-di-prova-groq", "openrouter": "chiave-di-prova-openrouter"}""")
    assertTrue(handle("import").ok)

    val summary = handle("status")

    assertTrue(summary.text, summary.ok)
    assertEquals(expected(setOf(ProviderId.GROQ, ProviderId.OPENROUTER)), summary.text)
    assertTrue("status non salva niente da verificare", summary.saved.isEmpty())
    assertNoKeyAnywhere(summary.text)
  }

  @Test fun `status senza chiavi dice tutto assente`() {
    assertEquals(expected(emptySet()), handle("status").text)
  }

  @Test fun `status cancella un file rimasto e non carica niente`() {
    file.writeText("""{"gemini": "chiave-di-prova-gemini"}""")

    val summary = handle("status")

    assertFalse("il file e' rimasto", file.exists())
    assertEquals(expected(emptySet()), summary.text)
    assertNoKeyAnywhere(summary.text)
  }

  @Test fun `status durante una verifica non cooperativa risponde, e le scritture restano rifiutate (B4)`() {
    val stored = ConcurrentHashMap<ProviderId, String>()
    val events = Collections.synchronizedList(mutableListOf<String>())
    val verifying = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val slow = object : KeyTools {
      override suspend fun save(provider: ProviderId, key: String?) {
        if (key == null) stored.remove(provider) else stored[provider] = key
        events += "salvata ${provider.id}"
      }
      override suspend fun verify(provider: ProviderId): String = withContext(NonCancellable) {
        verifying.complete(Unit)
        release.await()
        "verificata"
      }
      override suspend fun present(provider: ProviderId): Boolean = stored.containsKey(provider)
    }
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")
    runBlocking {
      val verification = KeysImportReceiver.process(context, "import", tools = { slow }, timeoutMillis = 60_000L)
      try {
        withTimeout(5_000) { verifying.await() }

        var status: KeysImportReceiver.Summary? = null
        KeysImportReceiver.process(context, "status", tools = { slow }, answer = { status = it }, stopWaitMillis = 150L)
        assertEquals(expected(setOf(ProviderId.GROQ)), status?.text)
        assertTrue("status risponde anche con la verifica in corso", status?.ok == true)

        file.writeText("""{"gemini": "chiave-di-prova-gemini"}""")
        var write: KeysImportReceiver.Summary? = null
        KeysImportReceiver.process(context, "import", tools = { slow }, answer = { write = it }, stopWaitMillis = 150L)
        assertFalse("la scrittura dopo lo status doveva essere rifiutata: $write", write?.ok != false)
        assertFalse("niente scritture durante la verifica: $events", "salvata gemini" in events)
        assertFalse("il file in chiaro doveva sparire", file.exists())
      } finally {
        release.complete(Unit)
        verification?.join()
      }
    }
  }
}
