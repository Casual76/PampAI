package dev.pampa.pampai.assist

import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryProtocol
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · Il provider di PampAI ([PampaiAssistHost]) col cancello dell'engine: una firma diversa riceve
 * `SecurityException` su ogni metodo, un'app fuori tabella `not_authorized`, un'app della tabella passa, e la memoria
 * dalle altre app va alla cassetta dei ricordi ([AssistHostSource.assistMemory]). F12.pampai.19: `negotiate` annuncia
 * `assist_import` con l'archivio dell'applicazione ([AssistHostSource.assistChatImporter]) e `assist_import` passa dallo
 * stesso cancello (firma, pacchetto dal sistema, `ScopeImport`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class PampaiAssistHostTest {

  /** Il provider vero, col confronto delle firme e i pacchetti dell'uid comandati dalla prova. */
  class Gated : PampaiAssistHost() {
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = signature
    override fun packagesForUid(uid: Int): Array<String> = packages
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = "App di prova"

    companion object {
      @Volatile var signature = PackageManager.SIGNATURE_MATCH
      @Volatile var packages = arrayOf("dev.pampa.fluidweather")
    }
  }

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()

  private fun provider(): Gated {
    val info = ProviderInfo().apply {
      authority = "${app.packageName}.ai.assist.prova"
      name = Gated::class.java.name
      packageName = app.packageName
      exported = true
    }
    return Robolectric.buildContentProvider(Gated::class.java).create(info).get()
  }

  private fun call(provider: Gated, method: String, json: String = "{}"): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString(Wire.KEY_JSON, json) })
    return Json.parseToJsonElement(out.getString(Wire.KEY_JSON)!!).jsonObject
  }

  private val ask = """{"protocol":3,"task":{"kind":"answer","text":"Ciao"},"tools":"caller","lang":"it","timeoutMillis":5000}"""

  @Test
  fun otherSignatureIsRefused() {
    Gated.signature = PackageManager.SIGNATURE_NO_MATCH
    Gated.packages = arrayOf("dev.pampa.fluidweather")
    try {
      val provider = provider()
      listOf(Wire.METHOD_NEGOTIATE, Wire.METHOD_SCOPE, Wire.METHOD_ASK, "metodo-inventato").forEach { method ->
        assertThrows(method, SecurityException::class.java) { call(provider, method, ask) }
      }
    } finally {
      Gated.signature = PackageManager.SIGNATURE_MATCH
    }
  }

  @Test
  fun outsideTableIsNotAuthorized() {
    Gated.packages = arrayOf("dev.prova.fuori.tabella")
    try {
      assertEquals(AiAssistError.NotAuthorized, call(provider(), Wire.METHOD_ASK, ask)["error"]?.jsonPrimitive?.content)
      assertTrue(app.executor.calls.isEmpty())
    } finally {
      Gated.packages = arrayOf("dev.pampa.fluidweather")
    }
  }

  @Test
  fun tableAppIsAccepted() {
    app.host.setAppConsent("dev.pampa.fluidweather", AiAssistConsentState.Allowed)
    val accepted = call(provider(), Wire.METHOD_ASK, ask)
    assertNull(accepted.toString(), accepted["error"])
    assertTrue(accepted["requestId"]?.jsonPrimitive?.content.orEmpty().isNotBlank())
  }

  @Test
  fun memoryGoesToInbox() {
    app.host.setAppConsent("dev.pampa.fluidweather", AiAssistConsentState.Allowed)
    val method = AiMemoryProtocol.MethodPropose
    val out = call(provider(), method, """{"text":"Preferisce il treno"}""")
    assertEquals("l'esito della cassetta torna all'app: $out", "saved", out["outcome"]?.jsonPrimitive?.content)
    val sent = app.memoryCalls.single()
    assertEquals(method, sent.first)
    assertTrue(sent.second, sent.second.contains("Preferisce il treno"))
    assertEquals("dev.pampa.fluidweather", sent.third.packageName)
    // Un'app rifiutata: «non consentito» dall'ospite, senza arrivare alla cassetta.
    app.host.setAppConsent("dev.pampa.fluidweather", AiAssistConsentState.Denied)
    val refused = call(provider(), method, """{"text":"Altro"}""")
    assertEquals(AiMemoryProposalResult.OutcomeNotAllowed, refused["outcome"]?.jsonPrimitive?.content)
    assertEquals(1, app.memoryCalls.size)
  }

  // ── F12.pampai.19 · assist_import (P-04) ──────────────────────────────────────────────────────────────────

  private val negotiateAll =
    """{"versions":[5,4,3],"capabilities":["assist_history","assist_untrusted","assist_import"]}"""

  /**
   * Un filo intero in un blocco, come lo manda `AiAssistClient.importChats` (`AiAssistImportProtocol` dell'engine e'
   * `internal`): l'intestazione normalizzata, l'impronta SHA-256 dell'intestazione e dei turni (una riga ciascuno).
   */
  private fun importChunk(externalId: String, turns: List<Pair<String, String>>): String {
    val header = buildJsonObject {
      put("externalId", externalId)
      put("title", "Compiti finti")
      put("createdAtMillis", 1_000L)
      put("updatedAtMillis", 2_000L)
    }
    val turnJsons = turns.mapIndexed { index, (role, text) ->
      buildJsonObject {
        put("role", role)
        put("text", text)
        put("timestampMillis", 1_000L + index)
        put("outcome", "ok")
      }
    }
    val sha = MessageDigest.getInstance("SHA-256")
    (listOf(header) + turnJsons).forEach {
      sha.update(it.toString().encodeToByteArray())
      sha.update(10.toByte())
    }
    val digest = sha.digest().joinToString("") { "%02x".format(it) }
    return buildJsonObject {
      put("version", 1)
      header.forEach { (key, value) -> put(key, value) }
      put("digest", digest)
      put("chunkIndex", 0)
      put("chunkCount", 1)
      put("turnCount", turns.size)
      put("turns", JsonArray(turnJsons))
    }.toString()
  }

  private val schoolTurns = listOf("user" to "Che compiti ci sono per domani?", "assistant" to "Esercizi finti a pagina 12.")

  @Test
  fun importOtherSignatureIsRefused() {
    Gated.signature = PackageManager.SIGNATURE_NO_MATCH
    Gated.packages = arrayOf(CLASSEVIVA)
    try {
      val provider = provider()
      assertThrows(SecurityException::class.java) { call(provider, Wire.METHOD_NEGOTIATE, negotiateAll) }
      assertThrows(SecurityException::class.java) { call(provider, Wire.METHOD_IMPORT, importChunk("firma", schoolTurns)) }
      assertNull(app.importer.get(CLASSEVIVA, "firma"))
    } finally {
      Gated.signature = PackageManager.SIGNATURE_MATCH
      Gated.packages = arrayOf("dev.pampa.fluidweather")
    }
  }

  @Test
  fun negotiateAnnouncesImportV1() {
    Gated.packages = arrayOf(CLASSEVIVA)
    try {
      val agreed = call(provider(), Wire.METHOD_NEGOTIATE, negotiateAll)
      assertTrue(agreed.toString(), "assist_import" in agreed["capabilities"]!!.jsonArray.map { it.jsonPrimitive.content })
      assertEquals("1", agreed["import"]?.jsonObject?.get("version")?.jsonPrimitive?.content)
      app.importEnabled = false
      val without = call(provider(), Wire.METHOD_NEGOTIATE, negotiateAll)
      assertFalse(without.toString(), "assist_import" in without["capabilities"]!!.jsonArray.map { it.jsonPrimitive.content })
      assertNull(without["import"])
    } finally {
      app.importEnabled = true
      Gated.packages = arrayOf("dev.pampa.fluidweather")
    }
  }

  @Test
  fun classeVivaImportsThenAlreadyImported() {
    Gated.packages = arrayOf(CLASSEVIVA)
    try {
      val chunk = importChunk("cv-filo-1", schoolTurns)
      val first = call(provider(), Wire.METHOD_IMPORT, chunk)
      assertEquals(first.toString(), "imported", first["status"]?.jsonPrimitive?.content)
      assertEquals("cv-filo-1", first["externalId"]?.jsonPrimitive?.content)
      val again = call(provider(), Wire.METHOD_IMPORT, chunk)
      assertEquals(again.toString(), "already_imported", again["status"]?.jsonPrimitive?.content)
      val saved = app.importer.get(CLASSEVIVA, "cv-filo-1")
      assertNotNull(saved)
      assertEquals(2, saved!!.turns.size)
      assertEquals("Compiti finti", saved.title)
    } finally {
      Gated.packages = arrayOf("dev.pampa.fluidweather")
    }
  }

  @Test
  fun importWithoutScopeIsNotAuthorized() {
    for (pkg in listOf("dev.pampa.fluidweather", "dev.pampa.keyboard", "dev.prova.fuori.tabella")) {
      Gated.packages = arrayOf(pkg)
      try {
        val out = call(provider(), Wire.METHOD_IMPORT, importChunk("vietato", schoolTurns))
        assertEquals(pkg, AiAssistError.NotAuthorized, out["error"]?.jsonPrimitive?.content)
        assertNull(app.importer.get(pkg, "vietato"))
      } finally {
        Gated.packages = arrayOf("dev.pampa.fluidweather")
      }
    }
    assertTrue(app.executor.calls.isEmpty())
  }

  private companion object {
    const val CLASSEVIVA = "dev.antigravity.classevivaexpressive"
  }
}
