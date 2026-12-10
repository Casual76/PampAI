package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.AreaModel
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ResearchJob
import dev.pampa.pampai.core.assistant.research.AreaReadPlan
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.runtime.ModelsMaintenance
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.util.UUID
import javax.inject.Provider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D1 (PA-06, risposta A) · Il passo dell'avvio dei dati che scrive **in modo esplicito** «Solo modelli gratuiti» per chi
 * aggiorna: spento se fra i modelli salvati di OpenRouter ce n'e' uno sicuramente a pagamento, acceso in tutti gli altri
 * casi. Le prove leggono la voce `model_style_free_only` dal file delle impostazioni: c'e' sempre, anche quando vale come il
 * valore di serie. Rosse sul codice di prima (il passo non c'era, e nessuno scriveva la voce).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FreeOnlyStartupStepTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val freeOnlyKey = booleanPreferencesKey("model_style_free_only")

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private inner class World : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "d1-${UUID.randomUUID()}").also { it.mkdirs() }
    val data: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") })
    val settings = AiSettingsStore(data)
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    val catalogs = ModelCatalogStore(File(dir, "models"))
    val marks = context.getSharedPreferences("d1-${UUID.randomUUID()}", Context.MODE_PRIVATE)

    fun step(catalogue: ModelCatalogue?, research: List<String> = emptyList(), chosen: List<String> = emptyList()) =
      FreeOnlyStartupStep(settings, { catalogue }, { research }, { chosen }, marks)

    /** La voce scritta, o null se nessuno l'ha mai scritta (vale il valore di serie). */
    fun written(): Boolean? = runBlocking { data.data.first()[freeOnlyKey] }

    override fun close() {
      scope.cancel()
      dir.deleteRecursively()
    }
  }

  @Test fun `un modello a pagamento salvato resta dopo l'aggiornamento - interruttore spento`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, PAID)
      w.step(CATALOGUE).run()
      assertEquals(false, w.written())
      // E il modello scelto e' quello che parte: l'engine non lo cambia piu' con un gratuito.
      w.keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
      val factory = ProviderFactory(AiHttp("prove"), w.keys, w.settings, "https://example.invalid", "PampAI prove", w.catalogs)
      assertEquals(PAID, factory.build(ProviderId.OPENROUTER, w.settings.current())!!.chatModel)
    }
  }

  @Test fun `un modello gratuito salvato lascia l'interruttore acceso, scritto`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, FREE)
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `prezzo sconosciuto - interruttore acceso`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, UNKNOWN_PRICE)
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `catalogo assente - interruttore acceso`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, PAID)
      w.step(catalogue = null).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `modello che il catalogo non ha - interruttore acceso`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, "vendor/sparito")
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `chi installa da zero - acceso, scritto`() = runBlocking {
    World().use { w ->
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `contano anche profondo, router e riserve`() = runBlocking {
    for (save in listOf<suspend (AiSettingsStore) -> Unit>(
      { it.setDeepModel(ProviderId.OPENROUTER, PAID) },
      { it.setClassifierModel(ProviderId.OPENROUTER, PAID) },
      { it.setOpenRouterFallbacks(listOf(FREE, PAID)) },
    )) {
      World().use { w ->
        w.settings.setChatModel(ProviderId.OPENROUTER, FREE)
        save(w.settings)
        w.step(CATALOGUE).run()
        assertEquals(false, w.written())
      }
    }
  }

  @Test fun `contano il modello della ricerca e il menu del modello`() = runBlocking {
    World().use { w ->
      w.step(CATALOGUE, research = listOf(PAID)).run()
      assertEquals(false, w.written())
    }
    World().use { w ->
      w.step(CATALOGUE, chosen = listOf(PAID)).run()
      assertEquals(false, w.written())
    }
  }

  @Test fun `un modello a pagamento di un altro servizio non conta`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.GROQ, "llama-3.3-70b-versatile")
      w.settings.setChatModel(ProviderId.OPENROUTER, FREE)
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  @Test fun `una volta per installazione - un archivio nuovo non tocca la scelta fatta dopo`() = runBlocking {
    World().use { w ->
      w.settings.setChatModel(ProviderId.OPENROUTER, PAID)
      w.step(CATALOGUE).run()
      assertEquals(false, w.written())
      // Poi Alessio riaccende l'interruttore, e ricomincia con un archivio nuovo: il passo (segno dell'archivio) si rifa'.
      w.settings.setModelStyle(w.settings.current().modelStyle.copy(freeOnly = true))
      w.step(CATALOGUE).run()
      assertEquals(true, w.written())
    }
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 5) · Mentre il passo aspetta il catalogo (la rete), la chat segna il
   * consiglio del modello come mostrato: il passo non deve riscrivere la scelta letta prima e cancellare `tipShown`.
   */
  @Test fun tipShownKeptWhileCatalogueLoads() = runBlocking {
    World().use { w ->
      val slow = FreeOnlyStartupStep(w.settings, {
        w.settings.setModelStyle(w.settings.current().modelStyle.copy(tipShown = true))
        CATALOGUE
      }, { emptyList() }, { emptyList() }, w.marks)
      slow.run()
      assertEquals(true, w.settings.current().modelStyle.tipShown)
      assertEquals(true, w.written())
    }
  }

  @Test fun `col costruttore di Hilt - i modelli della ricerca arrivano dal database`() = runBlocking {
    World().use { w ->
      val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
      try {
        db.durable().models(listOf(AreaModel("scuola", ProviderId.OPENROUTER.name, PAID), AreaModel("scuola", ProviderId.GROQ.name, "llama-3.3-70b-versatile")))
        w.catalogs.save(ProviderId.OPENROUTER, CATALOGUE)
        context.getSharedPreferences(FreeOnlyStartupStep.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        FreeOnlyStartupStep(context, w.settings, w.catalogs, Provider { db }).run()
        assertEquals(false, w.written())
      } finally {
        db.close()
      }
    }
  }

  @Test fun `C4 - un aiuto a pagamento salvato in aria_research_plans mantiene freeOnly spento`() = runBlocking {
    World().use { w ->
      val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
      val area = "musica-d1-${UUID.randomUUID()}"
      val setup = ResearchSetup(context, DurableFoundation(db), RuntimeBudgetCoordinator(BudgetLedger(db), db))
      try {
        val read = ResearchRead(
          SourceSelection("synthetic.music", "synthetic.music.tools", "fluidify", "account-A", area = area),
          "history_records",
          buildJsonObject { put("account", "account-A"); put("from", "0"); put("until", "1000") },
        )
        setup.savePlan(
          AreaReadPlan(
            area = area,
            reads = listOf(read),
            provider = ProviderId.GROQ.name,
            model = "qwen/qwen3.8-27b",
            helperProvider = ProviderId.OPENROUTER.name,
            helperModel = PAID,
          ),
        )
        w.catalogs.save(ProviderId.OPENROUTER, CATALOGUE)
        context.getSharedPreferences(FreeOnlyStartupStep.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        FreeOnlyStartupStep(context, w.settings, w.catalogs, Provider { db }).run()
        assertEquals("l'aiuto a pagamento in aria_research_plans deve spegnere freeOnly", false, w.written())
      } finally {
        setup.removePlan(area)
        db.close()
      }
    }
  }

  @Test fun `C4 - un job attivo in aria_jobs con modello OpenRouter a pagamento mantiene freeOnly spento`() = runBlocking {
    World().use { w ->
      val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
      try {
        db.durable().createJob(
          ResearchJob(
            id = "job-d1-1",
            conversationId = null,
            area = "scuola",
            intent = "RESEARCH",
            execution = "BACKGROUND",
            objective = "prova",
            provider = ProviderId.GROQ.name,
            model = "qwen/qwen3.8-27b",
            effort = null,
            helperProvider = ProviderId.OPENROUTER.name,
            helperModel = PAID,
            maxSteps = 4,
            maxRecords = 50,
            learningEpoch = 0L,
            state = "READY",
          ),
        )
        w.catalogs.save(ProviderId.OPENROUTER, CATALOGUE)
        context.getSharedPreferences(FreeOnlyStartupStep.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        FreeOnlyStartupStep(context, w.settings, w.catalogs, Provider { db }).run()
        assertEquals("un job attivo con modello OpenRouter a pagamento deve spegnere freeOnly", false, w.written())
      } finally {
        db.close()
      }
    }
  }

  @Test fun `C4 - STT OpenRouter esplicito a pagamento spegne freeOnly, ma il solo default lo lascia acceso`() = runBlocking {
    val withStt = CATALOGUE.copy(
      stt = listOf(ModelInfo(AiDefaults.OPENROUTER_STT, "Whisper Large v3", ModelKind.STT, free = false, pricePromptPerM = 1.0, priceCompletionPerM = 1.0)),
    )
    // Senza scelta STT esplicita: il default incorporato non deve spegnere freeOnly.
    World().use { w ->
      w.step(withStt).run()
      assertEquals("senza scelta STT esplicita freeOnly resta acceso", true, w.written())
    }
    // Con scelta STT OpenRouter esplicita a pagamento: freeOnly si spegne.
    World().use { w ->
      w.settings.setSttModel(ProviderId.OPENROUTER, AiDefaults.OPENROUTER_STT)
      w.step(withStt).run()
      assertEquals("con STT OpenRouter a pagamento salvato esplicitamente freeOnly si spegne", false, w.written())
    }
    // V1: anche col catalogo reale prodotto dal parser R32 (prompt=0, completion=0, audio=0.0001 -> free=true in cache).
    val parsedAudioOnly = ModelCatalog.openRouter(Json.parseToJsonElement(
      """{"data":[{"id":"openai/whisper-large-v3","name":"Whisper Large v3","architecture":{"input_modalities":["audio"],"output_modalities":["transcription"]},"pricing":{"prompt":"0","completion":"0","audio":"0.0001"}}]}""",
    ))
    World().use { w ->
      w.settings.setSttModel(ProviderId.OPENROUTER, AiDefaults.OPENROUTER_STT)
      w.step(parsedAudioOnly).run()
      assertEquals("con Whisper del parser R32 salvato esplicitamente freeOnly si spegne", false, w.written())
    }
    // Caso incerto (prezzi STT sconosciuti = null): resta acceso.
    val unknownStt = CATALOGUE.copy(
      stt = listOf(ModelInfo("vendor/stt-sconosciuto", "STT ignoto", ModelKind.STT, free = false)),
    )
    World().use { w ->
      w.settings.setSttModel(ProviderId.OPENROUTER, "vendor/stt-sconosciuto")
      w.step(unknownStt).run()
      assertEquals("con STT a prezzo sconosciuto freeOnly resta acceso", true, w.written())
    }
  }

  @Test fun `C4 - ModelsMaintenance attende DataStartup prima di eseguire refreshIfStale`() = runBlocking {
    World().use { w ->
      w.keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
      w.keys.markVerified(ProviderId.OPENROUTER, 1L)
      val entered = CompletableDeferred<Unit>()
      val release = CompletableDeferred<Unit>()
      val blockingStep = object : DataStartupStep {
        override val key = "d1_gate"
        override val order = 10
        override val once = false
        override suspend fun run() {
          entered.complete(Unit)
          release.await()
        }
      }
      val marks = object : DataStartupMarks {
        override fun isDone(key: String) = false
        override fun markDone(key: String) = Unit
      }
      val startup = DataStartup(setOf(blockingStep), marks, Dispatchers.IO)
      val verifier = mockk<AiKeyVerifier>(relaxed = true)
      coEvery { verifier.refreshIfStale(any(), any()) } returns CATALOGUE

      val startupJob = async(Dispatchers.Default) { startup.ensureStarted() }
      try {
        withTimeout(5_000) { entered.await() }

        val maintenance = ModelsMaintenance(w.keys, verifier, startup)
        val maintenanceJob = async(Dispatchers.Default) { maintenance.runDaily() }
        delay(150)
        coVerify(exactly = 0) { verifier.refreshIfStale(any(), any()) }

        release.complete(Unit)
        withTimeout(5_000) { startupJob.await() }
        withTimeout(5_000) { maintenanceJob.await() }
        coVerify(exactly = 1) { verifier.refreshIfStale(ProviderId.OPENROUTER, any()) }
      } finally {
        release.complete(Unit)
      }
    }
  }

  @Test fun `C4 - FreeOnlyStartupStep non apre SharedPreferences nel costruttore`() {
    World().use { w ->
      val fakeContext = mockk<Context>(relaxed = true)
      val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
      try {
        FreeOnlyStartupStep(fakeContext, w.settings, w.catalogs, Provider { db })
        verify(exactly = 0) { fakeContext.getSharedPreferences(any(), any()) }
      } finally {
        db.close()
      }
    }
  }

  companion object {
    const val FREE = "vendor/gratuito:free"
    const val PAID = "vendor/costoso"
    const val UNKNOWN_PRICE = "vendor/prezzo-ignoto"

    val CATALOGUE = ModelCatalogue(listOf(
      ModelInfo(FREE, "Gratuito", ModelKind.CHAT, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0),
      ModelInfo(PAID, "Costoso", ModelKind.CHAT, pricePromptPerM = 3.0, priceCompletionPerM = 15.0),
      ModelInfo(UNKNOWN_PRICE, "Prezzo ignoto", ModelKind.CHAT),
      ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, free = true),
    ), emptyList())
  }
}
