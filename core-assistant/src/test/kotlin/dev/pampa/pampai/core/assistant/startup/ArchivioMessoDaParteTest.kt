package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2.0.1 · U7: dopo «Ricomincia con un archivio nuovo» quello di prima resta intero, **file compresi**. Il database nuovo e'
 * vuoto: «non e' nel database» non vuol dire «non e' di nessuno».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArchivioMessoDaParteTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val ora = 60 * 60_000L
  private lateinit var db: PampaiDatabase

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  }

  @After
  fun tearDown() = db.close()

  private fun ricominciato(quando: Long) = startFreshArchive(context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!, "prova", quando)

  private fun file(dir: File, nome: String, quando: Long) = File(dir.apply { mkdirs() }, nome).apply {
    writeText(nome)
    assertTrue(setLastModified(quando))
  }

  @Test
  fun `u7 - la pulizia non toglie le copie dell'archivio messo da parte`() {
    val adesso = System.currentTimeMillis()
    val spazio = PampaiAssistFileStorage(context, AssistChatStore({ db }))
    val vecchia = file(spazio.keptDir, "vecchia.bin", adesso - 5 * ora)
    val senzaChat = file(spazio.keptDir, "senza-chat.bin", adesso - 2 * ora)
    ricominciato(adesso - 3 * ora)
    spazio.sweepOrphans(emptySet())
    assertTrue("era dell'archivio di prima", vecchia.exists())
    assertFalse("nata dopo e di nessuna chat", senzaChat.exists())
  }

  @Test
  fun `u7 - una copia dell'archivio messo da parte scade come le altre`() {
    val adesso = System.currentTimeMillis()
    val spazio = PampaiAssistFileStorage(context, AssistChatStore({ db }))
    val vecchia = file(spazio.keptDir, "vecchia.bin", adesso - 40 * 24 * ora)
    ricominciato(adesso - 31 * 24 * ora)
    spazio.sweepOrphans(emptySet())
    assertFalse(vecchia.exists())
  }

  @Test
  fun `u7 - cancellare tutte le chat nuove lascia gli allegati di prima`() = runBlocking {
    val adesso = System.currentTimeMillis()
    val allegati = File(context.filesDir, "attachments")
    val diPrima = file(allegati, "di-prima.jpg", adesso - 5 * ora)
    val nuovo = file(allegati, "nuovo.jpg", adesso - ora)
    ricominciato(adesso - 3 * ora)
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db).deleteAll()
    assertTrue("era dell'archivio di prima", diPrima.exists())
    assertFalse(nuovo.exists())
  }

  @Test
  fun `senza un archivio messo da parte cancellare tutto toglie ogni allegato`() = runBlocking {
    val allegati = File(context.filesDir, "attachments")
    val vecchio = file(allegati, "vecchio.jpg", System.currentTimeMillis() - 50 * ora)
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db).deleteAll()
    assertFalse(vecchio.exists())
  }
}
