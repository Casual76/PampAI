package dev.pampa.pampai.debug

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

/**
 * I difetti del caricatore delle chiavi trovati dalle due critiche della F12.pampai.1a (Sol M5, Opus M5,
 * P10): il file che resta con un'operazione sbagliata o che non si cancella, «caricata» detto anche di
 * un salvataggio fallito, una verifica lenta che ferma gli altri servizi. Ognuna era **rossa** sul
 * codice della .1a (953c704). Le chiavi finte non hanno la forma di una chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KeysImportCorrectionsTest {

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var keys: AiKeyStore

  private val file: File get() = KeysImportReceiver.importFile(context)

  /** Lo store vero, con un salvataggio che fallisce per [failing] e una verifica che dura [verify]. */
  private inner class Tools(
    private val failing: ProviderId? = null,
    private val verify: suspend (ProviderId) -> String = { "verificata" },
  ) : KeyTools {
    override suspend fun save(provider: ProviderId, key: String?) {
      if (provider == failing) throw IOException("archivio delle chiavi pieno (inventato)")
      keys.set(provider, key)
    }

    override suspend fun verify(provider: ProviderId): String = verify.invoke(provider)
  }

  @Before
  fun prepara() {
    val dir = Files.createTempDirectory("chiavi-di-prova").toFile()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai_keys_prova.preferences_pb") }), FakeCipher())
    file.parentFile?.mkdirs()
    file.setWritable(true)
    file.delete()
  }

  @After
  fun chiudi() {
    file.setWritable(true)
    file.delete()
    scope.cancel()
  }

  @Test
  fun `un'operazione sconosciuta, vuota o mancante cancella comunque il file`() {
    val left = mutableListOf<String?>()
    for (op in listOf("esporta", "", null)) {
      file.writeText("""{"groq": "chiave-di-prova-groq"}""")

      val summary = runBlocking { KeysImportReceiver.handle(context, op) { Tools() } }

      assertFalse(summary.text, summary.ok)
      if (file.exists()) left += op
    }
    assertTrue("il file delle chiavi e' rimasto con op = $left", left.isEmpty())
    assertNull(runBlocking { keys.key(ProviderId.GROQ) })
  }

  @Test
  fun `un salvataggio che fallisce per un servizio solo non risulta caricato`() {
    file.writeText("""{"groq": "chiave-di-prova-groq", "gemini": "chiave-di-prova-gemini"}""")

    val summary = runBlocking { KeysImportReceiver.handle(context, "import") { Tools(failing = ProviderId.GEMINI) } }

    val loaded = summary.text.substringAfter("caricate:", "").substringBefore(" · ")
    assertTrue(summary.text, loaded.contains("groq"))
    assertFalse("gemini detto caricato: ${summary.text}", loaded.contains("gemini"))
    assertTrue(summary.text, summary.text.contains("gemini"))
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
    assertEquals("chiave-di-prova-groq", runBlocking { keys.key(ProviderId.GROQ) })
  }

  @Test
  fun `una verifica che non risponde non impedisce di salvare gli altri servizi`() {
    file.writeText("""{"groq": "chiave-di-prova-groq", "gemini": "chiave-di-prova-gemini"}""")
    val stuck = Tools(verify = { provider -> if (provider == ProviderId.GROQ) awaitCancellation() else "verificata" })

    val summary = runBlocking { withTimeoutOrNull(3_000) { KeysImportReceiver.handle(context, "import") { stuck } } }

    assertEquals("chiave-di-prova-gemini", runBlocking { keys.key(ProviderId.GEMINI) })
    assertTrue("il caricatore e' rimasto fermo sulla verifica di groq", summary != null)
  }

  @Test
  fun `se il file non si cancella e non si svuota l'esito e' un fallimento`() {
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")
    assertTrue(file.setReadOnly())

    val summary = runBlocking { KeysImportReceiver.handle(context, "import") { Tools() } }

    assertTrue("il file e' rimasto e l'esito dice ok: ${summary.text}", !file.exists() || !summary.ok)
  }
}
