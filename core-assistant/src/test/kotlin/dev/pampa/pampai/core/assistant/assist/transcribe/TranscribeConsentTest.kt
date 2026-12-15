package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · Il sì «trascrivere» (P-31c) nel registro dei sì di PampAI: lo sa tenere, lo salva, ricorda il no; senza
 * il sì l'app viene rifiutata prima di aprire l'audio; `assist_scope` offre `transcribe` solo dal cloud.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeConsentTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val kit = TranscribeKit(app)

  @After fun close() = kit.close()

  @Test fun consentStoreKeepsTranscribeNeed() {
    val store = SharedPreferencesAiAssistConsentStore(app, PampaiAssistHosting.CONSENTS)
    assertTrue(store.supportsNeed("transcribe"))
    store.setNeedConsent("dev.pampa.altra", "transcribe", AiAssistConsentState.Denied)
    val again = SharedPreferencesAiAssistConsentStore(app, PampaiAssistHosting.CONSENTS)
    assertEquals(AiAssistConsentState.Denied, again.needConsent("dev.pampa.altra", "transcribe"))
    assertEquals(AiAssistConsentState.Allowed, again.needConsent(NOTES, "transcribe"))
  }

  @Test fun withoutConsentRefusedBeforeOpening() {
    kit.host.setNeedConsent(NOTES, "transcribe", AiAssistConsentState.Denied)
    val refused = kit.transcribe(AiAssistDictation.newOpId())
    assertTrue(refused.error() != null)
    kit.drive(3)
    assertEquals(0L, kit.opens.get())
    assertEquals(0, kit.groq.calls.size)
  }

  @Test fun scopeOffersTranscribeFromCloudOnly() {
    val scope = kit.call("assist_scope", """{"protocol":5,"scopes":["transcribe"]}""").toString()
    assertTrue(scope, scope.contains("transcribe"))
    assertTrue(scope, scope.contains("cloud"))
    assertTrue(scope, !scope.contains("\"device\""))
  }
}
