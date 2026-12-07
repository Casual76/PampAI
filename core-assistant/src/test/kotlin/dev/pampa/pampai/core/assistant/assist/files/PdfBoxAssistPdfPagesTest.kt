package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4b · Il taglio delle pagine di PampAI ([PdfBoxAssistPdfPages], `AiAssistPdfPages`): un PDF lungo (12 pagine
 * generate qui) contato e tagliato alle pagine 3–6, con le pagine giuste e il loro testo; intervalli fuori dal file
 * rifiutati; un PDF rovinato lancia `IOException` (che il cancello dell'engine trasforma in `file_unreadable`) senza far
 * cadere il processo. Nessun file `.part` resta in giro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfBoxAssistPdfPagesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val dir: File = Files.createTempDirectory("pdf-pages").toFile()

  @After fun clean() {
    dir.deleteRecursively()
  }

  @Test
  fun countsAndKeepsPages3To6() {
    val source = File(dir, "lungo.pdf").also { longPdf(context, 12, it) }
    val pdf = PdfBoxAssistPdfPages(context)
    assertEquals(12, pdf.count(source))

    val out = File(dir, "taglio.bin")
    pdf.keep(source, 3, 6, out)
    assertTrue(out.isFile && out.length() > 0)
    assertFalse("niente file a meta'", File(out.path + ".part").exists())
    PDDocument.load(out).use { doc ->
      assertEquals(4, doc.numberOfPages)
      // La larghezza di ogni pagina dice da dove viene: 200 + indice di pagina.
      assertEquals(listOf(203f, 204f, 205f, 206f), (0 until 4).map { doc.getPage(it).mediaBox.width })
      val text = PDFTextStripper().getText(doc)
      listOf(3, 4, 5, 6).forEach { assertTrue(text, text.contains(marker(it))) }
      listOf(1, 2, 7, 12).forEach { assertFalse(text, text.contains(marker(it))) }
    }
    // Il file d'origine resta com'era: 12 pagine.
    assertEquals(12, pdf.count(source))
  }

  @Test
  fun rejectsRangesOutsideFile() {
    val source = File(dir, "corto.pdf").also { longPdf(context, 5, it) }
    val pdf = PdfBoxAssistPdfPages(context)
    listOf(0 to 2, 4 to 3, 2 to 6).forEach { (from, to) ->
      val out = File(dir, "fuori-$from-$to.bin")
      try {
        pdf.keep(source, from, to, out)
        fail("intervallo $from-$to accettato")
      } catch (expected: IOException) {
        // atteso
      }
      assertFalse(out.exists())
      assertFalse(File(out.path + ".part").exists())
    }
  }

  @Test
  fun corruptPdfThrowsWithoutCrash() {
    val broken = File(dir, "rovinato.pdf").apply { writeText("%PDF-1.7\n1 0 obj << /Type /Catalog /Pages 9 0 R >>\nspazzatura inventata") }
    val empty = File(dir, "vuoto.pdf").apply { writeBytes(ByteArray(0)) }
    val pdf = PdfBoxAssistPdfPages(context)
    listOf(broken, empty).forEach { file ->
      try {
        pdf.count(file)
        fail("conteggio di un PDF rovinato")
      } catch (expected: IOException) {
        // atteso
      }
      val out = File(dir, "${file.name}.taglio")
      try {
        pdf.keep(file, 1, 1, out)
        fail("taglio di un PDF rovinato")
      } catch (expected: IOException) {
        // atteso
      }
      assertFalse(out.exists())
    }
  }

  companion object {
    fun marker(page: Int): String = "Pagina finta [%02d]".format(page)

    /** Un PDF inventato di [pages] pagine: ogni pagina larga 200 + il suo numero, col suo testo riconoscibile. */
    fun longPdf(context: Context, pages: Int, out: File) {
      PDFBoxResourceLoader.init(context.applicationContext)
      PDDocument().use { doc ->
        for (i in 1..pages) {
          val page = PDPage(PDRectangle(200f + i, 300f))
          doc.addPage(page)
          PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(20f, 150f)
            cs.showText(marker(i))
            cs.endText()
          }
        }
        doc.save(out)
      }
    }
  }
}
