package dev.pampa.pampai.core.assistant.settings

import androidx.room.Room
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.InterruptedTurn
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.HistoryHarness
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.EarlierMessages
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DC-20, precisata il 21 e il 22/12 · «Azioni» e «Azioni fidate» si cambiano dalla chat senza tocco; se Aria ha letto testo di
 * altri, in questo messaggio o in uno precedente ancora in vista, allentarle chiede un tocco sullo schermo. Restringerle non
 * chiede mai niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionsAfterReadingTest {

  private val yes = SettingWorld()
  private val no = SettingWorld(ConfirmationOutcome.REJECTED)
  private lateinit var trustedBefore: Set<String>

  @Before fun start() = runBlocking { trustedBefore = yes.pampai.current().trustedActions }

  @After fun close() {
    runBlocking { yes.pampai.setTrustedActions(trustedBefore) }
    yes.close()
    no.close()
  }

  private suspend fun trust(vararg tools: String) = yes.pampai.setTrustedActions(tools.toSet())
  private suspend fun trusted() = yes.pampai.current().trustedActions

  /** I modi in cui il testo di altri e' in vista: letto adesso, o in un messaggio di prima. */
  private fun SettingWorld.readings(chat: Long = 1L): Map<String, PampaiToolContext> = mapOf(
    "pagina" to ctx(chat).also { it.trace(read("leggi_pagina")) },
    "notifiche" to ctx(chat).also { it.trace(read("notifiche_recenti")) },
    "app collegata" to ctx(chat).also { it.trace(read("app_query", app = "com.example.posta")) },
    "testo condiviso" to ctx(chat, untrusted = true),
    "allegato" to ctx(chat, attached = true),
    "scambio di prima" to ctx(chat, priorOthersSource = "una mail"),
    "allegato di prima" to ctx(chat, attached = true, earlier = EarlierMessages(attached = true)),
    "pagina di prima" to ctx(chat, earlier = EarlierMessages(readSource = "una pagina web")),
    "testo condiviso di prima" to ctx(chat, earlier = EarlierMessages(shared = true)),
  )

  @Test fun looseningAfterReadingNeedsTap() = runBlocking {
    no.ai.setActionsEnabled(false)
    trust("evento_crea")
    no.readings().forEach { (name, ctx) ->
      no.asked.clear()
      assertTrue(name, no.impose(ctx, "azioni", "on").notConfirmed())
      assertTrue(name, no.impose(ctx, "azioni_fidate", "promemoria_crea", action = "aggiungi").notConfirmed())
      assertEquals("$name: due domande", 2, no.asked.size)
      // Se la fonte e' di un messaggio precedente la conferma lo dice: chi legge non trova niente di letto in questo.
      val source = when (name) {
        "scambio di prima" -> "Prima avevo letto una mail."
        "allegato di prima" -> "Prima avevo letto un allegato."
        "pagina di prima" -> "Prima avevo letto una pagina web."
        "testo condiviso di prima" -> "Prima avevo letto un testo condiviso."
        else -> "Dopo aver letto"
      }
      assertTrue("$name: ${no.asked}", no.asked.all { it.second!!.contains(source) })
    }
    // Letta anche adesso: conta adesso.
    no.asked.clear()
    val both = no.ctx(priorOthersSource = "una mail").also { it.trace(no.read("notifiche_recenti")) }
    assertTrue(no.impose(both, "azioni", "on").notConfirmed())
    assertTrue(no.asked.single().second!!.contains("Dopo aver letto le notifiche."))
    no.asked.clear()
    val attached = no.ctx(attached = true, earlier = EarlierMessages(readSource = "una pagina web"))
    assertTrue(no.impose(attached, "azioni", "on").notConfirmed())
    assertTrue(no.asked.single().second!!.contains("Dopo aver letto un allegato."))
    val replace = no.ctx().also { it.trace(no.read("leggi_pagina")) }
    assertTrue(no.impose(replace, "azioni_fidate", "messaggio_prepara", action = "imposta").notConfirmed())
    assertFalse(no.ai.current().actionsEnabled)
    assertEquals(setOf("evento_crea"), trusted())
    assertEquals("nessun cambio scritto", 0, no.changes.all().size)
  }

  @Test fun tapLetsItThrough() = runBlocking {
    yes.ai.setActionsEnabled(false)
    trust()
    val ctx = yes.ctx().also { it.trace(yes.read("leggi_pagina")) }
    assertFalse(yes.impose(ctx, "azioni", "on").refused())
    assertFalse(yes.impose(ctx, "azioni_fidate", "evento_crea", action = "aggiungi").refused())
    assertTrue(yes.ai.current().actionsEnabled)
    assertEquals(setOf("evento_crea"), trusted())
    assertEquals(2, yes.asked.size)
  }

  @Test fun withoutReadingNothingIsAsked() = runBlocking {
    no.ai.setActionsEnabled(false)
    trust()
    assertFalse(no.impose(no.ctx(), "azioni", "on").refused())
    assertFalse(no.impose(no.ctx(), "azioni_fidate", "evento_crea", action = "aggiungi").refused())
    assertTrue(no.ai.current().actionsEnabled)
    assertEquals(setOf("evento_crea"), trusted())
    // I dati della persona (le sue impostazioni, i suoi ricordi) non sono testo di altri.
    no.ai.setActionsEnabled(false)
    assertFalse(no.impose(no.ctx(earlier = EarlierMessages(readSource = "i tuoi dati")), "azioni", "on").refused())
    assertTrue(no.ai.current().actionsEnabled)
    no.ai.setActionsEnabled(false)
    val looked = no.ctx().also { it.trace(no.read("impostazioni_pampai")); it.trace(no.read("imposta")) }
    assertFalse(no.impose(looked, "azioni", "on").refused())
    assertTrue(no.ai.current().actionsEnabled)
    assertTrue(no.asked.isEmpty())
  }

  /** La pagina letta in un messaggio precedente: il tocco c'e', e la conferma dice che era di prima. */
  @Test fun reviewEarlierPage() = runBlocking {
    no.ai.setActionsEnabled(false)
    val ctx = no.ctx(earlier = EarlierMessages(readSource = "una pagina web"))
    val result = no.impose(ctx, "azioni", "on")
    assertTrue("asked=${no.asked.size} enabled=${no.ai.current().actionsEnabled}", result.notConfirmed())
    assertTrue(no.asked.single().second!!.contains("Prima avevo letto una pagina web"))
    // Gli altri cambi restano come sempre: subito, senza foglio.
    no.asked.clear()
    assertFalse(no.impose(ctx, "tema", "scuro").refused())
    assertTrue(no.asked.isEmpty())
  }

  /** Dal motore vero: che cosa era stato letto prima, anche in una risposta interrotta o in un testo condiviso, arriva allo strumento. */
  @Test fun theEngineRemembersEarlierTextOfOthers() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    yes.app.deleteDatabase("letture-prima.db")
    val db = Room.databaseBuilder(yes.app, PampaiDatabase::class.java, "letture-prima.db").build()
    try {
      val h = HistoryHarness(yes.app, db, scope)
      suspend fun seenBy(chat: Long): EarlierMessages {
        assertNotNull(h.ask(chat, "Riaccendi le azioni").answer)
        return h.askInputs.last().toolContext.earlier
      }
      val plain = h.newChat()
      assertNotNull(h.ask(plain, "Che cos'e' il triathlon?").answer)
      seenBy(plain).let { assertTrue(it.readSource == null && !it.shared) }
      // Una pagina in una risposta interrotta, e dopo le impostazioni della persona: la pagina conta ancora.
      val page = h.newChat()
      val stopped = h.conversations.startTurn(page, Anchor.Continue, "Leggi la pagina inventata", AskMode.TEXT, emptyList(), 2_000)
      h.conversations.cancel(stopped.assistantId, "La pagina inventata comincia cosi'")
      h.conversations.addFailedRun(page, stopped.assistantId, 1, 2, "cancelled", null, interrupted = InterruptedTurn(null, "una pagina web"))
      val own = h.conversations.startTurn(page, Anchor.Continue, "Che impostazioni ho?", AskMode.TEXT, emptyList(), 3_000)
      h.conversations.complete(own.assistantId, "Ecco le impostazioni", emptyList())
      h.conversations.addFailedRun(page, own.assistantId, 3, 4, "ok", null, listOf(yes.read("impostazioni_pampai")))
      assertEquals("una pagina web", seenBy(page).readSource)
      val shared = h.newChat()
      assertNotNull(h.ask(shared, "TESTO-CONDIVISO inventato") { it.copy(source = "share") }.answer)
      assertTrue(seenBy(shared).shared)
    } finally {
      scope.cancel()
      db.close()
    }
  }

  @Test fun stricterNeverAsks() = runBlocking {
    no.readings().forEach { (name, ctx) ->
      no.ai.setActionsEnabled(true)
      trust("evento_crea", "promemoria_crea")
      assertFalse(name, no.impose(ctx, "azioni", "off").refused())
      assertFalse(name, no.impose(ctx, "azioni_fidate", "evento_crea", action = "togli").refused())
      assertEquals(name, setOf("promemoria_crea"), trusted())
      assertFalse(name, no.impose(ctx, "azioni_fidate", action = "ripristina").refused())
      assertFalse(name, no.ai.current().actionsEnabled)
      assertEquals(name, emptySet<String>(), trusted())
    }
    trust("evento_crea", "promemoria_crea")
    val narrower = no.ctx().also { it.trace(no.read("leggi_pagina")) }
    assertFalse(no.impose(narrower, "azioni_fidate", "evento_crea", action = "imposta").refused())
    assertTrue("restringere non chiede", no.asked.isEmpty())
  }

  /** «Annulla» dopo una lettura non riapre da solo quello che era stato chiuso. */
  @Test fun undoThatLoosensNeedsTap() = runBlocking {
    val chat = no.chat()
    no.ai.setActionsEnabled(true)
    trust("evento_crea")
    val ctx = no.ctx(conversationId = chat, messageId = no.answer(chat)).also { it.trace(no.read("leggi_pagina")) }
    assertFalse(no.impose(ctx, "azioni", "off").refused())
    assertFalse(no.impose(ctx, "azioni_fidate", "evento_crea", action = "togli").refused())
    assertTrue(no.impose(ctx, "azioni_fidate", action = "annulla").notConfirmed())
    assertTrue(no.impose(ctx, "azioni", action = "annulla").notConfirmed())
    assertFalse(no.ai.current().actionsEnabled)
    assertEquals(emptySet<String>(), trusted())

    val later = no.ctx(conversationId = chat, messageId = no.answer(chat))
    no.asked.clear()
    assertFalse("in un messaggio senza letture come sempre", no.impose(later, "azioni", action = "annulla").refused())
    assertTrue(no.ai.current().actionsEnabled)
    assertTrue(no.asked.isEmpty())

    // Se la pagina era di un messaggio di prima ancora in vista, l'annulla che riapre chiede lo stesso.
    no.ai.setActionsEnabled(true)
    val start = no.ctx(conversationId = chat, messageId = no.answer(chat))
    assertFalse(no.impose(start, "azioni", "off").refused())
    val after = no.ctx(conversationId = chat, messageId = no.answer(chat), earlier = EarlierMessages(readSource = "una pagina web"))
    assertTrue(no.impose(after, "azioni", action = "annulla").notConfirmed())
    assertTrue(no.asked.single().second!!.contains("Prima avevo letto una pagina web."))
    assertFalse(no.ai.current().actionsEnabled)
    no.asked.clear()

    // Annullare un cambio che aveva allentato restringe: niente tocco.
    assertFalse(no.impose(later, "azioni_fidate", "promemoria_crea", action = "aggiungi").refused())
    val stricter = no.ctx(conversationId = chat, messageId = no.answer(chat)).also { it.trace(no.read("leggi_pagina")) }
    assertFalse(no.impose(stricter, "azioni_fidate", action = "annulla").refused())
    assertTrue(no.asked.isEmpty())
  }

  @Test fun trustedActionsDoNotReplaceTheTap() = runBlocking {
    yes.ai.setActionsEnabled(false)
    trust("imposta", "azioni", "evento_crea")
    val gate = PampaiConfirmationGate(AiConfirmationGate(), yes.pampai)
    val turn = gate.forTurn()
    val ctx = yes.ctx(gate = gate).also { it.trace(yes.read("leggi_pagina")) }
    val out = async { withContext(turn) { yes.impose(ctx, "azioni", "on") } }
    val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
    assertTrue("solo con un tocco", turn.touchOnly(pending))
    assertFalse(yes.ai.current().actionsEnabled)
    turn.gate.resolve(pending.id, false)
    assertTrue(out.await().notConfirmed())
    assertFalse(yes.ai.current().actionsEnabled)
  }
}
