package dev.pampa.pampai.core.assistant.tools

import androidx.room.Room
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.BridgeNegotiation
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolCoverage
import dev.antigravity.fluidengine.ai.tools.ToolEntityRef
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.pampa.pampai.core.assistant.bridge.SourceBridgeCalls
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.bridge.SourceFailureText
import dev.pampa.pampai.core.assistant.bridge.mount
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.PreviousOperationRequiresDecision
import dev.pampa.pampai.core.assistant.receipts.toReceipt
import dev.pampa.pampai.core.assistant.runtime.HistoryHarness
import dev.pampa.pampai.core.assistant.settings.SettingWorld
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Uscita 2.0.0 · `fluidify_playlist_append` parte solo se ogni indirizzo in `uris` ha il suo id scritto dalla persona:
 * nella domanda di adesso (compreso il testo condiviso) o in un suo messaggio precedente ancora in vista.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaylistAppendGuardTest {

  private val w = SettingWorld(ConfirmationOutcome.CONFIRMED)

  @After fun close() {
    w.close()
  }

  private class FakeFluidify : BridgeCalls {
    var describes = 0
    var appendResult: RemoteResult? = null
    val runs = mutableListOf<Triple<String, JsonObject, String>>()

    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?> {
      describes++
      return "Fluidify: $name?" to "Dettaglio $name"
    }

    override suspend fun run(
      authority: String,
      name: String,
      args: JsonObject,
      confirmed: Boolean,
      requestId: String,
      language: String,
    ): RemoteResult {
      runs += Triple(name, args, requestId)
      if (name == "playlist_append") appendResult?.let { return it }
      val data = when (name) {
        "capabilities" -> buildJsonObject {
          put("account", ACCOUNT)
          put("source", "spotify")
        }
        else -> buildJsonObject { put("ok", true) }
      }
      return RemoteResult.Done(
        "fatto",
        false,
        emptyList(),
        ToolResultDetails(
          ToolOutcome.COMPLETED,
          data = data,
          entities = listOf(ToolEntityRef("spotify", "playlist", PLAYLIST_ID)),
          sources = listOf(ToolSourceRef("spotify", account = ACCOUNT)),
          coverage = ToolCoverage(true),
          freshness = ToolFreshness(observedAtMillis = 100L),
        ),
      )
    }

    override suspend fun status(authority: String, jobId: String): RemoteResult = error("no jobs")
    override suspend fun cancel(authority: String, jobId: String) = Unit
    override fun readPart(part: RemotePart): ByteArray? = null
  }

  private fun fluidifyCatalog(): RemoteCatalog {
    val appendSchema = Schema.obj(
      mapOf(
        "account" to Schema.str("account spotify"),
        "playlistId" to Schema.str("id playlist"),
        "uris" to Schema.strArray("indirizzi spotify:track:<id>"),
      ),
      required = listOf("account", "playlistId", "uris"),
    )
    val createSchema = Schema.obj(
      mapOf("account" to Schema.str("account"), "name" to Schema.str("nome")),
      required = listOf("account", "name"),
    )
    val renameSchema = Schema.obj(
      mapOf("account" to Schema.str("account"), "playlistId" to Schema.str("id"), "name" to Schema.str("nome")),
      required = listOf("account", "playlistId", "name"),
    )
    return RemoteCatalog(
      protocol = 2,
      authority = "dev.pampa.fluidify.tools",
      packageName = "dev.pampa.fluidify",
      appId = "fluidify",
      domain = "fluidify",
      appLabel = "Fluidify",
      appVersion = "1.0",
      hint = "Playlist e ascolti Spotify",
      vocabulary = listOf("spotify", "playlist"),
      categories = emptyList(),
      groups = listOf(RemoteGroupInfo("playlist", "playlist", "Playlist Spotify", null, null, true, true)),
      tools = listOf(
        RemoteToolInfo("capabilities", "playlist", "Capacità", Schema.obj(emptyMap()), false, false, false),
        RemoteToolInfo("playlist_append", "playlist", "Aggiunge brani", appendSchema, true, false, true),
        RemoteToolInfo("playlist_create", "playlist", "Crea una playlist", createSchema, true, false, true),
        RemoteToolInfo("playlist_rename", "playlist", "Rinomina una playlist", renameSchema, true, false, true),
      ),
    )
  }

  private val host = object : RemoteToolHost<PampaiToolContext> {
    override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? =
      ctx.confirm(toolName, text.title, text.detail)

    override fun language(ctx: PampaiToolContext): String = ctx.language
    override fun actionsEnabled(ctx: PampaiToolContext): Boolean = ctx.actionsEnabled
    override val actionsOffText: String get() = ACTIONS_OFF
  }

  private fun mountedRegistry(bridge: FakeFluidify): RegistryHolder {
    val raw = fluidifyCatalog()
    val agreement = BridgeNegotiation(2, setOf(BridgeProtocol.CAP_TYPED_RESULTS, BridgeProtocol.CAP_OPERATION_ID))
    val gated = SourceBridgePolicy.catalog(raw, agreement)
    val set = mount(SourceBridgeCalls(bridge, gated), gated, host, PampaiVariant.Release, raw = raw)
    return RegistryHolder().also { it.setRemote(listOf(set)) }
  }

  private fun appendArgs(vararg uris: String): JsonObject = buildJsonObject {
    put("account", ACCOUNT)
    put("playlistId", PLAYLIST_ID)
    put("uris", buildJsonArray { uris.forEach { add(JsonPrimitive(it)) } })
  }

  private fun assertRefused(output: ToolOutput, bridge: FakeFluidify) {
    assertEquals(ToolOutcome.ERROR, output.result?.outcome)
    assertNotEquals("non deve diventare UNCERTAIN nel registro", "tool_error", output.result?.error?.code)
    assertEquals(false, output.result?.error?.retryable)
    val low = output.text.lowercase()
    assertTrue("deve chiedere il link: ${output.text}", "link" in low)
    assertTrue("deve dire di non riprovare: ${output.text}", "non riprovare" in low || "non provare" in low)
    assertEquals("niente finestra di conferma", 0, w.asked.size)
    assertEquals("nemmeno describe", 0, bridge.describes)
    assertTrue("niente chiamate a Fluidify", bridge.runs.isEmpty())
  }

  // ── 1. Link nella domanda (e testo condiviso) → conferma e una sola chiamata, stesso requestId ───────────────────

  @Test fun linkInQuestionConfirmsAndCallsOnceWithSameRequestId() = runBlocking {
    val forms = listOf(
      "https://open.spotify.com/track/$ID1?si=abc123def",
      "https://open.spotify.com/intl-it/track/$ID1",
      "spotify:track:$ID1",
    )
    forms.forEachIndexed { i, link ->
      val bridge = FakeFluidify()
      val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
      w.asked.clear()
      val requestId = "op-domanda-$i"
      val ctx = w.ctx(question = "Aggiungi $link alla playlist Prova")
      val out = tool.run(appendArgs("spotify:track:$ID1"), ctx, ToolExecution(requestId))
      assertEquals(link, ToolOutcome.COMPLETED, out.result?.outcome)
      assertEquals(link, 1, w.asked.size)
      assertEquals(link, 1, bridge.describes)
      val appends = bridge.runs.filter { it.first == "playlist_append" }
      assertEquals(link, 1, appends.size)
      assertEquals(link, requestId, appends.single().third)
      assertEquals(link, requestId, out.result?.operation?.id)
    }

    // Anche nel testo condiviso da un'altra app (`quotedText`).
    val bridge = FakeFluidify()
    val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
    w.asked.clear()
    val sharedCtx = w.ctx(
      question = "Aggiungi alla playlist",
      quoted = "Per Elisa\nhttps://open.spotify.com/track/$ID1?si=condiviso",
      untrusted = true,
    )
    val out = tool.run(appendArgs("spotify:track:$ID1"), sharedCtx, ToolExecution("op-condiviso"))
    assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
    assertEquals(1, w.asked.size)
    assertEquals(1, bridge.describes)
    assertEquals(listOf("op-condiviso"), bridge.runs.filter { it.first == "playlist_append" }.map { it.third })
  }

  // ── 2. Link in un messaggio precedente della persona → passa ──────────────────────────────────────────────────────

  @Test fun linkInEarlierUserMessagePasses() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    w.app.deleteDatabase("playlist-append-precedente.db")
    val db = Room.databaseBuilder(w.app, PampaiDatabase::class.java, "playlist-append-precedente.db").build()
    try {
      val bridge = FakeFluidify()
      val holder = mountedRegistry(bridge)
      val h = HistoryHarness(w.app, db, scope, holder = holder)
      val chat = h.newChat()
      assertNotNull(h.ask(chat, "Tieni questo brano: https://open.spotify.com/intl-it/track/$ID1?si=1").answer)
      assertNotNull(h.ask(chat, "Aggiungilo alla playlist Prova").answer)
      val secondTurnCtx = h.askInputs.last().toolContext
      val ctx = w.ctx(
        question = secondTurnCtx.userQuestion,
        earlier = secondTurnCtx.earlier,
      )
      val tool = holder.catalog.value.registry.find("fluidify_playlist_append")!!
      val out = tool.run(appendArgs("spotify:track:$ID1"), ctx, ToolExecution("op-prima"))
      assertEquals(ToolOutcome.COMPLETED, out.result?.outcome)
      assertEquals(1, w.asked.size)
      assertEquals(1, bridge.describes)
      assertEquals(listOf("op-prima"), bridge.runs.filter { it.first == "playlist_append" }.map { it.third })
    } finally {
      scope.cancel()
      db.close()
    }
  }

  // ── 3. Nessun link → niente conferma, niente describe, niente chiamata, errore giusto ─────────────────────────────

  @Test fun noLinkRefusesBeforeDescribeAndConfirmation() = runBlocking {
    val bridge = FakeFluidify()
    val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
    val ctx = w.ctx(question = "Aggiungi Per Elisa alla playlist Prova")
    val out = tool.run(appendArgs("spotify:track:$ID1"), ctx, ToolExecution("op-inventato"))
    assertRefused(out, bridge)
    assertFalse("nella traccia risulta non partita", ctx.traces.last().started)
    assertNull("anche describe diretto non chiama Fluidify", tool.describe(appendArgs("spotify:track:$ID1"), ctx))
    assertEquals(0, bridge.describes)
  }

  // ── 4. Due indirizzi, uno scritto e uno no → niente (mai aggiunta a metà) ─────────────────────────────────────────

  @Test fun oneWrittenAndOneInventedRefusesEverything() = runBlocking {
    val bridge = FakeFluidify()
    val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
    val ctx = w.ctx(question = "Aggiungi https://open.spotify.com/track/$ID1 e anche Per Elisa")
    val out = tool.run(appendArgs("spotify:track:$ID1", "spotify:track:$ID2"), ctx, ToolExecution("op-meta"))
    assertRefused(out, bridge)

    // Anche lista vuota: non parte niente.
    val emptyOut = tool.run(appendArgs(), ctx, ToolExecution("op-vuota"))
    assertRefused(emptyOut, bridge)
  }

  // ── 5. ID solo in pagina web, risultato di strumento o risposta di Aria → niente ──────────────────────────────────

  @Test fun idOnlyInWebPageToolResultOrAriaReplyIsRefused() = runBlocking {
    // 5a: nella stessa risposta, arrivato da una pagina web o da uno strumento (TurnAddresses ce l'ha, la persona no).
    val bridgeSame = FakeFluidify()
    val toolSame = mountedRegistry(bridgeSame).catalog.value.registry.find("fluidify_playlist_append")!!
    val ctxSame = w.ctx(question = "Aggiungi quel brano alla playlist")
    ctxSame.addresses.add("https://open.spotify.com/track/$ID1")
    ctxSame.addresses.addLinks(listOf("https://open.spotify.com/intl-it/track/$ID2"))
    ctxSame.trace(w.read("fluidify_playlist_tracks"))
    assertNotNull("TurnAddresses vede il link della pagina", ctxSame.addresses.find("https://open.spotify.com/track/$ID1"))
    assertRefused(toolSame.run(appendArgs("spotify:track:$ID1"), ctxSame, ToolExecution("op-web-qui")), bridgeSame)
    assertRefused(toolSame.run(appendArgs("spotify:track:$ID2"), ctxSame, ToolExecution("op-link-qui")), bridgeSame)

    // 5b e 5c: attraverso AssistantEngine vero: risposta precedente di Aria, risultato di uno strumento e pagina web di prima.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    w.app.deleteDatabase("playlist-append-altre-fonti.db")
    val db = Room.databaseBuilder(w.app, PampaiDatabase::class.java, "playlist-append-altre-fonti.db").build()
    try {
      val bridge = FakeFluidify()
      val holder = mountedRegistry(bridge)
      val h = HistoryHarness(w.app, db, scope, holder = holder)
      val chat = h.newChat()
      // Turno 1: Aria nomina il link nella sua risposta e uno strumento ha appena restituito un altro id.
      var round = 0
      h.streamHandler = {
        round++
        if (round == 1) {
          HistoryHarness.toolCall("leggi_pagina", """{"url":"https://open.spotify.com/track/$ID2"}""", id = "c1")
        } else {
          listOf(
            HistoryHarness.text("Ecco il brano: https://open.spotify.com/track/$ID1 e spotify:track:$ID2"),
            HistoryHarness.finish(),
          )
        }
      }
      assertNotNull(h.ask(chat, "Che brano era quello?").answer)

      h.streamHandler = { listOf(HistoryHarness.text("Fatto"), HistoryHarness.finish()) }
      assertNotNull(h.ask(chat, "Metti quei due brani in Prova").answer)
      val turn2 = h.askInputs.last().toolContext
      val tool = holder.catalog.value.registry.find("fluidify_playlist_append")!!

      // ID1 scritto solo da Aria nella risposta di prima → rifiutato.
      val ctxAria = w.ctx(question = turn2.userQuestion, earlier = turn2.earlier)
      assertRefused(tool.run(appendArgs("spotify:track:$ID1"), ctxAria, ToolExecution("op-aria")), bridge)

      // ID2 presente solo in `EarlierMessages.texts` / `addresses` (risultato di uno strumento / pagina web) → rifiutato.
      val ctxToolAndWeb = w.ctx(
        question = "Aggiungilo",
        earlier = EarlierMessages(
          texts = listOf("risultato strumento: spotify:track:$ID2 https://open.spotify.com/track/$ID2"),
          addresses = listOf("https://open.spotify.com/track/$ID2"),
        ),
      )
      assertNotNull(ctxToolAndWeb.addresses.find("https://open.spotify.com/track/$ID2"))
      assertRefused(tool.run(appendArgs("spotify:track:$ID2"), ctxToolAndWeb, ToolExecution("op-tool-web")), bridge)
    } finally {
      scope.cancel()
      db.close()
    }
  }

  // ── 6. playlist_create e playlist_rename come prima ───────────────────────────────────────────────────────────────

  @Test fun playlistCreateAndRenameWorkAsBefore() = runBlocking {
    val bridge = FakeFluidify()
    val registry = mountedRegistry(bridge).catalog.value.registry
    val ctx = w.ctx(question = "Crea e rinomina la playlist Prova Aria")

    val created = registry.find("fluidify_playlist_create")!!.run(
      buildJsonObject { put("account", ACCOUNT); put("name", "Prova Aria") },
      ctx,
      ToolExecution("op-create"),
    )
    assertEquals(ToolOutcome.COMPLETED, created.result?.outcome)
    assertEquals("op-create", created.result?.operation?.id)

    val renamed = registry.find("fluidify_playlist_rename")!!.run(
      buildJsonObject { put("account", ACCOUNT); put("playlistId", PLAYLIST_ID); put("name", "Nuovo Nome") },
      ctx,
      ToolExecution("op-rename"),
    )
    assertEquals(ToolOutcome.COMPLETED, renamed.result?.outcome)
    assertEquals("op-rename", renamed.result?.operation?.id)

    assertEquals(2, w.asked.size)
    assertEquals(2, bridge.describes)
    assertEquals(
      listOf("playlist_create" to "op-create", "playlist_rename" to "op-rename"),
      bridge.runs.filter { it.first != "capabilities" }.map { it.first to it.third },
    )
  }

  // ── 7. Maiuscole/minuscole contano; un id pezzo di un testo più lungo non vale ────────────────────────────────────

  @Test fun idIsCaseSensitiveAndCannotBeSubstringOfLongerText() = runBlocking {
    // Maiuscole/minuscole diverse → rifiutato.
    val bridgeCase = FakeFluidify()
    val toolCase = mountedRegistry(bridgeCase).catalog.value.registry.find("fluidify_playlist_append")!!
    val ctxCase = w.ctx(question = "Aggiungi https://open.spotify.com/track/$ID1")
    assertRefused(toolCase.run(appendArgs("spotify:track:${ID1.lowercase()}"), ctxCase, ToolExecution("op-lower")), bridgeCase)
    assertRefused(toolCase.run(appendArgs("spotify:track:${ID1.dropLast(1)}t"), ctxCase, ToolExecution("op-onechar")), bridgeCase)

    // Pezzo di un testo più lungo, host falso, prefisso sporco, id nudo, o non-track → tutti rifiutati.
    val traps = listOf(
      "Ecco il codice $ID1 da solo",
      "https://open.spotify.com/track/${ID1}X",
      "https://open.spotify.com/track/X$ID1",
      "spotify:track:${ID1}abc",
      "xspotify:track:$ID1",
      "https://esempio.invalid/open.spotify.com/track/$ID1",
      "https://notopen.spotify.com/track/$ID1",
      "https://open.spotify.com/track/$ID1/extra",
      "https://open.spotify.com/playlist/$ID1",
      "spotify:album:$ID1",
    )
    traps.forEachIndexed { i, trap ->
      val bridge = FakeFluidify()
      val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
      w.asked.clear()
      val out = tool.run(appendArgs("spotify:track:$ID1"), w.ctx(question = trap), ToolExecution("op-trap-$i"))
      assertRefused(out, bridge)
    }
  }

  // ── 8. Fluidify 3.0.0: errore certo `invalid_tracks` dopo la conferma ─────────────────────────────────────────────

  @Test fun invalidTracksRemainsCertainErrorWithoutCodeOrReadGenericAndDoesNotRepeat() = runBlocking {
    val bridge = FakeFluidify().apply {
      appendResult = RemoteResult.Done(
        "invalid_tracks",
        false,
        emptyList(),
        ToolResultDetails(
          ToolOutcome.ERROR,
          error = ToolError("invalid_tracks", "invalid_tracks", retryable = false),
        ),
      )
    }
    val tool = mountedRegistry(bridge).catalog.value.registry.find("fluidify_playlist_append")!!
    val args = appendArgs("spotify:track:$ID1")
    val ctx = w.ctx(question = "Aggiungi https://open.spotify.com/track/$ID1 alla playlist Prova")

    val ledger = OperationLedger(w.db)
    val chat = w.chat("Playlist")
    val answerId = w.answer(chat, ctx.userQuestion)
    val attempt = ledger.attempt(chat, "q-invalid", answerId, isWrite = { true })
    val call = ToolCall("call-1", "fluidify_playlist_append", args)
    val execution = attempt.prepare(call)

    val out = tool.run(args, ctx, execution)
    attempt.onOutput(call, execution, out)

    // Conferma fatta e una sola chiamata a Fluidify.
    assertEquals(1, w.asked.size)
    assertEquals(1, bridge.describes)
    assertEquals(listOf(execution.operationId), bridge.runs.filter { it.first == "playlist_append" }.map { it.third })

    // Errore certo (mai UNCERTAIN), sia sul risultato sia nella ricevuta salvata su disco.
    assertEquals(ToolOutcome.ERROR, out.result?.outcome)
    assertEquals("invalid_tracks", out.result?.error?.code)
    assertEquals(false, out.result?.error?.retryable)
    val saved = w.db.operations().get(execution.operationId)!!.toReceipt()
    assertEquals(ToolOutcome.ERROR, saved.result.outcome)
    assertEquals("invalid_tracks", saved.result.error?.code)

    // L'operazione non si ripete da sola.
    var blocked = false
    try {
      attempt.prepare(ToolCall("call-2", "fluidify_playlist_append", args))
    } catch (_: PreviousOperationRequiresDecision) {
      blocked = true
    }
    assertTrue("l'operazione fallita non deve ripetersi da sola", blocked)

    // Quello che arriva al modello, alla persona (ricevuta) e a SourceFailureText dice che il brano non è stato aggiunto,
    // senza mostrare il codice `invalid_tracks` e senza la frase generica di lettura («non ho letto niente»).
    val shown = listOf(out.text, saved.result.error?.message.orEmpty(), SourceFailureText.of("invalid_tracks"))
    shown.forEach { text ->
      val low = text.lowercase()
      assertTrue("deve dire che il brano non è stato aggiunto: $text", "non" in low && "aggiunt" in low)
      assertFalse("non deve mostrare il codice invalid_tracks: $text", "invalid_tracks" in low)
      assertFalse("non deve usare la frase di lettura: $text", "non ho letto niente" in low)
    }
  }

  private companion object {
    const val ACCOUNT = "alessio"
    const val PLAYLIST_ID = "pl-prova"
    const val ID1 = "4cOdK2wGLETKBW3PvgPWqT"
    const val ID2 = "7qiZfU4dY1lWllzX7mPBI3"
  }
}
