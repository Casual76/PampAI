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
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.ConcurrentHashMap

internal const val FROM_APPS_DIAGNOSTICS_TAG = "from-apps-diagnostics"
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
 * Validazione sicura di `entry.pageAddress` per «Apri in `<app>`» (P-14):
 * ammette solo `http`/`https` oppure schemi applicativi leciti (mai `file:`, `javascript:`, `content:`, `data:`,
 * `intent:`, `android-app:`, ecc.) senza caratteri di controllo ne' credenziali, e costruisce sempre un Intent
 * indirizzato esplicitamente a `setPackage(targetPackage)`.
 */
object SafePageAddress {
  private const val MAX_LENGTH = 2_048
  private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.-]{1,31}$")
  private val FORBIDDEN_SCHEMES = setOf(
    "file", "javascript", "content", "data", "intent", "android-app",
    "blob", "about", "vbscript", "tel", "sms", "smsto", "mms", "mailto", "geo", "market",
  )

  fun validate(address: String?, targetPackage: String): Uri? {
    if (address.isNullOrBlank() || targetPackage.isBlank()) return null
    val trimmed = address.trim()
    if (trimmed.length > MAX_LENGTH) return null
    if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null
    val parsed = try {
      URI(trimmed)
    } catch (_: URISyntaxException) {
      return null
    }
    val scheme = parsed.scheme?.lowercase() ?: return null
    if (!SCHEME_PATTERN.matches(scheme) || scheme in FORBIDDEN_SCHEMES) return null
    if (parsed.rawUserInfo != null) return null
    if (parsed.host.isNullOrBlank() && parsed.authority.isNullOrBlank()) return null
    return runCatching { Uri.parse(trimmed) }.getOrNull()?.takeIf { !it.scheme.isNullOrBlank() }
  }

  fun intentFor(address: String?, targetPackage: String): Intent? {
    val uri = validate(address, targetPackage) ?: return null
    return Intent(Intent.ACTION_VIEW, uri)
      .setPackage(targetPackage)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
}
