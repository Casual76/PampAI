package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryExtractor
import dev.antigravity.fluidengine.ai.memory.AiMemoryLimits
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryTurn
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.RecoveryKind
import dev.pampa.pampai.core.assistant.db.RecoveryNotice
import dev.pampa.pampai.core.assistant.durable.ProfileDependency
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.research.ProfileQuery
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.research.TrancheResult
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prove rosse → verdi del giro finale (R1–R8, R12) su cassaforte, ricerca e Room.
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryR2VaultTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var tempDir: File
  private lateinit var prefsName: String

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    tempDir = File(context.cacheDir, "r2-vault-${System.nanoTime()}").apply { mkdirs() }
    prefsName = "r2-prefs-${System.nanoTime()}"
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
  }

  private fun vaultOn(store: AiMemoryStore, config: AiMemoryConfig = AiMemoryConfig()) =
    MemoryVault({ AiMemoryBook.open(store, config) }, Dispatchers.IO)

  private fun recoveryWith(notice: RecoveryNotice? = null, history: RecoveryNotice? = null): DatabaseRecovery {
    val rec = mockk<DatabaseRecovery>()
    every { rec.notice } returns MutableStateFlow(notice)
    every { rec.history } returns MutableStateFlow(history)
    every { rec.persistentHistory() } returns history?.kind
    return rec
  }

  private fun stepFor(
    vault: MemoryVault,
    recovery: DatabaseRecovery = recoveryWith(),
    prefs: SharedPreferences = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
    archive: () -> String = { PAMPAI_DB_NAME },
  ) = MemoryMigrationStartupStep(
    dbProvider = { db },
    recoveryProvider = { recovery },
    vaultProvider = { vault },
    dbDirProvider = { tempDir },
    archiveNameProvider = archive,
    prefsProvider = { prefs },
    appLabelProvider = ProfileFieldLabels::knownAppLabel,
  )

  private class ToggleableStore(
    private val inner: AiMemoryStore = AiMemoryStore.inMemory(),
    val failWrite: AtomicBoolean = AtomicBoolean(false),
  ) : AiMemoryStore {
    override suspend fun read(): ByteArray? = inner.read()
    override suspend fun write(bytes: ByteArray) {
      if (failWrite.get()) throw IOException("scrittura bloccata di prova")
      inner.write(bytes)
    }
    override suspend fun delete() = inner.delete()
  }

  private fun wrappingPrefs(
    delegate: SharedPreferences,
    failCommitOnPut: AtomicBoolean = AtomicBoolean(false),
    failCommitOnRemove: AtomicBoolean = AtomicBoolean(false),
    onGetInt: (String) -> Unit = {},
  ): SharedPreferences = object : SharedPreferences by delegate {
    override fun getInt(key: String?, defValue: Int): Int {
      if (key != null) onGetInt(key)
      return delegate.getInt(key, defValue)
    }

    override fun edit(): SharedPreferences.Editor {
      val ed = delegate.edit()
      var hasPut = false
      var hasRemove = false
      return object : SharedPreferences.Editor by ed {
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
          hasPut = true
          ed.putInt(key, value)
          return this
        }
        override fun remove(key: String?): SharedPreferences.Editor {
          hasRemove = true
          ed.remove(key)
          return this
        }
        override fun commit(): Boolean {
          if (hasRemove && failCommitOnRemove.get()) return false
          if (hasPut && failCommitOnPut.get()) return false
          return ed.commit()
        }
      }
    }
  }

  // --- R1 ---

  @Test
  fun r1ChatExcludeKeepsResearchAllowed() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    val chatMem = h.memory.remember(
      AiMemoryProposal("Preferisce una dieta mediterranea fittizia", key = "cibo.dieta"),
      AiMemorySource.chat(1L),
      confirmed = true,
    ).memory!!
    assertTrue(h.memory.forget(chatMem.id, exclude = true))

    val cvRead = ResearchRead(
      SourceSelection("dev.pampa.cv.prova", "dev.pampa.cv.prova.tools", "cv", "studente-prova", "Studente", "2026-2027", "grades"),
      "registro_dati",
      buildJsonObject {
        put("account", "studente-prova"); put("studente", "Studente"); put("anno", "2026-2027"); put("sezione", "grades")
      },
      false,
    )
    assertTrue("Escludere cibo.dieta non blocca Fluidify", h.foundation.readAllowed(h.read))
    assertTrue("Escludere cibo.dieta non blocca ClasseViva", h.foundation.readAllowed(cvRead))
    assertTrue("ResearchSources.connect su Fluidify passa", h.sources.connect(h.read).enabled)
    assertTrue("Ricerca su Fluidify si completa", h.run() is TrancheResult.Completed)

    // Invece escludere un campo di ricerca blocca quel campo, lasciando libero ClasseViva.
    val researchMem = h.book().memories.value.first { it.key == "fluidify.history_records" }
    assertTrue(h.memory.forget(researchMem.id, exclude = true))
    assertFalse("Escludere fluidify.history_records blocca Fluidify", h.foundation.readAllowed(h.read))
    assertTrue("ClasseViva resta consentita", h.foundation.readAllowed(cvRead))
  }

  // --- R2 ---

  @Test
  fun r2UpdateUndoSyncsProfile() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    val ev = db.durable().validEvidence().single()
    val p2 = ProfileItem("p-update-2", ev.field, "Ascolta rock strumentale fittizio", "INFERENCE", ev.jobId, 999L, status = "PENDING")
    db.durable().profile(p2)
    db.durable().dependency(ProfileDependency(p2.id, ev.id))
    val prop2 = AiMemoryProposal(
      text = MemoryRoomSync.researchText(ev.field, p2.value),
      key = AiMemoryProposal.normalizeKey(ev.field),
      observedAtMillis = 200_000L,
      value = p2.value,
      origin = AiMemory.OriginInference,
      evidence = listOf(AiMemoryEvidence(ev.id, grant = ev.grantId, app = h.pkg, record = ev.recordKey, field = ev.field)),
    )
    val outcome = h.memory.rememberResearch(p2.id, prop2, AiMemorySource.research(h.pkg, "Fluidify"))
    assertEquals(AiMemoryProposalResult.OutcomeUpdated, outcome.result)
    assertTrue(h.memory.undo(outcome.notice!!.id))

    val retrieved = h.retrieved()
    assertFalse("Dopo Annulla la versione annullata sparisce da retrieve: $retrieved", retrieved.any { it.contains("rock") })
    assertTrue("La versione ripristinata resta coerente in retrieve: $retrieved", retrieved.any { it == RESEARCH_FACT })
  }

  @Test
  fun r2UpdateNoOldResurrection() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    val ev = db.durable().validEvidence().single()
    val p2 = ProfileItem("p-update-2", ev.field, "Ascolta rock strumentale fittizio", "INFERENCE", ev.jobId, 999L, status = "PENDING")
    db.durable().profile(p2)
    db.durable().dependency(ProfileDependency(p2.id, ev.id))
    val prop2 = AiMemoryProposal(
      text = MemoryRoomSync.researchText(ev.field, p2.value),
      key = AiMemoryProposal.normalizeKey(ev.field),
      observedAtMillis = 200_000L,
      value = p2.value,
      origin = AiMemory.OriginInference,
      evidence = listOf(AiMemoryEvidence(ev.id, grant = ev.grantId, app = h.pkg, record = ev.recordKey, field = ev.field)),
    )
    val outcome = h.memory.rememberResearch(p2.id, prop2, AiMemorySource.research(h.pkg, "Fluidify"))
    assertEquals(AiMemoryProposalResult.OutcomeUpdated, outcome.result)

    val retrieved = h.retrieved()
    assertEquals("Solo il valore aggiornato resta attivo in retrieve", listOf(p2.value), retrieved)
    assertTrue(h.memory.forget(outcome.memory!!.id))
    assertTrue("Dimenticare B non fa risorgere A", h.retrieved().isEmpty())
  }

  @Test
  fun r2CorrectUserStmtSupersedes() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    assertEquals(ResearchProfile.Correction.Saved, h.profile.correct("stmt-1", "cv.grades", "media 7 di prova"))
    val mem = h.book().memories.value.single()
    assertNotNull(h.memory.correct(mem.id, "Voti: media 9 di prova"))

    val retrieved = h.profile.retrieve(ProfileQuery(listOf("cv.grades"))).map { it.item.value }
    assertFalse("Il vecchio USER_STATEMENT non torna in retrieve: $retrieved", retrieved.any { it.contains("media 7") })
  }

  @Test
  fun r2ExcludeCleansPendingProfile() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = false)
    h.run()
    assertTrue(db.durable().allProfile().any { it.status == MemoryRoomSync.PENDING })
    h.memory.exclude(AiMemoryExclusion(key = "fluidify.history_records"))
    assertTrue("exclude chiude anche le righe PENDING in aria_profile", db.durable().allProfile().none { it.status == MemoryRoomSync.PENDING })
  }

  // --- R3 ---

  @Test
  fun r3CorrectWriteFailNotSaved() = runBlocking {
    val toggle = ToggleableStore()
    val h = ResearchHarness(context, db, autoSave = true, store = toggle)
    h.book() // apre il book
    toggle.failWrite.set(true)
    val outcome = h.profile.correct("stmt-io", "cv.grades", "media 8 di prova")
    assertNotEquals("Errore scrittura book non deve restituire Saved", ResearchProfile.Correction.Saved, outcome)
    assertNull("Room non deve divergere dal book", db.durable().profile("stmt-io"))
  }

  @Test
  fun r3CorrectLimitNotSaved() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true, limits = AiMemoryLimits(maxMemories = 1))) }, Dispatchers.IO)
    val memory = MemoryRepository(vault, db.memories(), db.durable())
    memory.remember(AiMemoryProposal("Occupa l'unico posto disponibile", key = "altro.fatto"), AiMemorySource.Manual, confirmed = true)
    val h = ResearchHarness(context, db, autoSave = true)
    val limitedProfile = ResearchProfile(h.foundation, h.sources, h.clock, h.setup, memory)
    val outcome = limitedProfile.correct("stmt-lim", "cv.grades", "media 8 di prova")
    assertNotEquals("OutcomeLimitReached non deve restituire Saved", ResearchProfile.Correction.Saved, outcome)
    assertNull("Room non deve divergere su OutcomeLimitReached", db.durable().profile("stmt-lim"))
  }

  @Test
  fun r3ForgetLeavesFieldLearnable() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    assertEquals(ResearchProfile.Correction.Saved, h.profile.correct("stmt-1", "fluidify.history_records", "Jazz di prova"))
    h.profile.forget("fluidify.history_records")
    assertTrue("Dichiarazione rimossa dal book", h.memory.listAiMemories().none { it.text.contains("Jazz di prova") })
    assertTrue("ResearchProfile.forget non scrive esclusioni in aria_exclusions", db.durable().exclusions().isEmpty())
    assertTrue("Il campo resta leggibile", h.foundation.readAllowed(h.read))
    assertTrue("Il campo resta nuovamente apprendibile", h.run() is TrancheResult.Completed)
  }

  @Test
  fun r3ForgetKeyQueuedWhenUnreadable() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store, AiMemoryConfig(autoSave = true))
    seed.remember(AiMemoryProposal("Genere: Jazz fittizio", key = "musica.genere"), AiMemorySource.Manual, confirmed = true)
    seed.close()

    val fail = AtomicBoolean(true)
    val vault = MemoryVault({ if (fail.get()) throw IOException("illeggibile") else AiMemoryBook.open(store) }, Dispatchers.IO)
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertTrue(vault.ensureOpen() is MemoryVaultState.Unreadable)
    repo.forgetKey("musica.genere")

    fail.set(false)
    val ready = vault.retryOpen() as MemoryVaultState.Ready
    assertTrue("forgetKey accodato a cassaforte illeggibile va applicato alla retryOpen", ready.book.memories.value.isEmpty())
  }

  // --- R4 ---

  @Test
  fun r4RevokeWriteFailStillBlocked() = runBlocking {
    val toggle = ToggleableStore()
    val h = ResearchHarness(context, db, autoSave = true, store = toggle)
    h.run()
    assertTrue(h.memory.prompt("Che musica ascolto?").text.contains("strumentale fittizia"))

    toggle.failWrite.set(true)
    h.sources.revoke(h.grantId)

    assertTrue(
      "Con scrittura book fallita l'intento resta nel journal",
      h.vault.journal.intents(null).any { it.op == MemoryIntent.FORGET_GRANT && it.grant == h.grantId },
    )
    assertFalse(
      "memory.prompt non manda un fatto il cui grant e' revocato in aria_grants",
      h.memory.prompt("Che musica ascolto?").text.contains("strumentale fittizia"),
    )
  }

  @Test
  fun r4UnreadableForgetClearsProfile() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val h = ResearchHarness(context, db, autoSave = true, store = store)
    h.run()
    assertTrue(h.retrieved().isNotEmpty())

    val unreadableVault = MemoryVault({ throw IOException("cassaforte illeggibile") }, Dispatchers.IO)
    val unreadableRepo = MemoryRepository(unreadableVault, db.memories(), db.durable())
    assertTrue(unreadableVault.ensureOpen() is MemoryVaultState.Unreadable)
    unreadableRepo.forgetFromApp(h.pkg)
    assertTrue("forgetFromApp su Unreadable svuota subito ResearchProfile.retrieve", h.retrieved().isEmpty())

    // Anche forgetAll su Unreadable deve svuotare subito aria_profile.
    val h2 = ResearchHarness(context, db, autoSave = true)
    h2.run()
    assertTrue(h2.retrieved().isNotEmpty())
    val unreadableVault2 = MemoryVault({ throw IOException("cassaforte illeggibile") }, Dispatchers.IO)
    val unreadableRepo2 = MemoryRepository(unreadableVault2, db.memories(), db.durable())
    assertTrue(unreadableVault2.ensureOpen() is MemoryVaultState.Unreadable)
    unreadableRepo2.forgetAll()
    assertTrue("forgetAll su Unreadable svuota subito ResearchProfile.retrieve", h2.retrieved().isEmpty())
  }

  @Test
  fun r4ReadOnlyScopesForgetAllArchive() = runBlocking {
    val vault = MemoryVault({ throw IOException("illeggibile") }, Dispatchers.IO)
    vault.bindArchive("pampai-1.db")
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertTrue(vault.ensureOpen() is MemoryVaultState.Unreadable)
    repo.forgetAll()

    // Cambio archivio su un archivio nuovo: il FORGET_ALL di pampai-1.db non deve nascondere pampai-2.db.
    vault.bindArchive("pampai-2.db")
    db.memories().insert(MemoryEntity(text = "Ricordo del secondo archivio", createdAtMillis = 2_000L, sourceConversationId = null))
    assertTrue(vault.ensureOpen() is MemoryVaultState.Unreadable)
    val rows = repo.listAiMemories()
    assertTrue("FORGET_ALL su pampai-1.db non nasconde pampai-2.db", rows.any { it.text.contains("secondo archivio") })
  }

  // --- R5 ---

  @Test
  fun r5RetryOpenRaceWithRevoke() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store, AiMemoryConfig(autoSave = true))
    seed.remember(
      AiMemoryProposal("Fatto uno da revocare prima", key = "k.uno", origin = AiMemory.OriginInference, evidence = listOf(AiMemoryEvidence("e1", grant = "g-1"))),
      AiMemorySource.research("dev.a", "App A"),
      confirmed = true,
    )
    seed.remember(
      AiMemoryProposal("Fatto due revocato durante retryOpen", key = "k.due", origin = AiMemory.OriginInference, evidence = listOf(AiMemoryEvidence("e2", grant = "g-2"))),
      AiMemorySource.research("dev.b", "App B"),
      confirmed = true,
    )
    seed.close()

    val enteredApply = CompletableDeferred<Unit>()
    val releaseApply = CompletableDeferred<Unit>()
    val realDao = db.memories()
    val barrierDao = object : MemoryDao by realDao {
      override suspend fun listAll(): List<MemoryEntity> {
        if (!enteredApply.isCompleted) {
          enteredApply.complete(Unit)
          releaseApply.await()
        }
        return realDao.listAll()
      }
    }

    val fail = AtomicBoolean(true)
    val vault = MemoryVault({ if (fail.get()) throw IOException("illeggibile") else AiMemoryBook.open(store) }, Dispatchers.IO)
    val repo = MemoryRepository(vault, barrierDao, db.durable())
    assertTrue(vault.ensureOpen() is MemoryVaultState.Unreadable)
    repo.forgetFromGrant("g-1")

    val readySnapshots = CopyOnWriteArrayList<List<String>>()
    val watcher = CoroutineScope(Dispatchers.Unconfined).launch {
      vault.state.collect { s -> if (s is MemoryVaultState.Ready) readySnapshots += s.book.memories.value.map { it.text } }
    }

    fail.set(false)
    val retryJob = launch(Dispatchers.IO) { vault.retryOpen() }
    withTimeout(5_000L) { enteredApply.await() }
    // Revoca concorrente mentre retryOpen ha gia' letto journal.intents()!
    val revokeJob = launch(Dispatchers.IO) { repo.forgetFromGrant("g-2") }
    revokeJob.join()
    releaseApply.complete(Unit)
    retryJob.join()
    watcher.cancel()

    assertTrue(readySnapshots.isNotEmpty())
    assertTrue(
      "Quando Ready e' pubblicato, il fatto revocato durante retryOpen non deve esserci: $readySnapshots",
      readySnapshots.all { list -> list.none { it.contains("Fatto due") } },
    )
  }

  @Test
  fun r5CorruptJournalFailClosed() = runBlocking {
    val file = File(tempDir, MemoryJournal.FILE_NAME).apply { writeText("{corrotto non json") }
    val journal = MemoryJournal(file)
    val failed = runCatching { journal.intents(null) }.isFailure
    assertTrue("Un MemoryJournal corrotto su disco deve fallire (fail-closed), mai sembrare vuoto", failed)

    val opens = AtomicInteger(0)
    val vault = MemoryVault({ opens.incrementAndGet(); AiMemoryBook.open(AiMemoryStore.inMemory()) }, journal, Dispatchers.IO)
    assertTrue("ensureOpen su journal corrotto fallisce chiuso (Unreadable)", vault.ensureOpen() is MemoryVaultState.Unreadable)
    assertTrue("retryOpen su journal corrotto non pubblica Ready", vault.retryOpen() is MemoryVaultState.Unreadable)
    assertEquals("Con journal corrotto opener non parte", 0, opens.get())
  }

  // --- R6 ---

  @Test
  fun r6LostVaultNoSentinelPoison() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = null))
    val basePrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    stepFor(vaultOn(AiMemoryStore.inMemory()), prefs = basePrefs).migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, basePrefs.getInt(MemoryMigrationStartupStep.memoriesMarkKey(PAMPAI_DB_NAME), 0))

    // Cassaforte persa (nuovo store vuoto), e la rimozione prefs fallisce al primo giro (simulazione crash prima di remove).
    val lostStore = AiMemoryStore.inMemory()
    val failRemove = AtomicBoolean(true)
    val flakyPrefs = wrappingPrefs(basePrefs, failCommitOnRemove = failRemove)
    stepFor(vaultOn(lostStore), prefs = flakyPrefs).migrateIfReady()

    // Al riavvio successivo (remove ora riesce) sullo STESSO lostStore, i dati Room devono comunque essere reimportati!
    failRemove.set(false)
    val vault2 = vaultOn(lostStore)
    stepFor(vault2, prefs = flakyPrefs).migrateIfReady()
    val texts = (vault2.state.value as MemoryVaultState.Ready).book.memories.value.map { it.text }
    assertTrue("Il book vuoto non doveva essere contaminato dalla sentinella: $texts", texts.any { it.contains("4Z") })
  }

  @Test
  fun r6PrefsCommitFalseSetsBlocked() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null))
    val basePrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    val failingPrefs = wrappingPrefs(basePrefs, failCommitOnPut = AtomicBoolean(true))
    val step = stepFor(vaultOn(AiMemoryStore.inMemory()), prefs = failingPrefs)
    val status = step.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED, status.blockedReason)
    assertFalse(status.memoriesMigrated)
  }

  @Test
  fun r6FirstOpenMigratesOnce() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null))
    val basePrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    val markReads = AtomicInteger(0)
    val expectedKey = MemoryMigrationStartupStep.memoriesMarkKey(PAMPAI_DB_NAME)
    val countingPrefs = wrappingPrefs(basePrefs, onGetInt = { k -> if (k == expectedKey) markReads.incrementAndGet() })
    val step = stepFor(vaultOn(AiMemoryStore.inMemory()), prefs = countingPrefs)
    step.migrateIfReady()
    // 1 lettura nella difesa iniziale + 1 sola esecuzione di migrateLocked (non 2!).
    assertEquals("migrateLocked deve girare una sola volta alla prima apertura", 2, markReads.get())
  }

  // --- R7 ---

  @Test
  fun r7SuspiciousBlocksDirectEnsure() = runBlocking {
    // 1. Su archivio originario sospetto non ancora migrato (segni 0), anche ensureOpen/prompt diretto resta bloccato.
    File(tempDir, "broken-20261207.db").writeText("archivio rotto")
    val opens = AtomicInteger(0)
    val vault = MemoryVault({ opens.incrementAndGet(); AiMemoryBook.open(AiMemoryStore.inMemory()) }, Dispatchers.IO)
    val step = stepFor(vault)
    step.run()

    val repo = MemoryRepository(vault, db.memories(), db.durable())
    repo.prompt("che classe frequento?")
    vault.ensureOpen()

    assertEquals("Su archivio sospetto non migrato opener non deve mai partire", 0, opens.get())
    assertFalse("La cassaforte non deve diventare Ready su archivio sospetto", vault.state.value is MemoryVaultState.Ready)

    // 2. Con avviso di recupero APERTO (CORRUPTION_SEEN), blocca anche con segni a 7 e su archivio nuovo.
    val prefs2 = context.getSharedPreferences("r7-notice-${System.nanoTime()}", Context.MODE_PRIVATE)
    prefs2.edit()
      .putInt(MemoryMigrationStartupStep.memoriesMarkKey("pampai-2.db"), MemoryMigrationStartupStep.TARGET_VERSION)
      .putInt(MemoryMigrationStartupStep.profileMarkKey("pampai-2.db"), MemoryMigrationStartupStep.TARGET_VERSION)
      .commit()
    val opens2 = AtomicInteger(0)
    val vault2 = MemoryVault({ opens2.incrementAndGet(); AiMemoryBook.open(AiMemoryStore.inMemory()) }, Dispatchers.IO)
    val activeNotice = recoveryWith(notice = RecoveryNotice(1_000L, "", "corruzione", RecoveryKind.CORRUPTION_SEEN, "pampai-2.db"))
    val step2 = stepFor(vault2, recovery = activeNotice, prefs = prefs2, archive = { "pampai-2.db" })
    step2.run()
    vault2.ensureOpen()
    assertEquals("Con avviso di recupero aperto opener resta bloccato anche con segni 7", 0, opens2.get())
    assertTrue(vault2.state.value is MemoryVaultState.Unreadable)
  }

  @Test
  fun r7PreparerWriteFailNotReady() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Frequenta la 4Z al liceo immaginario Volta", createdAtMillis = 1_000L, sourceConversationId = null))
    val toggle = ToggleableStore(failWrite = AtomicBoolean(true))
    val vault = vaultOn(toggle)
    val step = stepFor(vault)
    val repo = MemoryRepository(vault, db.memories(), db.durable())

    step.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED, step.status.value.blockedReason)
    assertTrue("Con preparatore fallito (write_failed) lo stato deve essere Unreadable, non Ready", vault.state.value is MemoryVaultState.Unreadable)
    assertEquals(listOf("Frequenta la 4Z al liceo immaginario Volta"), repo.observeMemories().first()!!.map { it.text })

    toggle.failWrite.set(false)
    val reopened = vault.retryOpen()
    assertTrue("Dopo retryOpen con scrittura riuscita diventa Ready", reopened is MemoryVaultState.Ready)
    assertEquals(1, (reopened as MemoryVaultState.Ready).book.memories.value.size)
  }

  // --- R8 ---

  @Test
  fun r8CorrectThenForgetDropsTwin() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 1_000L, sourceConversationId = null))
    db.memories().insert(MemoryEntity(text = "Suona il flauto di prova", createdAtMillis = 2_000L, sourceConversationId = null))
    val vault = vaultOn(AiMemoryStore.inMemory())
    stepFor(vault).migrateIfReady()
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    val id = (vault.state.value as MemoryVaultState.Ready).book.memories.value.single().id

    assertNotNull(repo.correct(id, "Suona il violino di prova"))
    assertTrue(repo.forget(id))
    assertTrue("Anche la riga gemella deduplicata deve risultare forgotten=1", db.memories().listAll().isEmpty())

    // Anche dopo perdita della cassaforte nessuna riga risorge.
    val vault2 = vaultOn(AiMemoryStore.inMemory())
    stepFor(vault2, prefs = context.getSharedPreferences("$prefsName-2", Context.MODE_PRIVATE)).migrateIfReady()
    assertTrue((vault2.state.value as MemoryVaultState.Ready).book.memories.value.isEmpty())
  }

  // --- R12 ---

  private suspend fun seedMultiAppPending(h: ResearchHarness, itemId: String, value: String): AiMemoryProposal {
    val durable = db.durable()
    durable.grant(SourceGrant("g-a", "com.prova.a", "auth.a", "u", null, "history_records", null, 1, true, "gen-a", Long.MAX_VALUE))
    durable.grant(SourceGrant("g-b", "com.prova.b", "auth.b", "u", null, "grades", null, 1, true, "gen-b", Long.MAX_VALUE))
    durable.evidence(ResearchEvidence("ev-a", "j-m", "g-a", "r-a", "p1", "fluidify.history_records", "v1", null, 0L, 1L, "UTC", 1L, 1L, "PARTIAL", "FRESH", "{}", "ha", true))
    durable.evidence(ResearchEvidence("ev-b", "j-m", "g-b", "r-b", "p1", "fluidify.history_records", "v2", null, 0L, 1L, "UTC", 1L, 1L, "PARTIAL", "FRESH", "{}", "hb", true))
    durable.profile(ProfileItem(itemId, "fluidify.history_records", value, "INFERENCE", "j-m", 1L, status = MemoryRoomSync.PENDING))
    durable.dependency(ProfileDependency(itemId, "ev-a"))
    durable.dependency(ProfileDependency(itemId, "ev-b"))
    return AiMemoryProposal(
      text = MemoryRoomSync.researchText("fluidify.history_records", value),
      key = "fluidify.history_records",
      value = value,
      origin = AiMemory.OriginInference,
      evidence = listOf(
        AiMemoryEvidence("ev-a", grant = "g-a", app = "com.prova.a", record = "r-a", field = "fluidify.history_records"),
        AiMemoryEvidence("ev-b", grant = "g-b", app = "com.prova.b", record = "r-b", field = "fluidify.history_records"),
      ),
    )
  }

  @Test
  fun r12MultiAppBlockedPublish() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    assertTrue(h.memory.setAppBlocked("com.prova.b", true))
    val proposal = seedMultiAppPending(h, "p-multi-1", "Inferenza multi-app bloccata")
    val out = h.memory.rememberResearch("p-multi-1", proposal, AiMemorySource.research(null, null))
    assertEquals(AiMemoryProposalResult.OutcomeNotAllowed, out.result)
    assertTrue(h.book().memories.value.isEmpty())
    assertEquals(MemoryRoomSync.FORGOTTEN, db.durable().profile("p-multi-1")?.status)
  }

  @Test
  fun r12MultiAppBlockedClosesPending() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = false)
    val proposal = seedMultiAppPending(h, "p-multi-2", "Inferenza multi-app pendente")
    val out = h.memory.rememberResearch("p-multi-2", proposal, AiMemorySource.research(null, null))
    assertEquals(AiMemoryProposalResult.OutcomePending, out.result)
    assertEquals(1, h.book().pending.value.size)

    assertTrue(h.memory.setAppBlocked("com.prova.b", true))
    assertTrue("Bloccare com.b deve chiudere la domanda multi-app pendente", h.book().pending.value.isEmpty())
    assertEquals(MemoryRoomSync.FORGOTTEN, db.durable().profile("p-multi-2")?.status)
  }

  @Test
  fun r12MultiAppBlockedRefusesAnswer() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = false)
    val proposal = seedMultiAppPending(h, "p-multi-3", "Inferenza multi-app da confermare")
    val out = h.memory.rememberResearch("p-multi-3", proposal, AiMemorySource.research(null, null))
    val askId = out.notice!!.id
    // Simula app gia' bloccata nel book (es. su riavvio o stato pregresso) prima di answer(accept=true).
    h.book().setAppBlocked("com.prova.b", true)
    val answered = h.memory.answer(askId, accept = true)
    assertEquals(AiMemoryProposalResult.OutcomeNotAllowed, answered.result)
    assertTrue(h.book().memories.value.isEmpty())
    assertEquals(MemoryRoomSync.FORGOTTEN, db.durable().profile("p-multi-3")?.status)
  }

  @Test
  fun r12ForgetAndBlockAppExists() = runBlocking {
    val h = ResearchHarness(context, db, autoSave = true)
    h.run()
    assertEquals(1, h.book().memories.value.size)
    val removed = h.memory.forgetAndBlockApp(h.pkg)
    assertEquals(1, removed)
    assertTrue("forgetAndBlockApp rimuove i ricordi dell'app", h.book().memories.value.isEmpty())
    assertTrue("forgetAndBlockApp blocca anche l'app", h.memory.isAppBlocked(h.pkg))
    assertTrue("forgetAndBlockApp pulisce anche Room", h.retrieved().isEmpty())

    // Anche su cassaforte Unreadable: persiste l'intento atomico nel journal e lo applica alla retryOpen.
    val store2 = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store2, AiMemoryConfig(autoSave = true))
    seed.remember(
      AiMemoryProposal("Fatto da app bloccabile", key = "app.fatto", origin = AiMemory.OriginInference, evidence = listOf(AiMemoryEvidence("e-ab", app = "dev.prova.blocco"))),
      AiMemorySource.app("dev.prova.blocco", "App Blocco"),
      confirmed = true,
    )
    seed.close()
    val fail = AtomicBoolean(true)
    val vault2 = MemoryVault({ if (fail.get()) throw IOException("illeggibile") else AiMemoryBook.open(store2) }, Dispatchers.IO)
    val repo2 = MemoryRepository(vault2, db.memories(), db.durable())
    assertTrue(vault2.ensureOpen() is MemoryVaultState.Unreadable)
    repo2.forgetAndBlockApp("dev.prova.blocco")
    fail.set(false)
    val ready = vault2.retryOpen() as MemoryVaultState.Ready
    assertTrue("Dopo retryOpen il ricordo e' rimosso", ready.book.memories.value.isEmpty())
    assertTrue("Dopo retryOpen l'app e' bloccata", "dev.prova.blocco" in ready.book.blockedApps.value)
  }

  // --- B1 + Rifiniture Sol giro 2 ---

  @Test
  fun b1MigratedResetArchiveOpens() = runBlocking {
    // B1 (Opus giro 2): storia RESET + tabella memories Room vuota + book gia' popolato con segni a 7 -> si apre!
    val store = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store, AiMemoryConfig())
    seed.remember(AiMemoryProposal("Ricordo gia' nella cassaforte"), AiMemorySource.Manual, confirmed = true)
    seed.close()

    val prefs = context.getSharedPreferences("b1-migrated-${System.nanoTime()}", Context.MODE_PRIVATE)
    prefs.edit()
      .putInt(MemoryMigrationStartupStep.memoriesMarkKey(PAMPAI_DB_NAME), MemoryMigrationStartupStep.TARGET_VERSION)
      .putInt(MemoryMigrationStartupStep.profileMarkKey(PAMPAI_DB_NAME), MemoryMigrationStartupStep.TARGET_VERSION)
      .commit()

    val vault = vaultOn(store)
    val resetHistory = recoveryWith(history = RecoveryNotice(1_000L, "broken.db", "reset", RecoveryKind.RESET, PAMPAI_DB_NAME))
    val step = stepFor(vault, recovery = resetHistory, prefs = prefs)
    step.run()

    val state = vault.ensureOpen()
    assertTrue("Archivio gia' migrato con vecchia storia RESET deve aprire la cassaforte", state is MemoryVaultState.Ready)
    assertEquals(listOf("Ricordo gia' nella cassaforte"), (state as MemoryVaultState.Ready).book.memories.value.map { it.text })
  }

  @Test
  fun r1UpgradeCleansSpuriousChatExcl() = runBlocking {
    // Sol R1: un'esclusione spuria `memoria:cibo.dieta|||` rimasta dal ramo precedente viene ripulita all'avvio.
    db.durable().exclusion(ProfileExclusion("memoria:cibo.dieta|||", "cibo.dieta", null, null, false))
    val h = ResearchHarness(context, db, autoSave = true)
    assertFalse("Prima della pulizia l'esclusione spuria blocca la lettura", h.foundation.readAllowed(h.read))

    stepFor(h.vault).migrateIfReady()

    assertTrue("Dopo la migrazione la riga spuria e' rimossa e Fluidify puo' leggere", h.foundation.readAllowed(h.read))
  }

  @Test
  fun r2ExcludeOneGrantKeepsOtherPend() = runBlocking {
    // Sol R2: escludere la fonte Fluidify (`field = null, grant = g-fl`) non cancella il PENDING di ClasseViva (`g-cv`).
    val h = ResearchHarness(context, db, autoSave = false)
    db.durable().grant(SourceGrant("g-fl", "com.prova.fl", "com.prova.fl.tools", "u1", null, "history_records", null, 1, true, "gen-fl", Long.MAX_VALUE))
    db.durable().grant(SourceGrant("g-cv", "com.prova.cv", "com.prova.cv.tools", "u1", "s1", "grades", "2026-2027", 1, true, "gen-cv", Long.MAX_VALUE))
    db.durable().evidence(ResearchEvidence("ev-fl", "j1", "g-fl", "r-fl", "p-fl", "fluidify.history_records", "{}", null, 1_000L, 2_000L, "UTC", 1_000L, 1_000L, "PARTIAL", "FRESH", "{}", "h1", true))
    db.durable().evidence(ResearchEvidence("ev-cv", "j2", "g-cv", "r-cv", "p-cv", "cv.grades", "{}", null, 1_000L, 2_000L, "UTC", 1_000L, 1_000L, "PARTIAL", "FRESH", "{}", "h2", true))
    db.durable().profile(ProfileItem("pend-fl", "fluidify.history_records", "Ascolta jazz", "INFERENCE", "j1", 1, MemoryRoomSync.PENDING))
    db.durable().profile(ProfileItem("pend-cv", "cv.grades", "Media otto", "INFERENCE", "j2", 1, MemoryRoomSync.PENDING))
    db.durable().dependency(ProfileDependency("pend-fl", "ev-fl"))
    db.durable().dependency(ProfileDependency("pend-cv", "ev-cv"))

    h.profile.exclude(ProfileExclusion("excl-fl", null, "g-fl", null, false))

    assertEquals("Il PENDING di Fluidify viene dimenticato", MemoryRoomSync.FORGOTTEN, db.durable().profile("pend-fl")?.status)
    assertEquals("Il PENDING di ClasseViva resta intatto", MemoryRoomSync.PENDING, db.durable().profile("pend-cv")?.status)
  }

  @Test
  fun r3CorrectKeptFailsAndFamilyForget() = runBlocking {
    // Sol R3 (a): se l'orologio torna indietro e il book restituisce OutcomeKept, correct NON deve dire Saved.
    var now = 200_000L
    val clock = object : ResearchClock {
      override fun wall(): Long = now
      override fun tick(): Long = now
    }
    val h = ResearchHarness(context, db, autoSave = true)
    val profile = ResearchProfile(h.foundation, h.sources, clock, h.setup, h.memory)
    assertEquals(ResearchProfile.Correction.Saved, profile.correct("p-a", "music.artist", "Valore A recente"))
    now = 50_000L
    val older = profile.correct("p-b", "music.artist", "Valore B vecchio")
    assertEquals("OutcomeKept non deve diventare Saved", ResearchProfile.Correction.Failed, older)
    assertTrue("Room conserva Valore A", db.durable().allProfile().any { it.status == MemoryRoomSync.ACTIVE && it.value == "Valore A recente" })
    assertTrue("Room non salva Valore B", db.durable().allProfile().none { it.value == "Valore B vecchio" })

    // Sol R3 (b): forget su un campo della famiglia dimentica l'intera famiglia anche nel book.
    h.book().remember(
      AiMemoryProposal(MemoryRoomSync.researchText("fluidify.history_records", "Ascolta folk"), key = "fluidify.history_records", value = "Ascolta folk", origin = AiMemory.OriginInference),
      AiMemorySource.research(h.pkg, "Fluidify"),
      confirmed = true,
    )
    h.book().remember(
      AiMemoryProposal(MemoryRoomSync.researchText("fluidify.history_artist_counts", "Artista folk"), key = "fluidify.history_artist_counts", value = "Artista folk", origin = AiMemory.OriginInference),
      AiMemorySource.research(h.pkg, "Fluidify"),
      confirmed = true,
    )
    profile.forget("fluidify.history_records")
    assertTrue("Anche history_artist_counts (stessa famiglia) e' rimosso dal book", h.book().memories.value.none { it.key == "fluidify.history_artist_counts" })
  }

  @Test
  fun r4RevokeWriteFailInvalidatesBook() = runBlocking {
    // Sol R4 + Opus m1: dopo errore di scrittura in revoca, il book in memoria si chiude (Unreadable) cosi' afterTurn
    // non legge l'indice vecchio; inoltre una prova invalidata resta bloccata anche se il grant viene riconnesso.
    val toggle = ToggleableStore()
    val h = ResearchHarness(context, db, autoSave = true, store = toggle)
    h.run()
    val evId = h.book().memories.value.single().evidence.single().id

    toggle.failWrite.set(true)
    h.sources.revoke(h.grantId)

    assertTrue("Scrittura revoca fallita porta la cassaforte in Unreadable", h.vault.state.value is MemoryVaultState.Unreadable)
    val spyExtractor = mockk<AiMemoryExtractor>() // mock stretto: qualunque chiamata farebbe fallire il test!
    val after = h.memory.afterTurn(
      AiMemoryTurn(conversationId = 1L, userText = "Mi piace la musica strumentale", previousAnswer = null, atMillis = 1_000L),
      spyExtractor,
    )
    assertEquals("Con book chiuso in Unreadable l'estrattore non parte con l'indice vecchio", dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy.SkipRefused, after.extraction.skipped)

    // Anche se il grant torna enabled in Room ma la vecchia prova ha valid=0, il fatto vecchio resta bloccato.
    db.durable().grant(db.durable().grant(h.grantId)!!.copy(enabled = true))
    assertEquals(true, db.durable().invalidatedEvidenceIds().contains(evId))
    toggle.failWrite.set(false)
    val freshVault = MemoryVault({ AiMemoryBook.open(toggle, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
    val freshRepo = MemoryRepository(freshVault, db.memories(), db.durable())
    assertFalse("Prova invalidata resta filtrata dal prompt anche a grant riabilitato", freshRepo.prompt("Che musica ascolto?").text.contains("strumentale fittizia"))
  }

  @Test
  fun r5LateUnreadableDoesNotDeleteNew() = runBlocking {
    // Sol R5: se retryOpen ha gia' drenato l'intento e pubblicato Ready, un onUnreadable tardivo non tocca Room.
    val journal = MemoryJournal(null)
    val intent = MemoryIntent("i-late-1", MemoryIntent.FORGET_KEY, key = "music.artist")
    journal.addIntent(intent)
    journal.removeIntent(intent.id)
    val ran = AtomicBoolean(false)
    val res = journal.runIfIntentPending(
      id = intent.id,
      isReady = { true },
      onPending = { ran.set(true); 1 },
      onAlreadyApplied = { 0 },
    )
    assertEquals(0, res)
    assertFalse("onUnreadable tardivo non deve eseguire dopo che l'intento e' gia' stato drenato", ran.get())
  }

  @Test
  fun r6FailedMarkClearRetriesBeforeA() = runBlocking {
    // Sol R6: se remove(segni).commit() fallisce (mutando la RAM di Android), al retry non parte Passaggio A finche' remove non riesce!
    db.memories().insert(MemoryEntity(text = "Suona il pianoforte di prova", createdAtMillis = 1_000L, sourceConversationId = null))
    val basePrefs = context.getSharedPreferences("r6-ram-${System.nanoTime()}", Context.MODE_PRIVATE)
    val failRemove = AtomicBoolean(false)
    // Simula SharedPreferencesImpl di Android: remove() muta la mappa in memoria anche se commit() torna false!
    val ramMutatingPrefs = object : SharedPreferences by basePrefs {
      override fun edit(): SharedPreferences.Editor {
        val ed = basePrefs.edit()
        var hasRemove = false
        return object : SharedPreferences.Editor by ed {
          override fun remove(key: String?): SharedPreferences.Editor {
            hasRemove = true
            ed.remove(key)
            return this
          }
          override fun commit(): Boolean {
            ed.commit() // muta RAM
            return !(hasRemove && failRemove.get())
          }
        }
      }
    }
    val initialStep = stepFor(vaultOn(AiMemoryStore.inMemory()), prefs = ramMutatingPrefs)
    initialStep.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.TARGET_VERSION, initialStep.memoriesMark())

    // Cassaforte persa + rimozione segni fallisce su disco:
    failRemove.set(true)
    val lostVault = vaultOn(AiMemoryStore.inMemory())
    val lostStep = stepFor(lostVault, prefs = ramMutatingPrefs)
    val s1 = lostStep.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED, s1.blockedReason)
    assertTrue(lostVault.state.value is MemoryVaultState.Unreadable)

    // Secondo tentativo via retryOpen con remove ancora in errore: NON deve far partire Passaggio A!
    assertTrue("Passaggio A non parte finche' remove.commit() non riesce", lostVault.retryOpen() is MemoryVaultState.Unreadable)
    assertEquals(MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED, lostStep.status.value.blockedReason)

    // Ora remove.commit() riesce -> retryOpen migra tutto pulitamente.
    failRemove.set(false)
    assertTrue(lostVault.retryOpen() is MemoryVaultState.Ready)
    assertEquals(listOf("Suona il pianoforte di prova"), (lostVault.state.value as MemoryVaultState.Ready).book.memories.value.map { it.text })
  }

  @Test
  fun r7SecondMigrationFailUnreadable() = runBlocking {
    // Sol R7: dopo Passaggio A Ready con esclusione unmapped, chiarire l'esclusione e fallire Passaggio B chiude in Unreadable.
    db.memories().insert(MemoryEntity(text = "Ricordo base A", createdAtMillis = 1_000L, sourceConversationId = null))
    db.durable().exclusion(ProfileExclusion("u-1", "campo_ignoto", null, null, unmapped = true))
    db.durable().profile(ProfileItem("p-b", "music.artist", "Artista B", "USER_STATEMENT", null, 1, MemoryRoomSync.ACTIVE))

    val toggle = ToggleableStore()
    val vault = vaultOn(toggle)
    val step = stepFor(vault)
    val s1 = step.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.BLOCKED_UNMAPPED_EXCLUSIONS, s1.blockedReason)
    assertTrue("Con solo unmapped in attesa la cassaforte resta Ready per Passaggio A", vault.state.value is MemoryVaultState.Ready)

    // L'utente risolve l'esclusione ma la scrittura di Passaggio B fallisce:
    db.durable().reenable("u-1")
    toggle.failWrite.set(true)
    val s2 = step.migrateIfReady()
    assertEquals(MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED, s2.blockedReason)
    assertTrue("Seconda migrazione fallita chiude la cassaforte in Unreadable", vault.state.value is MemoryVaultState.Unreadable)
  }

  @Test
  fun r8CorrectRoomFirstKeepsForgotten() = runBlocking {
    // Sol R8: correct aggiorna Room prima del book (rollback se il book fallisce) e non riattiva righe gia' forgotten.
    val id1 = db.memories().insert(MemoryEntity(text = "Corre tre volte a settimana", createdAtMillis = 1_000L, sourceConversationId = null))
    val id2 = db.memories().insert(MemoryEntity(text = "Corre tre volte a settimana!", createdAtMillis = 2_000L, sourceConversationId = null))
    val toggle = ToggleableStore()
    val vault = vaultOn(toggle)
    stepFor(vault).migrateIfReady()
    val repo = MemoryRepository(vault, db.memories(), db.durable())

    toggle.failWrite.set(true)
    val failed = runCatching { repo.correct("legacy-$id1", "Corre cinque volte a settimana") }.isFailure
    assertTrue(failed)
    assertEquals("Dopo rollback Room conserva il testo originale", "Corre tre volte a settimana", db.memories().listAll().first { it.id == id1 }.text)
    assertEquals("Anche il gemello conserva il testo originale", "Corre tre volte a settimana!", db.memories().listAll().first { it.id == id2 }.text)

    // updateTextIfActive non riattiva mai una riga marcata forgotten = 1.
    db.memories().markForgotten(id2)
    db.memories().updateTextIfActive(id2, "Non deve riattivarsi")
    assertTrue("La riga forgotten resta fuori da listAll", db.memories().listAll().none { it.id == id2 })
  }

  @Test
  fun r3FamilyForgetQueuesAllOnFail() = runBlocking {
    // Sol giro 3 R3: se la prima chiave fallisce la scrittura del book, le chiavi successive della famiglia entrano comunque nel journal.
    val toggle = ToggleableStore()
    val h = ResearchHarness(context, db, autoSave = true, store = toggle)
    h.book().remember(
      AiMemoryProposal(MemoryRoomSync.researchText("fluidify.history_records", "Ascolta folk"), key = "fluidify.history_records", value = "Ascolta folk", origin = AiMemory.OriginInference),
      AiMemorySource.research(h.pkg, "Fluidify"),
      confirmed = true,
    )
    h.book().remember(
      AiMemoryProposal(MemoryRoomSync.researchText("fluidify.history_artist_counts", "Artista folk"), key = "fluidify.history_artist_counts", value = "Artista folk", origin = AiMemory.OriginInference),
      AiMemorySource.research(h.pkg, "Fluidify"),
      confirmed = true,
    )
    toggle.failWrite.set(true)
    h.profile.forget("fluidify.history_records")
    toggle.failWrite.set(false)
    val reopened = h.vault.retryOpen() as MemoryVaultState.Ready
    assertTrue("Tutte le chiavi della famiglia devono essere rimosse alla retryOpen", reopened.book.memories.value.isEmpty())
  }

  @Test
  fun r4JournalWriteFailClosesReady() = runBlocking {
    // Sol giro 3 R4: se fallisce anche la scrittura preventiva del journal con book Ready, il book si chiude in Unreadable.
    val journalTarget = File(tempDir, "journal-fail-target")
    val store = AiMemoryStore.inMemory()
    val seed = AiMemoryBook.open(store, AiMemoryConfig(autoSave = true))
    seed.remember(
      AiMemoryProposal("Fatto da revocare", key = "k.rev", origin = AiMemory.OriginInference, evidence = listOf(AiMemoryEvidence("e-r", grant = "g-r"))),
      AiMemorySource.research("dev.a", "App A"),
      confirmed = true,
    )
    seed.close()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }, MemoryJournal(journalTarget), Dispatchers.IO)
    val repo = MemoryRepository(vault, db.memories(), db.durable())
    assertTrue(vault.ensureOpen() is MemoryVaultState.Ready)
    // Ora rende non scrivibile la destinazione (directory non vuota -> writeAtomically fallisce su commit).
    journalTarget.mkdirs()
    File(journalTarget, "blocker").writeText("x")
    assertTrue(runCatching { repo.forgetFromGrant("g-r") }.isFailure)
    assertTrue("Fallimento journal su Ready deve chiudere il book in Unreadable", vault.state.value is MemoryVaultState.Unreadable)
  }

  @Test
  fun r7PartialMigrationWithResetRetries() = runBlocking {
    // Sol giro 3 R7/B1: archivio con storia RESET, memories vuota, Passaggio A marcato 7 e Passaggio B da completare -> puo' riaprire e completare B!
    db.durable().profile(ProfileItem("p-rec", "music.artist", "Artista recuperato", "USER_STATEMENT", null, 1, MemoryRoomSync.ACTIVE))
    val prefs = context.getSharedPreferences("r7-partial-${System.nanoTime()}", Context.MODE_PRIVATE)
    prefs.edit().putInt(MemoryMigrationStartupStep.memoriesMarkKey(PAMPAI_DB_NAME), MemoryMigrationStartupStep.TARGET_VERSION).commit()
    val vault = vaultOn(AiMemoryStore.inMemory())
    val resetHistory = recoveryWith(history = RecoveryNotice(1_000L, "broken.db", "reset", RecoveryKind.RESET, PAMPAI_DB_NAME))
    val step = stepFor(vault, recovery = resetHistory, prefs = prefs)
    val status = step.migrateIfReady()
    assertTrue("Passaggio A gia' a 7 consente di completare Passaggio B", vault.state.value is MemoryVaultState.Ready)
    assertTrue(status.profileMigrated)
    assertTrue((vault.state.value as MemoryVaultState.Ready).book.memories.value.any { it.text.contains("Artista recuperato") })
  }
}
