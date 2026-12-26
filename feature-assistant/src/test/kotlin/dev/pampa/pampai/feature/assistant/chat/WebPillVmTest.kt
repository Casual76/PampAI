package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.ChatLeftovers
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6c · Il campo nel `ChatViewModel`: la pillola «Cerca sul web» (C7) arriva alla domanda (`forceWebSearch`, che
 * il nucleo mette solo nel contesto in coda), anche quando la domanda va in coda, e sparisce all'invio; tolta dalla coda
 * torna nel campo. Il ritaglio (P-06) prende il posto dell'allegato. Il colpo `Confirm` all'invio e in coda (C10).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WebPillVmTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() {
    scope.cancel()
    Dispatchers.resetMain()
  }

  private fun working() = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)

  /** Lo stato della chat si legge solo con qualcuno che lo guarda, come la pagina. */
  private fun watched(f: ChatVmFixture) = f.also { scope.launch { it.vm.state.collect {} } }

  /** Il vassoio quando ha [count] allegati: la foto entra da un altro thread, e la pagina lo sa un attimo dopo la consegna. */
  private fun tray(f: ChatVmFixture, count: Int) =
    runBlocking { kotlinx.coroutines.withTimeout(5_000) { f.vm.state.first { it.attachments.size == count } } }.attachments

  @Test fun webPillGoesWithSendAndClears() {
    val f = ChatVmFixture(context)
    f.vm.setWebSearchNext(true)
    assertTrue(runBlocking { f.vm.send("Che tempo fa a Borgo di Prova?") })
    assertTrue("la pillola arriva alla domanda", f.submitted.single().forceWebSearch)
    assertFalse("e sparisce dal campo", f.vm.webSearchNext.value)
    assertTrue(runBlocking { f.vm.send("E domani?") })
    assertFalse("la domanda dopo cerca da sola, come prima", f.submitted.last().forceWebSearch)
  }

  @Test fun webPillTravelsInQueue() {
    val f = watched(ChatVmFixture(context))
    f.runtimeState.value = working()
    f.vm.setWebSearchNext(true)
    assertTrue(runBlocking { f.vm.send("Le ultime notizie inventate") })
    assertTrue("in coda, non partita", f.submitted.isEmpty())
    val queued = f.vm.state.value.queued.single()
    assertTrue("la coda la porta con se'", queued.request?.forceWebSearch == true)
    assertFalse("il campo e' libero", f.vm.webSearchNext.value)
  }

  @Test fun unqueueBringsWebPillBack() {
    val f = watched(ChatVmFixture(context))
    f.runtimeState.value = working()
    f.vm.setWebSearchNext(true)
    assertTrue(runBlocking { f.vm.send("Una domanda in coda") })
    f.vm.field = ComposerState()
    f.vm.unqueue(f.vm.state.value.queued.single())
    assertTrue("tolta dalla coda, la pillola torna", f.vm.webSearchNext.value)
  }

  @Test fun replaceAttachmentKeepsOthers() {
    val f = watched(ChatVmFixture(context))
    val first = File(context.cacheDir, "nota-prova-1.txt").apply { writeText("prima nota inventata") }
    val second = File(context.cacheDir, "nota-prova-2.txt").apply { writeText("seconda nota inventata") }
    assertTrue(runBlocking { f.vm.attachNow(Uri.fromFile(first)) })
    assertTrue(runBlocking { f.vm.attachNow(Uri.fromFile(second)) })
    val before = f.vm.state.value.attachments
    assertEquals(2, before.size)
    val cropped = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "ritaglio", byteArrayOf(1, 2, 3))
    f.vm.replaceAttachment(0, cropped)
    val after = f.vm.state.value.attachments
    assertSame("il ritaglio al suo posto", cropped, after[0])
    assertSame("l'altro resta", before[1], after[1])
    f.vm.replaceAttachment(5, cropped)
    assertEquals("un posto che non c'e' non cambia niente", after, f.vm.state.value.attachments)
  }

  @Test fun confirmOnSendAndOnQueue() {
    val f = ChatVmFixture(context)
    val events = mutableListOf<FluidHapticEvent>()
    scope.launch { f.vm.hapticEvents.collect { events += it } }
    assertTrue(runBlocking { f.vm.send("Prima domanda") })
    assertEquals("l'invio lascia Confirm", 1, events.count { it == FluidHapticEvent.Confirm })
    f.runtimeState.value = working()
    assertTrue(runBlocking { f.vm.send("Seconda, in coda") })
    assertEquals("anche la domanda in coda", 2, events.count { it == FluidHapticEvent.Confirm })
    assertFalse("una domanda vuota non parte e non vibra", runBlocking { f.vm.send("   ") })
    assertEquals(2, events.count { it == FluidHapticEvent.Confirm })
  }

  /** C2 · Aprire un'altra chat o iniziare una nuova conversazione azzera la pillola «Cerca sul web». */
  @Test fun openAndNewChatClearWebPill() {
    val f = watched(ChatVmFixture(context))
    f.vm.open(1L)
    f.vm.setWebSearchNext(true)
    assertTrue(f.vm.webSearchNext.value)
    f.vm.open(2L)
    assertFalse("aprire un'altra chat azzera la pillola", f.vm.webSearchNext.value)
    f.vm.setWebSearchNext(true)
    assertTrue(f.vm.webSearchNext.value)
    f.vm.newConversation()
    assertFalse("nuova chat azzera la pillola", f.vm.webSearchNext.value)
  }

  /** C7 · «Modifica e rinvia» trasmette la pillola «Cerca sul web», la spegne e vibra `Confirm`. */
  @Test fun editAndResendUsesWebPillAndConfirms() {
    val f = watched(ChatVmFixture(context))
    val q1 = ChatVmFixture.question(10L, "Domanda prima", conversationId = 1L)
    f.messages.value = listOf(q1)
    f.vm.open(1L)
    val events = mutableListOf<FluidHapticEvent>()
    scope.launch { f.vm.hapticEvents.collect { events += it } }
    f.vm.setWebSearchNext(true)
    assertTrue(runBlocking { f.vm.editAndResend(q1, "Domanda corretta") })
    assertTrue("editAndResend porta forceWebSearch", f.submitted.single().forceWebSearch)
    assertFalse("e spegne la pillola", f.vm.webSearchNext.value)
    assertEquals("Confirm anche su editAndResend", 1, events.count { it == FluidHapticEvent.Confirm })
  }

  /** C4 · Un allegato avviato prima di un cambio chat non si infila nella chat nuova se termina dopo `open`. */
  @Test fun attachNowDropsResultAfterChatSwitch() {
    val f = watched(ChatVmFixture(context))
    f.vm.open(1L)
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    val slowFile = File(context.cacheDir, "lento-${System.nanoTime()}.txt").apply { writeText("allegato di chat 1") }
    try {
      // Simula cambio chat durante la sospensione IO tramite ContentProvider bloccato o avvio concorrente.
      val uri = Uri.parse("content://pampai.prova.lento/doc")
      SlowProvider.gate = gate
      SlowProvider.file = slowFile
      org.robolectric.Robolectric.setupContentProvider(SlowProvider::class.java, "pampai.prova.lento")
      var attachedResult: Boolean? = null
      val job = scope.launch { attachedResult = f.vm.attachNow(uri) }
      // Aspetta che la lettura IO sia entrata nel provider prima di cambiare chat.
      val deadline = System.currentTimeMillis() + 3_000
      while (!SlowProvider.entered && System.currentTimeMillis() < deadline) Thread.sleep(10)
      assertTrue("la lettura e' partita", SlowProvider.entered)
      f.vm.open(2L)
      gate.complete(Unit)
      runBlocking { job.join() }
      assertEquals("scartato dopo il cambio chat", false, attachedResult)
      assertTrue("chat 2 resta senza allegati della chat 1", f.vm.state.value.attachments.isEmpty())
    } finally {
      SlowProvider.reset()
      slowFile.delete()
    }
  }

  @Test fun cameraDeliveryOutlivesThePageAndArrivesOnce() {
    val f = watched(ChatVmFixture(context))
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    val bytes = byteArrayOf(11, 12, 13)
    val file = AttachmentFiles.newCameraFile(context).apply { writeBytes(bytes) }
    val camera = f.vm.camera
    try {
      SlowProvider.gate = gate
      SlowProvider.file = file
      org.robolectric.Robolectric.setupContentProvider(SlowProvider::class.java, "pampai.prova.lento")
      camera.start(AttachmentFiles.CameraCapture(file, Uri.parse("content://pampai.prova.lento/foto.jpg")))
      val page = scope.launch { camera.result(true); kotlinx.coroutines.awaitCancellation() }
      val job = requireNotNull(camera.delivery?.job)
      val deadline = System.currentTimeMillis() + 3_000
      while (!SlowProvider.entered && System.currentTimeMillis() < deadline) Thread.sleep(10)
      assertTrue(SlowProvider.entered)
      f.vm.onChatHidden(changingConfigurations = true)
      page.cancel()
      f.vm.onChatVisible()
      camera.result(true)
      assertSame(job, camera.delivery?.job)
      assertTrue(ChatLeftovers(context).clearAll())
      assertTrue(file.exists())
      gate.complete(Unit)
      runBlocking { kotlinx.coroutines.withTimeout(5_000) { job.join() } }
      val photo = tray(f, 1).single()
      assertEquals(AttachmentKind.IMAGE, photo.kind)
      assertArrayEquals(bytes, photo.bytes)
      assertFalse(file.exists())
    } finally {
      gate.complete(Unit)
      camera.discard()
      SlowProvider.reset()
    }
  }

  @Test fun trayFilledWhileCameraWasOpenKeepsTheShotForRetry() {
    val f = watched(ChatVmFixture(context))
    val camera = f.vm.camera
    val file = AttachmentFiles.newCameraFile(context).apply { writeBytes(byteArrayOf(3, 5)) }
    camera.start(AttachmentFiles.CameraCapture(file, Uri.fromFile(file)))
    try {
      val other = File(context.cacheDir, "aggiunta.txt").apply { writeText("prova") }
      repeat(5) { assertTrue(runBlocking { f.vm.attachNow(Uri.fromFile(other)) }) }
      camera.result(true)
      assertTrue(file.exists())
      assertEquals(5, f.vm.state.value.attachments.size)
      f.vm.removeAttachment(0)
      camera.retry()
      runBlocking { requireNotNull(camera.delivery?.job).join() }
      assertArrayEquals(byteArrayOf(3, 5), tray(f, 5).last().bytes)
      assertFalse(file.exists())
    } finally {
      camera.discard()
    }
  }

  @Test fun failedCameraReadKeepsTheFileUntilDiscard() {
    val camera = watched(ChatVmFixture(context)).vm.camera
    val file = AttachmentFiles.newCameraFile(context).apply { writeBytes(byteArrayOf(7)) }
    val missing = Uri.fromFile(File(context.cacheDir, "assente.jpg"))
    camera.start(AttachmentFiles.CameraCapture(file, missing))
    camera.result(true)
    runBlocking { requireNotNull(camera.delivery?.job).join() }
    assertTrue(camera.pending)
    assertTrue(ChatLeftovers(context).clearAll())
    assertTrue(file.exists())
    camera.discard()
    assertFalse(file.exists())
    assertFalse(camera.pending)
  }

  class SlowProvider : android.content.ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = if (uri.lastPathSegment == "foto.jpg") "image/jpeg" else "text/plain"
    override fun query(
      uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?,
    ): android.database.Cursor = android.database.MatrixCursor(projection ?: arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)).apply {
      addRow(arrayOf("lento.txt"))
    }
    override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor {
      entered = true
      runBlocking { gate?.await() }
      return android.os.ParcelFileDescriptor.open(requireNotNull(file), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri: Uri, values: android.content.ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
      @Volatile var entered = false
      @Volatile var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
      @Volatile var file: File? = null
      fun reset() { entered = false; gate = null; file = null }
    }
  }
}
