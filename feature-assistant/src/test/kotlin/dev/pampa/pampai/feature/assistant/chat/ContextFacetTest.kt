package dev.pampa.pampai.feature.assistant.chat

import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** La riga del contatore sotto il titolo della chat: quando c'e', e cosa dice. */
class ContextFacetTest {

  @Test fun `su una chat vuota senza allegati non c'e'`() {
    assertNull(contextFacet(ChatUiState(context = ContextEstimate(2_400, 1_048_576))))
  }

  @Test fun `senza un servizio pronto non c'e'`() {
    assertNull(contextFacet(ChatUiState(attachments = listOf(PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1))))))
  }

  @Test fun `con un allegato in attesa dice la stima, mai zero`() {
    val state = ChatUiState(
      context = ContextEstimate(3_600, 1_048_576),
      attachments = listOf(PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1))),
    )
    assertEquals("contesto ~3,6k di 1M · <1%", contextFacet(state))
  }
}
