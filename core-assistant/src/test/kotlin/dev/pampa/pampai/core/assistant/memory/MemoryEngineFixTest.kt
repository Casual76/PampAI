package dev.pampa.pampai.core.assistant.memory

import android.app.KeyguardManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryLegacyRow
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.tools.aria.DimenticaTool
import dev.pampa.pampai.core.assistant.tools.aria.MemoriaElencoTool
import dev.pampa.pampai.core.assistant.tools.aria.RicordaTool
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Prove deterministiche (niente `delay`) delle correzioni del motore per F12.pampai.3: C3, C4, C7, C8, C9, C11, C13.
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryEngineFixTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var bg: CoroutineScope

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }

  @After
  fun tearDown() {
    bg.cancel()
    db.close()
  }

  private fun harness(autoSave: Boolean = true, tools: List<dev.antigravity.fluidengine.ai.tools.AiTool<dev.pampa.pampai.core.assistant.tools.PampaiToolContext>>? = null, memory: MemoryRepository? = null) =
    EngineHarness(context, db, bg, autoSave = autoSave, tools = tools, memoryOverride = memory)

  private suspend fun EngineHarness.researchFact(always: Boolean = true): dev.antigravity.fluidengine.ai.memory.AiMemory {
    db.durable().grant(SourceGrant("g-prova", "dev.prova.fonte", "auth.prova", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE))
    return memory.remember(
      AiMemoryProposal(
        "Ascolta spesso musica strumentale fittizia",
        key = "musica.gusti",
        always = always,
        origin = dev.antigravity.fluidengine.ai.memory.AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-prova-1", grant = "g-prova", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    ).memory!!
  }

  // --- C3 ---

  @Test
  fun c3RevokeBeforeDispatchDropsFact() = runBlocking {
    val h = harness(tools = listOf(fakeReader("orologio_finto", "ore 10")))
    h.researchFact()
    h.onRouter = { h.memory.forgetFromGrant("g-prova") }
    val cid = h.newChat()
    h.ask(cid, "Che musica ascolto di solito?")
    assertTrue("Prima dell'invio qualcosa e' partito", h.streamPrompts.none { it.contains("strumentale fittizia") })
  }

  @Test
  fun c3RevokeInOpenChatDropsFact() = runBlocking {
    val h = harness()
    h.researchFact()
    val cid = h.newChat()
    h.ask(cid, "Che musica ascolto di solito?")
    assertTrue("Turno 1 vede il fatto della ricerca", h.streamPrompts.last().contains("strumentale fittizia"))
    h.memory.forgetFromGrant("g-prova")
    h.ask(cid, "E quindi che musica ascolto?")
    assertFalse("Revoca fonte: sparisce subito anche a chat aperta", h.streamPrompts.last().contains("strumentale fittizia"))
  }

  // --- C4 ---

  @Test
  fun c4SecretNeverInExtractor() = runBlocking {
    val h = harness()
    val book = (h.vault.ensureOpen() as MemoryVaultState.Ready).book
    book.importLegacy(listOf(AiMemoryLegacyRow(1L, "PIN della bicicletta di prova 987654", 1_000L, null, false)))
    val cid = h.newChat()
    h.ask(cid, "Uso la mia bicicletta ogni giorno")
    h.awaitAfterTurn()
    assertEquals("L'estrattore parte per il fatto personale", 1, h.extractRequests.size)
    val payload = h.extractRequests.single().messages.joinToString("\n") { it.toString() }
    assertFalse("Il segreto importato non esce mai verso l'estrattore", payload.contains("987654"))
  }

  @Test
  fun c4SecretNeverInMemoriaElenco() = runBlocking {
    val h = harness()
    val book = (h.vault.ensureOpen() as MemoryVaultState.Ready).book
    book.importLegacy(
      listOf(
        AiMemoryLegacyRow(1L, "PIN della bicicletta di prova 987654", 1_000L, null, false),
        AiMemoryLegacyRow(2L, "Suona il flauto di prova", 1_000L, null, false),
      ),
    )
    val out = MemoriaElencoTool().run(buildJsonObject { }, h.toolContext(h.newChat()))
    assertFalse("memoria_elenco non consegna il segreto al modello", out.text.contains("987654"))
    assertTrue("Gli altri ricordi restano", out.text.contains("flauto"))
    assertTrue("Una nota dice che ce ne sono di nascosti", out.text.contains("nascost"))
  }

  // --- C7 ---

  private fun sentinelHarness(): EngineHarness {
    val h = harness(tools = listOf(fakeReader("cerca_web", "SENTINELLA-ESTERNA-77 pagina finta")))
    h.streamHandler = { req ->
      val q = req.messages.filterIsInstance<Message.User>().lastOrNull()?.text.orEmpty()
      when {
        req.messages.lastOrNull() is Message.ToolResult -> listOf(EngineHarness.text("SENTINELLA-ESTERNA-77: ecco cosa dice la pagina."), EngineHarness.finish())
        q.contains("Cerca") -> EngineHarness.toolCall("cerca_web")
        else -> listOf(EngineHarness.text("Va bene."), EngineHarness.finish())
      }
    }
    return h
  }

  @Test
  fun c7NoUnsafePreviousSameBranch() = runBlocking {
    val h = sentinelHarness()
    val cid = h.newChat()
    h.ask(cid, "Cerca sul web le notizie di prova")
    h.awaitAfterTurn()
    h.ask(cid, "Frequento la 4Z al liceo immaginario Volta")
    h.awaitAfterTurn()
    assertEquals(1, h.extractRequests.size)
    val payload = h.extractRequests.single().messages.joinToString("\n") { it.toString() }
    assertFalse("La risposta con letture esterne non va all'estrattore", payload.contains("SENTINELLA-ESTERNA-77"))
  }

  @Test
  fun c7NoPreviousAfterRoomReplay() = runBlocking {
    val first = sentinelHarness()
    val cid = first.newChat()
    first.ask(cid, "Cerca sul web le notizie di prova")
    first.awaitAfterTurn()
    // Un processo nuovo: la storia si rilegge da Room, senza la provenienza verificata del turno di prima.
    val second = EngineHarness(context, db, bg, store = first.store)
    second.ask(cid, "Frequento la 4Z al liceo immaginario Volta")
    second.awaitAfterTurn()
    assertEquals(1, second.extractRequests.size)
    val payload = second.extractRequests.single().messages.joinToString("\n") { it.toString() }
    assertFalse("Replay da Room: nessuna risposta precedente all'estrattore", payload.contains("SENTINELLA-ESTERNA-77"))
  }

  // --- C8 ---

  private fun gatedHarness(gate: CompletableDeferred<Unit>): EngineHarness {
    val h = harness(autoSave = true)
    h.extractHandler = { index, _ ->
      if (index == 0) {
        gate.await()
        FAKE_FACT_REPLY
      } else {
        NO_FACT_REPLY
      }
    }
    return h
  }

  private suspend fun EngineHarness.awaitExtractorStarted() {
    while (extractCalls.get() == 0) kotlinx.coroutines.yield()
  }

  private suspend fun EngineHarness.assertNothingRemembered(cid: Long?) {
    val book = (vault.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue("Nessun ricordo nel book", book.memories.value.isEmpty())
    assertTrue("Nessuna domanda nel book", book.pending.value.isEmpty())
    if (cid != null) {
      val cards = db.messages().listByConversation(cid).mapNotNull { it.memoryNoticesJson }
      assertTrue("Nessuna card sul ramo vecchio", cards.isEmpty())
    }
  }

  @Test
  fun c8DeleteDropsAfterTurn() = runBlocking {
    val gate = CompletableDeferred<Unit>()
    val h = gatedHarness(gate)
    val cid = h.newChat()
    h.ask(cid, "Frequento la 4Z al liceo immaginario Volta")
    withTimeoutOrFail { h.awaitExtractorStarted() }
    h.conversations.delete(cid)
    h.engine.forget(cid)
    gate.complete(Unit)
    h.awaitAfterTurn()
    h.assertNothingRemembered(null)
  }

  @Test
  fun c8EditDropsAfterTurn() = runBlocking {
    val gate = CompletableDeferred<Unit>()
    val h = gatedHarness(gate)
    val cid = h.newChat()
    h.ask(cid, "Frequento la 4Z al liceo immaginario Volta")
    withTimeoutOrFail { h.awaitExtractorStarted() }
    val question = db.messages().listByConversation(cid).first { it.role == MessageRole.USER.name }
    // «Modifica e rinvia»: un ramo nuovo, senza segnali personali.
    h.ask(cid, "Che tempo fa domani?") { it.copy(anchor = Anchor.Edit(question.id)) }
    gate.complete(Unit)
    h.awaitAfterTurn()
    h.assertNothingRemembered(cid)
  }

  @Test
  fun c8BranchSwitchDropsAfterTurn() = runBlocking {
    val gate = CompletableDeferred<Unit>()
    val h = gatedHarness(gate)
    val cid = h.newChat()
    h.ask(cid, "Ciao")
    val q0 = db.messages().listByConversation(cid).first { it.role == MessageRole.USER.name }
    h.ask(cid, "Buongiorno") { it.copy(anchor = Anchor.Edit(q0.id)) }
    val q0b = db.messages().listByConversation(cid).last { it.role == MessageRole.USER.name }
    h.conversations.selectVersion(cid, q0.id)
    h.ask(cid, "Frequento la 4Z al liceo immaginario Volta")
    withTimeoutOrFail { h.awaitExtractorStarted() }
    // L'utente passa all'altra versione: il turno in estrazione non e' piu' sul ramo attivo.
    h.conversations.selectVersion(cid, q0b.id)
    gate.complete(Unit)
    h.awaitAfterTurn()
    h.assertNothingRemembered(cid)
  }

  // --- C9 ---

  @Test
  fun c9CloseDuringStreamKeepsClosed() = runBlocking {
    val h = harness(autoSave = true)
    // Niente fatti dal dopo-turno: nel prompt conta solo il ricordo scritto qui sotto.
    h.extractHandler = { _, _ -> NO_FACT_REPLY }
    val mem = h.memory.remember(AiMemoryProposal(CLASS_FACT, key = "scuola.classe", always = true), AiMemorySource.Manual, confirmed = true).memory!!
    val chatA = h.newChat("a")
    var first = true
    h.streamHandler = {
      if (first) {
        first = false
        // Durante lo stream di A: l'utente cancella il ricordo e passa alla chat B.
        h.memory.forget(mem.id)
        h.engine.closeConversation(chatA)
      }
      listOf(EngineHarness.text("Risposta di prova."), EngineHarness.finish())
    }
    h.ask(chatA, "Che classe frequento?")
    assertTrue(h.streamPrompts.last().contains(CLASS_FACT))
    assertNotNull(h.ask(chatA, "Che classe frequento?").answer)
    assertEquals(2, h.streamPrompts.size)
    assertFalse("Riaperta dopo la chiusura: niente ricordo cancellato", h.streamPrompts.last().contains(CLASS_FACT))
  }

  @Test
  fun c9PrivateTurnKeepsSnapshot() = runBlocking {
    val h = harness(autoSave = true)
    h.extractHandler = { _, _ -> NO_FACT_REPLY }
    val mem = h.memory.remember(AiMemoryProposal(CLASS_FACT, key = "scuola.classe", always = true), AiMemorySource.Manual, confirmed = true).memory!!
    val cid = h.newChat()
    h.ask(cid, "Che classe frequento?")
    assertTrue(h.streamPrompts.last().contains(CLASS_FACT))
    assertTrue(h.memory.forget(mem.id))
    val privateItem = RetrievedProfile(ProfileItem("p-priv", "cv.grades", "8", "OBSERVATION", "job-1", 1_000L), emptyList(), emptyList())
    h.turnPrivacy = { q -> h.publicTurn(q, profile = listOf(privateItem), block = "dato privato di prova") }
    assertNotNull("Il turno privato arriva a Done", h.ask(cid, "Che voti ho preso?").answer)
    h.turnPrivacy = { q -> h.publicTurn(q) }
    assertNotNull("Il turno dopo arriva a Done", h.ask(cid, "Confermi la mia classe?").answer)
    assertEquals("Tre turni, tre invii", 3, h.streamPrompts.size)
    assertTrue("D4 = B: il turno privato non azzera lo snapshot della chat aperta", h.streamPrompts.last().contains(CLASS_FACT))
  }

  /** C3 (D4 = B stretto): un ricordo dimenticato a mano esce dalla chat aperta se poi il suo argomento viene escluso. */
  @Test
  fun c3ExclusionDropsForgottenInOpenChat() = runBlocking {
    val h = harness(autoSave = true)
    h.extractHandler = { _, _ -> NO_FACT_REPLY }
    val mem = h.memory.remember(AiMemoryProposal(CLASS_FACT, key = "scuola.classe", always = true), AiMemorySource.Manual, confirmed = true).memory!!
    val cid = h.newChat()
    h.ask(cid, "Che classe frequento?")
    assertTrue(h.streamPrompts.last().contains(CLASS_FACT))
    assertTrue(h.memory.forget(mem.id))
    h.ask(cid, "E la mia classe?")
    assertTrue("D4 = B: dimenticato a mano, resta nella chat aperta", h.streamPrompts.last().contains(CLASS_FACT))
    h.memory.exclude(dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion(key = "scuola.classe"))
    h.ask(cid, "Quindi che classe frequento?")
    assertFalse("Dopo l'esclusione non resta nemmeno nella chat aperta", h.streamPrompts.last().contains(CLASS_FACT))
  }

  // --- C11 ---

  @Test
  fun c11ContactReadBlocksAfterTurn() = runBlocking {
    val h = harness(tools = listOf(fakeReader("contatto_dettaglio", "Contatto finto: Mario Prova 333")))
    h.streamHandler = EngineHarness.callThenAnswer("contatto_dettaglio", "Ecco il contatto.")
    val res = h.ask(h.newChat(), "Frequento la 4Z al liceo immaginario Volta, chi e' Mario?")
    assertNotNull("Il turno arriva a Done", res.answer)
    h.awaitAfterTurn()
    assertEquals("Lettura contatto: niente dopo-turno", 0, h.extractCalls.get())
  }

  @Test
  fun c11RemindersReadBlocksAfterTurn() = runBlocking {
    val h = harness(tools = listOf(fakeReader("promemoria_elenco", "Promemoria finto: dentista")))
    h.streamHandler = EngineHarness.callThenAnswer("promemoria_elenco", "Ecco i promemoria.")
    val res = h.ask(h.newChat(), "Frequento la 4Z al liceo immaginario Volta, che promemoria ho?")
    assertNotNull(res.answer)
    h.awaitAfterTurn()
    assertEquals("Lettura promemoria: niente dopo-turno", 0, h.extractCalls.get())
  }

  @Test
  fun c11RicordaAfterContactAsks() = runBlocking {
    val h = harness(autoSave = true, tools = listOf(fakeReader("contatto_dettaglio", "Contatto finto: Mario Prova"), RicordaTool()))
    val asks = AtomicInteger(0)
    val watcher = bg.launch { h.gate.current.filterNotNull().collect { asks.incrementAndGet(); h.gate.resolve(it.id, false) } }
    h.streamHandler = { req ->
      when (req.messages.count { it is Message.ToolResult }) {
        0 -> EngineHarness.toolCall("contatto_dettaglio")
        1 -> listOf(ChatDelta.ToolCallPart(0, "c-ric", "ricorda", """{"testo":"Il suo amico si chiama Mario Prova"}"""), ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
        else -> listOf(EngineHarness.text("Fatto."), EngineHarness.finish())
      }
    }
    h.ask(h.newChat(), "Chi e' Mario? Ricordatelo")
    watcher.cancel()
    assertEquals("ricorda dopo una lettura dei contatti chiede conferma", 1, asks.get())
    assertTrue("Negata la conferma: niente ricordo", h.memory.listAiMemories().isEmpty())
  }

  @Test
  fun c11ExternalAppRicordaRefused() = runBlocking {
    val h = harness(autoSave = true)
    val out = RicordaTool().run(buildJsonObject { put("testo", "Preferisce il te' verde di prova") }, h.toolContext(h.newChat(), fromExternalApp = true))
    assertTrue("Rifiuto chiaro", out.text.contains("rifiutato"))
    assertTrue("Da un'altra app non si ricorda", h.memory.listAiMemories().isEmpty())
  }

  @Test
  fun c11ExternalAppDimenticaRefused() = runBlocking {
    val h = harness(autoSave = true)
    h.memory.remember(AiMemoryProposal("Preferisce il te' verde di prova"), AiMemorySource.Manual, confirmed = true)
    val asks = AtomicInteger(0)
    val watcher = bg.launch { h.gate.current.filterNotNull().collect { asks.incrementAndGet(); h.gate.resolve(it.id, true) } }
    val out = DimenticaTool().run(buildJsonObject { put("tutto", true) }, h.toolContext(h.newChat(), fromExternalApp = true))
    watcher.cancel()
    assertTrue("Rifiuto chiaro", out.text.contains("rifiutato"))
    assertEquals("Nessuna conferma chiesta", 0, asks.get())
    assertEquals("Da un'altra app non si dimentica", 1, h.memory.listAiMemories().size)
  }

  @Test
  fun c11LaterTurnAfterShareExtracts() = runBlocking {
    val h = harness(autoSave = true)
    val first = h.ask(null, "Testo condiviso: frequento la 4Z al liceo immaginario Volta") { it.copy(source = "share", shareConfirmed = false) }
    h.awaitAfterTurn()
    assertEquals("Il turno condiviso senza conferma resta bloccato", 0, h.extractCalls.get())
    h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta")
    h.awaitAfterTurn()
    assertEquals("Il turno dopo, scritto dall'utente, non e' bloccato", 1, h.extractCalls.get())
  }

  @Test
  fun c11LockAtDispatchSkipsExtract() = runBlocking {
    val h = harness(autoSave = true)
    val keyguard = shadowOf(context.getSystemService(KeyguardManager::class.java))
    h.streamHandler = {
      // Il telefono si blocca mentre Aria risponde: il dopo-turno parte dopo.
      keyguard.setIsDeviceLocked(true)
      listOf(EngineHarness.text("Risposta."), EngineHarness.finish())
    }
    val res = h.ask(h.newChat(), "Frequento la 4Z al liceo immaginario Volta")
    assertNotNull(res.answer)
    h.awaitAfterTurn()
    keyguard.setIsDeviceLocked(false)
    assertEquals("Telefono bloccato al dispatch: niente estrattore", 0, h.extractCalls.get())
  }

  // --- C13 ---

  @Test
  fun c13NoMockkFallbackInEngine() = runBlocking {
    val memory = mockk<MemoryRepository>(relaxed = true)
    coEvery { memory.prompt(any(), any(), any()) } throws io.mockk.MockKException("finto")
    coEvery { memory.promptBlock(any()) } returns "BLOCCO-RIPIEGO-55"
    val h = harness(memory = memory)
    val cid = h.newChat()
    runCatching { h.ask(cid, "Che classe frequento?") }
    assertTrue("Il codice di produzione non conosce MockK", h.streamPrompts.none { it.contains("BLOCCO-RIPIEGO-55") })
  }

  private suspend fun withTimeoutOrFail(block: suspend () -> Unit) = kotlinx.coroutines.withTimeout(10_000L) { block() }

  private companion object {
    const val CLASS_FACT = "Studia nella classe 4Z del liceo Volta"
  }
}
