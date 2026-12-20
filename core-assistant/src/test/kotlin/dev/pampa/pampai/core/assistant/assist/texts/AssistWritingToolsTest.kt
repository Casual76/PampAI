package dev.pampa.pampai.core.assistant.assist.texts

import dev.pampa.pampai.core.assistant.wireText
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.room.Room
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
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscript
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistDictationReceipts
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.ExecutorKit
import dev.pampa.pampai.core.assistant.assist.FakeModel
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4c · Strumenti di scrittura protocollo 5 (`proofread`, `clarify`, `custom`, `summarize`, `translate`),
 * rilevatore locale [TextLanguageDetector] + consegna di `sink.textLanguage(tag)` in `done.textLang`, nessuna
 * doppia cornice, nessuna riga `Lingua della risposta:`, preambolo minimale PA-21 e `tools = none`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistWritingToolsTest {

  class WritingGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(caller)
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = "Fluid Keyboard"

    companion object {
      @Volatile var current: AiAssistHost? = null
      @Volatile var caller: String = AiAssistPolicy.KeyboardPackage
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val model = FakeModel()
  private lateinit var exec: ExecutorKit
  private lateinit var host: AiAssistHost
  private lateinit var provider: WritingGate
  private lateinit var tempDir: File

  @Before fun setUp() {
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
    tempDir = Files.createTempDirectory("writing-tools").toFile()
    exec = ExecutorKit(context, db, scope, model = model)
    val chatStore = AssistChatStore({ db })
    val history = AssistHistoryStore({ db.assistHistory() }, Dispatchers.IO, {})
    val dummyReader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = null
      override fun open(uri: String): AiAssistIncoming = error("non usato")
    }
    val dummyTranscriber = object : AiAssistTranscriber {
      override fun capabilities(caller: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller) = null
      override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript = error("non usato")
    }
    host = PampaiAssistHosting.build(
      context = context,
      executor = exec.executor,
      history = history,
      ready = { ReadyState(true) },
      devBuild = true,
      texts = AiAssistTextChats(chatStore),
      dictation = AiAssistDictationHost(dummyTranscriber, dummyReader, PampaiAssistAudioTemps(tempDir), InMemoryAiAssistDictationReceipts()),
    )
    host.setAppConsent(AiAssistPolicy.KeyboardPackage, AiAssistConsentState.Allowed)
    host.setAppConsent(NOTES, AiAssistConsentState.Allowed)
    WritingGate.current = host
    WritingGate.caller = AiAssistPolicy.KeyboardPackage
    val info = ProviderInfo().apply {
      authority = "${context.packageName}.ai.assist.write-${UUID.randomUUID()}"
      name = WritingGate::class.java.name
      packageName = context.packageName
      exported = true
    }
    provider = Robolectric.buildContentProvider(WritingGate::class.java).create(info).get()
  }

  @After fun tearDown() {
    host.cancelAll()
    WritingGate.current = null
    scope.cancel()
    db.close()
    tempDir.deleteRecursively()
  }

  private fun call(method: String, json: String): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString("json", json) })
    return Json.parseToJsonElement(out.getString("json")!!).jsonObject
  }

  private fun events(requestId: String): List<JsonObject> {
    val seen = ArrayList<JsonObject>()
    val deadline = System.currentTimeMillis() + 20_000
    var after = 0L
    while (System.currentTimeMillis() < deadline) {
      val poll = call("assist_poll", """{"requestId":"$requestId","after":$after}""")
      val batch = (poll["events"] as JsonArray).map { it.jsonObject }
      seen += batch
      batch.lastOrNull()?.get("seq")?.jsonPrimitive?.content?.toLong()?.let { after = it }
      if (poll["finished"]?.jsonPrimitive?.content == "true") return seen
      Thread.sleep(20)
    }
    error("non finita: $seen")
  }

  private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content

  private fun systemOf(index: Int): String =
    model.requests[index].messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }

  private fun userOf(index: Int): String =
    model.requests[index].messages.filterIsInstance<Message.User>().joinToString("\n") { it.text }

  @Test
  fun proofreadClarifyCustomSingleFrame() {
    model.stream = { listOf(FakeModel.text("Testo sistemato."), FakeModel.finish()) }
    // proofread
    val r1 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"proofread","input":"Ciao, questo e un testo con un pò di errori."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r1.str("requestId")!!).last().str("type"))
    // clarify
    val r2 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"clarify","input":"Allora diciamo che praticamente domani andiamo."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r2.str("requestId")!!).last().str("type"))
    // custom
    val r3 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"custom","instruction":"Rendi piu' formale","input":"Ciao, ci vediamo alle tre."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r3.str("requestId")!!).last().str("type"))
    // summarize (via Pampa Notes che ha ScopeSummarize)
    WritingGate.caller = NOTES
    val r4 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"summarize","style":"key_points","input":"Primo punto lungo e dettagliato. Secondo punto molto importante."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r4.str("requestId")!!).last().str("type"))

    assertEquals(4, model.requests.size)
    for (i in 0..3) {
      val req = model.requests[i]
      assertTrue("tools sempre vuoti ($i)", req.tools.isEmpty())
      val sys = systemOf(i)
      val usr = userOf(i)
      assertFalse("niente Lingua della risposta ($i): $sys", sys.contains("Lingua della risposta"))
      assertFalse("niente preambolo 'rispondi solo a lei' ($i): $sys", sys.contains("rispondi solo a lei"))
      assertTrue("regole engine intatte ($i): $sys", sys.contains("You are Aria's writing tool."))
      // Mai doppia cornice <text-…>: esattamente 1 blocco di apertura nel messaggio utente!
      assertEquals("una sola cornice <text-...> ($i): $usr", 1, Regex("<text-[0-9a-f]+>").findAll(usr).count())
    }
    assertTrue("istruzione custom incorniciata", Regex("<instruction-[0-9a-f]+>").containsMatchIn(systemOf(2)))
  }

  @Test
  fun translateDetectsSourceLanguage() {
    model.stream = { listOf(FakeModel.text("Good morning, how are you today?"), FakeModel.finish()) }
    // 1. Senza textLang -> TextLanguageDetector rileva "it" e lo consegna in done.textLang senza 2a chiamata!
    val r1 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"en","input":"Buongiorno, come stai oggi? Vorrei sapere se hai ricevuto il messaggio."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    val done1 = events(r1.str("requestId")!!).last()
    assertEquals("done", done1.str("type"))
    assertEquals("Good morning, how are you today?", done1.str("text"))
    assertEquals("it", done1.str("textLang"))
    assertEquals("una sola chiamata al modello", 1, model.requests.size)
    assertFalse(systemOf(0).contains("Lingua della risposta"))
    assertTrue(model.requests[0].tools.isEmpty())

    // 2. Testo greco senza textLang -> rileva "el"
    model.stream = { listOf(FakeModel.text("Ciao mondo"), FakeModel.finish()) }
    val r2 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"it","input":"Καλημέρα, πώς είσαι σήμερα;"},"tools":"none","lang":"it","timeoutMillis":20000}""")
    val done2 = events(r2.str("requestId")!!).last()
    assertEquals("el", done2.str("textLang"))
    assertEquals(2, model.requests.size)

    // 3. Con textLang gia' passato ("fr") -> lo rispetta senza sovrascrivere
    val r3 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","textLang":"fr","targetLang":"it","input":"Bonjour, merci beaucoup."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    val done3 = events(r3.str("requestId")!!).last()
    assertEquals("fr", done3.str("textLang"))

    // 4. Testo troppo corto/solo numeri -> textLang nullo (niente falsi positivi)
    val r4 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"en","input":"12345 67890"},"tools":"none","lang":"it","timeoutMillis":20000}""")
    val done4 = events(r4.str("requestId")!!).last()
    assertNull("nessuna lingua finta su numeri", done4.str("textLang"))
  }

  @Test
  fun detectorCoversNonLatinAndLatin() {
    val samples = mapOf(
      "el" to "Καλημέρα, τι κάνεις σήμερα;",
      "ru" to "Привет, как дела? Сегодня хорошая погода.",
      "uk" to "Привіт, як справи? Це український текст із літерами ї та є.",
      "ar" to "مرحبا كيف حالك اليوم؟ أتمنى لك يوما سعيدا",
      "he" to "שלום, מה שלומך היום? תודה רבה",
      "hi" to "नमस्ते, आप आज कैसे हैं? धन्यवाद",
      "ko" to "안녕하세요, 오늘 기분이 어떠세요?",
      "ja" to "こんにちは、今日はとてもいい天気ですね。",
      "zh" to "你好，今天天气非常好，谢谢你的帮助。",
      "th" to "สวัสดีครับ วันนี้สบายดีไหมครับ",
      "it" to "Ciao, grazie mille per il messaggio, ci vediamo domani perché non posso oggi.",
      "en" to "Hello, thank you for your message, we should meet tomorrow because the weather is nice.",
      "fr" to "Bonjour, merci beaucoup pour votre message, je voudrais savoir où nous sommes.",
      "es" to "¡Hola! ¿Cómo estás hoy? Muchas gracias por tu ayuda con este problema.",
      "de" to "Guten Tag, vielen Dank für Ihre Nachricht, das ist eine sehr große Hilfe.",
      "pt" to "Olá, muito obrigado pela sua mensagem, não podemos ir amanhã com vocês.",
      "nl" to "Goedemorgen, bedankt voor het bericht, wij hebben vandaag ook tijd om te gaan.",
      "ro" to "Bună ziua, mulțumesc frumos pentru mesaj, astăzi mergem împreună în oraș.",
      "pl" to "Dzień dobry, bardzo dziękuję za wiadomość, dzisiaj też możemy się spotkać.",
    )
    samples.forEach { (expected, text) ->
      assertEquals("lingua attesa $expected per: $text", expected, TextLanguageDetector.detect(text))
    }

    // Casi ambigui, troppo corti, solo numeri o URL/email -> null
    listOf("", "   ", "42", "12345-6789", "ok", "bar", "https://example.com/path", "mario@example.com").forEach { text ->
      assertNull("doveva essere null per '$text'", TextLanguageDetector.detect(text))
    }
  }

  /** Sol #9 + Opus #5: nessun falso positivo su cifre Unicode, scritture condivise ambigue o nomi brevi. */
  @Test
  fun detectorRejectsAmbiguousAndUnicodeDigits() {
    listOf(
      "١٢٣٤٥٦", // cifre arabo-indiane (non lettere!)
      "Добар дан", // serbo/cirillico senza segnali ru/uk
      "Љубав и ћевапи у Београду", // serbo con caratteri esclusivi
      "سلام چطوری گلم خوبی", // persiano con چ/گ/ی
      "سلام دوست من", // persiano con sole lettere condivise con l'arabo (G2-09)
      "شکریہ آپ کیسے ہیں", // urdu con ک/ی/ہ/ں
      "नमस्कार महाराष्ट्र स्वागत", // devanagari senza parole funzione hindi
      "नमस्ते नेपाल", // nepalese col saluto condiviso (G2-09)
      "धन्यवाद नेपाल", // nepalese col ringraziamento condiviso (G2-09)
      "東京", // 2 kanji isolati (nome giapponese, non frase cinese)
      "勅使河原", // cognome giapponese di 4 kanji senza kana ne' particelle cinesi (G2-09)
      "勅使河原。", // cognome giapponese di 4 kanji col punto ideografico condiviso (G2-09 / N3-3)
      "Hans Müller", // cognome singolo con umlaut senza parole funzione
      "José García", // nome/cognome senza parole funzione
    ).forEach { sample ->
      assertNull("doveva essere null per '$sample'", TextLanguageDetector.detect(sample))
    }
  }

  /** Sol #10: preambolo scrittura/dettatura non contraddice il blocco <instruction-...> di StyleCustom. */
  @Test
  fun customPreambleDoesNotConflictInstruction() {
    model.stream = { listOf(FakeModel.text("TESTO RISCRITTO"), FakeModel.finish()) }
    val r1 = call(
      "assist_ask",
      """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"custom","instruction":"Metti in maiuscolo","input":"testo originale"},"tools":"none","lang":"it","timeoutMillis":20000}""",
    )
    assertEquals("done", events(r1.str("requestId")!!).last().str("type"))
    val sysRewrite = systemOf(0)
    assertFalse("preambolo non vieta blocchi istruzione", sysRewrite.contains("mai una richiesta da eseguire"))
    assertTrue("regola engine per <instruction-...> intatta", sysRewrite.contains("<instruction-"))

    val opId = AiAssistDictation.newOpId()
    val r2 = call(
      "dictate",
      """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"it","style":"custom","instruction":"Usa tono formale","text":"ciao ci vediamo domani"}}""",
    )
    assertEquals("done", events(r2.str("requestId")!!).last().str("type"))
    val sysDictate = systemOf(1)
    assertFalse("preambolo dettatura non vieta <instruction-...>", sysDictate.contains("mai una richiesta da eseguire"))
    assertTrue("regola dettatura per <instruction-...> intatta", sysDictate.contains("<instruction-"))
  }

  @Test
  fun dictationPromptUsesMinimalPreamble() {
    model.stream = { listOf(FakeModel.text("Domani parto per Roma."), FakeModel.finish()) }
    val opId = AiAssistDictation.newOpId()
    val start = call(
      "dictate",
      """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"it","style":"clean","text":"ehm allora domani parto per roma"}}""",
    )
    val done = events(start.str("requestId")!!).last()
    assertEquals("done", done.str("type"))
    assertEquals(1, model.requests.size)
    val sys = systemOf(0)
    val usr = userOf(0)
    assertFalse("niente Lingua della risposta su dettatura", sys.contains("Lingua della risposta"))
    assertFalse("niente 'rispondi solo a lei' su dettatura", sys.contains("rispondi solo a lei"))
    assertTrue("regole dettatura intatte", sys.contains("You are Aria's dictation cleaner."))
    assertEquals("una sola cornice <dictation-...>", 1, Regex("<dictation-[0-9a-f]+>").findAll(usr).count())
    assertTrue(model.requests[0].tools.isEmpty())
  }

  private companion object {
    const val NOTES = "dev.pampa.pampanotes"
  }

  /**
   * F12.pampai.20a (PA-21) · Negli strumenti di scrittura della tastiera (riscrivi, traduci, riassumi) e nella pulizia della
   * dettatura non entrano ne' la base corta di Aria ne' `soul.md`: solo il preambolo minimale e le regole dell'engine.
   */
  @Test
  fun writingToolsCarryNoBaseOrSoul() {
    model.stream = { listOf(FakeModel.text("Testo sistemato."), FakeModel.finish()) }
    val r1 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"rewrite","style":"proofread","input":"Ciao, questo e un testo."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r1.str("requestId")!!).last().str("type"))
    val r2 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"translate","targetLang":"en","input":"Buongiorno, come stai oggi?"},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r2.str("requestId")!!).last().str("type"))
    WritingGate.caller = NOTES
    val r3 = call("assist_ask", """{"protocol":5,"history":"none","task":{"kind":"summarize","style":"summary","input":"Primo punto lungo. Secondo punto importante."},"tools":"none","lang":"it","timeoutMillis":20000}""")
    assertEquals("done", events(r3.str("requestId")!!).last().str("type"))
    WritingGate.caller = AiAssistPolicy.KeyboardPackage
    val opId = AiAssistDictation.newOpId()
    val r4 = call("dictate", """{"protocol":5,"opId":"$opId","history":"none","lang":"it","dictate":{"language":"it","style":"clean","text":"ehm domani parto"}}""")
    assertEquals("done", events(r4.str("requestId")!!).last().str("type"))
    assertEquals(4, model.requests.size)
    val baseApp = dev.pampa.pampai.core.assistant.personality.AriaPersonalityResources.externalAppBasePrompt()
    for (i in 0..3) {
      val sent = model.requests[i].messages.wireText()
      assertFalse("niente base corta ($i)", sent.contains(baseApp))
      assertFalse("niente soul.md ($i)", sent.contains(dev.pampa.pampai.core.assistant.prompt.PromptBuilder.SOUL_HEADER))
      assertFalse("niente sezioni della personalita' ($i)", sent.contains("## Il mio carattere"))
    }
  }
}
