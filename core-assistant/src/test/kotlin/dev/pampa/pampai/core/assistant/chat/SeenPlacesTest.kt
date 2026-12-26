package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.PlacePin
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2.0.2 (engine E-333) · I luoghi guardati nelle chat (le cartoline dell'engine e le tessere di MapLibre) se ne vanno con le
 * chat. Qui nessun nome nuovo, cosi' le stesse prove girano sul codice di prima, dove cadono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SeenPlacesTest {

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
    db.close()
  }

  private fun file(root: File, path: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText("prova") }

  private val postcard get() = File(context.cacheDir, "fluid-map/abc.img")
  private val tiles get() = listOf("", "-wal", "-shm", "-journal").map { File(context.filesDir, "mbgl-offline.db$it") }

  private fun seen() {
    file(context.cacheDir, "fluid-map/abc.img")
    tiles.forEach { it.writeText("tessere") }
  }

  private suspend fun chat(place: Boolean): Long {
    val id = repo.createConversation("Prova", 1)
    val turn = repo.startTurn(id, Anchor.Continue, "Dove sono?", AskMode.TEXT, emptyList(), 2)
    repo.complete(turn.assistantId, "Risposta di prova", emptyList())
    val log = AiRequestLog(2, "Dove sono?", AskMode.TEXT, ProviderId.GEMINI, "chat-finto", emptyList(), emptyList(), false, emptyList(),
      1, null, 1, "ok", null, null, 0)
    val sources = if (place) AnswerSourceSet(place = PlacePin(43.7696, 11.2558, "Piazza della Signoria", "Firenze")) else AnswerSourceSet.EMPTY
    repo.addRun(id, turn.assistantId, log, 3, "ok", null, emptyList(), null, null, sources = sources)
    return id
  }

  @Test
  fun deleteAllTakesTheMaps() = runBlocking {
    chat(place = true)
    seen()
    repo.deleteAll()
    assertFalse(postcard.exists())
    assertEquals(emptyList<File>(), tiles.filter { it.exists() })
  }

  @Test
  fun singleChatReportsAStuckPostcard() = runBlocking {
    val with = chat(place = true)
    seen()
    repo.leftovers = ChatLeftovers(context) { it != postcard && it.delete() }
    repo.delete(with)
    assertTrue(postcard.exists())
    assertTrue(repo.cleanupNotice.value.orEmpty().contains("La chat"))
    assertTrue(ChatLeftovers(context).retryPending())
    assertFalse(postcard.exists())
  }

  @Test
  fun deletedChatWithPlaceTakesTheMaps() = runBlocking {
    val without = chat(place = false)
    val with = chat(place = true)
    seen()
    val photo = file(context.cacheDir, "camera/foto-1.jpg")
    repo.delete(without)
    assertTrue("non aveva luoghi", postcard.exists() && tiles.all { it.exists() })
    repo.delete(with)
    assertFalse(postcard.exists())
    assertEquals(emptyList<File>(), tiles.filter { it.exists() })
    assertTrue("solo i luoghi", photo.exists())
  }
}
