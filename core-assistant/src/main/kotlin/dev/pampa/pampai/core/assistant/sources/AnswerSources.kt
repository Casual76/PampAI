package dev.pampa.pampai.core.assistant.sources

import dev.antigravity.fluidengine.ai.provider.Citation
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.util.Locale
import kotlin.math.roundToLong

/**
 * F12.pampai.7a (B7, P-41) · Una pagina del web da cui viene la risposta: dalla ricerca del provider (Groq
 * `browser_search`, Gemini `groundingChunks`, OpenRouter `web`), dal ripiego DuckDuckGo, da `leggi_pagina` o da `wikipedia`.
 *
 * [domain] e' quello che si mostra: per un rinvio del grounding di Gemini ([isGroundingRedirect]) e' il dominio pulito preso
 * dal titolo (es. `ansa.it`), mai `vertexaisearch.cloud.google.com`; l'indirizzo vero si risolve solo al tocco.
 */
@Serializable
data class WebSource(
  val url: String,
  val title: String,
  val domain: String,
  val snippet: String? = null,
  val provider: String,
  val isGroundingRedirect: Boolean = false,
)

/**
 * F12.pampai.7a · Un'app da cui viene un pezzo di risposta, apribile a un tocco.
 *
 * - App del ponte: [appPackage] viene **solo** dal catalogo verificato per firma (`MountedCatalog.rawSets`) e [uri], se
 *   c'e', e' un indirizzo F8.12 gia' passato da [SafeSourceUri.deepLink] per quel pacchetto;
 * - fonti di sistema note ([system]): `android.calendar` (l'evento, `content://com.android.calendar/events/<id>`),
 *   `android.clock` (i timer) e `fluidify` (`dev.pampa.fluidify`).
 *
 * Mai un pacchetto scritto dal modello o preso da testo non strutturato.
 */
@Serializable
data class AppSourceRef(
  val appPackage: String? = null,
  val appLabel: String,
  val title: String? = null,
  val uri: String? = null,
  val toolName: String,
  val system: String? = null,
)

/**
 * F12.pampai.7a · Il luogo di una risposta (al piu' uno), per la cartolina della mappa. Coordinate gia' controllate
 * ([SafeSourceUri.validCoordinates]) e arrotondate a cinque decimali; [openUri] e' un indirizzo F8.12 verificato per
 * [appPackage], altrimenti il tocco apre un `geo:` costruito da [SafeSourceUri]. Le coordinate non vanno mai nei log (R7-C2).
 */
@Serializable
data class PlacePin(
  val lat: Double,
  val lon: Double,
  val title: String,
  val subtitle: String? = null,
  val appPackage: String? = null,
  val openUri: String? = null,
)

/** F12.pampai.7a · Le fonti di una risposta come si salvano (`runs.groupsJson`) e si mostrano sotto il testo. */
data class AnswerSourceSet(
  val web: List<WebSource> = emptyList(),
  val apps: List<AppSourceRef> = emptyList(),
  val place: PlacePin? = null,
) {
  val isEmpty: Boolean get() = web.isEmpty() && apps.isEmpty() && place == null

  /** Quante fonti elenca il foglio «Fonti» (web + app). */
  val count: Int get() = web.size + apps.size

  /** Vero se almeno una fonte viene dalla Ricerca Google del grounding di Gemini: il foglio lo dice in fondo. */
  val googleGrounded: Boolean get() = web.any { it.provider == AnswerSources.PROVIDER_GEMINI || it.isGroundingRedirect }

  companion object {
    val EMPTY: AnswerSourceSet = AnswerSourceSet()
  }
}

/**
 * F12.pampai.7a · Le regole delle fonti sotto una risposta: estrazione dai risultati tipizzati degli strumenti, validazione,
 * deduplica, tetti e isolamento. Codice puro di `:core-assistant` (niente Compose, niente mappa).
 */
object AnswerSources {
  const val MAX_WEB: Int = 12
  const val MAX_APPS: Int = 6
  const val MAX_TITLE: Int = 120
  const val MAX_SNIPPET: Int = 280
  const val MAX_LABEL: Int = 60

  const val PROVIDER_GEMINI: String = "gemini"
  const val PROVIDER_DUCKDUCKGO: String = "duckduckgo"
  const val PROVIDER_PAGE: String = "leggi_pagina"
  const val PROVIDER_WIKIPEDIA: String = "wikipedia"

  const val SYSTEM_CALENDAR: String = "android.calendar"
  const val SYSTEM_CLOCK: String = "android.clock"
  const val SYSTEM_FLUIDIFY: String = "fluidify"
  const val FLUIDIFY_PACKAGE: String = "dev.pampa.fluidify"
  const val LOCATION_SOURCE: String = "android.location"
  const val CALENDAR_EVENTS_PREFIX: String = "content://com.android.calendar/events/"

  private const val GROUNDING_HOST = "vertexaisearch.cloud.google.com"
  private const val GROUNDING_PATH = "/grounding-api-redirect/"
  private const val GOOGLE_SEARCH = "Ricerca Google"
  private val CONTROL = Regex("[\\p{Cc}\\p{Cf}]")
  private val SPACES = Regex("\\s+")
  private val DOMAIN_LIKE = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
  private val CALENDAR_EVENT = Regex("^${Regex.escape(CALENDAR_EVENTS_PREFIX)}([1-9][0-9]{0,17})$")

  /** Un testo da mostrare: senza caratteri di controllo o di formato, spazi compattati, al piu' [max] caratteri. */
  fun clean(text: String?, max: Int = MAX_TITLE): String? {
    val flat = text?.replace(CONTROL, " ")?.replace(SPACES, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (flat.length <= max) flat else flat.take(max - 1).trimEnd() + "…"
  }

  /** Vero per un rinvio del grounding di Gemini (`vertexaisearch.cloud.google.com` o `/grounding-api-redirect/…`). */
  fun isGroundingRedirect(url: String?): Boolean {
    val uri = SafeSourceUri.web(url) ?: return false
    val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
    return host == GROUNDING_HOST || uri.path.orEmpty().startsWith(GROUNDING_PATH)
  }

  /** Una fonte web valida (`http`/`https`, senza credenziali o caratteri di controllo, <= 2.048 car.), o `null`. */
  fun web(url: String?, title: String?, snippet: String?, provider: String): WebSource? {
    val address = url?.trim() ?: return null
    val uri = SafeSourceUri.web(address) ?: return null
    val redirect = isGroundingRedirect(address)
    val cleanTitle = clean(title)
    val domain = if (redirect) titleDomain(cleanTitle) ?: GOOGLE_SEARCH else uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.")
    val shownDomain = domain?.takeIf { it.isNotBlank() } ?: return null
    return WebSource(
      url = address,
      title = cleanTitle?.takeUnless { redirect && it.contains(GROUNDING_HOST, ignoreCase = true) } ?: shownDomain,
      domain = shownDomain,
      snippet = clean(snippet, MAX_SNIPPET),
      provider = clean(provider, 32) ?: "web",
      isGroundingRedirect = redirect,
    )
  }

  /** Le fonti della ricerca del provider (`ChatTurn.citations`), nell'ordine dato. */
  fun fromCitations(citations: List<Citation>, provider: String): List<WebSource> =
    citations.mapNotNull { web(it.url, it.title, it.snippet, provider) }

  /** I risultati del ripiego DuckDuckGo (titolo, indirizzo, estratto), senza i rinvii pubblicitari del motore stesso. */
  fun fromSearchResults(results: List<Triple<String, String, String>>): List<WebSource> =
    results.mapNotNull { (title, url, snippet) ->
      val host = SafeSourceUri.web(url)?.host?.lowercase(Locale.ROOT).orEmpty()
      if (host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")) null else web(url, title, snippet, PROVIDER_DUCKDUCKGO)
    }

  /** La chiave di deduplica: host senza `www.`, percorso senza `/` finale, query; schema e frammento non contano. */
  fun key(url: String): String {
    val uri = SafeSourceUri.web(url) ?: return url.trim()
    val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
    val port = if (uri.port == -1) "" else ":${uri.port}"
    val path = uri.encodedPath.orEmpty().trimEnd('/')
    val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
    return host + port + path + query
  }

  /** [existing] + [more] senza doppioni (per [key]), al piu' [MAX_WEB]. */
  fun merge(existing: List<WebSource>, more: List<WebSource>): List<WebSource> {
    val byKey = LinkedHashMap<String, WebSource>()
    (existing + more).forEach { source -> if (byKey.size < MAX_WEB) byKey.putIfAbsent(key(source.url), source) }
    return byKey.values.toList()
  }

  /**
   * Le app da cui viene il risultato di uno strumento. [appPackage] e [appLabel] arrivano solo dal catalogo verificato
   * del ponte (`TracedTool` di un set remoto); senza, contano solo le fonti di sistema note. Un errore non e' una fonte.
   */
  fun appSourcesOf(toolName: String, appPackage: String?, appLabel: String?, result: ToolResultDetails?): List<AppSourceRef> {
    result ?: return emptyList()
    if (result.outcome == ToolOutcome.ERROR) return emptyList()
    val title = titleOf(result)
    if (appPackage != null) {
      if (!SafeSourceUri.isPackageName(appPackage)) return emptyList()
      val label = clean(appLabel, MAX_LABEL) ?: appPackage
      val uris = addressCandidates(result).mapNotNull { SafeSourceUri.deepLink(it, appPackage)?.toString() }.distinct()
      if (uris.isEmpty()) return listOf(AppSourceRef(appPackage, label, title, null, toolName))
      return uris.take(2).map { AppSourceRef(appPackage, label, title, it, toolName) }
    }
    val out = mutableListOf<AppSourceRef>()
    result.entities.firstOrNull { it.source == SYSTEM_CALENDAR && it.type == "event" }
      ?.let { calendarEventUri(it.id) }
      ?.let { out += AppSourceRef(null, "Calendario", title, it, toolName, SYSTEM_CALENDAR) }
    if (result.sources.any { it.id == SYSTEM_CLOCK }) out += AppSourceRef(null, "Orologio", title, null, toolName, SYSTEM_CLOCK)
    val fluidify = result.entities.any { it.source == SYSTEM_FLUIDIFY || (it.source == "spotify" && it.type == "playlist") } ||
      result.sources.any { it.id == SYSTEM_FLUIDIFY }
    if (fluidify) out += AppSourceRef(FLUIDIFY_PACKAGE, "Fluidify", title, null, toolName, SYSTEM_FLUIDIFY)
    return out
  }

  /** `content://com.android.calendar/events/<id>` per un id numerico positivo, o `null`. */
  fun calendarEventUri(id: String?): String? {
    val number = id?.trim()?.takeIf { it.length in 1..18 && it.all(Char::isDigit) && it.first() != '0' } ?: return null
    return CALENDAR_EVENTS_PREFIX + number
  }

  /** L'id dell'evento di un `content://com.android.calendar/events/<id>` scritto esattamente cosi', o `null`. */
  fun calendarEventId(uri: String?): Long? = uri?.let { CALENDAR_EVENT.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull() }

  /**
   * Il luogo di un risultato: coordinate in `data` o `card.fields` (`lat`/`latitude`, `lon`/`lng`/`longitude`), oppure un
   * `geo:lat,lon` fra entita' e fonti (o l'entita' `android.location`/`place` di `posizione`). Validate e arrotondate.
   */
  fun placeOf(toolName: String, appPackage: String?, result: ToolResultDetails?): PlacePin? {
    result ?: return null
    if (result.outcome == ToolOutcome.ERROR) return null
    val card = result.card?.validated()
    val coordinates = coordinatesOf(result.data) ?: coordinatesOf(card?.fields)
      ?: result.entities.firstNotNullOfOrNull { entity ->
        SafeSourceUri.parseGeo(entity.uri) ?: if (entity.source == LOCATION_SOURCE && entity.type == "place") latLon(entity.id) else null
      }
      ?: result.sources.firstNotNullOfOrNull { SafeSourceUri.parseGeo(it.uri) }
      ?: return null
    val (lat, lon) = coordinates
    if (!SafeSourceUri.validCoordinates(lat, lon)) return null
    val title = text(result.data, "title", "name", "nome", "luogo") ?: text(card?.fields, "title", "name", "place")
      ?: if (result.entities.any { it.source == LOCATION_SOURCE }) "La tua posizione" else "Luogo"
    val subtitle = (text(result.data, "address", "indirizzo", "subtitle") ?: text(card?.fields, "address", "subtitle"))
      ?.takeIf { it != title }
    val verifiedPackage = appPackage?.takeIf(SafeSourceUri::isPackageName)
    val openUri = verifiedPackage?.let { pkg -> addressCandidates(result).firstNotNullOfOrNull { SafeSourceUri.deepLink(it, pkg)?.toString() } }
    return PlacePin(round5(lat), round5(lon), title, subtitle, verifiedPackage, openUri)
  }

  /**
   * PA-21 / AI-52 · Cosa una risposta puo' salvare e mostrare: niente dalle domande delle altre app («Dalle app»,
   * [external]); a telefono bloccato ([locked]) solo le pagine web, mai app o luogo.
   */
  fun isolate(set: AnswerSourceSet, external: Boolean, locked: Boolean): AnswerSourceSet = when {
    external -> AnswerSourceSet.EMPTY
    locked -> AnswerSourceSet(web = set.web)
    else -> set
  }

  /**
   * Le fonti rilette dal disco, ricontrollate con le stesse regole di quando sono entrate: una riga rovinata o vecchia
   * perde le voci che non passano, mai la risposta.
   */
  fun revalidate(web: List<WebSource>, apps: List<AppSourceRef>, place: PlacePin?): AnswerSourceSet {
    // Il dominio si ricalcola (dall'indirizzo, o dal titolo per un rinvio di Gemini): quello salvato non conta.
    val checkedWeb = web.mapNotNull { stored -> web(stored.url, stored.title, stored.snippet, stored.provider) }
    val checkedApps = apps.mapNotNull { app ->
      val label = clean(app.appLabel, MAX_LABEL) ?: return@mapNotNull null
      val tool = clean(app.toolName, MAX_LABEL) ?: return@mapNotNull null
      when (app.system) {
        SYSTEM_CALENDAR -> calendarEventId(app.uri)?.let { AppSourceRef(null, label, clean(app.title), app.uri, tool, SYSTEM_CALENDAR) }
        SYSTEM_CLOCK -> AppSourceRef(null, label, clean(app.title), null, tool, SYSTEM_CLOCK)
        SYSTEM_FLUIDIFY -> AppSourceRef(FLUIDIFY_PACKAGE, label, clean(app.title), null, tool, SYSTEM_FLUIDIFY)
        null -> app.appPackage?.takeIf(SafeSourceUri::isPackageName)?.let { pkg ->
          AppSourceRef(pkg, label, clean(app.title), app.uri?.let { SafeSourceUri.deepLink(it, pkg)?.toString() }, tool)
        }
        else -> null
      }
    }
    val checkedPlace = place?.takeIf { SafeSourceUri.validCoordinates(it.lat, it.lon) }?.let { pin ->
      val pkg = pin.appPackage?.takeIf(SafeSourceUri::isPackageName)
      PlacePin(pin.lat, pin.lon, clean(pin.title) ?: "Luogo", clean(pin.subtitle), pkg,
        pkg?.let { p -> pin.openUri?.let { SafeSourceUri.deepLink(it, p)?.toString() } })
    }
    return AnswerSourceSet(merge(emptyList(), checkedWeb), checkedApps.take(MAX_APPS), checkedPlace)
  }

  private fun addressCandidates(result: ToolResultDetails): List<String> = buildList {
    result.card?.validated()?.open?.let(::add)
    result.entities.forEach { entity -> entity.uri?.let(::add) }
    result.sources.forEach { source -> source.uri?.let(::add) }
  }

  private fun titleOf(result: ToolResultDetails): String? =
    text(result.data, "title", "name", "nome") ?: text(result.card?.fields, "title", "name")

  private fun titleDomain(title: String?): String? {
    val candidate = title?.lowercase(Locale.ROOT)?.trim()?.removePrefix("www.") ?: return null
    if (candidate.contains(GROUNDING_HOST)) return null
    return if (DOMAIN_LIKE.matches(candidate)) candidate else clean(title, MAX_LABEL)
  }

  private fun coordinatesOf(obj: JsonObject?): Pair<Double, Double>? {
    obj ?: return null
    val lat = number(obj, "lat", "latitude") ?: return null
    val lon = number(obj, "lon", "lng", "longitude") ?: return null
    return lat to lon
  }

  private fun number(obj: JsonObject, vararg keys: String): Double? =
    keys.firstNotNullOfOrNull { (obj[it] as? JsonPrimitive)?.doubleOrNull }

  private fun text(obj: JsonObject?, vararg keys: String): String? =
    obj?.let { o -> keys.firstNotNullOfOrNull { clean((o[it] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull) } }

  private fun latLon(id: String): Pair<Double, Double>? {
    val parts = id.split(',')
    if (parts.size != 2) return null
    val lat = parts[0].trim().toDoubleOrNull() ?: return null
    val lon = parts[1].trim().toDoubleOrNull() ?: return null
    return lat to lon
  }

  private fun round5(value: Double): Double = (value * 100_000.0).roundToLong() / 100_000.0
}

/**
 * F12.pampai.7a · Le fonti raccolte durante una risposta, da tutti gli strumenti (anche in parallelo nello stesso giro):
 * thread-safe, deduplicate e con i tetti di [AnswerSources]. Vive in [dev.pampa.pampai.core.assistant.tools.PampaiToolContext].
 */
class AnswerSourceCollector {
  private val lock = Any()
  private val web = LinkedHashMap<String, WebSource>()
  private val apps = LinkedHashMap<String, AppSourceRef>()
  private var place: PlacePin? = null

  /** Pagine web gia' validate ([AnswerSources.web]); oltre il tetto o doppie, si ignorano. */
  fun addWeb(sources: List<WebSource>) {
    if (sources.isEmpty()) return
    synchronized(lock) {
      sources.forEach { source -> if (web.size < AnswerSources.MAX_WEB) web.putIfAbsent(AnswerSources.key(source.url), source) }
    }
  }

  /** Le app e il luogo del risultato tipizzato di uno strumento ([appPackage] solo dal catalogo verificato). */
  fun addToolResult(toolName: String, appPackage: String?, appLabel: String?, result: ToolResultDetails?) {
    result ?: return
    val found = AnswerSources.appSourcesOf(toolName, appPackage, appLabel, result)
    val pin = AnswerSources.placeOf(toolName, appPackage, result)
    synchronized(lock) {
      found.forEach { ref ->
        val owner = ref.appPackage ?: ref.system.orEmpty()
        val bare = "$owner|"
        when {
          ref.uri == null && apps.keys.any { it.startsWith(bare) } -> Unit
          apps.size < AnswerSources.MAX_APPS || apps.containsKey(bare) -> {
            // Un indirizzo preciso prende il posto della sola app aperta, se c'era.
            if (ref.uri != null) apps.remove(bare)
            apps.putIfAbsent("$owner|${ref.uri.orEmpty()}", ref)
          }
        }
      }
      if (place == null && pin != null) place = pin
    }
  }

  /** Quello che e' stato raccolto finora, senza isolamento (lo applica chi salva: [AnswerSources.isolate]). */
  fun snapshot(): AnswerSourceSet = synchronized(lock) { AnswerSourceSet(web.values.toList(), apps.values.toList(), place) }
}
