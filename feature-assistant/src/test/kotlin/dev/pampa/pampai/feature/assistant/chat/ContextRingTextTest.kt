package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le parole dell'anello (pop-up e TalkBack) e quando l'anello c'e'. */
class ContextRingTextTest {

  private val million = 1_048_576

  @Test fun `il pop-up dice il numero, e se e' una stima`() {
    val measured = ContextEstimate(13_000, million, measured = true)
    val estimate = ContextEstimate(7_900, million)
    assertEquals("Contesto usato", ContextRingText.title(measured))
    assertEquals("13k di 1M token", ContextRingText.amount(measured))
    assertEquals("Contesto stimato", ContextRingText.title(estimate))
    assertEquals("7,9k di 1M token", ContextRingText.amount(estimate))
    assertEquals("2,4k token", ContextRingText.amount(ContextEstimate(2_400, null)))
    assertEquals("4,4k token", ContextRingText.amount(ContextEstimate(4_400, null, measured = true)))
    assertTrue(ContextRingText.detail(ContextEstimate(2_400, null)).contains("anello resta vuoto"))
    assertTrue(ContextRingText.detail(ContextEstimate(900, 1_000)).contains("nuova chat"))
  }

  @Test fun `TalkBack legge quota e finestra a parole`() {
    assertEquals("Contesto: 1% di 1 milione", ContextRingText.spoken(ContextEstimate(13_000, million, measured = true)))
    assertEquals("Contesto stimato: meno dell'1% di 1 milione", ContextRingText.spoken(ContextEstimate(7_900, million)))
    assertEquals("Contesto: 10% di 131 mila", ContextRingText.spoken(ContextEstimate(13_000, 131_072, measured = true)))
    assertEquals("Contesto: finestra del modello non nota", ContextRingText.spoken(ContextEstimate(2_400, null)))
    assertEquals("2 milioni", ContextRingText.spokenNumber(2_000_000))
    assertEquals("1,2 milioni", ContextRingText.spokenNumber(1_234_567))
    assertEquals("mille", ContextRingText.spokenNumber(1_000))
    assertEquals("950", ContextRingText.spokenNumber(950))
  }

  @Test fun `su una chat vuota senza allegati l'anello non c'e'`() {
    val context = ContextEstimate(2_400, million)
    assertNull(contextForRing(ChatUiState(context = context, settings = AiSettings(enabled = true))))
    assertNull(contextForRing(ChatUiState(messages = listOf(question()))))
    assertEquals(context, contextForRing(ChatUiState(context = context, messages = listOf(question()))))
    val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1))
    assertEquals(context, contextForRing(ChatUiState(context = context, attachments = listOf(photo))))
  }

  private fun question() = Message(1L, 1L, MessageRole.USER, "Ciao", emptyList(), MessageStatus.DONE, null, 0L, AskMode.TEXT)
}
