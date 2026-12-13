package dev.pampa.pampai.feature.assistant.chat

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Giro 3 (N-F del collaudo sull'emulatore) · Il nome di un allegato: quello vero del fornitore (`DISPLAY_NAME`), non il
 * numero che il selettore di foto di Android mette al suo posto («234.png» per `content://media/picker/…/media/234`). Senza un
 * nome vero, il ripiego di sempre.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AttachmentNameTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  /** Un fornitore finto: per ogni Uri il suo `DISPLAY_NAME` (null: la colonna vuota), e un'immagine PNG. */
  class FakeFiles : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
      val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME)
      return MatrixCursor(columns).apply {
        addRow(columns.map { column -> if (column == OpenableColumns.SIZE) 4L else if (column == OpenableColumns.DISPLAY_NAME) names[uri.toString()] else null })
      }
    }
    override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor {
      val file = java.io.File.createTempFile("allegato-finto", ".png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)); deleteOnExit() }
      return android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object { val names = mutableMapOf<String, String?>() }
  }

  /** Le regole, pure: il nome vero resta, il numero del selettore di foto no, senza nome il ripiego di sempre. */
  @Test
  fun realNameOrTheFallback() {
    val picker = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/234")
    assertEquals("allegato", AttachmentFiles.shownName(picker, "234.png"))
    assertEquals("allegato", AttachmentFiles.shownName(picker, null))
    // Un nome vero dal selettore (se un giorno lo desse) resta.
    assertEquals("gita al lago.jpg", AttachmentFiles.shownName(picker, "gita al lago.jpg"))
    val getContent = Uri.parse("content://media/picker_get_content/0/com.android.providers.media.photopicker/media/1000000018")
    assertEquals("allegato", AttachmentFiles.shownName(getContent, "1000000018.jpg"))
    val document = Uri.parse("content://com.android.providers.media.documents/document/image%3A234")
    assertEquals("prova-6b2bis-immagine.png", AttachmentFiles.shownName(document, "prova-6b2bis-immagine.png"))
    // Fuori dal selettore un nome di sole cifre e' un nome vero (una foto chiamata cosi').
    assertEquals("234.png", AttachmentFiles.shownName(document, "234.png"))
    // Senza `DISPLAY_NAME`: il ripiego di prima (l'ultimo pezzo dell'Uri senza percorso), o «allegato».
    assertEquals("dispensa.jpg", AttachmentFiles.shownName(Uri.parse("content://com.example.documents/document/primary%3ADownload%2FRicette%2Fdispensa.jpg"), null))
    assertEquals("allegato", AttachmentFiles.shownName(Uri.parse("content://com.example.documents/"), " "))
  }

  private fun attachedName(uri: Uri): String {
    val f = ChatVmFixture(context)
    // Una chat con un messaggio: la pagina vuota cade sotto Robolectric in `FluidFollowBottom.jumpToEnd` (report § 10.9).
    f.messages.value = listOf(ChatVmFixture.question(100, "Domanda"), ChatVmFixture.answer(101, 100, "Risposta."))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
    // Il fornitore finto risponde (se no la prova direbbe solo «tempo scaduto»).
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use { assertEquals(true, it.moveToFirst()) }
    assertEquals(4, context.contentResolver.openInputStream(uri)!!.use { it.readBytes().size })
    val notices = java.util.Collections.synchronizedList(mutableListOf<String>())
    val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { f.vm.notices.collect { notices += it } }
    f.vm.attach(uri)
    // La lettura gira in `Dispatchers.IO` e torna sul looper principale: lo si fa girare a mano finche' arriva.
    val deadline = System.currentTimeMillis() + 5_000
    while (f.vm.state.value.attachments.isEmpty() && notices.isEmpty() && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      Thread.sleep(20)
    }
    rule.waitForIdle()
    assertEquals("l'allegato non e' arrivato", false, f.vm.state.value.attachments.isEmpty() && notices.isEmpty())
    watch.cancel()
    assertEquals("nessun avviso", emptyList<String>(), notices.toList())
    return f.vm.state.value.attachments.single().name
  }

  /** N-F · Dalla scelta «Foto» (il selettore di Android): l'allegato non si chiama «234.png». */
  @Test
  fun pickerNumberIsNotTheName() {
    Robolectric.setupContentProvider(FakeFiles::class.java, "media")
    val uri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/234")
    FakeFiles.names[uri.toString()] = "234.png"
    assertEquals("allegato", attachedName(uri))
  }

  /** N-F · Da un fornitore che dice il nome del file, quel nome. */
  @Test
  fun providerNameIsTheName() {
    Robolectric.setupContentProvider(FakeFiles::class.java, "pampai.prova.documenti")
    val uri = Uri.parse("content://pampai.prova.documenti/document/42")
    FakeFiles.names[uri.toString()] = "prova-6b2bis-immagine.png"
    assertEquals("prova-6b2bis-immagine.png", attachedName(uri))
  }
}
