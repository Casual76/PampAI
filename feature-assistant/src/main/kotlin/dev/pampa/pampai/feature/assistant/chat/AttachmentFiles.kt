package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import dev.pampa.pampai.core.assistant.db.Attachment
import java.io.File

/** I file degli allegati visti da fuori: la foto che la fotocamera deve riempire, il documento da aprire. */
internal object AttachmentFiles {

  private fun authority(context: Context) = "${context.packageName}.files"

  /** Un file vuoto e il suo Uri per la fotocamera, in cache: l'app che scatta ci scrive la foto intera. */
  data class CameraCapture(val file: File, val uri: Uri)

  /** Prepara il file temporaneo e il relativo Uri per la fotocamera. */
  fun newCameraCapture(context: Context): CameraCapture {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    // Le foto di prima non servono piu': sono gia' state copiate negli allegati o scartate.
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000L }?.forEach { it.delete() }
    val file = File(dir, "foto-${System.currentTimeMillis()}.jpg")
    return CameraCapture(file, FileProvider.getUriForFile(context, authority(context), file))
  }

  /** Un file vuoto per la fotocamera, in cache: l'app che scatta ci scrive la foto intera. */
  fun newCameraUri(context: Context): Uri = newCameraCapture(context).uri

  /**
   * F12.pampai.6c (P-06) · La foto allegata da ritagliare, scritta in cache cosi' com'e' (i byte gia' pronti per il modello):
   * l'editor la legge da qui e non la cambia. Null se non si riesce a scriverla.
   */
  fun cropSource(context: Context, bytes: ByteArray): File? = runCatching {
    val dir = cropDir(context)
    File(dir, "originale-${System.nanoTime()}.jpg").apply { writeBytes(bytes) }
  }.getOrNull()

  /** F12.pampai.6c (P-06) · Il file nuovo, in cache, dove l'editor salva il ritaglio: mai quello di partenza. */
  fun newCropFile(context: Context): File = File(cropDir(context), "ritaglio-${System.nanoTime()}.jpg")

  /** La cartella dei ritagli: quelli di piu' di un'ora fa sono gia' negli allegati o scartati. */
  private fun cropDir(context: Context): File {
    val dir = File(context.cacheDir, "ritagli").apply { mkdirs() }
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000L }?.forEach { it.delete() }
    return dir
  }

  /**
   * Il nome con cui un allegato si mostra: `DISPLAY_NAME` del fornitore se e' un nome vero, altrimenti il ripiego di sempre
   * (giro 1 di correzioni, nota 8: l'ultimo pezzo dell'Uri senza percorso, o «allegato»).
   *
   * Giro 3 (N-F) · Il selettore di foto di Android (`content://media/picker/…/media/234`, anche `picker_get_content`) **non dice
   * il nome del file**: per riservatezza al suo posto mette l'id e l'estensione del tipo («234.png»). E' quello che il
   * collaudo ha visto. Quel numero non e' un nome: vale come nessun nome, e il ripiego e' «allegato» (l'ultimo pezzo dell'Uri
   * li' e' di nuovo il numero). Il nome vero non lo da' nessuna colonna del selettore; lo darebbe solo il selettore dei
   * documenti, che non e' «Foto».
   */
  fun shownName(uri: Uri, displayName: String?): String {
    val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
    val last = uri.lastPathSegment.orEmpty()
    if (isPhotoPicker(uri)) return name?.takeUnless { it.substringBeforeLast('.') == last } ?: dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport.UNNAMED_ATTACHMENT
    return name ?: dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport.attachmentName(last)
  }

  /** Un Uri del selettore di foto di Android: `content://media/picker…/…`. */
  private fun isPhotoPicker(uri: Uri): Boolean =
    uri.scheme == "content" && uri.authority == android.provider.MediaStore.AUTHORITY && uri.pathSegments.firstOrNull()?.startsWith("picker") == true

  /** Apre un allegato salvato con l'app che lo sa mostrare (un PDF, un testo). */
  fun open(context: Context, attachment: Attachment) {
    val file = File(attachment.path)
    if (!file.exists()) {
      Toast.makeText(context, "Il file non c'è più", Toast.LENGTH_SHORT).show()
      return
    }
    val uri = runCatching { FileProvider.getUriForFile(context, authority(context), file) }.getOrNull() ?: return
    val intent = Intent(Intent.ACTION_VIEW)
      .setDataAndType(uri, attachment.mime)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(Intent.createChooser(intent, attachment.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
      .onFailure { Toast.makeText(context, "Nessuna app sa aprire questo file", Toast.LENGTH_SHORT).show() }
  }
}
