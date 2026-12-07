package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import java.util.concurrent.ConcurrentHashMap

internal const val FROM_APPS_DIAGNOSTICS_TAG = "from-apps-diagnostics"
internal const val FROM_APPS_ERROR_TAG = "from-apps-error"
internal const val ASSIST_APPS_ERROR_TAG = "assist-apps-error"
internal const val USAGE_ERROR_TAG = "usage-error"
internal const val USAGE_SPEND_CAP_WARNING_TAG = "usage-spend-cap-warning"
internal const val USAGE_SPEND_CAP_BLOCKED_TAG = "usage-spend-cap-blocked"

/** Metadati di un'app risolti fuori dal thread UI (cache in memoria con fallback sicuro). */
data class AppMeta(
  val packageName: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val installed: Boolean = false,
)

/**
 * Risolve nome e icona delle app da `PackageManager` su `Dispatchers.IO`, tenendo una cache in memoria
 * (nessuna lettura sincrona dal thread UI, mai eccezioni se l'app non e' installata).
 */
internal class AppMetaCache(
  private val context: Context,
  private val policy: AiAssistPolicy = AiAssistPolicy(devBuild = true),
) {
  private val cache = ConcurrentHashMap<String, AppMeta>()

  fun resolve(packageName: String, fallbackName: String? = null): AppMeta =
    cache.computeIfAbsent(packageName) { load(packageName, fallbackName) }

  fun isInstalled(packageName: String): Boolean =
    runCatching { context.packageManager.getApplicationInfo(packageName, 0); true }.getOrDefault(false)

  private fun load(packageName: String, fallbackName: String?): AppMeta {
    val pm = context.packageManager
    val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
    val installedLabel = info?.let {
      runCatching { pm.getApplicationLabel(it).toString().takeIf { l -> l.isNotBlank() && l != packageName } }.getOrNull()
    }
    val label = installedLabel
      ?: fallbackName?.takeIf { it.isNotBlank() }
      ?: policy.entryFor(packageName)?.name
      ?: knownPolicyName(packageName)
      ?: ProfileFieldLabels.knownAppLabel(packageName)
      ?: packageName
    val icon = info?.let {
      runCatching { pm.getApplicationIcon(it).toSmallImageBitmap(ICON_PX) }.getOrNull()
    }
    return AppMeta(packageName = packageName, label = label, icon = icon, installed = info != null)
  }

  private fun Drawable.toSmallImageBitmap(sizePx: Int): ImageBitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    return bmp.asImageBitmap()
  }

  companion object {
    private const val ICON_PX = 96

    /** Risolve un nome leggibile senza chiamare `PackageManager` (usato anche nei consumi per app). */
    fun knownPolicyName(packageName: String): String? {
      val base = AiAssistPolicy.DEV_SUFFIXES.firstNotNullOfOrNull { suffix ->
        packageName.takeIf { it.endsWith(suffix) }?.removeSuffix(suffix)
      } ?: packageName
      return AiAssistPolicy.DEFAULT[base]?.name ?: ProfileFieldLabels.knownAppLabel(packageName)
    }
  }
}

/**
 * Validazione sicura di `entry.pageAddress` per «Apri in `<app>`» (P-14, K11):
 * convalida sullo **stesso `android.net.Uri`** usato per l'`Intent` (`scheme` consentito, `host` valido e non vuoto,
 * `userInfo == null`, porta assente o in `1..65535`, nessun carattere di controllo/formato nemmeno dopo decode di
 * authority/path/query/fragment), e costruisce sempre un Intent `ACTION_VIEW` + `CATEGORY_BROWSABLE` confinato
 * esplicitamente con `setPackage(targetPackage)`.
 */
object SafePageAddress {
  private const val MAX_LENGTH = 2_048
  private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.-]{1,31}$")
  private val HOST_PATTERN = Regex("^(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*|\\[[0-9a-fA-F:]+\\])$")
  private val CONTROL_CHARS = Regex("[\\p{Cc}\\p{Cf}]")
  private val FORBIDDEN_SCHEMES = setOf(
    "http", "file", "javascript", "content", "data", "intent", "android-app",
    "blob", "about", "vbscript", "tel", "sms", "smsto", "mms", "mailto", "geo", "market",
  )

  fun validate(address: String?, targetPackage: String): Uri? {
    if (address.isNullOrBlank() || targetPackage.isBlank()) return null
    val trimmed = address.trim()
    if (trimmed.length > MAX_LENGTH) return null
    if (CONTROL_CHARS.containsMatchIn(trimmed)) return null

    // Verifica sintassi RFC 3986 (rifiuta spazi letterali nel path e IPv6 malformati come `[:::]`, Sol #5),
    // mantenendo poi tutti i controlli sullo stesso `android.net.Uri` usato per l'Intent.
    val javaUri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
    if (!javaUri.isAbsolute || javaUri.isOpaque) return null
    if (javaUri.rawUserInfo != null || javaUri.userInfo != null) return null

    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
    if (!uri.isHierarchical || uri.isRelative) return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (!SCHEME_PATTERN.matches(scheme) || scheme in FORBIDDEN_SCHEMES) return null

    if (uri.encodedUserInfo != null || uri.userInfo != null) return null
    val encodedAuth = uri.encodedAuthority ?: return null
    if ('@' in encodedAuth) return null

    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    if (!HOST_PATTERN.matches(host)) return null
    if (javaUri.host?.equals(host, ignoreCase = true) != true) return null

    if (!hasValidPort(encodedAuth, uri.port)) return null

    // Controlla caratteri di controllo e formato anche sui componenti decodificati (es. %0A, %0D, %00).
    val decodedParts = listOfNotNull(uri.authority, uri.path, uri.query, uri.fragment)
    if (decodedParts.any { CONTROL_CHARS.containsMatchIn(it) }) return null

    return uri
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

  fun intentFor(uri: Uri, targetPackage: String): Intent? {
    val checked = validate(uri.toString(), targetPackage) ?: return null
    return Intent(Intent.ACTION_VIEW, checked)
      .addCategory(Intent.CATEGORY_BROWSABLE)
      .setPackage(targetPackage)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  fun intentFor(address: String?, targetPackage: String): Intent? {
    val uri = validate(address, targetPackage) ?: return null
    return Intent(Intent.ACTION_VIEW, uri)
      .addCategory(Intent.CATEGORY_BROWSABLE)
      .setPackage(targetPackage)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
}
