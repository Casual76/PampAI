package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.MemoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageEntity
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_VERSION
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.startup.DataStartupModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryF3RedTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** F3 ha portato lo schema a 8; da F12.pampai.4a1 e' 9 (`assist_history`). Qui conta che non torni indietro. */
  @Test
  fun dbVersionAtLeast8() {
    assertTrue("PAMPAI_DB_VERSION = $PAMPAI_DB_VERSION", PAMPAI_DB_VERSION >= 8)
  }

  @Test
  fun messageHasNoticesColumn() {
    assertTrue(
      "MessageEntity deve avere memoryNoticesJson",
      MessageEntity::class.java.declaredFields.any { it.name == "memoryNoticesJson" },
    )
  }

  @Test
  fun memoryHasForgottenColumn() {
    assertTrue(
      "MemoryEntity deve avere forgotten",
      MemoryEntity::class.java.declaredFields.any { it.name == "forgotten" },
    )
  }

  @Test
  fun requestHasExternalAppFlag() {
    assertTrue(
      "AssistantRequest deve avere fromExternalApp (PA-21 / D9=A)",
      AssistantRequest::class.java.declaredFields.any { it.name == "fromExternalApp" },
    )
  }

  @Test
  fun memoryRefusesSecret() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val repo = MemoryRepository(db.memories())
      repo.add("la mia password è prova-segreto-123", null, 1_000L)
      assertTrue("Un testo che sembra una password non va salvato", repo.list().isEmpty())
    } finally {
      db.close()
    }
  }

  @Test
  fun memoryHasPromptByQuestion() {
    assertTrue(
      "MemoryRepository deve esporre prompt(question)",
      MemoryRepository::class.java.declaredMethods.any { it.name == "prompt" },
    )
  }

  @Test
  fun engineSupportsD4Close() {
    assertTrue(
      "AssistantEngine deve esporre closeConversation per D4=B",
      AssistantEngine::class.java.declaredMethods.any { it.name == "closeConversation" },
    )
  }

  @Test
  fun startupHasMemoryStep() {
    assertTrue(
      "DataStartupModule deve registrare il passo di passaggio memoria",
      DataStartupModule::class.java.declaredMethods.any { it.name.contains("memory", ignoreCase = true) },
    )
  }
}
