package dev.pampa.pampai.core.assistant.sources

import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.tools.web.SafeFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.URI
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * F12.pampai.7a (B7) · La risoluzione al tocco dei rinvii del grounding di Gemini: un salto alla volta, `HEAD` con ripiego
 * `GET` su 405, al piu' cinque salti, il controllo SSRF a ogni salto, e il ripiego sicuro sull'indirizzo originale.
 * Un server HTTP locale di prova; il percorso `/grounding-api-redirect/` lo rende un rinvio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WebSourceResolverTest {

  private val server = TinyHttpServer()
  private val methods = Collections.synchronizedList(mutableListOf<String>())
  private val guarded = Collections.synchronizedList(mutableListOf<String>())

  /** La guardia delle prove: solo il server locale (127.0.0.1), legato all'indirizzo di loopback; altrove rifiuta. */
  private val localOnly: suspend (String) -> InetAddress? = { url ->
    guarded += url
    if (URI(url).host != "127.0.0.1") throw SafeFetch.Refused("fuori dal server di prova")
    InetAddress.getLoopbackAddress()
  }

  private val localRedirect: (String) -> Boolean = { URI(it).path.orEmpty().startsWith("/grounding-api-redirect/") }

  private fun resolver(
    guard: suspend (String) -> InetAddress? = localOnly,
    timeout: Long = 5_000L,
    isRedirect: (String) -> Boolean = localRedirect,
  ) = WebSourceResolver(guard, timeout, WebSourceResolver.MAX_HOPS, isRedirect)

  private fun redirect(path: String, to: String) = server.handle(path) { request, response ->
    methods += "${request.method} $path"
    response.begin(302, mapOf("Location" to to), 0)
  }

  private fun page(path: String) = server.handle(path) { request, response ->
    methods += "${request.method} $path"
    response.begin(200, mapOf("Content-Type" to "text/html"), 0)
  }

  @After fun close() = server.close()

  @Test
  fun followsRedirectsHopByHopWithHead() = runBlocking {
    redirect("/grounding-api-redirect/a", "/salto")
    redirect("/salto", "${server.base}/finale")
    page("/finale")
    val start = "${server.base}/grounding-api-redirect/a"
    assertEquals("${server.base}/finale", resolver().resolve(start))
    assertEquals(listOf("HEAD /grounding-api-redirect/a", "HEAD /salto", "HEAD /finale"), methods.toList())
    assertEquals("la guardia a ogni salto", 3, guarded.size)
  }

  @Test
  fun headNotAllowedFallsBackToGet() = runBlocking {
    server.handle("/grounding-api-redirect/b") { request, response ->
      methods += request.method
      if (request.method == "HEAD") response.begin(405, emptyMap(), 0) else response.begin(302, mapOf("Location" to "/fine"), 0)
    }
    page("/fine")
    assertEquals("${server.base}/fine", resolver().resolve("${server.base}/grounding-api-redirect/b"))
    assertEquals(listOf("HEAD", "GET", "HEAD /fine"), methods.toList())
  }

  @Test
  fun tooManyRedirectsKeepTheOriginal() = runBlocking {
    redirect("/grounding-api-redirect/c", "/r1")
    (1..8).forEach { redirect("/r$it", "/r${it + 1}") }
    val start = "${server.base}/grounding-api-redirect/c"
    assertEquals(start, resolver().resolve(start))
    assertEquals("al piu' sei richieste (cinque salti)", WebSourceResolver.MAX_HOPS + 1, methods.size)
  }

  @Test
  fun realGuardBlocksTheLocalNetwork() = runBlocking {
    val calls = AtomicInteger()
    server.handle("/grounding-api-redirect/d") { _, response -> calls.incrementAndGet(); response.begin(302, mapOf("Location" to "/x"), 0) }
    val start = "${server.base}/grounding-api-redirect/d"
    // La guardia vera (SafeFetch.resolveAndCheck): 127.0.0.1 e' il telefono stesso, non si tocca.
    val withRealGuard = WebSourceResolver({ SafeFetch.resolveAndCheck(it) }, WebSourceResolver.TIMEOUT_MILLIS, WebSourceResolver.MAX_HOPS, localRedirect)
    assertEquals(start, withRealGuard.resolve(start))
    assertEquals("nessuna connessione verso il telefono", 0, calls.get())
  }

  @Test
  fun thirdPartyRedirectPathNeverProbes() = runBlocking {
    val calls = AtomicInteger()
    server.handle("/grounding-api-redirect/spoof") { _, response -> calls.incrementAndGet(); response.begin(302, mapOf("Location" to "/x"), 0) }
    val start = "${server.base}/grounding-api-redirect/spoof"
    // Il costruttore di produzione segue solo `vertexaisearch.cloud.google.com`: mai probing HTTP su host terzi.
    assertEquals(start, WebSourceResolver().resolve(start))
    assertEquals(0, calls.get())
  }

  @Test
  fun redirectCycleStopsEarly() = runBlocking {
    redirect("/grounding-api-redirect/loop", "/b")
    redirect("/b", "/grounding-api-redirect/loop")
    val start = "${server.base}/grounding-api-redirect/loop"
    assertEquals(start, resolver().resolve(start))
    assertEquals("esce al primo ritorno senza consumare 6 hop", 2, methods.size)
  }

  @Test
  fun oversizedLocationHeaderIsRefused() = runBlocking {
    redirect("/grounding-api-redirect/big", "${server.base}/" + "a".repeat(SafeSourceUri.MAX_LENGTH + 10))
    val start = "${server.base}/grounding-api-redirect/big"
    assertEquals(start, resolver().resolve(start))
    assertEquals(1, methods.size)
  }

  @Test
  fun redirectToPrivateNetworkIsStopped() = runBlocking {
    redirect("/grounding-api-redirect/e", "http://10.0.0.1/admin")
    val start = "${server.base}/grounding-api-redirect/e"
    assertEquals(start, resolver().resolve(start))
    assertEquals(listOf(start, "http://10.0.0.1/admin"), guarded.toList())
    assertEquals(listOf("HEAD /grounding-api-redirect/e"), methods.toList())
  }

  @Test
  fun timeoutKeepsTheOriginal() = runBlocking {
    val hold = CountDownLatch(1)
    server.handle("/grounding-api-redirect/f") { _, _ -> hold.await(20, TimeUnit.SECONDS) }
    try {
      val start = "${server.base}/grounding-api-redirect/f"
      val began = System.nanoTime()
      assertEquals(start, resolver(timeout = 400L).resolve(start))
      val millis = (System.nanoTime() - began) / 1_000_000
      assertTrue("si ferma presto: $millis ms", millis < 4_000)
    } finally {
      hold.countDown()
    }
  }

  @Test
  fun cancellationPassesThrough() = runBlocking {
    val hold = CountDownLatch(1)
    val reached = AtomicInteger()
    server.handle("/grounding-api-redirect/g") { _, _ -> reached.incrementAndGet(); hold.await(20, TimeUnit.SECONDS) }
    try {
      val job = async(Dispatchers.IO) { resolver(timeout = 10_000L).resolve("${server.base}/grounding-api-redirect/g") }
      while (reached.get() == 0) yield()
      job.cancel()
      try {
        job.await()
        fail("il foglio chiuso annulla la risoluzione")
      } catch (e: CancellationException) {
        // atteso
      }
    } finally {
      hold.countDown()
    }
  }

  @Test
  fun ordinaryPagesAndBadUrlsNeedNoNetwork() = runBlocking {
    assertEquals("https://www.wikipedia.org/wiki/Firenze", resolver().resolve("https://www.wikipedia.org/wiki/Firenze"))
    assertNull(resolver().resolve("javascript:alert(1)"))
    assertNull(resolver().resolve("https://utente@vertexaisearch.cloud.google.com/grounding-api-redirect/x"))
    assertTrue("nessun salto per le pagine normali", guarded.isEmpty())
  }
}
