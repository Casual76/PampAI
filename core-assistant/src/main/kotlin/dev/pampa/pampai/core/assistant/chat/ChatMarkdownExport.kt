package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.keys.AiCredentialText
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * F12.pampai.6b2 (§ 2.3, D-1 di Alessio) · **La chat come file Markdown** per «Condividi»: il titolo, la riga
 * dell'esportazione, e le domande e le risposte **della versione che si vede** (il cammino mostrato, come la lista della
 * chat), nell'ordine. Kotlin puro: lo provano le prove da sole, e la `.12` lo riprende per «Salva come file» e il PDF.
 *
 * Cosa non c'e' mai: le altre versioni, i record degli scambi (il contesto della domanda, i risultati degli strumenti), i
 * ricordi e le loro card, le ricevute, i passaggi (modelli, servizi, consumi), gli id interni, i file e i percorsi degli
 * allegati. Ogni testo che finisce nel file (titolo, «Continuata da», domande, risposte, nomi degli allegati) passa da
 * `AiCredentialText.scrub`: una chiave incollata per sbaglio non esce [O]. IBAN e codice fiscale no: sono dell'utente.
 */
object ChatMarkdownExport {

  /** Al posto di una credenziale ([AiCredentialText.scrub]). */
  const val SCRUBBED = "[chiave tolta]"

  /** Oltre questi byte il file si ferma con [TRUNCATED_LINE] [O]. */
  const val MAX_BYTES: Long = 5L * 1024 * 1024

  const val TRUNCATED_LINE = "_(chat troppo lunga: il file si ferma qui)_"
  const val FAILED_LINE = "_Risposta non riuscita._"
  const val STOPPED_LINE = "_(fermata a metà)_"

  private val italian = Locale.ITALIAN
  private val exportedFormat = DateTimeFormatter.ofPattern("d MMMM yyyy 'alle' HH:mm", italian)
  private val questionFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", italian)

  /** Cio' che sta in cima al file. [forkedFrom] e' il nome della chat di partenza di un ramo (la `.6b2-bis`), o null. */
  data class Header(
    val title: String,
    val exportedAtMillis: Long,
    val temporary: Boolean = false,
    val forkedFrom: String? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
  )

  /** Il file intero in una stringa (le prove, le chat piccole). */
  fun build(header: Header, messages: List<Message>, maxBytes: Long = MAX_BYTES): String =
    StringBuilder().also { write(it, header, messages.asSequence(), maxBytes) }.toString()

  /**
   * Scrive il file su [out] **un messaggio alla volta** (mai una stringa unica per una chat enorme). [keepGoing] si guarda
   * prima di ogni messaggio: falso (il lavoro annullato) ferma la scrittura.
   *
   * @return vero se il file si e' fermato al tetto di [maxBytes].
   */
  fun write(out: Appendable, header: Header, messages: Sequence<Message>, maxBytes: Long = MAX_BYTES, keepGoing: () -> Boolean = { true }): Boolean {
    var written = 0L
    fun put(text: String) {
      out.append(text)
      written += text.toByteArray(Charsets.UTF_8).size
    }
    put("# ${title(header.title)}\n\n")
    put("Chat con Aria in PampAI · esportata il ${exportedFormat.format(Instant.ofEpochMilli(header.exportedAtMillis).atZone(header.zone))}\n")
    header.forkedFrom?.let { put("Continuata da «${clean(it).replace('\n', ' ').trim().ifEmpty { "una chat senza titolo" }}»\n") }
    if (header.temporary) put("Chat temporanea\n")
    for (message in messages) {
      if (!keepGoing()) return false
      val piece = pieceOf(message, header.zone) ?: continue
      if (written + piece.toByteArray(Charsets.UTF_8).size > maxBytes) {
        put("\n---\n\n$TRUNCATED_LINE\n")
        return true
      }
      put(piece)
    }
    return false
  }

  /** Il pezzo del file di un messaggio, o null se non entra (una risposta vuota o ancora in corso). */
  private fun pieceOf(message: Message, zone: ZoneId): String? = when (message.role) {
    MessageRole.USER -> buildString {
      append("\n---\n\n### Tu · ").append(questionFormat.format(Instant.ofEpochMilli(message.createdAtMillis).atZone(zone))).append("\n\n")
      append(clean(message.text).trim()).append('\n')
      if (message.attachments.isNotEmpty()) {
        // Solo i nomi: mai il file, mai il percorso.
        append("\nAllegati: ").append(message.attachments.joinToString(", ") { clean(attachmentName(it.name)).replace('\n', ' ').trim() }).append('\n')
      }
    }
    MessageRole.ASSISTANT -> answerText(message)?.let { "\n### Aria\n\n$it\n" }
  }

  /**
   * La risposta come entra nel file: il testo salvato (Markdown e formule com'erano), o la riga di una fallita o fermata.
   * Giro 1 di correzioni (rilievo 3): una fermata a meta' ha in Room il testo grezzo del giro, quindi passa da
   * [AriaChips.withoutMarkers] (niente `[[apri:Meteo]]` ne' `[[segue:Fa` fuori dal codice); su una riuscita non cambia niente.
   */
  private fun answerText(message: Message): String? {
    val text = clean(AriaChips.withoutMarkers(message.text)).trim()
    return when (message.status) {
      MessageStatus.DONE -> text.ifEmpty { null }
      MessageStatus.FAILED -> FAILED_LINE
      MessageStatus.CANCELLED -> if (text.isEmpty()) null else "$text\n\n$STOPPED_LINE"
      MessageStatus.PENDING, MessageStatus.STREAMING -> null
    }
  }

  /** Il nome di un allegato che non ne ha uno (giro 1 di correzioni, nota 8). */
  const val UNNAMED_ATTACHMENT = "allegato"

  /**
   * Giro 1 di correzioni (nota 8 della verifica della logica) · Il nome di un allegato come entra nel file: **mai un
   * percorso**. Un fornitore di documenti senza `DISPLAY_NAME` lascia l'ultimo pezzo dell'Uri (`primary:Download/Ricette/
   * dispensa.jpg`, `msf:1234`): resta solo il nome dopo l'ultima `/` o `\`, senza il prefisso del fornitore (`primary:`,
   * `msf:`); vuoto, [UNNAMED_ATTACHMENT]. Un nome con «: » e uno spazio («Nota: spesa.txt») resta com'e'.
   */
  fun attachmentName(raw: String): String {
    val last = raw.substringAfterLast('/').substringAfterLast('\\')
    return last.replace(ProviderPrefix, "").trim().ifEmpty { UNNAMED_ATTACHMENT }
  }

  /** Il prefisso di un fornitore di documenti davanti al nome (`primary:`, `msf:`, `raw:`), senza spazio dopo i due punti. */
  private val ProviderPrefix = Regex("^[A-Za-z0-9_-]+:(?=\\S|$)")

  /** Il titolo di una chat che non ne ha uno. */
  const val UNTITLED = "Chat con Aria"

  /**
   * Il titolo della chat **ripulito** ([clean]: niente credenziali, niente word joiner) su una riga, o [UNTITLED]. Giro 1 di
   * correzioni (rilievo 2 della verifica della logica): e' lo stesso per il `# titolo` del file, per il nome del file (che
   * finisce nell'Uri che riceve l'altra app) e per l'oggetto e l'anteprima del selettore. Prima solo il `# titolo` era
   * ripulito: in una temporanea il titolo e' la prima domanda, e una chiave incollata li' usciva nel nome e nell'oggetto.
   */
  fun title(raw: String): String = clean(raw).replace('\n', ' ').trim().ifEmpty { UNTITLED }

  /** Il testo che entra nel file: senza credenziali e mai col word joiner del testo mostrato (§ 3.3). */
  private fun clean(text: String): String = AiCredentialText.scrub(text, SCRUBBED).replace("⁠", "")
}
