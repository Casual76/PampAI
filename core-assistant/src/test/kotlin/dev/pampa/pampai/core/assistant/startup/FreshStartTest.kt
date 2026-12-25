package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.assist.files.AssistPendingQuestions
import dev.pampa.pampai.core.assistant.db.ARCHIVE_STATE_FILE
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import dev.pampa.pampai.core.assistant.di.openDatabase
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * «Ricomincia con un archivio nuovo» (secondo giro della F12.pampai.1a): solo dopo la scelta della
 * persona; l'archivio vecchio resta intero col suo nome, quello nuovo ha un altro nome, i segni dei passi
 * «una volta» ripartono, e dopo un riavvio si apre ancora quello nuovo. Su file veri (Robolectric, SQLite
 * vero); tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FreshStartTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = context.getDatabasePath(PAMPAI_DB_NAME)
  private val dir: File get() = file.parentFile!!
  private val marksFile: File get() = File(context.filesDir, "pampai-passi.txt")
  private val opened = mutableListOf<PampaiDatabase>()

  /** Il database come lo da' Hilt: aperto alla prima richiesta riuscita, poi sempre quello; un errore non si tiene. */
  private inner class Database(private val recovery: DatabaseRecovery) : Provider<PampaiDatabase> {
    var instance: PampaiDatabase? = null

    override fun get(): PampaiDatabase = instance ?: openDatabase(context, recovery).also {
      instance = it
      opened += it
    }
  }

  private class Step(override val key: String) : DataStartupStep {
    override val order: Int = 10
    val runs = AtomicInteger()

    override suspend fun run() {
      runs.incrementAndGet()
    }
  }

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
    marksFile.delete()
  }

  @After
  fun chiudi() {
    opened.forEach { runCatching { it.close() } }
  }

  /** I file dell'archivio [name] che portano dati, coi loro byte. */
  private fun group(name: String): Map<String, ByteArray> =
    listOf("", "-wal", "-journal").mapNotNull { suffix -> File(dir, name + suffix).takeIf { it.exists() }?.let { name + suffix to it.readBytes() } }.toMap()

  private fun assertSameGroup(before: Map<String, ByteArray>, label: String, name: String = PAMPAI_DB_NAME) {
    val after = group(name)
    assertEquals("$label: ${dir.list()?.sorted()}", before.keys, after.keys)
    before.forEach { (file, bytes) -> assertTrue("$label: $file ha cambiato byte", bytes.contentEquals(after.getValue(file))) }
  }

  private fun titles(database: PampaiDatabase): List<String> =
    database.openHelper.readableDatabase.query("SELECT title FROM conversations").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

  /** Il testo scritto dentro altre app non resta senza la sua chat. */
  @Test
  fun `ricomincia - le domande scritte per le app se ne vanno`() = runBlocking {
    val recovery = DatabaseRecovery(context)
    file.writeBytes(ByteArray(4_096))
    val database = Database(recovery)
    val startup = DataStartup(setOf(DatabaseStartupStep(database)), FileDataStartupMarks(context), context)
    assertTrue(startup.ensureStarted() is DataStartupState.Failed)
    val questions = AssistPendingQuestions(context)
    questions.add("chat-di-prima", "Testo inventato della persona")
    // 2.0.2 (engine E-333): anche le mappe guardate dalle chat di prima.
    val seen = listOf(File(context.cacheDir, "fluid-map/abc.img"), File(context.filesDir, "mbgl-offline.db"))
    seen.forEach { it.parentFile!!.mkdirs(); it.writeText("prova") }
    assertNull(FreshStart(context, recovery, startup, questions).confirm("rovinato (inventato)"))
    assertTrue(seen.none { it.exists() })
    assertTrue(questions.of("chat-di-prima").isEmpty())
    assertTrue(context.getSharedPreferences("domande-dalle-app", Context.MODE_PRIVATE).all.isEmpty())
  }

  /**
   * Il giro intero: un archivio usato (un passo «una volta» gia' fatto, una conversazione), poi rovinato.
   * L'avvio si ferma e offre di ricominciare, e finche' la persona non sceglie non cambia niente. Dopo il
   * si': un file nuovo, il vecchio intero col suo nome, il passo rifatto sul nuovo, la storia che lo dice;
   * chiudere l'avviso non cambia lo stato, e un riavvio apre ancora quello nuovo.
   */
  @Test
  fun `ricomincia - vecchio intero, nuovo dopo`() = runBlocking {
    val memory = Step("memoria-inventata")
    val recovery = DatabaseRecovery(context)
    val first = Database(recovery)
    val startup = DataStartup(setOf(DatabaseStartupStep(first), memory), FileDataStartupMarks(context), context)
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    first.get().openHelper.writableDatabase.execSQL(
      "INSERT INTO conversations (id, title, createdAtMillis, updatedAtMillis, lastProvider, source, pinned, loadedGroupsJson, autoTitled, plugin, `temporary`, activeLeafId) " +
        "VALUES (1, 'Una chat inventata da tenere', 1000, 5000, 'groq', 'app', 0, NULL, 1, NULL, 0, NULL)",
    )
    first.get().close()
    assertEquals(1, memory.runs.get())

    // Il file si rovina (l'intestazione azzerata: «non e' un database»), e l'app riparte.
    RandomAccessFile(file, "rw").use { it.write(ByteArray(100)) }
    val damaged = group(PAMPAI_DB_NAME)
    val recovery2 = DatabaseRecovery(context)
    val second = Database(recovery2)
    val startup2 = DataStartup(setOf(DatabaseStartupStep(second), memory), FileDataStartupMarks(context), context)
    val failed = startup2.ensureStarted()
    assertTrue("$failed", failed is DataStartupState.Failed && failed.freshStart)
    assertEquals(1, memory.runs.get())
    // Senza la scelta niente cambia: nessuno stato nuovo, il gruppo uguale, e riprovare non cambia niente.
    assertTrue(startup2.ensureStarted() is DataStartupState.Failed)
    assertFalse(File(dir, ARCHIVE_STATE_FILE).exists())
    assertSameGroup(damaged, "prima della scelta")

    val fresh = FreshStart({ dir }, recovery2, startup2, now = { 5_000L })
    assertEquals(PAMPAI_DB_NAME, fresh.archiveInUse())
    assertNull(fresh.confirm("rovinato (inventato)"))

    assertEquals(DataStartupState.Ready, startup2.state.value)
    assertSameGroup(damaged, "dopo la scelta")
    val state = readArchiveState(dir)
    assertEquals("pampai-2.db", state.inUse)
    assertEquals(listOf(PAMPAI_DB_NAME), state.setAside.map { it.name })
    assertEquals("pampai-2.db", second.get().openHelper.databaseName)
    assertEquals(emptyList<String>(), titles(second.get()))
    assertEquals("il passo «una volta» non e' ripartito sull'archivio nuovo", 2, memory.runs.get())
    val history = recovery2.history.value
    assertEquals(RecoveryKind.FRESH_START, history?.kind)
    assertEquals(PAMPAI_DB_NAME, history?.movedTo)
    assertNull(recovery2.notice.value)

    // Chiudere l'avviso non cambia lo stato.
    recovery2.dismissHistory()
    assertEquals("pampai-2.db", readArchiveState(dir).inUse)
    second.get().close()

    // Il riavvio: tutto nuovo in memoria, dal disco.
    val recovery3 = DatabaseRecovery(context)
    assertNull("la storia vista torna dopo un riavvio", recovery3.history.value)
    val third = Database(recovery3)
    val startup3 = DataStartup(setOf(DatabaseStartupStep(third), memory), FileDataStartupMarks(context), context)
    assertEquals(DataStartupState.Ready, startup3.ensureStarted())
    assertEquals("pampai-2.db", third.get().openHelper.databaseName)
    assertEquals("il passo «una volta» e' girato di nuovo", 2, memory.runs.get())
    assertSameGroup(damaged, "dopo il riavvio")
  }

  /**
   * F12.pampai.6b2, giro 1 di correzioni (rilievo 4) · Col passaggio a un archivio nuovo se ne vanno anche i file delle chat
   * condivise (`ChatShareFiles.deleteAll`, collegato nel costruttore di Hilt): le chat di prima non sono piu' nell'archivio in
   * uso. Le uscite dell'engine restano. Senza la scelta («Ricomincia» rifiutato) non si tocca niente.
   */
  @Test
  fun `archivio nuovo - via i file condivisi`() = runBlocking {
    val shared = dev.pampa.pampai.core.assistant.chat.ChatShareFiles(context)
    shared.deleteAll()
    val chatFolder = File(shared.root(), "${dev.pampa.pampai.core.assistant.chat.ChatShareFiles.PREFIX}inventata").apply { mkdirs(); File(this, "Chat.md").writeText("# Chat") }
    val engineFolder = File(shared.root(), "abc123def456").apply { mkdirs(); File(this, "foto.png").writeText("x") }
    val ready = DataStartup(setOf(DatabaseStartupStep(Database(DatabaseRecovery(context)))), FileDataStartupMarks(context), context)
    assertEquals(DataStartupState.Ready, ready.ensureStarted())
    assertNotNull("senza fallimento niente cambia", FreshStart(context, DatabaseRecovery(context), ready, AssistPendingQuestions(context)).confirm("per sbaglio (inventato)"))
    assertTrue("rifiutato: la cartella resta", chatFolder.exists())

    // L'archivio si rovina; la persona sceglie di ricominciare.
    opened.forEach { runCatching { it.close() } }
    RandomAccessFile(file, "rw").use { it.write(ByteArray(100)) }
    val recovery = DatabaseRecovery(context)
    val startup = DataStartup(setOf(DatabaseStartupStep(Database(recovery))), FileDataStartupMarks(context), context)
    assertTrue(startup.ensureStarted() is DataStartupState.Failed)
    assertNull(FreshStart(context, recovery, startup, AssistPendingQuestions(context)).confirm("rovinato (inventato)"))
    assertFalse("i file delle chat condivise se ne vanno", chatFolder.exists())
    assertTrue("le uscite dell'engine restano", engineFolder.exists())
    shared.root().deleteRecursively()
    Unit
  }

  /** Con l'archivio aperto «Ricomincia» non fa niente: e' una scelta solo della pagina del fallimento. */
  @Test
  fun `ricomincia senza fallimento - niente cambia`() = runBlocking {
    val recovery = DatabaseRecovery(context)
    val startup = DataStartup(setOf(DatabaseStartupStep(Database(recovery))), FileDataStartupMarks(context), context)
    assertEquals(DataStartupState.Ready, startup.ensureStarted())

    val refused = FreshStart({ dir }, recovery, startup).confirm("per sbaglio (inventato)")

    assertNotNull(refused)
    assertFalse(File(dir, ARCHIVE_STATE_FILE).exists())
    assertEquals(PAMPAI_DB_NAME, readArchiveState(dir).inUse)
  }

  /**
   * Uno stato dell'archivio che non si legge: l'apertura si ferma (mai `pampai.db` in silenzio, che dopo
   * un «Ricomincia» e' quello messo da parte) e offre un archivio nuovo; un archivio nuovo non prende
   * mai il nome di un file che c'e' gia'.
   */
  @Test
  fun `stato illeggibile - fermata, poi nome libero`() {
    openDatabase(context, DatabaseRecovery(context)).close()
    val before = group(PAMPAI_DB_NAME)
    File(dir, ARCHIVE_STATE_FILE).writeText("una riga senza senso inventata\n")
    File(dir, "pampai-2.db").writeText("un file inventato di qualcun altro")

    val error = runCatching { openDatabase(context, DatabaseRecovery(context)) }.exceptionOrNull()

    assertTrue("$error", error is DatabaseUnavailableException && error.problem == DatabaseProblem.ARCHIVE_STATE)
    assertTrue((error as DatabaseUnavailableException).problem.freshStartOffered)
    assertSameGroup(before, "con lo stato illeggibile")

    val state = startFreshArchive(dir, "stato illeggibile (inventato)", 9_000L)

    assertEquals("pampai-3.db", state.inUse)
    assertEquals("un file inventato di qualcun altro", File(dir, "pampai-2.db").readText())
    val reopened = openDatabase(context, DatabaseRecovery(context)).also { opened += it }
    assertEquals("pampai-3.db", reopened.openHelper.databaseName)
    assertSameGroup(before, "dopo l'archivio nuovo")
  }
}
