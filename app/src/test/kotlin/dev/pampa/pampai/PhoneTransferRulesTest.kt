package dev.pampa.pampai

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class PhoneTransferRulesTest {
  @Test
  fun cloudOffAndOnlyPortableDataMovesBetweenPhones() {
    val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
    val app = xml.parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("application").item(0) as Element
    assertEquals("false", app.getAttribute("android:allowBackup"))
    val resource = app.getAttribute("android:dataExtractionRules")
    assertTrue("Mancano le regole per Android 12", resource.startsWith("@xml/"))
    val rules = xml.parse(File("src/main/res/${resource.drop(1)}.xml")).documentElement
    assertEquals("data-extraction-rules", rules.tagName)
    fun paths(mode: String, kind: String): Set<String> {
      val section = rules.getElementsByTagName(mode).item(0) as Element
      val entries = section.getElementsByTagName(kind)
      return (0 until entries.length).map {
        val entry = entries.item(it) as Element
        entry.getAttribute("domain") + "/" + entry.getAttribute("path")
      }.toSet()
    }

    val cloud = paths("cloud-backup", "exclude")
    for (domain in listOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")) {
      assertTrue(domain, "$domain/." in cloud)
    }
    val included = paths("device-transfer", "include")
    val excluded = paths("device-transfer", "exclude")
    fun transfers(path: String): Boolean {
      fun matches(rule: String) = rule == path || path.startsWith(rule.removeSuffix("/.") + "/")
      return (included.isEmpty() || included.any(::matches)) && excluded.none(::matches)
    }
    for (path in listOf(
      "database/pampai.db", "database/pampai-2.db-wal", "database/pampai-archivio.txt",
      "file/attachments/foto", "file/assist_attachments/kept/documento", "file/promemoria-in-sospeso.txt",
      "file/datastore/pampai.preferences_pb", "file/datastore/ai.preferences_pb", "file/datastore/conversation_models.preferences_pb",
      "file/datastore/fluid_engine.preferences_pb", "sharedpref/domande-dalle-app.xml",
      "sharedpref/pampai_memory_provenance.xml", "sharedpref/pampai_once.xml",
    )) assertTrue(path, transfers(path))
    for (path in listOf(
      "file/datastore/ai_keys.preferences_pb", "file/datastore/ai_keys.preferences_pb.tmp", "file/keys-import.json",
      "file/ai/models/models-openrouter.json",
      "sharedpref/pampai_memory_migration.xml", "sharedpref/pampai_memory_migration.xml.bak",
      "file/mbgl-offline.db", "file/mbgl-offline.db-wal", "file/mbgl-offline.db-shm", "file/mbgl-offline.db-journal",
      "file/pampai-passi.txt", "file/assist_attachments/tmp/pezzo", "file/datastore/aria_research_schedule.preferences_pb",
      "file/datastore/aria_research_connections.preferences_pb", "file/datastore/aria_research_plans.preferences_pb",
      "sharedpref/trascrizioni-avvisi.xml", "sharedpref/pampai-transcribe-screen.xml", "sharedpref/fluid-ai-assist-consents.xml",
      "database/pampai.db.lock", "database/androidx.work.workdb",
    )) assertFalse(path, transfers(path))
  }
}
