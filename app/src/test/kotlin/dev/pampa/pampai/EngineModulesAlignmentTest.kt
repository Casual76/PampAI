package dev.pampa.pampai

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.7a · Il controllo di `engine-doctor` sui moduli, nelle prove di sempre: `engine.properties` e il blocco
 * «fluid-engine» del `settings.gradle` elencano gli stessi moduli, nello stesso ordine, e ognuno esiste nel submodule.
 * `engine-map` (la cartolina della mappa) c'e', lo usa `:feature-assistant` e mai `:core-assistant` (i modelli puri).
 */
class EngineModulesAlignmentTest {

  /** La radice del progetto: la cartella col `settings.gradle`, salendo da quella del modulo. */
  private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
    .first { File(it, "settings.gradle").isFile && File(it, "engine.properties").isFile }

  private fun declared(): List<String> {
    val properties = Properties().apply { File(root, "engine.properties").reader().use(::load) }
    return properties.getProperty("engine.modules").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
  }

  private fun included(): List<String> {
    val settings = File(root, "settings.gradle").readText()
    val block = settings.substringAfter("// --- fluid-engine (inizio) ---").substringBefore("// --- fluid-engine (fine) ---")
    return Regex("""'(engine-[a-z0-9-]+)'""").findAll(block).map { it.groupValues[1] }.toList()
  }

  @Test
  fun propertiesAndSettingsListTheSameModules() {
    val declared = declared()
    assertTrue("engine.properties elenca i moduli", declared.isNotEmpty())
    assertEquals("stessi moduli, stesso ordine", declared, included())
    assertEquals("nessun doppione", declared.size, declared.toSet().size)
  }

  @Test
  fun everyModuleExistsInTheEngine() {
    declared().forEach { name ->
      val dir = File(root, "engine/$name")
      assertTrue("$name nel submodule", File(dir, "build.gradle").isFile || File(dir, "build.gradle.kts").isFile)
    }
  }

  @Test
  fun mapModuleOnlyInTheFeature() {
    assertTrue("engine-map dichiarato", "engine-map" in declared())
    assertTrue(File(root, "feature-assistant/build.gradle").readText().contains("project(\":engine-map\")"))
    assertFalse("i modelli puri non dipendono dalla mappa", File(root, "core-assistant/build.gradle").readText().contains("engine-map"))
  }
}
