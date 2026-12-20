package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import android.content.ContextWrapper
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWorkResult
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ALTRO
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.FOTO_ROUTER
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.LITE
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.ZERI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.percorso
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.ISTRUZIONE
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.PICCOLA
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.disegno
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.inviata
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.leggi
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.png
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.testo
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Intreccio
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Pampai
import dev.pampa.pampai.core.assistant.assist.transcribe.NOTES
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeWiring
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.durable.BudgetAttempt
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.ObservedSettlement
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import io.mockk.mockk
import java.io.File
import java.io.InputStream
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.27a, tappa 3 · Dalla richiesta di un'app alla copia, con l'ospite vero dell'engine ([OspiteKit]). Ogni prova conta
 * gli invii arrivati al servizio: `foto.arrivate`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OspiteFotoTest {
  private val kit = OspiteKit()
  private val db get() = kit.foto.db

  @After fun chiudi() = kit.close()

  private val nessunaSpesa = false
  private val OspiteKit.invii get() = foto.arrivate.size
  private fun OspiteKit.ingressiPuliti() = ingressi.listFiles().orEmpty().isEmpty()
  private fun OspiteKit.copie() = File(cartella, "edit").listFiles().orEmpty().size

  private suspend fun OspiteKit.gratuito() {
    foto.openRouter(ZERI)
    foto.rispondi("/api/v1/chat/completions", corpo = "$FOTO_ROUTER}")
  }

  /** Il conto di una modifica nel registro: richieste contate, o null se non ha mai prenotato. */
  private suspend fun OspiteKit.posti(p: Pampai, opId: String): Long? =
    db.durable().attempt(RicevuteFoto.idTentativo(p.ricevuta(opId)!!.key))?.chargedRequests

  // ── chi puo', e quando si chiede il sì ─────────────────────────────────────────────────────────────────────

  @Test fun tastieraSiNotesNo() = kit.prova {
    val p = pronta()
    consenti(p, NOTES)
    assertEquals(AiAssistError.NotAuthorized, stato("op-qualsiasi-di-prova-1", NOTES).errore)
    val rifiuto = modifica(AiAssistImageEdit.newOpId(), NOTES)
    assertEquals(AiAssistError.NotAuthorized, rifiuto.rifiuto())
    assertNull(scope(NOTES))
    assertTrue("la foto di Notes non si apre", sorgenti.aperte.isEmpty())

    // La tastiera parte col suo tocco, anche se costa.
    val op = presa(KEYBOARD)
    val s = finita(op, KEYBOARD)
    assertNotNull(s.toString(), s.risultato)
    assertTrue(p.foglio.domande.isEmpty())
    assertEquals(1, invii)
    assertEquals(KEYBOARD, foto.consumi().single().callerApp)

    // I sì delle foto e quelli di Notes stanno nella stessa tabella e non si toccano fra loro.
    val dao = db.modelApprovals()
    fun si(servizio: String, revisione: Long) = dao.upsert(AssistModelApprovalEntity(KEYBOARD, servizio, "modello-finto", 1, revisione))
    fun rimasti() = dao.all().map { it.service }.sorted()
    val notes = TranscribeWiring.create(context, { db }, { mockk() }, { mockk() }, { mockk() }, { true }, { it })
    si("foto/gemini", 3)
    si("openrouter", 0)
    assertEquals(listOf("openrouter"), TranscriptionSettings({ db }, { null }, { it }, revision = { 0L }).approvals().map { it.service })
    assertEquals(emptyList<String>(), TranscriptionSettings({ db }, { null }, { it }, revision = { 3L }).approvals().map { it.service })
    notes.reconcile()
    assertEquals("la revisione delle foto non e' quella di Notes", listOf("foto/gemini", "openrouter"), rimasti())
    si("openrouter", 7)
    notes.reconcile()
    assertEquals(listOf("foto/gemini"), rimasti())
    si("openrouter", 0)
    dao.deleteFor(KEYBOARD)
    assertEquals(listOf("foto/gemini"), rimasti())
    // E al contrario: un no alle foto, dal ponte o dalla revoca di PampAI, lascia il sì di Notes della stessa app.
    si("openrouter", 0)
    p.host.setNeedConsent(KEYBOARD, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertEquals(listOf("openrouter"), rimasti())
    si("foto/gemini", 0)
    RegoleFoto { db }.cominciaRevoca(KEYBOARD)
    assertEquals(listOf("openrouter"), rimasti())
    assertTrue(p.senzaStoria())
  }

  @Test fun galleriaPrimoSiPoiOgniSpesa() = kit.prova {
    foto.gemini()
    foto.geminiRisponde()
    val p = accendi()
    val prima = modifica(AiAssistImageEdit.newOpId())
    assertEquals(AiAssistError.ConsentRequired, prima.rifiuto())
    assertEquals("""["app","image_edit"]""", prima["needs"].toString())
    assertTrue(sorgenti.aperte.isEmpty())
    consenti(p, GALLERY)

    p.foglio.subito = null
    repeat(2) { giro ->
      val op = AiAssistImageEdit.newOpId()
      val ascolto = OspiteKit.Ascolto()
      assertNull(modifica(op, ritorno = ascolto).rifiuto())
      finche("domanda $giro") { p.foglio.domande.size == giro + 1 && stato(op).inAttesa && "confirm" in ascolto.tipi() }
      p.foglio.domande.last().let {
        assertEquals(listOf(GALLERY, "MyCloud Gallery", op, "Gemini", LITE, 0.04, false), listOf(it.app, it.nomeApp, it.opId, it.servizio, it.modello, it.prezzoUsd, it.perSempre))
        assertFalse("SENTINELLA" in it.toString())
      }
      assertEquals("prima del sì non parte niente", giro, invii)
      assertNull("nessun indirizzo da aprire finche' nessuno lo apre", stato(op).json["confirmUri"])
      assertTrue("nemmeno nell'evento", ascolto.eventi().none { "confirmUri" in it || "pampai://" in it.toString() })
      assertTrue(p.rispondi(true))
      assertFalse("un gettone vale una volta", p.rispondi(true))
      assertNotNull(finita(op).risultato)
      assertEquals(giro + 1, p.foglio.ritirate.size)
    }
    assertEquals(2, invii)

    // Un no ferma solo quella modifica, senza spesa.
    val no = presa()
    finche("domanda del no") { p.foglio.domande.size == 3 }
    p.rispondi(false)
    assertEquals(Triple(AiAssistError.Cancelled, null, nessunaSpesa), finita(no).esito)

    // Senza un modo di chiedere il sì la galleria non comincia, e sa perche'. Alla tastiera il sì non serve.
    p.foglio.raggiungibile = false
    scope()!!.let { assertEquals(listOf("false", "not_ready", ModificaFotoPampai.MOTIVO_AVVISI), listOf("ready", "code", "reason").map { k -> (it[k] as JsonPrimitive).content }) }
    assertEquals("true", scope(KEYBOARD)!!["ready"].toString())
    assertEquals(AiAssistError.NotReady, modifica(AiAssistImageEdit.newOpId()).rifiuto())

    // Gratuita e chiesta dall'utente: parte senza domande.
    gratuito()
    val op = presa()
    finita(op).let { assertNotNull(it.risultato); assertEquals("\"free\"", it.ricevuta!!["cost"].toString()) }
    assertEquals(3, p.foglio.domande.size)
    assertEquals(3, invii)
    assertTrue(ingressiPuliti())
    assertTrue(p.senzaStoria())
  }

  /** Il primo sì della tastiera a un modello dal prezzo ignoto (H4): si salva dal foglio, prima di partire, e mai da solo. */
  @Test fun siAPrezzoIgnotoUnaVoltaSola() = kit.prova {
    val p = pronta()
    foto.gemini(ALTRO)
    foto.geminiRisponde(ALTRO)
    p.foglio.subito = null
    fun salvati() = db.modelApprovals().all().map { Triple(it.packageName, it.service, it.model) }
    suspend fun domanda(numero: Int): String = presa(KEYBOARD).also { finche("domanda $numero") { p.foglio.domande.size == numero } }

    // Fuori tempo non si scrive niente.
    val tardi = domanda(1)
    assertTrue(p.foglio.domande.last().perSempre)
    assertNull("il prezzo non e' noto", p.foglio.domande.last().prezzoUsd)
    avanza(120_001)
    assertEquals(Triple(AiAssistError.Timeout, null, nessunaSpesa), finita(tardi, KEYBOARD).esito)
    assertFalse(p.rispondi(true))
    assertEquals(emptyList<Any>(), salvati())

    // Se il disco non lo scrive vale per questa modifica, e la prossima volta si richiede.
    foto.rompi("BEFORE INSERT ON assist_model_approvals")
    val rotta = domanda(2)
    assertTrue(p.rispondi(true))
    assertNotNull(finita(rotta, KEYBOARD).risultato)
    foto.ripara()
    assertEquals(emptyList<Any>(), salvati())

    val op = domanda(3)
    assertTrue(p.rispondi(true))
    assertFalse("un secondo tocco non cancella il sì appena dato", p.rispondi(true))
    assertNotNull(finita(op, KEYBOARD).risultato)
    assertEquals(listOf(Triple(KEYBOARD, "foto/gemini", ALTRO)), salvati())
    // Da adesso non chiede piu', e il ponte da solo non fa rinascere un sì tolto.
    avanza(300_001)
    assertNotNull(finita(presa(KEYBOARD), KEYBOARD).risultato)
    assertEquals(3, p.foglio.domande.size)
    val permessi = p.ponte.approvals as ApprovazioniFoto
    permessi.revoke(KEYBOARD, "Gemini|$ALTRO")
    permessi.approve(KEYBOARD, "Gemini|$ALTRO")
    assertFalse(permessi.isApproved(KEYBOARD, "Gemini|$ALTRO"))
    // Tolto fra il sì dell'utente e la conferma del ponte: nemmeno quello rinasce, e quella modifica va avanti.
    val tolta = domanda(4)
    p.foglio.allaChiusura = { permessi.revoke(KEYBOARD) }
    assertTrue(p.rispondi(true))
    assertNotNull(finita(tolta, KEYBOARD).risultato)
    assertEquals(emptyList<Any>(), salvati())
    domanda(5)
    assertTrue(p.rispondi(true))
    finche("sì salvato") { p.ponte.approvals.isApproved(KEYBOARD, "Gemini|$ALTRO") }
    assertFalse(p.ponte.approvals.isApproved(KEYBOARD, "Gemini|$LITE"))
    assertFalse(p.ponte.approvals.isApproved(GALLERY, "Gemini|$ALTRO"))
    // Una revoca appena cominciata lo spegne gia', e un sì di prima non torna buono quando finisce.
    finche("quinta finita") { p.ricevuta(p.foglio.domande.last().opId)!!.finished }
    val regole = RegoleFoto { db }
    val revisione = regole.cominciaRevoca(KEYBOARD)
    fun approvatoCon(quale: Long): Boolean {
      db.modelApprovals().upsert(AssistModelApprovalEntity(KEYBOARD, "foto/gemini", ALTRO, 1, quale))
      return p.ponte.approvals.isApproved(KEYBOARD, "Gemini|$ALTRO")
    }
    assertFalse(approvatoCon(revisione))
    assertTrue(regole.finisciRevoca(KEYBOARD, revisione))
    assertFalse(approvatoCon(revisione - 1))
    assertTrue(approvatoCon(revisione))
  }

  /** Il sì permanente resta solo se il ponte lo riceve, e solo per la modifica in cui e' stato dato: nel dubbio si richiede. */
  @Test fun siPermanenteSoloSeRicevuto() = kit.prova {
    val p = pronta()
    foto.gemini(ALTRO)
    foto.geminiRisponde(ALTRO)
    p.foglio.subito = null
    fun salvati() = db.modelApprovals().all().map { it.model }
    // Il tocco arriva nell'istante in cui l'attesa scade: la domanda lo prende, ma il ponte ha gia' chiuso.
    val alLimite = presa(KEYBOARD)
    finche("domanda") { p.foglio.domande.size == 1 }
    allIstante(120_000)
    assertTrue(p.rispondi(true))
    assertEquals(Triple(AiAssistError.Timeout, null, nessunaSpesa), finita(alLimite, KEYBOARD).esito)
    assertEquals("scaduta", emptyList<String>(), salvati())
    // Letto dal foglio, e il ponte scade prima di riceverlo. Una conferma che arriva dopo non e' la sua.
    val persa = presa(KEYBOARD)
    finche("seconda domanda") { p.foglio.domande.size == 2 }
    assertTrue(p.foglio.domande.last().perSempre)
    p.foglio.allaChiusura = { avanza(120_001) }
    assertTrue(p.rispondi(true))
    assertEquals(Triple(AiAssistError.Timeout, null, nessunaSpesa), finita(persa, KEYBOARD).esito)
    p.ponte.approvals.approve(KEYBOARD, "Gemini|$ALTRO")
    assertEquals("scaduta dopo il sì", emptyList<String>(), salvati())
    // Passati cinque minuti, o la raffica farebbe una domanda che non vale per sempre.
    avanza(300_001)
    // L'utente tocca e PampAI muore prima che il ponte lo legga.
    presa(KEYBOARD)
    finche("terza domanda") { p.foglio.domande.size == 3 }
    assertTrue(p.rispondi(true))
    p.spegni()
    val nuova = accendi()
    assertEquals("morta", emptyList<String>(), salvati())
    assertEquals(0, invii)
    // Quindi la prossima volta si richiede.
    nuova.foglio.subito = null
    val viva = presa(KEYBOARD)
    finche("si richiede") { nuova.foglio.domande.size == 1 }
    assertTrue(nuova.foglio.domande.single().perSempre)

    // Due domande sullo stesso modello. Una riceve il sì e si annulla prima che il ponte lo sappia: l'altra non lo eredita.
    val annullata = presa(KEYBOARD)
    finche("due domande") { nuova.foglio.domande.size == 2 }
    assertTrue(nuova.foglio.domande.last().perSempre)
    nuova.foglio.allaChiusura = { annulla(annullata, KEYBOARD) }
    assertTrue(nuova.rispondi(true))
    finche("annullata") { nuova.ricevuta(annullata)!!.finished }
    nuova.ponte.approvals.approve(KEYBOARD, "Gemini|$ALTRO")
    assertEquals("annullata dopo il sì", emptyList<String>(), salvati())
    assertTrue("l'altra aspetta ancora", stato(viva, KEYBOARD).inAttesa)
    // Il suo sì vale da quando il ponte lo riceve, e resta anche se poi la modifica si ferma senza rete.
    rete(collegata = false)
    assertTrue(nuova.rispondi(true, quale = 0))
    assertEquals(Triple(AiAssistError.Failed, AiAssistImageEdit.ReasonNotSent, nessunaSpesa), finita(viva, KEYBOARD).esito)
    assertEquals(listOf(ALTRO), salvati())
    assertEquals(0, invii)
  }

  @Test fun siDopo90Secondi() = kit.prova {
    val p = pronta()
    p.foglio.subito = null
    val op = presa()
    finche("domanda") { stato(op).inAttesa }
    assertEquals("la foto si legge subito, prima del sì", 1, sorgenti.chiuse.size)
    avanza(90_000)
    assertTrue(stato(op).inAttesa)
    assertEquals(0, invii)
    p.rispondi(true)
    assertNotNull(finita(op).risultato)
    assertEquals(1, invii)

    // Oltre i 120 secondi l'attesa finisce e un sì tardivo non vale.
    val tardi = presa()
    finche("seconda domanda") { stato(tardi).inAttesa }
    avanza(120_001)
    assertEquals(Triple(AiAssistError.Timeout, null, nessunaSpesa), finita(tardi).esito)
    assertNull("un avviso rimasto non riapre il foglio", p.conferme.inAttesa(p.foglio.domande.last().gettone))
    assertFalse(p.rispondi(true))
    assertEquals(2, p.foglio.ritirate.size)
    assertEquals(1, invii)
    assertEquals(2, sorgenti.aperte.size)
    assertTrue(ingressiPuliti())
  }

  @Test fun secondaConSiDopo50Secondi() = kit.prova {
    val p = pronta()
    val fermo = servizioFermo()
    val prima = presa(KEYBOARD)
    fermo.partita()
    p.foglio.subito = null
    val seconda = presa()
    finche("domanda") { stato(seconda).inAttesa }
    avanza(50_000)
    p.rispondi(true)
    // I 60 secondi di coda cominciano dal sì.
    fase(seconda, AiAssistImageEdit.PhaseQueued)
    avanza(50_000)
    assertEquals(AiAssistImageEdit.PhaseQueued, stato(seconda).fase)
    assertEquals(1, invii)
    fermo.lascia()
    assertNotNull(finita(prima, KEYBOARD).risultato)
    assertNotNull(finita(seconda).risultato)
    assertEquals(2, invii)
  }

  @Test fun secondaConfermataInCoda50Secondi() = kit.prova {
    val p = pronta()
    val fermo = servizioFermo()
    presa(KEYBOARD)
    fermo.partita()
    val seconda = presa()
    fase(seconda, AiAssistImageEdit.PhaseQueued)
    assertEquals(1, p.foglio.domande.size)
    avanza(50_000)
    assertEquals(AiAssistImageEdit.PhaseQueued, stato(seconda).fase)
    fermo.lascia()
    assertNotNull(finita(seconda).risultato)
    assertEquals(2, invii)

    // Un'attesa piu' lunga finisce senza spesa, e il posto resta di chi lavora.
    val ancora = servizioFermo()
    val terza = presa(KEYBOARD)
    ancora.partita()
    val quarta = presa()
    fase(quarta, AiAssistImageEdit.PhaseQueued)
    avanza(60_001)
    assertEquals(Triple(AiAssistError.Busy, null, nessunaSpesa), finita(quarta).esito)
    assertNull(posti(p, quarta))
    ancora.lascia()
    assertNotNull(finita(terza, KEYBOARD).risultato)
    assertEquals(3, invii)
  }

  @Test fun nonFidataGratisNoSenzaSpesa() = kit.prova {
    val p = pronta()
    gratuito()
    p.foglio.subito = false
    val no = presa(nonFidata = true)
    assertEquals(Triple(AiAssistError.Cancelled, null, nessunaSpesa), finita(no).esito)
    assertEquals("anche gratuita, se il testo non e' dell'utente si chiede", 1, p.foglio.domande.size)
    assertEquals(0.0, p.foglio.domande.single().prezzoUsd!!, 0.0)
    assertEquals(0, invii)
    assertNull(posti(p, no))
    assertTrue(ingressiPuliti())

    // Col sì parte, e anche al modello gratuito il testo arriva dentro il recinto.
    p.foglio.subito = true
    finita(presa(nonFidata = true)).let { assertNotNull(it.toString(), it.risultato); assertEquals("\"free\"", it.ricevuta!!["cost"].toString()) }
    assertTrue(Regex("(?s)<request-[^>]+>\\n$ISTRUZIONE\\n</request-[^>]+>").matches(testo(foto.arrivate.single().second)))
    assertTrue(p.senzaStoria())
  }

  @Test fun tastieraLavoraMentreGalleryAspetta() = kit.prova {
    val p = pronta()
    p.foglio.subito = null
    val galleria = presa()
    finche("domanda") { stato(galleria).inAttesa }
    val tastiera = presa(KEYBOARD)
    assertNotNull(finita(tastiera, KEYBOARD).risultato)
    assertTrue(stato(galleria).inAttesa)
    assertEquals(1, invii)
    p.rispondi(true)
    assertNotNull(finita(galleria).risultato)
    assertEquals(2, invii)
  }

  // ── la copia ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun galleriaMuoreERiprendeEntroUnOra() = kit.prova {
    val p = pronta()
    val ascolto = OspiteKit.Ascolto()
    val fermo = servizioFermo()
    val op = AiAssistImageEdit.newOpId()
    assertNull(modifica(op, ritorno = ascolto).rifiuto())
    fermo.partita()
    finche("evento della partenza") { ascolto.eventi().any { it["spent"].toString() == "true" } }
    ascolto.muori()
    val prima = ascolto.eventi().size
    fermo.lascia()
    finche("fine senza nessuno che guarda") { p.ricevuta(op)!!.finished && p.esiti.isNotEmpty() }
    assertEquals("a chi e' morto non arriva piu' niente", prima, ascolto.eventi().size)

    avanza(59 * 60_000)
    val copia = copia(p, op)
    assertEquals("la foto del servizio, intera", 20 to 20, leggi(copia).let { it.width to it.height })
    stato(op).ricevuta!!.let { assertEquals(listOf("\"Gemini\"", "\"$LITE\"", "\"paid\""), listOf(it["service"], it["model"], it["cost"]).map { v -> v.toString() }) }
    assertFalse("la frase del modello non esce", "SENTINELLA" in stato(op).toString())
    val indirizzo = stato(op).risultato!!
    assertTrue("un'altra app non la legge", runCatching { p.registro.open(indirizzo, OspiteKit.UID.getValue(KEYBOARD)) }.isFailure)
    assertNull(stato(op, KEYBOARD).risultato)
    // Riconsegnarla non allunga la sua ora.
    avanza(61_000)
    assertEquals(AiAssistError.ResultGone, stato(op).errore)
    assertTrue(runCatching { p.registro.open(indirizzo, OspiteKit.UID.getValue(GALLERY)) }.isFailure)
    p.registro.sweep()
    assertEquals(0, copie())

    // Il rilascio si puo' ripetere, e non tocca il conto.
    val altra = presa()
    finita(altra)
    repeat(2) { rilascia(altra); assertEquals(AiAssistError.ResultGone, stato(altra).errore) }
    assertEquals(0, copie())
    assertEquals(listOf(1L, 1L), listOf(posti(p, op), posti(p, altra)))
    assertEquals(2, invii)
    assertEquals(2, foto.consumi().size)
  }

  @Test fun consegnaInRitardoNessunNuovoInvio() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val entrata = CountDownLatch(1)
    val via = CountDownLatch(1)
    // Il servizio ha risposto, e il telefono si pianta mentre ricompone la foto.
    foto.geminiRisponde { codec.allaLettura = { entrata.countDown(); via.await(30, TimeUnit.SECONDS) } }
    val op = presa()
    finche("risposta arrivata") { entrata.count == 0L }
    avanza(60_001)
    assertEquals(Triple(AiAssistError.Timeout, AiAssistImageEdit.ReasonDeliveryTimeout, true), finita(op).esito)
    assertTrue(p.ricevuta(op)!!.spent)
    assertEquals(1, invii)

    // La stessa richiesta di nuovo, e un lavoro rilanciato: nessun altro invio. Il posto e' libero per gli altri.
    foto.geminiRisponde()
    assertEquals("true", modifica(op)["duplicate"].toString())
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
    assertNotNull(finita(presa(KEYBOARD), KEYBOARD).risultato)
    assertEquals(2, invii)

    via.countDown()
    finche("copia ritrovata") { stato(op).risultato != null }
    assertEquals(20, leggi(copia(p, op)).width)
    assertEquals(AiAssistImageEdit.StateDone, p.ricevuta(op)!!.state)
    assertEquals(2, invii)
    assertEquals("un invio, un consumo", 1, foto.consumi().count { it.callerApp == GALLERY })

    // Anche dopo un riavvio, finche' non si rilascia.
    p.spegni()
    val nuova = accendi()
    assertNotNull(stato(op).risultato)
    rilascia(op)
    assertEquals(AiAssistError.ResultGone, stato(op).errore)
    nuova.spegni()
    accendi()
    assertEquals(AiAssistError.ResultGone, stato(op).errore)
    assertEquals(2, invii)
  }

  /** La copia entra nell'indice quando la revoca e' finita e l'utente ha gia' dato un sì nuovo. Non e' quella che ha accettato. */
  @Test fun copiaDopoLaRevocaNonTorna() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val entrata = CountDownLatch(1)
    val via = CountDownLatch(1)
    foto.geminiRisponde { codec.allaLettura = { entrata.countDown(); via.await(30, TimeUnit.SECONDS) } }
    val op = presa()
    finche("risposta arrivata") { entrata.count == 0L }
    avanza(60_001)
    finita(op)
    val regole = RegoleFoto { db }
    val revisione = regole.cominciaRevoca(GALLERY)
    p.host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertTrue(regole.finisciRevoca(GALLERY, revisione))
    consenti(p, GALLERY)
    // Passato un altro minuto l'ospite la dimentica: da qui decide la ricevuta.
    avanza(60_001)
    stato(op)
    via.countDown()
    // Letta in Room: l'indice non la mostrerebbe piu'.
    finche("copia nell'indice") { db.assistResults().all().isNotEmpty() }
    val indirizzo = db.assistResults().all().single().id
    assertNull(stato(op).toString(), stato(op).risultato)
    assertTrue("la spesa resta", stato(op).spesa)
    p.spegni()
    val nuova = accendi()
    assertFalse(apre(nuova, indirizzo))
    assertEquals(0, copie())
    assertNull("nemmeno dopo un riavvio", stato(op).risultato)
    assertTrue(nuova.ricevuta(op)!!.let { it.released && it.spent })
    assertEquals(1, invii)
    assertEquals(1, foto.consumi().size)
  }

  @Ignore("Difetto della R39 corretto nella R39.1: dopo un sì nuovo si pubblica lo stesso la foto scaduta di prima della revoca. Da accendere con la R39.1.")
  @Test fun nuovoSiNonPubblicaLaFotoVecchia() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val entrata = CountDownLatch(1)
    val via = CountDownLatch(1)
    foto.geminiRisponde { codec.allaLettura = { entrata.countDown(); via.await(30, TimeUnit.SECONDS) } }
    val op = presa()
    finche("risposta arrivata") { entrata.count == 0L }
    avanza(60_001)
    finita(op)
    // Tutto nel minuto in cui l'ospite la ricorda ancora.
    p.host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    consenti(p, GALLERY)
    val ricomposta = CountDownLatch(1)
    codec.allaScrittura = { ricomposta.countDown() }
    via.countDown()
    finche("ricomposta") { ricomposta.count == 0L }
    Thread.sleep(300)
    scheduler.runCurrent()
    assertEquals("nessuna copia resta da noi", 0, copie())
    assertTrue(p.registro.forOp(GALLERY, op).isEmpty())
    assertNull(stato(op).risultato)
  }

  /**
   * L'annullamento arriva a copia gia' pronta, e PampAI muore fra la ricevuta e il ritiro della copia (P-122). L'app ha gia'
   * l'indirizzo, e il provider lo serve senza passare dallo stato.
   */
  @Test fun annullataAlTraguardoNonTorna() = kit.prova {
    val p = pronta()
    val op = presa()
    val indirizzo = finita(op).risultato!!
    assertTrue(apre(p, indirizzo))
    p.p.ricevute.put(p.ricevuta(op)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Cancelled))
    p.spegni()
    val nuova = accendi()
    assertFalse("l'indirizzo gia' dato", apre(nuova, indirizzo))
    assertEquals("e il file se ne va", 0, copie())
    assertNull(stato(op).toString(), stato(op).risultato)
    assertTrue(nuova.ricevuta(op)!!.let { it.released && it.spent })
    // Una scadenza invece non la scarta.
    val altra = presa(KEYBOARD)
    val buono = finita(altra, KEYBOARD).risultato!!
    nuova.p.ricevute.put(nuova.ricevuta(altra)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Timeout))
    nuova.spegni()
    val ultima = accendi()
    assertTrue(apre(ultima, buono, KEYBOARD))
    assertNotNull(stato(altra, KEYBOARD).risultato)
    assertEquals(2, invii)
  }

  /** Se al riavvio le ricevute non si leggono, chi ha scartato cosa non si sa: nessun indirizzo si apre e nessun file si perde. */
  @Test fun ricevuteIlleggibiliCopieChiuseMaSalve() = kit.prova {
    val p = pronta()
    val buona = finita(presa()).risultato!!
    val op = presa(KEYBOARD)
    val scartata = finita(op, KEYBOARD).risultato!!
    p.p.ricevute.put(p.ricevuta(op)!!.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Cancelled))
    p.spegni()
    foto.sql("ALTER TABLE assist_image_edit_receipts RENAME TO nascosta")
    val cieca = accendi(conti = {})
    assertNull("le foto non si offrono", cieca.hosting.photos)
    assertEquals(false to false, apre(cieca, buona) to apre(cieca, scartata, KEYBOARD))
    cieca.registro.sweep()
    assertEquals("pagate: i file restano", 2, copie())
    cieca.spegni()
    foto.sql("ALTER TABLE nascosta RENAME TO assist_image_edit_receipts")
    val nuova = accendi()
    assertEquals(true to false, apre(nuova, buona) to apre(nuova, scartata, KEYBOARD))
    assertEquals(1, copie())
    assertEquals(2, invii)
  }

  /**
   * La foto e' pronta fra l'inizio della revoca e il no salvato dall'ospite. Non entra nell'indice, quindi il ponte non da'
   * l'indirizzo: chiude pagata e senza posto. Niente riparte, e un sì nuovo non la riporta.
   */
  @Test fun consegnaDuranteLaRevocaNonEsce() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val regole = RegoleFoto { db }
    var revisione = 0L
    foto.geminiRisponde { codec.allaLettura = { revisione = regole.cominciaRevoca(GALLERY) } }
    val ascolto = OspiteKit.Ascolto()
    val op = AiAssistImageEdit.newOpId()
    assertNull(modifica(op, ritorno = ascolto).rifiuto())
    finche("fine") { p.esiti.isNotEmpty() }
    assertEquals("il no non e' ancora salvo", AiAssistConsentState.Allowed, p.host.needConsent(GALLERY, AiAssistError.NeedsImageEdit))
    assertFalse("nessun indirizzo all'app", "done" in ascolto.tipi())
    val chiusa = Triple(AiAssistError.NoSpace, null, true)
    assertEquals(chiusa, stato(op).esito)
    assertTrue(p.ricevuta(op)!!.let { it.released && it.spent })
    assertEquals("true", modifica(op)["duplicate"].toString())
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))

    p.host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertTrue(regole.finisciRevoca(GALLERY, revisione))
    assertEquals(0, copie())
    consenti(p, GALLERY)
    assertNull(stato(op).risultato)
    p.spegni()
    accendi()
    assertNull(stato(op).risultato)
    assertEquals(chiusa, stato(op).esito)
    assertEquals(listOf(1, 1), listOf(invii, foto.consumi().size))
    foto.geminiRisponde()
    assertNotNull("una modifica nuova invece parte", finita(presa()).risultato)
  }

  /** Scaduta e mai ritrovata: se l'app la scarta, resta scartata anche dopo un riavvio. */
  @Test fun scadutaEScartataResta() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val entrata = CountDownLatch(1)
    val via = CountDownLatch(1)
    foto.geminiRisponde { codec.allaLettura = { entrata.countDown(); via.await(30, TimeUnit.SECONDS) } }
    val op = presa()
    finche("risposta arrivata") { entrata.count == 0L }
    avanza(60_001)
    finita(op)
    annulla(op)
    assertTrue("lo scarto e' scritto", p.ricevuta(op)!!.released)
    val ricomposta = CountDownLatch(1)
    codec.allaScrittura = { ricomposta.countDown() }
    via.countDown()
    finche("ricomposta") { ricomposta.count == 0L }
    Thread.sleep(300)
    scheduler.runCurrent()
    assertNull(stato(op).risultato)
    assertEquals(0, copie())
    p.spegni()
    accendi()
    assertNull(stato(op).risultato)
    assertEquals(1, invii)
  }

  @Ignore("MG-35, difetto della R39 corretto nella R39.1: la foto scartata oltre un minuto dopo la scadenza si registra lo stesso. Da accendere con la R39.1.")
  @Test fun scartataDopoUnAltroMinutoNonResta() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val entrata = CountDownLatch(1)
    val via = CountDownLatch(1)
    foto.geminiRisponde { codec.allaLettura = { entrata.countDown(); via.await(30, TimeUnit.SECONDS) } }
    val op = presa()
    finche("risposta arrivata") { entrata.count == 0L }
    avanza(60_001)
    finita(op)
    // Passato un altro minuto l'ospite la dimentica: resta solo la ricevuta.
    avanza(60_001)
    stato(op)
    annulla(op)
    val ricomposta = CountDownLatch(1)
    codec.allaScrittura = { ricomposta.countDown() }
    via.countDown()
    finche("ricomposta") { ricomposta.count == 0L }
    Thread.sleep(300)
    scheduler.runCurrent()
    assertEquals("nessuna copia resta da noi", 0, copie())
    assertTrue(p.registro.forOp(GALLERY, op).isEmpty())
    assertNull(stato(op).risultato)
    assertEquals(1, invii)
  }

  // ── i no prima della foto ──────────────────────────────────────────────────────────────────────────────────

  private fun OspiteKit.rifiutaPrimaDellaFoto(p: Pampai, codice: String, motivo: String? = null) {
    for (app in listOf(GALLERY, KEYBOARD)) {
      val blocco = scope(app)!!
      assertEquals(listOf("false", codice), listOf(blocco["ready"].toString(), (blocco["code"] as JsonPrimitive).content))
      motivo?.let { assertEquals(it, (blocco["reason"] as JsonPrimitive).content) }
      assertEquals(codice, modifica(AiAssistImageEdit.newOpId(), app).rifiuto())
    }
    assertTrue("nessuna lettura", sorgenti.aperte.isEmpty())
    assertEquals("nessuna rete", 0, invii)
    assertTrue(p.rinnovi.isEmpty())
    assertTrue(p.foglio.domande.isEmpty())
    assertTrue(p.p.ricevute.all().isEmpty())
  }

  @Test fun soloGratisZeroReteEZeroLetture() = kit.prova {
    val p = pronta()
    foto.soloGratuiti(true)
    rifiutaPrimaDellaFoto(p, AiAssistError.ImageFreeOnly)
  }

  @Test fun prezzoIgnotoConTettoPrimaDelFile() = kit.prova {
    val p = pronta()
    foto.gemini(ALTRO)
    assertEquals("\"unknown\"", scope()!!["cost"].toString())
    p.p.budgets.configure(BudgetCap("profilo", false, 0, Long.MAX_VALUE, 1_000, Long.MAX_VALUE, 5_000_000))
    rifiutaPrimaDellaFoto(p, AiAssistError.PriceUnknownWithCap)
  }

  @Test fun limiteGlobaleBloccaLeFoto() = kit.prova {
    val p = pronta()
    p.p.budgets.configure(BudgetCap("profilo", false, 0, Long.MAX_VALUE, 1_000, 50_000, null))
    rifiutaPrimaDellaFoto(p, AiAssistError.NotReady, ModelliFoto.MOTIVO_LIMITI)
  }

  @Test fun motivoFatturazioneNelloScope() = kit.prova {
    val p = pronta()
    scope()!!.let { assertEquals(listOf("true", "\"paid\"", "\"Gemini\"", "\"$LITE\""), listOf(it["ready"], it["cost"], it["service"], it["model"]).map { v -> v.toString() }) }
    foto.fatturazione(AiKeyBilling.Free)
    rifiutaPrimaDellaFoto(p, AiAssistError.ImageNoModel, ModelliFoto.MOTIVO_FATTURAZIONE)
  }

  /** I limiti delle app si contano dalle ricevute: se non si leggono, niente passa come se fosse la prima (P-129). */
  @Test fun letturaPersaNonSuperaILimiti() = kit.prova {
    val p = pronta()
    p.p.senzaElenco = true
    assertEquals(AiAssistError.Failed, modifica(AiAssistImageEdit.newOpId()).rifiuto())
    assertTrue(sorgenti.aperte.isEmpty())
    p.p.senzaElenco = false
    assertNotNull(finita(presa()).risultato)
    // Il tetto dell'app e' quello scelto in PampAI.
    RegoleFoto { db }.cambiaPerGiorno(GALLERY, 1)
    assertEquals(AiAssistError.LimitReached, modifica(AiAssistImageEdit.newOpId()).rifiuto())
    assertEquals(1, invii)

    // Il ponte perde la lettura e conta zero; prima che accetti, un'altra domanda rimette in pari i conti. Passato un minuto
    // l'ospite non ricorda piu' nemmeno la prima: restano solo le ricevute.
    avanza(60_001)
    val aperte = sorgenti.aperte.size
    p.p.senzaElenco = true
    p.p.dopoElencoPerso = { p.p.senzaElenco = false; runBlocking { p.p.riconcilia() } }
    assertEquals(AiAssistError.Failed, modifica(AiAssistImageEdit.newOpId()).rifiuto())
    assertNull("la corsa c'e' stata", p.p.dopoElencoPerso)
    assertTrue("e i conti erano in pari", p.p.ricevute.inPari)
    assertEquals(listOf(aperte, 1, 1), listOf(sorgenti.aperte.size, p.p.ricevute.all().size, invii))
    // Con un posto in piu' la stessa corsa passa.
    RegoleFoto { db }.cambiaPerGiorno(GALLERY, 2)
    p.p.senzaElenco = true
    p.p.dopoElencoPerso = { p.p.senzaElenco = false; runBlocking { p.p.riconcilia() } }
    assertNotNull(finita(presa()).risultato)
    assertNull(p.p.dopoElencoPerso)
  }

  // ── i no all'ultimo momento, senza spesa ───────────────────────────────────────────────────────────────────

  @Test fun tettoFinitoInCodaNonRisultaSpeso() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val fermo = servizioFermo()
    presa(KEYBOARD)
    fermo.partita()
    val seconda = presa()
    fase(seconda, AiAssistImageEdit.PhaseQueued)
    p.p.tetto.setDailyRequestCap(1)
    fermo.lascia()
    assertEquals(Triple(AiAssistError.LimitReached, null, nessunaSpesa), finita(seconda).esito)
    assertNull(posti(p, seconda))

    // Finito proprio mentre si prepara la foto: se ne accorge l'ultimo controllo.
    foto.geminiRisponde()
    p.p.tetto.setDailyRequestCap(2)
    codec.allaScrittura = { runBlocking { p.p.tetto.setDailyRequestCap(1) } }
    val terza = presa()
    assertEquals(Triple(AiAssistError.LimitReached, null, nessunaSpesa), finita(terza).esito)
    assertFalse(p.ricevuta(terza)!!.spent)
    assertNull("nessun posto preso", posti(p, terza))
    assertEquals(1, invii)

    // Accettata ieri con l'ultimo posto preso da altri, parte oggi: conta il giorno in cui si invia.
    p.p.tetto.setDailyRequestCap(2)
    val ancora = servizioFermo()
    presa(KEYBOARD)
    ancora.partita()
    p.p.tetto.setDailyRequestCap(3)
    val domani = presa()
    fase(domani, AiAssistImageEdit.PhaseQueued)
    p.p.tetto.setDailyRequestCap(1)
    foto.avanti = 24 * 3_600_000L
    ancora.lascia()
    assertNotNull(finita(domani).risultato)
    assertEquals(3, invii)
    suspend fun contate(avanti: Long) = p.p.tetto.dayWindow(System.currentTimeMillis() + avanti).let { (da, a) -> db.durable().chargedRequests(da, a) }
    assertEquals("due ieri, una oggi", 2L to 1L, contate(0) to contate(foto.avanti))
    assertEquals("il tetto di oggi e' finito con quella", SpendCapStatus.Blocked100(1, 1), p.p.tetto.currentStatus())
    assertEquals(AiAssistError.LimitReached, modifica(AiAssistImageEdit.newOpId()).rifiuto())
  }

  @Test fun attesaDelServizioNonRisultaSpesa() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    val fermo = servizioFermo(codice = 429, corpo = "{}", testate = mapOf("Retry-After" to "120"))
    val prima = presa(KEYBOARD)
    fermo.partita()
    val seconda = presa()
    fase(seconda, AiAssistImageEdit.PhaseQueued)
    fermo.lascia()
    finita(prima, KEYBOARD).let { assertEquals(Triple(AiAssistError.LimitReached, null, true), it.esito); assertTrue(it.attesa!! in 100_000..120_000) }
    assertEquals(Triple(AiAssistError.LimitReached, null, nessunaSpesa), finita(seconda).esito)
    assertNull(posti(p, seconda))
    assertEquals("nessun rinvio da solo", 1, invii)

    // Il limite arriva mentre si prepara la foto: l'app sa anche quanto aspettare.
    foto.gemini(ALTRO)
    codec.allaScrittura = { runBlocking { p.p.ledger.cooldown("foto/gemini/$ALTRO", System.currentTimeMillis() + 90_000, "OBSERVED_RETRY_ELIGIBILITY") } }
    val terza = finita(presa())
    assertEquals(Triple(AiAssistError.LimitReached, null, nessunaSpesa), terza.esito)
    assertTrue(terza.attesa!! in 60_000..90_000)
    assertEquals(1, invii)
  }

  @Test fun cambioModelloPrimaDiEditing() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    foto.geminiRisponde(ALTRO)
    val cambiata = Triple(AiAssistError.Failed, AiAssistImageEdit.ReasonModelChanged, nessunaSpesa)
    suspend fun altro() = foto.preferenze.setPhotoEditModel(ProviderId.GEMINI, ALTRO)
    suspend fun questo() = foto.preferenze.setPhotoEditModel(ProviderId.GEMINI, LITE)
    p.foglio.subito = null

    // Cambiato fra la domanda e il sì, e rimesso com'era: il sì valeva per la scelta di prima.
    for ((giro, cambio) in listOf<suspend () -> Unit>({ altro() }, { altro(); questo() }).withIndex()) {
      questo()
      val op = presa()
      finche("domanda $giro") { p.foglio.domande.size == giro + 1 }
      cambio()
      p.rispondi(true)
      assertEquals("giro $giro", cambiata, finita(op).esito)
      assertFalse(p.ricevuta(op)!!.spent)
      assertNull(posti(p, op))
    }
    // Cambiato e rimesso mentre si prepara la foto, e poi il solo instradamento: li vede solo l'ultimo controllo.
    p.foglio.subito = true
    questo()
    codec.allaScrittura = { runBlocking { altro(); questo() } }
    assertEquals(cambiata, finita(presa()).esito)
    codec.allaScrittura = { runBlocking { altro() } }
    assertEquals(cambiata, finita(presa()).esito)
    assertEquals(0, invii)

    // Il modello di adesso invece parte, ed e' quello scritto nella ricevuta.
    val op = presa()
    assertNotNull(finita(op).risultato)
    assertEquals(percorso(ALTRO), foto.arrivate.single().first)
    assertEquals(listOf("Gemini", ALTRO, "unknown"), p.ricevuta(op)!!.let { listOf(it.service, it.model, it.cost) })
    assertTrue(ingressiPuliti())
  }

  /** Il ponte accetta su quello che gli si e' detto un attimo prima. Se intanto e' cambiato, il piano e' un altro: non parte. */
  @Test fun cambioMentreSiAccettaNonParte() = kit.prova {
    val codec = Intreccio()
    val p = pronta(codec)
    // Il foglio mostrerebbe un modello e il sì varrebbe per un altro: non si mostra.
    sorgenti.allaPorta = { runBlocking { foto.preferenze.setPhotoEditModel(ProviderId.GEMINI, ALTRO) } }
    assertEquals(Triple(AiAssistError.Cancelled, null, nessunaSpesa), finita(presa()).esito)
    assertTrue(p.foglio.domande.isEmpty())

    // Gratuita per il ponte, a pagamento per il piano. Il listino va e viene, e l'ultimo controllo lo trova come nel piano.
    gratuito()
    val costa = """{"prompt":"0.001"}"""
    sorgenti.allaPorta = { runBlocking { foto.openRouter(costa) } }
    val op = presa()
    foto.openRouter(ZERI)
    codec.allaScrittura = { runBlocking { foto.openRouter(costa) } }
    assertEquals(Triple(AiAssistError.Failed, AiAssistImageEdit.ReasonModelChanged, nessunaSpesa), finita(op).esito)
    assertNull(posti(p, op))
    assertEquals(0, invii)
  }

  @Test fun senzaReteNessunaModificaParte() = kit.prova {
    val p = pronta()
    p.p.tetto.setDailyRequestCap(1)
    for ((app, collegata) in listOf(GALLERY to false, KEYBOARD to false, GALLERY to true, KEYBOARD to true)) {
      // Collegata vuol dire: a un Wi-Fi che non porta a Internet.
      rete(collegata, arriva = false)
      val op = presa(app)
      assertEquals("$app $collegata", Triple(AiAssistError.Failed, AiAssistImageEdit.ReasonNotSent, nessunaSpesa), finita(op, app).esito)
      p.ricevuta(op)!!.let { assertEquals(AiAssistImageEdit.StateFailed to false, it.state to it.spent) }
      assertNull(db.imageEdits().receipt(p.ricevuta(op)!!.key)!!.dispatchAtMillis)
      assertNull(posti(p, op))
    }
    assertTrue(foto.consumi().isEmpty())
    // Il posto del giorno e' ancora li'.
    rete()
    assertNotNull(finita(presa()).risultato)
    assertEquals(1, invii)
  }

  /** Il controllo vero di Android, e accanto quello della trascrizione, che resta com'era. */
  @Test fun soloUnaReteCheArrivaAInternet() = kit.prova {
    fun fotoETrascrizione(c: Context = context) = OspiteFoto.arrivaAInternet(c) to TranscribeWiring.online(c)
    rete()
    assertEquals(true to true, fotoETrascrizione())
    rete(arriva = false)
    assertEquals("Wi-Fi senza Internet", false to true, fotoETrascrizione())
    rete(collegata = false)
    assertEquals("nessuna rete", false to false, fotoETrascrizione())
    val guasto = object : ContextWrapper(context) {
      override fun getSystemService(name: String): Any = throw SecurityException("guasto finto")
    }
    assertEquals("Android non risponde", false to true, fotoETrascrizione(guasto))
  }

  /**
   * La rete cade **dopo** l'ultimo controllo. Il segno della partenza si scrive prima di aprire la connessione, quindi PampAI
   * non sa se e' partita: risulta forse speso, con un addebito da verificare e un posto del giorno occupato. E non riparte.
   */
  @Test fun reteCadutaDopoIlControlloRestaIncerta() = kit.prova {
    val p = pronta()
    foto.staccata = true
    val op = presa()
    assertEquals(Triple(AiAssistError.Failed, null, true), finita(op).esito)
    assertNotNull(db.imageEdits().receipt(p.ricevuta(op)!!.key)!!.dispatchAtMillis)
    assertEquals(1L, posti(p, op))
    foto.consumi().single().let { assertEquals(listOf(null, OrigineCosto.INCERTO, "rete"), listOf(it.costUsd, it.costSource, it.error)) }
    foto.staccata = false
    assertEquals("true", modifica(op)["duplicate"].toString())
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
    assertEquals(0, invii)
  }

  @Ignore("P-123, R40: il ponte conta nel tetto del giorno dell'app anche le modifiche fermate da noi senza spesa. Da accendere con la R40, cambiando anche il conto di RicevuteFoto.")
  @Test fun senzaReteIlPostoDellAppResta() = kit.prova {
    pronta()
    RegoleFoto { db }.cambiaPerGiorno(GALLERY, 1)
    rete(collegata = false)
    assertFalse(finita(presa()).spesa)
    rete()
    assertNull("niente e' partito: il posto dell'app c'e' ancora", modifica(AiAssistImageEdit.newOpId()).rifiuto())
  }

  // ── la zona ────────────────────────────────────────────────────────────────────────────────────────────────

  private fun rettangolo(larga: Int, alta: Int, x: IntRange, y: IntRange) =
    png(larga, alta) { px, py -> if (px in x && py in y) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }

  @Test fun mascheraIlleggibileZeroInvii() = kit.prova {
    pronta()
    val maschera = Triple(AiAssistError.FileUnsupported, AiAssistImageEdit.ReasonMask, nessunaSpesa)
    // Rotta nella richiesta: rifiutata prima di leggere la foto.
    val uri = sorgenti.offri(GALLERY) { PICCOLA.inputStream() }
    for (zona in listOf("null", "{}", """{"uri":"$uri"}""", file(uri, 0, 40, 30), file(uri, 9, 40, 30, "image/jpeg"), file("http://altrove/f", 9, 40, 30))) {
      val rifiuto = modifica(AiAssistImageEdit.newOpId(), zona = zona)
      assertEquals(zona, "file_unsupported mask", listOf("error", "reason").joinToString(" ") { (rifiuto[it] as? JsonPrimitive)?.content ?: "accettata" })
    }
    assertTrue(sorgenti.aperte.isEmpty())
    // Rotta nei byte: si legge, e ci si ferma li'. Mai «tutta la foto».
    val buona = rettangolo(40, 30, 0..9, 0..9)
    for ((nome, rotta) in listOf("testo" to ByteArray(64) { 'x'.code.toByte() }, "troncata" to buona.copyOf(60))) {
      val op = presa(maschera = rotta)
      assertEquals(nome, maschera, finita(op).esito)
      assertTrue(nome, ingressiPuliti())
    }
    val storta = presa(maschera = rettangolo(30, 30, 0..9, 0..9))
    assertEquals(AiAssistImageEdit.ReasonMaskSize, finita(storta).motivo)
    val vuota = presa(maschera = rettangolo(40, 30, 90..99, 0..9))
    assertEquals(AiAssistImageEdit.ReasonMaskEmpty, finita(vuota).motivo)
    assertEquals(0, invii)
  }

  @Test fun mascheraSoloGalleryEOrigine() = kit.prova {
    val p = pronta()
    val zona = rettangolo(40, 30, 0..9, 0..9)
    val rifiuto = modifica(AiAssistImageEdit.newOpId(), KEYBOARD, maschera = zona)
    assertEquals("file_unsupported mask", listOf("error", "reason").joinToString(" ") { (rifiuto[it] as? JsonPrimitive)?.content ?: "accettata" })
    assertTrue(sorgenti.aperte.isEmpty())
    scope(KEYBOARD)!!.let { assertEquals("""{"accepted":false,"native":false}""", (it["mask"] as Map<*, *>).minus("maxBytes").entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":$v" }) }

    // Senza origine, dalla tastiera vale come sottofondo e si chiede il sì; dalla galleria come un tocco.
    gratuito()
    p.foglio.subito = false
    val tastiera = presa(KEYBOARD, origine = null)
    assertEquals(AiAssistError.Cancelled, finita(tastiera, KEYBOARD).errore)
    assertEquals(1, p.foglio.domande.size)
    assertNotNull(finita(presa(origine = null)).risultato)
    assertEquals(1, p.foglio.domande.size)
    assertEquals(AiAssistError.Cancelled, finita(presa(origine = "background")).errore)
    assertEquals(2, p.foglio.domande.size)
    assertEquals(1, invii)
  }

  /** Un blocco di testo in un PNG: qui una posizione finta, che non deve uscire dal telefono. */
  private fun conPosizione(png: ByteArray): ByteArray {
    val dati = "tEXtPosizione\u0000SENTINELLA-POSIZIONE".toByteArray(Charsets.ISO_8859_1)
    fun numero(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    val crc = java.util.zip.CRC32().apply { update(dati) }.value.toInt()
    return png.copyOf(33) + numero(dati.size - 4) + dati + numero(crc) + png.copyOfRange(33, png.size)
  }

  @Test fun ritaglioERicomposizionePampai() = kit.prova {
    val p = pronta()
    val originale = conPosizione(png(800, 600, ::disegno))
    val rosso = 0xFFFF0000.toInt()
    servizioRimanda(rosso)
    val op = presa(immagine = originale, larga = 800, alta = 600, maschera = rettangolo(800, 600, 300..499, 200..399))
    val s = finita(op)
    assertNotNull(s.toString(), s.risultato)
    assertEquals("\"composited\"", s.ricevuta!!["mask"].toString())

    val corpo = foto.arrivate.single().second
    val spedita = inviata(corpo)
    val ritaglio = leggi(spedita)
    assertTrue("solo il ritaglio", ritaglio.width < 800)
    assertEquals("in una forma che il modello restituisce uguale", 1.25, ritaglio.width.toDouble() / ritaglio.height, 0.025)
    assertFalse("SENTINELLA-POSIZIONE" in String(spedita, Charsets.ISO_8859_1))
    assertTrue("SENTINELLA-POSIZIONE" in String(originale, Charsets.ISO_8859_1))
    assertEquals("${ModificaFotoPampai.SOLO_QUELLO}\n\n$ISTRUZIONE", testo(corpo))
    assertFalse("la selezione non lascia il telefono", "MASK" in corpo)

    // Dentro la zona la foto nuova, fuori (oltre il bordo sfumato) ogni pixel com'era.
    val copia = leggi(copia(p, op))
    val prima = leggi(originale)
    assertEquals(800 to 600, copia.width to copia.height)
    assertEquals(rosso, copia.pixels[300 * 800 + 400])
    val diversi = copia.pixels.indices.count { i -> (i % 800 !in 290..509 || i / 800 !in 190..409) && copia.pixels[i] != prima.pixels[i] }
    assertEquals(0, diversi)
    assertTrue(ingressiPuliti())

    // Tutta bianca vale come nessuna zona: la foto intera, con la sola istruzione dell'utente.
    assertNotNull(finita(presa(maschera = rettangolo(40, 30, 0..39, 0..29))).risultato)
    assertEquals(ISTRUZIONE, testo(foto.arrivate.last().second))
    assertEquals(40, leggi(inviata(foto.arrivate.last().second)).width)
    assertEquals(2, invii)
  }

  /** Il servizio restituisce una forma diversa dal ritaglio: la foto non si puo' ricomporre, ma e' stata pagata. */
  @Test fun formaDiversaPagataUnaVoltaSola() = kit.prova {
    val p = pronta()
    val op = presa(immagine = png(800, 600, ::disegno), larga = 800, alta = 600, maschera = rettangolo(800, 600, 300..499, 200..399))
    val attesa = Triple(AiAssistError.ImageNoResult, AiAssistImageEdit.ReasonMisaligned, true)
    assertEquals(attesa, finita(op).esito)
    assertEquals(1L, posti(p, op))
    assertEquals(OrigineCosto.STIMATO, foto.consumi().single().costSource)
    assertEquals("true", modifica(op)["duplicate"].toString())
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
    p.spegni()
    accendi()
    assertEquals(attesa, stato(op).esito)
    assertEquals(1, invii)
    assertEquals(1, foto.consumi().size)
    assertEquals(0, copie())
  }

  @Ignore("P-124, R40: ImageEditRequest non ha dove scrivere le proporzioni. Da accendere con la R40, insieme a P-112.")
  @Test fun proporzioniChiesteAlServizio() = kit.prova {
    pronta()
    servizioRimanda(0xFFFF0000.toInt())
    finita(presa(immagine = png(800, 600, ::disegno), larga = 800, alta = 600, maschera = rettangolo(800, 600, 300..499, 200..399)))
    assertTrue("il servizio sa in che forma rispondere", "\"aspectRatio\":\"5:4\"" in foto.arrivate.single().second)
  }

  // ── la coda e il lavoro di Android ─────────────────────────────────────────────────────────────────────────

  @Test fun codaESorgenteFerma() = kit.prova {
    val p = pronta()
    // Un'app offre una foto che non arriva mai: dopo 60 secondi si chiude il suo flusso e il posto e' libero.
    val chiuso = CountDownLatch(1)
    val fermo = object : InputStream() {
      override fun read(): Int { chiuso.await(30, TimeUnit.SECONDS); throw java.io.IOException("chiuso") }
      override fun read(b: ByteArray, off: Int, len: Int): Int = read()
      override fun close() = chiuso.countDown()
    }
    val bloccata = AiAssistImageEdit.newOpId()
    assertNull(modifica(bloccata, flusso = { fermo })["error"])
    finche("sorgente aperta") { sorgenti.aperte.size == 1 }
    assertNotNull("intanto l'altra app lavora", finita(presa(KEYBOARD), KEYBOARD).risultato)
    avanza(60_001)
    assertEquals(Triple(AiAssistError.FileUnreadable, null, nessunaSpesa), finita(bloccata).esito)
    assertEquals("il flusso si chiude davvero", 0L, chiuso.count)
    finche("ingressi via") { ingressiPuliti() }

    // Una in corso e una in coda per app, due in coda in tutto; poi si va in ordine.
    val servizio = servizioFermo()
    val prima = presa()
    servizio.partita()
    val seconda = presa(KEYBOARD)
    fase(seconda, AiAssistImageEdit.PhaseQueued, KEYBOARD)
    val terza = presa()
    fase(terza, AiAssistImageEdit.PhaseQueued)
    assertEquals(listOf("1", "2"), listOf(stato(seconda, KEYBOARD), stato(terza)).map { it.json["position"].toString() })
    for (app in listOf(GALLERY, KEYBOARD)) assertEquals(AiAssistError.Busy, modifica(AiAssistImageEdit.newOpId(), app).rifiuto())
    servizio.lascia()
    assertNotNull(finita(prima).risultato)
    assertNotNull(finita(seconda, KEYBOARD).risultato)
    assertNotNull(finita(terza).risultato)
    assertEquals(listOf(KEYBOARD, GALLERY, KEYBOARD, GALLERY), foto.consumi().sortedBy { it.id }.map { it.callerApp })
    assertEquals(4, invii)
    assertEquals(4, p.lavoro.chiesti.size)
  }

  @Test fun quotaFinitaOLavoroTardivo() = kit.prova {
    val p = pronta()
    val occupata = Triple(AiAssistError.Busy, null, nessunaSpesa)
    p.lavoro.accetta = false
    assertEquals(occupata, finita(presa()).esito)
    p.lavoro.accetta = true
    p.lavoro.parte = false
    val op = presa()
    finche("lavoro chiesto") { p.lavoro.chiesti.size == 2 }
    avanza(10_001)
    assertEquals(occupata, finita(op).esito)
    // Android lo fa partire quando nessuno lo aspetta piu'.
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
    assertEquals(0, invii)
    assertNull(posti(p, op))
    assertTrue(foto.consumi().isEmpty())
    assertTrue(ingressiPuliti())
    p.lavoro.parte = true
    assertNotNull(finita(presa()).risultato)
  }

  @Test fun stessoIdUnSoloInvio() = kit.prova {
    val p = pronta()
    val op = AiAssistImageEdit.newOpId()
    val fermo = servizioFermo()
    val risposte = coroutineScope { List(4) { async(Dispatchers.IO) { modifica(op) } }.awaitAll() }
    assertEquals("una presa, le altre doppie", 3, risposte.count { it["duplicate"].toString() == "true" })
    fermo.partita()
    // Android rilancia il lavoro mentre il primo e' in rete.
    repeat(2) { assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op)) }
    fermo.lascia()
    assertNotNull(finita(op).risultato)
    assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
    assertEquals("true", modifica(op)["duplicate"].toString())
    assertEquals(1, invii)
    assertEquals(1, foto.consumi().size)
    finche("lavoro finito") { p.esiti.isNotEmpty() }
    assertEquals(listOf(AiAssistImageEditWorkResult.Success), p.esiti.toList())

    // Annullata prima ancora di arrivare: la stessa richiesta dopo non si apre.
    val mai = AiAssistImageEdit.newOpId()
    assertEquals(AiAssistError.Cancelled, annulla(mai).errore)
    assertEquals(AiAssistError.Cancelled, modifica(mai).rifiuto())
    assertEquals(1, invii)
  }

  // ── PampAI muore ───────────────────────────────────────────────────────────────────────────────────────────

  /** Si copiano archivio e copie mentre la modifica vive, e si accende un'altra PampAI sulla copia. */
  @Test fun riavvioNeiPuntiDiSpesa() {
    val casa = File(kit.context.cacheDir, "riavvio-${UUID.randomUUID()}").also { it.mkdirs() }
    val op = AiAssistImageEdit.newOpId()
    OspiteKit(File(casa, "pampai.db"), File(casa, "risultati")).use { vivo ->
      // Senza il file -shm: durante una scrittura Windows non lo lascia leggere, e SQLite lo rifa' dal WAL.
      fun copia(nome: String) {
        listOf("", "-wal").forEach { coda -> File(casa, "pampai.db$coda").takeIf { it.exists() }?.copyTo(File(casa, "$nome.db$coda")) }
        File(casa, "risultati").takeIf { it.exists() }?.copyRecursively(File(casa, "$nome-risultati"))
      }
      vivo.prova {
        val codec = Intreccio()
        // Il servizio ha risposto e il conto si sta per scrivere.
        val p = pronta(codec, object : BudgetLedger(foto.db) {
          override suspend fun settle(attemptId: String, settlement: ObservedSettlement): BudgetAttempt {
            copia("risposta")
            return super.settle(attemptId, settlement)
          }
        })
        p.foglio.subito = null
        p.lavoro.parte = false
        foto.geminiRisponde { copia("partita"); codec.allaLettura = { copia("saldata") } }
        // Fra `editing` e il primo byte: prima e dopo la prenotazione.
        p.p.budgets.setReserveGuard { prenota -> copia("modifica"); prenota(System.currentTimeMillis()).also { copia("prenotata") } }
        presa(opId = op)
        finche("domanda") { stato(op).inAttesa }
        copia("accettata")
        p.rispondi(true)
        finche("lavoro chiesto") { p.lavoro.chiesti.size == 1 }
        copia("in-coda")
        p.lavoro.avvia(GALLERY, op)
        assertNotNull(finita(op).risultato)
        copia("finita")
        assertEquals(1, invii)
      }
    }
    data class Dopo(val errore: String?, val spesa: Boolean, val posti: Long?, val consumi: List<String?>)
    val attesi = mapOf(
      "accettata" to Dopo(AiAssistError.Interrupted, false, null, emptyList()),
      "in-coda" to Dopo(AiAssistError.Interrupted, false, null, emptyList()),
      // Mai partite: il posto torna e non c'e' nessun consumo. Il ponte dice lo stesso «forse speso», perche' guarda solo lo stato.
      "modifica" to Dopo(AiAssistError.Interrupted, true, null, emptyList()),
      "prenotata" to Dopo(AiAssistError.Interrupted, true, 0, emptyList()),
      "partita" to Dopo(AiAssistError.Interrupted, true, 1, listOf(OrigineCosto.INCERTO)),
      // Pagata di sicuro, ma PampAI morendo lo dimentica: resta un addebito da verificare.
      "risposta" to Dopo(AiAssistError.Interrupted, true, 1, listOf(OrigineCosto.INCERTO)),
      "saldata" to Dopo(AiAssistError.Interrupted, true, 1, listOf(OrigineCosto.STIMATO)),
      "finita" to Dopo(null, true, 1, listOf(OrigineCosto.STIMATO)),
    )
    attesi.forEach { (punto, atteso) ->
      OspiteKit(File(casa, "$punto.db"), File(casa, "$punto-risultati")).use { nuovo ->
        nuovo.prova {
          pronta().spegni()
          val p = pronta()
          val s = stato(op)
          val conto = foto.db.durable().attempt(RicevuteFoto.idTentativo(p.ricevuta(op)!!.key))
          assertEquals(punto, atteso, Dopo(s.errore, s.spesa, conto?.chargedRequests, foto.consumi().map { it.costSource }))
          assertEquals(punto, atteso.errore == null, s.risultato != null)
          // Un lavoro rilanciato da Android e la stessa richiesta di nuovo: niente riparte.
          assertEquals(AiAssistImageEditWorkResult.Failure, p.ponte.runWork(GALLERY, op))
          assertEquals("true", modifica(op)["duplicate"].toString())
          avanza(1_000)
          assertEquals("$punto: nessun altro invio", 0, foto.arrivate.size)
          // Anche se la ricevuta non fermasse niente: chi ha prenotato una volta non riprenota.
          if (conto != null) {
            foto.sql("UPDATE assist_image_edit_receipts SET state = 'editing', outcome = NULL, dispatchAtMillis = NULL")
            val piano = p.p.modelli.piano(GALLERY, op, p.ricevuta(op)!!.key, false)
            assertEquals(punto, AiAssistError.Failed, FotoKit.rifiutata { p.p.invio.invia(piano, FotoKit.foto()) }.code)
            assertEquals("$punto: il registro basta da solo", 0, foto.arrivate.size)
            assertEquals(punto, conto, foto.db.durable().attempt(conto.attemptId))
          }
        }
      }
    }
    casa.deleteRecursively()
  }

  @Test fun morteFraIndiceERicevuta() = kit.prova {
    val p = pronta()
    // La copia entra nell'indice, la ricevuta finale no, e PampAI muore.
    servizioRimanda(0xFF0000FF.toInt())
    foto.rompi("BEFORE UPDATE ON assist_image_edit_receipts WHEN NEW.state = 'done'")
    val op = presa(immagine = png(80, 60, ::disegno), larga = 80, alta = 60, maschera = rettangolo(80, 60, 0..39, 0..59))
    finche("copia nell'indice") { p.esiti.isNotEmpty() }
    assertEquals(AiAssistImageEdit.StateEditing, p.ricevuta(op)!!.state)
    p.spegni()
    foto.ripara()
    val nuova = accendi()
    assertEquals(AiAssistImageEdit.StateDone, nuova.ricevuta(op)!!.state)
    val s = stato(op)
    assertEquals("misura, zona, servizio e modello restano", listOf("80", "60", "\"composited\"", "\"Gemini\"", "\"$LITE\""),
      listOf((s.json["done"] as Map<*, *>)["result"].let { (it as Map<*, *>)["width"] }, ((s.json["done"] as Map<*, *>)["result"] as Map<*, *>)["height"],
        s.ricevuta!!["mask"], s.ricevuta["service"], s.ricevuta["model"]).map { it.toString() })
    assertEquals(80, leggi(copia(nuova, op)).width)
    assertEquals(1, invii)
    assertEquals(1, foto.consumi().size)
  }

  @Test fun revocaIncompletaAlRiavvio() = kit.prova {
    val p = pronta()
    val op = presa()
    val indirizzo = finita(op).risultato!!
    val tastiera = presa(KEYBOARD)
    val suo = finita(tastiera, KEYBOARD).risultato!!
    db.modelApprovals().upsert(AssistModelApprovalEntity(GALLERY, "foto/gemini", LITE, 1))
    // «Nega» sulle foto della galleria: PampAI muore appena cominciato, e al riavvio l'indice delle copie non si legge.
    val regole = RegoleFoto { db }
    regole.cominciaRevoca(GALLERY)
    p.spegni()
    foto.sql("ALTER TABLE assist_results RENAME TO nascosta")
    val monca = accendi()
    assertEquals("il no e' salvo", AiAssistConsentState.Denied, monca.host.needConsent(GALLERY, AiAssistError.NeedsImageEdit))
    assertEquals("la porta resta chiusa", listOf(GALLERY), regole.revocheDaFinire())
    // Anche con un sì nuovo e l'indice tornato leggibile: prima si finisce di ritirare.
    foto.sql("ALTER TABLE nascosta RENAME TO assist_results")
    monca.registro.sweep()
    assertEquals("l'indirizzo gia' dato", false to true, apre(monca, indirizzo) to apre(monca, suo, KEYBOARD))
    monca.host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    assertNull(stato(op).risultato)
    assertEquals(AiAssistError.NotReady, modifica(AiAssistImageEdit.newOpId()).rifiuto())
    assertNotNull("la tastiera non c'entra", stato(tastiera, KEYBOARD).risultato)

    monca.spegni()
    val nuova = accendi()
    assertFalse(apre(nuova, indirizzo))
    assertEquals(emptyList<String>(), regole.revocheDaFinire())
    assertEquals(AiAssistConsentState.Denied, nuova.host.needConsent(GALLERY, AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.Allowed, nuova.host.needConsent(GALLERY, AiAssistError.NeedsApp))
    assertEquals(listOf(KEYBOARD), nuova.indice.all().map { it.packageName })
    assertEquals(1, copie())
    // Col sì nuovo la copia di prima non torna, e una modifica nuova parte.
    consenti(nuova, GALLERY)
    assertNull(stato(op).risultato)
    assertNotNull(stato(tastiera, KEYBOARD).risultato)
    assertNotNull(finita(presa()).risultato)
    assertEquals(3, invii)
    assertEquals(3, foto.consumi().size)

    // Se il no era gia' salvo e mancava solo il ritiro, al riavvio si ritira e basta.
    regole.cominciaRevoca(KEYBOARD)
    nuova.spegni()
    SharedPreferencesAiAssistConsentStore(context).setNeedConsent(KEYBOARD, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    val ultima = accendi()
    assertEquals(emptyList<String>(), regole.revocheDaFinire())
    assertEquals(listOf(GALLERY), ultima.indice.all().map { it.packageName })
    assertEquals(1, copie())
  }

  @Test fun indiceIlleggibileNonSvuotaIFile() = kit.prova {
    val p = pronta()
    val finita = presa()
    finita(finita)
    foto.rompi("BEFORE UPDATE ON assist_image_edit_receipts WHEN NEW.state = 'done'")
    val meta = presa(KEYBOARD)
    finche("due lavori") { p.esiti.size == 2 }
    foto.ripara()
    p.spegni()
    foto.sql("ALTER TABLE assist_results RENAME TO nascosta")
    val nuova = accendi()
    assertNull(stato(finita).risultato)
    stato(meta, KEYBOARD).let { assertNull(it.risultato); assertTrue(it.spesa) }
    nuova.registro.sweep()
    assertEquals("i file restano", 2, copie())
    // L'indice torna: tutte e due le copie si riconsegnano, anche quella data per interrotta.
    foto.sql("ALTER TABLE nascosta RENAME TO assist_results")
    nuova.registro.sweep()
    assertNotNull(stato(finita).risultato)
    assertNotNull(stato(meta, KEYBOARD).toString(), stato(meta, KEYBOARD).risultato)
    assertArrayEquals(copia(nuova, finita), copia(nuova, meta, KEYBOARD))
    assertEquals(AiAssistImageEdit.StateDone, nuova.ricevuta(meta)!!.state)
    rilascia(meta, KEYBOARD)
    assertTrue(nuova.ricevuta(meta)!!.released)
    // Rilasciata vuol dire che il file non c'e' piu', nemmeno riaprendo l'indice.
    assertEquals(1, copie())
    nuova.spegni()
    val ancora = accendi()
    assertEquals(listOf(GALLERY), ancora.indice.all().map { it.packageName })
    assertEquals(1, copie())
    assertNull(stato(meta, KEYBOARD).risultato)
    assertNotNull(stato(finita).risultato)
    assertEquals(2, invii)
  }

  /** Le app scartano la loro copia mentre l'indice non si legge: quando torna leggibile non deve riconsegnarsi. */
  @Ignore("Difetto della R39 corretto nella R39.1: uno scarto con l'indice illeggibile non si scrive, e la copia torna consegnabile. Da accendere con la R39.1.")
  @Test fun scartataConIndiceIlleggibileNonTorna() = kit.prova {
    val p = pronta()
    // Le copie entrano nell'indice, le ricevute finali no, e PampAI muore.
    foto.rompi("BEFORE UPDATE ON assist_image_edit_receipts WHEN NEW.state = 'done'")
    val annullata = presa()
    finche("primo lavoro") { p.esiti.size == 1 }
    val rilasciata = presa(KEYBOARD)
    finche("secondo lavoro") { p.esiti.size == 2 }
    foto.ripara()
    p.spegni()
    foto.sql("ALTER TABLE assist_results RENAME TO nascosta")
    val nuova = accendi()
    annulla(annullata)
    rilascia(rilasciata, KEYBOARD)
    foto.sql("ALTER TABLE nascosta RENAME TO assist_results")
    nuova.registro.sweep()
    fun tornate() = listOfNotNull("annullata".takeIf { stato(annullata).risultato != null }, "rilasciata".takeIf { stato(rilasciata, KEYBOARD).risultato != null })
    assertEquals("copie scartate e riconsegnate", emptyList<String>(), tornate())
    nuova.spegni()
    accendi()
    assertEquals("anche dopo un altro riavvio", emptyList<String>(), tornate())
    assertEquals(2, invii)
  }

  // ── il catalogo, e l'app vera ──────────────────────────────────────────────────────────────────────────────

  /** C4 e N8: uno zero vecchio si rilegge, ma non a ogni domanda. */
  @Test fun rinnovoCatalogoUnaVoltaOgniTanto() = kit.prova {
    val p = pronta()
    foto.openRouter(ZERI, rinnovato = System.currentTimeMillis() - 2 * 86_400_000L)
    repeat(3) { assertEquals("not_ready", (scope()!!["code"] as JsonPrimitive).content) }
    finche("rinnovo") { p.rinnovi.isNotEmpty() }
    assertEquals(listOf(ProviderId.OPENROUTER to false), p.rinnovi.toList())
    avanza(RinnovoFoto.PAUSA - 1)
    scope()
    scheduler.runCurrent()
    assertEquals("un rinnovo inutile non si ripete subito", 1, p.rinnovi.size)
    avanza(1)
    foto.openRouter(ZERI, rinnovato = System.currentTimeMillis() + 3_600_000L)
    scope(KEYBOARD)
    finche("secondo rinnovo") { p.rinnovi.size == 2 }
    assertEquals("una data nel futuro si forza", ProviderId.OPENROUTER to true, p.rinnovi.last())
    assertEquals(0, invii)
  }

  /** Uno alla volta, anche a pausa finita o per un altro servizio, e uno solo se due domande arrivano insieme. */
  @Test fun rinnoviInsiemeUnoSolo() {
    val fatti = Collections.synchronizedList(mutableListOf<ProviderId>())
    val risposta = CompletableDeferred<Unit>()
    var ora = 0L
    var nelMezzo: (() -> Unit)? = null
    val rinnovo = RinnovoFoto(CoroutineScope(Dispatchers.Unconfined), { nelMezzo?.let { nelMezzo = null; it() }; ora }) { servizio, _ ->
      fatti += servizio
      risposta.await()
    }
    fun chiedi(servizio: ProviderId) = rinnovo.chiedi(RinnovoCatalogo(servizio, false))
    chiedi(ProviderId.GEMINI)
    ora += RinnovoFoto.PAUSA
    chiedi(ProviderId.GEMINI)
    chiedi(ProviderId.OPENROUTER)
    assertEquals("il primo non ha ancora finito", listOf(ProviderId.GEMINI), fatti.toList())
    risposta.complete(Unit)
    // La seconda domanda arriva mentre la prima sta ancora guardando l'ora.
    val insieme = thread(start = false) { chiedi(ProviderId.OPENROUTER) }
    nelMezzo = { insieme.start(); insieme.join(300) }
    chiedi(ProviderId.OPENROUTER)
    insieme.join()
    assertEquals(listOf(ProviderId.GEMINI, ProviderId.OPENROUTER), fatti.toList())
  }
}
