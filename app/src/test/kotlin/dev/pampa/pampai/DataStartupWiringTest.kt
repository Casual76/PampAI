package dev.pampa.pampai

import dev.antigravity.fluidengine.config.EngineRemoteConfig
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.research.ResearchWorkerFactory
import dev.pampa.pampai.core.assistant.runtime.ModelsMaintenance
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import javax.inject.Inject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hilt inietta l'applicazione e l'Activity **sul filo principale**: se uno dei loro campi apre il
 * database (anche di seconda mano, un repository che vuole un DAO), la copia di sicurezza e la
 * migrazione girano li', prima dell'avvio dei dati, e bloccano l'app. Questa prova tiene la regola
 * di F12.pampai.1a: nei campi iniettati di [PampaiApplication] e [MainActivity] solo tipi che non
 * toccano il database, oppure [dagger.Lazy] / [javax.inject.Provider], che si usano dopo
 * [DataStartup.ensureStarted].
 *
 * L'elenco qui sotto e' una dichiarazione: chi ci aggiunge un tipo controlla che non dipenda da
 * `PampaiDatabase` nemmeno attraverso le sue dipendenze.
 */
class DataStartupWiringTest {

  private val withoutDatabase: Set<Class<*>> = setOf(
    DataStartup::class.java, // i passi tengono il database dietro un Provider
    ResearchWorkerFactory::class.java, // tiene lo scheduler e l'avvio dietro un Provider
    EngineRemoteConfig::class.java,
    RemoteCatalogs::class.java,
    ModelsMaintenance::class.java,
    EngineSettingsStore::class.java,
    PampaiSettingsStore::class.java,
    PermissionGate::class.java,
    dagger.Lazy::class.java,
    javax.inject.Provider::class.java,
  )

  private fun assertNoEagerDatabase(type: Class<*>) {
    val injected = type.declaredFields.filter { it.isAnnotationPresent(Inject::class.java) }
    assertTrue("${type.simpleName} non ha campi iniettati: la prova non guarda niente", injected.isNotEmpty())
    injected.forEach { field ->
      assertTrue(
        "${type.simpleName}.${field.name} (${field.type.simpleName}) si inietta sul filo principale: " +
          "se apre il database va reso pigro (dagger.Lazy) e usato dopo l'avvio dei dati",
        field.type in withoutDatabase,
      )
    }
  }

  @Test
  fun `l'applicazione non inietta niente che apra il database`() = assertNoEagerDatabase(PampaiApplication::class.java)

  @Test
  fun `l'Activity non inietta niente che apra il database`() = assertNoEagerDatabase(MainActivity::class.java)
}
