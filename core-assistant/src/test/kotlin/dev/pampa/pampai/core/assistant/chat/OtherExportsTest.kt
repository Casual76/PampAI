package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import kotlinx.coroutines.flow.first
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

/** 2.0.2 · «Elimina tutto» porta via i file condivisi delle chat cancellate, non le esportazioni di altro né quelle delle chat nate dopo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OtherExportsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val files = ChatShareFiles(context)
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository

  @Before fun setUp() {
    files.root().deleteRecursively()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json { ignoreUnknownKeys = true }, db)
  }

  @After fun tearDown() {
    db.close()
    files.root().deleteRecursively()
  }

  private suspend fun chat(title: String): Long {
    val id = repo.createConversation(title, 1)
    val turn = repo.startTurn(id, Anchor.Continue, "Domanda di prova", AskMode.TEXT, emptyList(), 2)
    repo.complete(turn.assistantId, "Risposta di prova", emptyList())
    return id
  }

  private suspend fun share(id: Long): File =
    files.write(id, ChatMarkdownExport.Header("Prova", 1_000L), repo.observeMessages(id).first())!!.file

  @Test
  fun confirmedHistoryKeepsOtherExportsAndTheirIndex() = runBlocking {
    val gone = share(chat("Da cancellare"))
    val chosen = repo.allIds()
    val born = chat("Nuova")
    val keep = share(born)
    val soul = File(files.root(), "personalita/soul.md").apply { parentFile!!.mkdirs(); writeText("Prova") }
    repo.deleteAll(chosen)
    assertFalse(gone.exists())
    assertTrue(keep.exists())
    assertEquals("Prova", soul.readText())
    repo.delete(born)
    assertFalse("l'indice sa ancora di chi era", keep.exists())
    repo.deleteAll()
    assertEquals("Prova", soul.readText())
  }
}
