package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistServiceQuota
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSpendQuote
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedSegment
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTimedWord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAudio
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeBudget
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeControl
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribePart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeService
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeUi
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionChunk
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionReceipt
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Le conversioni di stato e contenuto sono provate in `TranscribeAdaptersTest`.
 * Room salva in `body` anche stato e tempi dei pezzi, senza testo. Il testo semplice
 * e i segmenti con le parole hanno pagine indipendenti.
 *
 * Il JSON contiene il testo dei pezzi fatti, l'indirizzo dell'audio e il vocabolario: sta solo nel database privato di
 * PampAI e non si stampa mai. Nessuna credenziale: `keyRevision` e' un numero, mai la chiave.
 */
internal object TranscribeJobCodec {
  private const val VERSION = 1
  private val json = Json { ignoreUnknownKeys = true }

  fun billing(body: String): BillingTarget? {
    val o = json.parseToJsonElement(body).jsonObject.obj("billingTarget") ?: return null
    val provider = ProviderId.fromId(o.str("provider")!!) ?: return null
    return BillingTarget(provider, o.str("model")!!, o.long("revision")!!, o.str("print")!!)
  }

  fun encode(job: AiAssistTranscribeJob, billing: BillingTarget? = null): String = buildJsonObject {
    billing?.let {
      put("billingTarget", buildJsonObject {
        put("provider", it.provider.id)
        put("model", it.model)
        put("revision", it.revision)
        put("print", it.print)
      })
    }
    put("v", VERSION)
    put("packageName", job.packageName)
    put("jobId", job.jobId)
    put("createdAt", job.createdAt)
    job.request?.let { put("request", request(it)) }
    job.audio?.let { put("audio", audio(it)) }
    put("receipt", receipt(job.receipt))
    put("state", job.state)
    putOpt("reason", job.reason)
    put("parts", JsonArray(job.parts.map(::part)))
    put("chunks", JsonArray(job.chunks.map(::chunk)))
    put("segments", JsonArray(job.segments.map(::segment)))
    putOpt("language", job.language)
    put("languageSource", job.languageSource)
    putOpt("durationMillis", job.durationMillis)
    put("audioReleased", job.audioReleased)
    put("expiresAt", job.expiresAt)
    putOpt("finishedAt", job.finishedAt)
    job.attempt?.let { put("attempt", attempt(it)) }
    putOpt("eligibleAt", job.eligibleAt)
    put("confirmModels", strings(job.confirmModels.toList()))
    put("approvedModels", strings(job.approvedModels.toList()))
    putOpt("preferred", job.preferred)
    putOpt("fallback", job.fallback)
    put("resumed", job.resumed)
    putOpt("pauseScreenMillis", job.pauseScreenMillis)
    put("notified", job.notified)
    put("read", job.read)
    putOpt("resultId", job.resultId)
    putOpt("partialAt", job.partialAt)
    put("released", job.released)
    put("control", control(job.control))
  }.toString()

  fun decode(body: String): AiAssistTranscribeJob {
    val o = json.parseToJsonElement(body).jsonObject
    require(o.long("v") == VERSION.toLong()) { "versione del lavoro sconosciuta" }
    val request = o.obj("request")?.let(::request)
    return AiAssistTranscribeJob(
      packageName = o.str("packageName")!!,
      jobId = o.str("jobId")!!,
      createdAt = o.long("createdAt")!!,
      request = request,
      audio = o.obj("audio")?.let(::audio),
      receipt = receipt(o.obj("receipt")!!),
      state = o.str("state")!!,
      reason = o.str("reason"),
      parts = o.arr("parts").map { part(it.jsonObject) },
      chunks = o.arr("chunks").map { chunk(it.jsonObject) },
      segments = o.arr("segments").map { segment(it.jsonObject) },
      language = o.str("language"),
      languageSource = o.str("languageSource") ?: "unknown",
      durationMillis = o.long("durationMillis"),
      audioReleased = o.bool("audioReleased"),
      expiresAt = o.long("expiresAt")!!,
      finishedAt = o.long("finishedAt"),
      attempt = o.obj("attempt")?.let(::attempt),
      eligibleAt = o.long("eligibleAt"),
      confirmModels = o.strings("confirmModels").toSet(),
      approvedModels = o.strings("approvedModels").toSet(),
      preferred = o.str("preferred"),
      fallback = o.str("fallback"),
      resumed = o.bool("resumed"),
      pauseScreenMillis = o.long("pauseScreenMillis"),
      notified = o.bool("notified"),
      read = o.bool("read"),
      resultId = o.str("resultId"),
      partialAt = o.long("partialAt"),
      released = o.bool("released"),
      control = control(o.obj("control")!!),
    )
  }

  // ── i pezzi ───────────────────────────────────────────────────────────────────────────────────────────────

  private fun request(r: AiAssistTranscribeRequest) = buildJsonObject {
    put("jobId", r.jobId); put("mime", r.mime); putOpt("durationMillis", r.durationMillis)
    put("language", r.language); put("mode", r.mode); put("vocabulary", strings(r.vocabulary))
    put("timestamps", r.timestamps); put("onWordsQuota", r.onWordsQuota)
    put("budget", buildJsonObject {
      putOpt("key", r.budget.key); putOpt("label", r.budget.label); putOpt("maxMicros", r.budget.maxMicros)
      putOpt("currency", r.budget.currency); put("onUnknownCharge", r.budget.onUnknownCharge)
    })
    put("ui", buildJsonObject { put("choices", r.ui.choices); put("bell", r.ui.bell) })
    put("uiLanguage", r.uiLanguage); put("where", r.where)
  }

  private fun request(o: JsonObject): AiAssistTranscribeRequest {
    val b = o.obj("budget")!!
    val ui = o.obj("ui")!!
    return AiAssistTranscribeRequest(
      jobId = o.str("jobId")!!, mime = o.str("mime")!!, durationMillis = o.long("durationMillis"),
      language = o.str("language")!!, mode = o.str("mode")!!, vocabulary = o.strings("vocabulary"),
      timestamps = o.str("timestamps")!!, onWordsQuota = o.str("onWordsQuota")!!,
      budget = AiAssistTranscribeBudget(b.str("key"), b.str("label"), b.long("maxMicros"), b.str("currency"), b.str("onUnknownCharge")!!),
      ui = AiAssistTranscribeUi(ui.str("choices")!!, ui.bool("bell")),
      uiLanguage = o.str("uiLanguage")!!, where = o.str("where")!!,
    )
  }

  private fun audio(a: AiAssistTranscribeAudio) = buildJsonObject {
    put("uri", a.uri); put("bytes", a.bytes); putOpt("fingerprint", a.fingerprint)
  }

  private fun audio(o: JsonObject) = AiAssistTranscribeAudio(o.str("uri")!!, o.long("bytes")!!, o.str("fingerprint"))

  private fun receipt(r: AiAssistTranscriptionReceipt) = buildJsonObject {
    put("currency", r.currency); put("spentMicros", r.spentMicros); put("reservedMicros", r.reservedMicros)
    put("uncertainMicros", r.uncertainMicros); put("uncertainChunks", r.uncertainChunks); put("skippedChunks", r.skippedChunks)
    put("chunks", r.chunks); put("spent", r.spent); put("cost", r.cost)
  }

  private fun receipt(o: JsonObject) = AiAssistTranscriptionReceipt(
    currency = o.str("currency")!!, spentMicros = o.long("spentMicros")!!, reservedMicros = o.long("reservedMicros")!!,
    uncertainMicros = o.long("uncertainMicros")!!, uncertainChunks = o.long("uncertainChunks")!!.toInt(),
    skippedChunks = o.long("skippedChunks")!!.toInt(), chunks = o.long("chunks")!!.toInt(), spent = o.bool("spent"),
    cost = o.str("cost")!!,
  )

  private fun part(p: AiAssistTranscribePart) = buildJsonObject {
    put("startMillis", p.startMillis); put("endMillis", p.endMillis); put("bytes", p.bytes)
    put("fileKey", p.fileKey); put("sha256", p.sha256); put("split", p.split)
  }

  private fun part(o: JsonObject) = AiAssistTranscribePart(
    o.long("startMillis")!!, o.long("endMillis")!!, o.long("bytes")!!, o.str("fileKey") ?: "", o.str("sha256") ?: "", o.bool("split"),
  )

  fun encodeText(text: String?): ByteArray = JsonPrimitive(text).toString().toByteArray()

  fun decodeText(bytes: ByteArray): String? =
    json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonPrimitive.contentOrNull

  fun encodePiece(c: AiAssistTranscriptionChunk?, segments: List<AiAssistTimedSegment>): ByteArray =
    buildJsonObject {
      c?.let { put("chunk", chunk(it)) }
      put("segments", JsonArray(segments.map(::segment)))
    }.toString().toByteArray()

  fun decodePiece(bytes: ByteArray, chunks: MutableList<AiAssistTranscriptionChunk>, segments: MutableList<AiAssistTimedSegment>) {
    val o = json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject
    o.obj("chunk")?.let { chunks += chunk(it) }
    o.arr("segments").forEach { segments += segment(it.jsonObject) }
  }

  private fun chunk(c: AiAssistTranscriptionChunk) = buildJsonObject {
    put("index", c.index); put("startMillis", c.startMillis); put("endMillis", c.endMillis); put("status", c.status)
    putOpt("service", c.service); putOpt("model", c.model); putOpt("timing", c.timing); putOpt("text", c.text)
  }

  private fun chunk(o: JsonObject) = AiAssistTranscriptionChunk(
    o.long("index")!!.toInt(), o.long("startMillis")!!, o.long("endMillis")!!, o.str("status")!!,
    o.str("service"), o.str("model"), o.str("timing"), o.str("text"),
  )

  private fun segment(s: AiAssistTimedSegment) = buildJsonObject {
    put("startMillis", s.startMillis); put("endMillis", s.endMillis); put("text", s.text)
    put("words", JsonArray(s.words.map(::word)))
    putOpt("noSpeechProb", s.noSpeechProb); putOpt("avgLogProb", s.avgLogProb); put("chunk", s.chunk)
  }

  private fun segment(o: JsonObject) = AiAssistTimedSegment(
    o.long("startMillis")!!, o.long("endMillis")!!, o.str("text")!!, o.arr("words").map { word(it.jsonObject) },
    o.double("noSpeechProb"), o.double("avgLogProb"), o.long("chunk")!!.toInt(),
  )

  private fun word(w: AiAssistTimedWord) = buildJsonObject {
    put("text", w.text); put("startMillis", w.startMillis); put("endMillis", w.endMillis); putOpt("confidence", w.confidence)
  }

  private fun word(o: JsonObject) = AiAssistTimedWord(o.str("text")!!, o.long("startMillis")!!, o.long("endMillis")!!, o.double("confidence"))

  fun service(s: AiAssistTranscribeService) = buildJsonObject {
    put("service", s.service); put("model", s.model); put("timing", s.timing); put("cost", s.cost)
    put("vocabulary", s.vocabulary); put("auto", s.auto); putOpt("microsPerMinute", s.microsPerMinute)
    put("maxBytes", s.maxBytes); put("billing", s.billing.id); put("keyRevision", s.keyRevision)
    put("minimumBillableMillis", s.minimumBillableMillis)
  }

  fun service(o: JsonObject) = AiAssistTranscribeService(
    service = o.str("service")!!, model = o.str("model")!!, timing = o.str("timing")!!, cost = o.str("cost")!!,
    vocabulary = o.bool("vocabulary"), auto = o.bool("auto"), microsPerMinute = o.long("microsPerMinute"),
    maxBytes = o.long("maxBytes")!!, billing = AiKeyBilling.of(o.str("billing")), keyRevision = o.long("keyRevision")!!,
    minimumBillableMillis = o.long("minimumBillableMillis") ?: 0,
  )

  private fun attempt(a: AiAssistTranscribeAttempt) = buildJsonObject {
    put("attemptId", a.attemptId); put("packageName", a.packageName); put("jobId", a.jobId); put("index", a.index)
    put("part", part(a.part)); put("service", service(a.service)); put("reservedMicros", a.reservedMicros)
    put("request", request(a.request)); put("dispatched", a.dispatched)
  }

  private fun attempt(o: JsonObject) = AiAssistTranscribeAttempt(
    attemptId = o.str("attemptId")!!, packageName = o.str("packageName")!!, jobId = o.str("jobId")!!,
    index = o.long("index")!!.toInt(), part = part(o.obj("part")!!), service = service(o.obj("service")!!),
    reservedMicros = o.long("reservedMicros")!!, request = request(o.obj("request")!!), dispatched = o.bool("dispatched"),
  )

  private fun control(c: AiAssistTranscribeControl) = buildJsonObject {
    putOpt("decisionId", c.decisionId)
    put("quotas", buildJsonObject {
      c.quotas.forEach { (k, q) ->
        put(k, buildJsonObject { putOpt("eligibleAt", q.eligibleAt); put("checkAt", q.checkAt); put("failures", q.failures) })
      }
    })
    put("previousResults", buildJsonObject { c.previousResults.forEach { (k, v) -> put(k, v) } })
    c.quote?.let { q ->
      put("quote", buildJsonObject {
        put("service", q.service); put("model", q.model); put("keyRevision", q.keyRevision)
        putOpt("estimatedMicros", q.estimatedMicros); put("currency", q.currency)
      })
    }
    putOpt("waitRoute", c.waitRoute)
    put("consentRevision", c.consentRevision)
    putOpt("fallbackRoute", c.fallbackRoute)
    putOpt("checkAt", c.checkAt)
    put("approvedCeilings", buildJsonObject { c.approvedCeilings.forEach { (k, v) -> put(k, v) } })
    putOpt("waitTiming", c.waitTiming)
  }

  private fun control(o: JsonObject) = AiAssistTranscribeControl(
    decisionId = o.str("decisionId"),
    quotas = o.obj("quotas").orEmpty().mapValues { (_, v) ->
      val q = v.jsonObject
      AiAssistServiceQuota(q.long("eligibleAt"), q.long("checkAt")!!, q.long("failures")!!.toInt())
    },
    previousResults = o.obj("previousResults").orEmpty().mapValues { (_, v) -> v.jsonPrimitive.longOrNull!! },
    quote = o.obj("quote")?.let { q ->
      AiAssistSpendQuote(q.str("service")!!, q.str("model")!!, q.long("keyRevision")!!, q.long("estimatedMicros"), q.str("currency")!!)
    },
    waitRoute = o.str("waitRoute"),
    consentRevision = o.long("consentRevision") ?: 0,
    fallbackRoute = o.str("fallbackRoute"),
    checkAt = o.long("checkAt"),
    approvedCeilings = o.obj("approvedCeilings").orEmpty().mapValues { (_, v) -> v.jsonPrimitive.longOrNull!! },
    waitTiming = o.str("waitTiming"),
  )

  // ── aiuti ─────────────────────────────────────────────────────────────────────────────────────────────────

  private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

  private fun JsonObjectBuilder.putOpt(key: String, value: String?) { if (value != null) put(key, value) }
  private fun JsonObjectBuilder.putOpt(key: String, value: Long?) { if (value != null) put(key, value) }
  private fun JsonObjectBuilder.putOpt(key: String, value: Double?) { if (value != null) put(key, value) }

  private fun JsonObject.prim(key: String): JsonPrimitive? = (this[key] as? JsonElement)?.takeUnless { it is JsonNull } as? JsonPrimitive
  private fun JsonObject.str(key: String): String? = prim(key)?.contentOrNull
  private fun JsonObject.long(key: String): Long? = prim(key)?.longOrNull
  private fun JsonObject.double(key: String): Double? = prim(key)?.doubleOrNull
  private fun JsonObject.bool(key: String): Boolean = prim(key)?.booleanOrNull ?: false
  private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
  private fun JsonObject.arr(key: String): JsonArray = (this[key] as? JsonArray) ?: JsonArray(emptyList())
  private fun JsonObject.strings(key: String): List<String> = arr(key).map { it.jsonPrimitive.content }
}
