package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.AttemptReservation
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.ObservedSettlement
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import java.util.concurrent.CyclicBarrier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GALLERIA = "app.galleria.finta"
private const val TASTIERA = "app.tastiera.finta"

/** F12.pampai.27a · Le ricevute della modifica delle foto, le regole per app e la riconciliazione all'avvio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RicevuteFotoTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val ledger = BudgetLedger(db)
  private val ricevute = RicevuteFoto({ db })
  private val regole = RegoleFoto { db }

  @After fun chiudi() = db.close()

  private suspend fun inPari() = ricevute.riconcilia(ledger) { false }
  private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

  private fun presa(op: String, app: String = GALLERIA, at: Long = 1_000) =
    AiAssistImageEditReceipt("impronta-$app-$op", app, op, at, AiAssistImageEdit.StateAccepted)
  private fun AiAssistImageEditReceipt.chiesta() = copy(state = AiAssistImageEdit.StateScheduled)
  private fun AiAssistImageEditReceipt.inModifica() =
    copy(state = AiAssistImageEdit.StateEditing, spent = true, service = "Gemini", model = "modello-foto-finto", cost = "paid")
  private fun AiAssistImageEditReceipt.finita() = inModifica().copy(
    state = AiAssistImageEdit.StateDone, resultId = "risultato-finto", expiresAtMillis = 9_000, mask = "composited",
    recompressed = true, mime = "image/jpeg", width = 640, height = 480)
  private fun AiAssistImageEditReceipt.fallita(codice: String = AiAssistError.Cancelled) =
    copy(state = AiAssistImageEdit.StateFailed, outcome = codice)
  private fun finoA(r: AiAssistImageEditReceipt, stato: String) {
    ricevute.put(r)
    if (stato == AiAssistImageEdit.StateAccepted) return
    ricevute.put(r.chiesta())
    if (stato == AiAssistImageEdit.StateScheduled) return
    ricevute.put(r.inModifica())
  }
  private fun lancia(r: AiAssistImageEditReceipt) {
    val prima = ricevute.get(r.key)
    assertThrows(Exception::class.java) { ricevute.put(r) }
    assertEquals("la ricevuta non cambia", prima, ricevute.get(r.key))
  }

  private suspend fun prenota(r: AiAssistImageEditReceipt, esecuzione: String = "processo-morto/foto/1") = assertTrue(
    ledger.reserve(AttemptReservation(RicevuteFoto.idTentativo(r.key), esecuzione, null, "interactive", "GEMINI", "modello-foto-finto",
      "image_edit", "foto/gemini/modello-foto-finto", false, null, null, allowUncappedForeground = true), 2_000).admitted)

  @Test fun ricevutaCompletaETermine() = runBlocking {
    inPari()
    val r = presa("op-1").copy(sourceKey = "impronta-origine-finta")
    finoA(r, AiAssistImageEdit.StateEditing)
    assertEquals(1, io { db.imageEdits().markDispatch(r.key, 0, 2_500) })
    ricevute.put(r.finita())
    assertEquals(r.finita(), ricevute.get(r.key))
    assertEquals(listOf(r.finita()), ricevute.all())
    ricevute.put(r.finita().copy(released = true))
    assertEquals(r.finita().copy(released = true), ricevute.get(r.key))
    assertEquals(2_500L, io { db.imageEdits().receipt(r.key) }?.dispatchAtMillis)

    // Il termine: se ne vanno solo le concluse col conto chiuso.
    val viva = presa("op-2")
    finoA(viva, AiAssistImageEdit.StateEditing)
    val conto = presa("op-3")
    finoA(conto, AiAssistImageEdit.StateEditing)
    prenota(conto)
    ricevute.put(conto.fallita(AiAssistError.Interrupted))
    ricevute.removeBefore(1_000)
    assertEquals(3, ricevute.all().size)
    ricevute.removeBefore(1_001)
    assertEquals(setOf(viva.key, conto.key), ricevute.all().map { it.key }.toSet())
    inPari()
    ricevute.removeBefore(1_001)
    assertEquals(listOf(viva.key), ricevute.all().map { it.key })
  }

  @Test fun accettazioneDopoAnnullamentoLancia() = runBlocking {
    inPari()
    val r = presa("op-1")
    val annullata = r.copy(accepted = false).fallita()
    ricevute.put(annullata)
    lancia(r)
    lancia(r.chiesta())
    lancia(r.inModifica())
    assertEquals(annullata, ricevute.get(r.key))

    // Annullamento e accettazione insieme: chiunque arrivi prima, la modifica non va avanti.
    repeat(20) { giro ->
      val c = presa("corsa-$giro", TASTIERA)
      val via = CyclicBarrier(2)
      listOf<() -> Unit>({ runCatching { ricevute.put(c) } }, { ricevute.put(c.copy(accepted = false).fallita()) })
        .map { passo -> async(Dispatchers.IO) { via.await(); passo() } }.awaitAll()
      assertEquals(AiAssistImageEdit.StateFailed, ricevute.get(c.key)?.state)
      lancia(c.chiesta())
    }
  }

  @Test fun invioDopoChiusuraORevocaLancia() = runBlocking {
    inPari()
    // Il passo prima ci vuole, e un passo non si ripete: un lavoratore rilanciato si ferma qui.
    val r = presa("op-1")
    lancia(r.chiesta())
    lancia(r.inModifica())
    ricevute.put(r)
    lancia(r)
    lancia(r.inModifica())
    // Una riga e' di un'app sola, e ha sempre una chiave.
    lancia(r.copy(packageName = TASTIERA).fallita())
    listOf(r.copy(key = ""), r.copy(key = "altra", packageName = ""), r.copy(key = "altra", opId = " "), presa("mai-accettata").copy(accepted = false))
      .forEach { storta -> assertThrows(Exception::class.java) { ricevute.put(storta) } }
    assertEquals(listOf(r.key), ricevute.all().map { it.key })
    ricevute.put(r.chiesta())
    ricevute.put(r.inModifica())
    lancia(r.chiesta())
    lancia(r.inModifica())
    ricevute.put(r.fallita())
    listOf(r, r.chiesta(), r.inModifica()).forEach(::lancia)

    // La revoca chiude la porta a ogni passo, anche a quello del trasporto.
    val passi = listOf(AiAssistImageEdit.StateAccepted, AiAssistImageEdit.StateScheduled, AiAssistImageEdit.StateEditing)
      .associateWith { presa("revoca-$it") }
    passi.forEach { (stato, ricevuta) -> finoA(ricevuta, stato) }
    finoA(presa("op-tastiera", TASTIERA), AiAssistImageEdit.StateEditing)
    io {
      regole.cambiaPerGiorno(GALLERIA, 12)
      listOf("openrouter", "foto/gemini").forEach { servizio ->
        listOf(GALLERIA, TASTIERA).forEach { db.modelApprovals().upsert(AssistModelApprovalEntity(it, servizio, "modello", 1)) }
      }
    }
    val revisione = io { regole.cominciaRevoca(GALLERIA) }
    assertEquals(1L, revisione)
    assertEquals(listOf("$GALLERIA openrouter", "$TASTIERA foto/gemini", "$TASTIERA openrouter"),
      io { db.modelApprovals().all() }.map { "${it.packageName} ${it.service}" }.sorted())
    lancia(presa("nuova"))
    lancia(passi.getValue(AiAssistImageEdit.StateAccepted).chiesta())
    lancia(passi.getValue(AiAssistImageEdit.StateScheduled).inModifica())
    io {
      listOf(0L, 1L).forEach { assertEquals(0, db.imageEdits().markDispatch(passi.getValue(AiAssistImageEdit.StateEditing).key, it, 5)) }
      assertEquals(1, db.imageEdits().markDispatch(presa("op-tastiera", TASTIERA).key, 0, 5))
      assertEquals(0, db.imageEdits().markDispatch(presa("op-tastiera", TASTIERA).key, 0, 6))
    }

    // Finisce solo quando l'app non ha piu' modifiche vive, e solo l'ultima revoca la chiude.
    assertEquals(listOf(GALLERIA), io { regole.revocheDaFinire() })
    assertFalse(io { regole.finisciRevoca(GALLERIA, revisione) })
    passi.values.forEach { ricevute.put(it.fallita(AiAssistError.ConsentRequired)) }
    val dopo = io { regole.cominciaRevoca(GALLERIA) }
    assertFalse(io { regole.finisciRevoca(GALLERIA, revisione) })
    assertTrue(io { regole.finisciRevoca(GALLERIA, dopo) })
    assertEquals(RegoleFoto.Regola(12, dopo, false), io { regole.regola(GALLERIA) })
    assertEquals(RegoleFoto.Regola(), io { regole.regola(TASTIERA) })
    ricevute.put(presa("di-nuovo"))
    ricevute.put(presa("di-nuovo").chiesta())
    ricevute.put(presa("di-nuovo").inModifica())
    assertEquals("un sì di prima della revoca non fa partire", 0, io { db.imageEdits().markDispatch(presa("di-nuovo").key, 0, 7) })
  }

  @Test fun esitoTardivoNonSovrascrive() = runBlocking {
    inPari()
    // Annullata mentre il servizio lavorava: il risultato tardivo si ignora, la spesa e la partenza restano.
    val a = presa("op-1")
    finoA(a, AiAssistImageEdit.StateEditing)
    io { db.imageEdits().markDispatch(a.key, 0, 2_500) }
    ricevute.put(a.fallita().copy(spent = false))
    val chiusa = ricevute.get(a.key)
    assertEquals(listOf(AiAssistImageEdit.StateFailed, AiAssistError.Cancelled, true, "Gemini"),
      chiusa?.let { listOf(it.state, it.outcome, it.spent, it.service) })
    listOf(a.finita(), a.fallita(AiAssistError.Timeout), a.copy(released = true), a.finita().copy(released = true)).forEach(ricevute::put)
    assertEquals(chiusa, ricevute.get(a.key))
    assertEquals(2_500L, io { db.imageEdits().receipt(a.key) }?.dispatchAtMillis)

    // Finita: un errore tardivo non la tocca.
    val b = presa("op-2")
    finoA(b, AiAssistImageEdit.StateEditing)
    ricevute.put(b.finita())
    ricevute.put(b.fallita())
    ricevute.put(b.finita().copy(resultId = "altro-risultato"))
    assertEquals(b.finita(), ricevute.get(b.key))

    // Esiti senza un inizio, o troppo presto: niente righe e niente avanzamenti.
    ricevute.put(presa("mai-vista").finita())
    ricevute.put(presa("mai-vista").fallita())
    assertNull(ricevute.get(presa("mai-vista").key))
    val c = presa("op-3")
    ricevute.put(c)
    ricevute.put(c.finita())
    assertEquals(c, ricevute.get(c.key))

    // Finita mentre l'app si revoca: chiusa, pagata, non piu' consegnabile.
    val d = presa("op-4")
    finoA(d, AiAssistImageEdit.StateEditing)
    io { regole.cominciaRevoca(GALLERIA) }
    ricevute.put(d.finita())
    assertEquals(d.finita().copy(released = true), ricevute.get(d.key))

    // Un errore vero di scrittura non si tace mai, neanche per un esito.
    db.close()
    assertThrows(Exception::class.java) { ricevute.put(c.fallita()) }
    Unit
  }

  @Test fun letturaPersaChiudeLeAmmissioni() = runBlocking {
    var guasto = false
    val deposito = RicevuteFoto({ check(!guasto) { "disco finto" }; db })
    assertThrows(IllegalStateException::class.java) { deposito.put(presa("prima-dell-avvio")) }
    deposito.riconcilia(ledger) { false }
    val r = presa("op-1")
    deposito.put(r)
    deposito.put(r.chiesta())
    guasto = true
    assertThrows(IllegalStateException::class.java) { deposito.all() }
    guasto = false
    assertFalse(deposito.inPari)
    assertThrows(IllegalStateException::class.java) { deposito.put(r.inModifica()) }
    assertThrows(IllegalStateException::class.java) { deposito.put(presa("op-2")) }
    deposito.put(r.fallita())
    assertEquals("un esito si chiude lo stesso", AiAssistImageEdit.StateFailed, deposito.get(r.key)?.state)
    deposito.riconcilia(ledger) { false }
    deposito.put(presa("op-2"))
    Unit
  }

  @Test fun avvioGuastoFermaSoloLeFoto() = runBlocking {
    var guasto = true
    val deposito = RicevuteFoto({ check(!guasto) { "disco finto" }; db })
    val passo = RiconciliazioneFoto({ deposito }, { RuntimeBudgetCoordinator(ledger, db) })
    passo.run()
    assertFalse(deposito.inPari)
    guasto = false
    passo.run()
    assertTrue(deposito.inPari)
    // Se si rifa' e non riesce, si richiude.
    guasto = true
    passo.run()
    assertFalse(deposito.inPari)
    guasto = false

    // Le ricevute si devono poter leggere tutte: e' quello che fara' il ponte per i limiti.
    sql("ALTER TABLE assist_image_edit_receipts RENAME TO nascosta")
    passo.run()
    assertFalse(deposito.inPari)
    sql("ALTER TABLE nascosta RENAME TO assist_image_edit_receipts")
    passo.run()
    assertTrue(deposito.inPari)

    // Coi dati di PampAI non ancora pronti non si tocca Room e non si ammette niente.
    var pronti = false
    val chiuso = RicevuteFoto({ db }, { pronti })
    chiuso.riconcilia(ledger) { false }
    assertFalse(chiuso.inPari)
    assertThrows(IllegalStateException::class.java) { chiuso.all() }
    assertFalse(chiuso.tornaInPari { throw AssertionError("troppo presto per toccare Room") })
    pronti = true
    assertTrue(chiuso.tornaInPari { chiuso.riconcilia(ledger) { false } })
  }

  private suspend fun sql(comando: String) = io { db.openHelper.writableDatabase.execSQL(comando) }

  /** Il saldo e il consumo di un processo morto si scrivono insieme, o il consumo sarebbe perso per sempre. */
  @Test fun avvioTuttoONiente() = runBlocking {
    inPari()
    val r = presa("op-1")
    finoA(r, AiAssistImageEdit.StateEditing)
    prenota(r)
    io { db.imageEdits().markDispatch(r.key, 0, 2_500) }
    sql("CREATE TRIGGER guasto BEFORE INSERT ON usage_events BEGIN SELECT RAISE(ABORT, 'guasto finto'); END")
    assertTrue(runCatching { inPari() }.isFailure)
    assertNull(ledger.attempt(RicevuteFoto.idTentativo(r.key))!!.settlementKey)
    sql("DROP TRIGGER guasto")
    inPari()
    assertEquals(1, db.usageEvents().observeSince(0).first().size)
  }

  /** N5: la ricevuta sa gia' che il modello era gratuito. */
  @Test fun gratuitaInterrottaCostaZero() = runBlocking {
    inPari()
    for (costo in listOf(AiAssistImageEdit.CostFree, AiAssistImageEdit.CostUnknown)) {
      val r = presa(costo)
      ricevute.put(r)
      ricevute.put(r.chiesta())
      ricevute.put(r.inModifica().copy(cost = costo))
      prenota(r, "processo-morto/foto/$costo")
      io { db.imageEdits().markDispatch(r.key, 0, 2_500) }
      inPari()
    }
    assertEquals(setOf(0.0 to OrigineCosto.GRATUITO, null to OrigineCosto.INCERTO),
      db.usageEvents().observeSince(0).first().map { it.costUsd to it.costSource }.toSet())
  }

  @Test fun avvioChiudeIContiUnaVolta() = runBlocking {
    inPari()
    suspend fun modifica(op: String, partita: Boolean, esecuzione: String = "processo-morto/foto/$op") = presa(op).also {
      finoA(it, AiAssistImageEdit.StateEditing)
      prenota(it, esecuzione)
      if (partita) io { db.imageEdits().markDispatch(it.key, 0, 2_500) }
    }
    val mai = modifica("mai-partita", false)
    val forse = modifica("forse-partita", true)
    val saldata = modifica("saldata", true)
    val viva = modifica("viva", true, "processo-vivo/foto/1")
    ledger.settle(RicevuteFoto.idTentativo(saldata.key), ObservedSettlement(RicevuteFoto.idTentativo(saldata.key), "RESPONSE_RECEIVED", 10, null))
    val orfana = presa("orfana").also { prenota(it) }
    suspend fun conto(r: AiAssistImageEditReceipt) = ledger.attempt(RicevuteFoto.idTentativo(r.key))!!
    val saldataPrima = conto(saldata)
    val vivaPrima = conto(viva)

    repeat(3) {
      ricevute.riconcilia(ledger) { it.startsWith("processo-vivo/") }
      assertEquals(listOf("NOT_DISPATCHED", 0L), conto(mai).let { listOf(it.state, it.chargedRequests) })
      listOf(forse, orfana).forEach { r -> conto(r).let { assertTrue(it.settlementKey!!.contains("MAY_HAVE_DISPATCHED")); assertEquals(1L, it.chargedRequests) } }
      assertEquals(saldataPrima, conto(saldata))
      assertEquals(vivaPrima, conto(viva))
      val consumi = db.usageEvents().observeSince(0).first()
      assertEquals(listOf(GALLERIA, null), consumi.sortedByDescending { it.atMillis }.map { it.callerApp })
      consumi.forEach {
        assertEquals(listOf("gemini", "modello-foto-finto", "IMAGE_EDIT", OrigineCosto.INCERTO, null, null),
          listOf(it.provider, it.model, it.kind, it.costSource, it.costUsd, it.conversationId))
      }
      assertEquals(2_500L, consumi.maxOf { it.atMillis })
    }
    // Il ponte, quando nasce, trova le stesse ricevute: nessun lavoro ricreato.
    assertEquals(4, ricevute.all().count { it.state == AiAssistImageEdit.StateEditing })
  }
}
