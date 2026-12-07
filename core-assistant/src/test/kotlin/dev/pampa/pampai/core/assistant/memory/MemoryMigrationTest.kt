package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileDependency
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryMigrationTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var tempDir: File
  private lateinit var prefsName: String

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    tempDir = File(context.cacheDir, "mig-test-${System.nanoTime()}").apply { mkdirs() }
    prefsName = "mig-prefs-${System.nanoTime()}"
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
  }

  private fun memoryMarks(): DataStartupMarks = object : DataStartupMarks {
    private val done = mutableSetOf<String>()
    override fun isDone(key: String) = key in done
    override fun markDone(key: String) { done += key }
  }

  private fun stepFor(vault: MemoryVault): MemoryMigrationStartupStep = MemoryMigrationStartupStep(
    dbProvider = { db },
    recoveryProvider = { DatabaseRecovery(context) },
    vaultProvider = { vault },
    dbDirProvider = { tempDir },
    archiveNameProvider = { PAMPAI_DB_NAME },
    prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
    appLabelProvider = ProfileFieldLabels::knownAppLabel,
  )

  @Test
  fun importsLegacyWithSecretAndProfile() = runBlocking {
    val secretText = "Il mio codice PIN di prova è 654321"
    assertTrue(AiMemoryPolicy.looksSecret(secretText))

    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = 5L, pinned = true))
    db.memories().insert(MemoryEntity(text = secretText, createdAtMillis = 2_000L, sourceConversationId = 5L, pinned = false))
    db.memories().insert(MemoryEntity(text = "Ricordo gia' dimenticato", createdAtMillis = 2_500L, sourceConversationId = null, pinned = false, forgotten = true))

    val durable = db.durable()
    durable.grant(SourceGrant("g1", "dev.antigravity.classevivaexpressive", "cv.auth", "utente-finto", "Studente Prova", "grades", "2026-2027", 1, true, "gen", 9_999L))
    durable.evidence(
      ResearchEvidence("ev1", "j1", "g1", "rec1", "2026-Q1", "cv.grades", "8.5", null, 100L, 200L, "Europe/Rome", 3_000L, 3_100L, "PARTIAL", "FRESH", "{}", "h1", valid = true),
    )
    durable.profile(
      ProfileItem("p1", "school.grades", "Media alta in fisica", "INFERENCE", "j1", 1, "ACTIVE", "GROQ", "llama-3.1-8b-instant", "source-evidence-v1", "Solo primo quadrimestre"),
    )
    durable.profile(
      ProfileItem("p2", "school.absences", "Vecchio dato", "OBSERVATION", "j1", 1, "SUPERSEDED"),
    )
    durable.dependency(ProfileDependency("p1", "ev1"))
    durable.exclusion(ProfileExclusion("ex1", "cv.notes", "g1", null, unmapped = false))

    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
    val step = stepFor(vault)
    val startup = DataStartup(setOf(step), memoryMarks(), Dispatchers.IO)

    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, step.memoriesMark())
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, step.profileMark())

    val book = (vault.state.value as MemoryVaultState.Ready).book
    val texts = book.memories.value.map { it.text }
    assertTrue("Ricordo attivo migrato", texts.any { it.contains("4Z") })
    assertTrue("Riga looksSecret migrata nel book", texts.any { it == secretText })
    assertFalse("Riga forgotten esclusa dal passaggio", texts.any { it.contains("dimenticato") })
    val profileMem = book.memories.value.first { it.id == "profile-p1" }
    assertEquals("GROQ/llama-3.1-8b-instant", profileMem.derivedBy)
    assertEquals("Solo primo quadrimestre", profileMem.limitations)
    assertEquals(1, profileMem.evidence.size)
    assertEquals("g1", profileMem.evidence.single().grant)
    assertEquals(1, book.exclusions.value.size)

    // La riga looksSecret entra nel book ma non entra mai nel prompt.
    val prompt = book.prompt("qual è il mio codice PIN di prova")
    assertFalse(prompt.text.contains("654321"))
  }

  @Test
  fun secondRunHasZeroDuplicates() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Abitazione fittizia a Firenze", createdAtMillis = 1_000L, sourceConversationId = 1L, pinned = false))
    db.durable().profile(ProfileItem("p1", "music.artist", "Artista Inventato", "USER_STATEMENT", null, 1, "ACTIVE"))

    val store = AiMemoryStore.inMemory()
    val vault1 = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
    val step1 = stepFor(vault1)
    step1.run()
    val countAfterFirst = (vault1.state.value as MemoryVaultState.Ready).book.memories.value.size
    assertEquals(2, countAfterFirst)

    // Secondo avvio (anche resettando i segni per verificare l'idempotenza reale del book).
    context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
    val vault2 = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
    val step2 = stepFor(vault2)
    step2.run()
    val countAfterSecond = (vault2.state.value as MemoryVaultState.Ready).book.memories.value.size
    assertEquals(2, countAfterSecond)
  }

  @Test
  fun unmappedBlocksOnlyProfileUntilClear() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Preferisce il tè verde", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val durable = db.durable()
    durable.profile(ProfileItem("p1", "music.artist", "Band Fittizia", "USER_STATEMENT", null, 1, "ACTIVE"))
    durable.exclusion(ProfileExclusion("unmapped-1", null, null, null, unmapped = true))

    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig()) }, Dispatchers.IO)
    val step = stepFor(vault)

    step.run()
    assertEquals("memories passa anche con unmapped", MemoryMigrationStartupStep.TARGET_VERSION, step.memoriesMark())
    assertEquals("profilo aspetta finche' c'e' unmapped", 0, step.profileMark())
    assertEquals(1, step.status.value.profileBlockedByUnmapped)
    val book = (vault.state.value as MemoryVaultState.Ready).book
    assertEquals(1, book.memories.value.size)
    assertTrue(book.memories.value.none { it.id.startsWith("profile-") })

    // L'utente chiarisce/rimuove l'esclusione unmapped -> al giro dopo il profilo passa.
    durable.reenable("unmapped-1")
    step.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, step.profileMark())
    assertEquals(0, step.status.value.profileBlockedByUnmapped)
    assertTrue(book.memories.value.any { it.id == "profile-p1" })
  }
}
