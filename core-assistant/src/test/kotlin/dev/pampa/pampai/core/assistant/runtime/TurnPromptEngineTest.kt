package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteCategoryInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.attachments.AttachmentReader
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPagesTest
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.ThinkingChoice
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.2a · Il prompt fermo e il contesto in coda, la ricerca degli strumenti con le altre app differite
 * (`skipRouter`, plugin, `loadedTools`), il banco finto della cache, PA-12, il contatore (P-09), `reuseIdenticalReads` e
 * `attachmentFallback`, sul motore vero con un servizio finto. Dati inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TurnPromptEngineTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val opened = mutableListOf<PampaiDatabase>()

  @After fun tearDown() {
    scope.cancel()
    opened.forEach { runCatching { it.close() } }
  }

  private fun database(name: String): PampaiDatabase {
    context.deleteDatabase(name)
    return Room.databaseBuilder(context, PampaiDatabase::class.java, name).build().also { opened += it }
  }

  /** Le app collegate finte: le letture contano le chiamate vere. */
  private class Calls : BridgeCalls {
    val runs = AtomicInteger()
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? = null
    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult {
      runs.incrementAndGet()
      return RemoteResult.Done("lettura finta di $name: 18 gradi, sereno", false, emptyList())
    }
    override suspend fun status(authority: String, jobId: String): RemoteResult = RemoteResult.Error("no")
    override suspend fun cancel(authority: String, jobId: String) = Unit
    override fun readPart(part: RemotePart): ByteArray? = null
  }

  private val host = object : RemoteToolHost<PampaiToolContext> {
    override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? = null
  }

  private val classeviva = RemoteCatalog(
    protocol = 1, authority = "dev.antigravity.classevivaexpressive.ai.tools", packageName = "dev.antigravity.classevivaexpressive",
    appId = "dev.antigravity.classevivaexpressive", domain = "cv", appLabel = "ClasseViva Expressive", appVersion = "7.4.0",
    hint = "il registro", vocabulary = listOf("Matematica"),
    categories = listOf(RemoteCategoryInfo("classeviva", "ClasseViva", "il registro elettronico")),
    groups = listOf(RemoteGroupInfo("voti", "grades", "i voti", "classeviva", null, loadsWithCategory = true, action = false)),
    tools = listOf(RemoteToolInfo("voti_media", "voti", "la media dei voti", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = false)),
  )

  private val weather = classeviva.copy(
    authority = "dev.pampa.fluidweather.ai.tools", packageName = "dev.pampa.fluidweather", appId = "dev.pampa.fluidweather",
    domain = "meteo", appLabel = "Fluid Weather", vocabulary = emptyList(),
    categories = listOf(RemoteCategoryInfo("meteo", "Meteo", "il meteo")),
    groups = listOf(RemoteGroupInfo("oggi", "weather", "il meteo di oggi", "meteo", null, loadsWithCategory = true, action = false)),
    tools = listOf(RemoteToolInfo("adesso", "oggi", "il meteo adesso: temperatura e cielo", Schema.obj(emptyMap()), needsConfirmation = false, longRunning = false, action = false)),
  )

  private fun connected(calls: Calls = Calls()): RegistryHolder = RegistryHolder().apply {
    setRemote(listOf(RemoteToolSet.of(calls, classeviva, host), RemoteToolSet.of(calls, weather, host)))
  }

  private fun HistoryHarness.system(request: ChatRequest) = (request.messages.first() as Message.System).text
  private fun lastUser(request: ChatRequest) = (request.messages.last { it is Message.User } as Message.User).text
  private fun ChatRequest.toolNames() = tools.map { it.name }

  @Test fun systemStaysWhileTurnContextMoves() = runBlocking {
    val h = HistoryHarness(context, database("prompt-fermo.db"), scope)
    // Il titolo arriva dal modello dopo la prima risposta.
    val cid = h.conversations.createConversation("Domanda troncata a me", 1_000L)
    assertNotNull(h.ask(cid, "Ciao, come va oggi?").answer)
    h.settle()
    // Il secondo turno apre una categoria; fra il secondo e il terzo arriva un ricordo nuovo.
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Fatto."), HistoryHarness.finish())
      else HistoryHarness.toolCall("apri_categoria", """{"categoria":"dispositivo"}""")
    }
    assertNotNull(h.ask(cid, "Che sveglie potrei mettere?").answer)
    h.memory.remember(AiMemoryProposal("Si sveglia alle 6:45 per finta", always = true), AiMemorySource.Manual, confirmed = true)
    h.streamHandler = { listOf(HistoryHarness.text("Va bene."), HistoryHarness.finish()) }
    assertNotNull(h.ask(cid, "E per domani?").answer)
    // Il messaggio di sistema e' identico byte per byte in ogni giro di ogni turno.
    val systems = h.streamRequests.map { h.system(it) }
    assertEquals(1, systems.distinct().size)
    assertFalse(systems.first().contains("Adesso:"))
    assertFalse(systems.first().contains("6:45"))
    // Tutto cio' che cambia e' in coda alla domanda.
    val first = lastUser(h.streamRequests.first())
    val second = lastUser(h.streamRequests[1])
    val third = lastUser(h.streamRequests.last())
    assertTrue(first.contains("Adesso:"))
    assertFalse(first.contains("Conversazione: Titolo di prova"))
    assertTrue(second.contains("Conversazione: Titolo di prova"))
    assertTrue(third.contains("Categorie gia' aperte:") && third.contains("dispositivo"))
    assertTrue(third.contains(PromptBuilder.MEMORY_HEADER) && third.contains("6:45"))
  }

  @Test fun fakeBenchKeepsPrefixAndCacheShare() = runBlocking {
    val h = HistoryHarness(context, database("banco-cache.db"), scope)
    val cid = h.newChat("Banco finto")
    h.streamHandler = { listOf(HistoryHarness.text("Risposta del banco finto, con qualche dettaglio in piu' per riempire. ".repeat(4)), HistoryHarness.finish()) }
    val questions = listOf("Come si fa il pane?", "E con la farina integrale?", "Quanto lievito?", "Quanto deve lievitare?", "E se fa freddo?", "Grazie, e la pizza?")
    questions.forEach { assertNotNull(h.ask(cid, it).answer) }
    val requests = h.streamRequests
    assertEquals(questions.size, requests.size)
    fun tokens(request: ChatRequest, messages: Int = request.messages.size, tools: Int = request.tools.size): Int =
      HistoryCompactor.estimateTokens(request.messages.take(messages)) + request.tools.take(tools).sumOf { HistoryCompactor.estimateTokens(it.name + it.description + it.parameters) }
    val shares = mutableListOf<Double>()
    for (n in 1 until requests.size) {
      val previous = requests[n - 1]
      val current = requests[n]
      // Il prefisso stabile: sistema, schemi e storia di prima, poi lo scambio nuovo in coda.
      assertEquals(previous.messages.first(), current.messages.first())
      assertEquals(previous.toolNames(), current.toolNames().take(previous.tools.size))
      assertEquals("la richiesta $n non comincia con la $n-1", previous.messages, current.messages.take(previous.messages.size))
      val cached = tokens(current, previous.messages.size, previous.tools.size)
      shares += cached.toDouble() / tokens(current)
    }
    println("quota in cache per turno (banco finto): ${shares.joinToString { "%.2f".format(it) }}")
    assertTrue("quota in cache sotto l'attesa: $shares", shares.drop(1).all { it >= 0.75 })
  }

  @Test fun confidentVerdictLoadsTheAppDirectly() = runBlocking {
    val h = HistoryHarness(context, database("strumenti-sicuro.db"), scope, holder = connected())
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "che voti ho preso?").answer)
    val request = h.streamRequests.single()
    assertTrue(request.toolNames().toString(), "cv_voti_media" in request.toolNames())
    assertEquals("niente router remoto", 0, h.routerCalls.get())
    // Il prompt di sistema nomina le altre app coi verbi del mestiere; `apri_categoria` le lascia a `cerca_strumenti`.
    assertTrue(h.system(request).contains("- ClasseViva Expressive: voti, medie"))
    assertTrue(h.system(request).contains("- Fluid Weather: previsioni"))
    assertFalse(request.tools.first { it.name == "apri_categoria" }.description.contains("classeviva"))
    assertTrue(request.tools.first { it.name == "cerca_strumenti" }.description.contains("ClasseViva"))
  }

  @Test fun uncertainVerdictSkipsRouterAndGroups() = runBlocking {
    val question = "chiama la mamma, alza il volume e cerca la batteria"
    val h = HistoryHarness(context, database("strumenti-incerto.db"), scope, holder = connected())
    assertNotNull(h.ask(h.newChat(), question).answer)
    val tools = h.streamRequests.single().toolNames()
    println("primo giro incerto con skipRouter: $tools")
    assertEquals("niente router remoto con le app differite", 0, h.routerCalls.get())
    // I quattro gruppi in gara del pre-router non si aprono tutti: solo i pochi strumenti che la ricerca trova.
    assertTrue("troppi strumenti: $tools", tools.size <= 9)
    assertFalse("torcia" in tools)
    // Senza app collegate il router di casa resta, col suggerimento del pre-router.
    val local = HistoryHarness(context, database("strumenti-casa.db"), scope)
    assertNotNull(local.ask(local.newChat(), question).answer)
    assertEquals(1, local.routerCalls.get())
  }

  @Test fun searchedToolsSurviveRestart() = runBlocking {
    val db = database("strumenti-cercati.db")
    val h = HistoryHarness(context, db, scope, holder = connected())
    val cid = h.newChat()
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Trovato."), HistoryHarness.finish())
      else HistoryHarness.toolCall("cerca_strumenti", """{"cosa":"meteo adesso"}""")
    }
    assertNotNull(h.ask(cid, "Ciao, che mi racconti?").answer)
    assertTrue("meteo_adesso" in h.streamRequests.last().toolNames())
    assertTrue(h.conversations.conversation(cid)!!.loadedTools.contains("meteo_adesso"))
    // Riavvio: gli strumenti caricati tornano dalla conversazione su disco.
    val restarted = HistoryHarness(context, db, scope, store = h.store, holder = connected())
    assertNotNull(restarted.ask(cid, "Ciao di nuovo").answer)
    val request = restarted.streamRequests.single()
    assertTrue(request.toolNames().toString(), "meteo_adesso" in request.toolNames())
    assertTrue(lastUser(request).lines().any { it.startsWith("Strumenti gia' caricati:") && it.contains("meteo_adesso") })
  }

  @Test fun pluginOnDeferredAppStillWorks() = runBlocking {
    val h = HistoryHarness(context, database("plugin-differito.db"), scope, holder = connected())
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "ciao") { it.copy(plugin = "classeviva") }.answer)
    val request = h.streamRequests.single()
    assertTrue(request.toolNames().toString(), "cv_voti_media" in request.toolNames())
    assertTrue(lastUser(request).contains("Plugin scelto dall'utente: ClasseViva"))
    assertEquals("classeviva", h.conversations.conversation(cid)!!.plugin)
  }

  @Test fun lockscreenTurnNamesNoConnectedApp() = runBlocking {
    val h = HistoryHarness(context, database("bloccato.db"), scope, holder = connected())
    // Prima, da sbloccato, un turno che legge dal registro: il suo traffico strumenti e' nella storia lunga.
    val cid = h.newChat()
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Hai una media finta del 7."), HistoryHarness.finish())
      else HistoryHarness.toolCall("cv_voti_media")
    }
    assertNotNull(h.ask(cid, "che media ho?").answer)
    h.streamHandler = { listOf(HistoryHarness.text("Sono le 18 a Tokyo."), HistoryHarness.finish()) }
    val sent = h.streamRequests.size
    assertNotNull(h.ask(cid, "che ore sono a Tokyo?") { it.copy(surface = Surface.SESSION, locked = true) }.answer)
    val request = h.streamRequests.drop(sent).single()
    listOf("ClasseViva", "Fluid Weather").forEach { name ->
      assertFalse(name, h.system(request).contains(name) || lastUser(request).contains(name))
    }
    // Da bloccato la storia e' domanda e risposta: niente traffico degli strumenti delle app collegate.
    with(h) { assertFalse(request.allText().contains("cv_voti_media")) }
    assertTrue(request.messages.none { it is Message.ToolResult })
    assertFalse("cerca_strumenti" in request.toolNames())
    assertTrue(lastUser(request).contains("Il telefono e' bloccato"))
  }

  @Test fun pa12ExplicitBeatsStyleUnderModelPolicy() = runBlocking {
    val h = HistoryHarness(context, database("pa12.db"), scope)
    h.ai = AiSettings(enabled = true, thinking = ThinkingLevel.HIGH,
      modelStyle = AiModelStyleChoice(style = AiModelStyle.FAST, freeOnly = true, chosenAtMillis = 1L))
    val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "chat-finto"))
    // Un livello esplicito dell'utente vale anche con un modello scelto per la conversazione senza un suo livello.
    h.pampai = PampaiSettings(quickCommands = false, thinkingAuto = false, thinkingChoice = ThinkingChoice.EXPLICIT)
    assertNotNull(h.ask(null, "ciao") { it.copy(modelPolicy = policy) }.answer)
    assertEquals(ReasoningLevel.HIGH, h.streamRequests.last().reasoning)
    // Lo stile scelto (Svelta) vale quando l'utente torna allo stile.
    h.pampai = PampaiSettings(quickCommands = false, thinkingAuto = true, thinkingChoice = ThinkingChoice.STYLE)
    assertNotNull(h.ask(null, "ciao") { it.copy(modelPolicy = policy) }.answer)
    assertEquals(ReasoningLevel.LOW, h.streamRequests.last().reasoning)
    // La scelta della conversazione vince su tutto.
    assertNotNull(h.ask(null, "ciao") { it.copy(modelPolicy = policy.copy(effort = ThinkingLevel.MEDIUM)) }.answer)
    assertEquals(ReasoningLevel.MEDIUM, h.streamRequests.last().reasoning)
    // «Automatico»: l'euristica (una domanda profonda pensa di piu').
    h.pampai = PampaiSettings(quickCommands = false, thinkingAuto = true, thinkingChoice = ThinkingChoice.AUTO)
    assertNotNull(h.ask(null, "analizza e confronta passo per passo i due metodi") { it.copy(modelPolicy = policy) }.answer)
    assertEquals(ReasoningLevel.HIGH, h.streamRequests.last().reasoning)
  }

  @Test fun meterDraftFirstSendAndCompletionAgree() = runBlocking {
    val catalogue = ModelCatalogue(listOf(
      ModelInfo("openrouter/free", "Free Models Router", ModelKind.CHAT, contextWindow = 200_000, free = true),
      ModelInfo("vendor/gratuito:free", "Gratuito", ModelKind.CHAT, contextWindow = 65_536, free = true),
    ), emptyList())
    val h = HistoryHarness(context, database("contatore.db"), scope, catalogue = catalogue, providerId = ProviderId.OPENROUTER, chatModel = "openrouter/free")
    val cid = h.newChat()
    // Bozza: l'anteprima dell'engine (previewRequest); dietro il router la finestra non si sa.
    val draft = h.engine.estimateContext(cid)!!
    assertNull(draft.window)
    assertEquals("openrouter/free", draft.model)
    assertFalse(draft.measured)
    // Primo invio: l'anello parte dal primo giro vero, prima che il servizio risponda.
    var atFirstSend: ContextEstimate? = null
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) {
        listOf(HistoryHarness.text("Ecco."), HistoryHarness.finish(Usage(3_000, 50, 3_050), served = "vendor/gratuito:free"))
      } else {
        atFirstSend = h.engine.turnContextsByChat.value[cid]?.estimate
        listOf(dev.antigravity.fluidengine.ai.provider.ChatDelta.ToolCallPart(0, "c1", "calcola", """{"espressione":"2+2"}"""),
          dev.antigravity.fluidengine.ai.provider.ChatDelta.Finish(dev.antigravity.fluidengine.ai.provider.FinishReason.TOOL_CALLS, Usage(1_000, 20, 1_020), dev.antigravity.fluidengine.ai.net.RateLimitInfo.EMPTY, servedModel = "vendor/gratuito:free"))
      }
    }
    assertNotNull(h.ask(cid, "quanto fa 2+2?").answer)
    val first = atFirstSend!!
    assertFalse(first.measured)
    assertNull("prima della risposta dietro il router la finestra non si sa", first.window)
    assertTrue("la domanda entra nella stima del primo invio: ${first.tokens} contro ${draft.tokens}", first.tokens > draft.tokens)
    // Completamento: l'ultima chiamata (non la somma dei giri), il modello servito e la sua finestra.
    val done = h.engine.turnContextsByChat.value[cid]!!.estimate
    assertEquals(ContextEstimate(3_050, 65_536, measured = true, model = "vendor/gratuito:free"), done)
    val run = h.conversations.observeRuns(cid).first().last()
    assertEquals(3_050, run.contextTokens)
    assertEquals(65_536, run.contextWindow)
  }

  @Test fun identicalReadsRunOnceWithOneReceipt() = runBlocking {
    val calls = Calls()
    val db = database("letture-identiche.db")
    val h = HistoryHarness(context, db, scope, holder = connected(calls))
    val cid = h.newChat()
    h.streamHandler = { req ->
      when (req.messages.count { it is Message.ToolResult }) {
        0 -> HistoryHarness.toolCall("meteo_adesso", id = "c1")
        1 -> HistoryHarness.toolCall("meteo_adesso", id = "c2")
        else -> listOf(HistoryHarness.text("Ci sono 18 gradi."), HistoryHarness.finish())
      }
    }
    assertNotNull(h.ask(cid, "che tempo fa adesso? controlla bene").answer)
    assertEquals("lo strumento gira una volta sola", 1, calls.runs.get())
    // Il secondo risultato e' quello di prima, con la riga che lo dice.
    val last = h.streamRequests.last().messages.filterIsInstance<Message.ToolResult>()
    assertEquals(2, last.size)
    val receipts = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM tool_operations WHERE toolName = 'meteo_adesso'").use { c -> c.moveToFirst(); c.getInt(0) }
    assertEquals("una sola ricevuta di lettura", 1, receipts)
  }

  @Test fun pdfOnGroqReachesModelAsExtractedText() = runBlocking {
    val pdfFile = File(context.cacheDir, "fallback-${System.nanoTime()}.pdf")
    PdfBoxAssistPdfPagesTest.longPdf(context, 2, pdfFile)
    val pdf = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "verifica.pdf", pdfFile.readBytes())
    // Groq senza documenti nativi: il PDF lo traduce in testo AttachmentReader, quello vero, e il testo arriva al modello.
    val catalogue = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 131_072, supportsVision = false, supportsDocuments = false)), emptyList())
    val h = HistoryHarness(context, database("ripiego-pdf.db"), scope, catalogue = catalogue, attachmentReader = AttachmentReader(context))
    assertNotNull(h.ask(h.newChat(), "Cosa c'e' scritto nel PDF?") { it.copy(attachments = listOf(pdf)) }.answer)
    val request = h.streamRequests.single()
    assertTrue(request.messages.none { m -> m is Message.User && m.hasBinaryParts })
    val text = lastUser(request)
    assertTrue(text, text.contains(PdfBoxAssistPdfPagesTest.marker(1)) && text.contains(PdfBoxAssistPdfPagesTest.marker(2)))
  }

  @Test fun lockscreenKeepsUnlockedStateAndHidesFiles() = runBlocking {
    // B2/NB-09: su chat sbloccata con allegato, titolo auto-generato col nome di un'app collegata e strumenti caricati,
    // un turno da bloccato non manda ne' l'allegato ne' il titolo e non svuota `loadedTools` su Room.
    val db = database("bloccato-b2.db")
    val holder = connected()
    val catalogue = ModelCatalogue(listOf(ModelInfo("chat-finto", "Finto", ModelKind.CHAT, contextWindow = 1_000_000,
      supportsVision = true, supportsDocuments = true, visionVerified = true)), emptyList())
    val h = HistoryHarness(context, db, scope, holder = holder, catalogue = catalogue, providerId = ProviderId.GEMINI)
    val cid = h.newChat()
    val img = PendingAttachment(AttachmentKind.IMAGE, "image/png", "estratto.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4))
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Media del 7."), HistoryHarness.finish())
      else HistoryHarness.toolCall("cerca_strumenti", """{"cosa":"voti media"}""")
    }
    assertNotNull(h.ask(cid, "Ciao, guarda l'allegato") { it.copy(attachments = listOf(img)) }.answer)
    h.conversations.rename(cid, "Voti su ClasseViva", auto = true)
    assertTrue(h.conversations.conversation(cid)!!.loadedTools.contains("cv_voti_media"))
    h.streamHandler = { listOf(HistoryHarness.text("Sono le 18."), HistoryHarness.finish()) }
    val sentBefore = h.streamRequests.size
    assertNotNull(h.ask(cid, "che ore sono?") { it.copy(surface = Surface.SESSION, locked = true) }.answer)
    val lockedReq = h.streamRequests.drop(sentBefore).single()
    assertTrue("allegato sbloccato passato da bloccato", lockedReq.messages.none { m -> m is Message.User && m.hasBinaryParts })
    with(h) {
      assertFalse("titolo sbloccato passato da bloccato", lockedReq.allText().contains("Voti su ClasseViva"))
      assertFalse("app collegata passata da bloccato", lockedReq.allText().contains("ClasseViva"))
    }
    // Stato sbloccato su Room preservato dopo il commit da bloccato.
    assertTrue("loadedTools sbloccato svuotato", h.conversations.conversation(cid)!!.loadedTools.contains("cv_voti_media"))
  }

  @Test fun uninstalledAppToolsFilteredAcrossReload() = runBlocking {
    // NB-07/N5/N6: se un'app collegata viene disinstallata (a caldo o tra riavvii), i suoi strumenti spariscono da
    // `turnContext` e dagli schemi senza errori.
    val db = database("app-disinstallata.db")
    val holder = connected()
    val h = HistoryHarness(context, db, scope, holder = holder)
    val cid = h.newChat()
    h.streamHandler = { req ->
      if (req.messages.last() is Message.ToolResult) listOf(HistoryHarness.text("Trovato."), HistoryHarness.finish())
      else HistoryHarness.toolCall("cerca_strumenti", """{"cosa":"meteo adesso"}""")
    }
    assertNotNull(h.ask(cid, "Ciao").answer)
    assertTrue(h.conversations.conversation(cid)!!.loadedTools.contains("meteo_adesso"))
    // Rimozione a caldo dell'app Meteo (resta solo ClasseViva).
    holder.setRemote(listOf(RemoteToolSet.of(Calls(), classeviva, host)))
    h.streamHandler = { listOf(HistoryHarness.text("Ok."), HistoryHarness.finish()) }
    val sentBefore = h.streamRequests.size
    assertNotNull(h.ask(cid, "Ancora ciao").answer)
    val hotReq = h.streamRequests.drop(sentBefore).single()
    assertFalse("meteo_adesso" in hotReq.toolNames())
    assertFalse(lastUser(hotReq).contains("meteo_adesso"))
    // Riavvio senza alcuna app remota: nessun errore e nessuno strumento fantasma.
    val restarted = HistoryHarness(context, db, scope, store = h.store, holder = RegistryHolder())
    assertNotNull(restarted.ask(cid, "Dopo riavvio").answer)
    val coldReq = restarted.streamRequests.single()
    assertFalse("meteo_adesso" in coldReq.toolNames())
    assertFalse(lastUser(coldReq).contains("meteo_adesso"))
  }
}
