package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.WorkManagerTestInitHelper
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 2.4, § 2.5, § 9.2b.6–7, § 9.2b.10) · I file della chat condivisa nella cache: la regola dell'ora, le
 * cartelle dell'engine che non si toccano, il legame con la chat (la cancellazione, la temporanea lasciata, «Cancella tutto»),
 * l'indice fuori da `fluid-share/`, il lavoro di WorkManager, e la cartella a meta' che non resta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatShareFilesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val files = ChatShareFiles(context)
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository

  @Before fun setUp() {
    files.deleteAll()
    files.root().deleteRecursively()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json { ignoreUnknownKeys = true }, db)
  }

  @After fun tearDown() {
    db.close()
    files.root().deleteRecursively()
    // WorkManager e' statico: quello di prova non resta alle classi dopo.
    runCatching { WorkManagerTestInitHelper.closeWorkDatabase() }
    WorkManagerImpl.setDelegate(null)
  }

  private fun header(title: String = "Prova") = ChatMarkdownExport.Header(title, 1_000L)

  private suspend fun chat(title: String, temporary: Boolean = false): Long {
    val id = repo.createConversation(title, 1, temporary = temporary)
    val turn = repo.startTurn(id, Anchor.Continue, "Domanda di prova", AskMode.TEXT, emptyList(), 2)
    repo.complete(turn.assistantId, "Risposta di prova", emptyList())
    return id
  }

  private suspend fun share(id: Long): File = files.write(id, header(), repo.observeMessages(id).first())!!.file

  @Test
  fun fileLivesInItsOwnChatFolder() = runBlocking {
    val id = chat("Ricetta")
    val file = share(id)
    val folder = file.parentFile!!
    assertEquals(File(context.cacheDir, ChatShareFiles.FOLDER).canonicalPath, folder.parentFile!!.canonicalPath)
    assertTrue(folder.name.startsWith(ChatShareFiles.PREFIX))
    assertFalse("l'id della conversazione non e' nel percorso", "/$id/" in file.path.replace('\\', '/') || folder.name == "${ChatShareFiles.PREFIX}$id")
    assertEquals("Prova.md", file.name)
    val index = File(context.cacheDir, ChatShareFiles.INDEX)
    assertTrue("l'indice c'e', fuori da fluid-share", index.exists() && !index.canonicalPath.startsWith(files.root().canonicalPath))
  }

  @Test
  fun oneHourRuleKeepsEngineFolders() = runBlocking {
    val id = chat("Ricetta")
    val old = share(id).parentFile!!
    val fresh = share(id).parentFile!!
    val engine = File(files.root(), "abc123def456").apply { mkdirs(); File(this, "foto.png").writeText("x") }
    val now = System.currentTimeMillis()
    old.setLastModified(now - ChatShareFiles.MAX_AGE_MILLIS - 60_000)
    fresh.setLastModified(now - 10 * 60_000)
    engine.setLastModified(now - 2 * ChatShareFiles.MAX_AGE_MILLIS)
    files.cleanOld(now)
    assertFalse("piu' di un'ora: via", old.exists())
    assertTrue("dieci minuti: resta", fresh.exists())
    assertTrue("le uscite dell'engine non si toccano", engine.exists())
  }

  @Test
  fun confirmedHistoryKeepsOtherExportsAndTheirIndex() = runBlocking {
    val old = chat("Da cancellare")
    val gone = share(old)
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

  @Test
  fun deletedChatTakesItsFiles() = runBlocking {
    val gone = chat("Da cancellare")
    val other = chat("Resta")
    val goneFolder = share(gone).parentFile!!
    val otherFolder = share(other).parentFile!!
    repo.delete(gone)
    assertFalse("subito, non dopo un'ora", goneFolder.exists())
    assertTrue(otherFolder.exists())
    repo.deleteAll()
    assertFalse(otherFolder.exists())
    assertFalse("niente indice", File(context.cacheDir, ChatShareFiles.INDEX).exists())
  }

  /** Giro 1 di correzioni (rilievo 4) · `deleteAll` toglie tutte le cartelle `chat-*` e l'indice, non le uscite dell'engine. */
  @Test
  fun deleteAllKeepsEngineFolders() = runBlocking {
    val one = share(chat("Una")).parentFile!!
    val two = share(chat("Due")).parentFile!!
    val engine = File(files.root(), "abc123def456").apply { mkdirs(); File(this, "foto.png").writeText("x") }
    files.deleteAll()
    assertFalse(one.exists())
    assertFalse(two.exists())
    assertFalse("niente indice", File(context.cacheDir, ChatShareFiles.INDEX).exists())
    assertTrue("le uscite dell'engine non si toccano", engine.exists())
  }

  @Test
  fun temporaryLeftTakesItsFiles() = runBlocking {
    val temporary = chat("Temporanea", temporary = true)
    val folder = share(temporary).parentFile!!
    // Lasciare una temporanea passa da `deleteTemporary` → `delete`.
    repo.deleteTemporary()
    assertNull(repo.conversation(temporary))
    assertFalse(folder.exists())
  }

  /** Giro 1 di correzioni (rilievo 2) · Il nome del file viene dal titolo ripulito: una chiave (inventata) non va nell'Uri. */
  @Test
  fun fileNameFromScrubbedTitle() = runBlocking {
    val id = chat("Chiave")
    val title = "La mia chiave sk-proj-chiaveinventataperlaprova99 non va, perché?"
    val file = files.write(id, header(title), repo.observeMessages(id).first())!!.file
    assertFalse(file.name, "sk-proj" in file.name || "inventataperlaprova99" in file.name)
    assertEquals(ChatShareFiles.fileName(ChatMarkdownExport.title(title)), file.name)
    assertTrue(file.name, file.name.startsWith("La mia chiave"))
  }

  @Test
  fun cancelledWriteLeavesNoFolder() = runBlocking {
    val id = chat("Annullata")
    var calls = 0
    val written = files.write(id, header(), repo.observeMessages(id).first(), keepGoing = { ++calls < 2 })
    assertNull(written)
    assertTrue("nessuna cartella a meta'", files.root().listFiles().orEmpty().none { it.name.startsWith(ChatShareFiles.PREFIX) })
  }

  @Test
  fun cleanupWorkerQueuedForAnHour() {
    WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    ChatShareCleanupWorker.schedule(context)
    ChatShareCleanupWorker.schedule(context)
    val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ChatShareCleanupWorker.NAME).get()
    assertEquals("un lavoro solo, col nome unico", 1, infos.count { it.state == WorkInfo.State.ENQUEUED })
    assertEquals(ChatShareFiles.MAX_AGE_MILLIS, infos.first { it.state == WorkInfo.State.ENQUEUED }.initialDelayMillis)
  }
}
