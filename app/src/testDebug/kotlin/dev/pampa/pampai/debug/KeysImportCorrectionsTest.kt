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
    // La verifica, dopo il broadcast: groq non risponde, gemini si verifica lo stesso.
    val verified = runBlocking { KeysImportReceiver.verifyAll(stuck, summary!!.saved, timeoutMillis = 200) }
    assertTrue(verified, verified.contains("groq senza risposta") && verified.contains("gemini verificata"))
  }

  /** Le operazioni sul file guastabili: la cancellazione e lo svuotamento possono fallire. */
  private class StuckFile(private val canTruncate: Boolean) : ImportFileOps {
    override fun delete(file: File): Boolean = false

    override fun truncate(file: File) {
      if (!canTruncate) throw IOException("file bloccato (inventato)")
      file.writeBytes(ByteArray(0))
    }
  }

  /**
   * Il file che non si cancella e non si svuota: l'esito e' un fallimento che dice come toglierlo, e
   * nessuna chiave si carica. Sul codice di prima il risultato della cancellazione non si guardava; la
   * rossa con un file vero non si riproduce su Windows (`File.delete` toglie da sola la sola lettura),
   * quindi la prova guasta le operazioni sul file.
   */
  @Test
  fun `file che non si cancella ne' si svuota - fallimento, niente chiavi`() {
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    val summary = runBlocking { KeysImportReceiver.handle(context, "import", StuckFile(canTruncate = false)) { Tools() } }

    assertFalse(summary.text, summary.ok)
    assertTrue(summary.text, summary.text.contains("rm -f"))
    assertNull(runBlocking { keys.key(ProviderId.GROQ) })
    assertFalse(summary.text, summary.text.contains("chiave-di-prova"))
  }

  /** Il file che non si cancella ma si svuota: la chiave non resta sul disco, e il caricamento va avanti. */
  @Test
  fun `file che non si cancella ma si svuota - si carica`() {
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    val summary = runBlocking { KeysImportReceiver.handle(context, "import", StuckFile(canTruncate = true)) { Tools() } }

    assertTrue(summary.text, summary.ok)
    assertEquals(0L, file.length())
    assertEquals("chiave-di-prova-groq", runBlocking { keys.key(ProviderId.GROQ) })
  }
}
