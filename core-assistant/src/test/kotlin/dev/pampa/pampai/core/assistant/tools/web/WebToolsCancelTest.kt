package dev.pampa.pampai.core.assistant.tools.web

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.net.InetAddress
import java.net.URI
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C13: i cinque strumenti web si fermano quando la domanda si ferma. L'annullamento arriva come
 * `CancellationException` (mai come «pagina non raggiungibile»), chiude subito il trasporto anche con il server che tace,
 * e dopo la chiusura non parte nessun'altra richiesta. I controlli contro le richieste verso la rete di casa
 * ([SafeFetch.check] a ogni salto, niente redirect automatici, al piu' [MAX_REDIRECTS]) restano quelli di prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WebToolsCancelTest {

  private val server = TinyHttpServer()
  private val http = mockk<AiHttp>()
  private val ctx = mockk<PampaiToolContext>(relaxed = true).also { c ->
    every { c.http } returns http
    every { c.provider } returns null
    every { c.webSearchViaProvider } returns false
  }

  @After fun close() = server.close()

  private fun args(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) })

  /** Fa partire [tool], aspetta [started], annulla e dice cosa e' uscito dal tool e in quanti millisecondi. */
  private suspend fun cancelWhileRunning(tool: AiTool<PampaiToolContext>, args: JsonObject, started: suspend () -> Unit): Pair<Any?, Long> =
    kotlinx.coroutines.coroutineScope {
      val outcome = AtomicReference<Any?>()
      val job = launch(Dispatchers.Default) {
        try {
          outcome.set(tool.run(args, ctx))
        } catch (e: CancellationException) {
          outcome.set(e)
          throw e
        }
      }
      withTimeout(10_000) { started() }
      val t0 = System.nanoTime()
      withTimeout(5_000) { job.cancelAndJoin() }
      outcome.get() to (System.nanoTime() - t0) / 1_000_000
    }

  @Test
  fun leggiPaginaCancelsBlockedFetch() = runBlocking {
    val calls = AtomicInteger()
    val hold = CountDownLatch(1)
    // Una pagina lenta: le intestazioni e un pezzo di corpo, poi il server tace (la lettura del corpo resta ferma).
    server.handle("/lenta") { _, r ->
      calls.incrementAndGet()
      r.begin(200, mapOf("Content-Type" to "text/html; charset=utf-8"))
      r.write("<html><head><title>Lenta</title></head><body><article>Inizio")
      hold.await(30, TimeUnit.SECONDS)
    }
    try {
      val tool = LeggiPaginaTool { url -> SafeFetch.fetch(url) { } }
      val (outcome, millis) = cancelWhileRunning(tool, args("url" to "${server.base}/lenta")) { while (calls.get() == 0) yield() }
      assertTrue("l'annullamento passa intatto, non diventa un errore del tool: $outcome", outcome is CancellationException)
      assertTrue("il trasporto si chiude subito: $millis ms", millis < 3_000)
      delay(500)
      assertEquals("nessun seguito dopo la chiusura", 1, calls.get())
    } finally {
      hold.countDown()
    }
  }

  @Test
  fun webToolsRethrowCancellation() = runBlocking {
    val entered = AtomicReference(CompletableDeferred<Unit>())
    coEvery { http.getJson(any(), any()) } coAnswers {
      entered.get().complete(Unit)
      awaitCancellation()
    }
    val jsonTools = listOf(
      WikipediaTool() to args("voce" to "Pisa"),
      DefinizioneTool() to args("parola" to "casa"),
      ValutaTool() to args("importo" to "10", "da" to "EUR", "a" to "USD"),
    )
    jsonTools.forEach { (tool, a) ->
      entered.set(CompletableDeferred())
      val (outcome, _) = cancelWhileRunning(tool, a) { entered.get().await() }
      assertTrue("${tool.name}: $outcome", outcome is CancellationException)
    }
    val fetching = CompletableDeferred<Unit>()
    val search = CercaWebTool { fetching.complete(Unit); awaitCancellation() }
    val (outcome, _) = cancelWhileRunning(search, args("domanda" to "meteo Pisa")) { fetching.await() }
    assertTrue("cerca_web: $outcome", outcome is CancellationException)
  }

  @Test
  fun safeFetchKeepsSsrfChecks() = runBlocking {
    val calls = AtomicInteger()
    server.handle("/locale") { _, r ->
      calls.incrementAndGet()
      r.reply(200, "{}")
    }
    try {
      SafeFetch.document("${server.base}/locale")
      fail("un indirizzo del telefono non si legge")
    } catch (e: SafeFetch.Refused) {
      // atteso
    }
    assertEquals("rifiutato prima di aprire la connessione", 0, calls.get())

    // Il controllo vale a ogni salto: un redirect verso la rete di casa si ferma li'.
    server.handle("/salto") { _, r ->
      calls.incrementAndGet()
      r.begin(302, mapOf("Location" to "/salto2"), 0)
    }
    server.handle("/salto2") { _, r ->
      calls.incrementAndGet()
      r.begin(302, mapOf("Location" to "http://10.0.0.1/admin"), 0)
    }
    val seen = Collections.synchronizedList(mutableListOf<String>())
    try {
      SafeFetch.fetch("${server.base}/salto") { url ->
        seen += url
        if (URI(url).host != "127.0.0.1") throw SafeFetch.Refused("rete di casa")
      }
      fail("il redirect verso la rete di casa non si segue")
    } catch (e: SafeFetch.Refused) {
      // atteso
    }
    assertEquals(listOf("${server.base}/salto", "${server.base}/salto2", "http://10.0.0.1/admin"), seen.toList())
    assertEquals(2, calls.get())

    // Al piu' MAX_REDIRECTS salti.
    calls.set(0)
    server.handle("/giro") { _, r ->
      calls.incrementAndGet()
      r.begin(302, mapOf("Location" to "/giro"), 0)
    }
    try {
      SafeFetch.fetch("${server.base}/giro") { }
      fail("troppi redirect")
    } catch (e: SafeFetch.Refused) {
      assertEquals("troppi redirect", e.message)
    }
    assertEquals(6, calls.get())
  }

  @Test
  fun safeFetchReadsAndParses() = runBlocking {
    server.handle("/pagina") { _, r ->
      val body = "<html><head><title>Titolo di prova</title></head><body><article>Testo dell'articolo di prova.</article></body></html>"
      val bytes = body.toByteArray(Charsets.UTF_8)
      r.begin(200, mapOf("Content-Type" to "text/html; charset=utf-8"), bytes.size.toLong())
      r.write(body)
    }
    val doc = SafeFetch.fetch("${server.base}/pagina") { }
    assertEquals("Titolo di prova", doc.title())
    val output: ToolOutput = LeggiPaginaTool { url -> SafeFetch.fetch(url) { } }.run(args("url" to "${server.base}/pagina"), ctx)
    assertTrue(output.text, output.text.contains("Testo dell'articolo di prova."))
    server.handle("/rotta") { _, r -> r.reply(500, "{}") }
    val broken = LeggiPaginaTool { url -> SafeFetch.fetch(url) { } }.run(args("url" to "${server.base}/rotta"), ctx)
    assertTrue(broken.text, broken.text.contains("500"))
  }

  /** C13: la connessione usa davvero l'InetAddress verificato (host inesistente in DNS risolto su 127.0.0.1). */
  @Test
  fun safeFetchPinsVerifiedAddress() = runBlocking {
    server.handle("/pinned") { _, r ->
      val body = "<html><head><title>Pinned</title></head><body><article>Connessione vincolata.</article></body></html>"
      val bytes = body.toByteArray(Charsets.UTF_8)
      r.begin(200, mapOf("Content-Type" to "text/html; charset=utf-8"), bytes.size.toLong())
      r.write(body)
    }
    val port = URI(server.base).port
    val doc = SafeFetch.fetchResolved("http://pub.example.invalid:$port/pinned") { InetAddress.getByName("127.0.0.1") }
    assertEquals("Pinned", doc.title())
  }

  /** C13: l'annullamento durante una risoluzione DNS bloccata torna subito senza aspettare il thread del resolver. */
  @Test
  fun safeFetchCancelsBlockedDns() = runBlocking {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    try {
      val outcome = AtomicReference<Any?>()
      val job = launch(Dispatchers.Default) {
        try {
          SafeFetch.resolveAndCheck("https://lento.example.invalid/") {
            entered.countDown()
            release.await(30, TimeUnit.SECONDS)
            listOf(InetAddress.getByName("93.184.216.34"))
          }
        } catch (e: CancellationException) {
          outcome.set(e)
          throw e
        }
      }
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      val t0 = System.nanoTime()
      withTimeout(2_000) { job.cancelAndJoin() }
      val ms = (System.nanoTime() - t0) / 1_000_000
      assertTrue("attesa DNS non annullata subito: $ms ms", ms < 1_500)
      assertTrue("esito: ${outcome.get()}", outcome.get() is CancellationException)
    } finally {
      release.countDown()
    }
  }

  /** C13: una risposta gzip corrotta fallisce pulitamente chiudendo lo stream grezzo. */
  @Test
  fun safeFetchBadGzipClosesCleanly() = runBlocking {
    server.handle("/badgzip") { _, r ->
      val junk = byteArrayOf(0x01, 0x02, 0x03, 0x04)
      r.begin(200, mapOf("Content-Type" to "text/html; charset=utf-8", "Content-Encoding" to "gzip"), junk.size.toLong())
      r.write(String(junk, Charsets.ISO_8859_1))
    }
    try {
      SafeFetch.fetch("${server.base}/badgzip") { }
      fail("gzip corrotto deve fallire")
    } catch (e: Exception) {
      assertTrue("non deve essere Refused: $e", e !is SafeFetch.Refused)
    }
  }
}
