package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.ProfileDependency
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.research.ProfileQuery
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prove rosse → verdi del giro finale (R2 motore, R4 motore, R9, R11a) su AssistantEngine.
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoryR2EngineTest {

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

  private class WriteBarrierStore(
    private val inner: AiMemoryStore = AiMemoryStore.inMemory(),
    val entered: CompletableDeferred<Unit> = CompletableDeferred(),
    val release: CompletableDeferred<Unit> = CompletableDeferred(),
    val armed: AtomicBoolean = AtomicBoolean(false),
  ) : AiMemoryStore {
    override suspend fun read(): ByteArray? = inner.read()
    override suspend fun write(bytes: ByteArray) {
      if (armed.getAndSet(false)) {
        entered.complete(Unit)
        release.await()
      }
      inner.write(bytes)
    }
    override suspend fun delete() = inner.delete()
  }

  // --- R2 nel prompt reale del motore ---

  @Test
  fun r2EnginePromptHidesUndoneUpdate() = runBlocking {
    val rh = ResearchHarness(context, db, autoSave = true)
    rh.run()
    val ev = db.durable().validEvidence().single()
    val p2 = ProfileItem("p-upd-eng", ev.field, "Ascolta rock strumentale fittizio", "INFERENCE", ev.jobId, 999L, status = "PENDING")
    db.durable().profile(p2)
    db.durable().dependency(ProfileDependency(p2.id, ev.id))
    val prop2 = AiMemoryProposal(
      text = MemoryRoomSync.researchText(ev.field, p2.value),
      key = AiMemoryProposal.normalizeKey(ev.field),
      observedAtMillis = 200_000L,
      value = p2.value,
      origin = AiMemory.OriginInference,
      evidence = listOf(AiMemoryEvidence(ev.id, grant = ev.grantId, app = rh.pkg, record = ev.recordKey, field = ev.field)),
    )
    val outcome = rh.memory.rememberResearch(p2.id, prop2, AiMemorySource.research(rh.pkg, "Fluidify"))
    assertEquals(AiMemoryProposalResult.OutcomeUpdated, outcome.result)
    assertTrue(rh.memory.undo(outcome.notice!!.id))

    val eh = EngineHarness(context, db, bg, autoSave = true, memoryOverride = rh.memory, vaultOverride = rh.vault)
    val retrieved = rh.profile.retrieve(ProfileQuery(listOf(ev.field)))
    eh.turnPrivacy = { q -> eh.publicTurn(q, profile = retrieved, block = rh.profile.render(retrieved), currentReads = { listOf(rh.read) }) }
    val cid = eh.newChat()
    val res = eh.ask(cid, "Che musica ascolto di solito?")
    assertNotNull(res.answer)
    val prompt = eh.streamPrompts.single()
    assertTrue("Il prompt contiene il valore ripristinato", prompt.contains("strumentale fittizia"))
    assertFalse("Il prompt del motore non reinserisce la versione annullata", prompt.contains("rock strumentale"))
    assertTrue("retrieve non espone la versione annullata", retrieved.none { it.item.value.contains("rock strumentale") })
  }

  @Test
  fun r2EnginePromptHidesOldUserStmt() = runBlocking {
    val rh = ResearchHarness(context, db, autoSave = true)
    assertEquals(ResearchProfile.Correction.Saved, rh.profile.correct("stmt-eng-1", "cv.grades", "media 7 di prova"))
    val mem = rh.book().memories.value.single()
    assertNotNull(rh.memory.correct(mem.id, "Rendimento ottimo in fisica"))

    val eh = EngineHarness(context, db, bg, autoSave = true, memoryOverride = rh.memory, vaultOverride = rh.vault)
    val retrieved = rh.profile.retrieve(ProfileQuery(listOf("cv.grades")))
    eh.turnPrivacy = { q -> eh.publicTurn(q, profile = retrieved, block = rh.profile.render(retrieved)) }
    val cid = eh.newChat()
    val res = eh.ask(cid, "Qual e' la mia media dei voti?")
    assertNotNull(res.answer)
    val prompt = eh.streamPrompts.single()
    assertFalse("Il vecchio USER_STATEMENT non rientra nel prompt: $prompt", prompt.contains("media 7 di prova"))
    assertTrue("Il vecchio USER_STATEMENT e' superato anche in retrieve", retrieved.none { it.item.value.contains("media 7 di prova") })
  }

  // --- R4 motore ---

  @Test
  fun r4FenceChecksGrantBeforeAndAfter() = runBlocking {
    val h = EngineHarness(context, db, bg, autoSave = true, tools = listOf(fakeReader("orologio_finto", "ore 10")))
    val grant = SourceGrant("g-r4", "dev.prova.fonte", "auth.r4", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE)
    db.durable().grant(grant)
    h.memory.remember(
      AiMemoryProposal(
        "Ascolta musica barocca fittizia",
        key = "musica.gusti",
        always = true,
        origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-r4", grant = "g-r4", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    // Controllo positivo: a grant attivo il fatto entra davvero nel payload dello stream.
    val cidOk = h.newChat("ok")
    assertNotNull(h.ask(cidOk, "Che musica ascolto?").answer)
    assertTrue("Controllo positivo: il payload non e' vuoto e contiene il fatto", h.streamPrompts.last().contains("barocca fittizia"))

    // 1. Revoca in aria_grants prima dello stream (senza toccare il book!): il fence blocca l'invio!
    val beforePrompts = h.streamPrompts.size
    h.onRouter = { db.durable().grant(grant.copy(enabled = false)) }
    val cidPre = h.newChat("pre")
    val preRes = h.ask(cidPre, "Che musica ascolto?")
    assertNull("Grant revocato in aria_grants prima dello stream blocca il turno", preRes.answer)
    assertEquals("Nessuno stream partito con grant revocato", beforePrompts, h.streamPrompts.size)

    // 2. Revoca in aria_grants DURANTE lo stream (prima di conversations.complete): blocca consegna/salvataggio!
    db.durable().grant(grant.copy(enabled = true))
    h.onRouter = {}
    h.streamHandler = {
      db.durable().grant(grant.copy(enabled = false))
      listOf(EngineHarness.text("RISPOSTA-DA-BLOCCARE"), EngineHarness.finish())
    }
    val cidPost = h.newChat("post")
    val postRes = h.ask(cidPost, "Che musica ascolto?")
    assertNull("Grant revocato durante lo stream blocca la consegna", postRes.answer)
    assertTrue(
      "La risposta non viene salvata come DONE",
      db.messages().listByConversation(cidPost).none { it.status == MessageStatus.DONE.name && it.text.contains("RISPOSTA-DA-BLOCCARE") },
    )
  }

  @Test
  fun r4SourcedPromptClearsLastSafe() = runBlocking {
    val h = EngineHarness(context, db, bg, autoSave = true)
    db.durable().grant(SourceGrant("g-src", "dev.prova.fonte", "auth.s", "utente", null, "history_records", null, 1, true, "gen-1", Long.MAX_VALUE))
    h.memory.remember(
      AiMemoryProposal(
        "Ascolta musica da camera fittizia",
        key = "musica.gusti",
        always = true,
        origin = AiMemory.OriginInference,
        evidence = listOf(AiMemoryEvidence("ev-src", grant = "g-src", app = "dev.prova.fonte", field = "musica.gusti")),
      ),
      AiMemorySource.research("dev.prova.fonte", "Fonte di prova"),
      confirmed = true,
    )
    h.streamHandler = {
      listOf(EngineHarness.text("SENTINELLA-RICORDO-FONTE-91: ascolti musica da camera."), EngineHarness.finish())
    }
    val cid = h.newChat()
    // Turno 1: nessun profilo mirato ne' tool, ma un fatto di fonte entra dal prompt generico.
    assertNotNull(h.ask(cid, "Che musica mi consigli?").answer)
    h.awaitAfterTurn()
    assertTrue(h.streamPrompts.last().contains("musica da camera fittizia"))
    // Revoca della fonte.
    h.memory.forgetFromGrant("g-src")
    db.durable().grant(SourceGrant("g-src", "dev.prova.fonte", "auth.s", "utente", null, "history_records", null, 2, false, null, null))
    // Turno 2: fatto personale -> l'estrattore non deve ricevere la risposta del Turno 1 come previousAnswer.
    h.streamHandler = { listOf(EngineHarness.text("Va bene."), EngineHarness.finish()) }
    assertNotNull(h.ask(cid, "Frequento la 4Z al liceo immaginario Volta").answer)
    h.awaitAfterTurn()
    assertEquals(1, h.extractRequests.size)
    val payload = h.extractRequests.single().messages.joinToString("\n") { it.toString() }
    assertFalse("La risposta basata su ricordo di fonte non entra in previousAnswer", payload.contains("SENTINELLA-RICORDO-FONTE-91"))
  }

  @Test
  fun r4KeepCachedBranchClearsSafe() = runBlocking {
    val h = EngineHarness(context, db, bg, autoSave = true, tools = listOf(fakeReader("cerca_web", "dati web finti")))
    h.extractHandler = { _, _ -> NO_FACT_REPLY }
    val cid = h.newChat()

    // Ramo A (sicuro): qA -> aA
    assertNotNull(h.ask(cid, "Ciao").answer)
    val qA = db.messages().listByConversation(cid).first { it.role == MessageRole.USER.name }

    // Ramo B (edit di qA, con lettura esterna -> non sicuro): qB -> aB ("SENTINELLA-RAMO-B")
    h.streamHandler = { req ->
      if (req.messages.lastOrNull() is Message.ToolResult) {
        listOf(EngineHarness.text("SENTINELLA-RAMO-B: notizia dal web."), EngineHarness.finish())
      } else {
        EngineHarness.toolCall("cerca_web")
      }
    }
    assertNotNull(h.ask(cid, "Cerca sul web") { it.copy(anchor = Anchor.Edit(qA.id)) }.answer)
    val aB = db.messages().listByConversation(cid).last { it.role == MessageRole.ASSISTANT.name }

    // Torna sul Ramo A e fai un turno sicuro -> memoryConversations[cid] ora ha leafId = aA2, lastTurnSafe = true.
    h.conversations.selectVersion(cid, qA.id)
    h.streamHandler = { listOf(EngineHarness.text("Risposta sicura ramo A."), EngineHarness.finish()) }
    assertNotNull(h.ask(cid, "Come stai?").answer)

    // Torna sul Ramo B (leaf = aB) e fai un turno che FALLISCE (keepCached!).
    h.conversations.selectVersion(cid, aB.id)
    h.streamHandler = { throw AiError.Network("rete di prova giu'") }
    assertNull(h.ask(cid, "Dimmi altro").answer)

    // Ora, sempre sul Ramo B, manda un fatto personale: keepCached non deve aver ereditato lastTurnSafe dal Ramo A!
    h.streamHandler = { listOf(EngineHarness.text("Capito."), EngineHarness.finish()) }
    assertNotNull(h.ask(cid, "Frequento la 4Z al liceo immaginario Volta").answer)
    h.awaitAfterTurn()
    assertEquals(1, h.extractRequests.size)
    val payload = h.extractRequests.single().messages.joinToString("\n") { it.toString() }
    assertFalse("keepCached dopo cambio ramo non eredita lastTurnSafe: $payload", payload.contains("SENTINELLA-RAMO-B"))
  }

  // --- R9 ---

  @Test
  fun r9DeleteAfterReplyRollsBack() = runBlocking {
    val barrierStore = WriteBarrierStore()
    val h = EngineHarness(context, db, bg, autoSave = true, store = barrierStore)
    h.vault.ensureOpen()
    val cid = h.newChat()
    barrierStore.armed.set(true)
    assertNotNull(h.ask(cid, "Frequento la 4Z al liceo immaginario Volta").answer)

    // Sospende esattamente dopo afterReply(), durante book.remember()!
    withTimeout(5_000L) { barrierStore.entered.await() }
    h.conversations.delete(cid)
    barrierStore.release.complete(Unit)
    h.awaitAfterTurn()

    val book = (h.vault.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue("Chat eliminata dopo afterReply: nessun ricordo superstite nel book", book.memories.value.isEmpty())
    assertTrue("Nessuna proposta superstite nel book", book.pending.value.isEmpty())
  }

  @Test
  fun r9BranchAfterReplyRollsBack() = runBlocking {
    val barrierStore = WriteBarrierStore()
    val h = EngineHarness(context, db, bg, autoSave = false, store = barrierStore)
    h.vault.ensureOpen()
    val cid = h.newChat()
    h.extractHandler = { _, _ -> NO_FACT_REPLY }
    assertNotNull(h.ask(cid, "Ciao").answer)
    val q0 = db.messages().listByConversation(cid).first { it.role == MessageRole.USER.name }
    assertNotNull(h.ask(cid, "Buongiorno") { it.copy(anchor = Anchor.Edit(q0.id)) }.answer)
    val q0b = db.messages().listByConversation(cid).last { it.role == MessageRole.USER.name }
    h.conversations.selectVersion(cid, q0.id)

    h.extractHandler = { _, _ -> FAKE_FACT_REPLY }
    barrierStore.armed.set(true)
    assertNotNull(h.ask(cid, "Frequento la 4Z al liceo immaginario Volta").answer)

    withTimeout(5_000L) { barrierStore.entered.await() }
    // Cambio ramo dopo afterReply(), prima/durante remember()!
    h.conversations.selectVersion(cid, q0b.id)
    barrierStore.release.complete(Unit)
    h.awaitAfterTurn()

    val book = (h.vault.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue("Cambio ramo dopo afterReply: nessun ricordo superstite", book.memories.value.isEmpty())
    assertTrue("Cambio ramo dopo afterReply: nessuna proposta superstite", book.pending.value.isEmpty())
  }

  @Test
  fun r9OutboxReplayRetriesOnError() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val failFirst = AtomicBoolean(true)
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
    val h = EngineHarness(context, db, bg, autoSave = true, store = store, vaultOverride = vault)
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Ciao").answer)
    val msgId = db.messages().listByConversation(cid).last { it.role == MessageRole.ASSISTANT.name }.id

    // Scrive un avviso pendente nell'outbox simulando un crash fra cassaforte e appendMemoryNotices.
    val notice = PersistedMemoryNotice("n-outbox-1", AiMemoryNotice.KindRemembered, memoryId = "m1", text = "Suona il flauto di prova", atMillis = 1_000L)
    h.memory.recordOutbox(msgId, listOf(notice))

    // Un nuovo motore che al primo pendingOutbox() fallisce in modo transitorio, e al secondo riesce.
    val flakyRepo = object {
      val repo = io.mockk.spyk(h.memory)
      init {
        io.mockk.coEvery { repo.pendingOutbox() } coAnswers {
          if (failFirst.getAndSet(false)) throw IOException("errore transitorio outbox")
          h.memory.pendingOutbox()
        }
      }
    }.repo
    val h2 = EngineHarness(context, db, bg, autoSave = true, store = store, memoryOverride = flakyRepo, vaultOverride = vault)

    // Giro 1: fallisce in modo transitorio; l'avviso non e' ancora sul messaggio.
    assertNotNull(h2.ask(cid, "Prima domanda").answer)
    assertTrue(h2.conversations.message(msgId)!!.memoryNotices.isEmpty())

    // Giro 2: outboxReplayed non doveva essere marcato true sul fallimento -> ora riprova e consegna!
    assertNotNull(h2.ask(cid, "Seconda domanda").answer)
    assertEquals(
      "Dopo errore transitorio l'outbox deve ritentare e consegnare la card",
      listOf("n-outbox-1"),
      h2.conversations.message(msgId)!!.memoryNotices.map { it.id },
    )
    assertTrue(h.memory.pendingOutbox().isEmpty())
  }

  // --- R11 (a) ---

  @Test
  fun r11RegenerateShareBlocksExtract() = runBlocking {
    val h = EngineHarness(context, db, bg, autoSave = true)
    val first = h.ask(null, "Frequento la 4Z al liceo immaginario Volta") { it.copy(source = "share", shareConfirmed = false) }
    assertNotNull(first.answer)
    h.awaitAfterTurn()
    assertEquals("Il turno condiviso iniziale resta bloccato", 0, h.extractCalls.get())

    val assistantMsg = db.messages().listByConversation(first.conversationId).last { it.role == MessageRole.ASSISTANT.name }
    // Rigenera (con source = "app" di default come fa la UI): la provenienza share della domanda deve restare protetta!
    val regen = h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta") {
      it.copy(anchor = Anchor.Regenerate(assistantMsg.id))
    }
    assertNotNull(regen.answer)
    h.awaitAfterTurn()
    assertEquals("Rigenerare un turno condiviso non deve attivare l'estrattore", 0, h.extractCalls.get())
  }

  /**
   * `.6b2-bis` (§ 6.4, § 9.5.7) · Una domanda condivisa non confermata (non la prima: il segno e' quello di
   * `SharedMessageProvenance`, non la regola della prima domanda di una chat condivisa) resta tale nella copia di «Nuova chat
   * da qui»: rigenerata li', niente dopo-turno.
   */
  @Test
  fun copyKeepsTheShareGuard() = runBlocking {
    val h = EngineHarness(context, db, bg, autoSave = true)
    val first = h.ask(null, "Domanda mia finta sul meteo")
    h.awaitAfterTurn()
    val shared = h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta") { it.copy(source = "share", shareConfirmed = false) }
    assertNotNull(shared.answer)
    h.awaitAfterTurn()
    val calls = h.extractCalls.get()
    val answer = db.messages().listByConversation(first.conversationId).last { it.role == MessageRole.ASSISTANT.name }
    val copy = (h.conversations.copyBranch(first.conversationId, answer.id, 9_000L) as dev.pampa.pampai.core.assistant.db.CopyResult.Copied).conversationId
    val copied = db.messages().listByConversation(copy).last { it.role == MessageRole.ASSISTANT.name }
    val regen = h.ask(copy, "Frequento la 4Z al liceo immaginario Volta") { it.copy(anchor = Anchor.Regenerate(copied.id)) }
    assertNotNull(regen.answer)
    h.awaitAfterTurn()
    assertEquals("Rigenerare nella copia un turno condiviso non deve attivare l'estrattore", calls, h.extractCalls.get())
  }

  @Test
  fun r9OutboxReplayOffBranchRollsBack() = runBlocking {
    // Sol R9 + Opus m5: se un messaggio nell'outbox e' finito fuori dal ramo attivo, replayOutboxOnce non appende la card e annulla nel book.
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = true)) }, Dispatchers.IO)
    val h = EngineHarness(context, db, bg, autoSave = true, store = store, vaultOverride = vault)
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Prima domanda sul ramo A").answer)
    val msgA = db.messages().listByConversation(cid).last { it.role == MessageRole.ASSISTANT.name }.id

    // Salva un ricordo reale nel book e mette la sua card nell'outbox per msgA.
    val out = h.memory.remember(
      dev.antigravity.fluidengine.ai.memory.AiMemoryProposal("Suona il violoncello di prova"),
      dev.antigravity.fluidengine.ai.memory.AiMemorySource.chat(cid),
      confirmed = true,
    )
    val notice = out.notice!!
    h.memory.recordOutbox(msgA, listOf(PersistedMemoryNotice.from(notice)))

    // Rigenera msgA cosi' msgA finisce fuori dal ramo attivo!
    assertNotNull(h.ask(cid, "Prima domanda sul ramo A") { it.copy(anchor = Anchor.Regenerate(msgA)) }.answer)

    // Un nuovo motore fa replay dell'outbox: msgA e' fuori ramo -> nessuna card su msgA e ricordo annullato nel book!
    val h2 = EngineHarness(context, db, bg, autoSave = true, store = store, vaultOverride = vault)
    h2.engine.replayOutboxOnce()

    assertTrue("Nessuna card appesa su un messaggio fuori ramo", h2.conversations.message(msgA)!!.memoryNotices.isEmpty())
    assertTrue("Il ricordo legato al messaggio fuori ramo viene annullato nel book", h2.memory.listAiMemories().isEmpty())
    assertTrue(h2.memory.pendingOutbox().isEmpty())
  }

  @Test
  fun r11RegenerateShareFallbackFirst() = runBlocking {
    // Sol R11: se il processo si ferma prima di markShared sulla prima domanda di una chat condivisa, Rigenera resta protetto!
    val h = EngineHarness(context, db, bg, autoSave = true)
    val first = h.ask(null, "Frequento la 4Z al liceo immaginario Volta") { it.copy(source = "share", shareConfirmed = false) }
    assertNotNull(first.answer)
    h.awaitAfterTurn()
    // Simula marcatore SharedPreferences mancante/non committato prima del riavvio:
    SharedMessageProvenance(context).clearAll()

    val assistantMsg = db.messages().listByConversation(first.conversationId).last { it.role == MessageRole.ASSISTANT.name }
    val regen = h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta") {
      it.copy(anchor = Anchor.Regenerate(assistantMsg.id))
    }
    assertNotNull(regen.answer)
    h.awaitAfterTurn()
    assertEquals("Anche senza marcatore prefs, la prima domanda di una chat share resta protetta su Rigenera", 0, h.extractCalls.get())
  }

  @Test
  fun r9ReplayKeepsOutboxIfVaultDown() = runBlocking {
    // Sol giro 3 R9: se il messaggio e' fuori ramo ma la cassaforte e' Unreadable, replayOutboxOnce NON cancella l'outbox!
    val failOpen = AtomicBoolean(false)
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ if (failOpen.get()) throw IOException("cassaforte giu'") else AiMemoryBook.open(store, AiMemoryConfig(autoSave = false)) }, Dispatchers.IO)
    val h = EngineHarness(context, db, bg, autoSave = false, store = store, vaultOverride = vault)
    val cid = h.newChat()
    assertNotNull(h.ask(cid, "Prima domanda").answer)
    val msgA = db.messages().listByConversation(cid).last { it.role == MessageRole.ASSISTANT.name }.id
    val out = h.memory.remember(
      dev.antigravity.fluidengine.ai.memory.AiMemoryProposal("Suona il clarinetto di prova"),
      dev.antigravity.fluidengine.ai.memory.AiMemorySource.chat(cid),
      confirmed = false,
    )
    val notice = out.notice!!
    h.memory.recordOutbox(msgA, listOf(PersistedMemoryNotice.from(notice)))
    // Sposta msgA fuori dal ramo attivo.
    assertNotNull(h.ask(cid, "Prima domanda") { it.copy(anchor = Anchor.Regenerate(msgA)) }.answer)

    // Rende la cassaforte temporaneamente illeggibile su un nuovo motore:
    failOpen.set(true)
    val closedVault = MemoryVault({ if (failOpen.get()) throw IOException("cassaforte giu'") else AiMemoryBook.open(store, AiMemoryConfig(autoSave = false)) }, vault.journal, Dispatchers.IO)
    val h2 = EngineHarness(context, db, bg, autoSave = false, store = store, vaultOverride = closedVault)
    h2.engine.replayOutboxOnce()
    assertEquals("Con cassaforte Unreadable l'outbox non va cancellato", 1, h2.memory.pendingOutbox().size)

    // Quando la cassaforte torna leggibile, il replay successivo chiude la proposta pendente e svuota l'outbox.
    failOpen.set(false)
    val reopened = closedVault.retryOpen() as MemoryVaultState.Ready
    assertEquals(1, reopened.book.pending.value.size)
    h2.engine.replayOutboxOnce()
    assertTrue("Alla ripresa con book Ready la proposta fuori ramo e' chiusa", reopened.book.pending.value.isEmpty())
    assertTrue("E l'outbox ora e' vuoto", h2.memory.pendingOutbox().isEmpty())
  }

  @Test
  fun r11EditSharedPreservesGuard() = runBlocking {
    // Sol giro 3 R11: «Modifica e rinvia» (Anchor.Edit) su una domanda condivisa conserva la protezione share anche sulla successiva Rigenera!
    val h = EngineHarness(context, db, bg, autoSave = true)
    val first = h.ask(null, "Frequento la 4Z al liceo immaginario Volta") { it.copy(source = "share", shareConfirmed = false) }
    assertNotNull(first.answer)
    h.awaitAfterTurn()
    val firstUser = db.messages().listByConversation(first.conversationId).first { it.role == MessageRole.USER.name }

    val edited = h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta!") {
      it.copy(anchor = Anchor.Edit(firstUser.id))
    }
    assertNotNull(edited.answer)
    h.awaitAfterTurn()
    assertEquals("Modifica e rinvia su testo condiviso non deve attivare l'estrattore", 0, h.extractCalls.get())

    val editedAssistant = db.messages().listByConversation(first.conversationId).last { it.role == MessageRole.ASSISTANT.name }
    val regenEdited = h.ask(first.conversationId, "Frequento la 4Z al liceo immaginario Volta!") {
      it.copy(anchor = Anchor.Regenerate(editedAssistant.id))
    }
    assertNotNull(regenEdited.answer)
    h.awaitAfterTurn()
    assertEquals("Anche la rigenerazione della versione modificata resta protetta", 0, h.extractCalls.get())
  }
}
