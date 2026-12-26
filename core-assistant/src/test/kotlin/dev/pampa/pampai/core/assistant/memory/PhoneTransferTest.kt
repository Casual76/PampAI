package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DatabaseStartupStep
import dev.pampa.pampai.core.assistant.startup.FileDataStartupMarks
import dev.pampa.pampai.core.assistant.startup.FreeOnlyStartupStep
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep
import dev.pampa.pampai.core.assistant.startup.PhoneTransferStep
import java.io.File
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneTransferTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db = Room.databaseBuilder(context, PampaiDatabase::class.java, PAMPAI_DB_NAME).build()
  private val vault = FluidVault.create(File(context.noBackupFilesDir, "prova"), MemoryVaultKeystore(), clock = { 0L }, io = Dispatchers.IO)
  private val section = vault.section(MemoryVault.sectionFor(PAMPAI_DB_NAME))
  private val store = AiMemoryStore.vault(section)
  private val file = section.file(AiMemoryStore.DefaultFile).file
  private val prefs = context.getSharedPreferences(MemoryMigrationStartupStep.PREFS_NAME, Context.MODE_PRIVATE)
  private val once = context.getSharedPreferences("pampai_once", Context.MODE_PRIVATE)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val settings = AiSettingsStore.open(File(context.cacheDir, "ai.preferences_pb"), scope = scope)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  private suspend fun start(): MemoryVault {
    val memory = MemoryVault({ AiMemoryBook.open(store) }, Dispatchers.IO)
    val startup = DataStartup(setOf(
      DatabaseStartupStep(Provider { db }),
      PhoneTransferStep(context) { vault },
      FreeOnlyStartupStep(settings, { null }, { emptyList() }, { emptyList() }, once),
      MemoryMigrationStartupStep(context, Provider { db }, Provider { DatabaseRecovery(context) }, Provider { memory }),
    ), FileDataStartupMarks(context), context)
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    return memory
  }

  private fun transferredSettings() {
    check(once.edit().putBoolean("free_only_d1_written", true).commit())
  }

  private fun marks202() {
    check(prefs.edit().putInt("pampai.db|memoriaPassata", 7).putInt("pampai.db|profiloPassato", 7).commit())
  }

  private suspend fun noNotice() {
    PhoneTransferStep.showIfPending(context) { error("Avviso inatteso") }
  }

  @Test fun updateFrom202KeepsTheActualVaultAndMarks() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Vecchia versione in Room", createdAtMillis = 1L, sourceConversationId = null))
    val original = AiMemoryBook.open(store)
    original.remember(AiMemoryProposal("Preferisce i treni di notte"), AiMemorySource.Manual, confirmed = true)
    original.close()
    marks202()
    transferredSettings()
    FileDataStartupMarks(context).markDone("pampai.db/free_only_d1")
    val bytes = file.readBytes()
    val marks = prefs.all.toMap()

    val memory = start()
    assertEquals(listOf("Preferisce i treni di notte"), memory.book!!.memories.value.map { it.text })
    memory.book!!.close()
    assertArrayEquals(bytes, file.readBytes())
    assertEquals(marks, prefs.all)
    noNotice()
    // Anche se mancasse il file dei passi, qui la cassaforte c'è.
    assertTrue(File(context.filesDir, "pampai-passi.txt").delete())
    start().book!!.close()
    noNotice()
    assertArrayEquals(bytes, file.readBytes())
  }

  @Test fun transferReimportsOnlyActiveRowsAndWaitsForOneActualDelivery() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Suona il flauto", createdAtMillis = 1L, sourceConversationId = null))
    db.memories().insert(MemoryEntity(text = "Dimenticato", createdAtMillis = 2L, sourceConversationId = null, forgotten = true))
    transferredSettings()
    val first = start()
    assertEquals(listOf("Suona il flauto"), first.book!!.memories.value.map { it.text })
    first.book!!.close()
    var attempts = 0
    PhoneTransferStep.showIfPending(context) { attempts++; false }
    assertEquals(1, attempts)
    val next = start()
    assertEquals(listOf("Suona il flauto"), next.book!!.memories.value.map { it.text })
    PhoneTransferStep.showIfPending(context) { attempts++; true }
    assertEquals(2, attempts)
    next.book!!.close()
    start().book!!.close()
    noNotice()
  }

  @Test fun oldMarksAloneDoNotStopTheExistingRecovery() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Colleziona cartoline", createdAtMillis = 1L, sourceConversationId = null))
    marks202()
    transferredSettings()
    assertEquals(listOf("Colleziona cartoline"), start().book!!.memories.value.map { it.text })
    var shown = false
    PhoneTransferStep.showIfPending(context) { shown = true; true }
    assertTrue(shown)
  }

  @Test fun unreadableIsNotMissing() = runBlocking {
    db.memories().insert(MemoryEntity(text = "Ama il teatro", createdAtMillis = 1L, sourceConversationId = null))
    marks202()
    val bytes = byteArrayOf(1, 2, 3)
    file.parentFile!!.mkdirs()
    file.writeBytes(bytes)
    transferredSettings()
    assertTrue(start().state.value is MemoryVaultState.Unreadable)
    noNotice()
    assertArrayEquals(bytes, file.readBytes())
  }

  @Test fun noRestoreOnFirstInstallOrOnUpdateWithNoMemories() = runBlocking {
    assertFalse(file.exists())
    start().book!!.close()
    noNotice()
    assertFalse(file.exists())
    assertTrue(once.getBoolean("free_only_d1_written", false))
    assertTrue(File(context.filesDir, "pampai-passi.txt").isFile)
    start().book!!.close()
    noNotice()
  }

  @Test fun transferWithNoOldRowsStillShowsOnlyOnce() = runBlocking {
    transferredSettings()
    start().book!!.close()
    var shown = 0
    PhoneTransferStep.showIfPending(context) { shown++; true }
    assertEquals(1, shown)
    start().book!!.close()
    noNotice()
  }
}
