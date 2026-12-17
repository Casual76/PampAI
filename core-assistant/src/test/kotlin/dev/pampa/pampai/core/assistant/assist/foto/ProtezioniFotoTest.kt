package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditRequest
import dev.antigravity.fluidengine.ai.provider.ImageEditResult
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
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
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ALTRO
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.FOTO_ROUTER
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.LITE
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.PNG
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ROUTER
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.TASTIERA
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ZERI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.foto
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.gemello
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.rifiutata
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.durable.Admission
import dev.pampa.pampai.core.assistant.durable.AttemptReservation
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F12.pampai.27a · Quello che succede quando qualcosa va storto a meta' di un invio. Nasce dai rilievi del primo critico. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProtezioniFotoTest {
  private val kit = FotoKit()
  private val db get() = kit.db

  @After fun chiudi() = kit.close()

  private suspend fun processo() = kit.Processo().also { it.riconcilia() }
  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
  private suspend fun FotoKit.Processo.chiudi(chiave: String) =
    io { ricevute.put(ricevute.get(chiave)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Cancelled)) }

  /** Qualcosa succede subito **dopo** che la prenotazione e' scritta. */
  private fun FotoKit.Processo.dopoLaPrenotazione(cosa: suspend () -> Unit) =
    budgets.setReserveGuard { prenota -> prenota(System.currentTimeMillis()).also { cosa() } }

  /** C1: il servizio ha risposto e il conto e' scritto. Un errore nel fare pulizia non si porta via la foto. */
  @Test fun fotoPagataSopravviveAllaPulizia() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    kit.rompi("BEFORE DELETE ON aria_foreground")
    assertEquals("image/png", p.invio.invia(piano, foto()).mime)
    assertEquals(OrigineCosto.STIMATO, kit.consumi().single().costSource)
    assertNotNull(kit.conto(piano)!!.settlementKey)
    kit.ripara()
    p.invio.invia(p.piano("op-2"), foto())
    assertEquals(2, kit.arrivate.size)
  }

  /** C2: una lettura fallita ferma le foto solo finche' Room non torna a rispondere, senza riavviare PampAI. */
  @Test fun letturaPersaSiRimetteInPari() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    p.occupata = true
    assertTrue(runCatching { io { p.ricevute.all() } }.isFailure)
    assertEquals("Room ancora occupata", ModelliFoto.NON_PRONTO, p.modelli.stato().rifiuto)
    p.occupata = false
    // Fra il piano e l'invio nessuno ha ancora rimesso in pari: non si parte.
    assertEquals(AiAssistError.NotReady, rifiutata { p.invio.invia(piano, foto()) }.code)
    assertEquals(0, kit.arrivate.size)
    assertNull(p.modelli.stato().rifiuto)
    p.invio.invia(p.piano("op-2"), foto())
    assertEquals(1, kit.arrivate.size)

    // Anche quando a fallire e' stato l'avvio, coi conti di un processo morto ancora da chiudere.
    val aperto = p.piano("op-3")
    assertTrue(p.ledger.reserve(AttemptReservation(RicevuteFoto.idTentativo(aperto.chiave), "processo-morto/foto/1", null, "interactive",
      "GEMINI", LITE, "image_edit", "foto/gemini/$LITE", false, null, null, allowUncappedForeground = true), System.currentTimeMillis()).admitted)
    val mai = kit.Processo()
    assertNull(mai.modelli.stato().rifiuto)
    assertEquals(0L, kit.conto(aperto)!!.chargedRequests)
  }

  /** C3: un conto che non si e' scritto si chiude appena Room risponde, non al prossimo riavvio. */
  @Test fun contoApertoSiChiudeDaVivo() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    // Il consumo non si scrive: con lui non si scrive neanche il saldo, altrimenti il consumo sarebbe perso per sempre.
    val inviata = p.piano("op-1")
    kit.rompi("BEFORE INSERT ON usage_events")
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(inviata, foto()) }.code)
    assertNull("saldata senza consumo", kit.conto(inviata)!!.settlementKey)
    assertTrue(kit.consumi().isEmpty())
    kit.ripara()
    assertNull(p.modelli.stato().rifiuto)
    kit.consumi().single().let { assertEquals(listOf(null, OrigineCosto.INCERTO), listOf(it.costUsd, it.costSource)) }
    assertEquals(1L, kit.conto(inviata)!!.chargedRequests)

    // Mai partita, e non si scrive neanche la liberazione: il posto del giorno torna lo stesso.
    val ferma = p.piano("op-2", TASTIERA)
    kit.rompi("BEFORE UPDATE ON assist_image_edit_receipts")
    kit.rompi("BEFORE UPDATE ON aria_attempts")
    assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(ferma, foto()) }.code)
    assertNull(kit.conto(ferma)!!.settlementKey)
    kit.ripara()
    assertNull(p.modelli.stato().rifiuto)
    assertEquals(0L, kit.conto(ferma)!!.chargedRequests)
    assertEquals(1, kit.consumi().size)
    listOf(inviata, ferma).forEach { assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(gemello(it), foto()) }.code) }
    assertEquals(1, kit.arrivate.size)
  }

  @Test fun riconciliaNonToccaUnInvioVivo() = runBlocking {
    val p = processo()
    kit.gemini()
    val arrivata = CountDownLatch(1)
    val fine = CountDownLatch(1)
    kit.geminiRisponde { arrivata.countDown(); fine.await(10, TimeUnit.SECONDS) }
    val piano = p.piano("op-1")
    val lavoro = async(Dispatchers.IO) { runCatching { p.invio.invia(piano, foto()) } }
    io { assertTrue(arrivata.await(10, TimeUnit.SECONDS)) }
    repeat(3) { p.riconcilia() }
    val durante = kit.conto(piano)!!.settlementKey to kit.consumi().size
    fine.countDown()
    assertTrue("la foto arriva", lavoro.await().isSuccess)
    assertEquals(null to 0, durante)
    assertEquals(OrigineCosto.STIMATO, kit.consumi().single().costSource)
  }

  /** C4: un prezzo a zero vale solo se e' stato letto da meno di un giorno. */
  @Test fun gratuitoSoloConCatalogoFresco() = runBlocking {
    val p = processo()
    kit.rispondi("/api/v1/chat/completions", corpo = "$FOTO_ROUTER}")
    val giorno = AiKeyVerifier.DAY_MILLIS
    val ora = System.currentTimeMillis()
    for (solo in listOf(false, true)) {
      kit.soloGratuiti(solo)
      kit.openRouter(ZERI, rinnovato = if (solo) ora - giorno else null)
      p.modelli.stato().let { assertEquals(ModelliFoto.NON_PRONTO to RinnovoCatalogo(ProviderId.OPENROUTER, false), it.rifiuto to it.daRinnovare) }
      // Una data di domani non prova niente, e l'engine da solo non rinnoverebbe.
      kit.openRouter(ZERI, rinnovato = ora + giorno)
      p.modelli.stato().let { assertEquals(ModelliFoto.NON_PRONTO to RinnovoCatalogo(ProviderId.OPENROUTER, true), it.rifiuto to it.daRinnovare) }
      kit.openRouter(ZERI, rinnovato = ora - giorno + 600_000)
      p.modelli.stato().let { assertEquals(listOf(null, null, AiAssistImageEdit.CostFree), listOf(it.rifiuto, it.daRinnovare, it.scelta!!.costo)) }
    }
    // Invecchiato fra l'accettazione e l'invio.
    val piano = p.piano("op-1")
    kit.impostazioni.markModelsRefreshed(ProviderId.OPENROUTER, ora - giorno)
    assertEquals(AiAssistError.NotReady, rifiutata { p.invio.invia(piano, foto()) }.code)
    assertNull(kit.conto(piano))
    assertEquals(0, kit.arrivate.size)
    // Chi ha accettato di spendere non aspetta il catalogo.
    kit.soloGratuiti(false)
    kit.openRouter("""{"prompt":"0.001"}""", rinnovato = null)
    assertNull(p.modelli.stato().rifiuto)
    kit.gemini()
    assertNull(p.modelli.stato().rifiuto)
  }

  /** Manca qualcosa che fra poco puo' esserci: non e' «nessun modello». */
  @Test fun catalogoMancanteOInAttesa() = runBlocking {
    val p = processo()
    kit.soloGratuiti(false)
    kit.preferenze.setPhotoEditModel(ProviderId.OPENROUTER, ROUTER)
    kit.chiavi.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter")
    assertEquals("chiave da verificare: il catalogo non c'entra", ModelliFoto.NON_PRONTO to null, p.modelli.stato().let { it.rifiuto to it.daRinnovare })
    kit.chiavi.markVerified(ProviderId.OPENROUTER, 1L)
    assertEquals(ModelliFoto.NON_PRONTO to ProviderId.OPENROUTER, p.modelli.stato().let { it.rifiuto to it.daRinnovare?.servizio })
    kit.openRouter("""{"prompt":"0.001"}""")
    assertNull(p.modelli.stato().rifiuto)
    val c = kit.cataloghi.load(ProviderId.OPENROUTER)!!
    kit.cataloghi.save(ProviderId.OPENROUTER, ModelCatalogue(c.chat, c.stt, c.image, null, System.currentTimeMillis() + 600_000))
    assertEquals(ModelliFoto.NON_PRONTO, p.modelli.stato().rifiuto)
    // Impronta e fatturazione sono della stessa chiave: mentre qualcuno la cambia, si aspetta.
    KeyStoreWriteLock.mutex.withLock { assertNull(withTimeoutOrNull(200) { p.modelli.stato() }) }
  }

  /** Un client finto che fa una sola partenza e salda come dice [saldo]. */
  private fun salda(saldo: (ProviderAttempt) -> ProviderSettlement) {
    kit.decora = { vero -> object : ChatProvider by vero, ImageEditProvider {
      override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
        val via = currentCoroutineContext()[ProviderExecutionContext]!!.lifecycle
        val t = ProviderAttempt(UUID.randomUUID().toString(), null, null, ProviderDispatch(vero.id, request.model, ReasoningLevel.NONE, effective = null, support = "OMITTED"),
          false, 10, null, 0, 10, false, null, false, false, listOf(request.model), null, ProviderAttemptKind.IMAGE_EDIT)
        via.beforeAttempt(t)
        currentCoroutineContext()[ProviderTransportStart]!!.onDispatch(t)
        withContext(NonCancellable) { via.afterAttempt(saldo(t)) }
        return ImageEditResult(java.util.Base64.getDecoder().decode(PNG), "image/png", null, null, null)
      }
    } }
  }

  /** C5 e N4: un numero detto dal servizio vale solo se si puo' credergli. Uno zero, solo se il modello e' gratuito. */
  @Test fun costoDettoSoloSeCredibile() = runBlocking {
    val p = processo()
    val stimata = 0.0336 + 10 * 0.25 / 1_000_000
    suspend fun riga(op: String, usage: Usage?, esito: ProviderAttemptOutcome = ProviderAttemptOutcome.SUCCESS): List<Any?> {
      salda { ProviderSettlement(it, esito, ProviderDispatchCertainty.RESPONSE_RECEIVED, usage, RateLimitInfo.EMPTY, 200, null, null, false) }
      p.invio.invia(p.piano(op), foto())
      return kit.consumi().first().let { listOf(it.costSource, it.costUsd, it.promptTokens, it.completionTokens) }
    }
    kit.gemini()
    for ((n, costo) in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 1e300).withIndex()) {
      assertEquals("costo $costo", listOf(OrigineCosto.STIMATO, stimata, 10, 20), riga("op-$n", Usage(10, 20, 30, costUsd = costo)))
    }
    assertEquals(listOf(OrigineCosto.DICHIARATO, 0.05, 10, 20), riga("op-vero", Usage(10, 20, 30, costUsd = 0.05)))
    // I token negativi non entrano nei consumi, ma un addebito detto accanto resta.
    assertEquals(listOf(OrigineCosto.STIMATO, 0.04, null, null), riga("op-negativi", Usage(-5, -7, -12)))
    assertEquals(listOf(OrigineCosto.DICHIARATO, 0.05, null, null), riga("op-negativi-e-costo", Usage(-5, -7, -12, costUsd = 0.05)))
    assertEquals(listOf(OrigineCosto.STIMATO, 0.04, null, null), riga("op-enormi", Usage(Int.MAX_VALUE, 1, Int.MAX_VALUE)))
    assertEquals(listOf(OrigineCosto.INCERTO, null), riga("op-a-meta", Usage(10, 20, 30, costUsd = 0.0), ProviderAttemptOutcome.CANCELLED).take(2))
    // Un prezzo ignoto resta ignoto.
    kit.gemini(ALTRO)
    assertEquals(listOf(OrigineCosto.IGNOTO, null), riga("op-ignoto", Usage(10, 20, 30, costUsd = 0.0)).take(2))
    // Modello provato gratuito: lo zero e' certo, ma un addebito detto dal servizio vince.
    kit.openRouter(ZERI)
    assertEquals(listOf(OrigineCosto.GRATUITO, 0.0), riga("op-gratis", Usage(10, 20, 30, costUsd = 0.0)).take(2))
    assertEquals(listOf(OrigineCosto.DICHIARATO, 0.05), riga("op-gratis-no", Usage(10, 20, 30, costUsd = 0.05)).take(2))
  }

  /** C6: anche se la prima chiamata si e' fermata prima di prenotare. */
  @Test fun pianoUsatoUnaVoltaSola() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    suspend fun maiPiu(piano: PianoFoto) {
      assertEquals(AiAssistError.Failed, rifiutata { p.invio.invia(piano, foto()) }.code)
      assertNull(kit.conto(piano))
      assertEquals(0, kit.arrivate.size)
    }
    val rifiutato = p.piano("op-1")
    p.budgets.setReserveGuard { Admission(false, "CAP_EXCEEDED") }
    assertEquals(AiAssistError.LimitReached, rifiutata { p.invio.invia(rifiutato, foto()) }.code)
    val annullato = p.piano("op-2")
    val ferma = CompletableDeferred<Unit>()
    p.budgets.setReserveGuard { ferma.complete(Unit); awaitCancellation() }
    val lavoro = launch(Dispatchers.IO) { p.invio.invia(annullato, foto()) }
    ferma.await()
    lavoro.cancelAndJoin()
    p.budgets.setReserveGuard(null)
    val sbagliato = p.piano("op-3")
    assertEquals(AiAssistError.FileUnsupported, rifiutata { p.invio.invia(sbagliato, foto(conSelezione = true)) }.code)
    listOf(rifiutato, annullato, sbagliato).forEach { maiPiu(it) }
  }

  /** C7: il servizio puo' chiedere un'attesa assurda, e nessuna schermata la toglie. */
  @Test fun attesaMassimaUnGiorno() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde(codice = 429, corpo = "{}", testate = mapOf("Retry-After" to "999999999999"))
    val attesa = rifiutata { p.invio.invia(p.piano("op-1"), foto()) }.retryAfterMillis!!
    assertTrue("$attesa", attesa in AiKeyVerifier.DAY_MILLIS - 60_000..AiKeyVerifier.DAY_MILLIS)
    // Un limite senza attesa: un'attesa breve decisa da PampAI.
    kit.gemini(ALTRO)
    kit.geminiRisponde(ALTRO, codice = 429, corpo = "{}")
    assertTrue(rifiutata { p.invio.invia(p.piano("op-2"), foto()) }.retryAfterMillis!! in 25_000..60_000)

    // Quello che il servizio dice accanto a una foto riuscita conta solo se le richieste o i token sono davvero finiti.
    suspend fun dopo(op: String, limiti: RateLimitInfo, codice: Int = 200, attendi: Double? = null): Long? {
      kit.gemini()
      kit.sql("DELETE FROM aria_cooldowns")
      salda { ProviderSettlement(it, ProviderAttemptOutcome.SUCCESS, ProviderDispatchCertainty.RESPONSE_RECEIVED, null, limiti, codice, attendi, null, false) }
      p.invio.invia(p.piano(op), foto())
      return p.budgets.photoWait(ProviderId.GEMINI, LITE)
    }
    assertNull(dopo("rimaste", RateLimitInfo(remainingRequests = 3, remainingTokens = 9, resetRequestsSec = 90.0, resetTokensSec = 90.0)))
    assertTrue(dopo("finite", RateLimitInfo(remainingRequests = 0, resetRequestsSec = 90.0))!! in 60_000..90_000)
    assertTrue(dopo("token-finiti", RateLimitInfo(remainingTokens = 0, resetTokensSec = 90.0))!! in 60_000..90_000)
    for (assurda in listOf(Double.NaN, Double.POSITIVE_INFINITY, -5.0)) assertTrue("$assurda", dopo("attesa$assurda", RateLimitInfo.EMPTY, 429, assurda)!! in 25_000..60_000)
  }

  /** La ricevuta si chiude subito dopo la prenotazione, e chi invia non lo sa ancora: nient'altro fermerebbe l'invio. */
  @Test fun chiusaDopoLaPrenotazioneNonParte() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    p.dopoLaPrenotazione { p.chiudi(piano.chiave) }
    val errore = rifiutata { p.invio.invia(piano, foto()) }
    assertEquals("parte dopo un annullamento", 0, kit.arrivate.size)
    assertEquals(0L, kit.conto(piano)!!.chargedRequests)
    assertTrue(kit.consumi().isEmpty())
    assertEquals("annullata, non «senza il sì»", AiAssistError.Cancelled, errore.code)
  }

  @Test fun chiusaPrimaNonPrenota() = runBlocking {
    val p = processo()
    kit.gemini()
    kit.geminiRisponde()
    val piano = p.piano("op-1")
    p.budgets.setReserveGuard { prenota -> p.chiudi(piano.chiave); prenota(System.currentTimeMillis()) }
    val errore = rifiutata { p.invio.invia(piano, foto()) }
    assertEquals(0, kit.arrivate.size)
    assertNull("nessun posto per una modifica chiusa", kit.conto(piano))
    assertEquals(AiAssistError.Cancelled, errore.code)
  }

  /** Cambi fra la prenotazione e la partenza, col veto vero: il posto torna e non parte niente. */
  @Test fun cambioDopoLaPrenotazioneNonParte() = runBlocking {
    val p = processo()
    kit.geminiRisponde()
    suspend fun ferma(op: String, codice: String, cosa: suspend () -> Unit) {
      kit.gemini()
      val piano = p.piano(op)
      p.dopoLaPrenotazione(cosa)
      assertEquals(op, codice, rifiutata { p.invio.invia(piano, foto()) }.code)
      assertEquals(op, 0L, kit.conto(piano)!!.chargedRequests)
    }
    ferma("modello", AiAssistError.Failed) { kit.preferenze.setPhotoEditModel(ProviderId.GEMINI, ALTRO) }
    ferma("gratuiti", AiAssistError.ImageFreeOnly) { kit.soloGratuiti(true) }
    ferma("lettura", AiAssistError.NotReady) { p.occupata = true; runCatching { io { p.ricevute.all() } }; p.occupata = false }
    // La prenotazione e' scritta ma chi la chiedeva non lo sa: non resta occupata.
    ferma("risposta-persa", AiAssistError.Failed) { error("risposta persa") }
    assertEquals(0, kit.arrivate.size)
    assertTrue(kit.consumi().isEmpty())
  }

  @Test fun limiteDentroUn200() = runBlocking {
    val p = processo()
    kit.soloGratuiti(false)
    kit.openRouter("""{"prompt":"0.001"}""")
    kit.rispondi("/api/v1/chat/completions", corpo = """{"error":{"code":429,"message":"FRASE-SENTINELLA"}}""")
    assertEquals(AiAssistError.LimitReached, rifiutata { p.invio.invia(p.piano("op-1"), foto()) }.code)
    kit.consumi().single().let { assertEquals(true to "limite di richieste", it.rateLimited to it.error) }
    assertTrue(p.budgets.photoWait(ProviderId.OPENROUTER, ROUTER)!! > 0)
  }

  /** N7: la selezione dichiarata e i suoi byte vanno insieme, o la foto partirebbe senza la zona scelta. */
  @Test fun selezioneEByteVannoInsieme() = runBlocking {
    val p = processo()
    kit.gemini(NATIVO)
    kit.geminiRisponde(NATIVO)
    val byte = java.util.Base64.getDecoder().decode(PNG)
    for ((op, selezione, maschera) in listOf(Triple("senza-byte", true, null), Triple("non-detta", false, byte))) {
      val errore = rifiutata { p.invio.invia(p.piano(op, conSelezione = selezione), FotoDaInviare(byte, "image/png", "ISTRUZIONE-SENTINELLA", selezione, maschera)) }
      assertEquals(op, AiAssistError.FileUnsupported to AiAssistImageEdit.ReasonMask, errore.code to errore.reason)
    }
    assertEquals(0, kit.arrivate.size)
    p.invio.invia(p.piano("insieme", conSelezione = true), foto(conSelezione = true))
    assertEquals("la foto e la selezione", 2, Regex(PNG.take(40)).findAll(kit.arrivate.single().second).count())
    // Agli altri modelli la selezione non si manda: i byte possono mancare.
    kit.gemini()
    kit.geminiRisponde()
    p.invio.invia(p.piano("ritaglio", conSelezione = true), FotoDaInviare(byte, "image/png", "ISTRUZIONE-SENTINELLA", conSelezione = true))
    p.invio.invia(p.piano("ritaglio-e-byte", conSelezione = true), foto(conSelezione = true))
    assertEquals(3, kit.arrivate.size)
    assertEquals("solo la foto", 1, Regex(PNG.take(40)).findAll(kit.arrivate.last().second).count())
  }

  private companion object {
    const val NATIVO = "gemini-nano-banana-3"
  }
}
