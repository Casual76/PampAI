package dev.pampa.pampai.feature.assistant.chat

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.editor.FluidEditorSource
import dev.antigravity.fluidengine.editor.FluidImageEditorState
import dev.antigravity.fluidengine.editor.FluidImageEditorStrings
import dev.antigravity.fluidengine.editor.FluidImageEditorTags
import dev.antigravity.fluidengine.editor.rememberFluidImageCropperState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.ChatLeftovers
import dev.pampa.pampai.core.assistant.chat.ChatPhotoFiles
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6c (P-06) · Il solo ritaglio di una foto allegata: lo stato di `rememberFluidImageCropperState` e' in modo
 * «solo ritaglio», «Fine» salva il ritaglio senza metadati GPS e pulisce i file temporanei lasciando intatto l'originale,
 * e dentro `SessionModalRoot` (come `PampaiRoot`) la conferma di «Annulla» dopo una modifica resta visibile e cliccabile
 * sopra il dialogo del ritaglio (B1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CropOnlyTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun jpegWithGps(): ByteArray {
    val file = File(rule.activity.cacheDir, "gps-src-${System.nanoTime()}.jpg")
    val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366AA.toInt()) }
    file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
    ExifInterface(file.absolutePath).apply {
      setAttribute(ExifInterface.TAG_GPS_LATITUDE, "45/1,27/1,51/1")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "9/1,11/1,24/1")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
      saveAttributes()
    }
    return file.readBytes().also { file.delete() }
  }

  @Test fun cleanupKeepsOnlyThePhotoWaitingForTheCameraResult() {
    val context = rule.activity
    val bytes = jpegWithGps()
    val photo = AttachmentFiles.newCameraFile(context)
    try {
      photo.writeBytes(bytes)
      val old = File(photo.parentFile, "abbandonata.jpg").apply { writeBytes(bytes) }
      assertTrue(ChatLeftovers(context).clearAll())
      assertFalse(old.exists())
      assertArrayEquals(bytes, photo.readBytes())
    } finally {
      ChatPhotoFiles.finish(photo)
    }
    assertFalse(photo.exists())
  }

  @Test fun cropExportKeepsTheOriginal() {
    val bytes = jpegWithGps()
    val attachment = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "scontrino di prova", bytes)
    val context = rule.activity
    val source = requireNotNull(AttachmentFiles.cropSource(context, attachment.bytes))
    try {
      val srcExif = ExifInterface(source.absolutePath)
      assertTrue("sorgente con GPS vero", srcExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null)
      val original = source.readBytes()
      var cropper: FluidImageEditorState? = null
      rule.setContent { cropper = rememberFluidImageCropperState(FluidEditorSource.uri(Uri.fromFile(source))) }
      rule.waitForIdle()
      val state = requireNotNull(cropper)
      assertTrue("solo ritaglio", state.cropOnly)
      rule.runOnIdle { state.rotateLeft() }
      rule.waitForIdle()
      assertTrue("modifica applicata", state.hasChanges)
      val old = File(source.parentFile, "abbandonato.jpg").apply { writeBytes(bytes) }
      assertTrue(ChatLeftovers(context).clearAll())
      assertFalse(old.exists())
      assertTrue("la sorgente resta all'editor", source.exists())
      source.setLastModified(System.currentTimeMillis() - 7_200_000L)
      val target = AttachmentFiles.newCropFile(context)
      assertNotEquals("un file nuovo", source.absolutePath, target.absolutePath)
      assertTrue(ChatLeftovers(context).clearAll())
      val cropped = runBlocking { exportCrop(state, attachment, target) }
      assertFalse("C5: il file temporaneo di export e' ripulito", target.exists())
      assertArrayEquals("l'originale non si tocca", original, source.readBytes())
      assertArrayEquals("i byte dell'allegato neanche", bytes, attachment.bytes)
      assertEquals(AttachmentKind.IMAGE, cropped.kind)
      assertEquals("scontrino di prova", cropped.name)
      assertTrue("il ritaglio ha byte validi", cropped.bytes.isNotEmpty())
      assertFalse("i byte sono cambiati dopo la rotazione", original.contentEquals(cropped.bytes))
      val decoded = requireNotNull(BitmapFactory.decodeByteArray(cropped.bytes, 0, cropped.bytes.size))
      assertEquals("ruotata da 120x80 a 80x120", 80, decoded.width)
      assertEquals("ruotata da 120x80 a 80x120", 120, decoded.height)
      val checkFile = File(context.cacheDir, "gps-check-${System.nanoTime()}.jpg").apply { writeBytes(cropped.bytes) }
      try {
        val outExif = ExifInterface(checkFile.absolutePath)
        assertNull("niente GPS lat nell'export", outExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull("niente GPS lon nell'export", outExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
      } finally {
        checkFile.delete()
      }
    } finally {
      ChatPhotoFiles.finish(source)
    }
  }

  /** B1 · Dentro `SessionModalRoot`, modificare e toccare «Annulla» mostra la conferma sopra il dialogo e permette di uscire. */
  @Test fun cropDialogCancelConfirmWorksInModalRoot() {
    val attachment = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto-prova.jpg", jpegWithGps())
    var open by mutableStateOf(true)
    var croppedCount = 0
    val strings = FluidImageEditorStrings()
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          if (open) {
            CropDialog(
              attachment = attachment,
              onDismiss = { open = false },
              onCropped = { croppedCount++; open = false },
            )
          }
        }
      }
    }
    // Il comando esiste già durante la decodifica su IO, ma finché isReady è falso il tocco non ruota.
    val ready = hasTestTag(FluidImageEditorTags.Rotate) and isEnabled()
    rule.waitUntil(10_000) {
      rule.onAllNodes(ready, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag(FluidImageEditorTags.Rotate, useUnmergedTree = true).assertIsEnabled().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag(FluidImageEditorTags.Reset, useUnmergedTree = true).assertIsEnabled()
    rule.onNodeWithTag(FluidImageEditorTags.Cancel, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.waitUntil(10_000) {
      rule.onAllNodes(hasText(strings.discard), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    rule.waitForIdle()
    rule.onNodeWithText(strings.discard, useUnmergedTree = true).assertIsDisplayed().performClick()
    rule.waitForIdle()
    assertFalse("la conferma di scarto chiude il CropDialog", open)
    assertEquals("nessun ritaglio salvato sullo scarto", 0, croppedCount)
    val leftover = File(rule.activity.cacheDir, "ritagli").listFiles().orEmpty()
    assertTrue("C5: nessuna sorgente orfana in cache/ritagli: ${leftover.map { it.name }}", leftover.isEmpty())
  }

  /**
   * La foto da ritagliare pronta nell'istante peggiore: dopo la composizione che non l'ha ancora vista, prima dei suoi
   * effetti. Con [Dispatchers.Unconfined] la scrittura finisce sempre lì, senza bisogno di una macchina carica. L'effetto
   * nato senza foto non deve cancellarla: l'editor resterebbe per sempre su «Riprova».
   */
  @Test fun cropSourceReadyBeforeEffectsIsKept() {
    val attachment = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto-prova.jpg", jpegWithGps())
    var open by mutableStateOf(true)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        if (open) CropDialog(attachment, io = Dispatchers.Unconfined, onDismiss = { open = false }, onCropped = {})
      }
    }
    rule.waitForIdle()
    val sources = { File(rule.activity.cacheDir, "ritagli").listFiles().orEmpty().map { it.name } }
    assertTrue(ChatLeftovers(rule.activity).clearAll())
    assertEquals("la foto da ritagliare resta finché il ritaglio è aperto: ${sources()}", 1, sources().size)
    rule.runOnIdle { open = false }
    rule.waitForIdle()
    assertEquals("chiuso il ritaglio, la foto temporanea sparisce", emptyList<String>(), sources())
  }

  /** Annullato mentre la foto si sta ancora scrivendo: il file temporaneo appena nato non resta in cache (C5). */
  @Test fun cancelDuringSourceWriteLeavesNoFile() {
    val attachment = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto-prova.jpg", jpegWithGps())
    var open by mutableStateOf(true)
    val writes = ArrayDeque<Runnable>()
    val io = object : CoroutineDispatcher() {
      override fun dispatch(context: CoroutineContext, block: Runnable) { writes += block }
    }
    // La scrittura chiede la cartella della cache: in quel momento il ritaglio si chiude.
    var cancelled = false
    val slow = object : ContextWrapper(rule.activity) {
      override fun getCacheDir(): File {
        if (!cancelled) { cancelled = true; open = false; rule.waitForIdle() }
        return super.getCacheDir()
      }
    }
    rule.setContent {
      CompositionLocalProvider(LocalContext provides slow) {
        if (open) CropDialog(attachment, io = io, onDismiss = { open = false }, onCropped = {})
      }
    }
    rule.waitForIdle()
    rule.runOnUiThread { writes.removeFirst().run() }
    rule.waitForIdle()
    assertTrue("il ritaglio si è chiuso durante la scrittura", cancelled)
    assertEquals("nessuna foto orfana", emptyList<String>(), File(rule.activity.cacheDir, "ritagli").listFiles().orEmpty().map { it.name })
  }
}
