package dev.pampa.pampai.core.assistant.assist.foto

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWorkResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeKit
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DatabaseStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F12.pampai.27a, tappa 3 · Il lavoro di Android vero (WorkManager), e cosa vedono le altre app finche' le foto non sono pronte. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LavoroFotoTest {
  private val app: Context = ApplicationProvider.getApplicationContext()

  @After fun chiudi() { FotoGate.ospite = null }

  @Test fun lavoroAcceleratoUnicoSenzaContenuti() {
    // Se Android non lo prende il ponte deve saperlo subito, non con un'eccezione.
    assertFalse(LavoroFoto(app) { error("archivio chiuso") }.enqueue(GALLERY, "op-0"))
    WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor())
      .setWorkerFactory(object : WorkerFactory() {
        // Qui si guarda solo com'e' chiesto: nessuno parte davvero.
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
          object : ListenableWorker(appContext, workerParameters) {
            override fun startWork() = androidx.concurrent.futures.CallbackToFutureAdapter.getFuture<Result> { "mai" }
          }
      }).build())
    val lavoro = LavoroFoto(app) { "pampai.db" }
    repeat(2) { assertTrue(lavoro.enqueue(GALLERY, "op-1")) }
    assertTrue(lavoro.enqueue(KEYBOARD, "op-1"))
    assertTrue(lavoro.enqueue(GALLERY, "op-2"))
    val manager = WorkManager.getInstance(app)
    assertEquals("la stessa modifica e' un lavoro solo, due modifiche sono due", 3, manager.getWorkInfosByTag(ModificaFotoWorker.TAG).get().size)
    val uno = manager.getWorkInfosForUniqueWork(lavoro.nome(GALLERY, "op-1")).get().single()
    assertNotEquals(WorkInfo.State.CANCELLED, uno.state)
    val scritto = (manager as WorkManagerImpl).workDatabase.workSpecDao().getWorkSpec(uno.id.toString())!!
    assertTrue(scritto.expedited)
    assertEquals(OutOfQuotaPolicy.DROP_WORK_REQUEST, scritto.outOfQuotaPolicy)
    assertEquals(mapOf("app" to GALLERY, "modifica" to "op-1", "impronta" to IMPRONTA_UNO), scritto.input.keyValueMap)
    assertFalse("l'archivio non si legge", "pampai" in scritto.input.getString("impronta")!!)
    assertFalse("il nome non dice di chi e'", "gallery" in lavoro.nome(GALLERY, "op-1"))
    assertNotEquals("un archivio nuovo, un lavoro nuovo", lavoro.nome(GALLERY, "op-1"), LavoroFoto(app) { "pampai-2.db" }.nome(GALLERY, "op-1"))
  }

  private fun dati(impronta: String = IMPRONTA_UNO) = mapOf("app" to GALLERY, "modifica" to "op-1", "impronta" to impronta)

  private fun worker(dati: Map<String, String> = dati(), ospite: suspend () -> AiAssistImageEditHost?) =
    TestListenableWorkerBuilder<ModificaFotoWorker>(app).setInputData(workDataOf(*dati.toList().toTypedArray()))
      .setWorkerFactory(object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
          ModificaFotoWorker(appContext, workerParameters) { ospite()?.let { ModificaFotoWorker.Ospite(it, "pampai.db") } }
      }).build()

  @Test fun lavoroUnaVoltaMaiRiprova() = runBlocking {
    val ospite = mockk<AiAssistImageEditHost>()
    coEvery { ospite.runWork(GALLERY, "op-1") } returns AiAssistImageEditWorkResult.Success
    assertEquals(ListenableWorker.Result.success(), worker { ospite }.doWork())
    coVerify(exactly = 1) { ospite.runWork(any(), any()) }
    coEvery { ospite.runWork(GALLERY, "op-1") } returns AiAssistImageEditWorkResult.Failure
    assertEquals(ListenableWorker.Result.failure(), worker { ospite }.doWork())
    coEvery { ospite.runWork(GALLERY, "op-1") } throws IllegalStateException("FRASE-SENTINELLA")
    assertEquals(ListenableWorker.Result.failure(), worker { ospite }.doWork())
    assertEquals("dati non pronti, o foto non offerte", ListenableWorker.Result.failure(), worker { null }.doWork())
    assertEquals(ListenableWorker.Result.failure(), worker(emptyMap()) { error("mai") }.doWork())
    coEvery { ospite.runWork(GALLERY, "op-1") } throws CancellationException("Android lo ferma")
    assertTrue(runCatching { worker { ospite }.doWork() }.exceptionOrNull() is CancellationException)

    val avviso = worker { null }.getForegroundInfo()
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, avviso.foregroundServiceType)
    val testi = avviso.notification.extras.let { e -> e.keySet().mapNotNull { e.get(it)?.toString() } }.joinToString(" ")
    assertTrue(testi, "Aria sta modificando una foto" in testi)
    assertFalse("Gallery" in testi)
    assertNull("muto", avviso.notification.sound)
  }

  /** Un lavoro chiesto con l'archivio di prima («Ricomincia con un archivio nuovo»), o per un'altra modifica, non fa partire questa. */
  @Test fun lavoroDiUnAltroArchivioNonParte() = runBlocking {
    val nuovo = mockk<AiAssistImageEditHost>()
    coEvery { nuovo.runWork(any(), any()) } returns AiAssistImageEditWorkResult.Success
    for (vecchio in listOf(dati(LavoroFoto.impronta("pampai-2.db", GALLERY, "op-1")), dati(IMPRONTA_DUE), dati() - "impronta")) {
      assertEquals(ListenableWorker.Result.failure(), worker(vecchio) { nuovo }.doWork())
    }
    coVerify(exactly = 0) { nuovo.runWork(any(), any()) }
    assertEquals(ListenableWorker.Result.success(), worker { nuovo }.doWork())
  }

  private companion object {
    /** SHA-256 di `pampai.db|dev.pampa.mycloudgallery|op-1` e `…|op-2`, calcolati fuori da PampAI. */
    const val IMPRONTA_UNO = "1ce17ed9ecbeed6c110a52e5a6fdef8606ebeb7f19ffd5ebe65ce6e28440a5b1"
    const val IMPRONTA_DUE = "9f795fa71443d0f100d9bfa5a00daf196c3ec9ecff5a8d8d137a2c337552672f"
  }

  private fun porta(): FotoGate = Robolectric.buildContentProvider(FotoGate::class.java).create(ProviderInfo().apply {
    authority = "${app.packageName}.ai.assist.vera"
    name = FotoGate::class.java.name
    packageName = app.packageName
    exported = true
  }).get()

  private fun FotoGate.chiedi(metodo: String, json: String) =
    Json.parseToJsonElement(call(metodo, null, Bundle().apply { putString("json", json) })!!.getString("json")!!).jsonObject

  /** L'ospite costruito come nell'app vera: `assist_image_edit` non e' esposto prima di `DataStartup.usable` e lo e' dopo (non pronto finche' nessun modello e' scelto a mano). */
  @Test fun capacitaSoloDopoAvvioDati() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val startup = DataStartup(setOf(DatabaseStartupStep { db }), mockk(relaxed = true), Dispatchers.IO)
      val preferenze = dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore(app)
      preferenze.clearPhotoEditModel()
      val ledger = dev.pampa.pampai.core.assistant.durable.BudgetLedger(db)
      val budgets = dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator(ledger, db)
      val tetto = dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator(preferenze, budgets, { db.durable() })
      val ricevute = RicevuteFoto(dagger.Lazy { db }, startup)
      var freeOnly = true
      val aiSettings = mockk<dev.antigravity.fluidengine.ai.keys.AiSettingsStore>(relaxed = true) {
        coEvery { current() } answers {
          dev.antigravity.fluidengine.ai.keys.AiSettings(
            modelStyle = dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice(freeOnly = freeOnly),
          )
        }
      }
      val keyStore = mockk<dev.antigravity.fluidengine.ai.keys.AiKeyStore>(relaxed = true) {
        coEvery { currentStates() } returns emptyMap()
        coEvery { fingerprint(any()) } returns null
        coEvery { billing(any()) } returns dev.antigravity.fluidengine.ai.keys.AiKeyBilling.Unknown
      }
      val providerFactory = mockk<dev.antigravity.fluidengine.ai.provider.ProviderFactory>(relaxed = true) {
        coEvery { build(any(), any()) } returns null
      }
      val modelli = ModelliFoto(preferenze, aiSettings, keyStore, providerFactory, budgets, tetto, ricevute, dagger.Lazy { db })
      val invio = InvioFoto(modelli, budgets)
      val presentatore = object : PresentatoreFoto {
        override fun raggiungibile(): Boolean = true
        override fun mostra(domanda: DomandaFoto): Boolean = false
        override fun ritira(domanda: DomandaFoto) = Unit
      }
      val verifier = mockk<dev.antigravity.fluidengine.ai.keys.AiKeyVerifier>(relaxed = true)
      val chats = AssistChatStore({ db })
      val hosting = PampaiAssistHosting(
        app, dagger.Lazy { error("esecutore") }, AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}),
        AssistReadiness(startup.state, MutableStateFlow(true)), PampaiVariant.Release, dagger.Lazy { error("memoria") }, startup,
        dagger.Lazy { chats }, dagger.Lazy { PampaiAssistFileStorage(app, chats) }, dagger.Lazy { PdfBoxAssistPdfPages(app) },
        dagger.Lazy { mockk(relaxed = true) }, dagger.Lazy { mockk(relaxed = true) }, dagger.Lazy { PampaiAssistAudioTemps(app) },
        dagger.Lazy { PampaiAssistDictationReceipts({ db }) }, dagger.Lazy { error("importazione") }, dagger.Lazy { db },
        dagger.Lazy { providerFactory }, dagger.Lazy { aiSettings }, dagger.Lazy { keyStore },
        photoReceipts = dagger.Lazy { ricevute },
        photoModels = dagger.Lazy { modelli },
        photoSender = dagger.Lazy { invio },
        photoPresenter = dagger.Lazy { presentatore },
        keyVerifier = dagger.Lazy { verifier },
      )
      // Prima di DataStartup.usable: grafo provvisorio, nessuna capacita' foto esposta.
      withContext(Dispatchers.IO) {
        FotoGate.ospite = hosting.host
        FotoGate.chiama = GALLERY
        assertNull("prima dell'avvio dati le foto non nascono", hosting.photos)
        val porta = porta()
        val negoziatoPrima = porta.chiedi("negotiate", """{"versions":[3,4,5],"capabilities":["assist","assist_history","assist_image_edit"]}""")
        assertFalse(negoziatoPrima.toString(), "assist_image_edit" in negoziatoPrima.toString())
        assertNull(porta.chiedi("assist_scope", """{"protocol":5}""")["imageEdit"])
        assertTrue("metodo sconosciuto" in porta.chiedi("image_edit", """{"protocol":5,"opId":"op"}""").toString())
      }

      // Dopo DataStartup.usable: grafo definitivo, assist_image_edit esposto ma non pronto senza scelta manuale.
      assertTrue(startup.ensureStarted().usable)
      withContext(Dispatchers.IO) {
        FotoGate.ospite = hosting.host
        FotoGate.chiama = GALLERY
        assertNotNull("il resto c'e'", hosting.transcription)
        assertNotNull("dopo l'avvio dati le foto sono montate", hosting.photos)
        val porta = porta()
        val negoziatoDopo = porta.chiedi("negotiate", """{"versions":[3,4,5],"capabilities":["assist","assist_history","assist_image_edit"]}""")
        assertEquals("5", negoziatoDopo["protocol"].toString())
        assertTrue(negoziatoDopo.toString(), "assist_image_edit" in negoziatoDopo.toString())
        val scopeFreeOnly = porta.chiedi("assist_scope", """{"protocol":5}""")["imageEdit"]?.jsonObject
        assertNotNull("lo scope foto compare dopo l'avvio dati", scopeFreeOnly)
        assertEquals("false", scopeFreeOnly!!["ready"].toString())
        assertEquals(
          "con Solo modelli gratuiti di default il rifiuto deve essere image_free_only",
          kotlinx.serialization.json.JsonPrimitive(dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError.ImageFreeOnly),
          scopeFreeOnly["code"],
        )
        assertNotNull("lo scope non pronto include il motivo leggibile", scopeFreeOnly["reason"])

        freeOnly = false
        val scope = porta.chiedi("assist_scope", """{"protocol":5}""")["imageEdit"]?.jsonObject
        assertNotNull("lo scope foto resta presente anche senza Solo modelli gratuiti", scope)
        assertEquals("false", scope!!["ready"].toString())
        assertEquals(
          "senza modello scelto a mano il rifiuto deve essere image_no_model",
          kotlinx.serialization.json.JsonPrimitive(dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError.ImageNoModel),
          scope["code"],
        )
        assertNotNull("lo scope non pronto include il motivo leggibile", scope["reason"])
      }
    } finally { db.close() }
  }

  /** Se le ricevute non si leggono le foto non si offrono, e il resto dell'ospite c'e' lo stesso. */
  @Test fun fotoGuasteNonFermanoLOspite() {
    val kit = TranscribeKit(app)
    try {
      var chiesta = 0
      fun hosting(foto: () -> FotoParts?) = PampaiAssistHosting(app, dagger.Lazy { error("esecutore") }, mockk(relaxed = true),
        AssistReadiness(MutableStateFlow(DataStartupState.Ready), MutableStateFlow(true)), PampaiVariant.Release, dagger.Lazy { error("memoria") },
        { true }, texts = { AiAssistTextChats(AssistChatStore({ kit.db })) }, transcriptionFactory = { kit.parts }, photosFactory = foto)
      val guasta = hosting { chiesta++; error("ricevute illeggibili") }
      assertTrue(guasta.host.parts.contains(kit.tx))
      assertNull(guasta.photos)
      assertEquals(1, chiesta)
      // Senza il registro dei risultati non c'e' dove consegnare: non si prova nemmeno.
      val senza = PampaiAssistHosting(app, dagger.Lazy { error("esecutore") }, mockk(relaxed = true),
        AssistReadiness(MutableStateFlow(DataStartupState.Ready), MutableStateFlow(true)), PampaiVariant.Release, dagger.Lazy { error("memoria") },
        { true }, texts = { AiAssistTextChats(AssistChatStore({ kit.db })) }, transcriptionFactory = { null }, photosFactory = { chiesta++; null })
      assertTrue(senza.host.parts.none { it is AiAssistTranscriptionHost })
      assertEquals(1, chiesta)
    } finally { kit.close() }
    // Le ricevute illeggibili fermano davvero la nascita del pezzo.
    OspiteKit().use { banco ->
      banco.prova {
        foto.gemini()
        val p = accendi(conti = { it.occupata = true })
        assertNull(p.hosting.photos)
        assertNotNull(p.hosting.transcription)
        assertNull(scope())
      }
    }
  }
}
