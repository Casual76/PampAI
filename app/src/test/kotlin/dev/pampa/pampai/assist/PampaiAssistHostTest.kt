package dev.pampa.pampai.assist

import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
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
 * dalle altre app va alla cassetta dei ricordi ([AssistHostSource.assistMemory]).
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
}
