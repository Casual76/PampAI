package dev.pampa.pampai.core.assistant.assist.foto

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Debug
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRaster
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResults
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistReadiness
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.CHAT
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.FOTO_GEMINI
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.LITE
import dev.pampa.pampai.core.assistant.assist.foto.FotoKit.Companion.percorso
import dev.pampa.pampai.core.assistant.assist.foto.OspiteKit.Companion.inviata
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DatabaseStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBinder
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * F12.pampai.27a · Tappa 6: prove di integrazione Android reale su codec 50 MP con maschera (`jpeg50MpConMaschera`)
 * e riavvio a freddo del grafo vero `PampaiAssistHosting` con rilascio doppio (`riavvioConCopiaERilascioDoppio`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FotoIntegrazioneTest {

  private val app: Context = ApplicationProvider.getApplicationContext()

  @After fun ripulisciStatici() {
    FotoGate.ospite = null
    FotoGate.chiama = GALLERY
    TestResultProvider.activeRegistry = null
    AttachFileProvider.files.clear()
    ShadowBinder.reset()
    shadowOf(Looper.getMainLooper()).idle()
  }

  // ── 1. JPEG sintetico 50 MP (8.000 x 6.250) + metadati GPS/EXIF/XMP + maschera PNG <= 4 MiB ────────────────

  @Test fun jpeg50MpConMaschera() {
    val tmpDir = Files.createTempDirectory("foto-50mp").toFile()
    OspiteKit().use { kit ->
      try {
        kit.prova {
          // Costruzione JPEG sintetico 8.000 x 6.250 (50 MP) <= 20 MiB con GPS, EXIF e XMP reali.
          val jpeg50Mp = buildSynthetic50MpJpegWithMetadata(tmpDir)
          assertTrue("JPEG 50 MP <= 20 MiB (trovati ${jpeg50Mp.size} byte)", jpeg50Mp.size in 1..MAX_20_MIB)
          val inBounds = decodeBounds(jpeg50Mp)
          assertEquals(8_000, inBounds.first)
          assertEquals(6_250, inBounds.second)
          assertEquals(50_000_000L, inBounds.first.toLong() * inBounds.second)

          // Verifica preliminare che i metadati GPS, EXIF e XMP siano realmente presenti nell'ingresso.
          val inExif = ExifInterface(ByteArrayInputStream(jpeg50Mp))
          assertEquals(SENTINEL_MAKE, inExif.getAttribute(ExifInterface.TAG_MAKE))
          assertEquals(SENTINEL_MODEL, inExif.getAttribute(ExifInterface.TAG_MODEL))
          assertNotNull("GPS latitudine presente in ingresso", inExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
          assertNotNull("GPS longitudine presente in ingresso", inExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
          assertTrue("coordinate latLong leggibili in ingresso", @Suppress("DEPRECATION") inExif.getLatLong(FloatArray(2)))
          val inRaw = String(jpeg50Mp, Charsets.ISO_8859_1)
          assertTrue("marker Exif presente in ingresso", "Exif\u0000\u0000" in inRaw)
          assertTrue("XMP presente in ingresso", XMP_HEADER in inRaw && SENTINEL_XMP in inRaw)

          // Maschera PNG valida <= 4 MiB con proporzioni esatte 32:25 (1.600 x 1.250 == 8.000 x 6.250).
          val maskPng = buildSyntheticMaskPng(1_600, 1_250)
          assertTrue("maschera PNG <= 4 MiB (trovati ${maskPng.size} byte)", maskPng.size in 1..MAX_4_MIB)
          assertEquals(1_600 to 1_250, decodeBounds(maskPng))

          // Prepara OspiteFoto con codec Android reale (AiAssistBitmapImageCodec) e modello Gemini finto controllabile.
          val p = pronta(codec = AiAssistBitmapImageCodec)
          val sentBytesRef = AtomicReference<ByteArray?>(null)
          foto.server.handle(percorso(LITE)) { richiesta, risposta ->
            val corpo = String(richiesta.body, Charsets.UTF_8)
            foto.arrivate += percorso(LITE) to corpo
            val inviati = inviata(corpo)
            sentBytesRef.set(inviati)
            val (sw, sh) = decodeBounds(inviati)
            val editRaster = AiAssistRaster(sw, sh, IntArray(sw * sh) { EDITED_COLOR })
            val replyPng = AiAssistBitmapImageCodec.encode(editRaster, "image/png", 100)
            val b64 = Base64.getEncoder().encodeToString(replyPng)
            risposta.reply(
              200,
              """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"inlineData":{"mimeType":"image/png","data":"$b64"}}]}}],"usageMetadata":{"promptTokenCount":1200,"candidatesTokenCount":1000,"totalTokenCount":2200},"modelVersion":"$LITE"}""",
            )
          }

          // Campionamento memoria Java, memoria nativa e tempi lungo tutto il lavoro reale.
          System.gc()
          Thread.sleep(30)
          val javaBefore = usedJavaBytes()
          val nativeBefore = Debug.getNativeHeapAllocatedSize()
          val javaPeak = AtomicLong(javaBefore)
          val nativePeak = AtomicLong(nativeBefore)
          val sampling = AtomicBoolean(true)
          val sampler = Thread({
            while (sampling.get()) {
              javaPeak.accumulateAndGet(usedJavaBytes(), ::maxOf)
              nativePeak.accumulateAndGet(Debug.getNativeHeapAllocatedSize(), ::maxOf)
              try { Thread.sleep(10) } catch (_: InterruptedException) { break }
            }
          }, "foto-50mp-mem-sampler").apply { isDaemon = true; start() }

          val startNs = System.nanoTime()
          val op = AiAssistImageEdit.newOpId()
          val presaRisposta = modifica(
            opId = op,
            app = GALLERY,
            immagine = jpeg50Mp,
            larga = 8_000,
            alta = 6_250,
            maschera = maskPng,
            mime = "image/jpeg",
            largaMaschera = 1_600,
            altaMaschera = 1_250,
          )
          assertTrue("richiesta 50 MP presa: $presaRisposta", presaRisposta["requestId"] != null && presaRisposta["error"] == null)
          val statoFinale = finita(op, GALLERY)
          val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

          sampling.set(false)
          sampler.join(1_000)
          val javaAfter = usedJavaBytes()
          val nativeAfter = Debug.getNativeHeapAllocatedSize()
          javaPeak.accumulateAndGet(javaAfter, ::maxOf)
          nativePeak.accumulateAndGet(nativeAfter, ::maxOf)
          System.gc()
          Thread.sleep(30)
          val javaAfterGc = usedJavaBytes()
          val nativeAfterGc = Debug.getNativeHeapAllocatedSize()

          assertNull("nessun errore su 50 MP + maschera: $statoFinale", statoFinale.errore)
          assertNotNull("risultato consegnato", statoFinale.risultato)
          assertEquals("un solo invio al modello", 1, foto.arrivate.size)

          val sentBytes = requireNotNull(sentBytesRef.get()) { "nessun byte inviato al modello" }
          val outBytes = copia(p, op, GALLERY)

          val (sentW, sentH) = decodeBounds(sentBytes)
          val (outW, outH) = decodeBounds(outBytes)
          val sentPixels = sentW.toLong() * sentH
          val outPixels = outW.toLong() * outH

          println(
            "METRICHE_50MP: input=${jpeg50Mp.size}B (8000x6250=50.0MP), mask=${maskPng.size}B (1600x1250), " +
              "sent=${sentBytes.size}B (${sentW}x${sentH}=${"%.2f".format(sentPixels / 1_000_000.0)}MP), " +
              "output=${outBytes.size}B (${outW}x${outH}=${"%.2f".format(outPixels / 1_000_000.0)}MP), " +
              "time=${elapsedMs}ms, " +
              "javaHeapMiB(before=${mib(javaBefore)}, peak=${mib(javaPeak.get())}, after=${mib(javaAfter)}, afterGc=${mib(javaAfterGc)}), " +
              "nativeHeapMiB(before=${mib(nativeBefore)}, peak=${mib(nativePeak.get())}, after=${mib(nativeAfter)}, afterGc=${mib(nativeAfterGc)})",
          )

          // Asserzioni su dimensioni e peso (<= 16 MP e <= 20 MiB sia inviati sia copia finale).
          assertTrue("byte inviati <= 20 MiB (trovati ${sentBytes.size})", sentBytes.size in 1..MAX_20_MIB)
          assertTrue("pixel inviati <= 16 MP (trovati ${sentW}x${sentH}=$sentPixels)", sentPixels in 1L..MAX_16_MP)
          assertTrue("copia finale <= 20 MiB (trovati ${outBytes.size})", outBytes.size in 1..MAX_20_MIB)
          assertTrue("pixel copia finale <= 16 MP (trovati ${outW}x${outH}=$outPixels)", outPixels in 1L..MAX_16_MP)
          assertTrue("copia finale ridotta rispetto ai 50 MP in ingresso", outW < 8_000 && outH < 6_250)

          // Zero metadati GPS, EXIF e XMP sia nei byte inviati al modello sia nella copia finale.
          assertZeroMetadata("byte inviati al modello", sentBytes)
          assertZeroMetadata("copia finale consegnata", outBytes)

          // Verifica visiva/pixel: copia decodificabile, zona fuori maschera intatta (cielo blu), centro mascherato modificato.
          val decodedOut = BitmapFactory.decodeByteArray(outBytes, 0, outBytes.size)
          assertNotNull("copia finale decodificabile da BitmapFactory", decodedOut)
          try {
            val skyCorner = decodedOut!!.getPixel(16, 16)
            assertTrue("angolo fuori maschera conserva il cielo blu (r=${Color.red(skyCorner)}, b=${Color.blue(skyCorner)})",
              Color.blue(skyCorner) > 170 && Color.red(skyCorner) < 90)
            val editedCenter = decodedOut.getPixel(outW / 2, outH / 2)
            assertTrue("centro mascherato riflette il verde della modifica (r=${Color.red(editedCenter)}, g=${Color.green(editedCenter)})",
              Color.green(editedCenter) > 130 && Color.red(editedCenter) < 90)
          } finally {
            decodedOut?.recycle()
          }

          // Pulizia completa dei file temporanei di ingresso e assenza di storia.
          assertTrue("tutti i file temporanei di ingresso devono essere eliminati", ingressi.listFiles().orEmpty().isEmpty())
          assertTrue("nessuna voce in assist_history", p.senzaStoria())
          assertTrue("picco memoria Java contenuto (< 900 MiB)", javaPeak.get() < 900L * 1024L * 1024L)
        }
      } finally {
        tmpDir.deleteRecursively()
      }
    }
  }

  // ── 2. Riavvio a freddo del grafo vero PampaiAssistHosting + riconsegna + rilascio doppio ──────────────────

  @Test fun riavvioConCopiaERilascioDoppio() = runBlocking {
    val tmpDir = Files.createTempDirectory("foto-riavvio").toFile()
    val resultsDir = AiAssistResults.directory(app)
    val inputsDir = File(app.noBackupFilesDir, "image-edit/in")
    resultsDir.deleteRecursively()
    inputsDir.deleteRecursively()
    app.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()

    val dbFile = File(tmpDir, "pampai-riavvio.db")
    val server = TinyHttpServer()
    val workerPool = Executors.newFixedThreadPool(2)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val preferenze = PampaiSettingsStore(app)
    val currentHosting = AtomicReference<PampaiAssistHosting?>(null)
    val opId = AiAssistImageEdit.newOpId()

    var db1: PampaiDatabase? = null
    var db2: PampaiDatabase? = null
    try {
      // Rete Android validata + pacchetto Gallery registrato in PackageManager con UID dedicato.
      setValidatedNetwork()
      registerPackage(GALLERY, UID_GALLERY)
      registerAttachProvider(GALLERY)
      val resultProvider = buildResultProvider()

      // WorkManager reale collegato al grafo PampaiAssistHosting attivo nel processo corrente.
      WorkManagerTestInitHelper.initializeTestWorkManager(
        app,
        Configuration.Builder()
          .setExecutor(workerPool)
          .setTaskExecutor(workerPool)
          .setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(
              appContext: Context,
              workerClassName: String,
              workerParameters: WorkerParameters,
            ): ListenableWorker? = if (workerClassName == ModificaFotoWorker::class.java.name) {
              ModificaFotoWorker(appContext, workerParameters) {
                currentHosting.get()?.photos?.let { ModificaFotoWorker.Ospite(it.host, it.archivio()) }
              }
            } else {
              null
            }
          })
          .build(),
      )

      val cipher = object : SecretCipher {
        override fun encrypt(plain: String): String = "cifrata:$plain"
        override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:")
      }
      val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tmpDir, "keys.preferences_pb") }), cipher)
      val aiSettings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tmpDir, "ai.preferences_pb") }))
      val catalogs = ModelCatalogStore(File(tmpDir, "models"))
      val http = AiHttp("prova-riavvio").also { h ->
        val localOpen: (URL) -> HttpURLConnection = { url -> URL(server.base + url.path).openConnection() as HttpURLConnection }
        AiHttp::class.java.getDeclaredField("openConnection").apply { isAccessible = true }.set(h, localOpen)
      }
      val providerFactory = ProviderFactory(http, keys, aiSettings, "https://example.invalid", "PampAI prove", catalogs)

      // Configura Gemini finto + server locale (0 chiamate esterne).
      keys.set(ProviderId.GEMINI, "chiave-di-prova-gemini-riavvio")
      keys.markVerified(ProviderId.GEMINI, 1L)
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, requireNotNull(keys.fingerprint(ProviderId.GEMINI)))
      catalogs.save(
        ProviderId.GEMINI,
        ModelCatalog.gemini(
          Json.parseToJsonElement(
            listOf(CHAT, LITE).joinToString(",", "[", "]") { """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}""" },
          ),
        ),
      )
      aiSettings.setChatModel(ProviderId.GEMINI, CHAT)
      aiSettings.setModelStyle(AiModelStyleChoice(freeOnly = false))
      preferenze.setPhotoEditModel(ProviderId.GEMINI, LITE)
      server.handle(percorso(LITE)) { _, reply -> reply.reply(200, FOTO_GEMINI) }

      val verifier = mockk<AiKeyVerifier>(relaxed = true)
      val gate = buildGateProvider()

      fun buildProcessGraph(db: PampaiDatabase, hostingSlot: AtomicReference<PampaiAssistHosting?>): Pair<DataStartup, PampaiAssistHosting> {
        val ledger = BudgetLedger(db)
        val budgets = RuntimeBudgetCoordinator(ledger, db)
        val tetto = SpendCapCoordinator(app, preferenze, budgets, dagger.Lazy { db })
        lateinit var startup: DataStartup
        lateinit var ricevute: RicevuteFoto
        startup = DataStartup(
          steps = setOf(
            DatabaseStartupStep { db },
            RiconciliazioneFoto({ ricevute }, { budgets }),
          ),
          marks = object : DataStartupMarks {
            override fun isDone(key: String) = false
            override fun markDone(key: String) = Unit
          },
          context = app,
        )
        ricevute = RicevuteFoto(dagger.Lazy { db }, startup)
        val modelli = ModelliFoto(preferenze, aiSettings, keys, providerFactory, budgets, tetto, ricevute, dagger.Lazy { db })
        val invio = InvioFoto(modelli, budgets)
        val presentatore = object : PresentatoreFoto {
          override fun raggiungibile(): Boolean = true
          override fun mostra(domanda: DomandaFoto): Boolean {
            scope.launch { hostingSlot.get()?.photos?.conferme?.rispondi(domanda.gettone, true) }
            return true
          }
          override fun ritira(domanda: DomandaFoto) = Unit
        }
        val chats = AssistChatStore({ db })
        val hosting = PampaiAssistHosting(
          app,
          dagger.Lazy { error("esecutore non usato") },
          AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}),
          AssistReadiness(startup.state, MutableStateFlow(true)),
          PampaiVariant.Release,
          dagger.Lazy { error("memoria non usata") },
          startup,
          dagger.Lazy { chats },
          dagger.Lazy { PampaiAssistFileStorage(app, chats) },
          dagger.Lazy { PdfBoxAssistPdfPages(app) },
          dagger.Lazy { mockk(relaxed = true) },
          dagger.Lazy { mockk(relaxed = true) },
          dagger.Lazy { PampaiAssistAudioTemps(app) },
          dagger.Lazy { PampaiAssistDictationReceipts({ db }) },
          dagger.Lazy { error("import non usato") },
          database = dagger.Lazy { db },
          providerFactory = dagger.Lazy { providerFactory },
          settingsStore = dagger.Lazy { aiSettings },
          keyStore = dagger.Lazy { keys },
          photoReceipts = dagger.Lazy { ricevute },
          photoModels = dagger.Lazy { modelli },
          photoSender = dagger.Lazy { invio },
          photoPresenter = dagger.Lazy { presentatore },
          keyVerifier = dagger.Lazy { verifier },
        )
        return startup to hosting
      }

      // ── Processo 1: costruzione grafo vero PampaiAssistHosting e completamento modifica foto ──
      db1 = Room.databaseBuilder(app, PampaiDatabase::class.java, dbFile.absolutePath).build()
      val (startup1, hosting1) = buildProcessGraph(db1!!, currentHosting)
      currentHosting.set(hosting1)
      FotoGate.ospite = hosting1.host
      FotoGate.chiama = GALLERY

      // Prima di DataStartup.usable: foto NON esposte.
      withContext(Dispatchers.IO) {
        assertNull("processo 1 prima di DataStartup.usable: photos == null", hosting1.photos)
        assertNull("processo 1 prima di DataStartup.usable: scope.imageEdit == null", callGate(gate, "assist_scope", """{"protocol":5}""")["imageEdit"])
      }

      assertTrue(startup1.ensureStarted().usable)
      withContext(Dispatchers.IO) {
        assertNotNull("processo 1 dopo DataStartup.usable: photos montato", hosting1.photos)
        FotoGate.ospite = hosting1.host
        TestResultProvider.activeRegistry = hosting1.transcriptionParts!!.registry
        hosting1.host.setAppConsent(GALLERY, AiAssistConsentState.Allowed)
        hosting1.host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      }

      // Offre una foto PNG tramite ContentProvider reale di Gallery e lancia image_edit.
      val inputPng = OspiteKit.PICCOLA
      val attachFile = File(tmpDir, "gallery-input.png").apply { writeBytes(inputPng) }
      val attachUri = "content://$GALLERY.ai.attach/photo/1"
      AttachFileProvider.files[attachUri] = attachFile

      val accepted = withContext(Dispatchers.IO) {
        callGate(
          gate,
          AiAssistImageEdit.MethodEdit,
          """{"protocol":5,"opId":"$opId","history":"none","lang":"it","untrusted":false,"origin":"foreground","imageEdit":{"instruction":"migliora luci","image":{"uri":"$attachUri","mime":"image/png","size":${inputPng.size},"width":40,"height":30},"output":{"mime":"same"}}}""",
        )
      }
      assertNull("richiesta accettata: $accepted", accepted["error"])

      // Attende la fine reale (WorkManager + ModificaFotoWorker + consegna su noBackupFilesDir/results/edit).
      var doneJson1: JsonObject? = null
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
      while (System.nanoTime() < deadline) {
        val status = withContext(Dispatchers.IO) {
          callGate(gate, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
        }
        val failObj = status["failure"] as? JsonObject
        if (failObj != null) fail("modifica fallita nel processo 1: $status")
        val done = status["done"] as? JsonObject
        if (done != null) {
          doneJson1 = done
          break
        }
        Thread.sleep(25)
      }
      val done1 = requireNotNull(doneJson1) { "timeout attesa fine modifica processo 1" }
      val result1 = done1["result"]!!.jsonObject
      val resultId = (result1["id"] ?: result1["resultId"])!!.let { (it as JsonPrimitive).content }
      val resultUri = (result1["uri"] as JsonPrimitive).content
      val expectedSha256 = (result1["sha256"] as JsonPrimitive).content

      // Verifica stato durevole prima del riavvio: ricevuta, assist_results, file fisico in noBackupFilesDir/results/edit/, usage_events.
      val editDir = File(resultsDir, "edit")
      val (receiptKey, physicalFile) = withContext(Dispatchers.IO) {
        val rec = db1!!.imageEdits().receipts().singleOrNull { it.packageName == GALLERY && it.opId == opId }
        assertNotNull("ricevuta salvata in assist_image_edit_receipts", rec)
        assertEquals(AiAssistImageEdit.StateDone, rec!!.state)
        assertTrue(rec.spent)
        assertFalse(rec.released)
        assertEquals(resultId, rec.resultId)
        val idxRow = db1!!.assistResults().get(resultId)
        assertNotNull("voce salvata in assist_results", idxRow)
        val f = File(resultsDir, idxRow!!.file)
        assertTrue("file fisico dentro noBackupFilesDir/results/edit/", f.canonicalPath.startsWith(editDir.canonicalPath + File.separator))
        assertTrue("file fisico esistente su disco", f.isFile)
        assertEquals("1 riga IMAGE_EDIT in usage_events", 1, db1!!.usageEvents().observeSince(0L).first().size)
        rec.key to f
      }

      // Lettura della copia via AiAssistResultProvider reale nel processo 1.
      ShadowBinder.setCallingUid(UID_GALLERY)
      val bytes1 = readFromProvider(resultProvider, Uri.parse(resultUri))
      assertEquals(expectedSha256, sha256Hex(bytes1))

      // ── Smontaggio processo 1 (morte simulata di PampAI) e avvio a freddo Processo 2 ──
      currentHosting.set(null)
      FotoGate.ospite = null
      TestResultProvider.activeRegistry = null
      db1!!.close()
      db1 = null

      db2 = Room.databaseBuilder(app, PampaiDatabase::class.java, dbFile.absolutePath).build()
      val (startup2, hosting2) = buildProcessGraph(db2!!, currentHosting)
      currentHosting.set(hosting2)
      FotoGate.ospite = hosting2.host
      FotoGate.chiama = GALLERY

      // Prima di DataStartup.usable nel processo 2: le foto NON devono essere esposte.
      withContext(Dispatchers.IO) {
        assertNull("dopo riavvio ma prima di DataStartup.usable: photos == null", hosting2.photos)
        val negBefore = callGate(gate, "negotiate", """{"versions":[3,4,5],"capabilities":["assist","assist_history","assist_image_edit"]}""")
        assertFalse("assist_image_edit assente prima di DataStartup.usable", "assist_image_edit" in negBefore.toString())
        assertNull("scope.imageEdit assente prima di DataStartup.usable", callGate(gate, "assist_scope", """{"protocol":5}""")["imageEdit"])
      }

      // Dopo DataStartup.usable nel processo 2: le foto sono esposte e la copia e' ancora riconsegnata.
      assertTrue(startup2.ensureStarted().usable)
      withContext(Dispatchers.IO) {
        assertNotNull("processo 2 dopo DataStartup.usable: photos montato", hosting2.photos)
        FotoGate.ospite = hosting2.host
        TestResultProvider.activeRegistry = hosting2.transcriptionParts!!.registry
      }

      val statusAfterRestart = withContext(Dispatchers.IO) {
        callGate(gate, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
      }
      val done2 = statusAfterRestart["done"] as? JsonObject
      assertNotNull("dopo il riavvio image_edit_status riconsegna la copia entro 1 ora: $statusAfterRestart", done2)
      val result2 = done2!!["result"]!!.jsonObject
      assertEquals(resultId, ((result2["id"] ?: result2["resultId"]) as JsonPrimitive).content)
      assertEquals(expectedSha256, (result2["sha256"] as JsonPrimitive).content)

      ShadowBinder.setCallingUid(UID_GALLERY)
      val bytes2 = readFromProvider(resultProvider, Uri.parse((result2["uri"] as JsonPrimitive).content))
      assertEquals("stesso SHA-256 dopo riavvio a freddo", expectedSha256, sha256Hex(bytes2))
      assertArrayEquals("byte integri dopo riavvio a freddo", bytes1, bytes2)

      // ── Primo rilascio: pulisce file fisico e indice, conserva usage_events e ricevuta (spent=true, released=true) ──
      val release1 = withContext(Dispatchers.IO) {
        callGate(gate, AiAssistImageEdit.MethodRelease, """{"protocol":5,"opId":"$opId"}""")
      }
      assertNull("primo rilascio senza errore: $release1", release1["error"])
      assertEquals("1", release1["released"]?.toString())

      withContext(Dispatchers.IO) {
        assertFalse("il primo rilascio elimina il file fisico", physicalFile.exists())
        assertNull("il primo rilascio rimuove la voce da assist_results", db2!!.assistResults().get(resultId))
        val usageAfterRelease = db2!!.usageEvents().observeSince(0L).first()
        assertEquals("usage_events conservato dopo il rilascio", 1, usageAfterRelease.size)
        val recAfterRelease = db2!!.imageEdits().receipt(receiptKey)
        assertNotNull("ricevuta conservata dopo il rilascio", recAfterRelease)
        assertTrue("ricevuta resta spent=true", recAfterRelease!!.spent)
        assertTrue("ricevuta segnata released=true", recAfterRelease.released)
      }

      // ── Secondo rilascio (idempotente / doppio): risponde pulitamente senza errori ──
      val release2 = withContext(Dispatchers.IO) {
        callGate(gate, AiAssistImageEdit.MethodRelease, """{"protocol":5,"opId":"$opId"}""")
      }
      assertNull("secondo rilascio idempotente senza errore: $release2", release2["error"])
      assertEquals("0", release2["released"]?.toString())

      // ── Dopo il rilascio: ne' openFile ne' image_edit_status riconsegnano piu' la copia ──
      ShadowBinder.setCallingUid(UID_GALLERY)
      val openErr = runCatching { resultProvider.openFile(Uri.parse(resultUri), "r") }.exceptionOrNull()
      assertTrue("openFile dopo rilascio deve fallire con FileNotFoundException: $openErr", openErr is FileNotFoundException)

      val statusAfterRelease = withContext(Dispatchers.IO) {
        callGate(gate, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
      }
      assertNull("image_edit_status dopo rilascio non riconsegna piu' done: $statusAfterRelease", statusAfterRelease["done"])
      assertEquals(
        AiAssistError.ResultGone,
        (statusAfterRelease["failure"] as? JsonObject)?.get("error")?.let { (it as JsonPrimitive).content },
      )
    } finally {
      runBlocking { preferenze.clearPhotoEditModel(); preferenze.setSpendCapDailyRequests(null) }
      db1?.close()
      db2?.close()
      server.close()
      scope.cancel()
      workerPool.shutdownNow()
      resultsDir.deleteRecursively()
      inputsDir.deleteRecursively()
      tmpDir.deleteRecursively()
    }
  }

  // ── Helper 50 MP, metadati e provider Android ──────────────────────────────────────────────────────────────

  private fun buildSynthetic50MpJpegWithMetadata(dir: File): ByteArray {
    val bmp = Bitmap.createBitmap(8_000, 6_250, Bitmap.Config.RGB_565)
    val tempJpeg = File(dir, "synthetic-50mp-${UUID.randomUUID()}.jpg")
    try {
      val canvas = Canvas(bmp)
      val paint = Paint()
      // Cielo blu nella meta' superiore
      paint.color = Color.rgb(30, 110, 220)
      canvas.drawRect(0f, 0f, 8_000f, 3_125f, paint)
      // Prato verde scuro nella meta' inferiore
      paint.color = Color.rgb(45, 130, 55)
      canvas.drawRect(0f, 3_125f, 8_000f, 6_250f, paint)
      // Elemento centrale (zona che verra' mascherata) in rosso
      paint.color = Color.rgb(210, 45, 45)
      canvas.drawRect(3_000f, 2_300f, 5_000f, 3_950f, paint)
      // Sole giallo fuori maschera
      paint.color = Color.rgb(250, 210, 40)
      canvas.drawCircle(6_800f, 1_100f, 450f, paint)

      tempJpeg.outputStream().use { out ->
        check(bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)) { "compressione JPEG 50 MP fallita" }
      }
    } finally {
      bmp.recycle()
    }

    val exif = ExifInterface(tempJpeg.absolutePath)
    exif.setAttribute(ExifInterface.TAG_MAKE, SENTINEL_MAKE)
    exif.setAttribute(ExifInterface.TAG_MODEL, SENTINEL_MODEL)
    exif.setAttribute(ExifInterface.TAG_USER_COMMENT, SENTINEL_EXIF_COMMENT)
    exif.setAttribute(ExifInterface.TAG_DATETIME, "2026:12:20 14:30:00")
    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "43/1,46/1,1056/100")
    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "11/1,15/1,2088/100")
    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
    exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
    exif.saveAttributes()

    val withExif = tempJpeg.readBytes()
    tempJpeg.delete()
    return injectJpegXmpSegment(withExif)
  }

  private fun injectJpegXmpSegment(jpeg: ByteArray): ByteArray {
    require(jpeg.size >= 2 && (jpeg[0].toInt() and 0xFF) == 0xFF && (jpeg[1].toInt() and 0xFF) == 0xD8) { "non e' un JPEG" }
    val xmpXml = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmp:CreatorTool="$SENTINEL_XMP" xmp:Note="$SENTINEL_LOCATION"/></rdf:RDF></x:xmpmeta>"""
    val payload = (XMP_HEADER + "\u0000").toByteArray(Charsets.ISO_8859_1) + xmpXml.toByteArray(Charsets.UTF_8)
    val segLen = payload.size + 2
    val out = ByteArrayOutputStream(jpeg.size + 4 + payload.size)
    out.write(0xFF)
    out.write(0xD8)
    out.write(0xFF)
    out.write(0xE1)
    out.write((segLen ushr 8) and 0xFF)
    out.write(segLen and 0xFF)
    out.write(payload)
    out.write(jpeg, 2, jpeg.size - 2)
    return out.toByteArray()
  }

  private fun buildSyntheticMaskPng(width: Int, height: Int): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
      val canvas = Canvas(bmp)
      canvas.drawColor(Color.BLACK)
      val white = Paint().apply { color = Color.WHITE }
      // Zona centrale 320x250 su 1600x1250 (corrisponde alla zona rossa della foto 8000x6250)
      canvas.drawRect(640f, 500f, 960f, 750f, white)
      val out = ByteArrayOutputStream()
      check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) { "compressione maschera PNG fallita" }
      return out.toByteArray()
    } finally {
      bmp.recycle()
    }
  }

  private fun decodeBounds(bytes: ByteArray): Pair<Int, Int> {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    assertTrue("dimensioni immagine valide: ${opts.outWidth}x${opts.outHeight}", opts.outWidth > 0 && opts.outHeight > 0)
    return opts.outWidth to opts.outHeight
  }

  private fun assertZeroMetadata(label: String, bytes: ByteArray) {
    val exif = ExifInterface(ByteArrayInputStream(bytes))
    assertNull("$label: TAG_MAKE assente", exif.getAttribute(ExifInterface.TAG_MAKE))
    assertNull("$label: TAG_MODEL assente", exif.getAttribute(ExifInterface.TAG_MODEL))
    assertNull("$label: TAG_USER_COMMENT assente", exif.getAttribute(ExifInterface.TAG_USER_COMMENT))
    assertNull("$label: TAG_DATETIME assente", exif.getAttribute(ExifInterface.TAG_DATETIME))
    assertNull("$label: TAG_GPS_LATITUDE assente", exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    assertNull("$label: TAG_GPS_LONGITUDE assente", exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
    assertFalse("$label: coordinate GPS assenti", @Suppress("DEPRECATION") exif.getLatLong(FloatArray(2)))
    assertFalse("$label: TAG_XMP assente", exif.hasAttribute(ExifInterface.TAG_XMP))

    val raw = String(bytes, Charsets.ISO_8859_1)
    for (needle in listOf(
      "Exif\u0000\u0000",
      SENTINEL_MAKE,
      SENTINEL_MODEL,
      SENTINEL_EXIF_COMMENT,
      XMP_HEADER,
      "xmpmeta",
      SENTINEL_XMP,
      SENTINEL_LOCATION,
      "GPSLatitude",
    )) {
      assertFalse("$label: nessun marker/stringa '$needle' nei byte grezzi", needle in raw)
    }

    // Se e' un JPEG, verifica anche a livello di segmenti che non esista nessun segmento APP1 (0xFF 0xE1).
    if (bytes.size >= 4 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xD8) {
      var i = 2
      while (i + 4 <= bytes.size) {
        if ((bytes[i].toInt() and 0xFF) != 0xFF) break
        var marker = bytes[i + 1].toInt() and 0xFF
        while (marker == 0xFF && i + 2 < bytes.size) { i++; marker = bytes[i + 1].toInt() and 0xFF }
        if (marker == 0xD9 || marker == 0xDA) break
        if (marker == 0xD8 || marker in 0xD0..0xD7 || marker == 0x01) { i += 2; continue }
        assertFalse("$label: nessun segmento JPEG APP1 (EXIF/XMP) consentito", marker == 0xE1)
        val size = ((bytes[i + 2].toInt() and 0xFF) shl 8) or (bytes[i + 3].toInt() and 0xFF)
        if (size < 2) break
        i += 2 + size
      }
    }
  }

  private fun usedJavaBytes(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
  private fun mib(bytes: Long): String = "%.1f".format(bytes / (1024.0 * 1024.0))

  private fun setValidatedNetwork() {
    val cm = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
    shadowOf(cm).setDefaultNetworkActive(true)
    val caps = ShadowNetworkCapabilities.newInstance()
    listOf(
      NetworkCapabilities.NET_CAPABILITY_INTERNET,
      NetworkCapabilities.NET_CAPABILITY_VALIDATED,
      NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED,
      NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING,
    ).forEach { shadowOf(caps).addCapability(it) }
    shadowOf(cm).setNetworkCapabilities(requireNotNull(cm.activeNetwork), caps)
  }

  private fun registerPackage(pkg: String, uid: Int) {
    val pm = shadowOf(app.packageManager)
    val pkgInfo = PackageInfo().apply {
      packageName = pkg
      applicationInfo = ApplicationInfo().apply {
        packageName = pkg
        this.uid = uid
      }
    }
    pm.installPackage(pkgInfo)
    pm.setPackagesForUid(uid, pkg)
  }

  private fun registerAttachProvider(pkg: String) {
    val authority = "$pkg.ai.attach"
    val info = ProviderInfo().apply {
      this.authority = authority
      name = AttachFileProvider::class.java.name
      packageName = pkg
      exported = true
    }
    Robolectric.buildContentProvider(AttachFileProvider::class.java).create(info).get()
    val pm = shadowOf(app.packageManager)
    val pkgInfo = app.packageManager.getPackageInfo(pkg, 0)
    pkgInfo.providers = arrayOf(info)
    pm.installPackage(pkgInfo)
  }

  private fun buildGateProvider(): FotoGate = Robolectric.buildContentProvider(FotoGate::class.java).create(
    ProviderInfo().apply {
      authority = "${app.packageName}.ai.assist.riavvio.${UUID.randomUUID()}"
      name = FotoGate::class.java.name
      packageName = app.packageName
      exported = true
    },
  ).get()

  private fun buildResultProvider(): TestResultProvider = Robolectric.buildContentProvider(TestResultProvider::class.java).create(
    ProviderInfo().apply {
      authority = AiAssistResults.authority(app)
      name = TestResultProvider::class.java.name
      packageName = app.packageName
      exported = false
      grantUriPermissions = true
    },
  ).get()

  private fun callGate(gate: FotoGate, method: String, json: String): JsonObject =
    Json.parseToJsonElement(gate.call(method, null, Bundle().apply { putString("json", json) })!!.getString("json")!!).jsonObject

  private fun readFromProvider(provider: AiAssistResultProvider, uri: Uri): ByteArray =
    provider.openFile(uri, "r").use { pfd -> ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() } }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  class TestResultProvider : AiAssistResultProvider() {
    override fun registry(): AiAssistResultRegistry = activeRegistry ?: throw FileNotFoundException(AiAssistError.ResultGone)
    companion object {
      @Volatile var activeRegistry: AiAssistResultRegistry? = null
    }
  }

  class AttachFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
      val f = files[uri.toString()] ?: throw FileNotFoundException("file assente")
      return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = "image/png"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    companion object {
      val files = java.util.concurrent.ConcurrentHashMap<String, File>()
    }
  }

  private companion object {
    const val UID_GALLERY = 10_300
    const val MAX_16_MP = 16_000_000L
    const val MAX_20_MIB = 20 * 1024 * 1024
    const val MAX_4_MIB = 4 * 1024 * 1024
    const val EDITED_COLOR = 0xFF22AA66.toInt()
    const val SENTINEL_MAKE = "SENTINELLA-CAMERA"
    const val SENTINEL_MODEL = "SENTINELLA-50MP"
    const val SENTINEL_EXIF_COMMENT = "EXIF-SENTINELLA-PRIVATA"
    const val SENTINEL_XMP = "XMP-SENTINELLA-PRIVATA"
    const val SENTINEL_LOCATION = "Firenze-Sentinella"
    const val XMP_HEADER = "http://ns.adobe.com/xap/1.0/"
  }
}
