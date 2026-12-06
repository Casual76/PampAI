package dev.pampa.pampai.debug

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.startup.DataStartup
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il caricatore delle chiavi di prova nel secondo giro della F12.pampai.1a (Sol N11): due operazioni
 * che arrivano insieme non si mescolano, e le chiavi (un DataStore dell'engine, che non dipende da
 * Room) non aspettano l'avvio dei dati. Le chiavi finte non hanno la forma di una chiave vera.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KeysImportOverlapTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = KeysImportReceiver.importFile(context)

  @Before
  fun prepara() {
    file.parentFile?.mkdirs()
    file.delete()
  }

  @After
  fun chiudi() {
    file.delete()
  }

  /**
   * `import` si ferma dopo la prima chiave salvata; intanto arriva `clear`. Prima le due operazioni si
   * mescolavano: `clear` toglieva la prima chiave, poi `import` salvava le altre, e restava meta' delle
   * chiavi. Ora vanno in fila: alla fine ci sono tutte le chiavi del file o nessuna.
   */
  @Test
  fun `import e clear insieme - tutte le chiavi o nessuna`() {
    val stored = ConcurrentHashMap<ProviderId, String>()
    val firstSaved = CompletableDeferred<Unit>()
    val gate = CompletableDeferred<Unit>()
    val tools = object : KeyTools {
      override suspend fun save(provider: ProviderId, key: String?) {
        if (key == null) stored.remove(provider) else stored[provider] = key
        if (key != null && firstSaved.complete(Unit)) gate.await()
      }

      override suspend fun verify(provider: ProviderId): String = "verificata"
    }
    file.writeText("""{"groq": "chiave-di-prova-groq", "gemini": "chiave-di-prova-gemini", "openrouter": "chiave-di-prova-openrouter"}""")

    runBlocking {
      val import = async(Dispatchers.IO) { KeysImportReceiver.handle(context, "import") { tools } }
      withTimeout(5_000) { firstSaved.await() }
      val clear = async(Dispatchers.IO) { KeysImportReceiver.handle(context, "clear") { tools } }
      // Il tempo per finire, se niente la ferma.
      delay(300)
      gate.complete(Unit)
      withTimeout(5_000) {
        import.await()
        clear.await()
      }
    }

    val present = stored.keys.toSet()
    assertTrue("chiavi a meta': $present", present.isEmpty() || present == ProviderId.entries.toSet())
  }

  /**
   * Un `clear` che arriva mentre si verifica la chiave appena salvata. Nel secondo giro aspettava la fine
   * della verifica (che stava dentro la fila); dal terzo (Neon D4) la verifica e' fuori dalla fila e il
   * `clear` la ferma prima di togliere le chiavi: la verifica vecchia non finisce dopo, e l'engine (che
   * verifica la chiave attuale del servizio) non scrive l'esito su una chiave che non c'e' piu'.
   */
  @Test
  fun `clear durante la verifica - la verifica si ferma`() {
    val events = Collections.synchronizedList(mutableListOf<String>())
    val verifying = CompletableDeferred<Unit>()
    val gate = CompletableDeferred<Unit>()
    val tools = object : KeyTools {
      override suspend fun save(provider: ProviderId, key: String?) {
        events += if (key == null) "tolta ${provider.id}" else "salvata ${provider.id}"
      }

      override suspend fun verify(provider: ProviderId): String {
        verifying.complete(Unit)
        gate.await()
        events += "verificata ${provider.id}"
        return "verificata"
      }
    }
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    runBlocking {
      val import = async(Dispatchers.IO) { KeysImportReceiver.process(context, "import", tools = { tools }) }
      withTimeout(5_000) { verifying.await() }
      val clear = async(Dispatchers.IO) { KeysImportReceiver.handle(context, "clear") { tools } }
      delay(300)
      gate.complete(Unit)
      withTimeout(5_000) {
        import.await()
        clear.await()
      }
    }

    assertEquals(listOf("salvata groq") + ProviderId.entries.map { "tolta ${it.id}" }, events.toList())
  }

  /**
   * Terzo giro (la verifica di Neon, D4): un `import` salva la chiave e la verifica resta appesa alla rete
   * (qui per sempre). Intanto arriva un secondo broadcast, con un file nuovo. Prima il secondo aspettava
   * la fine della verifica (fino a 20 secondi) prima di cancellare il file in chiaro e di chiudersi, oltre
   * il tempo che Android concede a un broadcast. Ora sotto la fila restano solo i millisecondi del file e
   * delle chiavi: il secondo cancella subito il file e chiude, e la verifica vecchia si ferma e non finisce
   * dopo il `clear`.
   */
  @Test
  fun `secondo broadcast durante una verifica lenta - subito`() {
    val events = Collections.synchronizedList(mutableListOf<String>())
    val verifying = CompletableDeferred<Unit>()
    val network = CompletableDeferred<Unit>()
    val tools = object : KeyTools {
      override suspend fun save(provider: ProviderId, key: String?) {
        events += if (key == null) "tolta ${provider.id}" else "salvata ${provider.id}"
      }

      override suspend fun verify(provider: ProviderId): String {
        verifying.complete(Unit)
        network.await()
        events += "verificata ${provider.id}"
        return "verificata"
      }
    }
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    runBlocking {
      val import = async(Dispatchers.IO) { KeysImportReceiver.process(context, "import", tools = { tools }, timeoutMillis = 60_000L) }
      withTimeout(5_000) { verifying.await() }
      file.writeText("""{"gemini": "chiave-di-prova-gemini"}""")
      val closed = CompletableDeferred<Unit>()
      val clear = async(Dispatchers.IO) { KeysImportReceiver.process(context, "clear", tools = { tools }, finish = { closed.complete(Unit) }, timeoutMillis = 60_000L) }
      val inTime = withTimeoutOrNull(2_000) { closed.await() } != null
      val erased = !file.exists()
      // La rete risponde (per il codice di prima, che se no resterebbe fermo).
      network.complete(Unit)
      withTimeout(10_000) {
        import.await()
        clear.await()
      }

      assertTrue("il secondo broadcast aspetta la verifica di rete", inTime)
      assertTrue("il file in chiaro resta durante la verifica di rete", erased)
      assertFalse("la verifica vecchia e' finita dopo il clear: $events", "verificata groq" in events)
    }
  }

  /**
   * Le chiavi stanno in un DataStore dell'engine, non in Room: il caricatore non aspetta l'avvio dei
   * dati. Prima lo aspettava, e con un database bloccato non salvava nemmeno le chiavi.
   */
  @Test
  fun `le chiavi non aspettano l'avvio dei dati`() {
    val waits = KeysImportEntryPoint::class.java.methods.filter { DataStartup::class.java.isAssignableFrom(it.returnType) }.map { it.name }

    assertTrue("il caricatore aspetta ancora l'avvio dei dati: $waits", waits.isEmpty())
  }

  /**
   * Quarto giro (terza verifica di Sol, B4): una verifica non cooperativa (ignora la cancellazione
   * finche' non la sblocca la prova) supera `STOP_WAIT_MS`. Il secondo broadcast cancella subito il
   * file in chiaro e chiude con `ok == false` senza scrivere sullo store; un terzo broadcast prima
   * che la verifica finisca riceve lo stesso rifiuto; appena la verifica termina, il broadcast dopo
   * riesce.
   */
  @Test
  fun `verifica non cooperativa - rifiuta scritture finche' non finisce`() {
    val events = Collections.synchronizedList(mutableListOf<String>())
    val verifying = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val tools = object : KeyTools {
      override suspend fun save(provider: ProviderId, key: String?) {
        events += if (key == null) "tolta ${provider.id}" else "salvata ${provider.id}"
      }

      override suspend fun verify(provider: ProviderId): String = withContext(NonCancellable) {
        verifying.complete(Unit)
        release.await()
        events += "verificata ${provider.id}"
        "verificata"
      }
    }
    file.writeText("""{"groq": "chiave-di-prova-groq"}""")

    runBlocking {
      var verifyJob: kotlinx.coroutines.Job? = null
      try {
        verifyJob = KeysImportReceiver.process(context, "import", tools = { tools }, timeoutMillis = 60_000L)
        withTimeout(5_000) { verifying.await() }

        // Secondo broadcast (import) mentre la verifica non cooperativa e' ancora viva.
        file.writeText("""{"gemini": "chiave-di-prova-gemini"}""")
        var secondSummary: KeysImportReceiver.Summary? = null
        val secondFinished = CompletableDeferred<Unit>()
        KeysImportReceiver.process(
          context = context,
          op = "import",
          tools = { tools },
          answer = { secondSummary = it },
          finish = { secondFinished.complete(Unit) },
          timeoutMillis = 60_000L,
          stopWaitMillis = 150L,
        )
        assertTrue("il secondo broadcast non ha chiamato finish()", withTimeoutOrNull(2_000) { secondFinished.await() } != null)
        assertFalse("il file in chiaro doveva essere cancellato subito", file.exists())
        assertFalse("il secondo import doveva essere rifiutato (ok == false): $secondSummary", secondSummary?.ok != false)
        assertFalse("il secondo import non doveva scrivere sullo store: $events", "salvata gemini" in events)

        // Anche una cancellazione del chiamante durante join() non fa perdere traccia del job attivo.
        val cancelledCaller = async(Dispatchers.IO) {
          KeysImportReceiver.process(
            context = context,
            op = "clear",
            tools = { tools },
            timeoutMillis = 60_000L,
            stopWaitMillis = 5_000L,
          )
        }
        delay(80)
        cancelledCaller.cancel()
        runCatching { cancelledCaller.await() }

        // Terzo broadcast (clear) ancora prima che la verifica finisca: la verifica deve restare tracciata.
        var thirdSummary: KeysImportReceiver.Summary? = null
        KeysImportReceiver.process(
          context = context,
          op = "clear",
          tools = { tools },
          answer = { thirdSummary = it },
          timeoutMillis = 60_000L,
          stopWaitMillis = 150L,
        )
        assertFalse("il terzo broadcast doveva ricevere lo stesso rifiuto: $thirdSummary", thirdSummary?.ok != false)
        assertTrue("il terzo clear non doveva toccare lo store: $events", events.none { it.startsWith("tolta ") })

        // La verifica finalmente termina: il quarto broadcast riesce.
        release.complete(Unit)
        withTimeout(5_000) { verifyJob?.join() }

        var fourthSummary: KeysImportReceiver.Summary? = null
        KeysImportReceiver.process(
          context = context,
          op = "clear",
          tools = { tools },
          answer = { fourthSummary = it },
          timeoutMillis = 60_000L,
          stopWaitMillis = 150L,
        )
        assertTrue("dopo la fine della verifica il broadcast doveva riuscire: $fourthSummary", fourthSummary?.ok == true)
        assertTrue("il quarto clear doveva pulire le chiavi: $events", "tolta groq" in events)
      } finally {
        release.complete(Unit)
        withTimeoutOrNull(5_000) { verifyJob?.join() }
      }
    }
  }
}
