package dev.pampa.pampai.core.assistant.tools.aria

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import io.mockk.every
import io.mockk.mockk
import java.time.ZoneId
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.27a · Tappa 5, N9: lo strumento `consumo` di Aria non somma mai costi ignoti o addebiti da verificare
 * come zero, non nasconde importi mancanti dietro «0 (piani gratuiti o prezzi non noti)» e tiene separati importi
 * dichiarati e stimati.
 */
class ConsumoToolTest {

  private val now = System.currentTimeMillis()

  private fun event(
    provider: ProviderId = ProviderId.GEMINI,
    model: String = "gemini-3.1-flash-lite-image",
    kind: String = RicevuteFoto.CONSUMO,
    costUsd: Double? = null,
    costSource: String? = null,
    callerApp: String? = "dev.pampa.mycloudgallery",
  ) = UsageEvent(
    atMillis = now,
    provider = provider,
    model = model,
    kind = kind,
    promptTokens = 100,
    completionTokens = 50,
    costUsd = costUsd,
    audioSeconds = null,
    durationMillis = 400L,
    error = null,
    rateLimited = false,
    remainingRequests = null,
    remainingTokens = null,
    callerApp = callerApp,
    costSource = costSource,
  )

  private fun context(events: List<UsageEvent>): PampaiToolContext {
    val usageRepo = mockk<UsageRepository>()
    every { usageRepo.observeSince(any()) } returns flowOf(events)
    return mockk(relaxed = true) {
      every { zone } returns ZoneId.of("Europe/Rome")
      every { usage } returns usageRepo
    }
  }

  @Test
  fun consumoDiAriaSenzaZeriFalsi() = runBlocking {
    val tool = ConsumoTool()

    // 1. Solo modifiche foto dal costo non noto: mai "0 (piani gratuiti o prezzi non noti)" ne' "0 $".
    val soloIgnoti = tool.run(
      JsonObject(emptyMap()),
      context(
        listOf(
          event(provider = ProviderId.OPENROUTER, model = "finto/foto-1", costUsd = null, costSource = OrigineCosto.IGNOTO),
          event(provider = ProviderId.OPENROUTER, model = "finto/foto-1", costUsd = null, costSource = OrigineCosto.IGNOTO),
        ),
      ),
    ).text
    assertFalse("mai la vecchia frase fuorviante: $soloIgnoti", "0 (piani gratuiti o prezzi non noti)" in soloIgnoti)
    assertFalse("mai uno zero falso per soli ignoti: $soloIgnoti", "0 $" in soloIgnoti || "0,00 USD" in soloIgnoti || "0.0000 $" in soloIgnoti)
    assertTrue("deve dire quanti consumi hanno costo non noto: $soloIgnoti", "2 consumi con costo non noto" in soloIgnoti)

    // 2. Solo un invio dubbio (incerto): mai zero, dice addebito da verificare.
    val soloIncerto = tool.run(
      JsonObject(emptyMap()),
      context(listOf(event(provider = ProviderId.GEMINI, costUsd = null, costSource = OrigineCosto.INCERTO))),
    ).text
    assertFalse("mai la vecchia frase fuorviante: $soloIncerto", "0 (piani gratuiti o prezzi non noti)" in soloIncerto)
    assertFalse("mai uno zero falso per incerto: $soloIncerto", "0 $" in soloIncerto || "0,00 USD" in soloIncerto)
    assertTrue("deve dire quanti consumi sono da verificare: $soloIncerto", "1 consumo con addebito da verificare" in soloIncerto)

    // 3. Misto: dichiarato + stimato + gratuito + 2 ignoti + 1 incerto -> mai fusi, mai nascosti.
    val misto = tool.run(
      JsonObject(emptyMap()),
      context(
        listOf(
          event(provider = ProviderId.OPENROUTER, model = "finto/dichiarato", costUsd = 0.05, costSource = OrigineCosto.DICHIARATO),
          event(provider = ProviderId.GEMINI, model = "gemini-3.1-flash-lite-image", costUsd = 0.04, costSource = OrigineCosto.STIMATO),
          event(provider = ProviderId.OPENROUTER, model = "finto/gratis", costUsd = 0.0, costSource = OrigineCosto.GRATUITO),
          event(provider = ProviderId.OPENROUTER, model = "finto/ignoto", costUsd = null, costSource = OrigineCosto.IGNOTO),
          event(provider = ProviderId.OPENROUTER, model = "finto/ignoto", costUsd = null, costSource = OrigineCosto.IGNOTO),
          event(provider = ProviderId.GEMINI, model = "gemini-3.1-flash-lite-image", costUsd = null, costSource = OrigineCosto.INCERTO),
        ),
      ),
    ).text
    assertTrue("deve separare il costo dichiarato (0,05): $misto", "costo dichiarato" in misto && "0,05 USD" in misto)
    assertTrue("deve separare il costo stimato (0,04): $misto", "costo stimato" in misto && "0,04 USD" in misto)
    assertFalse("mai sommare dichiarato e stimato in 0,09: $misto", "0,09" in misto || "0.09" in misto)
    assertTrue("deve contare i 2 ignoti: $misto", "2 consumi con costo non noto" in misto)
    assertTrue("deve contare 1 da verificare: $misto", "1 consumo con addebito da verificare" in misto)
    // Dettaglio per servizio e per modello: stesso criterio onesto anche sulle righe interne.
    val righeMisto = misto.lines()
    assertTrue(
      "riga OpenRouter deve tenere dichiarato e ignoti separati: $misto",
      righeMisto.any { it.startsWith("OpenRouter:") && "dichiarato 0,05 USD" in it && "2 costi non noti" in it && "0,09" !in it },
    )
    assertTrue(
      "riga Gemini deve tenere stimato e da verificare separati: $misto",
      righeMisto.any { it.startsWith("Gemini:") && "stimato 0,04 USD" in it && "1 da verificare" in it },
    )
    assertTrue(
      "riga modello finto/dichiarato: $misto",
      righeMisto.any { "finto/dichiarato" in it && "dichiarato 0,05 USD" in it },
    )
    assertTrue(
      "riga modello finto/ignoto: $misto",
      righeMisto.any { "finto/ignoto" in it && "2 costi non noti" in it && "0 USD" !in it },
    )
    assertTrue(
      "riga modello gemini-3.1-flash-lite-image: $misto",
      righeMisto.any { "gemini-3.1-flash-lite-image" in it && "stimato 0,04 USD" in it && "1 da verificare" in it },
    )

    // 4. Evento foto senza costSource con costUsd = 0.0: mai gratuito, sempre costo non noto.
    val fotoZeroSenzaOrigine = tool.run(
      JsonObject(emptyMap()),
      context(listOf(event(provider = ProviderId.OPENROUTER, model = "finto/foto-zero", costUsd = 0.0, costSource = null))),
    ).text
    assertFalse("foto con costSource=null e 0.0 non e' gratuita: $fotoZeroSenzaOrigine", "gratuito" in fotoZeroSenzaOrigine.lowercase())
    assertTrue("foto con costSource=null e 0.0 e' costo non noto: $fotoZeroSenzaOrigine", "1 consumo con costo non noto" in fotoZeroSenzaOrigine)

    // 5. Evento legacy chat con costUsd == null e combinazioni legacy non-foto (CORRECT, STT/Groq, OpenRouter, Gemini).
    val legacyNull = tool.run(
      JsonObject(emptyMap()),
      context(listOf(event(provider = ProviderId.GEMINI, model = "gemini-sconosciuto", kind = "CHAT", costUsd = null, costSource = null, callerApp = null))),
    ).text
    assertFalse("mai la vecchia frase fuorviante su legacy null: $legacyNull", "0 (piani gratuiti o prezzi non noti)" in legacyNull)
    assertTrue("legacy senza prezzo e' un costo non noto: $legacyNull", "1 consumo con costo non noto" in legacyNull)

    val legacyNonFoto = tool.run(
      JsonObject(emptyMap()),
      context(
        listOf(
          event(provider = ProviderId.GEMINI, model = "gemini-correct", kind = "CORRECT", costUsd = 0.02, costSource = null, callerApp = "dev.pampa.pampanotes"),
          event(provider = ProviderId.OPENROUTER, model = "or/chat", kind = "CHAT", costUsd = 0.03, costSource = null, callerApp = null),
          event(provider = ProviderId.GEMINI, model = "gemini-chat", kind = "CHAT", costUsd = 0.01, costSource = null, callerApp = null),
          event(provider = ProviderId.GROQ, model = "whisper-large-v3", kind = "STT", costUsd = 0.0, costSource = null, callerApp = null),
        ),
      ),
    ).text
    assertTrue("CORRECT + OPENROUTER legacy si sommano nel dichiarato (0,05): $legacyNonFoto", "costo dichiarato: 0,05 USD" in legacyNonFoto)
    assertTrue("GEMINI CHAT legacy resta stimato (0,01): $legacyNonFoto", "costo stimato: 0,01 USD" in legacyNonFoto)
    assertTrue("GROQ STT con 0.0 conta gratuito: $legacyNonFoto", "consumi gratuiti: 1" in legacyNonFoto)
    assertFalse("nessun ignoto nei legacy noti: $legacyNonFoto", "costo non noto" in legacyNonFoto)

    // 6. Solo consumi provatamente gratuiti: niente falsi avvisi di costi mancanti.
    val soloGratis = tool.run(
      JsonObject(emptyMap()),
      context(listOf(event(provider = ProviderId.OPENROUTER, model = "finto/gratis", costUsd = 0.0, costSource = OrigineCosto.GRATUITO))),
    ).text
    assertTrue("deve dire gratuito: $soloGratis", "gratuito" in soloGratis.lowercase())
    assertFalse("nessun ignoto per soli gratuiti: $soloGratis", "costo non noto" in soloGratis)
    assertFalse("nessun incerto per soli gratuiti: $soloGratis", "da verificare" in soloGratis)
  }
}
