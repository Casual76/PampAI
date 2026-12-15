package dev.pampa.pampai.core.assistant.sources

import dev.pampa.pampai.core.assistant.tools.web.SafeFetch
import dev.pampa.pampai.core.assistant.tools.web.USER_AGENT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.7a (B7) · Al tocco su una fonte del grounding di Gemini (`vertexaisearch.cloud.google.com/grounding-api-redirect/…`)
 * trova la pagina vera, per aprirla nel browser al posto del rinvio.
 *
 * Un salto alla volta (`instanceFollowRedirects = false`), `HEAD` con ripiego `GET` su 405/501, al piu' [maxHops] salti e
 * [timeoutMillis] in tutto, il controllo SSRF ([guard], di serie `SafeFetch.resolveAndCheck`) **prima di ogni salto** con
 * la connessione legata all'indirizzo verificato, cancellabile. Se qualcosa non va (rete, tempo, rete locale, troppi salti)
 * torna l'indirizzo originale gia' verificato: si apre il rinvio di Google, mai un indirizzo non controllato.
 * Nessun corpo si scarica e niente si registra nei log.
 */
@Singleton
class WebSourceResolver internal constructor(
  private val guard: suspend (String) -> InetAddress?,
  private val timeoutMillis: Long,
  private val maxHops: Int,
) {
  @Inject constructor() : this({ SafeFetch.resolveAndCheck(it) }, TIMEOUT_MILLIS, MAX_HOPS)

  /**
   * L'indirizzo da aprire per [url]: la pagina finale per un rinvio del grounding, [url] stesso per le altre pagine, `null`
   * se [url] non e' una pagina web valida (allora non si apre niente).
   */
  suspend fun resolve(url: String?): String? {
    val original = url?.trim()?.takeIf { SafeSourceUri.web(it) != null } ?: return null
    if (!AnswerSources.isGroundingRedirect(original)) return original
    val resolved = try {
      withTimeoutOrNull(timeoutMillis) { follow(original) }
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
    var current = start
    repeat(maxHops + 1) {
      currentCoroutineContext().ensureActive()
      val pinned = guard(current)
      val first = hop(current, pinned, "HEAD")
      val (status, location) = if (first.first == 405 || first.first == 501) hop(current, pinned, "GET") else first
      when (status) {
        in 300..399 -> {
          val target = location?.trim()?.takeIf { it.isNotEmpty() } ?: return null
          val next = runCatching { URI(current).resolve(target).toString() }.getOrNull() ?: return null
          if (SafeSourceUri.web(next) == null) return null
          current = next
        }
        in 200..299 -> return current
        // Una pagina arrivata dopo almeno un salto e' la destinazione anche se a HEAD/GET risponde male (401/403/404).
        else -> return current.takeIf { it != start }
      }
    }
    return null
  }

  /** Un salto: lo stato e l'eventuale `Location`, senza leggere il corpo. */
  private suspend fun hop(url: String, pinned: InetAddress?, method: String): Pair<Int, String?> {
    val connection = SafeFetch.openPinnedConnection(URL(url), pinned)
    connection.instanceFollowRedirects = false
    connection.connectTimeout = timeoutMillis.toInt()
    connection.readTimeout = timeoutMillis.toInt()
    connection.useCaches = false
    connection.requestMethod = method
    connection.setRequestProperty("User-Agent", USER_AGENT)
    connection.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
    return try {
      blocking(connection) { connection.responseCode to connection.getHeaderField("Location") }
    } finally {
      connection.disconnect()
    }
  }

  /** [block] (che blocca sul trasporto) su IO; annullato, chiude la connessione da qui per sbloccarlo. */
  private suspend fun <T> blocking(connection: HttpURLConnection, block: () -> T): T = coroutineScope {
    val work = async(Dispatchers.IO) { block() }
    try {
      work.await()
    } catch (e: CancellationException) {
      connection.disconnect()
      throw e
    }
  }

  companion object {
    const val TIMEOUT_MILLIS: Long = 5_000L
    const val MAX_HOPS: Int = 5
  }
}
