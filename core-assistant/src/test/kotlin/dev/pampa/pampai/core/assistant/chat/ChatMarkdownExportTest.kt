package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.keys.AiCredentialText
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.pampa.pampai.core.assistant.db.Attachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2 (§ 2.3, § 9.2b.1–4, § 9.2b.9–10) · Il testo del file della chat condivisa: solo la versione che si vede,
 * le risposte pulite col codice intero, gli allegati per nome, niente dati interni ne' chiavi, il nome del file, il tetto.
 */
class ChatMarkdownExportTest {

  private val zone = ZoneId.of("Europe/Rome")
  /** 10 dicembre 2026, 10:52 a Roma. */
  private val exportedAt = 1_796_896_320_000L

  private fun q(id: Long, text: String, at: Long = exportedAt - 21 * 60_000, attachments: List<Attachment> = emptyList()) = Message(
    id = id, conversationId = 1, role = MessageRole.USER, text = text, chips = emptyList(), status = MessageStatus.DONE,
    failureKind = null, createdAtMillis = at, mode = AskMode.TEXT, attachments = attachments,
  )

  private fun a(id: Long, text: String, status: MessageStatus = MessageStatus.DONE) = Message(
    id = id, conversationId = 1, role = MessageRole.ASSISTANT, text = text, chips = listOf(AnswerChip("apri", "Meteo")),
    status = status, failureKind = if (status == MessageStatus.FAILED) FailureKind.NETWORK else null, createdAtMillis = id,
    mode = AskMode.TEXT, parentId = id - 1,
  )

  private fun header(title: String = "Ricetta della carbonara", temporary: Boolean = false, forkedFrom: String? = null) =
    ChatMarkdownExport.Header(title, exportedAt, temporary, forkedFrom, zone)

  @Test
  fun onlyTheShownBranchInOrder() {
    // Il cammino mostrato (quello che arriva da `observeMessages`): la versione sorella di 12 non c'e' in questa lista.
    val path = listOf(q(11, "Come si fa la carbonara per quattro?"), a(12, "Per quattro persone ti servono…"), q(13, "E per sei?"), a(14, "Per sei, una volta e mezza."))
    val text = ChatMarkdownExport.build(header(), path)
    assertTrue(text, text.startsWith("# Ricetta della carbonara\n\nChat con Aria in PampAI · esportata il 10 dicembre 2026 alle 10:52\n"))
    val order = listOf("Come si fa la carbonara", "Per quattro persone", "E per sei?", "Per sei, una volta").map { text.indexOf(it) }
    assertEquals(order.sorted(), order)
    assertTrue("### Tu · 10 dic 2026, 10:31" in text)
    assertTrue("### Aria" in text)
    assertFalse("nessun «versione 2 di 3»", "versione" in text.lowercase())
    assertFalse("Chat temporanea" in text)
    val temporary = ChatMarkdownExport.build(header(temporary = true), path)
    assertTrue("Chat temporanea\n" in temporary)
    val fork = ChatMarkdownExport.build(header(forkedFrom = "Cosa cucino stasera"), path)
    assertTrue("Continuata da «Cosa cucino stasera»" in fork)
  }

  @Test
  fun answersCleanWithWholeCode() {
    val code = "Ecco:\n\n```python\nx = np.array([[1, 2]])\n```\n\nE in linea `np.array([[1, 2]])`."
    val path = listOf(
      q(11, "Domanda uno"), a(12, code),
      q(13, "Domanda due"), a(14, "", MessageStatus.FAILED),
      q(15, "Domanda tre"), a(16, "Ho cominciato a scrivere", MessageStatus.CANCELLED),
      q(17, "Domanda quattro"), a(18, "Sto scrivendo", MessageStatus.STREAMING),
    )
    val text = ChatMarkdownExport.build(header(), path)
    listOf("[[apri:", "[[segue:", "[[conversazione:", "[[impostazioni:").forEach { assertFalse(it, it in text) }
    assertFalse("⁠" in text)
    assertEquals("np.array intero, una volta per ogni punto", 2, Regex(Regex.escape("np.array([[1, 2]])")).findAll(text).count())
    assertTrue(ChatMarkdownExport.FAILED_LINE in text)
    assertTrue("Ho cominciato a scrivere\n\n${ChatMarkdownExport.STOPPED_LINE}" in text)
    assertFalse("una risposta in corso non c'e'", "Sto scrivendo" in text)
  }

  /**
   * Giro 1 di correzioni (rilievo 3) · Una risposta fermata a meta' ha in Room il testo grezzo: nel file niente marcatori dei
   * chip fuori dal codice, ne' interi ne' tagliati in coda; il codice in linea e i blocchi restano interi.
   */
  @Test
  fun stoppedAnswerHasNoChipMarkers() {
    val path = listOf(
      q(11, "Domanda uno"), a(12, "Ecco `x[[1]]` fatto. [[apri:Meteo]]", MessageStatus.CANCELLED),
      q(13, "Domanda due"), a(14, "Quasi:\n\n```\nm[[2]]\n```\n\nE poi [[segue:Fa", MessageStatus.CANCELLED),
      q(15, "Domanda tre"), a(16, "Ecco `np.array([[", MessageStatus.CANCELLED),
    )
    val text = ChatMarkdownExport.build(header(), path)
    listOf("[[apri:", "[[segue:", "[[segue").forEach { assertFalse("$it nel file:\n$text", it in text) }
    assertTrue("Ecco `x[[1]]` fatto." in text && "m[[2]]" in text)
    assertTrue("uno spezzone aperto in coda e' codice, resta", "Ecco `np.array([[" in text)
    assertEquals(3, Regex(Regex.escape(ChatMarkdownExport.STOPPED_LINE)).findAll(text).count())
  }

  @Test
  fun attachmentsByNameOnly() {
    val photo = Attachment(1, 11, AttachmentKind.IMAGE, "image/jpeg", "dispensa.jpg", "/data/user/0/dev.pampa.pampai/files/attachments/1-abc-dispensa.jpg", 1234)
    val text = ChatMarkdownExport.build(header(), listOf(q(11, "Cosa ci faccio?", attachments = listOf(photo)), a(12, "Una frittata.")))
    assertTrue("Allegati: dispensa.jpg" in text)
    assertFalse("/data/" in text || "files/attachments" in text)
  }

  /**
   * Giro 1 di correzioni (nota 8) · Un fornitore senza `DISPLAY_NAME` lascia un pezzo di Uri come nome: nel file mai un
   * percorso ne' il prefisso del fornitore; un nome vuoto diventa «allegato».
   */
  @Test
  fun unnamedAttachmentNeverAPath() {
    fun doc(name: String) = Attachment(3, 11, AttachmentKind.DOCUMENT, "image/jpeg", name, "/x", 10)
    val names = listOf("primary:Download/Ricette/dispensa.jpg", "msf:1234", "", "raw:/storage/emulated/0/Download/conto.pdf", "Nota: spesa.txt")
    val text = ChatMarkdownExport.build(header(), listOf(q(11, "Cosa sono?", attachments = names.map(::doc)), a(12, "Documenti.")))
    assertTrue(text, "Allegati: dispensa.jpg, 1234, allegato, conto.pdf, Nota: spesa.txt\n" in text)
    listOf("primary:", "Download/", "msf:", "raw:", "/storage").forEach { assertFalse(it, it in text) }
    assertEquals("allegato", ChatMarkdownExport.attachmentName("primary:"))
  }

  @Test
  fun noSecretsInTitleQuestionOrName() {
    val secret = "token: valoreinventatoperlaprova1234"
    assertTrue("la credenziale di prova la riconosce lo scrub", AiCredentialText.contains(secret))
    val doc = Attachment(2, 11, AttachmentKind.DOCUMENT, "text/plain", "note $secret.txt", "/x", 10)
    val text = ChatMarkdownExport.build(header(title = "Chat $secret"), listOf(q(11, "Ecco il mio $secret", attachments = listOf(doc)), a(12, "Non condividerlo.")))
    assertFalse("valoreinventatoperlaprova1234" in text)
    assertEquals("titolo, domanda e nome dell'allegato", 3, Regex(Regex.escape(ChatMarkdownExport.SCRUBBED)).findAll(text).count())
  }

  @Test
  fun hugeChatStopsAtTheCap() {
    val long = "Una frase di riempimento inventata per la prova. ".repeat(200)
    val path = (0 until 200).flatMap { listOf(q(100L + it * 2, "Domanda $it"), a(101L + it * 2, long)) }
    val text = ChatMarkdownExport.build(header(), path, maxBytes = 200_000)
    assertTrue(text.trimEnd().endsWith(ChatMarkdownExport.TRUNCATED_LINE))
    assertTrue(text.toByteArray().size <= 200_000 + 200)
  }

  @Test
  fun fileNamesAreValid() {
    assertEquals("Chat con Aria.md", ChatShareFiles.fileName("🍝🍝"))
    assertEquals("Chat con Aria.md", ChatShareFiles.fileName("."))
    assertEquals("Ricetta_ seconda riga.md", ChatShareFiles.fileName("Ricetta\n seconda riga"))
    assertEquals("a_b.md", ChatShareFiles.fileName("a__b"))
    assertEquals("Perché è così (città).md", ChatShareFiles.fileName("Perché è così (città)"))
    assertEquals(63, ChatShareFiles.fileName("x".repeat(100)).length)
  }
}
