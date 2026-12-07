package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryDefensesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var tempDir: File
  private lateinit var prefsName: String

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    tempDir = File(context.cacheDir, "def-test-${System.nanoTime()}").apply { mkdirs() }
    prefsName = "def-prefs-${System.nanoTime()}"
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
  }

  private fun recoveryWith(notice: RecoveryNotice? = null, history: RecoveryNotice? = null): DatabaseRecovery {
    val rec = mockk<DatabaseRecovery>()
    every { rec.notice } returns MutableStateFlow(notice)
    every { rec.history } returns MutableStateFlow(history)
    every { rec.persistentHistory() } returns history?.kind
    return rec
  }

  private fun step(vault: MemoryVault, recovery: DatabaseRecovery, dir: File = tempDir, prefs: String = prefsName) =
    MemoryMigrationStartupStep(
      dbProvider = { db },
      recoveryProvider = { recovery },
      vaultProvider = { vault },
      dbDirProvider = { dir },
      archiveNameProvider = { PAMPAI_DB_NAME },
      prefsProvider = { context.getSharedPreferences(prefs, Context.MODE_PRIVATE) },
      appLabelProvider = ProfileFieldLabels::knownAppLabel,
    )

  @Test
  fun recoveryNoticeStopsMigrationAndMarks() = runBlocking {
    for (kind in listOf(RecoveryKind.CORRUPTION_SEEN, RecoveryKind.BACKUP_FAILED)) {
      val localPrefs = "rec-${kind.name}-${System.nanoTime()}"
      db.memories().insert(MemoryEntity(text = "Ricordo protetto $kind", createdAtMillis = 1_000L, sourceConversationId = null))
      db.durable().profile(ProfileItem("p-$kind", "music.artist", "Artista $kind", "USER_STATEMENT", null, 1, "ACTIVE"))

      val store = AiMemoryStore.inMemory()
      val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
      val rec = recoveryWith(notice = RecoveryNotice(1_000L, "", "problema", kind, PAMPAI_DB_NAME))
      val s = step(vault, rec, prefs = localPrefs)
      s.run()

      assertEquals("Con $kind memoriaPassata resta 0", 0, s.memoriesMark())
      assertEquals("Con $kind profiloPassato resta 0", 0, s.profileMark())
      assertEquals(MemoryMigrationStartupStep.BLOCKED_RECOVERY_NOTICE, s.status.value.blockedReason)
      // F12.pampai.3 C5/R7: con un avviso aperto la cassaforte non si apre mai, nemmeno chiamando ensureOpen() direttamente.
      assertEquals("Con $kind la cassaforte non si apre", MemoryVaultState.NotOpened, vault.state.value)
      assertTrue("Con $kind ensureOpen() fallisce chiuso senza aprire il book", vault.ensureOpen() is MemoryVaultState.Unreadable)
      assertEquals(0, s.memoriesMark())
    }
  }

  @Test
  fun emptyMemoriesAndBrokenFileStopsMigration() = runBlocking {
    File(tempDir, "broken-20261206.db").writeText("archivio messo da parte")
    db.durable().profile(ProfileItem("p1", "music.artist", "Artista Prova", "USER_STATEMENT", null, 1, "ACTIVE"))

    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
    val s = step(vault, recoveryWith())
    s.run()

    assertEquals(0, s.memoriesMark())
    assertEquals(0, s.profileMark())
    assertEquals(MemoryMigrationStartupStep.BLOCKED_EMPTY_WITH_BROKEN, s.status.value.blockedReason)
    // F12.pampai.3 C5/R7: su un archivio sospetto la cassaforte non si apre mai, nemmeno con ensureOpen() diretto.
    assertEquals(MemoryVaultState.NotOpened, vault.state.value)
    assertTrue("Su archivio sospetto ensureOpen() fallisce chiuso", vault.ensureOpen() is MemoryVaultState.Unreadable)
    assertEquals(0, s.profileMark())
  }

  @Test
  fun unreadableVaultFallsBackReadOnlyNoWrites() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona la chitarra acustica", createdAtMillis = 1_000L, sourceConversationId = null, pinned = true))
    db.memories().insert(MemoryEntity(text = "Ricordo dimenticato", createdAtMillis = 2_000L, sourceConversationId = null, forgotten = true))

    var writeCalls = 0
    var deleteCalls = 0
    val brokenStore = object : AiMemoryStore {
      override suspend fun read(): ByteArray { throw IOException("cassaforte illeggibile di prova") }
      override suspend fun write(bytes: ByteArray) { writeCalls++ }
      override suspend fun delete() { deleteCalls++ }
    }
    val vault = MemoryVault({ AiMemoryBook.open(brokenStore, AiMemoryConfig()) }, Dispatchers.IO)
    val s = step(vault, recoveryWith())
    val startup = DataStartup(
      steps = setOf(s),
      marks = object : DataStartupMarks {
        override fun isDone(key: String) = false
        override fun markDone(key: String) = Unit
      },
      dispatcher = Dispatchers.IO,
    )

    // DataStartup resta Ready (non blocca l'utente fuori dalle chat), ma non scrive segni e non tocca il file.
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(0, writeCalls)
    assertEquals(0, deleteCalls)
    assertEquals(0, s.memoriesMark())
    assertEquals(0, s.profileMark())
    assertNotNull("Espone avviso chiaro", vault.problem)

    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertNotNull(repo.vaultProblem.value)
    // Ripiega in sola lettura sui ricordi non dimenticati di Room (mai lista vuota che copre i vecchi ricordi).
    val observed = repo.observeMemories().first()!!
    assertEquals(listOf("Suona la chitarra acustica"), observed.map { it.text })
    assertTrue(repo.prompt("che strumento suona?").text.contains("chitarra acustica"))

    // Le mutazioni ordinarie vengono rifiutate senza scrivere su Room ne' sulla cassaforte.
    assertEquals(
      AiMemoryProposalResult.OutcomeNotAllowed,
      repo.remember(AiMemoryProposal("Nuovo fatto"), AiMemorySource.Manual, confirmed = true).result,
    )
    assertFalse(repo.forget(observed.single().id))
    assertFalse(repo.setAutoSave(true))
    assertEquals(0, writeCalls)
    assertEquals(0, deleteCalls)
    assertEquals(1, db.memories().listAll().size)
    // R4: forgetAll() a cassaforte illeggibile aggiorna subito Room (e resta nel journal) senza toccare il file cassaforte.
    assertEquals(0, repo.forgetAll())
    assertEquals(0, writeCalls)
    assertEquals(0, deleteCalls)
    assertTrue(db.memories().listAll().isEmpty())
  }

  @Test
  fun forgetLegacyMarksRoomNoResurrection() = runBlocking {
    val id1 = db.memories().insert(MemoryEntity(text = "Fermata di prova Duomo", createdAtMillis = 1_000L, sourceConversationId = null))
    val id2 = db.memories().insert(MemoryEntity(text = "Beve caffè senza zucchero", createdAtMillis = 2_000L, sourceConversationId = null))

    val store1 = AiMemoryStore.inMemory()
    val vault1 = MemoryVault({ AiMemoryBook.open(store1, AiMemoryConfig()) }, Dispatchers.IO)
    step(vault1, recoveryWith(), prefs = "prefs-1-${System.nanoTime()}").run()

    val repo1 = MemoryRepository(vault1, db.memories(), db.durable())
    assertTrue(repo1.forget("legacy-$id1"))
    assertEquals(listOf(id2), db.memories().listActiveForMigration().map { it.id })

    // Simula perdita cassaforte: nuova cassaforte vuota e nuovo passaggio.
    val store2 = AiMemoryStore.inMemory()
    val vault2 = MemoryVault({ AiMemoryBook.open(store2, AiMemoryConfig()) }, Dispatchers.IO)
    step(vault2, recoveryWith(), prefs = "prefs-2-${System.nanoTime()}").run()

    val book2 = (vault2.state.value as MemoryVaultState.Ready).book
    assertEquals(listOf("Beve caffè senza zucchero"), book2.memories.value.map { it.text })
    assertTrue(book2.memories.value.none { it.id == "legacy-$id1" })
  }

  @Test
  fun forgetAllMarksAllRoomNoResurrection() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Ricordo alfa fittizio", createdAtMillis = 1_000L, sourceConversationId = null))
    db.memories().insert(MemoryEntity(text = "Ricordo beta fittizio", createdAtMillis = 2_000L, sourceConversationId = null))

    val store1 = AiMemoryStore.inMemory()
    val vault1 = MemoryVault({ AiMemoryBook.open(store1, AiMemoryConfig()) }, Dispatchers.IO)
    step(vault1, recoveryWith(), prefs = "prefs-all1-${System.nanoTime()}").run()

    val repo1 = MemoryRepository(vault1, db.memories(), db.durable())
    assertEquals(2, repo1.forgetAll())
    assertTrue(db.memories().listActiveForMigration().isEmpty())

    // Nuova cassaforte vuota + nuovo passaggio: nessun ricordo torna.
    val store2 = AiMemoryStore.inMemory()
    val vault2 = MemoryVault({ AiMemoryBook.open(store2, AiMemoryConfig()) }, Dispatchers.IO)
    step(vault2, recoveryWith(), prefs = "prefs-all2-${System.nanoTime()}").run()

    val book2 = (vault2.state.value as MemoryVaultState.Ready).book
    assertTrue(book2.memories.value.isEmpty())
  }
}
