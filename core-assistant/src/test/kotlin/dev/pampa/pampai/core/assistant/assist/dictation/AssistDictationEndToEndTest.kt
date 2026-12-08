package dev.pampa.pampai.core.assistant.assist.dictation

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistLimits
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanup
import dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4c · Dettatura end-to-end (`dictate`, `dictate_status`, `dictate_cancel`) su `AiAssistHost` protocollo 5:
 * fasi complete, cancellazione audio, annullamento a meta', degradazione senza STT / con FreeOnly, audio > 5 min e
 * silenzio, pulizia fallita -> raw, idempotenza `opId` dopo riavvio, R7-C4 fail-closed, pulizia 24h e `cleanTemps()`,
 * tetto giornaliero AI-06, formati/estensione `.wav` Groq, failover 429 e `SpendFence`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistDictationEndToEndTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val tempDirs = mutableListOf<File>()
  private val hosts = mutableListOf<AiAssistHost>()

  @After fun close() {
    hosts.forEach { it.cancelAll() }
    DictationGate.current = null
    scope.cancel()
    db.close()
    tempDirs.forEach { it.deleteRecursively() }
  }

  class DictationGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(KEYBOARD)
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = "Fluid Keyboard"

    companion object {
      @Volatile var current: AiAssistHost? = null
    }
  }

  private class FakeAudioReader : AiAssistFileReader {
    val files = ConcurrentHashMap<String, ByteArray>()
    val opened = AtomicInteger()
    @Volatile var slowReadLatch: CountDownLatch? = null
    @Volatile var readStartedLatch: CountDownLatch? = null

    fun put(name: String, bytes: ByteArray): String {
      val uri = "content://$KEYBOARD_ATTACH/f/$name"
      files[uri] = bytes
      return uri
    }

    override fun providerOwner(authority: String): String? = if (authority == KEYBOARD_ATTACH) KEYBOARD else null

    override fun open(uri: String): AiAssistIncoming {
      opened.incrementAndGet()
      val bytes = files[uri] ?: throw FileNotFoundException("indirizzo audio finto sconosciuto")
      val base = ByteArrayInputStream(bytes)
      val gate = slowReadLatch
      val started = readStartedLatch
      val input = if (gate == null) base else object : InputStream() {
        private var blockedOnce = false
        override fun read(): Int = base.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (!blockedOnce) {
            blockedOnce = true
            started?.countDown()
            gate.await(15, TimeUnit.SECONDS)
          }
          return base.read(b, off, minOf(len, 64))
        }
      }
      return object : AiAssistIncoming {
        override val stream: InputStream = input
        override fun checkError() = Unit
        override fun close() = input.close()
      }
    }
  }

  private data class SttCall(val fileName: String, val mime: String, val options: TranscribeOptions)

  private class FakeSttProvider(
    val id: ProviderId = ProviderId.GROQ,
    val sttModel: String? = "whisper-large-v3-turbo",
    val catalogue: ModelCatalogue? = null,
  ) {
    val calls = CopyOnWriteArrayList<SttCall>()
    @Volatile var handler: suspend (File, String, TranscribeOptions) -> Transcript = { _, _, opts ->
      Transcript("ehm allora domani andiamo a Pisa", language = opts.language ?: "it")
    }

    val provider: ChatProvider = mockk<ChatProvider>().also { p ->
      every { p.id } returns id
      coEvery { p.transcribe(any(), any(), any()) } coAnswers {
        val file = firstArg<File>()
        val mime = secondArg<String>()
        val opts = thirdArg<TranscribeOptions>()
        calls += SttCall(file.name, mime, opts)
        handler(file, mime, opts)
      }
    }

    val ready = ReadyProvider(provider, "chat-finto", sttModel, "router-finto", catalogue = catalogue)
  }

  private inner class DictationKit(
    val sttProviders: () -> List<ReadyProvider>,
    val settings: () -> AiSettings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) },
    val catalogue: suspend (ProviderId) -> ModelCatalogue? = { null },
    val now: AtomicLong = AtomicLong(T0),
    val receiptsReady: AtomicBoolean = AtomicBoolean(true),
    val receiptsDb: () -> PampaiDatabase = { db },
    val budgets: RuntimeBudgetCoordinator? = null,
    val dataUsable: () -> Boolean = { true },
  ) {
    val tempsDir = File(Files.createTempDirectory("assist-dict").toFile(), PampaiAssistAudioTemps.DIR).also { tempDirs += it.parentFile!! }
    val temps = PampaiAssistAudioTemps(tempsDir)
    val receipts = PampaiAssistDictationReceipts(
      database = receiptsDb,
      ready = { receiptsReady.get() },
      awaitReady = { receiptsReady.get() },
    )
    val freeOnly = FreeOnlyGuard(settings = { settings() }, catalogue = catalogue, clock = { now.get() })
    val coordinator = budgets ?: RuntimeBudgetCoordinator(BudgetLedger(db), db, freeOnly, clock = { now.get() })
    val model = FakeModel(ProviderId.GROQ).apply {
      stream = { listOf(FakeModel.text("Domani andiamo a Pisa."), FakeModel.finish()) }
    }
    val exec = ExecutorKit(context, db, scope, model = model, budgets = coordinator, clock = { now.get() })
    val transcriber = PampaiAssistTranscriber(
      providers = { sttProviders() },
      settings = { settings() },
      freeOnly = freeOnly,
      budgets = coordinator,
      dataUsable = dataUsable,
    )
    val reader = FakeAudioReader()
    val chatStore = AssistChatStore({ db })
    val history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})

    fun buildHost(): Pair<AiAssistHost, DictationGate> {
      val host = PampaiAssistHosting.build(
        context = context,
        executor = exec.executor,
        history = history,
        ready = { ReadyState(true) },
        devBuild = true,
        wallClock = { now.get() },
        texts = AiAssistTextChats(chatStore),
        dictation = AiAssistDictationHost(transcriber, reader, temps, receipts),
      )
      hosts += host
      host.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
      DictationGate.current = host
      val info = ProviderInfo().apply {
        authority = "${context.packageName}.ai.assist.dict-${UUID.randomUUID()}"
        name = DictationGate::class.java.name
        packageName = context.packageName
        exported = true
      }
      val provider = Robolectric.buildContentProvider(DictationGate::class.java).create(info).get()
      return host to provider
    }

    val pair = buildHost()
    val host: AiAssistHost = pair.first
    val provider: DictationGate = pair.second

    fun call(method: String, json: String, p: DictationGate = provider): JsonObject {
      val out = p.call(method, null, Bundle().apply { putString("json", json) })
      return Json.parseToJsonElement(out.getString("json")!!).jsonObject
    }

    fun dictateAudio(
      uri: String,
      size: Long,
      mime: String = AiAssistDictation.Wav,
      language: String = "it",
      style: String = AiAssistDictation.StyleClean,
      vocabulary: List<String> = emptyList(),
      opId: String = AiAssistDictation.newOpId(),
      p: DictationGate = provider,
    ): JsonObject {
      val vocab = vocabulary.joinToString(",") { "\"$it\"" }
      return call(
        "dictate",
        """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"$language","style":"$style","vocabulary":[$vocab],"audio":{"uri":"$uri","mime":"$mime","size":$size}}}""",
        p,
      )
    }

    fun dictateText(
      text: String,
      language: String = "it",
      style: String = AiAssistDictation.StyleClean,
      opId: String = AiAssistDictation.newOpId(),
      p: DictationGate = provider,
    ): JsonObject = call(
      "dictate",
      """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"$language","style":"$style","text":"$text"}}""",
      p,
    )

    fun events(requestId: String, p: DictationGate = provider): List<JsonObject> {
      val seen = ArrayList<JsonObject>()
      val deadline = System.currentTimeMillis() + 20_000
      var after = 0L
      while (System.currentTimeMillis() < deadline) {
        val poll = call("assist_poll", """{"requestId":"$requestId","after":$after}""", p)
        val batch = (poll["events"] as JsonArray).map { it.jsonObject }
        seen += batch
        batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
        if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
        Thread.sleep(20)
      }
      error("dettatura non finita: $seen")
    }
  }

  private fun voicedWav(samples: Int = 1_600): ByteArray {
    val dataBytes = samples * 2L
    val out = ByteArray(AiAssistDictation.WavHeaderBytes + dataBytes.toInt())
    System.arraycopy(AiAssistDictation.wavHeader(dataBytes), 0, out, 0, AiAssistDictation.WavHeaderBytes)
    for (i in 0 until samples) {
      val sample = if (i % 2 == 0) 2000 else -2000
      out[AiAssistDictation.WavHeaderBytes + i * 2] = (sample and 0xFF).toByte()
      out[AiAssistDictation.WavHeaderBytes + i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
    }
    return out
  }

  private fun silentWav(samples: Int = 1_600): ByteArray {
    val dataBytes = samples * 2L
    val out = ByteArray(AiAssistDictation.WavHeaderBytes + dataBytes.toInt())
    System.arraycopy(AiAssistDictation.wavHeader(dataBytes), 0, out, 0, AiAssistDictation.WavHeaderBytes)
    return out
  }

  private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content

  @Test
  fun wavDictateFlowsRawToClean() = runBlocking {
    val stt = FakeSttProvider(ProviderId.GROQ).apply {
      handler = { _, _, _ -> Transcript("ehm allora domani andiamo a Pisa", language = "it") }
    }
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    val wav = voicedWav()
    val uri = k.reader.put("voce.wav", wav)
    val opId = AiAssistDictation.newOpId()

    val start = k.dictateAudio(uri, wav.size.toLong(), language = "auto", vocabulary = listOf("PampAI", "Lucca"), opId = opId)
    val reqId = start.str("requestId") ?: error("rifiutata: $start")
    val evs = k.events(reqId)

    val phases = evs.filter { it.str("type") == "phase" }.map { it.str("state") }
    assertEquals(listOf("accepted", "receiving", "transcribing", "cleaning"), phases)
    val audioStates = evs.filter { it.str("type") == "audio" }.map { it.str("state") }
    assertEquals(listOf("received", "deleted"), audioStates)
    assertTrue("evento raw presente", evs.any { it.str("type") == "raw" && it.str("text") == "ehm allora domani andiamo a Pisa" })
    val done = evs.last()
    assertEquals("done", done.str("type"))
    assertEquals(AiAssistDictation.OutcomeClean, done.str("outcome"))
    assertEquals("Domani andiamo a Pisa.", done.str("text"))
    assertEquals("it", done.str("textLang"))

    // Hint passato al provider STT e file temp .wav cancellato.
    val sttCall = stt.calls.single()
    assertTrue("temp finisce in .wav: ${sttCall.fileName}", sttCall.fileName.endsWith(".wav"))
    assertEquals("PampAI, Lucca", sttCall.options.prompt)
    assertTrue("nessun file audio residuo", k.tempsDir.listFiles().orEmpty().isEmpty())

    // Ricevuta senza contenuto salvata in Room v12; zero usage_events; tentativi in aria_attempts.
    // `AiAssistHost.finish` aggiorna la ricevuta subito dopo aver emesso `done`: attende la scrittura finale.
    val receiptDeadline = System.currentTimeMillis() + 3_000L
    var saved = db.dictationReceipts().all()
    while (System.currentTimeMillis() < receiptDeadline && saved.singleOrNull()?.finished != true) {
      kotlinx.coroutines.delay(20)
      saved = db.dictationReceipts().all()
    }
    assertEquals(1, saved.size)
    assertTrue(saved.single().accepted && saved.single().finished && saved.single().spent)
    assertEquals(AiAssistDictation.OutcomeClean, saved.single().outcome)
    assertFalse("toString redatto", saved.single().toString().contains(saved.single().key))
    assertEquals("zero usage_events con history none", 0, db.usageEvents().observeSince(0L).first().size)
    assertTrue("tentativo STT in aria_attempts", db.durable().attempts(0L, Long.MAX_VALUE).any { it.purpose == "dictate" })
  }

  @Test
  fun cancelMidTransferDeletesAudio() = runBlocking {
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    val wav = voicedWav()
    val uri = k.reader.put("lento.wav", wav)
    val readStarted = CountDownLatch(1)
    val releaseRead = CountDownLatch(1)
    k.reader.readStartedLatch = readStarted
    k.reader.slowReadLatch = releaseRead
    val opId = AiAssistDictation.newOpId()

    val start = k.dictateAudio(uri, wav.size.toLong(), opId = opId)
    val reqId = start.str("requestId")!!
    assertTrue("lettura audio partita", readStarted.await(5, TimeUnit.SECONDS))

    val cancelled = k.call("dictate_cancel", """{"opId":"$opId"}""")
    assertEquals("true", cancelled.str("cancelled"))
    assertEquals("true", cancelled.str("accepted"))
    releaseRead.countDown()

    val evs = k.events(reqId)
    assertEquals("failed", evs.last().str("type"))
    assertEquals(AiAssistError.Cancelled, evs.last().str("code"))
    assertEquals("STT mai chiamato", 0, stt.calls.size)
    // Su Windows il finally di receiveAudio chiude FileOutputStream e cancella il file un istante dopo finished=true.
    val deadline = System.currentTimeMillis() + 5_000
    while (k.tempsDir.listFiles().orEmpty().isNotEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20)
    assertTrue("audio cancellato", k.tempsDir.listFiles().orEmpty().isEmpty())
    assertTrue("nessuna cronologia salvata", db.assistHistory().listAll().isEmpty())
  }

  @Test
  fun cancelMidTranscribeStopsStt() = runBlocking {
    val sttEntered = CountDownLatch(1)
    val sttCancelled = AtomicBoolean(false)
    val stt = FakeSttProvider(ProviderId.GROQ).apply {
      handler = { _, _, _ ->
        sttEntered.countDown()
        try {
          awaitCancellation()
        } finally {
          sttCancelled.set(true)
        }
      }
    }
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    val wav = voicedWav()
    val uri = k.reader.put("lungo.wav", wav)
    val opId = AiAssistDictation.newOpId()

    val start = k.dictateAudio(uri, wav.size.toLong(), opId = opId)
    val reqId = start.str("requestId")!!
    assertTrue("trascrizione partita", sttEntered.await(5, TimeUnit.SECONDS))

    k.call("dictate_cancel", """{"opId":"$opId"}""")
    val evs = k.events(reqId)
    assertEquals("failed", evs.last().str("type"))
    assertEquals(AiAssistError.Cancelled, evs.last().str("code"))
    val deadline = System.currentTimeMillis() + 5_000
    while (!sttCancelled.get() && System.currentTimeMillis() < deadline) Thread.sleep(20)
    assertTrue("provider STT cancellato cooperativamente", sttCancelled.get())
    assertTrue("audio eliminato", k.tempsDir.listFiles().orEmpty().isEmpty())
    assertEquals("pulizia mai chiamata", 0, k.model.requests.size)
  }

  @Test
  fun noSttFallsBackToTextOnly() {
    val k = DictationKit(sttProviders = { emptyList() })
    val scope = k.call("assist_scope", """{"protocol":5}""")
    val dictate = scope["dictate"]?.jsonObject
    assertNotNull(scope.toString(), dictate)
    assertFalse("audio falso senza STT", dictate!!["audio"]!!.jsonPrimitive.boolean)
    assertTrue("strada solo testo attiva", dictate["text"]!!.jsonPrimitive.boolean)

    val wav = voicedWav()
    val uri = k.reader.put("no-stt.wav", wav)
    val refused = k.dictateAudio(uri, wav.size.toLong())
    assertEquals(AiAssistError.NotReady, refused.str("error"))
    assertEquals("URI mai aperto", 0, k.reader.opened.get())

    // Strada solo testo funziona!
    val ok = k.dictateText("ehm allora ciao a tutti")
    val reqId = ok.str("requestId") ?: error("solo testo rifiutato: $ok")
    val evs = k.events(reqId)
    assertEquals("done", evs.last().str("type"))
    assertEquals(AiAssistDictation.OutcomeClean, evs.last().str("outcome"))
  }

  @Test
  fun freeOnlyPaidSttBlocksAudio() {
    // OpenRouter whisper a pagamento marcato erroneamente free=true nel catalogo R32: FreeOnlyGuard deve bloccarlo!
    val paidCat = ModelCatalogue(
      chat = emptyList(),
      stt = listOf(ModelInfo("openai/whisper-large-v3", "Whisper", kind = ModelKind.STT, free = true, pricePromptPerM = 0.0, priceCompletionPerM = 0.0)),
    )
    val paidOr = FakeSttProvider(ProviderId.OPENROUTER, sttModel = "openai/whisper-large-v3", catalogue = paidCat)
    val k = DictationKit(
      sttProviders = { listOf(paidOr.ready) },
      settings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true)) },
      catalogue = { paidCat },
    )
    assertNull("capabilities null con solo STT a pagamento e freeOnly", k.transcriber.capabilities(AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)))
    val scope = k.call("assist_scope", """{"protocol":5}""")
    assertFalse(scope["dictate"]!!.jsonObject["audio"]!!.jsonPrimitive.boolean)
    assertTrue(scope["dictate"]!!.jsonObject["text"]!!.jsonPrimitive.boolean)

    val wav = voicedWav()
    val uri = k.reader.put("paid.wav", wav)
    assertEquals(AiAssistError.NotReady, k.dictateAudio(uri, wav.size.toLong()).str("error"))
    assertEquals(0, k.reader.opened.get())
    assertEquals(0, paidOr.calls.size)
  }

  @Test
  fun overFiveMinAndSilentWav() {
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) })

    // 1. > 5 minuti -> audio_too_long prima di trascrivere
    val uriBig = k.reader.put("big.wav", voicedWav())
    val tooLong = k.dictateAudio(uriBig, AiAssistDictation.MaxWavBytes + 2L)
    assertEquals(AiAssistError.AudioTooLong, tooLong.str("error"))
    assertEquals(0, stt.calls.size)

    // 2. WAV silenzioso -> no_speech senza chiamare rete
    val silent = silentWav()
    val uriSilent = k.reader.put("silent.wav", silent)
    val startSilent = k.dictateAudio(uriSilent, silent.size.toLong())
    val evsSilent = k.events(startSilent.str("requestId")!!)
    assertEquals("failed", evsSilent.last().str("type"))
    assertEquals(AiAssistError.NoSpeech, evsSilent.last().str("code"))
    assertEquals("silenzio non tocca STT", 0, stt.calls.size)
    assertTrue("audio silenzioso eliminato", k.tempsDir.listFiles().orEmpty().isEmpty())

    // 3. Testo vuoto da STT -> no_speech
    stt.handler = { _, _, _ -> Transcript("   ", language = "it") }
    val wav = voicedWav()
    val uriBlank = k.reader.put("blank.wav", wav)
    val startBlank = k.dictateAudio(uriBlank, wav.size.toLong())
    val evsBlank = k.events(startBlank.str("requestId")!!)
    assertEquals(AiAssistError.NoSpeech, evsBlank.last().str("code"))
  }

  @Test
  fun cleanFailureReturnsRaw() {
    val stt = FakeSttProvider(ProviderId.GROQ).apply {
      handler = { _, _, _ -> Transcript("testo grezzo da tenere", language = "it") }
    }
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    k.model.stream = { throw AiError.Server(500, "errore pulizia") }
    val wav = voicedWav()
    val uri = k.reader.put("raw.wav", wav)

    val start = k.dictateAudio(uri, wav.size.toLong())
    val evs = k.events(start.str("requestId")!!)
    val done = evs.last()
    assertEquals("done", done.str("type"))
    assertEquals(AiAssistDictation.OutcomeRaw, done.str("outcome"))
    assertEquals("testo grezzo da tenere", done.str("text"))
  }

  @Test
  fun opIdIdempotentAfterRestart() {
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    val wav = voicedWav()
    val uri = k.reader.put("idem.wav", wav)
    val opId = AiAssistDictation.newOpId()

    val first = k.dictateAudio(uri, wav.size.toLong(), opId = opId)
    val evs = k.events(first.str("requestId")!!)
    assertEquals("done", evs.last().str("type"))
    assertEquals(1, stt.calls.size)
    assertEquals(1, k.model.requests.size)
    // Sol #12: attende il commit della ricevuta finale (scritta da AiAssistHost.finish dopo l'evento done).
    val deadline = System.currentTimeMillis() + 5_000
    while (k.receipts.all().none { it.finished && it.outcome == AiAssistDictation.OutcomeClean } && System.currentTimeMillis() < deadline) {
      Thread.sleep(15)
    }
    assertTrue("ricevuta finale clean committata", k.receipts.all().any { it.finished && it.outcome == AiAssistDictation.OutcomeClean })

    // Ricostruisce un nuovo host sullo stesso DB (simula riavvio processo).
    val (_, restartedProvider) = k.buildHost()
    val dup = k.dictateAudio(uri, wav.size.toLong(), opId = opId, p = restartedProvider)
    assertEquals("true", dup.str("duplicate"))
    assertEquals("clean", dup["status"]?.jsonObject?.str("outcome"))
    assertEquals("nessuna seconda chiamata STT", 1, stt.calls.size)
    assertEquals("nessuna seconda chiamata modello", 1, k.model.requests.size)
  }

  @Test
  fun receiptFailClosedBlocksNet() {
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    // 1. DataStartup non usabile -> get/put lanciano, dictate rifiuta Failed prima di aprire URI o rete!
    k.receiptsReady.set(false)
    assertThrows(IllegalStateException::class.java) { k.receipts.get("abc") }
    assertThrows(IllegalStateException::class.java) {
      k.receipts.put(AiAssistDictationReceipt("abc", T0, accepted = true, finished = false))
    }
    val wav = voicedWav()
    val uri = k.reader.put("failclosed.wav", wav)
    val refused = k.dictateAudio(uri, wav.size.toLong())
    assertEquals(AiAssistError.Failed, refused.str("error"))
    assertEquals("URI mai aperto", 0, k.reader.opened.get())
    assertEquals("STT mai chiamato", 0, stt.calls.size)

    // 2. Room che lancia -> fail-closed anche con ready=true
    val brokenReceipts = PampaiAssistDictationReceipts(database = { throw IllegalStateException("room rotto") })
    assertThrows(IllegalStateException::class.java) { brokenReceipts.get("abc") }
    assertThrows(IllegalStateException::class.java) {
      brokenReceipts.put(AiAssistDictationReceipt("abc", T0, accepted = true, finished = false))
    }
  }

  @Test
  fun cleanupReceiptsAndStartupTemps() = runBlocking {
    val now = AtomicLong(T0)
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) }, now = now)
    val oldKey = "aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000aaaa0000"
    val freshKey = "bbbb0000bbbb0000bbbb0000bbbb0000bbbb0000bbbb0000bbbb0000bbbb0000"
    val ttl = AiAssistLimits().dictateReceiptMillis
    k.receipts.put(AiAssistDictationReceipt(oldKey, T0 - ttl - 1_000L, accepted = true, finished = true, outcome = "clean", spent = true))
    k.receipts.put(AiAssistDictationReceipt(freshKey, T0 - 1_000L, accepted = true, finished = true, outcome = "clean", spent = true))

    val activeTemp = k.temps.newTemp().apply {
      writeBytes(voicedWav(100))
      setLastModified(T0)
    }
    assertTrue(activeTemp.name.endsWith(".wav"))
    assertTrue(activeTemp.isFile)

    val fileRoot = File(Files.createTempDirectory("assist-files-clean").toFile(), PampaiAssistFileStorage.ROOT).also { tempDirs += it.parentFile!! }
    val storage = PampaiAssistFileStorage(fileRoot, k.chatStore, clock = { now.get() })
    val cleanup = AssistFileCleanup({ k.host }, k.chatStore, storage, hostBuilt = { true }, audioTemps = k.temps, dictationReceipts = k.receipts, clock = { now.get() })

    // Worker giornaliero (startup = false): toglie ricevute > 24h, NON tocca temp audio attivo!
    cleanup.run(startup = false)
    assertNull("ricevuta vecchia rimossa", k.receipts.get(oldKey))
    assertNotNull("ricevuta recente tenuta", k.receipts.get(freshKey))
    assertTrue("temp attivo preservato con startup=false", activeTemp.isFile)

    // Avvio (startup = true): toglie anche residui temp audio!
    cleanup.run(startup = true)
    assertFalse("temp audio rimosso con startup=true", activeTemp.exists())
  }

  @Test
  fun spendCapBlocksSttBeforeNet() = runBlocking {
    val now = AtomicLong(T0)
    val ledger = BudgetLedger(db)
    val settingsStore = mockk<AiSettingsStore>().also { coEvery { it.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) }
    val freeOnly = FreeOnlyGuard(settingsStore)
    val budgets = RuntimeBudgetCoordinator(ledger, db, freeOnly, clock = { now.get() })
    val pampaiSettings = mockk<PampaiSettingsStore>(relaxed = true)
    val cap = SpendCapCoordinator(
      settings = pampaiSettings,
      budgets = budgets,
      durableDao = { db.durable() },
      clock = { now.get() },
      readPersistedCap = { 1 },
      writePersistedCap = {},
    )
    cap.setDailyRequestCap(1)

    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) }, now = now, budgets = budgets)
    val wav = voicedWav()
    // Prima dettatura consuma l'unica richiesta del tetto giornaliero (1 STT; la pulizia verra' bloccata dal cap -> raw).
    val u1 = k.reader.put("cap1.wav", wav)
    val s1 = k.dictateAudio(u1, wav.size.toLong())
    val e1 = k.events(s1.str("requestId")!!)
    assertEquals("done", e1.last().str("type"))
    assertEquals(1, stt.calls.size)
    assertEquals("zero usage_events", 0, db.usageEvents().observeSince(0L).first().size)
    assertTrue("tentativo STT in aria_attempts", db.durable().attempts(0L, Long.MAX_VALUE).any { it.purpose == "dictate" })

    // Seconda dettatura: tetto al 100% -> bloccata PRIMA della rete (limit_reached, 0 nuove chiamate STT)!
    val u2 = k.reader.put("cap2.wav", wav)
    val s2 = k.dictateAudio(u2, wav.size.toLong())
    val e2 = k.events(s2.str("requestId")!!)
    assertEquals("failed", e2.last().str("type"))
    assertEquals(AiAssistError.LimitReached, e2.last().str("code"))
    assertEquals("STT bloccato prima della rete", 1, stt.calls.size)
  }

  @Test
  fun groqWavFormatsFailoverAndFence() = runBlocking {
    val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
    // 1. Formati per provider
    assertEquals(listOf(AiAssistDictation.Wav), PampaiAssistTranscriber.formatsFor(ProviderId.GROQ))
    assertEquals(listOf(AiAssistDictation.Wav, "audio/ogg", "audio/flac", "audio/mp4", "audio/mpeg"), PampaiAssistTranscriber.formatsFor(ProviderId.GEMINI))
    assertEquals(listOf(AiAssistDictation.Wav, "audio/ogg", "audio/mp4", "audio/mpeg"), PampaiAssistTranscriber.formatsFor(ProviderId.OPENROUTER))

    val groq = FakeSttProvider(ProviderId.GROQ)
    val gemini = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash").apply {
      handler = { _, _, _ -> Transcript("da gemini di riserva", language = "it") }
    }
    val k = DictationKit(sttProviders = { listOf(groq.ready, gemini.ready) })
    assertEquals(listOf(AiAssistDictation.Wav), k.transcriber.capabilities(caller)?.formats)

    val audioFile = k.temps.newTemp().apply { writeBytes(voicedWav()) }
    assertTrue(audioFile.name.endsWith(".wav"))
    assertEquals(k.tempsDir.canonicalFile, audioFile.parentFile?.canonicalFile)

    // 2. Failover su 429 HTTP reale: Groq risponde 429 -> passa a Gemini e mette Groq in cooldown.
    groq.handler = { _, _, _ -> throw AiError.RateLimited(30.0, RateLimitInfo.EMPTY, message = "troppi 429 segreto") }
    val callWav = AiAssistTranscription("r1", caller, audioFile, AiAssistDictation.Wav, audioFile.length(), "it", emptyList(), "", 60_000L)
    val failover = k.transcriber.transcribe(callWav)
    assertEquals("da gemini di riserva", failover.text)
    assertEquals(1, groq.calls.size)
    assertEquals(1, gemini.calls.size)

    // 3. Con audio/ogg Groq viene saltato (solo WAV), va dritto a Gemini.
    val callOgg = AiAssistTranscription("r2", caller, audioFile, "audio/ogg", audioFile.length(), "it", emptyList(), "", 60_000L)
    assertEquals("da gemini di riserva", k.transcriber.transcribe(callOgg).text)
    assertEquals("Groq saltato per ogg", 1, groq.calls.size)
    assertEquals(2, gemini.calls.size)

    // 4. SpendFence su errore a spesa incerta (Timeout / Network): NON riprova il secondo provider!
    val firstNet = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash").apply {
      handler = { _, _, _ -> throw AiError.Timeout("timeout-segreto-rete") }
    }
    val secondNet = FakeSttProvider(ProviderId.OPENROUTER, sttModel = "openai/whisper:free")
    val k2 = DictationKit(sttProviders = { listOf(firstNet.ready, secondNet.ready) })
    val errTimeout = try {
      k2.transcriber.transcribe(callWav)
      error("doveva fallire")
    } catch (e: AiAssistException) {
      e.error
    }
    assertEquals(AiAssistError.Timeout, errTimeout.code)
    assertFalse("mai e.message", errTimeout.toString().contains("timeout-segreto-rete"))
    assertEquals("SpendFence: secondo STT non chiamato", 0, secondNet.calls.size)

    // 5. BadRequest lingua non supportata -> LanguageUnsupported senza esporre e.message.
    firstNet.handler = { _, _, _ -> throw AiError.BadRequest(400, "Unsupported language: xx segreto") }
    val errLang = try {
      k2.transcriber.transcribe(callWav)
      error("doveva fallire")
    } catch (e: AiAssistException) {
      e.error
    }
    assertEquals(AiAssistError.LanguageUnsupported, errLang.code)
    assertFalse("mai e.message", errLang.toString().contains("segreto"))
  }

  /** Sol #4: GeminiProvider reale su TinyHttpServer con HTTP 400 e cap residuo 1 invia ESATTAMENTE 1 POST (mai 2). */
  @Test
  fun gemini400WithCapOneSendsSinglePost() = runBlocking {
    val primaryPosts = AtomicInteger()
    val fallbackPosts = AtomicInteger()
    val server = dev.pampa.pampai.core.assistant.runtime.TinyHttpServer()
    server.handle("/models/gemini-3.5-transcribe:generateContent") { _, r ->
      primaryPosts.incrementAndGet()
      r.reply(400, """{"error":{"message":"model not found for key"}}""")
    }
    server.handle("/models/${dev.antigravity.fluidengine.ai.provider.GeminiProvider.FALLBACK_TRANSCRIBE_MODEL}:generateContent") { _, r ->
      fallbackPosts.incrementAndGet()
      r.reply(200, """{"candidates":[{"content":{"parts":[{"text":"mai chiamato"}]}}]}""")
    }
    try {
      val now = AtomicLong(T0)
      val ledger = BudgetLedger(db)
      val settingsStore = mockk<AiSettingsStore>().also { coEvery { it.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) }
      val freeOnly = FreeOnlyGuard(settingsStore)
      val budgets = RuntimeBudgetCoordinator(ledger, db, freeOnly, clock = { now.get() })
      val cap = SpendCapCoordinator(
        settings = mockk(relaxed = true),
        budgets = budgets,
        durableDao = { db.durable() },
        clock = { now.get() },
        readPersistedCap = { 1 },
        writePersistedCap = {},
      )
      cap.setDailyRequestCap(1)

      val realGemini = dev.antigravity.fluidengine.ai.provider.GeminiProvider(
        http = dev.antigravity.fluidengine.ai.net.AiHttp("test-agent"),
        apiKey = "chiave-di-prova-gemini",
        baseUrl = server.base,
      )
      val ready = ReadyProvider(
        provider = realGemini,
        chatModel = "gemini-3.6-flash",
        sttModel = "gemini-3.5-transcribe",
        classifierModel = "gemini-3.6-flash",
      )
      val k = DictationKit(sttProviders = { listOf(ready) }, now = now, budgets = budgets)
      val audioFile = k.temps.newTemp().apply { writeBytes(voicedWav()) }
      val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
      val call = AiAssistTranscription("r-gem", caller, audioFile, AiAssistDictation.Wav, audioFile.length(), "it", emptyList(), "", 30_000L)
      val err = try {
        k.transcriber.transcribe(call)
        error("doveva fallire per cap esaurito sul fallback")
      } catch (e: AiAssistException) {
        e.error
      }
      assertEquals("secondo POST bloccato dal cap AI-06", AiAssistError.LimitReached, err.code)
      assertEquals("esattamente 1 POST sul modello primario", 1, primaryPosts.get())
      assertEquals("0 POST sul modello di fallback", 0, fallbackPosts.get())

      // G2-06 (Opus N2): HTTP 200 con promptFeedback.blockReason (BadReason.BLOCKED) NON ripiega su fallback -> NoSpeech con 1 POST.
      val blockedPrimary = AtomicInteger()
      val blockedFallback = AtomicInteger()
      val serverBlocked = dev.pampa.pampai.core.assistant.runtime.TinyHttpServer()
      serverBlocked.handle("/models/gemini-3.5-transcribe:generateContent") { _, r ->
        blockedPrimary.incrementAndGet()
        r.reply(200, """{"promptFeedback":{"blockReason":"SAFETY"}}""")
      }
      serverBlocked.handle("/models/${dev.antigravity.fluidengine.ai.provider.GeminiProvider.FALLBACK_TRANSCRIBE_MODEL}:generateContent") { _, r ->
        blockedFallback.incrementAndGet()
        r.reply(200, """{"candidates":[{"content":{"parts":[{"text":"mai chiamato"}]}}]}""")
      }
      val dbBlocked = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
      try {
        val budgetsBlocked = RuntimeBudgetCoordinator(BudgetLedger(dbBlocked), dbBlocked, freeOnly, clock = { now.get() })
        val gemBlocked = dev.antigravity.fluidengine.ai.provider.GeminiProvider(
          http = dev.antigravity.fluidengine.ai.net.AiHttp("test-agent"),
          apiKey = "chiave-di-prova-gemini",
          baseUrl = serverBlocked.base,
        )
        val readyBlocked = ReadyProvider(gemBlocked, "gemini-3.6-flash", "gemini-3.5-transcribe", "gemini-3.6-flash")
        val kBlocked = DictationKit(sttProviders = { listOf(readyBlocked) }, now = now, budgets = budgetsBlocked)
        val errBlocked = try {
          kBlocked.transcriber.transcribe(call)
          error("doveva fallire con NoSpeech su blocco sicurezza")
        } catch (e: AiAssistException) {
          e.error
        }
        assertEquals(AiAssistError.NoSpeech, errBlocked.code)
        assertEquals("1 solo POST sul primario bloccato", 1, blockedPrimary.get())
        assertEquals("0 POST sul fallback dopo BadReason.BLOCKED", 0, blockedFallback.get())
      } finally {
        dbBlocked.close()
        serverBlocked.close()
      }

      // R3-01 (Opus giro 3): HTTP 404 reale di Gemini (`BadReason.MODEL_UNAVAILABLE`) ripiega su FALLBACK_TRANSCRIBE_MODEL con cap >= 2!
      val notFoundPrimary = AtomicInteger()
      val notFoundFallback = AtomicInteger()
      val server404 = dev.pampa.pampai.core.assistant.runtime.TinyHttpServer()
      server404.handle("/models/gemini-3.5-transcribe:generateContent") { _, r ->
        notFoundPrimary.incrementAndGet()
        r.reply(404, """{"error":{"code":404,"message":"models/gemini-3.5-transcribe is not found for API version v1beta","status":"NOT_FOUND"}}""")
      }
      server404.handle("/models/${dev.antigravity.fluidengine.ai.provider.GeminiProvider.FALLBACK_TRANSCRIBE_MODEL}:generateContent") { _, r ->
        notFoundFallback.incrementAndGet()
        r.reply(200, """{"candidates":[{"content":{"parts":[{"text":"trascritto dal ripiego flash"}]}}]}""")
      }
      val db404 = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
      try {
        val budgets404 = RuntimeBudgetCoordinator(BudgetLedger(db404), db404, freeOnly, clock = { now.get() })
        val cap404 = SpendCapCoordinator(
          settings = mockk(relaxed = true),
          budgets = budgets404,
          durableDao = { db404.durable() },
          clock = { now.get() },
          readPersistedCap = { 2 },
          writePersistedCap = {},
        )
        cap404.setDailyRequestCap(2)
        val gem404 = dev.antigravity.fluidengine.ai.provider.GeminiProvider(
          http = dev.antigravity.fluidengine.ai.net.AiHttp("test-agent"),
          apiKey = "chiave-di-prova-gemini",
          baseUrl = server404.base,
        )
        val ready404 = ReadyProvider(gem404, "gemini-3.6-flash", "gemini-3.5-transcribe", "gemini-3.6-flash")
        val k404 = DictationKit(sttProviders = { listOf(ready404) }, now = now, budgets = budgets404)
        val ok404 = k404.transcriber.transcribe(call)
        assertEquals("trascritto dal ripiego flash", ok404.text)
        assertEquals("1 POST sul primario 404", 1, notFoundPrimary.get())
        assertEquals("1 POST sul fallback flash", 1, notFoundFallback.get())
      } finally {
        db404.close()
        server404.close()
      }
    } finally {
      server.close()
    }
  }

  /** Opus #3: Groq e OpenRouter ricevono il codice ISO-639-1 primario (en-GB -> en, it-IT -> it); Gemini il tag intero. */
  @Test
  fun whisperNormalizesRegionalLanguageTag() = runBlocking {
    val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
    val groq = FakeSttProvider(ProviderId.GROQ)
    val openRouter = FakeSttProvider(ProviderId.OPENROUTER, sttModel = "openai/whisper:free")
    val gemini = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash")

    val kGroq = DictationKit(sttProviders = { listOf(groq.ready) })
    val f = kGroq.temps.newTemp().apply { writeBytes(voicedWav()) }
    val trGroq = kGroq.transcriber.transcribe(AiAssistTranscription("rg", caller, f, AiAssistDictation.Wav, f.length(), "en-GB", emptyList(), "", 30_000L))
    assertEquals("en", groq.calls.single().options.language)
    assertEquals("G2-10: tag regionale preservato in risposta", "en-GB", trGroq.language)

    val kOr = DictationKit(sttProviders = { listOf(openRouter.ready) })
    val trOr = kOr.transcriber.transcribe(AiAssistTranscription("ro", caller, f, AiAssistDictation.Wav, f.length(), "it-IT", emptyList(), "", 30_000L))
    assertEquals("it", openRouter.calls.single().options.language)
    assertEquals("G2-10: tag regionale preservato in risposta", "it-IT", trOr.language)

    val kGem = DictationKit(sttProviders = { listOf(gemini.ready) })
    val trGem = kGem.transcriber.transcribe(AiAssistTranscription("rm", caller, f, AiAssistDictation.Wav, f.length(), "en-GB", emptyList(), "", 30_000L))
    assertEquals("en-GB", gemini.calls.single().options.language)
    assertEquals("en-GB", trGem.language)

    // G2-10: codice a 3 lettere `fil` -> Whisper riceve `tl` (ISO-639-1 a 2 lettere), ma la risposta preserva `fil`.
    val groqFil = FakeSttProvider(ProviderId.GROQ)
    val kFil = DictationKit(sttProviders = { listOf(groqFil.ready) })
    val trFil = kFil.transcriber.transcribe(AiAssistTranscription("rf", caller, f, AiAssistDictation.Wav, f.length(), "fil", emptyList(), "", 30_000L))
    assertEquals("tl", groqFil.calls.single().options.language)
    assertEquals("fil", trFil.language)
  }

  /** Sol #8: 429 mette Groq in cooldown durevole -> secondo WAV (stesso MIME audio/wav) salta Groq; errore DB blocca failover. */
  @Test
  fun cooldownSkipsProviderAndDbErrorStops() = runBlocking {
    val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
    val now = AtomicLong(T0)
    val groq = FakeSttProvider(ProviderId.GROQ).apply {
      handler = { _, _, _ -> throw AiError.RateLimited(60.0, RateLimitInfo.EMPTY, message = "429") }
    }
    val gemini = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash").apply {
      handler = { _, _, _ -> Transcript("da gemini", language = "it") }
    }
    val k = DictationKit(sttProviders = { listOf(groq.ready, gemini.ready) }, now = now)
    val f = k.temps.newTemp().apply { writeBytes(voicedWav()) }
    val c1 = AiAssistTranscription("c1", caller, f, AiAssistDictation.Wav, f.length(), "it", emptyList(), "", 30_000L)
    assertEquals("da gemini", k.transcriber.transcribe(c1).text)
    assertEquals(1, groq.calls.size)
    assertEquals(1, gemini.calls.size)

    // Secondo WAV 5 secondi dopo: Groq e' ancora in cooldown, quindi viene saltato senza chiamarlo!
    now.addAndGet(5_000L)
    val c2 = AiAssistTranscription("c2", caller, f, AiAssistDictation.Wav, f.length(), "it", emptyList(), "", 30_000L)
    assertEquals("da gemini", k.transcriber.transcribe(c2).text)
    assertEquals("Groq saltato dal cooldown sul secondo WAV", 1, groq.calls.size)
    assertEquals(2, gemini.calls.size)

    // G2-08: DB isolati per verificare che sia cooldown() sia settle() guasti siano effettivamente invocati e fermino il failover!
    val settingsStore = mockk<AiSettingsStore>().also { coEvery { it.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) }

    // 2a. Errore Room in cooldown() su 429 -> ProviderObserverFailure ferma failover (0 chiamate Gemini).
    val dbCooldown = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val cooldownHit = AtomicBoolean(false)
      val failingCooldownLedger = object : BudgetLedger(dbCooldown) {
        override suspend fun cooldown(quotaKey: String, eligibleAt: Long, reason: String) {
          cooldownHit.set(true)
          throw IllegalStateException("room rotto in cooldown")
        }
      }
      val brokenBudgets = RuntimeBudgetCoordinator(failingCooldownLedger, dbCooldown, FreeOnlyGuard(settingsStore), clock = { now.get() })
      val groq2 = FakeSttProvider(ProviderId.GROQ).apply {
        handler = { _, _, _ -> throw AiError.RateLimited(30.0, RateLimitInfo.EMPTY, message = "429") }
      }
      val gemini2 = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash")
      val kBroken = DictationKit(sttProviders = { listOf(groq2.ready, gemini2.ready) }, now = now, budgets = brokenBudgets)
      val err = try {
        kBroken.transcriber.transcribe(c1)
        error("doveva fallire su ProviderObserverFailure in cooldown")
      } catch (e: AiAssistException) {
        e.error
      }
      assertTrue("cooldown guasto effettivamente raggiunto", cooldownHit.get())
      assertEquals(AiAssistError.Failed, err.code)
      assertEquals("nessun failover dopo errore Room in cooldown", 0, gemini2.calls.size)
    } finally {
      dbCooldown.close()
    }

    // 2b. Errore Room in settle() sul ramo di fallimento (Sol #8) -> ProviderObserverFailure ferma failover (0 chiamate Gemini).
    val dbSettle = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val settleHit = AtomicBoolean(false)
      val failingSettleLedger = object : BudgetLedger(dbSettle) {
        override suspend fun settle(
          attemptId: String,
          settlement: dev.pampa.pampai.core.assistant.durable.ObservedSettlement,
        ): dev.pampa.pampai.core.assistant.durable.BudgetAttempt {
          settleHit.set(true)
          throw IllegalStateException("room rotto in settle")
        }
      }
      val brokenSettleBudgets = RuntimeBudgetCoordinator(failingSettleLedger, dbSettle, FreeOnlyGuard(settingsStore), clock = { now.get() })
      val groq3 = FakeSttProvider(ProviderId.GROQ).apply {
        handler = { _, _, _ -> throw AiError.Unauthorized(message = "401") }
      }
      val gemini3 = FakeSttProvider(ProviderId.GEMINI, sttModel = "gemini-2.5-flash")
      val kBrokenSettle = DictationKit(sttProviders = { listOf(groq3.ready, gemini3.ready) }, now = now, budgets = brokenSettleBudgets)
      val errSettle = try {
        kBrokenSettle.transcriber.transcribe(c1)
        error("doveva fallire su ProviderObserverFailure in settle")
      } catch (e: AiAssistException) {
        e.error
      }
      assertTrue("settle guasto effettivamente raggiunto", settleHit.get())
      assertEquals(AiAssistError.Failed, errSettle.code)
      assertEquals("nessun failover dopo errore Room in settle", 0, gemini3.calls.size)
    } finally {
      dbSettle.close()
    }
  }

  /** Sol #5: cancellazione prima di onDispatch rilascia la riserva a zero senza consumare il cap AI-06. */
  @Test
  fun cancelBeforeDispatchKeepsCapIntact() = runBlocking {
    val now = AtomicLong(T0)
    val ledger = BudgetLedger(db)
    val settingsStore = mockk<AiSettingsStore>().also { coEvery { it.current() } returns AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) }
    val budgets = RuntimeBudgetCoordinator(ledger, db, FreeOnlyGuard(settingsStore), clock = { now.get() })
    val cap = SpendCapCoordinator(
      settings = mockk(relaxed = true),
      budgets = budgets,
      durableDao = { db.durable() },
      clock = { now.get() },
      readPersistedCap = { 1 },
      writePersistedCap = {},
    )
    cap.setDailyRequestCap(1)

    val entered = CountDownLatch(1)
    val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val job = bgScope.launch {
        budgets.foregroundSpeech(ProviderId.GROQ, "whisper-large-v3", "dictate") { _ ->
          entered.countDown()
          awaitCancellation()
        }
      }
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      job.cancel()
      job.join()
    } finally {
      bgScope.cancel()
    }

    // Il cap di 1 richiesta deve essere ancora libero! Verifica anche attraverso PampaiAssistTranscriber (G2-04):
    // cancellazione mentre il dispatcher IO del trascrittore e' bloccato prima di onDispatch lascia cap a 1 e 0 chiamate STT.
    val groq = FakeSttProvider(ProviderId.GROQ).apply {
      handler = { _, _, _ -> Transcript("ok dopo cancel", language = "it") }
    }
    val dispatchEntered = CountDownLatch(1)
    val releaseDispatch = CountDownLatch(1)
    val blockingExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    val blockingIo = blockingExecutor.asCoroutineDispatcher()
    val caller = AiAssistCaller(KEYBOARD, "Fluid Keyboard", null)
    val tempsDir = Files.createTempDirectory("assist-cancel-pre").toFile().also { tempDirs += it }
    val wavFile = PampaiAssistAudioTemps(tempsDir).newTemp().apply { writeBytes(voicedWav()) }
    val trCall = AiAssistTranscription("r-pre", caller, wavFile, AiAssistDictation.Wav, wavFile.length(), "it", emptyList(), "", 30_000L)
    val transcriber = PampaiAssistTranscriber(
      providers = { listOf(groq.ready) },
      settings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) },
      freeOnly = FreeOnlyGuard(settingsStore),
      budgets = budgets,
      io = blockingIo,
    )
    // Blocca il thread IO prima di invocare transcribe(), cosi' la coroutine resta sospesa nel cambio dispatcher (prima di onDispatch)!
    blockingExecutor.execute {
      dispatchEntered.countDown()
      releaseDispatch.await(5, TimeUnit.SECONDS)
    }
    assertTrue(dispatchEntered.await(5, TimeUnit.SECONDS))
    val trScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val trJob = trScope.launch { transcriber.transcribe(trCall) }
      // Lascia che reserve() committi e la coroutine si accodi su blockingIo prima di cancellare.
      val deadline = System.currentTimeMillis() + 5_000
      while (db.durable().attempts(0L, Long.MAX_VALUE).size < 2 && System.currentTimeMillis() < deadline) Thread.sleep(10)
      assertTrue("seconda riserva committata prima del cancel", db.durable().attempts(0L, Long.MAX_VALUE).size >= 2)
      trJob.cancel()
      releaseDispatch.countDown()
      trJob.join()
    } finally {
      releaseDispatch.countDown()
      trScope.cancel()
      blockingExecutor.shutdownNow()
    }
    assertEquals("0 chiamate provider prima di onDispatch", 0, groq.calls.size)

    // Il cap di 1 richiesta deve essere ANCORA libero e consentire la trascrizione reale!
    val realTranscriber = PampaiAssistTranscriber(
      providers = { listOf(groq.ready) },
      settings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) },
      freeOnly = FreeOnlyGuard(settingsStore),
      budgets = budgets,
    )
    val res = realTranscriber.transcribe(trCall)
    assertEquals("ok dopo cancel", res.text)
    assertEquals(1, groq.calls.size)
  }

  /** Sol #12: get riuscito (null) + primo put fallito -> Failed, 0 aperture URI, 0 chiamate STT. */
  @Test
  fun receiptPutFailureBlocksUriAndStt() {
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) })
    val failOnPut = object : dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipts {
      override fun get(key: String): AiAssistDictationReceipt? = null
      override fun put(receipt: AiAssistDictationReceipt) { throw IllegalStateException("disco pieno in upsert") }
      override fun all(): List<AiAssistDictationReceipt> = emptyList()
      override fun removeBefore(millis: Long) = Unit
    }
    val hostFail = PampaiAssistHosting.build(
      context = context,
      executor = k.exec.executor,
      history = k.history,
      ready = { ReadyState(true) },
      devBuild = true,
      texts = AiAssistTextChats(k.chatStore),
      dictation = AiAssistDictationHost(k.transcriber, k.reader, k.temps, failOnPut),
      wallClock = { T0 },
    )
    hosts += hostFail
    hostFail.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
    DictationGate.current = hostFail
    val p = Robolectric.buildContentProvider(DictationGate::class.java)
      .create(ProviderInfo().apply { authority = "${context.packageName}.ai.assist.putfail"; name = DictationGate::class.java.name; packageName = context.packageName; exported = true })
      .get()
    val wav = voicedWav()
    val uri = k.reader.put("putfail.wav", wav)
    val resp = k.dictateAudio(uri, wav.size.toLong(), p = p)
    assertEquals(AiAssistError.Failed, resp.str("error"))
    assertEquals("0 aperture URI", 0, k.reader.opened.get())
    assertEquals("0 chiamate STT", 0, stt.calls.size)
  }

  /** Opus #4 + Sol #7: host nato prima di DataStartup -> startup chiude ricevute interrotte; worker riprova WAV orfani. */
  @Test
  fun coldStartupClosesReceiptAndRetriesWav() = runBlocking {
    val now = AtomicLong(T0)
    val stt = FakeSttProvider(ProviderId.GROQ)
    val k = DictationKit(sttProviders = { listOf(stt.ready) }, now = now)
    val orphanKey = "cccc0000cccc0000cccc0000cccc0000cccc0000cccc0000cccc0000cccc0000"
    k.receipts.put(AiAssistDictationReceipt(orphanKey, T0 - 60_000L, accepted = true, finished = false, outcome = null, spent = false))

    // Simula host gia' costruito a dati freddi (hostBuilt = true, dove AiAssistHost.init aveva saltato la chiusura).
    val failDelete = AtomicBoolean(true)
    val tempsDir = Files.createTempDirectory("assist-stale-wav").toFile().also { tempDirs += it }
    val temps = PampaiAssistAudioTemps(tempsDir, deleteEntry = { path ->
      if (failDelete.get()) false else { Files.deleteIfExists(path); true }
    })
    val staleWav = temps.newTemp().apply {
      writeBytes(voicedWav(100))
      setLastModified(T0 - PampaiAssistAudioTemps.STALE_ORPHAN_MILLIS - 10_000L)
    }
    val freshWav = temps.newTemp().apply {
      writeBytes(voicedWav(100))
      setLastModified(T0 - 30_000L)
    }
    val fileRoot = File(Files.createTempDirectory("assist-files-orphan").toFile(), PampaiAssistFileStorage.ROOT).also { tempDirs += it.parentFile!! }
    val storage = PampaiAssistFileStorage(fileRoot, k.chatStore, clock = { now.get() })
    val cleanup = AssistFileCleanup({ k.host }, k.chatStore, storage, hostBuilt = { true }, audioTemps = temps, dictationReceipts = k.receipts, clock = { now.get() })

    // 1. Worker periodico con cancellazione fallita: segnala audioLeft == 1 (Result.retry()), non tocca freshWav.
    val rRetry = cleanup.run(startup = false)
    assertEquals("orfano non cancellato segnala retry", 1, rRetry.audioLeft)
    assertTrue(staleWav.exists())
    assertTrue("WAV attivo intatto", freshWav.exists())

    // 2. Secondo giro worker con cancellazione riuscita: elimina staleWav, tiene freshWav, audioLeft == 0.
    failDelete.set(false)
    val rOk = cleanup.run(startup = false)
    assertEquals(0, rOk.audioLeft)
    assertFalse("orfano vecchio rimosso", staleWav.exists())
    assertTrue("WAV attivo ancora intatto", freshWav.exists())

    // 3. Startup step su host gia' nato prima dei dati: chiude ricevuta interrotta e pulisce anche freshWav.
    val rStart = cleanup.run(startup = true)
    assertEquals(0, rStart.audioLeft)
    assertFalse("freshWav pulito all'avvio", freshWav.exists())
    val closed = k.receipts.get(orphanKey)!!
    assertTrue("ricevuta marcata finita", closed.finished)
    assertEquals(AiAssistError.Interrupted, closed.outcome)
    assertTrue("ricevuta marcata spent=true", closed.spent)

    // 4. G2-05: anche con hostBuilt = false (finestra di costruzione concorrente di hostLazy), startup chiude le ricevute!
    val orphanKey2 = "dddd0000dddd0000dddd0000dddd0000dddd0000dddd0000dddd0000dddd0000"
    k.receipts.put(AiAssistDictationReceipt(orphanKey2, T0 - 30_000L, accepted = true, finished = false, outcome = null, spent = false))
    val cleanupFreshHost = AssistFileCleanup({ k.host }, k.chatStore, storage, hostBuilt = { false }, audioTemps = temps, dictationReceipts = k.receipts, clock = { now.get() })
    cleanupFreshHost.run(startup = true)
    val closed2 = k.receipts.get(orphanKey2)!!
    assertTrue("G2-05: ricevuta chiusa anche con hostBuilt=false", closed2.finished)
    assertEquals(AiAssistError.Interrupted, closed2.outcome)
    assertTrue(closed2.spent)

    // 5. G2-07: errore di stat sui metadati di un WAV nel worker periodico -> audioLeft == 1 (Result.retry()).
    val statErrDir = Files.createTempDirectory("assist-stat-err").toFile().also { tempDirs += it }
    val statErrTemps = PampaiAssistAudioTemps(statErrDir, lastModifiedOf = { throw java.io.IOException("stat negato") })
    statErrTemps.newTemp().writeBytes(voicedWav(50))
    assertEquals("G2-07: errore stat segnala audioLeft=1 per retry", 1, statErrTemps.cleanStaleOrphans(T0))
  }

  private companion object {
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
    const val KEYBOARD_ATTACH = "$KEYBOARD.ai.attach"
    const val T0 = 1_800_000_000_000L
  }
}
