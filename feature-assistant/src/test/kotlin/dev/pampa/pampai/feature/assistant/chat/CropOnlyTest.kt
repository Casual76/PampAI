package dev.pampa.pampai.feature.assistant.chat

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.antigravity.fluidengine.editor.FluidEditorSource
import dev.antigravity.fluidengine.editor.FluidImageEditorState
import dev.antigravity.fluidengine.editor.rememberFluidImageCropperState
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6c (P-06) · Il solo ritaglio di una foto allegata: lo stato di `rememberFluidImageCropperState` e' in modo
 * «solo ritaglio», e «Fine» salva in un file nuovo della cache: l'originale e i byte dell'allegato non si toccano, e quello
 * che torna e' un allegato pronto con lo stesso nome.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CropOnlyTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun jpeg(): ByteArray {
    val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366AA.toInt()) }
    return ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out); out.toByteArray() }
  }

  @Test fun cropExportKeepsTheOriginal() {
    val bytes = jpeg()
    val attachment = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "scontrino di prova", bytes)
    val context = rule.activity
    val source = requireNotNull(AttachmentFiles.cropSource(context, attachment.bytes))
    val original = source.readBytes()
    var cropper: FluidImageEditorState? = null
    rule.setContent { cropper = rememberFluidImageCropperState(FluidEditorSource.uri(Uri.fromFile(source))) }
    rule.waitForIdle()
    val state = requireNotNull(cropper)
    assertTrue("solo ritaglio", state.cropOnly)
    val target = AttachmentFiles.newCropFile(context)
    assertNotEquals("un file nuovo", source.absolutePath, target.absolutePath)
    val cropped = runBlocking { exportCrop(state, attachment, target) }
    assertTrue("il ritaglio e' salvato", target.exists() && target.length() > 0)
    assertArrayEquals("l'originale non si tocca", original, source.readBytes())
    assertArrayEquals("i byte dell'allegato neanche", bytes, attachment.bytes)
    assertEquals(AttachmentKind.IMAGE, cropped.kind)
    assertEquals("scontrino di prova", cropped.name)
    assertArrayEquals(target.readBytes(), cropped.bytes)
  }
}
