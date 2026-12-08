package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPdfPages
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4b · Il taglio delle pagine di un PDF per le chat dei file (`AiAssistPdfPages`), con `pdfbox-android`
 * (gia' fra le dipendenze di PampAI, nessuna nuova):
 * - [count] apre il PDF con la memoria su file temporanei (`MemoryUsageSetting.setupTempFileOnly`) e ne conta le pagine;
 * - [keep] copia in un documento nuovo solo le pagine `from..to` (da 1, `importPage`): niente dizionario delle
 *   informazioni (titolo, autore, chiavi inventate), niente metadati XMP, niente rimandi alle pagine tolte (link,
 *   campi, catene di articoli) e nessuna riga di log di PdfBox con i nomi delle chiavi del PDF (SEC-35, L3; lo `Splitter`
 *   li copiava e li scriveva nel log). Si scrive prima in un `.part` portato sul disco e poi rinominato: una copia a
 *   meta' non esiste mai, e il `.part` va via con qualunque errore, anche un `Error` (L3);
 * - un PDF rovinato, **cifrato** (anche con la password per leggerlo vuota, L3) o un intervallo fuori dal file lanciano
 *   `IOException`: il cancello dell'engine la trasforma in `file_unreadable` e PampAI resta in piedi. I documenti si
 *   chiudono sempre.
 *
 * Le risorse di PdfBox si caricano una volta sola, al primo uso, in modo sicuro fra i fili.
 */
@Singleton
class PdfBoxAssistPdfPages internal constructor(
  private val context: Context,
  /** Come si scrive la copia tagliata (le prove ci mettono un guasto). */
  private val save: (PDDocument, java.io.OutputStream) -> Unit,
) : AiAssistPdfPages {

  @Inject constructor(@ApplicationContext context: Context) : this(context, { doc, out -> doc.save(out) })

  private fun ensureLoaded() {
    if (loaded) return
    synchronized(Lock) {
      if (!loaded) {
        PDFBoxResourceLoader.init(context.applicationContext)
        loaded = true
      }
    }
  }

  override fun count(file: File): Int {
    ensureLoaded()
    return open(file).use { it.numberOfPages }
  }

  override fun keep(file: File, from: Int, to: Int, out: File) {
    ensureLoaded()
    val part = File(out.path + ".part")
    var committed = false
    try {
      open(file).use { source ->
        val total = source.numberOfPages
        if (from < 1 || to < from || to > total) throw IOException("pagine fuori dal file")
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { target ->
          target.version = source.version
          for (index in (from - 1) until to) copyPage(source.getPage(index), target)
          if (target.numberOfPages != to - from + 1) throw IOException("taglio non riuscito")
          FileOutputStream(part).use { stream ->
            save(target, stream)
            stream.flush()
            // Al disco se il filesystem lo permette; la copia vale comunque solo dopo la rinomina qui sotto.
            runCatching { stream.fd.sync() }
          }
        }
      }
      if (out.exists() && !out.delete()) throw IOException("copia non sostituibile")
      if (!part.renameTo(out)) throw IOException("copia non salvata")
      committed = true
    } catch (e: IOException) {
      throw e
    } catch (e: RuntimeException) {
      // PdfBox su un PDF rovinato puo' lanciare anche eccezioni non controllate: per l'engine e' un file illeggibile.
      throw IOException("PDF illeggibile", e)
    } finally {
      // Qualunque cosa sia andata storta (anche un OutOfMemoryError), il `.part` non resta.
      if (!committed) runCatching { part.delete() }
    }
  }

  /**
   * Una pagina nel documento nuovo, senza portarsi dietro le altre: le risorse ereditate si copiano sulla pagina, i link
   * e le annotazioni perdono il rimando alle pagine del documento d'origine (come fa lo `Splitter`), i campi dei moduli il
   * loro campo (che tiene le altre pagine) e la pagina le catene di articoli.
   */
  private fun copyPage(page: PDPage, target: PDDocument) {
    val imported = target.importPage(page)
    if (page.resources != null && !page.cosObject.containsKey(COSName.RESOURCES)) imported.resources = page.resources
    imported.cosObject.removeItem(COSName.B)
    for (annotation in imported.annotations) {
      if (annotation is PDAnnotationLink) {
        val destination = annotation.destination ?: (annotation.action as? PDActionGoTo)?.destination
        if (destination is PDPageDestination) destination.setPage(null)
      }
      if (annotation is PDAnnotationWidget) annotation.cosObject.removeItem(COSName.PARENT)
      annotation.page = null
    }
  }

  private fun open(file: File): PDDocument {
    val doc = try {
      PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
    } catch (e: IOException) {
      throw e
    } catch (e: RuntimeException) {
      throw IOException("PDF illeggibile", e)
    }
    // L3: un PDF cifrato non si legge e non si copia in chiaro, nemmeno con la password per leggerlo vuota.
    if (doc.isEncrypted) {
      runCatching { doc.close() }
      throw IOException("PDF protetto")
    }
    return doc
  }

  private companion object {
    val Lock = Any()

    @Volatile var loaded = false
  }
}
