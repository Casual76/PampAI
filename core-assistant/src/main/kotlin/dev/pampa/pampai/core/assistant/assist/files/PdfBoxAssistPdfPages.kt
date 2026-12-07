package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
 * - [keep] scrive in `out` solo le pagine `from..to` (da 1) con lo `Splitter` di PdfBox, prima in un `.part` portato
 *   sul disco e poi rinominato, cosi' una copia a meta' non esiste mai;
 * - un PDF rovinato, cifrato o un intervallo fuori dal file lanciano `IOException`: il cancello dell'engine la trasforma
 *   in `file_unreadable` e PampAI resta in piedi. I documenti si chiudono sempre.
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
    try {
      open(file).use { source ->
        val total = source.numberOfPages
        if (from < 1 || to < from || to > total) throw IOException("pagine fuori dal file")
        val splitter = Splitter().apply {
          setStartPage(from)
          setEndPage(to)
          setSplitAtPage(to - from + 1)
          setMemoryUsageSetting(MemoryUsageSetting.setupTempFileOnly())
        }
        val pieces = splitter.split(source)
        try {
          val kept = pieces.singleOrNull() ?: throw IOException("taglio non riuscito")
          if (kept.numberOfPages != to - from + 1) throw IOException("taglio non riuscito")
          FileOutputStream(part).use { stream ->
            save(kept, stream)
            stream.flush()
            // Al disco se il filesystem lo permette; la copia vale comunque solo dopo la rinomina qui sotto.
            runCatching { stream.fd.sync() }
          }
        } finally {
          pieces.forEach { runCatching { it.close() } }
        }
      }
      if (out.exists() && !out.delete()) throw IOException("copia non sostituibile")
      if (!part.renameTo(out)) throw IOException("copia non salvata")
    } catch (e: IOException) {
      runCatching { part.delete() }
      throw e
    } catch (e: RuntimeException) {
      // PdfBox su un PDF rovinato puo' lanciare anche eccezioni non controllate: per l'engine e' un file illeggibile.
      runCatching { part.delete() }
      throw IOException("PDF illeggibile", e)
    }
  }

  private fun open(file: File): PDDocument = try {
    PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
  } catch (e: IOException) {
    throw e
  } catch (e: RuntimeException) {
    throw IOException("PDF illeggibile", e)
  }

  private companion object {
    val Lock = Any()

    @Volatile var loaded = false
  }
}
