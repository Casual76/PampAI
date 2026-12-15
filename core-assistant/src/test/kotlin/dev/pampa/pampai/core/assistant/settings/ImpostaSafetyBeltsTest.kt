package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ProfileItem
import dev.pampa.pampai.core.assistant.durable.RetrievedProfile
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import dev.pampa.pampai.core.assistant.tools.aria.ImpostazioniPampaiTool
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
 * F12.pampai.20b · Le cinture di `imposta` (§ 7.1.3): al piu' tre cambi per messaggio anche in parallelo, la fonte dopo una
 * lettura (card persistente e dettaglio del foglio di conferma), i contesti vietati prima di tutto, lo schema stretto, la
 * formula a voce e l'«annulla» detto subito dopo, e la lettura delle impostazioni anche dal telefono bloccato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImpostaSafetyBeltsTest {

  private val w = SettingWorld()
  private val components = SettingComponents(w.pampai, w.ai, w.engine, w.ports)

  @After fun close() = w.close()

  /** Il valore che cambia davvero [component] (un on/off), cosi' ogni chiamata e' un cambio vero. */
  private suspend fun flip(component: String): String = if (components.read(component).toBooleanStrict()) "off" else "on"

  private suspend fun undoAll() {
    w.changes.all().filter { it.canUndo }.forEach { w.executor.undo(it.id) }
  }

  @Test fun fourthChangeInOneMessageRefused() = runBlocking {
    val chat = w.chat()
    val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat))
    val keys = listOf("suggerimenti" to "followUps", "comandi_rapidi" to "quickCommands", "riserva_automatica" to "failover",
      "ricerca_web_servizio" to "webSearch")
    val outs = keys.map { (key, component) -> w.impose(ctx, key, flip(component)) }
    outs.take(3).forEach { assertFalse(it.text, it.refused()) }
    assertTrue(outs[3].text, outs[3].refused())
    assertTrue(outs[3].text.contains("al più 3 cambi"))
    assertEquals(3, ctx.settingNotices.size)
    assertEquals(3, w.changes.all().size)
    undoAll()
  }

  @Test fun parallelCallsStopAtThree() = runBlocking {
    val chat = w.chat()
    val ctx = w.ctx(conversationId = chat, messageId = w.answer(chat))
    val keys = listOf("suggerimenti" to "followUps", "comandi_rapidi" to "quickCommands", "riserva_automatica" to "failover",
      "ricerca_web_servizio" to "webSearch", "notifiche_risposte" to "replyNotifications")
    val planned = keys.map { (key, component) -> key to flip(component) }
    val outs = withContext(Dispatchers.Default) {
      planned.map { (key, value) -> async { w.impose(ctx, key, value) } }.awaitAll()
    }
    assertEquals(3, outs.count { !it.refused() })
    assertEquals(3, w.changes.all().size)
    assertEquals(3, ctx.settingNotices.size)
    undoAll()
  }

  @Test fun tooManyAttemptsAreRefused() = runBlocking {
    val ctx = w.ctx()
    repeat(ImpostaTool.MAX_ATTEMPTS_PER_MESSAGE) { w.impose(ctx, "tema", "inventato") }
    val out = w.impose(ctx, "suggerimenti", flip("followUps"))
    assertTrue(out.text, out.refused())
    assertEquals(0, w.files.writes)
  }

  @Test fun externalReadMakesCardSticky() = runBlocking {
    val chat = w.chat()
    val messageId = w.answer(chat)
    val ctx = w.ctx(conversationId = chat, messageId = messageId, question = "Leggi questa pagina")
    ctx.trace(w.read("leggi_pagina"))
    val out = w.impose(ctx, "suggerimenti", flip("followUps"))
    assertFalse(out.text, out.refused())
    val record = w.changes.all().first()
    assertNotNull(record.sourceLabel)
    assertTrue(record.sticky)
    val card = w.conversations.message(messageId)!!.memoryNotices.single { it.isSettingChange }
    assertTrue(card.settingSticky)
    assertEquals(record.sourceLabel, card.settingSource)
    undoAll()
  }

  @Test fun othersMessagesShowSourceInTap() = runBlocking {
    SettingWorld(dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome.REJECTED).use { world ->
      val ctx = world.ctx(question = "Leggimi le notifiche", priorOthersSource = "WhatsApp")
      val out = world.impose(ctx, "cancella_ricordi")
      assertTrue(out.notConfirmed())
      assertTrue(world.asked.single().second!!.contains("Dopo aver letto"))
      assertEquals(0, world.ports.forgotAll)
    }
  }

  @Test fun sharedTextAndAppReadsAreSources() = runBlocking {
    for (ctx in listOf(
      w.ctx(untrusted = true),
      w.ctx().also { it.trace(w.read("notifiche_recenti")) },
      w.ctx().also { it.trace(w.read("app_query", app = "dev.pampa.mail")) },
    )) {
      val out = w.impose(ctx, "suggerimenti", flip("followUps"))
      assertFalse(out.text, out.refused())
      val record = w.changes.all().first()
      assertTrue("${record.sourceLabel}", record.sticky && record.sourceLabel != null)
      undoAll()
    }
  }

  @Test fun forbiddenContextsTouchNothing() = runBlocking {
    val before = components.read("followUps")
    val contexts: List<PampaiToolContext> = listOf(
      w.ctx(external = true),
      w.ctx(surface = Surface.ASSIST),
      w.ctx(locked = true),
      w.ctx(temporary = true),
      w.ctx(rewrite = true),
    )
    for (ctx in contexts) {
      for (key in listOf("suggerimenti", "cancella_cronologia", "chiavi")) {
        val out = w.impose(ctx, key, flip("followUps"))
        assertTrue("$key: ${out.text}", out.refused())
      }
    }
    val privateOut = withContext(privateTurn()) { w.impose(w.ctx(), "suggerimenti", flip("followUps")) }
    assertTrue(privateOut.text, privateOut.refused())
    assertEquals(before, components.read("followUps"))
    assertEquals(0, w.files.writes)
    assertEquals(0, w.ports.writes.get())
    assertTrue(w.asked.isEmpty())
    assertTrue(w.ports.opened.isEmpty())
  }

  @Test fun strictSchemaRefusesBadArgs() {
    val schema = ImpostaTool().parameters
    assertNull(ToolArgumentValidator.error(args("suggerimenti", "off"), schema))
    assertNull(ToolArgumentValidator.error(args(PampaiSettingCatalog.LAST, action = "annulla"), schema))
    assertNotNull("chiave ignota", ToolArgumentValidator.error(args("password_wifi", "x"), schema))
    assertNotNull("campo in piu'", ToolArgumentValidator.error(
      buildJsonObject { put("chiave", "suggerimenti"); put("valore", "off"); put("forza", true) }, schema))
    assertNotNull("tipo sbagliato", ToolArgumentValidator.error(
      buildJsonObject { put("chiave", "suggerimenti"); put("valore", buildJsonObject { put("x", 1) }) }, schema))
    assertNotNull("azione ignota", ToolArgumentValidator.error(args("suggerimenti", "off", action = "forza"), schema))
    assertNotNull("chiave mancante", ToolArgumentValidator.error(JsonObject(emptyMap()), schema))
  }

  @Test fun voiceFormulaAndSpokenUndo() = runBlocking {
    val chat = w.chat()
    val messageId = w.answer(chat)
    val before = components.read("followUps")
    val out = w.impose(w.ctx(conversationId = chat, messageId = messageId, mode = AskMode.VOICE), "suggerimenti", flip("followUps"))
    assertFalse(out.text, out.refused())
    assertTrue(out.text, out.text.contains("Fatto. Di' \"annulla\" per tornare indietro"))
    // Il turno a voce dopo: «annulla» si capisce in locale e annulla davvero, senza modello.
    assertTrue(SettingUndoPhrases.matches("Annulla!"))
    assertTrue(SettingUndoPhrases.matches("ok, rimetti com'era"))
    assertFalse(SettingUndoPhrases.matches("annulla la sveglia delle sette"))
    val undo = w.executor.voiceUndo(chat, messageId)
    assertEquals("Fatto, ho annullato il cambio.", undo?.reply)
    assertEquals(before, components.read("followUps"))
    assertNull("niente piu' da annullare: la domanda prosegue", w.executor.voiceUndo(chat, messageId))
  }

  @Test fun settingsReaderListsWholeCatalog() = runBlocking {
    val out = ImpostazioniPampaiTool().run(JsonObject(emptyMap()), w.ctx())
    PampaiSettingCatalog.entries.forEach { assertTrue("${it.key} manca", out.text.contains("[${it.key}]")) }
    assertTrue(out.text.contains("imposta"))
  }

  @Test fun lockedReaderHidesPersonalData() = runBlocking {
    w.personality.applyAriaChange(
      dev.pampa.pampai.core.assistant.personality.PersonalitySection.CON_TE, "", "Chiamami Capitano.", "prova", null, w.now, w.rome,
    )
    val before = components.read("followUps")
    val out = ImpostazioniPampaiTool().run(JsonObject(emptyMap()), w.ctx(locked = true))
    assertTrue(out.text.contains(ImpostazioniPampaiTool.LOCKED_NOTE))
    assertTrue(out.text.contains("[suggerimenti]"))
    assertFalse("la personalita' non si legge da bloccato", out.text.contains("Capitano"))
    assertFalse("i consensi delle app non si leggono da bloccato", out.text.contains("Posta di prova"))
    assertFalse(out.text.contains("permesso microfono"))
    assertEquals(before, components.read("followUps"))
    assertEquals(0, w.files.writes)
  }

  private fun privateTurn() = TurnPrivacy(
    question = "Che voti ho?",
    epoch = 1L,
    selected = emptyList(),
    profile = listOf(RetrievedProfile(mockk<ProfileItem>(relaxed = true), emptyList(), emptyList())),
    promptBlock = "",
    foundation = mockk<DurableFoundation>(relaxed = true),
    sources = mockk<ResearchSources>(relaxed = true),
    clock = object : ResearchClock {
      override fun wall() = w.now
      override fun tick() = w.now
    },
    currentReads = { emptyList() },
  ).also { assertTrue(it.privateTurn) }
}
