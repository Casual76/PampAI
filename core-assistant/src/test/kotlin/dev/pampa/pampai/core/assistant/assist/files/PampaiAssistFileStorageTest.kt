package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4b · L'archivio delle copie di PampAI ([PampaiAssistFileStorage], P-15): nomi a caso (mai il nome del file),
 * niente percorsi fuori dallo spazio delle copie, una cancellazione fallita che lancia `IOException`, resta segnata in
 * `assist_pending_deletes` e riesce al ritentativo **anche dopo un riavvio** (database riaperto, archivio nuovo), la
 * pulizia delle copie senza chat (con la grazia per quelle appena create) e dei temporanei.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaiAssistFileStorageTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val base: File = Files.createTempDirectory("assist-storage").toFile()
  private val root = File(base, "assist_attachments")
  private val dbFile = File(base, "pampai-prova.db")
  private val now = AtomicLong(1_000_000_000L)
  private var db: PampaiDatabase = open()

  private fun open(): PampaiDatabase = Room.databaseBuilder(context, PampaiDatabase::class.java, dbFile.absolutePath).build()

  @After fun clean() {
    runCatching { db.close() }
    base.deleteRecursively()
  }

  private fun storage(store: AssistChatStore = AssistChatStore({ db }), remover: (File) -> Unit = { Files.deleteIfExists(it.toPath()) }) =
    PampaiAssistFileStorage(root, store, clock = { now.get() }, remover = remover)

  private fun kept(storage: PampaiAssistFileStorage, content: String): File {
    val temp = storage.newTemp()
    temp.writeText(content)
    return storage.keep(temp)
  }

  @Test
  fun randomNamesNeverUseFileName() {
    val storage = storage()
    val temp = storage.newTemp()
    assertEquals(File(root, "tmp").canonicalPath, temp.parentFile!!.canonicalPath)
    assertTrue(temp.name, temp.name.endsWith(".part"))
    temp.writeText("contenuto inventato di bilancio-finto.pdf")
    val first = storage.keep(temp)
    val second = kept(storage, "altro contenuto inventato")
    assertFalse("il temporaneo e' stato spostato", temp.exists())
    assertEquals(File(root, "kept").canonicalPath, first.parentFile!!.canonicalPath)
    listOf(first, second).forEach { f ->
      assertTrue(f.name, Regex("[A-Za-z0-9_-]{16}\\.bin").matches(f.name))
      assertFalse(f.name.contains("bilancio"))
    }
    assertNotEquals(first.name, second.name)
    assertEquals("contenuto inventato di bilancio-finto.pdf", first.readText())
  }

  @Test
  fun deleteRejectsPathTraversal() {
    val storage = storage()
    val outside = File(base, "fuori.txt").apply { writeText("non si tocca") }
    kept(storage, "copia")
    listOf(
      outside.path,
      File(root, "kept/../../fuori.txt").path,
      File(root, "../fuori.txt").path,
    ).forEach { path ->
      try {
        storage.delete(path)
        fail("percorso accettato: fuori dallo spazio delle copie")
      } catch (expected: IOException) {
        // atteso
      }
    }
    assertTrue("il file fuori resta", outside.exists())
    assertTrue("un rifiuto non e' una cancellazione da riprovare", AssistChatStore({ db }).pendingPaths().isEmpty())
  }

  @Test
  fun failedDeleteRetriedAfterRestart() {
    val failures = AtomicInteger(1)
    val flaky = storage(remover = { f -> if (failures.getAndDecrement() > 0) throw IOException("disco occupato") else Files.deleteIfExists(f.toPath()) })
    val copy = kept(flaky, "copia da togliere")
    try {
      flaky.delete(copy.path)
      fail("la cancellazione fallita deve lanciare")
    } catch (expected: IOException) {
      // atteso: l'ospite conserva il percorso e riprova
    }
    assertTrue(copy.exists())
    assertEquals(listOf(copy.path), AssistChatStore({ db }).pendingPaths())

    // Un remover che «riesce» ma lascia il file: resta da riprovare anche lui.
    val stubborn = kept(flaky, "copia testarda")
    val noop = storage(remover = { })
    try {
      noop.delete(stubborn.path)
      fail("il file esiste ancora: deve lanciare")
    } catch (expected: IOException) {
      // atteso
    }

    // Il riavvio: database chiuso e riaperto, archivio nuovo.
    db.close()
    db = open()
    val restarted = storage()
    assertEquals(setOf(copy.path, stubborn.path), AssistChatStore({ db }).pendingPaths().toSet())
    assertEquals(0, restarted.retryPendingDeletes())
    assertFalse(copy.exists())
    assertFalse(stubborn.exists())
    assertTrue(AssistChatStore({ db }).pendingPaths().isEmpty())
  }

  @Test
  fun deleteSuccessClearsPendingRow() {
    val storage = storage()
    val store = AssistChatStore({ db })
    val copy = kept(storage, "copia")
    store.addPending(copy.path, "IOException")
    storage.delete(copy.path)
    assertFalse(copy.exists())
    assertTrue(store.pendingPaths().isEmpty())
    // Una copia gia' sparita conta come tolta.
    storage.delete(File(root, "kept/GiaSparitaFinta1.bin").path)
    assertTrue(store.pendingPaths().isEmpty())
  }

  @Test
  fun sweepsOrphansAndTemps() {
    val storage = storage()
    val referenced = kept(storage, "copia con chat")
    val orphan = kept(storage, "copia senza chat")
    val fresh = kept(storage, "copia appena creata")
    val hourAgo = now.get() - 60 * 60_000L
    referenced.setLastModified(hourAgo)
    orphan.setLastModified(hourAgo)
    fresh.setLastModified(now.get() - 1_000L)
    val temps = listOf(storage.newTemp(), storage.newTemp()).onEach { it.writeText("a meta'") }

    assertEquals(1, storage.sweepOrphans(setOf(referenced.path)))
    assertTrue(referenced.exists())
    assertFalse(orphan.exists())
    assertTrue("una copia appena creata aspetta la sua chat", fresh.exists())

    storage.cleanTemps()
    temps.forEach { assertFalse(it.exists()) }
    assertTrue(referenced.exists())

    // Una copia senza chat che non si toglie resta in coda.
    val stuck = kept(storage, "copia bloccata").apply { setLastModified(hourAgo) }
    val failing = storage(remover = { throw IOException("bloccata") })
    assertEquals(0, failing.sweepOrphans(setOf(referenced.path, fresh.path)))
    assertTrue(stuck.exists())
    assertEquals(listOf(stuck.path), AssistChatStore({ db }).pendingPaths())
  }

  /** L9: le cartelle dello spazio delle copie non sono copie: non si tolgono e non finiscono in coda. */
  @Test
  fun deleteRejectsCopyFolders() {
    val storage = storage()
    storage.keptDir.mkdirs()
    storage.tempDir.mkdirs()
    listOf(storage.keptDir, storage.tempDir, root).forEach { dir ->
      try {
        storage.delete(dir.path)
        fail("cartella tolta: ${dir.name}")
      } catch (expected: IOException) {
        // atteso
      }
      assertTrue("la cartella resta: ${dir.name}", dir.isDirectory)
    }
    assertTrue("nessuna cartella in coda", AssistChatStore({ db }).pendingPaths().isEmpty())
  }
}
