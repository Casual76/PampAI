package dev.pampa.pampai.feature.assistant.chat

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** La miniatura di una foto allegata. [ratio] si sa subito, cosi' il riquadro nasce gia' largo giusto; [image] arriva dopo. */
@Stable
internal class AttachmentPhoto(val ratio: Float?) {
  var image by mutableStateOf<ImageBitmap?>(null)
  /** Falso se i suoi byte non sono una foto che questo telefono sa leggere. */
  var readable by mutableStateOf(ratio != null)
}

/** La miniatura di [attachment], letta fuori dal filo principale e grande quanto il riquadro alto [tall]. Null se non e' una foto. */
@Composable
internal fun rememberAttachmentPhoto(attachment: PendingAttachment, tall: Dp = FluidComposerAttachmentDefaults.Height): AttachmentPhoto? {
  if (attachment.kind != AttachmentKind.IMAGE) return null
  val height = with(LocalDensity.current) { tall.roundToPx() }
  // Solo le misure scritte in testa al file: i pixel si leggono sotto.
  val photo = remember(attachment) { AttachmentPhoto(photoBounds(attachment.bytes)?.let { (width, tall) -> (width.toFloat() / tall).coerceIn(0.75f, 2f) }) }
  LaunchedEffect(photo, height) {
    if (!photo.readable) return@LaunchedEffect
    photo.image = withContext(Dispatchers.Default) { photoThumbnail(attachment.bytes, height)?.asImageBitmap() }
    photo.readable = photo.image != null
  }
  return photo
}

private fun photoBounds(bytes: ByteArray): Pair<Int, Int>? {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
  return (bounds.outWidth to bounds.outHeight).takeIf { (width, height) -> width > 0 && height > 0 }
}

/** La foto rimpicciolita quanto basta per coprire un riquadro alto [height] px. */
internal fun photoThumbnail(bytes: ByteArray, height: Int): android.graphics.Bitmap? {
  val (wide, tall) = photoBounds(bytes) ?: return null
  var sample = 1
  while (tall / (sample * 2) >= height && wide / (sample * 2) >= height) sample *= 2
  return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) }.getOrNull()
}
