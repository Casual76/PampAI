package dev.pampa.pampai.core.assistant.research

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.MemoryMarks
import javax.inject.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il worker della ricerca quando l'avvio dei dati non e' riuscito (Opus M2): non tocca il database, e
 * il lavoro si rimanda. Rossa sul codice della .1a (953c704), che ignorava l'esito dell'avvio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResearchWorkerStartupTest {

  @Test
  fun `con l'avvio dei dati fallito il lavoro si rimanda e lo scheduler non si tocca`() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val database = object : DataStartupStep {
      override val key = "database"
      override val order = 0
      override val once = false

      override suspend fun run() = error("database occupato (inventato)")
    }
    val failed = DataStartup(setOf(database), MemoryMarks(), Dispatchers.IO)
    val factory = ResearchWorkerFactory(Provider { error("lo scheduler legge il database: con l'avvio fallito non si tocca") }, Provider { failed })
    val worker = TestListenableWorkerBuilder<ResearchWorker>(context).setWorkerFactory(factory)
      .setInputData(workDataOf("area" to "area-inventata", "generation" to "generazione-inventata")).build()

    assertEquals(ListenableWorker.Result.retry(), worker.doWork())
  }
}
