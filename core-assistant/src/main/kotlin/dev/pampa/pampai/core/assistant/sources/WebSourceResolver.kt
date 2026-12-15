package dev.pampa.pampai.core.assistant.sources

import dev.pampa.pampai.core.assistant.tools.web.SafeFetch
import dev.pampa.pampai.core.assistant.tools.web.USER_AGENT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.7a (B7) · Al tocco su una fonte del grounding di Gemini (`vertexaisearch.cloud.google.com`) trova la pagina
 * vera, per aprirla nel browser al posto del rinvio.
 *
 * Un salto alla volta (`instanceFollowRedirects = false`), `HEAD` con ripiego `GET` su 405/501, al piu' [maxHops] salti e
 * [timeoutMillis] complessivi (passati come tempo residuo a ogni salto), il controllo SSRF ([guard], di serie
 * `SafeFetch.resolveAndCheck`) **prima di ogni salto** con connessione legata all'indirizzo verificato, blocco di cicli e
 * interruzione su downgrade HTTPS→HTTP, cancellabile su `Dispatchers.IO`. Se qualcosa non va (rete, tempo, rete locale,
 * ciclo, troppi salti) torna l'indirizzo originale gia' verificato: si apre il rinvio di Google, mai un indirizzo non
 * controllato. Nessun corpo si scarica e niente si registra nei log.
 */
@Singleton
class WebSourceResolver internal constructor(
  private val guard: suspend (String) -> InetAddress?,
  private val timeoutMillis: Long,
  private val maxHops: Int,
  private val isRedirect: (String) -> Boolean = AnswerSources::isGroundingRedirect,
) {
  @Inject constructor() : this({ SafeFetch.resolveAndCheck(it) }, TIMEOUT_MILLIS, MAX_HOPS, AnswerSources::isGroundingRedirect)

  /**
   * L'indirizzo da aprire per [url]: la pagina finale per un rinvio del grounding, [url] stesso per le altre pagine, `null`
   * se [url] non e' una pagina web valida (allora non si apre niente).
   */
  suspend fun resolve(url: String?): String? {
    val original = SafeSourceUri.web(url)?.toString() ?: return null
    if (!isRedirect(original)) return original
    val resolved = try {
      withContext(Dispatchers.IO) {
        withTimeoutOrNull(timeoutMillis) { follow(original) }
      }
    } catch (e: CancellationException) {
      // Il foglio chiuso (o la pagina lasciata) ferma la risoluzione: l'annullamento passa sempre.
      currentCoroutineContext().ensureActive()
      null
    } catch (e: Exception) {
      null
    }
    return resolved?.takeIf { SafeSourceUri.web(it) != null } ?: original
  }

  private suspend fun follow(start: String): String? {
    val deadlineNanos = System.nanoTime() + timeoutMillis * 1_000_000L
    val visited = HashSet<String>()
    var current = start
    repeat(maxHops + 1) {
      currentCoroutineContext().ensureActive()
      if (!visited.add(current)) return null
      val remaining = remainingMillis(deadlineNanos)
      if (remaining <= 0) return null
      val pinned = guard(current)
      val first = hop(current, pinned, "HEAD", remaining)
      val (status, location) = if (first.first == 405 || first.first == 501) {
        val retryRemaining = remainingMillis(deadlineNanos)
        if (retryRemaining <= 0) return null
        hop(current, pinned, "GET", retryRemaining)
      } else {
        first
      }
      when (status) {
        in 300..399 -> {
          val target = location?.trim()?.takeIf { it.isNotEmpty() && it.length <= SafeSourceUri.MAX_LENGTH } ?: return null
          val next = runCatching { URI(current).resolve(target).toString() }.getOrNull() ?: return null
          val parsedNext = SafeSourceUri.web(next) ?: return null
          val normalizedNext = parsedNext.toString()
          // Su downgrade HTTPS → HTTP non inseguire mai catene in chiaro: verifica subito SSRF e fermati li'.
          if (current.startsWith("https://", ignoreCase = true) && parsedNext.scheme.equals("http", ignoreCase = true)) {
            guard(normalizedNext)
            return normalizedNext.takeUnless { isRedirect(it) }
          }
          current = normalizedNext
        }
        in 200..299 -> return current
        // Una pagina arrivata dopo almeno un salto e' la destinazione anche se a HEAD/GET risponde male (401/403/404).
        else -> return current.takeIf { it != start }
      }
    }
    return null
  }

  private fun remainingMillis(deadlineNanos: Long): Int =
    ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

  /** Un salto su `Dispatchers.IO`: lo stato e l'eventuale `Location`, senza leggere il corpo e con timeout residuo. */
  private suspend fun hop(url: String, pinned: InetAddress?, method: String, timeoutMs: Int): Pair<Int, String?> {
    val pending = AtomicReference<Socket?>(null)
    val connection = SafeFetch.openPinnedConnection(
      parsed = URL(url),
      pinned = pinned,
      connectTimeoutMillis = timeoutMs,
      onPendingSocket = { pending.set(it) },
    )
    connection.instanceFollowRedirects = false
    connection.connectTimeout = timeoutMs
    connection.readTimeout = timeoutMs
    connection.useCaches = false
    connection.requestMethod = method
    connection.setRequestProperty("User-Agent", USER_AGENT)
    connection.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
    return try {
      blocking(connection, pending) { connection.responseCode to connection.getHeaderField("Location") }
    } finally {
      runCatching { pending.getAndSet(null)?.close() }
      runCatching { connection.disconnect() }
    }
  }

  /** [block] (che blocca sul trasporto) su IO; annullato, chiude socket pendente e connessione per sbloccarlo subito. */
  private suspend fun <T> blocking(
    connection: HttpURLConnection,
    pending: AtomicReference<Socket?>,
    block: () -> T,
  ): T = coroutineScope {
    val work = async(Dispatchers.IO) { block() }
    try {
      work.await()
    } catch (e: CancellationException) {
      runCatching { pending.getAndSet(null)?.close() }
      runCatching { connection.disconnect() }
      throw e
    }
  }

  companion object {
    const val TIMEOUT_MILLIS: Long = 5_000L
    const val MAX_HOPS: Int = 5
  }
}
