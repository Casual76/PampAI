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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * Il caricatore delle chiavi di prova (PA-18): il file sparisce sempre, le chiavi arrivano nello
 * store dell'engine come dall'onboarding, e nei registri non c'e' mai un valore.
 *
 * Le chiavi finte non hanno la forma di una chiave vera. L'app di prova e' un'`Application` semplice:
 * il grafo di Hilt (e con lui il database e la rete) qui non serve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KeysImportReceiverTest {

  /** Il Keystore non c'e' sul computer: una cifratura finta ma riconoscibile. */
  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  /** Lo store vero dell'engine, su un file tutto suo; la verifica finta, che conta chi passa. */
  private class Tools(val keys: AiKeyStore, private val verifyAs: String = "verificata") : KeyTools {
    val verified = mutableListOf<ProviderId>()
    override suspend fun save(provider: ProviderId, key: String?) = keys.set(provider, key)
    override suspend fun verify(provider: ProviderId): String = verifyAs.also { verified += provider }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var tools: Tools

  private val file: File get() = KeysImportReceiver.importFile(context)

  @Before
  fun prepara() {
    ShadowLog.reset()
    val dir = Files.createTempDirectory("chiavi-di-prova").toFile()
    val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai_keys_prova.preferences_pb") })
    tools = Tools(AiKeyStore(store, FakeCipher()))
    file.parentFile?.mkdirs()
    file.delete()
  }

  @After
  fun chiudi() = scope.cancel()

  private fun handle(op: String?) = runBlocking { KeysImportReceiver.handle(context, op) { tools } }

  /** Nessun registro, di nessun tag, contiene un pezzo di una chiave finta. */
  private fun assertNoKeyInLogs() {
    ShadowLog.getLogs().forEach { item ->
      assertFalse("chiave nel registro: ${item.tag}", item.msg.orEmpty().contains("chiave-di-prova"))
      assertFalse("chiave in un errore del registro: ${item.tag}", item.throwable?.toString().orEmpty().contains("chiave-di-prova"))
    }
  }

  @Test
  fun `import riuscito - chiavi nello store, file sparito, verifica dopo`() = runBlocking {
    file.writeText("""{"groq": "chiave-di-prova-groq", "gemini": "  chiave-di-prova-gemini  "}""")

    val summary = handle("import")

    assertTrue(summary.text, summary.ok)
    assertFalse("il file e' rimasto", file.exists())
    assertEquals("chiave-di-prova-groq", tools.keys.key(ProviderId.GROQ))
    assertEquals("chiave-di-prova-gemini", tools.keys.key(ProviderId.GEMINI))
    assertNull(tools.keys.key(ProviderId.OPENROUTER))
    // La verifica non e' nel broadcast: la fa il ricevitore dopo, per i servizi salvati.
    assertTrue(tools.verified.isEmpty())
    assertEquals(listOf(ProviderId.GROQ, ProviderId.GEMINI), summary.saved)
    val verified = KeysImportReceiver.verifyAll(tools, summary.saved)
    assertEquals(setOf(ProviderId.GROQ, ProviderId.GEMINI), tools.verified.toSet())
    assertFalse(verified, verified.contains("chiave-di-prova"))
    // Il riassunto che torna ad adb dice quali servizi, non i valori.
    assertTrue(summary.text, summary.text.contains("groq") && summary.text.contains("gemini"))
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
    assertNoKeyInLogs()
  }

  @Test
  fun `import fallito con un JSON rotto - il file sparisce lo stesso e nessuna chiave nei registri`() = runBlocking {
    file.writeText("""{"groq": "chiave-di-prova-groq", "openrouter": "chiave-di-prova-openrouter" """)

    val summary = handle("import")

    assertFalse(summary.text, summary.ok)
    assertFalse("il file e' rimasto", file.exists())
    assertNull(tools.keys.key(ProviderId.GROQ))
    assertNull(tools.keys.key(ProviderId.OPENROUTER))
    assertTrue(tools.verified.isEmpty())
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
    assertNoKeyInLogs()
  }

  @Test
  fun `se lo store non si raggiunge il file sparisce comunque`() {
    file.writeText("""{"openrouter": "chiave-di-prova-openrouter"}""")

    val summary = runBlocking { KeysImportReceiver.handle(context, "import") { error("niente Hilt qui: chiave-di-prova-openrouter") } }

    assertFalse(summary.text, summary.ok)
    assertFalse("il file e' rimasto", file.exists())
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
    assertNoKeyInLogs()
  }

  @Test
  fun `le voci sconosciute o non di testo si ignorano, senza ripeterne il valore`() = runBlocking {
    file.writeText("""{"openrouter": "chiave-di-prova-openrouter", "groq": 42, "servizio-inventato": "chiave-di-prova-altro"}""")

    val summary = handle("import")

    assertTrue(summary.text, summary.ok)
    assertFalse(file.exists())
    assertEquals("chiave-di-prova-openrouter", tools.keys.key(ProviderId.OPENROUTER))
    assertNull(tools.keys.key(ProviderId.GROQ))
    assertEquals(listOf(ProviderId.OPENROUTER), summary.saved)
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
    assertNoKeyInLogs()
  }

  @Test
  fun `senza file l'import non fa niente`() = runBlocking {
    val summary = handle("import")

    assertFalse(summary.text, summary.ok)
    assertTrue(tools.verified.isEmpty())
    assertTrue(tools.keys.currentStates().values.none { it.present })
  }

  @Test
  fun `clear toglie tutte le chiavi`() = runBlocking {
    ProviderId.entries.forEach { tools.keys.set(it, "chiave-di-prova-${it.id}") }
    assertTrue(tools.keys.currentStates().values.all { it.present })

    val summary = handle("clear")

    assertTrue(summary.text, summary.ok)
    assertTrue(tools.keys.currentStates().values.none { it.present })
    ProviderId.entries.forEach { assertNull(tools.keys.key(it)) }
    assertNoKeyInLogs()
  }

  /** Un'operazione sconosciuta non carica niente, e il file si cancella lo stesso (correzioni della .1a). */
  @Test
  fun `un'operazione sconosciuta non carica niente e cancella il file`() = runBlocking {
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    val summary = handle("esporta")

    assertFalse(summary.text, summary.ok)
    assertNull(tools.keys.key(ProviderId.GROQ))
    assertFalse("il file e' rimasto", file.exists())
  }
}
