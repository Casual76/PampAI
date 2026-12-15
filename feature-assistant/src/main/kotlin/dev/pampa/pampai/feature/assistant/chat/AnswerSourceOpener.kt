package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.pampa.pampai.core.assistant.receipts.ReceiptActions
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.feature.assistant.assist.AppMetaCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.7a · Chi apre una fonte sotto la risposta: una ricevuta, un'app, una pagina web, il luogo della cartolina.
 * Torna sempre una frase italiana da mostrare (mai un'eccezione). Di serie e' [ReceiptActions] (Hilt); le prove ne mettono
 * uno finto con [LocalAnswerSourceOpener].
 */
internal interface AnswerSourceOpener {
  suspend fun receipt(receipt: ToolReceipt): String
  suspend fun app(source: AppSourceRef): String
  suspend fun web(source: WebSource): String
  suspend fun place(place: PlacePin): String
}

/** F12.pampai.7a · L'[AnswerSourceOpener] di una prova; null (di serie) usa quello vero dell'app. */
internal val LocalAnswerSourceOpener = staticCompositionLocalOf<AnswerSourceOpener?> { null }

@Composable
internal fun rememberAnswerSourceOpener(): AnswerSourceOpener {
  LocalAnswerSourceOpener.current?.let { return it }
  val context = LocalContext.current.applicationContext
  return remember(context) { ReceiptActionsOpener(context) }
}

/** Il vero, da [ReceiptActions]: preso da Hilt solo al primo tocco (le schermate di prova senza Hilt non lo toccano). */
private class ReceiptActionsOpener(private val context: Context) : AnswerSourceOpener {
  private val actions: ReceiptActions by lazy {
    EntryPointAccessors.fromApplication(context, ReceiptEntryPoint::class.java).receiptActions()
  }

  override suspend fun receipt(receipt: ToolReceipt): String = actions.open(receipt)
  override suspend fun app(source: AppSourceRef): String = actions.openSource(source)
  override suspend fun web(source: WebSource): String = actions.openWeb(source)
  override suspend fun place(place: PlacePin): String = actions.openPlace(place)
}

/** F12.pampai.7a · Le icone vere delle app delle fonti: una cache sola per il processo (il PackageManager e' lento). */
internal object AnswerAppIcons {
  @Volatile private var cache: AppMetaCache? = null

  fun cache(context: Context): AppMetaCache =
    cache ?: synchronized(this) { cache ?: AppMetaCache(context.applicationContext).also { cache = it } }
}

/** L'icona installata di [packageName], letta fuori dal thread principale; null finche' non c'e' (o se non c'e'). */
@Composable
internal fun rememberAppIcon(packageName: String?): ImageBitmap? {
  val context = LocalContext.current.applicationContext
  val icon by produceState<ImageBitmap?>(null, packageName) {
    value = packageName?.takeIf(SafeSourceUri::isPackageName)?.let { pkg ->
      withContext(Dispatchers.IO) { runCatching { AnswerAppIcons.cache(context).resolve(pkg).icon }.getOrNull() }
    }
  }
  return icon
}

/**
 * F12.pampai.7a · L'icona di una fonte: quella vera dell'app ([packageName]) se installata, altrimenti il glifo Fluid
 * [glyph]. Decorativa: il nome dell'app sta sempre nel testo accanto (TalkBack lo legge li').
 */
@Composable
internal fun AnswerSourceIcon(packageName: String?, glyph: ImageVector, size: Dp = 20.dp) {
  val icon = rememberAppIcon(packageName)
  if (icon != null) {
    Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(size).clip(ContinuousCornerShape(FluidRadius.Control)))
  } else {
    FluidIcon(imageVector = glyph, contentDescription = null, size = size, tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
