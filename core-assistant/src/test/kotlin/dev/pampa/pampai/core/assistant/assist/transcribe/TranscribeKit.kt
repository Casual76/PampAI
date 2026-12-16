package dev.pampa.pampai.core.assistant.assist.transcribe

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionResult
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderAttempt
import dev.antigravity.fluidengine.ai.provider.ProviderAttemptKind
import dev.antigravity.fluidengine.ai.provider.ProviderDispatch
import dev.antigravity.fluidengine.ai.provider.ProviderExecutionContext
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ProviderTransportStart
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.TranscriptSegment
import dev.antigravity.fluidengine.ai.provider.TranscriptWord
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.TranscribeSpendEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.robolectric.Robolectric

internal const val NOTES = "dev.pampa.pampanotes"
internal const val NOTES_UID = 71
internal const val T0 = 1_800_000_000_000L

/** La porta del provider dell'ospite per le prove: Notes firmata come PampAI. */
class TranscribeGate : AiAssistHostProvider() {
  override fun host(): AiAssistHost = current!!
  override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
  override fun packagesForUid(uid: Int): Array<String> = arrayOf(NOTES)
  override fun toolsAuthorityOf(packageName: String): String? = null
  override fun labelOf(packageName: String): String = "Pampa Notes"

  companion object {
    @Volatile var current: AiAssistHost? = null
  }
}

/** Un codec finto: un pezzo pesa un byte ogni 10 ms; i silenzi sono quelli dati, in millisecondi assoluti. */
class FakeTranscribeCodec(@Volatile var durationMillis: Long, @Volatile var silences: List<Long> = emptyList()) : TranscribeAudioCodec {
  @Volatile var encodes = 0
  var compatible = true
  var actualEnd: Long? = null
  override fun compatible(source: TranscribeAudioSource, mime: String) = compatible
  override fun durationMillis(source: TranscribeAudioSource): Long = durationMillis

  override suspend fun encode(
    source: TranscribeAudioSource,
    startMillis: Long,
    windowStartMillis: Long,
    windowEndMillis: Long,
    cut: (silences: List<Long>) -> Long,
    out: File,
    last: Boolean,
  ): Long {
    encodes++
    val end = cut(silences.filter { it in windowStartMillis..windowEndMillis })
    out.writeBytes(ByteArray(((end - startMillis) / 10).toInt().coerceAtLeast(1)) { 7 })
    return actualEnd?.coerceAtMost(end) ?: end
  }
}

/** Un servizio di voce finto: conta le chiamate, segna la partenza come il trasporto vero, risponde a copione. */
class FakeStt(val id: ProviderId, val model: String, var billing: AiKeyBilling = AiKeyBilling.Unknown) {
  val calls = CopyOnWriteArrayList<TranscribeOptions>()
  @Volatile var handler: suspend (n: Int, options: TranscribeOptions) -> Transcript = { n, o -> words("parola$n prova$n", o.language) }

  var settlement: suspend (ProviderAttempt) -> Unit = {}
  val files = CopyOnWriteArrayList<String>()
  val provider: ChatProvider = mockk<ChatProvider>(relaxed = true).also { p ->
    every { p.id } returns id
    coEvery { p.transcribe(any(), any(), any()) } coAnswers {
      val options = thirdArg<TranscribeOptions>()
      val execution = currentCoroutineContext()[ProviderExecutionContext]!!
      val file = firstArg<File>()
      val physical = ProviderAttempt(UUID.randomUUID().toString(), execution.executionId, execution.purpose,
        ProviderDispatch(id, model, ReasoningLevel.NONE, null), false, 0, null, 0, file.length(), false, null,
        false, false, kind = ProviderAttemptKind.TRANSCRIPTION)
      execution.lifecycle.beforeAttempt(physical)
      currentCoroutineContext()[ProviderTransportStart]!!.onDispatch(physical)
      calls += options
      files += file.name
      try { handler(calls.size, options) } finally { settlement(physical) }
    }
  }

  val ready: ReadyProvider get() = ReadyProvider(provider, "chat-finto", model, "router-finto", billing = billing)

  companion object {
    /** Due parole con i tempi, relativi al pezzo. */
    fun words(text: String, language: String?, costUsd: Double? = null, detected: String? = null): Transcript {
      val parts = text.split(" ")
      val words = parts.mapIndexed { i, w -> TranscriptWord(if (i == 0) w else " $w", i * 1_000L, i * 1_000L + 800) }
      return Transcript(
        text = text,
        language = language,
        segments = listOf(TranscriptSegment(text, 0, parts.size * 1_000L, words)),
        detectedLanguage = detected,
        usage = costUsd?.let { Usage(0, 0, 0, costUsd = it) },
      )
    }
  }
}

/**
 * L'ospite vero dell'engine con i pezzi della trascrizione di PampAI sopra un Room in memoria: lavori, registro delle
 * spese, indice dei risultati, stato delle chiavi, preparatore con un codec finto, trascrittore lungo con servizi finti,
 * eventi con le notifiche vere. [restart] rifà l'ospite sulle stesse tabelle (il processo fermato).
 */
class TranscribeKit(private val context: Context, private val disk: Boolean = false, private val strict: Boolean = false) {
  val now = AtomicLong(T0)
  val elapsed = AtomicLong(1_000)
  val root: File = Files.createTempDirectory("trascrizione").toFile()
  private val name = "trascrizione-${UUID.randomUUID()}.db"
  private fun openDatabase(): PampaiDatabase {
    val builder = if (disk) Room.databaseBuilder(context, PampaiDatabase::class.java, name)
      else Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java)
    if (!strict) builder.allowMainThreadQueries()
    return builder.build()
  }
  var db = openDatabase()
    private set
  val codec = FakeTranscribeCodec(25 * 60_000L)
  val groq = FakeStt(ProviderId.GROQ, AiDefaults.GROQ_STT, AiKeyBilling.Free)
  val gemini = FakeStt(ProviderId.GEMINI, AiDefaults.GEMINI_STT, AiKeyBilling.Free)
  val mistral = FakeStt(ProviderId.MISTRAL, AiDefaults.MISTRAL_STT)
  val openRouter = FakeStt(ProviderId.OPENROUTER, AiDefaults.OPENROUTER_STT)
  @Volatile var services: List<FakeStt> = listOf(groq)
  @Volatile var settings = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false))
  @Volatile var online = true
  @Volatile var screenOn = false
  @Volatile var lost = false
  @Volatile var space = Long.MAX_VALUE
  val keyPrints = mutableMapOf<ProviderId, String>()
  var schedulerAvailable = true
  val scheduled = CopyOnWriteArrayList<Long>()
  val opens = AtomicLong()
  private val audio = mutableMapOf<String, File>()
  var correction: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost? = null
  private val hosts = mutableListOf<AiAssistHost>()

  lateinit var jobs: PampaiTranscribeJobs
  val index = PampaiResultIndex({ db })
  val keyStates = PampaiKeyStates({ db }, clock = { now.get() })
  var checkpoint = false
  private var tick = 0L
  val temps = PampaiTranscribeTemps(
    root = File(root, "transcribe"),
    codec = codec,
    open = { job -> open(job) },
    space = { space },
    monotonic = { if (checkpoint) tick += 60_001L; tick },
  )
  lateinit var transcriber: PampaiLongTranscriber
  private fun cloud() = PampaiLongTranscriber(
    providers = { services.map { it.ready } },
    settings = { settings },
    keyState = { id -> keyStates.observe(id, keyPrints[id] ?: "impronta-di-prova-${id.id}", services.firstOrNull { it.id == id }?.billing ?: AiKeyBilling.Unknown) },
    budgets = jobs::budget,
    attest = jobs::attest,
    approvals = { pkg, service, model ->
      db.modelApprovals().clearOtherModels(service, model)
      db.modelApprovals().approved(pkg, service, model)
    },
    observedMicrosPerMinute = { service, model -> TranscribeWiring.observedPrice(db, service, model) },
    pieceFile = temps::file,
    online = { online },
    io = Dispatchers.IO,
    clock = { now.get() },
  )
  private val screenPrefs = context.getSharedPreferences("prova-schermo-${UUID.randomUUID()}", Context.MODE_PRIVATE)
  lateinit var screen: PampaiScreenTime
  var publications = 0
  lateinit var events: PampaiTranscribeEvents
  private fun notifications() = PampaiTranscribeEvents(
    context = context,
    screen = screen,
    labelOf = { "Pampa Notes" },
    jobs = jobs,
    posted = { publications++ },
    schedule = { _, _, delay ->
      check(schedulerAvailable)
      scheduled += delay
    },
    clock = { now.get() },
  )

  private var resultDir: File? = null
  lateinit var registry: AiAssistResultRegistry
  lateinit var tx: AiAssistTranscriptionHost
  lateinit var host: AiAssistHost
  lateinit var gate: TranscribeGate
  lateinit var parts: TranscribeParts

  init { restart() }

  /** Nessuna mappa del grafo precedente: R38 indicizza i riscontri statici per directory. */
  fun restart() {
    val first = hosts.isEmpty()
    if (!first && disk) {
      db.close()
      db = openDatabase()
    }
    jobs = PampaiTranscribeJobs({ db }, clock = { now.get() })
    transcriber = cloud()
    screen = PampaiScreenTime(screenPrefs, { screenOn }, { elapsed.get() })
    events = notifications()
    val directory = File(root, "results-${UUID.randomUUID()}")
    // I file durevoli restano, ma la chiave delle mappe statiche dell'engine cambia.
    resultDir?.takeIf { it.exists() }?.let { check(it.renameTo(directory)) }
    resultDir = directory
    registry = AiAssistResultRegistry("${context.packageName}.ai.result", directory, index, uidOf = { NOTES_UID }, clock = { now.get() })
    tx = AiAssistTranscriptionHost(jobs, transcriber, temps, events, clock = { now.get() })
    parts = TranscribeParts(tx, registry, jobs, keyStates, { db }, cloud = transcriber, clock = now::get, enqueue = events::enqueue,
      setBilling = save@{ target, billing ->
        val id = target.provider
        if (!keyStates.matches(target, keyPrints[id] ?: "impronta-di-prova-${id.id}")) return@save false
        services.first { it.id == id }.billing = billing
        true
      })
    host = PampaiAssistHosting.build(
      context = context,
      executor = NoExecutor,
      history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {}),
      ready = { ReadyState(true) },
      devBuild = true,
      wallClock = { now.get() },
      texts = AiAssistTextChats(AssistChatStore({ db })),
      results = registry,
      parts = listOfNotNull(tx, correction),
    )
    hosts += host
    if (first) {
      host.setAppConsent(NOTES, AiAssistConsentState.Allowed)
      host.setNeedConsent(NOTES, "transcribe", AiAssistConsentState.Allowed)
    }
    TranscribeGate.current = host
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.tr-${UUID.randomUUID()}"
      name = TranscribeGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    gate = Robolectric.buildContentProvider(TranscribeGate::class.java).create(info).get()
  }

  fun close() {
    host.cancelAll()
    TranscribeGate.current = null
    db.close()
    if (disk) context.deleteDatabase(name)
    root.deleteRecursively()
  }

  private fun open(job: AiAssistTranscribeJob): TranscribeAudioSource {
    opens.incrementAndGet()
    if (lost) throw SecurityException("permesso tolto")
    val file = audio[requireNotNull(job.audio).uri] ?: throw java.io.FileNotFoundException()
    val stream = FileInputStream(file)
    return TranscribeAudioSource(stream.fd, file.length()) { stream.close() }
  }

  /** Un audio inventato di [bytes] byte, offerto da Notes. */
  fun audio(bytes: Int = 4_096, fill: Byte = 3): Pair<String, File> {
    val file = File(root, "audio-${UUID.randomUUID()}.m4a").apply { writeBytes(ByteArray(bytes) { fill }) }
    val uri = "content://$NOTES.ai.attach/j/${AiAssistDictation.newOpId()}"
    audio[uri] = file
    return uri to file
  }

  fun call(method: String, json: String): JsonObject {
    val out = gate.call(method, null, Bundle().apply { putString("json", json) })
    return Json.parseToJsonElement(out!!.getString("json")!!).jsonObject
  }

  /** `transcribe` col minimo, piu' i campi in [extra] (JSON gia' scritto, senza la virgola iniziale). */
  fun transcribe(
    jobId: String = AiAssistDictation.newOpId(),
    uriAndFile: Pair<String, File> = audio(),
    durationMillis: Long? = null,
    extra: String = "",
    budget: String = "",
    choices: String = "pampai",
    bell: Boolean = true,
    language: String = "it",
  ): JsonObject {
    val (uri, file) = uriAndFile
    val duration = durationMillis?.let { ",\"durationMillis\":$it" }.orEmpty()
    val budgetJson = if (budget.isEmpty()) "" else ",\"budget\":{$budget}"
    return call(
      "transcribe",
      """{"protocol":5,"jobId":"$jobId","language":"$language","uiLanguage":"it"$extra$budgetJson,"ui":{"choices":"$choices","bell":$bell},"audio":{"uri":"$uri","mime":"audio/mp4","bytes":${file.length()}$duration}}""",
    )
  }

  fun status(jobId: String, partial: Boolean = false): JsonObject =
    call("transcribe_status", """{"protocol":5,"jobId":"$jobId","partial":$partial}""")

  fun resume(jobId: String, body: String): JsonObject =
    call("transcribe_resume", """{"protocol":5,"jobId":"$jobId"$body}""")

  fun cancel(jobId: String): JsonObject = call("transcribe_cancel", """{"protocol":5,"jobId":"$jobId"}""")

  fun estimate(durationMillis: Long): JsonObject =
    call("transcribe_estimate", """{"protocol":5,"durationMillis":$durationMillis,"timestamps":"word"}""")

  fun budget(key: String? = null): JsonObject =
    call("budget_status", """{"protocol":5,"kind":"transcribe"${key?.let { ",\"key\":\"$it\"" }.orEmpty()}}""")

  fun assertDone(jobId: String) {
    val s = status(jobId)
    org.junit.Assert.assertEquals("stato: ${s.str("state")}/${s.str("reason")} scelte=${s.strings("choices")}", "done", s.str("state"))
  }

  /** Un giro dell'ospite (un checkpoint o un pezzo). */
  fun step(): Boolean = runBlocking { tx.step() }

  /** Giri finche' c'e' lavoro, al massimo [max]. */
  fun drive(max: Int = 30) {
    repeat(max) { if (!step()) return }
  }

  /** Il risultato consegnato a Notes, letto dal registro come lo leggerebbe Notes. */
  fun result(status: JsonObject): AiAssistTranscriptionResult {
    val ref = status["result"]!!.jsonObject
    return AiAssistTranscriptionResult.parse(registry.open(ref.str("id")!!, NOTES_UID).readText())
  }

  fun resultJson(status: JsonObject): JsonObject {
    val ref = status["result"]!!.jsonObject
    return Json.parseToJsonElement(registry.open(ref.str("id")!!, NOTES_UID).readText()).jsonObject
  }

  /** Una tariffa osservata nel registro delle spese per [stt] (pezzi pagati di un altro lavoro chiuso). */
  fun observed(stt: FakeStt, microsPerMinute: Long) {
    db.transcribeSpend().upsert(
      TranscribeSpendEntity(
        attemptId = "osservato-${UUID.randomUUID()}", packageName = "dev.pampa.altra", folderKey = null, jobId = "lavoro-vecchio",
        service = stt.id.id, model = stt.model, keyRevision = 1, pieceIndex = 0, durationMillis = 60_000,
        reservedMicros = microsPerMinute, chargedMicros = microsPerMinute, currency = "USD", outcome = PampaiTranscribeJobs.CHARGED,
        createdAtMillis = T0 - 86_400_000, settledAtMillis = T0 - 86_400_000, tariffSample = true,
      ),
    )
  }

  private object NoExecutor : AiAssistExecutor {
    override val untrustedContract: Int get() = AssistExecutor.CONTRACT
    override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) = Unit
  }
}

internal fun JsonObject.str(key: String): String? = this[key]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
internal fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()
internal fun JsonObject.error(): String? = (this["error"] as? JsonObject)?.str("code") ?: str("error")
internal fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
internal fun assistError(code: String) = AiAssistException(AiAssistError(code))
