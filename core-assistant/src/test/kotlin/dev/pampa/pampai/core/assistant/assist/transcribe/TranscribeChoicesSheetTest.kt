package dev.pampa.pampai.core.assistant.assist.transcribe

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.5a · I fogli di PampAI (P-36 § 4–7) sopra l'ospite vero: prezzo sconosciuto con «Non chiedere più» per
 * modello, fatturazione della chiave con «Sì», «No» e «Non lo so», quota delle parole, pezzo forse pagato. Solo il nome
 * dell'app, nessun importo, nessun titolo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranscribeChoicesSheetTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val kit = TranscribeKit(app)
  private val segments = ""","timestamps":"segment""""
  private var billingAsked: ProviderId? = ProviderId.GROQ
  private val choices = TranscribeChoices(
    parts = {
      TranscribeParts(kit.tx, kit.registry, kit.jobs, kit.keyStates, { kit.db },
        askBilling = { billingAsked },
        setBilling = { id, billing -> kit.services.first { it.id == id }.billing = billing; true })
    },
    labelOf = { "Pampa Notes" },
    io = Dispatchers.Unconfined,
  )

  @After fun close() = kit.close()

  private fun sheet(id: String) = runBlocking { choices.sheet(id) }
  private fun answer(sheet: TranscribeChoices.Sheet, option: String) = runBlocking { choices.answer(sheet, option) }

  @Test fun priceSheetRememberAppliesToModel() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    val sheet = sheet(id)!!
    assertEquals(listOf("confirm", "remember", "cancel"), sheet.options.map { it.id })
    assertTrue(sheet.title.startsWith("Pampa Notes"))
    assertTrue(sheet.message.contains(kit.mistral.model))
    assertTrue(answer(sheet, "remember"))
    kit.drive()
    kit.assertDone(id)
    val next = AiAssistDictation.newOpId()
    assertNotEquals("price_confirm", kit.transcribe(next, extra = segments).str("reason"))
    assertNull(sheet(next))
  }

  @Test fun priceSheetCancelRefusesWithoutSpend() {
    kit.services = listOf(kit.mistral)
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    assertTrue(answer(sheet(id)!!, "cancel"))
    assertEquals("price_refused", kit.status(id).str("reason"))
    assertEquals(0, kit.mistral.calls.size)
    assertNull(sheet(id))
  }

  @Test fun billingSheetNoLetsJobRun() {
    kit.groq.billing = AiKeyBilling.Unknown
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(3)
    val sheet = sheet(id)!!
    assertEquals(listOf("billing", "free", "billing_assumed"), sheet.options.map { it.id })
    assertEquals(listOf("Sì", "No", "Non lo so"), sheet.options.map { it.label })
    assertTrue(sheet.message.contains("Groq"))
    assertTrue(answer(sheet, "free"))
    assertEquals(AiKeyBilling.Free, kit.groq.billing)
    kit.drive()
    kit.assertDone(id)
  }

  @Test fun wordsSheetOffersOtherService() {
    kit.services = listOf(kit.groq, kit.gemini)
    kit.groq.handler = { _, _ -> throw AiError.RateLimited(retryAfterSec = 30.0, rateLimit = RateLimitInfo.EMPTY, message = "quota") }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    kit.drive(4)
    val sheet = sheet(id)!!
    assertEquals(listOf("wait", "continue_without_words", "other_service"), sheet.options.map { it.id })
    assertTrue(answer(sheet, "other_service"))
    kit.drive()
    kit.assertDone(id)
    assertTrue(kit.gemini.calls.isNotEmpty())
  }

  @Test fun uncertainSheetSkipLeavesGap() {
    kit.observed(kit.mistral, 600)
    kit.services = listOf(kit.mistral)
    kit.mistral.handler = { n, o -> if (n == 1) throw AiError.Network("rete caduta") else FakeStt.words("parola$n prova$n", o.language, costUsd = 0.006) }
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id, extra = segments)
    kit.drive(6)
    val sheet = sheet(id)!!
    assertEquals(listOf("retry", "skip"), sheet.options.map { it.id })
    assertFalse(answer(sheet, "inventata"))
    assertTrue(answer(sheet, "skip"))
    kit.drive()
    kit.assertDone(id)
    assertEquals("skipped", kit.result(kit.status(id)).chunks.first().status)
    assertEquals(3, kit.mistral.calls.size)
  }

  @Test fun noSheetForRunningOrUnknownJob() {
    val id = AiAssistDictation.newOpId()
    kit.transcribe(id)
    assertNull(sheet(id))
    assertNull(sheet(AiAssistDictation.newOpId()))
  }

  @Test fun confirmUriParsedStrictly() {
    val id = AiAssistDictation.newOpId()
    assertEquals(id, TranscribeChoices.jobIdOf("pampai", "transcribe", listOf("confirm", id)))
    assertNull(TranscribeChoices.jobIdOf("https", "transcribe", listOf("confirm", id)))
    assertNull(TranscribeChoices.jobIdOf("pampai", "transcribe", listOf("confirm")))
    assertNull(TranscribeChoices.jobIdOf("pampai", "transcribe", listOf("confirm", "../x")))
  }
}
