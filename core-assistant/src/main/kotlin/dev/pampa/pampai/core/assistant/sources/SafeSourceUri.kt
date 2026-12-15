package dev.pampa.pampai.core.assistant.sources

import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * F12.pampai.7a · Le sole regole con cui una fonte sotto una risposta diventa un `Intent`.
 *
 * Tre forme, tre controlli distinti:
 * - **indirizzo di un'app** (F8.12, `FluidAddressTable`): schema proprio dell'app, sintassi RFC 3986 e `android.net.Uri`
 *   concordi, niente credenziali, porte strane o caratteri di controllo (anche decodificati). L'`Intent` e' sempre
 *   `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `setPackage(pacchetto verificato)` + `FLAG_ACTIVITY_NEW_TASK`: il pacchetto lo
 *   decide chi chiama, solo dal catalogo del ponte verificato per firma o dalle fonti di sistema note;
 * - **pagina web**: solo `http`/`https`, stessi limiti di forma;
 * - **luogo**: un `geo:lat,lon` costruito qui da coordinate valide, mai preso cosi' com'e' dal modello o da un'app.
 *
 * Niente Compose, niente engine-ui o engine-map: e' codice puro di `:core-assistant`.
 */
object SafeSourceUri {
  const val MAX_LENGTH: Int = 2_048
  private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.-]{1,31}$")
  private val HOST_PATTERN = Regex(
    "^(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*|\\[[0-9a-fA-F:]+\\])$",
  )
  private val CONTROL_CHARS = Regex("[\\p{Cc}\\p{Cf}]")
  private val PACKAGE_PATTERN = Regex("^[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

  /** Gli schemi che un indirizzo d'app non puo' mai usare: web, file, contenuti, script, telefono, posta, mappe, store. */
  val FORBIDDEN_APP_SCHEMES: Set<String> = setOf(
    "http", "https", "file", "javascript", "content", "data", "intent", "android-app",
    "blob", "about", "vbscript", "tel", "sms", "smsto", "mms", "mailto", "geo", "market",
  )
  private val WEB_SCHEMES = setOf("http", "https")

  /** Un nome di pacchetto Android ben formato (non dice che e' verificato: lo decide il catalogo). */
  fun isPackageName(value: String?): Boolean =
    value != null && value.length <= 255 && PACKAGE_PATTERN.matches(value)

  /** L'indirizzo d'app valido per [verifiedPackage], o `null`. */
  fun deepLink(address: String?, verifiedPackage: String?): Uri? {
    if (!isPackageName(verifiedPackage)) return null
    val uri = checked(address) ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (!SCHEME_PATTERN.matches(scheme) || scheme in FORBIDDEN_APP_SCHEMES) return null
    return uri
  }

  /** La pagina web valida (`http`/`https` con host vero), o `null`. */
  fun web(address: String?): Uri? {
    val uri = checked(address) ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    return uri.takeIf { scheme in WEB_SCHEMES }
  }

  /** Vero se [lat]/[lon] sono coordinate vere: finite, nei limiti, e non la sentinella `0,0` di chi non sa. */
  fun validCoordinates(lat: Double, lon: Double): Boolean =
    lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)

  /** Il `geo:` costruito qui (sei decimali, punto decimale fisso), o `null` se le coordinate non valgono. */
  fun geoUri(lat: Double, lon: Double): String? {
    if (!validCoordinates(lat, lon)) return null
    return "geo:${format(lat)},${format(lon)}?q=${format(lat)},${format(lon)}"
  }

  /** Le coordinate di un `geo:lat,lon[;…][?…]`, se valide; il resto del testo si ignora. */
  fun parseGeo(address: String?): Pair<Double, Double>? {
    val text = address?.trim()?.takeIf { it.length <= MAX_LENGTH } ?: return null
    if (CONTROL_CHARS.containsMatchIn(text)) return null
    if (!text.startsWith("geo:", ignoreCase = true)) return null
    val body = text.substring(4).substringBefore('?').substringBefore(';')
    val parts = body.split(',')
    if (parts.size < 2) return null
    val lat = parts[0].trim().toDoubleOrNull() ?: return null
    val lon = parts[1].trim().toDoubleOrNull() ?: return null
    return (lat to lon).takeIf { validCoordinates(lat, lon) }
  }

  /** `ACTION_VIEW` + `CATEGORY_BROWSABLE` + pacchetto verificato + nuova attivita', solo per un indirizzo d'app valido. */
  fun deepLinkIntent(address: String?, verifiedPackage: String?): Intent? {
    val uri = deepLink(address, verifiedPackage) ?: return null
    return Intent(Intent.ACTION_VIEW, uri)
      .addCategory(Intent.CATEGORY_BROWSABLE)
      .setPackage(verifiedPackage)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  /** Una pagina web nel browser predefinito (nessun pacchetto imposto), solo per `http`/`https` validi. */
  fun webIntent(address: String?): Intent? {
    val uri = web(address) ?: return null
    return Intent(Intent.ACTION_VIEW, uri)
      .addCategory(Intent.CATEGORY_BROWSABLE)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  /** Un luogo nell'app di mappe predefinita, dal `geo:` costruito qui. */
  fun geoIntent(lat: Double, lon: Double): Intent? {
    val geo = geoUri(lat, lon) ?: return null
    return Intent(Intent.ACTION_VIEW, Uri.parse(geo)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  /** Il dominio leggibile di una pagina (`www.` tolto, minuscolo), o `null`. */
  fun domainOf(address: String?): String? =
    web(address)?.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotBlank() }

  /**
   * I controlli comuni: lunghezza, caratteri di controllo (anche decodificati), RFC 3986 e `android.net.Uri` concordi,
   * gerarchico e assoluto, niente credenziali ne' `@` nell'autorita', host valido e porta assente o 1..65535.
   */
  private fun checked(address: String?): Uri? {
    if (address.isNullOrBlank()) return null
    val trimmed = address.trim()
    if (trimmed.length > MAX_LENGTH) return null
    if (CONTROL_CHARS.containsMatchIn(trimmed)) return null

    val javaUri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
    if (!javaUri.isAbsolute || javaUri.isOpaque) return null
    if (javaUri.rawUserInfo != null || javaUri.userInfo != null) return null

    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
    if (!uri.isHierarchical || uri.isRelative) return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (!SCHEME_PATTERN.matches(scheme)) return null

    if (uri.encodedUserInfo != null || uri.userInfo != null) return null
    val encodedAuth = uri.encodedAuthority ?: return null
    if ('@' in encodedAuth) return null

    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    if (!HOST_PATTERN.matches(host)) return null
    if (javaUri.host?.equals(host, ignoreCase = true) != true) return null
    if (!hasValidPort(encodedAuth, uri.port)) return null

    val decodedParts = listOfNotNull(uri.authority, uri.path, uri.query, uri.fragment)
    if (decodedParts.any { CONTROL_CHARS.containsMatchIn(it) }) return null
    return uri.normalizeScheme()
  }

  private fun hasValidPort(encodedAuthority: String, parsedPort: Int): Boolean {
    val portPart = if (encodedAuthority.startsWith("[")) {
      val close = encodedAuthority.indexOf(']')
      if (close < 0) return false
      val rest = encodedAuthority.substring(close + 1)
      if (rest.isEmpty()) null else if (rest.startsWith(":")) rest.substring(1) else return false
    } else {
      val colon = encodedAuthority.indexOf(':')
      if (colon < 0) null else encodedAuthority.substring(colon + 1)
    }
    if (portPart == null) return parsedPort == -1
    if (portPart.isEmpty() || !portPart.all { it in '0'..'9' }) return false
    val port = portPart.toIntOrNull() ?: return false
    return port in 1..65_535 && parsedPort == port
  }

  private fun format(value: Double): String {
    val clean = if (value == 0.0) 0.0 else value
    return String.format(Locale.ROOT, "%.6f", clean)
  }
}
