package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2.0.2 (engine E-333) · «Elimina tutto» svuota anche le mappe guardate e la cache, tranne quello che e' aperto. Quello che non
 * si toglie si dice, e all'avvio dopo ci si riprova. I due casi di base stanno in [SeenPlacesTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatLeftoversTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository

  @Before fun setUp() {
    context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
  }

  @After fun tearDown() {
    ChatLeftovers.live = null
    db.close()
  }

  private fun file(root: File, path: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText("prova") }

  private val postcard get() = File(context.cacheDir, "fluid-map/abc.img")
  private val tiles get() = listOf("", "-wal", "-shm", "-journal").map { File(context.filesDir, "mbgl-offline.db$it") }

  private fun seen() {
    file(context.cacheDir, "fluid-map/abc.img")
    tiles.forEach { it.writeText("tessere") }
  }

  @Test
  fun deleteAllTakesMapsAndCache() = runBlocking {
    seen()
    val photo = file(context.cacheDir, "camera/foto-1.jpg")
    val covers = file(context.cacheDir, "image_cache/journal")
    val update = file(context.cacheDir, "engine_updates/app.apk")
    val settings = file(context.filesDir, "datastore/prova.preferences_pb")
    var maps = 0
    var images = 0
    ChatLeftovers.live = object : ChatLeftovers.LiveCaches {
      override fun clearMaps() { maps++ }
      override fun clearImages() { images++ }
    }
    repo.deleteAll()
    assertFalse("la cartolina", postcard.exists())
    assertEquals("l'archivio delle tessere", emptyList<File>(), tiles.filter { it.exists() })
    assertFalse("il resto della cache", photo.exists())
    assertTrue("l'archivio aperto delle copertine lo svuota chi lo tiene", covers.exists())
    assertTrue("l'aggiornamento che si scarica", update.exists())
    assertTrue("le impostazioni", settings.exists())
    assertEquals(1 to 1, maps to images)
    assertNull("niente da dire", repo.cleanupNotice.value)
  }

  /** Una scansione aperta e la registrazione di una domanda non sono avanzi: li toglie chi li usa. */
  @Test
  fun filesInUseStay() {
    val open = file(context.cacheDir, "fluid-scan/aperta/pagina-1.jpg")
    val left = file(context.cacheDir, "fluid-scan/lasciata/pagina-1.jpg")
    listOf(left, left.parentFile!!).forEach { assertTrue(it.setLastModified(System.currentTimeMillis() - 2 * 60 * 60_000L)) }
    val voice = file(context.cacheDir, "ai/ask-1.wav").also(ChatPhotoFiles::keep)
    val oldVoice = file(context.cacheDir, "ai/ask-0.wav")
    assertTrue(ChatLeftovers(context).clearAll())
    assertTrue("la scansione aperta", open.exists())
    assertFalse("quella lasciata due ore fa", left.exists())
    assertTrue("la domanda che si trascrive", voice.exists())
    assertFalse(oldVoice.exists())
    ChatPhotoFiles.finish(voice)
    assertFalse(voice.exists())
  }

  @Test
  fun stuckFileIsSaidAndRetried() = runBlocking {
    seen()
    val other = file(context.cacheDir, "fluid-map/def.img")
    repo.leftovers = ChatLeftovers(context) { if (it.name == "abc.img") false else it.delete() }
    repo.deleteAll()
    assertTrue(postcard.exists())
    assertFalse("gli altri se ne vanno lo stesso", other.exists() || tiles.any { it.exists() })
    assertEquals(ChatLeftovers.SOMETHING_LEFT, repo.cleanupNotice.value)
    repo.cleanupNoticeShown()
    assertNull(repo.cleanupNotice.value)

    val fresh = file(context.cacheDir, "fluid-map/nuova.img")
    assertTrue("all'avvio dopo", ChatLeftovers(context).retryPending())
    assertFalse(postcard.exists())
    assertTrue("solo quello rimasto, non la cartella", fresh.exists())
    file(context.cacheDir, "fluid-map/abc.img")
    assertTrue(ChatLeftovers(context).retryPending())
    assertTrue("la nota si chiude", postcard.exists())
  }

  @Test
  fun retryStaysInsideTheApp() {
    val outside = File.createTempFile("fuori", ".txt")
    val inside = file(context.filesDir, "attachments/rimasto.jpg")
    try {
      File(context.noBackupFilesDir, "da-togliere.txt").writeText("${outside.path}\n${context.filesDir.path}/../../${outside.name}\n${inside.path}")
      ChatLeftovers(context).retryPending()
      assertTrue(outside.exists())
      assertFalse(inside.exists())
    } finally {
      outside.delete()
    }
  }
}
