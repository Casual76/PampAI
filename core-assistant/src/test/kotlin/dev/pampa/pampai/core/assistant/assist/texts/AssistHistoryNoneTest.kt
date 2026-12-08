package dev.pampa.pampai.core.assistant.assist.texts

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.runtime.FreeOnlyGuard
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * F12.pampai.4c · Promessa assoluta di `history = none` su Room WAL su file vero + [TinyHttpServer]:
 * sentinelle distinte in scrittura (`proofread`, `clarify`, `custom` + istruzione, `translate`), testo del campo
 * (`field`), dettatura (grezzo, ripulito, vocabolario, contesto prima del cursore), risposta modello e corpo errore
 * 500. Dopo riuscita, fallita, annullata a meta' stream, scaduta (timeout) e simulazione morte processo (chiusura
 * brusca + riapertura DB/host): **ZERO** occorrenze in Room, `-wal`, `-shm`, tutte le tabelle, `noBackupFilesDir`,
 * `filesDir`, `cacheDir`, diagnostica e log — sia con Room aperto sia dopo chiusura!
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistHistoryNoneTest {

  class NoneGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(KEYBOARD)
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = "Fluid Keyboard"

    companion object {
      @Volatile var current: AiAssistHost? = null
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()

  private enum class HttpMode { OK, ERROR_500, HOLD_AFTER_CHUNK, HOLD_SILENT }

  private fun occurrences(root: File, sentinels: List<String>): List<String> =
    root.walkTopDown().filter { it.isFile }.mapNotNull { file ->
      // Sol #12: mai ignorare silenziosamente file illeggibili nell'audit delle sentinelle.
      val bytes = file.readBytes()
      sentinels.firstOrNull { s ->
        indexOf(bytes, s.toByteArray(Charsets.UTF_8)) >= 0 || indexOf(bytes, s.toByteArray(Charsets.UTF_16LE)) >= 0
      }?.let { "${file.name}: $it" }
    }.toList()

  private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
    if (needle.isEmpty() || needle.size > haystack.size) return -1
    outer@ for (i in 0..haystack.size - needle.size) {
      for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
      return i
    }
    return -1
  }

  private fun logOccurrences(sentinels: List<String>): List<String> =
    ShadowLog.getLogs().mapNotNull { item ->
      val combined = "${item.tag} ${item.msg} ${item.throwable?.message.orEmpty()}"
      sentinels.firstOrNull { combined.contains(it) }?.let { "log(${item.tag}): $it" }
    }

  private fun voicedWav(samples: Int = 800): ByteArray {
    val dataBytes = samples * 2L
    val out = ByteArray(AiAssistDictation.WavHeaderBytes + dataBytes.toInt())
    System.arraycopy(AiAssistDictation.wavHeader(dataBytes), 0, out, 0, AiAssistDictation.WavHeaderBytes)
    for (i in 0 until samples) {
      val s = if (i % 2 == 0) 2500 else -2500
      out[AiAssistDictation.WavHeaderBytes + i * 2] = (s and 0xFF).toByte()
      out[AiAssistDictation.WavHeaderBytes + i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
    }
    return out
  }

  private fun call(provider: NoneGate, method: String, json: String): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString("json", json) })
    return Json.parseToJsonElement(out.getString("json")!!).jsonObject
  }

  private fun waitEvents(provider: NoneGate, requestId: String): List<JsonObject> {
    val seen = ArrayList<JsonObject>()
    val deadline = System.currentTimeMillis() + 20_000
    var after = 0L
    while (System.currentTimeMillis() < deadline) {
      val poll = call(provider, "assist_poll", """{"requestId":"$requestId","after":$after}""")
      val batch = (poll["events"] as JsonArray).map { it.jsonObject }
      seen += batch
      batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
      if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
      Thread.sleep(20)
    }
    error("non finita: $seen")
  }

  private fun openWalDb(name: String): PampaiDatabase =
    Room.databaseBuilder(context, PampaiDatabase::class.java, name)
      .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
      .build()

  private fun mountProvider(host: AiAssistHost): NoneGate {
    NoneGate.current = host
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.none-${UUID.randomUUID()}"
      name = NoneGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    return Robolectric.buildContentProvider(NoneGate::class.java).create(info).get()
  }

  private fun assertTablesEmpty(db: PampaiDatabase, expectReceipts: Boolean = false) {
    val r = db.openHelper.readableDatabase
    val zeroTables = mutableListOf(
      "conversations", "messages", "runs", "memories",
      "assist_history", "assist_chats", "assist_chat_turns", "usage_events",
    )
    if (!expectReceipts) zeroTables += "dictation_receipts"
    zeroTables.forEach { tbl ->
      r.query("SELECT COUNT(*) FROM $tbl").use { c ->
        c.moveToFirst()
        assertEquals("tabella $tbl deve essere vuota", 0, c.getInt(0))
      }
    }
  }

  @Test
  fun writingAndFieldNoneLeaveZeroTrace() = runBlocking<Unit> {
    ShadowLog.clear()
    val sProof = "SNT-PROOF-4C-A1"
    val sClarify = "SNT-CLARIFY-4C-B2"
    val sCustom = "SNT-CUSTOM-4C-C3"
    val sInstr = "SNT-INSTR-4C-D4"
    val sTrans = "SNT-TRANS-4C-E5"
    val sField = "SNT-FIELD-4C-F6"
    val sAns = "SNT-ANSWER-4C-G7"
    val sErr = "SNT-ERR500-4C-H8"
    val sentinels = listOf(sProof, sClarify, sCustom, sInstr, sTrans, sField, sAns, sErr)

    val dbName = "assist-none-write-${System.nanoTime()}.db"
    var db = openWalDb(dbName)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val server = TinyHttpServer()
    val modeRef = AtomicReference(HttpMode.OK)
    val holdLatch = AtomicReference(CountDownLatch(1))
    val chunkSent = AtomicReference(CountDownLatch(1))
    val httpCalls = AtomicInteger()

    server.handle("/chat/completions") { _, r ->
      httpCalls.incrementAndGet()
      when (modeRef.get()) {
        HttpMode.OK -> {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Risultato $sAns\"},\"finish_reason\":null}]}\n\n" +
              "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}\n\n" +
              "data: [DONE]\n\n",
          )
        }
        HttpMode.ERROR_500 -> r.reply(500, "{\"error\":{\"message\":\"guasto $sErr\"}}")
        HttpMode.HOLD_AFTER_CHUNK -> {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("data: {\"choices\":[{\"delta\":{\"content\":\"Meta stream $sAns \"},\"finish_reason\":null}]}\n\n")
          chunkSent.get().countDown()
          holdLatch.get().await(20, TimeUnit.SECONDS)
        }
        HttpMode.HOLD_SILENT -> {
          chunkSent.get().countDown()
          holdLatch.get().await(20, TimeUnit.SECONDS)
        }
      }
    }

    val httpProvider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova-none") {
      override val id = ProviderId.GROQ
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
    }
    val readyProvider = ReadyProvider(httpProvider, "modello-finto", "whisper-finto", "router-finto")

    fun buildHost(database: PampaiDatabase): Pair<AiAssistHost, NoneGate> {
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(database), database)
      val kit = ExecutorKit(context, database, scope, providers = { listOf(readyProvider) }, budgets = budgets)
      val chatStore = AssistChatStore({ database })
      val history = AssistHistoryStore({ database.assistHistory() }, Dispatchers.IO, {})
      val h = PampaiAssistHosting.build(context, kit.executor, history, { ReadyState(true) }, devBuild = true, texts = AiAssistTextChats(chatStore))
      h.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
      return h to mountProvider(h)
    }

    var host: AiAssistHost? = null
    try {
      val (h1, p1) = buildHost(db)
      host = h1
      db.openHelper.readableDatabase.query("PRAGMA journal_mode").use { c ->
        c.moveToFirst()
        assertEquals("wal", c.getString(0).lowercase())
      }

      // 1. Riuscite: proofread, clarify, custom+instruction, translate, answer+field (tutte history=none)
      modeRef.set(HttpMode.OK)
      val okRequests = listOf(
        """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"proofread","input":"Testo $sProof con errore."},"tools":"none","lang":"it","timeoutMillis":20000}""",
        """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"clarify","input":"Testo $sClarify da chiarire."},"tools":"none","lang":"it","timeoutMillis":20000}""",
        """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"custom","instruction":"Istruzione $sInstr","input":"Testo $sCustom da riscrivere."},"tools":"none","lang":"it","timeoutMillis":20000}""",
        """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"en","input":"Buongiorno, questo e' il testo $sTrans da tradurre."},"tools":"none","lang":"it","timeoutMillis":20000}""",
        """{"protocol":5,"history":"none","task":{"kind":"answer","input":"Domanda veloce su $sProof"},"field":{"text":"Campo privato $sField","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""",
      )
      okRequests.forEach { req ->
        val start = call(p1, "assist_ask", req)
        val end = waitEvents(p1, start["requestId"]!!.jsonPrimitive.content).last()
        assertEquals(end.toString(), "done", end["type"]?.jsonPrimitive?.content)
      }

      // 2. Fallita (HTTP 500 con corpo errore sentinella)
      modeRef.set(HttpMode.ERROR_500)
      val errStart = call(p1, "assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"proofread","input":"Errore $sProof"},"tools":"none","lang":"it","timeoutMillis":20000}""")
      assertEquals("failed", waitEvents(p1, errStart["requestId"]!!.jsonPrimitive.content).last()["type"]?.jsonPrimitive?.content)

      // 3. Annullata a meta' stream
      modeRef.set(HttpMode.HOLD_AFTER_CHUNK)
      chunkSent.set(CountDownLatch(1))
      holdLatch.set(CountDownLatch(1))
      val cancelStart = call(p1, "assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"clarify","input":"Annulla $sClarify"},"tools":"none","lang":"it","timeoutMillis":20000}""")
      val cancelId = cancelStart["requestId"]!!.jsonPrimitive.content
      assertTrue(chunkSent.get().await(10, TimeUnit.SECONDS))
      call(p1, "assist_cancel", """{"requestId":"$cancelId"}""")
      assertEquals("failed", waitEvents(p1, cancelId).last()["type"]?.jsonPrimitive?.content)
      holdLatch.get().countDown()

      // 4. Scaduta (timeout 1s)
      modeRef.set(HttpMode.HOLD_SILENT)
      chunkSent.set(CountDownLatch(1))
      holdLatch.set(CountDownLatch(1))
      val toStart = call(p1, "assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"en","input":"Scaduta $sTrans"},"tools":"none","lang":"it","timeoutMillis":1000}""")
      assertEquals("timeout", waitEvents(p1, toStart["requestId"]!!.jsonPrimitive.content).last()["code"]?.jsonPrimitive?.content)
      holdLatch.get().countDown()

      // 5. Simulazione morte processo a meta' stream: chiusura brusca + riapertura DB e nuovo host
      modeRef.set(HttpMode.HOLD_AFTER_CHUNK)
      chunkSent.set(CountDownLatch(1))
      holdLatch.set(CountDownLatch(1))
      call(p1, "assist_ask", """{"protocol":5,"history":"none","task":{"kind":"answer","input":"Morte $sCustom"},"field":{"text":"Campo morte $sField","yes":"question"},"tools":"none","lang":"it","timeoutMillis":20000}""")
      assertTrue(chunkSent.get().await(10, TimeUnit.SECONDS))
      h1.cancelAll()
      holdLatch.get().countDown()
      delay(200)
      db.close()

      // Riapertura DB e host dopo morte processo
      db = openWalDb(dbName)
      val (h2, _) = buildHost(db)
      host = h2
      delay(200)

      assertTablesEmpty(db, expectReceipts = false)
      assertTrue("WAL presente con Room aperto", context.getDatabasePath("$dbName-wal").exists())
      assertEquals("zero sentinelle nei log", emptyList<String>(), logOccurrences(sentinels))
      assertEquals("zero sentinelle su disco (Room aperto)", emptyList<String>(), occurrences(context.dataDir, sentinels))
    } finally {
      holdLatch.get().countDown()
      host?.cancelAll()
      NoneGate.current = null
      server.close()
      scope.cancel()
      db.close()
    }
    assertEquals("zero sentinelle su disco (Room chiuso)", emptyList<String>(), occurrences(context.dataDir, sentinels))
    context.deleteDatabase(dbName)
    Unit
  }

  @Test
  fun dictationNoneLeavesZeroTrace() = runBlocking<Unit> {
    ShadowLog.clear()
    val sRaw = "SNT-DICT-RAW-9A"
    val sClean = "SNT-DICT-CLEAN-9B"
    val sVocab = "SNT-VOCAB-9C"
    val sCtx = "SNT-CURSOR-9D"
    val sErr = "SNT-DICTERR-9E"
    val sentinels = listOf(sRaw, sClean, sVocab, sCtx, sErr)

    val dbName = "assist-none-dict-${System.nanoTime()}.db"
    var db = openWalDb(dbName)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val server = TinyHttpServer()
    val modeRef = AtomicReference(HttpMode.OK)
    val holdLatch = AtomicReference(CountDownLatch(1))
    val sttEntered = AtomicReference(CountDownLatch(1))

    server.handle("/audio/transcriptions") { _, r ->
      sttEntered.get().countDown()
      when (modeRef.get()) {
        HttpMode.HOLD_SILENT -> {
          holdLatch.get().await(20, TimeUnit.SECONDS)
          r.reply(200, """{"text":"$sRaw"}""")
        }
        else -> r.reply(200, """{"text":"ehm $sRaw"}""")
      }
    }
    server.handle("/chat/completions") { _, r ->
      when (modeRef.get()) {
        HttpMode.ERROR_500 -> r.reply(500, """{"error":{"message":"errore pulizia $sErr"}}""")
        else -> {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Ripulito $sClean.\"},\"finish_reason\":null}]}\n\n" +
              "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":4,\"total_tokens\":12}}\n\n" +
              "data: [DONE]\n\n",
          )
        }
      }
    }

    val httpProvider = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova-dict") {
      override val id = ProviderId.GROQ
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
        val fields = linkedMapOf("model" to options.model, "response_format" to "json", "temperature" to "0")
        options.language?.let { fields["language"] = it }
        options.prompt?.takeIf { it.isNotBlank() }?.let { fields["prompt"] = it }
        val resp = http.postMultipart(
          url = "${server.base}/audio/transcriptions",
          headers = emptyMap(),
          fields = fields,
          file = audio,
          fileMime = mime,
          fileName = audio.name,
        )
        val text = resp.body?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
        return Transcript(text = text, language = options.language ?: "it")
      }
    }
    val readyProvider = ReadyProvider(httpProvider, "modello-finto", "whisper-finto", "router-finto")
    val wavBytes = voicedWav()
    val audioMap = ConcurrentHashMap<String, ByteArray>()
    val reader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = if (authority == "$KEYBOARD.ai.attach") KEYBOARD else null
      override fun open(uri: String): AiAssistIncoming {
        val data = audioMap[uri] ?: throw FileNotFoundException()
        val s = ByteArrayInputStream(data)
        return object : AiAssistIncoming {
          override val stream: InputStream = s
          override fun checkError() = Unit
          override fun close() = s.close()
        }
      }
    }
    val temps = PampaiAssistAudioTemps(context)

    fun buildHost(database: PampaiDatabase): Pair<AiAssistHost, NoneGate> {
      val freeOnly = FreeOnlyGuard(settings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) }, catalogue = { null }, clock = System::currentTimeMillis)
      val budgets = RuntimeBudgetCoordinator(BudgetLedger(database), database, freeOnly)
      val kit = ExecutorKit(context, database, scope, providers = { listOf(readyProvider) }, budgets = budgets)
      val transcriber = PampaiAssistTranscriber(
        providers = { listOf(readyProvider) },
        settings = { AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = false)) },
        freeOnly = freeOnly,
        budgets = budgets,
      )
      val receipts = PampaiAssistDictationReceipts({ database })
      val chatStore = AssistChatStore({ database })
      val history = AssistHistoryStore({ database.assistHistory() }, Dispatchers.IO, {})
      val h = PampaiAssistHosting.build(
        context, kit.executor, history, { ReadyState(true) }, devBuild = true,
        texts = AiAssistTextChats(chatStore),
        dictation = AiAssistDictationHost(transcriber, reader, temps, receipts),
      )
      h.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
      return h to mountProvider(h)
    }

    var host: AiAssistHost? = null
    try {
      val (h1, p1) = buildHost(db)
      host = h1

      fun req(name: String, opId: String = AiAssistDictation.newOpId()): String {
        val uri = "content://$KEYBOARD.ai.attach/f/$name"
        audioMap[uri] = wavBytes
        return """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"it","style":"clean","vocabulary":["$sVocab"],"context":{"text":"Prima del cursore $sCtx","yes":"dictation"},"audio":{"uri":"$uri","mime":"audio/wav","size":${wavBytes.size}}}}"""
      }

      // 1. Dettatura riuscita (raw + clean)
      modeRef.set(HttpMode.OK)
      val ok = call(p1, "dictate", req("d1.wav"))
      assertEquals("clean", waitEvents(p1, ok["requestId"]!!.jsonPrimitive.content).last()["outcome"]?.jsonPrimitive?.content)

      // 2. Pulizia fallita (HTTP 500 con corpo errore sentinella -> torna raw)
      modeRef.set(HttpMode.ERROR_500)
      val raw = call(p1, "dictate", req("d2.wav"))
      assertEquals("raw", waitEvents(p1, raw["requestId"]!!.jsonPrimitive.content).last()["outcome"]?.jsonPrimitive?.content)

      // 3. Annullata durante trascrizione
      modeRef.set(HttpMode.HOLD_SILENT)
      sttEntered.set(CountDownLatch(1))
      holdLatch.set(CountDownLatch(1))
      val opCancel = AiAssistDictation.newOpId()
      val cStart = call(p1, "dictate", req("d3.wav", opCancel))
      assertTrue(sttEntered.get().await(10, TimeUnit.SECONDS))
      call(p1, "dictate_cancel", """{"opId":"$opCancel"}""")
      assertEquals("cancelled", waitEvents(p1, cStart["requestId"]!!.jsonPrimitive.content).last()["code"]?.jsonPrimitive?.content)
      holdLatch.get().countDown()

      // 4. Simulazione morte processo durante trascrizione + riapertura DB e host
      modeRef.set(HttpMode.HOLD_SILENT)
      sttEntered.set(CountDownLatch(1))
      holdLatch.set(CountDownLatch(1))
      val opDie = AiAssistDictation.newOpId()
      call(p1, "dictate", req("d4.wav", opDie))
      assertTrue(sttEntered.get().await(10, TimeUnit.SECONDS))
      h1.cancelAll()
      holdLatch.get().countDown()
      delay(200)
      db.close()

      db = openWalDb(dbName)
      val (h2, _) = buildHost(db)
      host = h2
      delay(200)

      assertTablesEmpty(db, expectReceipts = true)
      assertTrue("ricevute senza contenuto presenti", db.dictationReceipts().all().size >= 3)
      assertTrue("cartella dictation pulita", temps.dir.listFiles().orEmpty().isEmpty())
      assertEquals("zero sentinelle nei log", emptyList<String>(), logOccurrences(sentinels))
      assertEquals("zero sentinelle su disco (Room aperto)", emptyList<String>(), occurrences(context.dataDir, sentinels))
    } finally {
      holdLatch.get().countDown()
      host?.cancelAll()
      NoneGate.current = null
      server.close()
      scope.cancel()
      db.close()
    }
    assertEquals("zero sentinelle su disco (Room chiuso)", emptyList<String>(), occurrences(context.dataDir, sentinels))
    context.deleteDatabase(dbName)
    Unit
  }

  private companion object {
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
  }
}
