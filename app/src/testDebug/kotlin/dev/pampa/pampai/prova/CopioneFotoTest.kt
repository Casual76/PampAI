package dev.pampa.pampai.prova

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditReceipt
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditRequest
import dev.antigravity.fluidengine.ai.provider.ImageEditResult
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptKind
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptLifecycle
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptOutcome
import dev.antigravity.fluidengine.ai.provider.ProviderDispatch
import dev.antigravity.fluidengine.ai.provider.ProviderDispatchCertainty
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderObserverFailure
import dev.antigravity.fluidengine.ai.provider.ProviderSettlement
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.assist.foto.FotoDaInviare
import dev.pampa.pampai.core.assistant.assist.foto.InvioFoto
import dev.pampa.pampai.core.assistant.assist.foto.ModelliFoto
import dev.pampa.pampai.core.assistant.assist.foto.PianoFoto
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.debug.ProviderDecorator
import dev.pampa.pampai.core.assistant.debug.chained
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.debug.FaultCommand
import dev.pampa.pampai.debug.FaultInjector
import dev.pampa.pampai.debug.FaultyProvider
import io.mockk.Called
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.27a · Tappa 6: variante di prova (`CopioneAi` / `ScriptedProvider`) e iniettore di guasti
 * (`FaultInjector` / `FaultyProvider`) per `ImageEditProvider`, senza mai toccare la rete e attraversando il ciclo
 * di vita reale di `ModelliFoto` + `InvioFoto` + `RuntimeBudgetCoordinator.photo(...)` + `PampaiDatabase`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CopioneFotoTest {

  private interface PhotoCapableProvider : ChatProvider, ImageEditProvider

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var dir: File
  private lateinit var db: PampaiDatabase
  private lateinit var keys: AiKeyStore
  private lateinit var aiSettings: AiSettingsStore
  private lateinit var catalogs: ModelCatalogStore
  private lateinit var preferenze: PampaiSettingsStore
  private lateinit var state: CopioneState

  @Before fun prepara() {
    dir = Files.createTempDirectory("copione-foto").toFile()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    aiSettings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    catalogs = ModelCatalogStore(File(dir, "models"))
    preferenze = PampaiSettingsStore(context)
    runBlocking {
      preferenze.clearPhotoEditModel()
      preferenze.setSpendCapDailyRequests(null)
    }
    state = CopioneState(context.getSharedPreferences("copione-foto-${dir.name}", Context.MODE_PRIVATE))
  }

  @After fun chiudi() {
    runBlocking {
      preferenze.clearPhotoEditModel()
      preferenze.setSpendCapDailyRequests(null)
    }
    db.close()
    scope.cancel()
    dir.deleteRecursively()
  }

  @Test fun copioneFotoSenzaReteConBudget() = runBlocking {
    // 1. Decorazione: ImageEditProvider esposto solo quando `real is ImageEditProvider`, e a copione spento torna `=== real`.
    val geminiReal = mockk<PhotoCapableProvider>().also { every { it.id } returns ProviderId.GEMINI }
    val routerReal = mockk<PhotoCapableProvider>().also { every { it.id } returns ProviderId.OPENROUTER }
    val groqReal = mockk<ChatProvider>().also { every { it.id } returns ProviderId.GROQ }
    val mistralReal = mockk<ChatProvider>().also { every { it.id } returns ProviderId.MISTRAL }

    val copioneAi = CopioneAi(state) { catalogs.load(it) }
    state.copione = null
    assertSame("copione spento su Gemini torna il client reale identico", geminiReal, copioneAi.decorate(geminiReal))
    assertSame("copione spento su OpenRouter torna il client reale identico", routerReal, copioneAi.decorate(routerReal))
    assertSame("copione spento su Groq torna il client reale identico", groqReal, copioneAi.decorate(groqReal))

    state.copione = Copione.TESTO
    val scriptedGemini = copioneAi.decorate(geminiReal)
    val scriptedRouter = copioneAi.decorate(routerReal)
    val scriptedGroq = copioneAi.decorate(groqReal)
    val scriptedMistral = copioneAi.decorate(mistralReal)
    assertTrue("Gemini con copione acceso deve esporre ImageEditProvider", scriptedGemini is ImageEditProvider)
    assertTrue("OpenRouter con copione acceso deve esporre ImageEditProvider", scriptedRouter is ImageEditProvider)
    assertFalse("Groq non modifica foto e non deve esporre ImageEditProvider", scriptedGroq is ImageEditProvider)
    assertFalse("Mistral non modifica foto e non deve esporre ImageEditProvider", scriptedMistral is ImageEditProvider)

    // Catalogo offline in listModels() quando manca savedCatalogue(): Gemini e OpenRouter espongono modelli foto coerenti.
    val catGemini = scriptedGemini.listModels()
    assertTrue("Gemini offline deve esporre $GEMINI_MODEL", catGemini.image.any { it.id == GEMINI_MODEL && it.kind == ModelKind.IMAGE })
    val catRouter = scriptedRouter.listModels()
    val freeRouter = catRouter.image.firstOrNull { AiFreeOnly.isFreeImage(it.id, catRouter) }
    val unknownRouter = catRouter.image.firstOrNull { !AiFreeOnly.isFreeImage(it.id, catRouter) && ModelliFoto.prezzoIndicativo(ProviderId.OPENROUTER, it.id) == null }
    assertNotNull("OpenRouter offline deve esporre un modello foto gratuito verificato", freeRouter)
    assertNotNull("OpenRouter offline deve esporre un modello foto a prezzo ignoto", unknownRouter)
    assertTrue("Groq non espone modelli foto offline", scriptedGroq.listModels().image.isEmpty())
    assertTrue("Mistral non espone modelli foto offline", scriptedMistral.listModels().image.isEmpty())

    // Se savedCatalogue() esiste, listModels() lo conserva intatto.
    val customSaved = ModelCatalogue(emptyList(), emptyList(), listOf(ModelInfo("custom/salvato", "Salvato", ModelKind.IMAGE)))
    val withSaved = CopioneAi(state) { customSaved }.decorate(geminiReal)
    assertSame("listModels conserva savedCatalogue() se presente", customSaved, withSaved.listModels())

    // Verifica diretta del ciclo di vita pubblico (multi-osservatore, onDispatch, afterAttempt) + parser JPEG/WebP/tronco.
    verificaCicloVitaEFormati(copioneAi, geminiReal, routerReal)

    // 2. Percorso reale: ProviderFactory + ModelliFoto + InvioFoto + RuntimeBudgetCoordinator.photo(...) + PampaiDatabase.
    val http = mockk<AiHttp>() // strict: qualsiasi chiamata di rete fallisce subito
    val faultInjector = FaultInjector {}
    var pauseHook: (suspend (Long) -> Unit)? = null
    val copioneAiControllabile = CopioneAi(
      state = state,
      pause = { ms -> pauseHook?.invoke(ms) ?: kotlinx.coroutines.delay(ms) },
      catalogue = { catalogs.load(it) },
    )
    val factory = ProviderFactory(
      http, keys, aiSettings, "https://example.invalid", "PampAI prove", catalogs,
      decorate = setOf<ProviderDecorator>(faultInjector, copioneAiControllabile).chained(),
    )

    val startup = DataStartup(
      steps = setOf(object : DataStartupStep {
        override val key = "db-test"
        override val order = 0
        override val once = false
        override suspend fun run() { db.openHelper.writableDatabase }
      }),
      marks = object : DataStartupMarks {
        override fun isDone(key: String) = false
        override fun markDone(key: String) = Unit
      },
      context = context,
    )
    assertTrue(startup.ensureStarted().usable)

    val ledger = BudgetLedger(db)
    val budgets = RuntimeBudgetCoordinator(ledger, db)
    val tetto = SpendCapCoordinator(context, preferenze, budgets, dagger.Lazy { db })
    val ricevute = RicevuteFoto(dagger.Lazy { db }, startup)
    val modelli = ModelliFoto(preferenze, aiSettings, keys, factory, budgets, tetto, ricevute, dagger.Lazy { db })
    val invio = InvioFoto(modelli, budgets)

    // Chiavi finte non realistiche + cataloghi offline ottenuti tramite listModels() del copione (0 chiamate di rete!).
    keys.set(ProviderId.GEMINI, "chiave-di-prova-gemini-copione")
    keys.markVerified(ProviderId.GEMINI, 1L)
    keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, requireNotNull(keys.fingerprint(ProviderId.GEMINI)))
    catalogs.save(ProviderId.GEMINI, factory.forVerification(ProviderId.GEMINI)!!.listModels())
    aiSettings.markModelsRefreshed(ProviderId.GEMINI, System.currentTimeMillis())

    keys.set(ProviderId.OPENROUTER, "chiave-di-prova-openrouter-copione")
    keys.markVerified(ProviderId.OPENROUTER, 1L)
    catalogs.save(ProviderId.OPENROUTER, factory.forVerification(ProviderId.OPENROUTER)!!.listModels())
    aiSettings.markModelsRefreshed(ProviderId.OPENROUTER, System.currentTimeMillis())

    aiSettings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    preferenze.setPhotoEditModel(ProviderId.GEMINI, GEMINI_MODEL)

    var nextOp = 0
    suspend fun preparaPiano(op: String): PianoFoto {
      val piano = modelli.piano(GALLERY, op, "copione-key-$op", conSelezione = false)
      val receipt = AiAssistImageEditReceipt(piano.chiave, GALLERY, op, System.currentTimeMillis() + 61_000L * nextOp++, AiAssistImageEdit.StateAccepted)
      withContext(Dispatchers.IO) {
        ricevute.put(receipt)
        ricevute.put(receipt.copy(state = AiAssistImageEdit.StateScheduled))
        ricevute.put(receipt.copy(state = AiAssistImageEdit.StateEditing, spent = true))
      }
      return piano
    }

    fun fotoInput() = FotoDaInviare(SAMPLE_PNG, "image/png", "rendi il cielo piu' blu", conSelezione = false)

    // 2a. Copione TESTO su Gemini: 0 rete, PNG valido decodificabile, dispatchAtMillis, aria_attempts saldato, 1 riga IMAGE_EDIT.
    state.copione = Copione.TESTO
    val pianoTesto = preparaPiano("op-testo")
    val esitoTesto = invio.invia(pianoTesto, fotoInput())
    assertEquals("image/png", esitoTesto.mime)
    val decoded = AiAssistBitmapImageCodec.decode(esitoTesto.bytes, 1_000_000L)
    assertTrue("PNG decodificabile valido", decoded.width > 0 && decoded.height > 0)
    val bmp = BitmapFactory.decodeByteArray(esitoTesto.bytes, 0, esitoTesto.bytes.size)
    assertNotNull("BitmapFactory decodifica il PNG del copione", bmp)
    bmp!!.recycle()
    val rawText = String(esitoTesto.bytes, Charsets.ISO_8859_1)
    assertFalse("zero EXIF nei byte sintetici", "Exif" in rawText)
    assertFalse("zero XMP nei byte sintetici", "xmpmeta" in rawText || "ns.adobe.com/xap" in rawText)

    val recTesto = withContext(Dispatchers.IO) { db.imageEdits().receipt(pianoTesto.chiave) }
    assertNotNull("dispatchAtMillis scritto sulla ricevuta da ProviderTransportStart", recTesto?.dispatchAtMillis)
    val attTesto = ledger.attempt(RicevuteFoto.idTentativo(pianoTesto.chiave))
    assertNotNull("aria_attempts presente", attTesto)
    assertNotNull("aria_attempts saldato in afterAttempt", attTesto?.settlementKey)
    assertEquals(1L, attTesto?.chargedRequests)
    val usageDopoTesto = db.usageEvents().observeSince(0L).first()
    assertEquals("esattamente 1 riga IMAGE_EDIT in usage_events", 1, usageDopoTesto.size)
    val uTesto = usageDopoTesto.single()
    assertEquals(RicevuteFoto.CONSUMO, uTesto.kind)
    assertEquals(GALLERY, uTesto.callerApp)
    assertEquals(ProviderId.GEMINI.id, uTesto.provider)
    assertEquals(GEMINI_MODEL, uTesto.model)
    assertFalse(uTesto.rateLimited)
    assertNull(uTesto.error)
    assertEquals(OrigineCosto.STIMATO, uTesto.costSource)

    // 2b. Copione TESTO su OpenRouter gratuito con «Solo modelli gratuiti» acceso.
    aiSettings.setModelStyle(AiModelStyleChoice(freeOnly = true))
    preferenze.setPhotoEditModel(ProviderId.OPENROUTER, freeRouter!!.id)
    val pianoFree = preparaPiano("op-router-free")
    val esitoFree = invio.invia(pianoFree, fotoInput())
    assertEquals("image/png", esitoFree.mime)
    val uFree = db.usageEvents().observeSince(0L).first().first { it.provider == ProviderId.OPENROUTER.id }
    assertEquals(OrigineCosto.GRATUITO, uFree.costSource)
    assertEquals(0.0, uFree.costUsd ?: -1.0, 0.0)

    // Ripristina Gemini per gli scenari d'errore e limite.
    aiSettings.setModelStyle(AiModelStyleChoice(freeOnly = false))
    preferenze.setPhotoEditModel(ProviderId.GEMINI, GEMINI_MODEL)

    // 2c. Copione ERRORE (503): errore tradotto sicuro, conto chiuso, usage_events registrato.
    state.copione = Copione.ERRORE
    val pianoErr = preparaPiano("op-errore")
    val err503 = runCatching { invio.invia(pianoErr, fotoInput()) }.exceptionOrNull() as? AiAssistException
    assertNotNull("copione ERRORE deve produrre AiAssistException", err503)
    assertEquals(AiAssistError.Failed, err503!!.error.code)
    assertNull("nessuna causa interna esposta alle app", err503.cause)
    assertNotNull(ledger.attempt(RicevuteFoto.idTentativo(pianoErr.chiave))?.settlementKey)
    val uErr = db.usageEvents().observeSince(0L).first().first { it.error == "errore del servizio (503)" }
    assertFalse(uErr.rateLimited)

    // 2d. Copione CHIAVE (401): errore tradotto NotReady, conto chiuso.
    state.copione = Copione.CHIAVE
    val pianoKey = preparaPiano("op-chiave")
    val err401 = runCatching { invio.invia(pianoKey, fotoInput()) }.exceptionOrNull() as? AiAssistException
    assertNotNull("copione CHIAVE deve produrre AiAssistException", err401)
    assertEquals(AiAssistError.NotReady, err401!!.error.code)
    assertNotNull(ledger.attempt(RicevuteFoto.idTentativo(pianoKey.chiave))?.settlementKey)
    assertTrue(db.usageEvents().observeSince(0L).first().any { it.error == "chiave rifiutata" })

    // 2e. Copione RETE (AiError.Network, MAY_HAVE_DISPATCHED): OrigineCosto.INCERTO, dispatchAtMillis presente, conto chiuso.
    state.copione = Copione.RETE
    val pianoRete = preparaPiano("op-rete")
    val errRete = runCatching { invio.invia(pianoRete, fotoInput()) }.exceptionOrNull() as? AiAssistException
    assertNotNull("copione RETE deve produrre AiAssistException", errRete)
    assertEquals(AiAssistError.Failed, errRete!!.error.code)
    val recRete = withContext(Dispatchers.IO) { db.imageEdits().receipt(pianoRete.chiave) }
    assertNotNull("dispatchAtMillis presente su invio dubbio RETE", recRete?.dispatchAtMillis)
    val attRete = ledger.attempt(RicevuteFoto.idTentativo(pianoRete.chiave))
    assertNotNull(attRete?.settlementKey)
    assertTrue("settlement registra MAY_HAVE_DISPATCHED", attRete!!.settlementKey!!.contains("MAY_HAVE_DISPATCHED"))
    val uRete = db.usageEvents().observeSince(0L).first().first { it.error == "rete" }
    assertEquals(OrigineCosto.INCERTO, uRete.costSource)
    assertNull("invio dubbio mai valutato a 0", uRete.costUsd)

    // 2f. Copione LENTO: sincronizzazione deterministica dentro `pause` (zero delay fissi), cancellazione cooperativa e saldo MAY_HAVE_DISPATCHED + INCERTO.
    state.copione = Copione.LENTO
    val pianoLento = preparaPiano("op-lento")
    val enteredPause = CompletableDeferred<Long>()
    val holdPause = CompletableDeferred<Unit>()
    pauseHook = { ms ->
      enteredPause.complete(ms)
      holdPause.await()
    }
    try {
      val slowJob = async(Dispatchers.IO) { invio.invia(pianoLento, fotoInput()) }
      val waitedMs = withTimeout(5_000L) { enteredPause.await() }
      assertEquals("LENTO deve entrare in pause con IMAGE_SLOW_MILLIS", ScriptedProvider.IMAGE_SLOW_MILLIS, waitedMs)
      slowJob.cancel()
      val slowCancel = runCatching { slowJob.await() }.exceptionOrNull()
      assertTrue("cancellazione cooperativa su LENTO: $slowCancel", slowCancel is CancellationException)
    } finally {
      pauseHook = null
    }
    val recLento = withContext(Dispatchers.IO) { db.imageEdits().receipt(pianoLento.chiave) }
    assertNotNull("dispatchAtMillis deve essere gia' scritto quando LENTO entra in pause", recLento?.dispatchAtMillis)
    val attLento = ledger.attempt(RicevuteFoto.idTentativo(pianoLento.chiave))
    assertNotNull("LENTO cancellato chiude il conto in NonCancellable", attLento?.settlementKey)
    assertTrue("LENTO cancellato dentro pause chiude MAY_HAVE_DISPATCHED: ${attLento?.settlementKey}", attLento!!.settlementKey!!.contains("MAY_HAVE_DISPATCHED"))
    assertEquals("LENTO cancellato dopo dispatch conta 1 richiesta", 1L, attLento.chargedRequests)
    val uLento = db.usageEvents().observeSince(0L).first().firstOrNull { it.error == "interrotta" }
    assertNotNull("LENTO cancellato registra una riga usage_events interrotta", uLento)
    assertEquals(OrigineCosto.INCERTO, uLento!!.costSource)
    assertNull("LENTO cancellato non viene mai contato come 0", uLento.costUsd)

    // 2g. Copione LIMITE_BREVE (429 con retry-after 20 s): LimitReached + attesaMillis + cooldown in aria_cooldowns + rateLimited=true.
    state.copione = Copione.LIMITE_BREVE
    val pianoLim = preparaPiano("op-limite")
    val err429 = runCatching { invio.invia(pianoLim, fotoInput()) }.exceptionOrNull() as? AiAssistException
    assertNotNull("copione LIMITE_BREVE deve produrre AiAssistException", err429)
    assertEquals(AiAssistError.LimitReached, err429!!.error.code)
    assertNotNull("attesaMillis valorizzata dal retry-after", err429.error.retryAfterMillis)
    assertTrue("attesaMillis positiva (~20s): ${err429.error.retryAfterMillis}", (err429.error.retryAfterMillis ?: 0L) in 10_000L..25_000L)
    val cooldown = withContext(Dispatchers.IO) { db.durable().cooldown("foto/${ProviderId.GEMINI.id}/$GEMINI_MODEL") }
    assertNotNull("cooldown scritto in aria_cooldowns per la quota foto", cooldown)
    assertTrue("cooldown futuro", cooldown!!.eligibleAt > System.currentTimeMillis())
    val uLim = db.usageEvents().observeSince(0L).first().first { it.rateLimited }
    assertEquals("limite di richieste", uLim.error)
    assertNotNull(ledger.attempt(RicevuteFoto.idTentativo(pianoLim.chiave))?.settlementKey)

    // Dopo la scadenza del cooldown, la 2ª chiamata di LIMITE_BREVE riesce con un PNG valido (sempre 0 rete!).
    withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL("DELETE FROM aria_cooldowns") }
    val pianoLim2 = preparaPiano("op-limite-2")
    val esitoLim2 = invio.invia(pianoLim2, fotoInput())
    assertEquals("image/png", esitoLim2.mime)

    // 3. FaultInjector armato su Gemini/OpenRouter + pause iniettabile + limiti 75 s / 432 s.
    verificaFaultInjectorEPause(faultInjector, copioneAi, geminiReal, routerReal, groqReal, freeRouter.id) {
      state.copione = Copione.TESTO
      val pianoChain = preparaPiano("op-chain")
      val esitoChain = invio.invia(pianoChain, fotoInput())
      assertEquals("image/png", esitoChain.mime)
    }

    // Invariante ferrea: ZERO chiamate di rete su AiHttp e sui mock reali in tutto il test!
    verify { http wasNot Called }
    coVerify(exactly = 0) {
      geminiReal.editImage(any())
      geminiReal.listModels()
      geminiReal.complete(any())
      geminiReal.transcribe(any(), any(), any())
      routerReal.editImage(any())
      routerReal.listModels()
      routerReal.complete(any())
      routerReal.transcribe(any(), any(), any())
    }
    verify(exactly = 0) {
      geminiReal.stream(any())
      routerReal.stream(any())
    }
  }

  private suspend fun verificaCicloVitaEFormati(
    copioneAi: CopioneAi,
    geminiReal: PhotoCapableProvider,
    routerReal: PhotoCapableProvider,
  ) {
    // 1a. Diniego del 1° osservatore: nessuna chiamata a afterAttempt ne' a onDispatch.
    val events = mutableListOf<String>()
    val denyingObserver = object : ProviderAttemptLifecycle {
      override suspend fun beforeAttempt(attempt: ProviderAttempt) {
        assertEquals(ProviderAttemptKind.IMAGE_EDIT, attempt.kind)
        events += "beforeAttempt"
        throw ProviderAdmissionDenied("TEST_DENY")
      }
      override suspend fun afterAttempt(settlement: ProviderSettlement) {
        events += "afterAttempt"
      }
    }
    var dispatchCalled = false
    val deniedErr = runCatching {
      withContext(
        ProviderExecutionContext("exec-deny", "image_edit", denyingObserver, beforeDispatch = { d: ProviderDispatch ->
          assertEquals(ProviderId.GEMINI, d.provider)
          events += "beforeDispatch"
        }) + ProviderTransportStart { dispatchCalled = true },
      ) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "prova"))
      }
    }.exceptionOrNull()
    assertTrue("beforeAttempt denial deve rilanciare ProviderAdmissionDenied: $deniedErr", deniedErr is ProviderAdmissionDenied)
    assertEquals(listOf("beforeDispatch", "beforeAttempt"), events)
    assertFalse("onDispatch non si chiama dopo un rifiuto di beforeAttempt", dispatchCalled)

    // 1b. Rollback multi-osservatore: il 2° osservatore rifiuta -> il 1° gia' ammesso riceve afterAttempt(NOT_DISPATCHED), il 2° no, nextCall() non viene consumato su LIMITE_BREVE.
    state.copione = Copione.LIMITE_BREVE
    val firstSettlements = mutableListOf<ProviderSettlement>()
    var secondAfterCalled = false
    val firstObserver = object : ProviderAttemptLifecycle {
      override suspend fun afterAttempt(settlement: ProviderSettlement) { firstSettlements += settlement }
    }
    val secondDenyingObserver = object : ProviderAttemptLifecycle {
      override suspend fun beforeAttempt(attempt: ProviderAttempt) { throw ProviderAdmissionDenied("SECOND_DENY") }
      override suspend fun afterAttempt(settlement: ProviderSettlement) { secondAfterCalled = true }
    }
    var dispatchOnSecondDeny = false
    val secondDenyErr = runCatching {
      withContext(
        ProviderExecutionContext("exec-2nd", "image_edit", firstObserver) + ProviderTransportStart { dispatchOnSecondDeny = true },
      ) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(
          ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "2nd-deny", lifecycle = secondDenyingObserver),
        )
      }
    }.exceptionOrNull()
    assertTrue("diniego del 2° osservatore deve rilanciare ProviderAdmissionDenied: $secondDenyErr", secondDenyErr is ProviderAdmissionDenied)
    assertFalse("onDispatch non deve partire su diniego del 2° osservatore", dispatchOnSecondDeny)
    assertFalse("il 2° osservatore non ammesso non riceve afterAttempt", secondAfterCalled)
    assertEquals("il 1° osservatore gia' ammesso riceve 1 afterAttempt di rollback", 1, firstSettlements.size)
    assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, firstSettlements.single().outcome)
    assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, firstSettlements.single().certainty)
    assertEquals("nextCall() non deve consumarsi su diniego beforeAttempt", 0, state.calls)

    // 1c. onDispatch che lancia ProviderAdmissionDenied o Throwable -> NOT_DISPATCHED su afterAttempt (e ProviderObserverFailure per Throwable).
    state.copione = Copione.TESTO
    val dispatchDeniedSettlements = mutableListOf<ProviderSettlement>()
    val dispatchDeniedObserver = object : ProviderAttemptLifecycle {
      override suspend fun afterAttempt(settlement: ProviderSettlement) { dispatchDeniedSettlements += settlement }
    }
    val dispatchDeniedErr = runCatching {
      withContext(
        ProviderExecutionContext("exec-ondisp-deny", "image_edit", dispatchDeniedObserver) +
          ProviderTransportStart { throw ProviderAdmissionDenied("ON_DISPATCH_DENY") },
      ) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "ondisp-deny"))
      }
    }.exceptionOrNull()
    assertTrue("ProviderAdmissionDenied in onDispatch si propaga: $dispatchDeniedErr", dispatchDeniedErr is ProviderAdmissionDenied)
    assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, dispatchDeniedSettlements.single().certainty)
    assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, dispatchDeniedSettlements.single().outcome)

    val dispatchCrashSettlements = mutableListOf<ProviderSettlement>()
    val dispatchCrashObserver = object : ProviderAttemptLifecycle {
      override suspend fun afterAttempt(settlement: ProviderSettlement) { dispatchCrashSettlements += settlement }
    }
    val dispatchCrashErr = runCatching {
      withContext(
        ProviderExecutionContext("exec-ondisp-boom", "image_edit", dispatchCrashObserver) +
          ProviderTransportStart { throw IllegalStateException("room-write-boom") },
      ) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "ondisp-boom"))
      }
    }.exceptionOrNull()
    assertTrue("Throwable in onDispatch deve diventare ProviderObserverFailure: $dispatchCrashErr", dispatchCrashErr is ProviderObserverFailure)
    assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, dispatchCrashSettlements.single().certainty)
    assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, dispatchCrashSettlements.single().outcome)

    // 1d. afterAttempt che lancia su successo e su errore 503 -> ProviderObserverFailure (con l'errore originario nei suppressed).
    val afterBoomObserver = object : ProviderAttemptLifecycle {
      override suspend fun afterAttempt(settlement: ProviderSettlement) { throw IllegalStateException("ledger-settle-boom") }
    }
    val afterOnSuccessErr = runCatching {
      withContext(ProviderExecutionContext("exec-after-ok", "image_edit", afterBoomObserver)) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "after-ok"))
      }
    }.exceptionOrNull()
    assertTrue("afterAttempt che lancia su successo deve diventare ProviderObserverFailure: $afterOnSuccessErr", afterOnSuccessErr is ProviderObserverFailure)

    state.copione = Copione.ERRORE
    val afterOn503Err = runCatching {
      withContext(ProviderExecutionContext("exec-after-503", "image_edit", afterBoomObserver)) {
        (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "after-503"))
      }
    }.exceptionOrNull()
    assertTrue("afterAttempt che lancia su 503 deve diventare ProviderObserverFailure: $afterOn503Err", afterOn503Err is ProviderObserverFailure)
    assertTrue(
      "l'errore originario 503 resta nei suppressed: ${afterOn503Err!!.suppressed.toList()}",
      afterOn503Err.suppressed.any { it is AiError.Server && it.code == 503 },
    )

    // 1e. Parser JPEG SOF + WebP + scaling rettangolare > 256 px entro AlignTolerance (2%) + JPEG tronco FF FF senza crash.
    state.copione = Copione.TESTO
    val scriptedEditor = copioneAi.decorate(geminiReal) as ImageEditProvider
    for ((w, h, maxSide) in listOf(Triple(800, 600, 256), Triple(1280, 720, 256), Triple(1050, 450, 256), Triple(1200, 100, 512))) {
      val jpegBytes = encodeAndroidImage(w, h, Bitmap.CompressFormat.JPEG)
      val out = scriptedEditor.editImage(ImageEditRequest(GEMINI_MODEL, jpegBytes, "image/jpeg", "jpeg-${w}x$h"))
      val info = AiAssistBitmapImageCodec.decode(out.bytes, 1_000_000L)
      assertTrue("lato lungo entro $maxSide px per ${w}x$h: ${info.width}x${info.height}", maxOf(info.width, info.height) <= maxSide)
      assertTrue("orientamento w > h conservato per ${w}x$h: ${info.width}x${info.height}", info.width > info.height)
      val expectedRatio = w.toDouble() / h.toDouble()
      val actualRatio = info.width.toDouble() / info.height.toDouble()
      val drift = abs(actualRatio - expectedRatio) / expectedRatio
      assertTrue("rapporto ${w}x$h -> ${info.width}x${info.height} deve restare entro AlignTolerance 2% (scarto=$drift)", drift <= 0.02)
    }
    val webpBytes = encodeAndroidImage(640, 360, Bitmap.CompressFormat.WEBP_LOSSLESS)
    val webpOut = scriptedEditor.editImage(ImageEditRequest(GEMINI_MODEL, webpBytes, "image/webp", "webp-16-9"))
    val webpInfo = AiAssistBitmapImageCodec.decode(webpOut.bytes, 1_000_000L)
    assertTrue(
      "WebP 640x360 conserva proporzioni 16:9 entro 2%: ${webpInfo.width}x${webpInfo.height}",
      abs((webpInfo.width.toDouble() / webpInfo.height) - (640.0 / 360.0)) / (640.0 / 360.0) <= 0.02,
    )

    val truncatedJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
    val fallbackOut = scriptedEditor.editImage(ImageEditRequest(GEMINI_MODEL, truncatedJpeg, "image/jpeg", "jpeg-tronco"))
    val fallbackInfo = AiAssistBitmapImageCodec.decode(fallbackOut.bytes, 1_000_000L)
    assertEquals("JPEG tronco con padding FF FF non crasha e ripiega su 64x64", 64, fallbackInfo.width)
    assertEquals(64, fallbackInfo.height)

    coVerify(exactly = 0) {
      geminiReal.editImage(any())
      geminiReal.listModels()
      geminiReal.complete(any())
      geminiReal.transcribe(any(), any(), any())
      routerReal.editImage(any())
      routerReal.listModels()
      routerReal.complete(any())
      routerReal.transcribe(any(), any(), any())
    }
    verify(exactly = 0) {
      geminiReal.stream(any())
      routerReal.stream(any())
    }
  }

  private suspend fun verificaFaultInjectorEPause(
    faultInjector: FaultInjector,
    copioneAi: CopioneAi,
    geminiReal: PhotoCapableProvider,
    routerReal: PhotoCapableProvider,
    groqReal: ChatProvider,
    freeRouterModel: String,
    runChainedEdit: suspend () -> Unit,
  ) {
    var directEdits = 0
    val realWithCounter = object : ChatProvider by geminiReal, ImageEditProvider {
      override val id: ProviderId = ProviderId.GEMINI
      override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
        directEdits++
        return ImageEditResult(SAMPLE_PNG, "image/png", null, request.model, Usage(1, 1, 2))
      }
    }
    var routerDirectEdits = 0
    val routerWithCounter = object : ChatProvider by routerReal, ImageEditProvider {
      override val id: ProviderId = ProviderId.OPENROUTER
      override suspend fun editImage(request: ImageEditRequest): ImageEditResult {
        routerDirectEdits++
        return ImageEditResult(SAMPLE_PNG, "image/png", null, request.model, Usage(1, 1, 2))
      }
    }
    assertSame("FaultInjector spento torna === real", realWithCounter, faultInjector.decorate(realWithCounter))
    faultInjector.apply(FaultCommand.parse("server", "gemini", 2, null))
    val faultyGemini = faultInjector.decorate(realWithCounter)
    assertTrue("FaultInjector armato su Gemini restituisce FaultyProvider", faultyGemini is FaultyProvider)
    assertTrue("FaultInjector armato su Gemini preserva ImageEditProvider", faultyGemini is ImageEditProvider)
    val delegated = (faultyGemini as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "delega"))
    assertEquals(1, directEdits)
    assertEquals("image/png", delegated.mime)
    val chatFaultErr = runCatching {
      faultyGemini.complete(ChatRequest(GEMINI_MODEL, listOf(Message.User("ciao"))))
    }.exceptionOrNull()
    assertTrue("FaultyImageProvider inietta comunque il guasto chat armato: $chatFaultErr", chatFaultErr is AiError.Server)

    faultInjector.apply(FaultCommand.parse("server", "openrouter", 1, null))
    val faultyRouter = faultInjector.decorate(routerWithCounter)
    assertTrue("FaultInjector armato su OpenRouter restituisce FaultyProvider", faultyRouter is FaultyProvider)
    assertTrue("FaultInjector armato su OpenRouter preserva ImageEditProvider", faultyRouter is ImageEditProvider)
    val delegatedRouter = (faultyRouter as ImageEditProvider).editImage(ImageEditRequest(freeRouterModel, SAMPLE_PNG, "image/png", "delega-or"))
    assertEquals(1, routerDirectEdits)
    assertEquals("image/png", delegatedRouter.mime)

    faultInjector.apply(FaultCommand.parse("server", "groq", 1, null))
    assertFalse("FaultInjector armato su Groq non espone ImageEditProvider", faultInjector.decorate(groqReal) is ImageEditProvider)

    runChainedEdit()

    faultInjector.apply(FaultCommand.Off)
    assertSame("FaultInjector spento di nuovo torna === real", realWithCounter, faultInjector.decorate(realWithCounter))

    val pauses = mutableListOf<Long>()
    val scriptedSlow = CopioneAi(state, pause = { pauses += it }) { null }
    state.copione = Copione.LENTO
    val slowRes = (scriptedSlow.decorate(geminiReal) as ImageEditProvider).editImage(
      ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "lento"),
    )
    assertEquals("image/png", slowRes.mime)
    state.copione = Copione.LENTISSIMO
    val verySlowRes = (scriptedSlow.decorate(geminiReal) as ImageEditProvider).editImage(
      ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "lentissimo"),
    )
    assertEquals("image/png", verySlowRes.mime)
    assertEquals(listOf(ScriptedProvider.IMAGE_SLOW_MILLIS, ScriptedProvider.IMAGE_VERY_SLOW_MILLIS), pauses)

    state.copione = Copione.LIMITE
    val lim75 = runCatching {
      (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "lim75"))
    }.exceptionOrNull() as? AiError.RateLimited
    assertEquals(75.0, lim75?.retryAfterSec)
    state.copione = Copione.LIMITE_GIORNO
    val limDay = runCatching {
      (copioneAi.decorate(geminiReal) as ImageEditProvider).editImage(ImageEditRequest(GEMINI_MODEL, SAMPLE_PNG, "image/png", "limDay"))
    }.exceptionOrNull() as? AiError.RateLimited
    assertEquals(432.0, limDay?.retryAfterSec)
  }

  private fun encodeAndroidImage(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      bmp.eraseColor(Color.rgb(40, 120, 200))
      return ByteArrayOutputStream().also { out ->
        assertTrue("codifica $format ${width}x$height", bmp.compress(format, 85, out))
      }.toByteArray()
    } finally {
      bmp.recycle()
    }
  }

  private companion object {
    const val GALLERY = "dev.pampa.mycloudgallery"
    const val GEMINI_MODEL = "gemini-3.1-flash-lite-image"
    val SAMPLE_PNG: ByteArray = Base64.getDecoder().decode(
      "iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAYAAACNiR0NAAAAIklEQVR42mP8z8Dwn4GKgImBymDUwFEDRw0cNXDUwKFiIAAcBAImkLiHJgAAAABJRU5ErkJggg==",
    )
  }
}
