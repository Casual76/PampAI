package dev.pampa.pampai.feature.assistant.chat

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import dev.antigravity.fluidengine.media.FluidDeliveryThumbnailPhase
import dev.pampa.pampai.core.assistant.chat.ChatPhotoFiles
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Lo scatto appartiene alla bozza anche quando, ruotando, la pagina e la miniatura si ricreano. */
internal class CameraShot(
  private val scope: CoroutineScope,
  private val saved: SavedStateHandle,
  private val attach: suspend (Uri) -> Boolean,
) {
  private var capture = saved.get<Uri>("camera_uri")?.let { uri ->
    saved.get<String>("camera_path")?.let { AttachmentFiles.CameraCapture(File(it).also(ChatPhotoFiles::keep), uri) }
  }
  val pending get() = capture != null
  var delivery by mutableStateOf<FieldDelivery?>(null)
    private set
  /** Una foto scattata che non è ancora nel campo. Senza consegna la fotocamera non ha risposto, e non blocca la prossima. */
  val held get() = pending && delivery != null

  fun start(shot: AttachmentFiles.CameraCapture) {
    capture = shot
    delivery = null
    saved["camera_uri"] = shot.uri
    saved["camera_path"] = shot.file.absolutePath
  }

  fun result(ok: Boolean) {
    if (delivery != null || !pending) return
    saved.remove<Uri>("camera_uri")
    saved.remove<String>("camera_path")
    if (ok) deliver() else discard()
  }

  fun retry() {
    if (delivery?.state?.phase == FluidDeliveryThumbnailPhase.Failed) deliver()
  }

  private fun deliver() {
    val shot = capture ?: return
    val attempt = FieldDelivery(shot.uri, image = true)
    delivery = attempt
    attempt.job = scope.launch {
      val ok = try { attach(shot.uri) }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { false }
      if (ok) {
        capture = null
        ChatPhotoFiles.finish(shot.file)
      }
      attempt.state.finish(ok)
    }
  }

  fun finished(attempt: FieldDelivery) {
    if (delivery === attempt && !pending) delivery = null
  }

  fun discard() {
    delivery?.job?.cancel()
    delivery = null
    saved.remove<Uri>("camera_uri")
    saved.remove<String>("camera_path")
    capture?.let { ChatPhotoFiles.finish(it.file) }
    capture = null
  }
}
