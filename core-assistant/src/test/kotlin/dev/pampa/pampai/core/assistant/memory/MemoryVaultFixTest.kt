package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

/**
 * Prove della cassaforte, del passaggio e della durabilita' fra cassaforte e Room (F12.pampai.3: C1, C3(3), C5, C6).
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryVaultFixTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var tempDir: File
  private lateinit var prefsName: String
  private val recoveryDir: File get() = context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    tempDir = File(context.cacheDir, "vault-fix-${System.nanoTime()}").apply { mkdirs() }
    prefsName = "vault-fix-prefs-${System.nanoTime()}"
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
    listOf("$PAMPAI_DB_NAME.storia", "$PAMPAI_DB_NAME.storia-vista", "$PAMPAI_DB_NAME.recovered").forEach { File(recoveryDir, it).delete() }
  }

  private fun marks(): DataStartupMarks = object : DataStartupMarks {
    private val done = mutableSetOf<String>()
    override fun isDone(key: String) = key in done
    override fun markDone(key: String) { done += key }
  }

  private fun stepFor(vault: MemoryVault, database: () -> PampaiDatabase = { db }, archive: () -> String = { PAMPAI_DB_NAME }) =
    MemoryMigrationStartupStep(
      dbProvider = database,
      recoveryProvider = { DatabaseRecovery(context) },
      vaultProvider = { vault },
      dbDirProvider = { tempDir },
      archiveNameProvider = archive,
      prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
      appLabelProvider = ProfileFieldLabels::knownAppLabel,
    )

  private fun vaultOn(store: AiMemoryStore, config: AiMemoryConfig = AiMemoryConfig()) =
    MemoryVault({ AiMemoryBook.open(store, config) }, Dispatchers.IO)

  /** Un deposito che si legge ma non si scrive (disco pieno, errore di cifratura). */
  private class ReadOnlyStore(private val inner: AiMemoryStore = AiMemoryStore.inMemory()) : AiMemoryStore {
    override suspend fun read(): ByteArray? = inner.read()
    override suspend fun write(bytes: ByteArray) = throw IOException("disco di prova pieno")
    override suspend fun delete() = inner.delete()
  }

  /** Una tabella `memories` che fallisce una volta al primo segno «dimenticato» (un'interruzione fra cassaforte e Room). */
  private fun flakyDao(real: MemoryDao, fail: AtomicBoolean) = object : MemoryDao by real {
    override suspend fun markForgotten(id: Long) {
      if (fail.getAndSet(false)) throw IOException("interruzione di prova")
      real.markForgotten(id)
    }
    override suspend fun markAllForgotten() {
      if (fail.getAndSet(false)) throw IOException("interruzione di prova")
      real.markAllForgotten()
    }
  }

  private fun ready(vault: MemoryVault) = vault.state.value as MemoryVaultState.Ready

  // --- C1 ---

  @Test
  fun c1WriteFailDoesNotBlockStartup() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val vault = vaultOn(ReadOnlyStore())
    val step = stepFor(vault)
    val startup = DataStartup(setOf(step), marks(), Dispatchers.IO)
    assertEquals("La scrittura fallita non chiude fuori dalle chat", DataStartupState.Ready, startup.ensureStarted())
    assertEquals("Nessun segno scritto", 0, step.memoriesMark())
    assertNotNull("Il motivo del blocco e' esposto", step.status.value.blockedReason)
  }

  // --- C3 (3) ---

  @Test
  fun c3UnreadableRevokeAppliedOnRetry() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store, AiMemoryConfig(autoSave = true))
    seed.remember(
      AiMemoryProposal(
        "Ascolta spesso musica strumentale fittizia", key = "musica.gusti", origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-prova-1", grant = "g-prova", app = "dev.prova.fonte")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    seed.close()
    val fail = AtomicBoolean(true)
    val vault = MemoryVault({ if (fail.get()) throw IOException("cassaforte di prova illeggibile") else AiMemoryBook.open(store) }, Dispatchers.IO)
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertTrue(vault.ensureOpen() is MemoryVaultState.Unreadable)
    repo.forgetFromGrant("g-prova")
    val seen = CopyOnWriteArrayList<List<String>>()
    val watcher = CoroutineScope(Dispatchers.Unconfined).launch {
      vault.state.collect { s -> if (s is MemoryVaultState.Ready) seen += s.book.memories.value.map { it.text } }
    }
    fail.set(false)
    vault.retryOpen()
    watcher.cancel()
    assertTrue(seen.isNotEmpty())
    assertTrue("La revoca vale prima che la UI veda la cassaforte", seen.all { list -> list.none { it.contains("strumentale fittizia") } })
  }

  // --- C5 ---

  @Test
  fun c5LostVaultReimportsActive() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    db.memories().insert(MemoryEntity(text = "Ricordo gia' dimenticato di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false, forgotten = true))
    stepFor(vaultOn(AiMemoryStore.inMemory())).migrateIfReady()
    // La cassaforte si perde da sola (dati dell'app ripristinati a meta'): i segni restano a 7.
    val lost = vaultOn(AiMemoryStore.inMemory())
    val step = stepFor(lost)
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, step.memoriesMark())
    step.migrateIfReady()
    val texts = ready(lost).book.memories.value.map { it.text }
    assertTrue("I ricordi non dimenticati tornano", texts.any { it.contains("4Z") })
    assertFalse("Quelli dimenticati no", texts.any { it.contains("dimenticato") })
  }

  @Test
  fun b1FreshStartOpensOwnVault() = runBlocking {
    // B1 (Opus giro 2): dopo «Ricomincia con un archivio nuovo» (`pampai-2.db`), la sua sezione dedicata
    // (`ai-memory-pampai-2`) e' vergine e deve aprirsi ed essere usabile senza toccare l'archivio vecchio `pampai.db`.
    startFreshArchive(tempDir, "prova", 1_000L)
    val opens = AtomicInteger(0)
    val vault = MemoryVault({ opens.incrementAndGet(); AiMemoryBook.open(AiMemoryStore.inMemory()) }, Dispatchers.IO)
    val step = stepFor(vault, archive = { "pampai-2.db" })
    DataStartup(setOf(step), marks(), Dispatchers.IO).ensureStarted()
    assertEquals("Archivio nuovo isolato: apre la propria sezione dedicata", 1, opens.get())
    assertTrue("La cassaforte del nuovo archivio e' Ready", vault.state.value is MemoryVaultState.Ready)
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, step.memoriesMark())
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertTrue("Si possono salvare nuovi ricordi nel nuovo archivio", repo.add("Nuovo ricordo post-ricomincia", null, 2_000L) != -1L)
    // I segni dell'archivio vecchio restano intatti (0).
    assertEquals(0, context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getInt(MemoryMigrationStartupStep.memoriesMarkKey(PAMPAI_DB_NAME), 0))
  }

  @Test
  fun c5SuspiciousOriginalNoOpen() = runBlocking {
    // Sull'archivio originario (`pampai.db`) con memories vuota, segni a 0 e file broken-*, opener non parte mai.
    File(tempDir, "broken-20261207.db").writeText("vecchio archivio rotto")
    val opens = AtomicInteger(0)
    val vault = MemoryVault({ opens.incrementAndGet(); AiMemoryBook.open(AiMemoryStore.inMemory()) }, Dispatchers.IO)
    val step = stepFor(vault, archive = { PAMPAI_DB_NAME })
    DataStartup(setOf(step), marks(), Dispatchers.IO).ensureStarted()
    assertEquals("Archivio originario sospetto: la cassaforte non si apre nemmeno", 0, opens.get())
    assertEquals("E nessun 7 con 0 = 0", 0, step.memoriesMark())
    assertEquals(MemoryMigrationStartupStep.BLOCKED_EMPTY_WITH_BROKEN, step.status.value.blockedReason)
  }

  @Test
  fun c5DismissedResetStillBlocks() = runBlocking {
    recoveryDir.mkdirs()
    File(recoveryDir, "$PAMPAI_DB_NAME.storia").writeText("1000\npampai.db\nprova\nRESET\n\n")
    val recovery = DatabaseRecovery(context)
    assertNotNull(recovery.history.value)
    recovery.dismissHistory()
    val step = stepFor(vaultOn(AiMemoryStore.inMemory()))
    step.migrateIfReady()
    assertEquals("Avviso chiuso: la storia RESET blocca lo stesso su memories vuota", 0, step.memoriesMark())
  }

  @Test
  fun c5ArchiveSwitchSeparatesIds() = runBlocking {
    // R12 (Neon P8): controllo diretto della nomenclatura sezioni per archivio.
    assertEquals(AiMemoryBook.VaultSectionName, MemoryVault.sectionFor(null))
    assertEquals(AiMemoryBook.VaultSectionName, MemoryVault.sectionFor(PAMPAI_DB_NAME))
    assertEquals("${AiMemoryBook.VaultSectionName}-pampai-2", MemoryVault.sectionFor("pampai-2.db"))
    var archive = PAMPAI_DB_NAME
    val stores = mutableMapOf<String, AiMemoryStore>()
    val vault = MemoryVault({ AiMemoryBook.open(stores.getOrPut(archive) { AiMemoryStore.inMemory() }) }, Dispatchers.IO)
    db.memories().insert(MemoryEntity(text = "Ricordo del primo archivio di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    stepFor(vault, archive = { archive }).migrateIfReady()
    // «Ricomincia»: un archivio nuovo, con un id 1 tutto suo.
    val second = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      second.memories().insert(MemoryEntity(text = "Ricordo del secondo archivio di prova", createdAtMillis = 2_000L, sourceConversationId = null, pinned = false))
      archive = "pampai-2.db"
      stepFor(vault, database = { second }, archive = { archive }).migrateIfReady()
      val texts = ready(vault).book.memories.value.map { it.text }
      assertTrue("Il legacy-1 del secondo archivio entra", texts.any { it.contains("secondo archivio") })
      assertFalse("Quello del primo non si mescola", texts.any { it.contains("primo archivio") })
    } finally {
      second.close()
    }
  }

  @Test
  fun c5RetryOpenNeverEmptyReady() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val fail = AtomicBoolean(true)
    val vault = MemoryVault({ if (fail.get()) throw IOException("cassaforte di prova illeggibile") else AiMemoryBook.open(AiMemoryStore.inMemory()) }, Dispatchers.IO)
    val step = stepFor(vault)
    step.migrateIfReady()
    val seen = CopyOnWriteArrayList<Int>()
    val watcher = CoroutineScope(Dispatchers.Unconfined).launch {
      vault.state.collect { s -> if (s is MemoryVaultState.Ready) seen += s.book.memories.value.size }
    }
    fail.set(false)
    vault.retryOpen()
    step.migrateIfReady()
    watcher.cancel()
    assertTrue(seen.isNotEmpty())
    assertTrue("Mai una cassaforte pronta e vuota prima del passaggio", seen.all { it > 0 })
  }

  // --- C6 ---

  private suspend fun migrated(vault: MemoryVault) {
    stepFor(vault).migrateIfReady()
  }

  @Test
  fun c6ForgetRetryAfterRoomFailure() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val vault = vaultOn(AiMemoryStore.inMemory())
    migrated(vault)
    val fail = AtomicBoolean(true)
    val repo = MemoryRepository(vault, flakyDao(db.memories(), fail), db.durable())
    runCatching { repo.forget("legacy-1") }
    repo.forget("legacy-1")
    assertTrue("Dopo la riprova Room sa che e' dimenticato", db.memories().listAll().isEmpty())
    assertTrue(ready(vault).book.memories.value.none { it.id == "legacy-1" })
  }

  @Test
  fun c6ForgetAllKeepsRoomAligned() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    db.memories().insert(MemoryEntity(text = "Abita in una citta' di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val vault = vaultOn(AiMemoryStore.inMemory())
    migrated(vault)
    val fail = AtomicBoolean(true)
    val repo = MemoryRepository(vault, flakyDao(db.memories(), fail), db.durable())
    runCatching { repo.forgetAll() }
    val bookEmpty = ready(vault).book.memories.value.isEmpty()
    val roomEmpty = db.memories().listAll().isEmpty()
    assertEquals("Un'interruzione non lascia la cassaforte vuota e Room piena", bookEmpty, roomEmpty)
    repo.forgetAll()
    assertTrue(ready(vault).book.memories.value.isEmpty())
    assertTrue(db.memories().listAll().isEmpty())
  }

  @Test
  fun c6ForgetExcludeSyncsAllRemoved() = runBlocking {
    val durable = db.durable()
    durable.profile(ProfileItem("p0", "musica", "Ama la musica fittizia", "INFERENCE", null, 1, "ACTIVE"))
    durable.profile(ProfileItem("p1", "musica.gusti", "Ascolta jazz fittizio", "INFERENCE", null, 1, "ACTIVE"))
    durable.profile(ProfileItem("p2", "musica.artista", "Artista Inventato Beta", "OBSERVATION", null, 1, "ACTIVE"))
    val vault = vaultOn(AiMemoryStore.inMemory())
    migrated(vault)
    val repo = MemoryRepository(vault, db.memories(), durable)
    assertEquals(3, ready(vault).book.memories.value.size)
    assertTrue(repo.forgetAndExclude("profile-p0"))
    assertTrue(ready(vault).book.memories.value.isEmpty())
    val statuses = durable.allProfile().associate { it.id to it.status }
    assertEquals("Tutti i ricordi tolti dall'esclusione sono dimenticati anche in Room", mapOf("p0" to "FORGOTTEN", "p1" to "FORGOTTEN", "p2" to "FORGOTTEN"), statuses)
  }

  @Test
  fun c6DedupedTwinStaysForgotten() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 2_000L, sourceConversationId = null, pinned = false))
    val vault = vaultOn(AiMemoryStore.inMemory())
    migrated(vault)
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertEquals(1, ready(vault).book.memories.value.size)
    assertTrue(repo.forget(ready(vault).book.memories.value.single().id))
    assertTrue("La riga gemella deduplicata non risorge", db.memories().listAll().isEmpty())
  }

  @Test
  fun c6CorrectUpdatesRoomText() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val vault = vaultOn(AiMemoryStore.inMemory())
    migrated(vault)
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertNotNull(repo.correct("legacy-1", "Suona il violino di prova"))
    assertEquals("Room ha il testo corretto", "Suona il violino di prova", db.memories().listAll().single().text)
  }
}
