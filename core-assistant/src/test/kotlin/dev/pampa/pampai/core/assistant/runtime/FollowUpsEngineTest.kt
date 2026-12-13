package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b3 (§ 3.1, § 3.3, § 9.3.3) · Sul motore vero ([AssistantEngine] col servizio finto, come `LongHistoryEngineTest`):
 * nella stessa chat una domanda semplice, una con un allegato e una arrivata da «Condividi» non confermata partono **con lo
 * stesso prompt di sistema**. La riga dei suggerimenti dipende solo da fatti stabili, quindi un allegato a meta' chat non la
 * toglie e non rompe la cache del fornitore. Sulla R36 i suggerimenti sono spenti: la riga non c'e' mai.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FollowUpsEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var db: PampaiDatabase

  @After fun tearDown() {
    scope.cancel()
    runCatching { db.close() }
  }

  @Test fun samePromptWithAttachmentAndShare() = runBlocking {
    context.deleteDatabase("seguiti-prompt.db")
    db = Room.databaseBuilder(context, PampaiDatabase::class.java, "seguiti-prompt.db").build()
    val h = HistoryHarness(context, db, scope)
    val cid = h.newChat()
    h.streamHandler = { listOf(HistoryHarness.text("Risposta inventata numero ${h.streamRequests.size}."), HistoryHarness.finish()) }
    val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "nota-finta.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())
    assertNotNull(h.ask(cid, "Una domanda semplice").answer)
    assertNotNull(h.ask(cid, "Leggi l'allegato") { it.copy(attachments = listOf(doc)) }.answer)
    assertNotNull(h.ask(cid, "Testo condiviso da un'altra app") { it.copy(source = "share", shareConfirmed = false) }.answer)
    assertNotNull(h.ask(cid, "Un'altra domanda semplice").answer)
    val systems = h.streamRequests.map { (it.messages.first() as Message.System).text }
    assertEquals(4, systems.size)
    assertEquals("lo stesso prompt di sistema in tutta la chat", 1, systems.distinct().size)
    assertFalse("sulla R36 la riga non c'e'", PromptBuilder.FOLLOW_UPS_LINE in systems.first())
    assertFalse(FollowUpPolicy.AVAILABLE)
  }
}
