package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.AreaModel
import java.io.File
import java.util.UUID
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
