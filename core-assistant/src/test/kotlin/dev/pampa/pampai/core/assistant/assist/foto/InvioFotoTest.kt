package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditRequest
import dev.antigravity.fluidengine.ai.provider.ImageEditResult
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptKind
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderDispatch
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ALTRO
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.CHAT
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.CHAT_GEMINI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.FOTO_ROUTER
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.GALLERIA
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.LITE
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.PNG
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ROUTER
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.TASTIERA
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ZERI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.foto
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.gemello
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.percorso
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.rifiutata
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.durable.Admission
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.ObservedSettlement
import dev.pampa.pampai.core.assistant.runtime.PhotoDispatch
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F12.pampai.27a · La scelta del modello, l'unico invio e i conti della modifica delle foto, coi client veri dell'engine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// Il client dell'engine decodifica la foto che torna: serve la grafica vera.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InvioFotoTest {
  private val kit = FotoKit()
  private val db get() = kit.db

  @After fun chiudi() = kit.close()

  private suspend fun processo() = kit.Processo().also { it.riconcilia() }
  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

  private fun limite(id: String = "profilo", start: Long = 0, end: Long = Long.MAX_VALUE, denaro: Long? = null, sfondo: Boolean = false) =
    BudgetCap(id, sfondo, start, end, 1_000, Long.MAX_VALUE, denaro)

  @Test fun geminiEOpenRouterUnSoloInvio() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    // Due lavori insieme sulla stessa ricevuta: ne parte uno.
    val insieme = List(2) { async(Dispatchers.IO) { runCatching { p.invio.invia(gemello(piano), foto()) } } }.awaitAll()
    val esito = insieme.single { it.isSuccess }.getOrThrow()
    assertArrayEquals(java.util.Base64.getDecoder().decode(PNG), esito.bytes)
    assertEquals("image/png", esito.mime)
    val (percorso, corpo) = kit.arrivate.single()
    assertEquals(percorso(LITE), percorso)
    assertTrue("la misura col prezzo noto", "\"imageSize\":\"1K\"" in corpo)
    assertFalse("nessuno strumento", "tools" in corpo)
    assertEquals(listOf(1L, null, "foto/gemini/$LITE"), kit.conto(piano)!!.let { listOf(it.chargedRequests, it.chargedMoney, it.quotaKey) })
    assertNotNull(io { db.imageEdits().receipt(piano.chiave) }!!.dispatchAtMillis)
    kit.consumi().single().let {
      assertEquals(listOf("gemini", LITE, "IMAGE_EDIT", GALLERIA, OrigineCosto.STIMATO), listOf(it.provider, it.model, it.kind, it.callerApp, it.costSource))
      assertEquals(0.0336 + 1000 * 0.25 / 1_000_000, it.costUsd!!, 1e-9)
      assertNull(it.conversationId)
      assertNull(it.error)
    }
    // La stessa ricevuta non si invia due volte.
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(gemello(piano), foto()) }.code)
    assertEquals(1, kit.arrivate.size)

    // OpenRouter con testo e foto: il costo lo dice il servizio, e la politica dei dati parte con la richiesta.
    kit.openRouter("""{"prompt":"0.001"}""")
    kit.impostazioni.setOpenRouterDataPolicy(OpenRouterDataPolicy.DENY)
    kit.rispondi("/api/v1/chat/completions", corpo = FOTO_ROUTER + ""","usage":{"prompt_tokens":9,"completion_tokens":9,"total_tokens":18,"cost":0.0123}}""")
    p.invio.invia(p.piano("op-2", TASTIERA), foto())
    assertEquals(2, kit.arrivate.size)
    assertTrue("\"data_collection\":\"deny\"" in kit.arrivate.last().second)
    kit.consumi().single { it.provider == "openrouter" }.let {
      assertEquals(listOf(0.0123, OrigineCosto.DICHIARATO, TASTIERA), listOf(it.costUsd, it.costSource, it.callerApp))
    }

    // Un modello che fa solo foto usa l'altro indirizzo, e la selezione che non sa usare resta sul telefono.
    kit.openRouter(ZERI, "finto/solo-foto", soloFoto = true)
    kit.rispondi("/api/v1/images", corpo = """{"data":[{"b64_json":"$PNG","media_type":"image/png"}]}""")
    p.invio.invia(p.piano("op-3", conSelezione = true), foto(conSelezione = true))
    assertEquals("/api/v1/images", kit.arrivate.last().first)
    assertEquals(3, kit.arrivate.size)
    assertEquals(1, Regex(PNG.take(40)).findAll(kit.arrivate.last().second).count())
  }

  @Test fun prezziIncompletiMaiGratis() = runBlocking {
    val p = processo()
    kit.soloGratuiti(false)
    assertEquals("nessuna scelta: PampAI non ne fa una", AiAssistError.ImageNoModel, p.modelli.stato().rifiuto?.codice)
    kit.soloGratuiti(true)
    assertEquals(AiAssistError.ImageFreeOnly, p.modelli.stato().rifiuto?.codice)
    kit.soloGratuiti(false)

    // `:free` nel nome, ma manca una voce del listino: il prezzo e' ignoto.
    kit.openRouter("""{"prompt":"0","completion":"0","request":"0","image":"0","image_output":"0","web_search":"0"}""", "finto/foto:free")
    p.modelli.stato().let {
      assertTrue(it.pronto)
      assertEquals(AiAssistImageEdit.CostUnknown, it.scelta!!.costo)
      assertNull(it.scelta!!.prezzoUsd)
    }
    kit.soloGratuiti(true)
    assertEquals(AiAssistError.ImageFreeOnly, p.modelli.stato().rifiuto?.codice)
    assertEquals("la scelta resta salvata", "finto/foto:free", kit.preferenze.current().photoEdit?.model)
    kit.soloGratuiti(false)
    kit.rispondi("/api/v1/chat/completions", corpo = "$FOTO_ROUTER}")
    p.invio.invia(p.piano("op-1"), foto())
    kit.consumi().single().let { assertNull(it.costUsd); assertEquals(OrigineCosto.IGNOTO, it.costSource) }

    // Tutto a zero: gratuito davvero, anche con «Solo modelli gratuiti».
    kit.openRouter(ZERI)
    kit.soloGratuiti(true)
    assertEquals(AiAssistImageEdit.CostFree to 0.0, p.modelli.stato().also { assertTrue(it.pronto) }.scelta!!.let { it.costo to it.prezzoUsd })
    p.invio.invia(p.piano("op-2"), foto())
    kit.consumi().single { it.model == ROUTER }.let { assertEquals(0.0, it.costUsd!!, 0.0); assertEquals(OrigineCosto.GRATUITO, it.costSource) }
    kit.soloGratuiti(false)

    // Prezzo noto solo per modello e misura; i limiti globali del Profilo fermano prima di leggere la foto.
    kit.gemini()
    assertEquals(AiAssistImageEdit.CostPaid to 0.04, p.modelli.stato().scelta!!.let { it.costo to it.prezzoUsd })
    kit.gemini(ALTRO)
    assertEquals(AiAssistImageEdit.CostUnknown, p.modelli.stato().scelta!!.costo)
    p.budgets.configure(limite("solo-aggiornamenti", sfondo = true, denaro = 1))
    assertTrue(p.modelli.stato().pronto)
    p.budgets.configure(limite(denaro = 1, end = 2))
    assertEquals("il tetto in denaro e' scaduto, il limite resta", ModelliFoto.LIMITI_GLOBALI, p.modelli.stato().also { assertFalse(it.tettoInDenaro) }.rifiuto)
    p.budgets.configure(limite(denaro = 1))
    assertEquals(AiAssistError.PriceUnknownWithCap, p.modelli.stato().also { assertTrue(it.tettoInDenaro) }.rifiuto?.codice)
    for (altro in listOf(limite(), limite(end = 2), limite(start = Long.MAX_VALUE - 1))) {
      p.budgets.configure(altro)
      assertEquals(ModelliFoto.LIMITI_GLOBALI, p.modelli.stato().also { assertFalse(it.tettoInDenaro) }.rifiuto)
    }
    // Messo dopo l'accettazione: decide la prenotazione.
    p.budgets.removeCap("profilo")
    val piano = p.piano("op-3")
    p.budgets.configure(limite())
    assertEquals(ModelliFoto.LIMITI_GLOBALI.motivo, rifiutata { p.invio.invia(piano, foto()) }.reason)
    assertNull(kit.conto(piano))
    assertEquals(2, kit.arrivate.size)
  }

  @Test fun quattroStatiGeminiECambioChiave() = runBlocking {
    val p = processo()
    for (stato in AiKeyBilling.entries) {
      kit.gemini(fatturazione = stato)
      val adesso = p.modelli.stato()
      assertEquals(stato, adesso.scelta!!.fatturazione)
      if (stato == AiKeyBilling.Free) {
        assertEquals(RifiutoFoto(AiAssistError.ImageNoModel, "La chiave scelta non ha la fatturazione"), adesso.rifiuto)
      } else {
        assertNull(stato.id, adesso.rifiuto)
        assertEquals(AiAssistImageEdit.CostPaid, adesso.scelta!!.costo)
      }
    }
    // «Solo modelli gratuiti»: una chiave che puo' costare non passa in nessuno stato.
    kit.soloGratuiti(true)
    assertEquals(AiAssistError.ImageFreeOnly, p.modelli.stato().rifiuto?.codice)

    // Una chiave nuova azzera la risposta e ferma la modifica gia' accettata.
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    kit.chiavi.set(ProviderId.GEMINI, "altra-chiave-di-prova")
    assertEquals("da verificare", AiAssistError.NotReady, p.modelli.stato().rifiuto?.codice)
    kit.chiavi.markVerified(ProviderId.GEMINI, 2L)
    assertEquals(AiKeyBilling.Unknown, p.modelli.stato().scelta!!.fatturazione)
    assertEquals(ModelliFoto.CAMBIATO, p.modelli.controlla(piano))
    rifiutata { p.invio.invia(piano, foto()) }.let { assertEquals(AiAssistError.Failed to "model_changed", it.code to it.reason) }
    kit.chiavi.set(ProviderId.GEMINI, null)
    assertEquals(AiAssistError.ImageNoModel, p.modelli.stato().rifiuto?.codice)
    assertEquals(0, kit.arrivate.size)
    assertNull(kit.conto(piano))
  }

  @Test fun cambioAncheTornatoFermaIlPiano() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    var giro = 0
    suspend fun ferma(codice: String, cambia: suspend (PianoFoto) -> Unit) {
      val piano = p.piano("op-${giro++}")
      assertNull(p.modelli.controlla(piano))
      cambia(piano)
      assertEquals(codice, p.modelli.controlla(piano)?.codice)
      val errore = rifiutata { p.invio.invia(piano, foto()) }
      assertEquals(codice, errore.code)
      if (codice == AiAssistError.Failed) assertEquals(AiAssistImageEdit.ReasonModelChanged, errore.reason)
      assertNull("nessuna prenotazione", kit.conto(piano))
    }
    ferma(AiAssistError.Failed) {
      kit.preferenze.setPhotoEditModel(ProviderId.GEMINI, ALTRO)
      kit.preferenze.setPhotoEditModel(ProviderId.GEMINI, LITE)
    }
    ferma(AiAssistError.Failed) { kit.preferenze.clearPhotoEditModel(); kit.preferenze.setPhotoEditModel(ProviderId.GEMINI, "models/$LITE") }
    ferma(AiAssistError.Failed) { kit.openRouter("""{"prompt":"0.001"}""") }
    kit.gemini()
    ferma(AiAssistError.ImageFreeOnly) { kit.soloGratuiti(true) }
    kit.soloGratuiti(false)
    ferma(AiAssistError.ConsentRequired) { piano ->
      val regole = RegoleFoto { db }
      val revisione = io { regole.cominciaRevoca(piano.app) }
      assertEquals(AiAssistError.ConsentRequired, rifiutata { p.modelli.piano(piano.app, "op-in-revoca", "impronta-in-revoca", false) }.code)
      io { p.ricevute.put(p.ricevute.get(piano.chiave)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Cancelled)) }
      (0 until giro - 1).forEach { n ->
        io { p.ricevute.put(p.ricevute.get("impronta-$GALLERIA-op-$n")!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Failed)) }
      }
      assertTrue(io { regole.finisciRevoca(piano.app, revisione) })
    }
    // La stessa scelta toccata di nuovo non e' un cambio.
    val piano = p.piano("op-uguale")
    kit.preferenze.setPhotoEditModel(ProviderId.GEMINI, LITE)
    assertNull(p.modelli.controlla(piano))
    // La selezione persa per strada non diventa «tutta la foto».
    assertEquals(AiAssistError.FileUnsupported, rifiutata { p.invio.invia(gemello(piano), foto(conSelezione = true)) }.code)
    assertEquals(AiAssistError.FileUnsupported, rifiutata { p.invio.invia(p.piano("op-zona", conSelezione = true), foto()) }.code)
    assertEquals(0, kit.arrivate.size)
    p.invio.invia(piano, foto())
    assertEquals(1, kit.arrivate.size)
  }

  @Test fun erroriESaldoSenzaTesti() = runBlocking {
    val p = processo()
    kit.gemini()
    fun errore(codice: Int, stato: String) = """{"error":{"code":$codice,"status":"$stato","message":"FRASE-SENTINELLA"}}"""
    data class Caso(val codice: Int, val corpo: String, val atteso: String, val genere: String)
    val casi = listOf(
      Caso(200, """{"promptFeedback":{"blockReason":"SAFETY","blockReasonMessage":"FRASE-SENTINELLA"}}""", AiAssistError.ImageRefused, "risposta senza foto"),
      Caso(200, """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"FRASE-SENTINELLA"}]}}]}""", AiAssistError.ImageNoResult, "risposta senza foto"),
      Caso(200, "FRASE-SENTINELLA", AiAssistError.ImageNoResult, "risposta senza foto"),
      Caso(401, errore(401, "UNAUTHENTICATED"), AiAssistError.NotReady, "chiave rifiutata"),
      Caso(404, errore(404, "NOT_FOUND"), AiAssistError.Failed, "richiesta rifiutata (404)"),
      Caso(503, errore(503, "UNAVAILABLE"), AiAssistError.Failed, "errore del servizio (503)"),
    )
    casi.forEachIndexed { n, caso ->
      kit.geminiRisponde(codice = caso.codice, corpo = caso.corpo)
      val piano = p.piano("op-$n")
      assertEquals("caso $n", caso.atteso, rifiutata { p.invio.invia(piano, foto()) }.code)
      assertEquals("caso $n: un solo invio", n + 1, kit.arrivate.size)
      kit.consumi().first().let {
        assertEquals(caso.genere, it.error)
        assertNull("mai uno zero non provato", it.costUsd)
        assertEquals(OrigineCosto.IGNOTO, it.costSource)
      }
      assertEquals("RESPONSE_RECEIVED", kit.conto(piano)!!.settlementKey!!.substringAfter("17:").substringBefore("|"))
    }
    assertEquals(casi.size, kit.consumi().size)
    val scritto = kit.consumi().toString() + casi.indices.map { kit.conto(PianoFoto("", "", "impronta-$GALLERIA-op-$it", p.modelli.stato().scelta!!, 0, false)) } +
      io { db.imageEdits().receipts() } + foto() + p.modelli.piano(GALLERIA, "OP-SENTINELLA", "CHIAVE-SENTINELLA", false)
    assertFalse(scritto, "SENTINELLA" in scritto)
    assertFalse("chiave-di-prova" in scritto)
  }

  @Test fun atteseSeparatePerModelloEChat() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.rispondi(percorso(CHAT), corpo = CHAT_GEMINI)
    kit.geminiRisponde(codice = 429, corpo = "{}", testate = mapOf("Retry-After" to "120"))
    val errore = rifiutata { p.invio.invia(p.piano("op-1"), foto()) }
    assertEquals(AiAssistError.LimitReached, errore.code)
    assertTrue("l'attesa detta dal servizio", errore.retryAfterMillis!! in 100_000..120_000)
    assertTrue(kit.consumi().single().rateLimited)

    // Lo stesso modello aspetta per tutte e due le app, senza rete. Chat e altri modelli no.
    assertEquals(AiAssistError.LimitReached, p.modelli.stato().rifiuto?.codice)
    assertEquals(AiAssistError.LimitReached, rifiutata { p.modelli.piano(TASTIERA, "op-2", "impronta-2", false) }.code)
    assertEquals(1, kit.arrivate.size)
    p.chat()
    kit.gemini(ALTRO)
    kit.geminiRisponde(ALTRO)
    p.invio.invia(p.piano("op-3"), foto())
    assertEquals(3, kit.arrivate.size)

    // Al contrario: la chat al limite non ferma le foto. Un'attesa arrivata dopo l'accettazione la vede la prenotazione.
    val piano = p.piano("op-4")
    kit.rispondi(percorso(CHAT), 429, "{}", mapOf("Retry-After" to "120"))
    assertTrue(runCatching { p.chat() }.isFailure)
    assertNull(p.modelli.controlla(piano))
    p.ledger.cooldown("foto/gemini/$ALTRO", System.currentTimeMillis() + 60_000, "OBSERVED_RETRY_ELIGIBILITY")
    rifiutata { p.invio.invia(piano, foto()) }.let { assertEquals(AiAssistError.LimitReached, it.code); assertTrue(it.retryAfterMillis!! > 0) }
    assertNull(kit.conto(piano))
    assertEquals(4, kit.arrivate.size)
  }

  @Test fun chatEFotoUltimaRichiesta() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    kit.rispondi(percorso(CHAT), corpo = CHAT_GEMINI)
    val piano = p.piano("op-1")
    p.tetto.setDailyRequestCap(1)
    assertNull(p.modelli.controlla(piano))
    val esiti = listOf<suspend () -> Any?>({ p.invio.invia(piano, foto()) }, { p.chat() })
      .map { async(Dispatchers.IO) { runCatching { it() } } }.awaitAll()
    assertEquals("un posto solo", 1, esiti.count { it.isSuccess })
    assertEquals(1, kit.arrivate.size)
    assertEquals(AiAssistError.LimitReached, p.modelli.stato().rifiuto?.codice)

    // L'ultimo posto preso dalla foto non la ferma da sola; quello dopo si ferma prima della rete.
    p.tetto.setDailyRequestCap(2)
    val ultima = p.piano("op-2")
    val troppa = p.piano("op-3", TASTIERA)
    p.invio.invia(ultima, foto())
    assertEquals(2, kit.arrivate.size)
    assertEquals(AiAssistError.LimitReached, rifiutata { p.invio.invia(troppa, foto()) }.code)
    assertNull(kit.conto(troppa))
    assertEquals(2, kit.arrivate.size)

    // La prenotazione passa dalla guardia che rinnova il giorno e tiene fermo il tetto mentre cambia.
    p.tetto.setDailyRequestCap(null)
    p.budgets.setReserveGuard { Admission(false, "CAP_EXCEEDED") }
    assertEquals(AiAssistError.LimitReached, rifiutata { p.invio.invia(gemello(troppa), foto()) }.code)
    assertEquals(2, kit.arrivate.size)
  }

  /** La via delle foto con un veto finto: la seconda domanda arriva **dopo** la prenotazione e prima della rete. */
  private suspend fun conVeto(p: FotoKit.Processo, piano: PianoFoto, dopoLaPrenotazione: suspend () -> String?) {
    var domande = 0
    val editor = p.modelli.editor(piano)
    p.budgets.photo(PhotoDispatch(piano.chiave, ProviderId.GEMINI, LITE, piano.revisioneConsenso,
      { if (++domande == 2) dopoLaPrenotazione() else null }, { s, _ -> consumoFinto(s) })) { editor.editImage(richiesta()) }
  }
  private fun richiesta() = ImageEditRequest(LITE, java.util.Base64.getDecoder().decode(PNG), "image/png", "ISTRUZIONE-SENTINELLA", size = "1K")
  private fun consumoFinto(s: ProviderSettlement) = UsageEventEntity(atMillis = 1, provider = "gemini", model = LITE, kind = "IMAGE_EDIT",
    promptTokens = null, completionTokens = null, costUsd = null, durationMillis = 0, conversationId = null, error = s.outcome.name,
    rateLimited = false, remainingRequests = null, remainingTokens = null)

  @Test fun annulloFraRiservaEInvio() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    suspend fun liberata(piano: PianoFoto) {
      kit.conto(piano)!!.let { assertEquals(0L to "NOT_DISPATCHED", it.chargedRequests to it.state) }
      assertNull(io { db.imageEdits().receipt(piano.chiave) }!!.dispatchAtMillis)
      // Anche senza consumo, la stessa ricevuta non riparte.
      assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(piano, foto()) }.code)
    }
    val annullata = p.piano("op-1")
    launch(Dispatchers.IO) { conVeto(p, annullata) { throw CancellationException("annullata") } }.join()
    liberata(annullata)

    val vietata = p.piano("op-2")
    assertTrue(runCatching { conVeto(p, vietata) { "CAMBIATA" } }.exceptionOrNull() is ProviderAdmissionDenied)
    liberata(vietata)

    // Una revoca fra prenotazione e partenza: il segno non si scrive e la rete non si apre.
    val revocata = p.piano("op-3")
    val errore = runCatching { conVeto(p, revocata) { io { RegoleFoto { db }.cominciaRevoca(GALLERIA) }; null } }.exceptionOrNull()
    assertEquals("CONSENT_REVOKED", (errore as ProviderAdmissionDenied).reason)
    assertEquals(0L, kit.conto(revocata)!!.chargedRequests)
    assertNull(io { db.imageEdits().receipt(revocata.chiave) }!!.dispatchAtMillis)
    assertEquals(0, kit.arrivate.size)
    assertTrue(kit.consumi().isEmpty())

    // Annullata a invio partito: puo' essere costata, e il posto resta occupato.
    val partita = p.piano("op-4", TASTIERA)
    val arrivata = CountDownLatch(1)
    val fine = CountDownLatch(1)
    kit.geminiRisponde { arrivata.countDown(); fine.await(10, TimeUnit.SECONDS) }
    val lavoro = launch(Dispatchers.IO) { p.invio.invia(partita, foto()) }
    io { assertTrue(arrivata.await(10, TimeUnit.SECONDS)) }
    lavoro.cancelAndJoin()
    fine.countDown()
    assertEquals(1L, kit.conto(partita)!!.chargedRequests)
    kit.consumi().single().let { assertEquals(listOf(null, OrigineCosto.INCERTO, "interrotta"), listOf(it.costUsd, it.costSource, it.error)) }
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(gemello(partita), foto()) }.code)
    assertEquals(1, kit.arrivate.size)
    assertTrue("nessuna esecuzione resta in primo piano", p.ledger.foregroundExecutions().isEmpty())
  }

  private fun tentativo(id: String = UUID.randomUUID().toString(), modello: String = LITE, candidati: List<String> = listOf(modello),
    strumenti: Int = 0, genere: ProviderAttemptKind = ProviderAttemptKind.IMAGE_EDIT, servizio: ProviderId = ProviderId.GEMINI,
    ricerca: Boolean = false, documenti: Boolean = false) = ProviderAttempt(id, null, null,
    ProviderDispatch(servizio, modello, ReasoningLevel.NONE, effective = null, support = "OMITTED"), false, 10, null, strumenti, 10,
    ricerca, null, documenti, false, candidati, null, genere)
  private fun saldo(t: ProviderAttempt, certezza: ProviderDispatchCertainty = ProviderDispatchCertainty.RESPONSE_RECEIVED, errore: String? = null) =
    ProviderSettlement(t, if (errore == null) ProviderAttemptOutcome.SUCCESS else ProviderAttemptOutcome.FAILED, certezza, null, RateLimitInfo.EMPTY, 200, null, errore, false)

  @Test fun saldoRipetutoUnConsumo() = runBlocking {
    val p = processo()
    kit.gemini()
    val piano = p.piano("op-1")
    p.budgets.photo(PhotoDispatch(piano.chiave, ProviderId.GEMINI, LITE, 0, { null }, { s, _ -> consumoFinto(s) })) {
      val via = currentCoroutineContext()[ProviderExecutionContext]!!.lifecycle
      val parti = currentCoroutineContext()[ProviderTransportStart]!!.onDispatch
      // Solo il modello del piano, da solo, e solo per una foto.
      for (altro in listOf(tentativo(modello = ALTRO), tentativo(modello = ALTRO, candidati = listOf(LITE)), tentativo(candidati = listOf(LITE, ALTRO)),
        tentativo(servizio = ProviderId.OPENROUTER), tentativo(strumenti = 1), tentativo(ricerca = true), tentativo(documenti = true),
        tentativo(genere = ProviderAttemptKind.CHAT))) {
        assertEquals("MODEL_NOT_ALLOWED", (runCatching { via.beforeAttempt(altro) }.exceptionOrNull() as ProviderAdmissionDenied).reason)
      }
      val t = tentativo()
      via.beforeAttempt(t)
      // Un secondo trasporto non entra, e se Room fallisce proprio li' non si porta via il posto del primo.
      p.budgets.setReserveGuard { error("occupata") }
      assertTrue(runCatching { via.beforeAttempt(tentativo()) }.isFailure)
      p.budgets.setReserveGuard(null)
      assertTrue(runCatching { via.beforeAttempt(tentativo()) }.isFailure)
      assertNull("il posto del primo resta suo", kit.conto(piano)!!.settlementKey)
      assertTrue(runCatching { io { parti(tentativo()) } }.isFailure)
      io { parti(t) }
      assertTrue("la partenza si segna una volta", runCatching { io { parti(t) } }.isFailure)
      via.afterAttempt(saldo(t))
      via.afterAttempt(saldo(t))
      assertEquals(1, kit.consumi().size)
      val diverso = runCatching { via.afterAttempt(saldo(t, ProviderDispatchCertainty.MAY_HAVE_DISPATCHED, "Network")) }
      assertTrue("un saldo diverso si segnala", diverso.isFailure)
    }
    assertEquals(1, kit.consumi().size)
    assertEquals(1L, kit.conto(piano)!!.chargedRequests)
  }

  @Test fun invioDubbioNonRiparte() = runBlocking {
    val p = processo()
    kit.gemini()
    // Il servizio riceve tutto e chiude senza rispondere.
    kit.server.handle(percorso(LITE)) { _, _ -> kit.arrivate += "chiusa" to "" }
    val piano = p.piano("op-1")
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(piano, foto()) }.code)
    assertEquals(1, kit.arrivate.size)
    kit.consumi().single().let { assertEquals(listOf(null, OrigineCosto.INCERTO, "rete"), listOf(it.costUsd, it.costSource, it.error)) }
    assertEquals("il posto resta occupato", 1L, kit.conto(piano)!!.chargedRequests)

    kit.geminiRisponde()
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(gemello(piano), foto()) }.code)
    val riavviato = processo()
    assertEquals(AiAssistError.Failed, rifiutata { riavviato.invio.invia(gemello(piano), foto()) }.code)
    assertEquals(1, kit.arrivate.size)
    assertEquals(1, kit.consumi().size)
  }

  /** Il servizio ha risposto e il conto non si scrive: la foto si perde, ma non si paga due volte. */
  @Test fun saldoNonScrittoNonRiparte() = runBlocking {
    val p = kit.Processo(object : BudgetLedger(db) {
      override suspend fun settle(attemptId: String, settlement: ObservedSettlement) = throw IllegalStateException("disco pieno, FRASE-SENTINELLA")
    }).also { it.riconcilia() }
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(piano, foto()) }.code)
    assertTrue("conto e consumo si scrivono insieme o niente", kit.consumi().isEmpty())
    assertNull(kit.conto(piano)!!.settlementKey)
    assertEquals("ferme finche' il conto non si chiude", AiAssistError.NotReady, rifiutata { p.invio.invia(gemello(piano), foto()) }.code)
    val riavviato = processo()
    assertEquals(OrigineCosto.INCERTO, kit.consumi().single().costSource)
    assertEquals(AiAssistError.Failed, rifiutata { riavviato.invio.invia(gemello(piano), foto()) }.code)
    assertEquals(1, kit.arrivate.size)
  }

  /** Il tempo scaduto dentro l'invio e' un errore per l'app; l'annullamento di chi chiama resta un annullamento. */
  @Test fun tempoScadutoNonEAnnullamento() = runBlocking {
    val p = processo()
    kit.gemini()
    val entrata = CountDownLatch(2)
    kit.decora = { vero -> object : ChatProvider by vero, ImageEditProvider {
      override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
        entrata.countDown()
        return withTimeout(if (entrata.count == 1L) 20 else 60_000) { awaitCancellation() }
      }
    } }
    assertEquals(AiAssistError.Timeout, rifiutata { p.invio.invia(p.piano("op-1"), foto()) }.code)
    val piano = p.piano("op-2")
    var visto: Throwable? = null
    val lavoro = launch(Dispatchers.IO) { try { p.invio.invia(piano, foto()) } catch (e: Throwable) { visto = e; throw e } }
    io { assertTrue(entrata.await(10, TimeUnit.SECONDS)) }
    lavoro.cancelAndJoin()
    assertTrue(visto is CancellationException)
  }

  /**
   * PampAI muore in ogni punto fra la prenotazione e il saldo: si copiano i file del database in quel momento e si
   * riapre la copia come farebbe un processo nuovo.
   */
  @Test fun mortePuntoPerPunto() {
    val context: Context = ApplicationProvider.getApplicationContext()
    val cartella = File(context.cacheDir, "morte-${UUID.randomUUID()}").also { it.mkdirs() }
    FotoKit(File(cartella, "pampai.db")).use { vivo ->
      runBlocking {
        val p = vivo.Processo().also { it.riconcilia() }
        vivo.gemini()
        fun copia(nome: String) = listOf("", "-wal", "-shm").forEach { coda ->
          File(cartella, "pampai.db$coda").takeIf { it.exists() }?.copyTo(File(cartella, "$nome.db$coda"))
        }
        vivo.geminiRisponde { copia("partita") }
        val piano = p.piano("op-1")
        copia("accettata")
        val editor = p.modelli.editor(piano)
        var domande = 0
        p.budgets.photo(PhotoDispatch(piano.chiave, ProviderId.GEMINI, LITE, 0, { if (++domande == 2) copia("prenotata"); null }, { s, _ -> consumoFinto(s) })) {
          editor.editImage(richiesta())
        }
        copia("saldata")
      }
      assertEquals(1, vivo.arrivate.size)
    }
    data class Dopo(val posti: Long?, val stato: String?, val consumi: List<String?>)
    val attesi = mapOf(
      "accettata" to Dopo(null, null, emptyList()),
      "prenotata" to Dopo(0, "NOT_DISPATCHED", emptyList()),
      "partita" to Dopo(1, "UNCAPPED_UNKNOWN", listOf("interrotta")),
      "saldata" to Dopo(1, "UNCAPPED_OBSERVED", listOf("SUCCESS")),
    )
    attesi.forEach { (punto, atteso) ->
      FotoKit(File(cartella, "$punto.db")).use { nuovo ->
        runBlocking {
          // Due riavvii danno lo stesso conto di uno.
          nuovo.Processo().riconcilia()
          val p = nuovo.Processo().also { it.riconcilia() }
          nuovo.gemini()
          nuovo.geminiRisponde()
          val piano = PianoFoto(GALLERIA, "op-1", "impronta-$GALLERIA-op-1", p.modelli.stato().scelta!!, 0, false)
          val conto = nuovo.conto(piano)
          assertEquals(punto, atteso, Dopo(conto?.chargedRequests, conto?.state, nuovo.consumi().map { it.error }))
          // Come fa il ponte quando rinasce: la ricevuta in corso si chiude, e il lavoro non riprende.
          withContext(Dispatchers.IO) {
            p.ricevute.put(p.ricevute.get(piano.chiave)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted))
          }
          rifiutata { p.invio.invia(piano, foto()) }
          assertEquals("$punto: nessun altro invio", 0, nuovo.arrivate.size)
        }
      }
    }
    cartella.deleteRecursively()
  }
}
