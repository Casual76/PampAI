package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import java.io.File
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

/**
 * Prove della ricerca dentro la memoria unica (F12.pampai.3): C2 (un'autorita' sola, sincronia nei due versi),
 * C3 (1) (gara fra commit della sintesi e revoca) e C12 (esclusioni nei due versi, app bloccata e ricerca).
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResearchMemoryFixTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var tempDir: File
  private val prefsName = "research-fix-${System.nanoTime()}"

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    tempDir = File(context.cacheDir, "research-fix-${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
  }

  private val question = "Che musica ascolto di solito?"

  private suspend fun ResearchHarness.assertGone(why: String) {
    assertTrue("$why: niente in ResearchProfile.retrieve", retrieved().none { it.contains("strumentale fittizia") })
    assertFalse("$why: niente nel prompt del motore", promptBlock(question).contains("strumentale fittizia"))
  }

  // --- C2 ---

  @Test
  fun c2AcceptedStaysRetrievable() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    assertEquals(1, h.book().memories.value.size)
    assertTrue("Un fatto accettato resta usabile dalla ricerca", h.retrieved().any { it == RESEARCH_FACT })
  }

  @Test
  fun c2PendingHiddenEverywhere() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = false)
    h.run()
    assertEquals(1, h.book().pending.value.size)
    h.assertGone("In attesa di conferma")
  }

  @Test
  fun c2NoHidesFact() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = false)
    h.run()
    h.memory.answer(h.book().pending.value.single().id, accept = false)
    h.assertGone("Dopo «No»")
  }

  @Test
  fun c2UndoHidesFact() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    assertTrue(h.memory.undo(h.book().notices.value.single().id))
    h.assertGone("Dopo «Annulla»")
  }

  @Test
  fun c2ForgetHidesFact() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    assertTrue(h.memory.forget(h.book().memories.value.single().id))
    h.assertGone("Dopo «Dimentica»")
  }

  @Test
  fun c2ForgetExcludeHidesFact() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    assertTrue(h.memory.forgetAndExclude(h.book().memories.value.single().id))
    h.assertGone("Dopo «Dimentica e non imparare piu'»")
    assertTrue("L'esclusione vale anche per la ricerca", db.durable().exclusions().isNotEmpty())
  }

  @Test
  fun c2ForgetFieldDropsStatement() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.profile.correct("stmt-prova-1", "musica.genere", "Jazz di prova")
    assertTrue(h.memory.listAiMemories().any { it.text.contains("Jazz di prova") })
    h.profile.forget("musica.genere")
    assertTrue("«Dimentica campo» toglie anche il fatto detto dall'utente", h.memory.listAiMemories().none { it.text.contains("Jazz di prova") })
    assertFalse(h.memory.prompt("Che genere di musica preferisco?").text.contains("Jazz di prova"))
  }

  // --- C3 (1) ---

  @Test
  fun c3RevokeAfterCommitBlocksPublish() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.runner.afterSynthesisCommit = { h.sources.revoke(h.grantId) }
    h.run()
    val book = h.book()
    assertTrue("Revoca fra commit e pubblicazione: niente ricordi", book.memories.value.none { it.text.contains("strumentale fittizia") })
    assertTrue("e niente domande", book.pending.value.none { it.text.contains("strumentale fittizia") })
  }

  // --- C12 ---

  private fun stepFor(h: ResearchHarness) = MemoryMigrationStartupStep(
    dbProvider = { db },
    recoveryProvider = { DatabaseRecovery(context) },
    vaultProvider = { h.vault },
    dbDirProvider = { tempDir },
    archiveNameProvider = { PAMPAI_DB_NAME },
    prefsProvider = { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE) },
    appLabelProvider = ProfileFieldLabels::knownAppLabel,
  )

  @Test
  fun c12IncludeRemovesRoomExclusion() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    db.durable().exclusion(ProfileExclusion("ex-prova-1", "cv.notes", null, null, unmapped = false))
    val h = ResearchHarness(context, db, autoSave = true)
    stepFor(h).migrateIfReady()
    val migrated = h.book().exclusions.value.single()
    assertTrue(h.memory.includeExclusion(migrated))
    assertTrue("«Consenti» nella Memoria toglie l'esclusione anche dalla ricerca", db.durable().exclusions().none { it.key == "ex-prova-1" })
    stepFor(h).migrateIfReady()
    assertTrue("Al giro dopo non torna", h.book().exclusions.value.none { it == AiMemoryExclusion(key = "cv.notes") })
  }

  @Test
  fun c12KeepExclusionExists() {
    assertTrue(
      "ResearchProfile deve offrire «Mantieni l'esclusione» per un'esclusione unmapped",
      ResearchProfile::class.java.declaredMethods.any { it.name == "keepExclusion" },
    )
  }

  /** C12 prova 2: «Mantieni l'esclusione» senza fonti collegate: niente piu' unmapped, il profilo passa, e la memoria non impara da sola. */
  @Test
  fun c12KeepWithoutSourcesStopsAutoSave() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    db.durable().exclusion(ProfileExclusion("ex-unmapped-1", null, null, null, unmapped = true))
    val h = ResearchHarness(context, db, autoSave = true)
    val step = stepFor(h)
    step.migrateIfReady()
    assertEquals(1, step.status.value.profileBlockedByUnmapped)
    assertTrue(h.profile.keepExclusion("ex-unmapped-1"))
    step.migrateIfReady()
    assertEquals(0, step.status.value.profileBlockedByUnmapped)
    assertTrue("Il profilo passa nella memoria", step.status.value.profileMigrated)
    assertEquals("La protezione resta: niente apprendimento automatico", false, h.book().autoSave.value)
  }

  /** C12 prova 2: «Mantieni l'esclusione» con una fonte collegata: diventa un'esclusione concreta di quella fonte. */
  @Test
  fun c12KeepWithSourceExcludesGrant() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null, pinned = false))
    val h = ResearchHarness(context, db, autoSave = true)
    // La fonte e' collegata prima: un'esclusione da chiarire ferma ogni lettura della ricerca, collegamento compreso.
    h.sources.connect(h.read)
    db.durable().exclusion(ProfileExclusion("ex-unmapped-2", null, null, null, unmapped = true))
    assertTrue(h.profile.keepExclusion("ex-unmapped-2"))
    val rows = db.durable().exclusions()
    assertTrue("Niente piu' esclusioni da chiarire", rows.none { ProfileFieldLabels.isUnmappedForMigration(it) })
    assertTrue("L'esclusione resta, per la fonte collegata", rows.any { it.grantId == h.grantId })
    val step = stepFor(h)
    step.migrateIfReady()
    assertEquals(0, step.status.value.profileBlockedByUnmapped)
    assertTrue(step.status.value.profileMigrated)
    assertTrue("Nella memoria l'esclusione e' della fonte", h.book().exclusions.value.any { it.grant == h.grantId })
  }

  @Test
  fun c12BlockedAppStopsResearch() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    assertTrue(h.memory.setAppBlocked(h.pkg, true))
    h.run()
    val book = h.book()
    assertTrue("App bloccata: la sua ricerca non ripropone di nascosto", book.memories.value.none { it.text.contains("strumentale fittizia") })
    assertTrue(book.pending.value.none { it.text.contains("strumentale fittizia") })
  }
}
