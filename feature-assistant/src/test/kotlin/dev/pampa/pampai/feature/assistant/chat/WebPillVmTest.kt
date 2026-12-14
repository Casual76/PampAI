package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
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
    assertTrue("la coda la porta con se'", queued.forceWebSearch && queued.asRequest().forceWebSearch)
    assertFalse("il campo e' libero", f.vm.webSearchNext.value)
  }

  @Test fun unqueueBringsWebPillBack() {
    val f = watched(ChatVmFixture(context))
    f.runtimeState.value = working()
    f.vm.setWebSearchNext(true)
    assertTrue(runBlocking { f.vm.send("Una domanda in coda") })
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
}
