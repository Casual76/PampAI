package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.aria.ImpostaTool
import dev.pampa.pampai.core.assistant.voice.GeminiTts
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20b · Il catalogo unico e `imposta` sulla Classe A (§ 7.1.1): ogni impostazione «subito con Annulla» cambia con
 * `imposta` e torna **esattamente** com'era con «Annulla» (dalla card in chat o con `azione = annulla`). Le preferenze di
 * PampAI e dell'engine sono quelle del processo: il «prima» si legge sempre da li', mai dato per scontato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingCatalogAndImpostaTest {

  private val w = SettingWorld()
  private val components = SettingComponents(w.pampai, w.ai, w.engine, w.ports)

  @After fun close() = w.close()

  /**
   * Cambia [key] col primo dei [values] che lo cambia davvero, controlla card e cronologia, poi annulla (dalla card se
   * [fromCard], se no con `imposta` `azione = annulla`) e controlla che [component] sia tornato al valore di prima.
   */
  private suspend fun roundTrip(key: String, component: String, vararg values: String, scope: String? = null, fromCard: Boolean = true) {
    val chat = w.chat("Prova $key")
    val before = components.read(component(component, chat))
    var record: SettingChangeRecord? = null
    var messageId = 0L
    for (value in values) {
      messageId = w.answer(chat)
      val out = w.impose(w.ctx(conversationId = chat, messageId = messageId), key, value, scope = scope)
      assertFalse("$key=$value: ${out.text}", out.refused())
      if (out.text.contains("già così")) continue
      record = w.changes.all().first()
      break
    }
    val changed = checkNotNull(record) { "$key: nessun valore fra ${values.toList()} lo cambia" }
    assertEquals(key, changed.key)
    assertTrue(changed.canUndo)
    assertNotEquals("$key: il valore non e' cambiato", before, components.read(component(component, chat)))
    // La card e' sul messaggio della risposta, in Room (v15, la colonna di sempre).
    val card = w.conversations.message(messageId)!!.memoryNotices.single { it.isSettingChange }
    assertEquals(PersistedMemoryNotice.KIND_SETTING_CHANGED, card.kind)
    assertEquals(changed.id, card.settingChangeId)
    if (fromCard) {
      assertTrue(w.executor.undoFromCard(messageId, card.id) is SettingUndoResult.Undone)
    } else {
      val undo = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), PampaiSettingCatalog.LAST, action = "annulla")
      assertFalse(undo.text, undo.refused())
    }
    assertEquals("$key: Annulla non torna al valore esatto di prima", before, components.read(component(component, chat)))
    assertTrue(w.changes.get(changed.id)!!.undone)
    assertTrue(w.conversations.message(messageId)!!.memoryNotices.single { it.isSettingChange }.undone)
  }

  private fun component(id: String, chat: Long) = if (id == SettingComponents.CHAT) SettingComponents.CHAT + chat else id

  @Test fun booleansChangeAndUndoExactly() = runBlocking {
    for ((key, component) in SettingChangePlanner.BOOLEANS) {
      if (key == "azioni") continue
      val now = components.read(component).toBooleanStrict()
      roundTrip(key, component, if (now) "off" else "on", fromCard = key.length % 2 == 0)
    }
  }

  @Test fun choicesChangeAndUndoExactly() = runBlocking {
    roundTrip("aptica", "haptics", "forte", "leggera", "off")
    roundTrip("vibrazione_mentre_scrive", "typingHaptics", "off", "on", "auto")
    roundTrip("motore_voce", "ttsEngine", "gemini", "sistema", "groq", fromCard = false)
    roundTrip("voce_lettura", "ttsVoice", GeminiTts.VOICES[0], GeminiTts.VOICES[1], "predefinita")
    roundTrip("riconoscimento_vocale", "sttMode", "whisper", "sistema", "doppio")
    roundTrip("ragionamento", "thinking", "alto", "basso", "auto", fromCard = false)
    roundTrip("oggi", "todaySections", "meteo,calendario", "scuola", "tutto")
    roundTrip("tema", "theme", "nero", "chiaro", "scuro")
    roundTrip("politica_dati_openrouter", "orDataPolicy", "nega", "account")
  }

  @Test fun servicesAndModelsChangeAndUndo() = runBlocking {
    w.ai.setChatModel(ProviderId.GROQ, "llama-veloce")
    w.ai.setChatModel(ProviderId.OPENROUTER, "meta/llama-free:free")
    components.write("freeOnly", "false")
    roundTrip("servizio", SettingComponents.CHAT, "groq")
    roundTrip("servizio", "chatOrder", "openrouter", "gemini", scope = "predefinito", fromCard = false)
    // Il modello gratuito di serie, per nome e per id (senza tocco: e' gratis).
    w.ai.setChatModel(ProviderId.GROQ, null)
    roundTrip("modello", SettingComponents.CHAT_MODEL + "GROQ", "Llama Veloce", scope = "predefinito")
    roundTrip("modello", SettingComponents.CHAT_MODEL + "GROQ", "llama-veloce", scope = "predefinito")
    roundTrip("modello", SettingComponents.CHAT, "Llama Gratis")
    assertTrue("i modelli gratuiti non chiedono il tocco", w.asked.isEmpty())
    roundTrip("ordine_servizi", "chatOrder", "gemini,groq,openrouter", "openrouter,gemini")
  }

  @Test fun alreadyPaidModelNeedsNoTap() = runBlocking {
    components.write("freeOnly", "false")
    w.ports.chosen += "OPENROUTER|anthropic/costoso-1"
    roundTrip("modello", SettingComponents.CHAT_MODEL + "OPENROUTER", "Costoso Uno", scope = "predefinito")
    assertTrue("un modello a pagamento gia' scelto non chiede il tocco", w.asked.isEmpty())
  }

  @Test fun trustedAndMemoryChangeAndUndo() = runBlocking {
    val trusted = w.pampai.current().trustedActions
    roundTrip("azioni_fidate", "trusted", if ("evento_crea" in trusted) "promemoria_crea" else "evento_crea")
    roundTrip("ricorda_da_solo", "memoryAutoSave", if (w.ports.autoSave == true) "off" else "on")
  }

  @Test fun personalityChangeAndUndo() = runBlocking {
    val chat = w.chat()
    val before = w.personality.currentSoulForPrompt()
    val messageId = w.answer(chat)
    val out = w.impose(w.ctx(conversationId = chat, messageId = messageId), "come_risponde", "Rispondimi sempre in breve.")
    assertFalse(out.text, out.refused())
    assertTrue(w.personality.currentSoulForPrompt().contains("Rispondimi sempre in breve."))
    val card = w.conversations.message(messageId)!!.memoryNotices.single { it.isSettingChange }
    assertTrue(w.executor.undoFromCard(messageId, card.id) is SettingUndoResult.Undone)
    assertEquals(before, w.personality.currentSoulForPrompt())
  }

  @Test fun actionsTurnBackOnWhenDisabled() = runBlocking {
    w.ai.setActionsEnabled(false)
    val chat = w.chat()
    val out = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat), actionsEnabled = false), "azioni", "on")
    assertFalse(out.text, out.refused())
    assertTrue(w.ai.current().actionsEnabled)
    assertTrue("riaccendere le azioni e' Classe A: niente tocco", w.asked.isEmpty())
    val undo = w.impose(w.ctx(conversationId = chat, actionsEnabled = true), "azioni", action = "annulla")
    assertFalse(undo.text, undo.refused())
    assertFalse(w.ai.current().actionsEnabled)
  }

  @Test fun trustedRefusesNeverTrustedTools() = runBlocking {
    val before = w.pampai.current().trustedActions
    for (tool in listOf("chiama", "dimentica", "ricorda", "imposta", "evento_elimina", "strumento_inventato")) {
      val out = w.impose(w.ctx(), "azioni_fidate", tool, action = "aggiungi")
      assertTrue("$tool: ${out.text}", out.refused())
    }
    assertEquals(before, w.pampai.current().trustedActions)
    assertEquals(0, w.files.writes)
  }

  @Test fun imposeIsNeverTrusted() {
    assertTrue(ImpostaTool.NAME in PampaiConfirmationGate.NEVER_TRUSTED)
    assertFalse(PampaiConfirmationGate.canTrust(ImpostaTool.NAME))
  }

  @Test fun catalogIsTheSingleSource() {
    val keys = PampaiSettingCatalog.entries.map { it.key }
    assertEquals("chiavi uniche", keys.size, keys.toSet().size)
    PampaiSettingCatalog.entries.forEach { e ->
      assertTrue("${e.key}: sezione ${e.section}", e.section in PampaiSettingCatalog.SECTIONS)
      assertTrue("${e.key}: senza parole", e.aliases.isNotEmpty())
    }
    val tool = RegistryHolder().catalog.value.registry.find(ImpostaTool.NAME)
    assertNotNull("imposta e' nel catalogo degli strumenti", tool)
    val schemaKeys = tool!!.spec.parameters.toString()
    keys.forEach { assertTrue("$it nello schema di imposta", schemaKeys.contains("\"$it\"")) }
  }

  @Test fun plannerTrustedTodaySpendCapEdgeCases() = runBlocking {
    val chat = w.chat()
    val beforeTrusted = w.pampai.current().trustedActions
    val beforeToday = w.pampai.current().todaySections
    val beforeCap = w.pampai.current().spendCapDailyRequests
    try {
      // C-4.1: azioni_fidate sostituzione con azione=imposta, togli, nessuna e ripristina.
      w.pampai.setTrustedActions(setOf("evento_crea", "promemoria_crea"))
      val replace = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "azioni_fidate", "messaggio_prepara")
      assertFalse(replace.text, replace.refused())
      assertTrue(replace.text, replace.text.contains("Ho impostato «messaggio_prepara»"))
      assertEquals(setOf("messaggio_prepara"), w.pampai.current().trustedActions)
      val add = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "azioni_fidate", "evento_crea", action = "aggiungi")
      assertFalse(add.text, add.refused())
      val rem = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "azioni_fidate", "evento_crea", action = "togli")
      assertFalse(rem.text, rem.refused())
      assertTrue(rem.text, rem.text.contains("Ho tolto «evento_crea»"))
      val reset = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "azioni_fidate", action = "ripristina")
      assertFalse(reset.text, reset.refused())
      assertTrue(w.pampai.current().trustedActions.isEmpty())

      // C-4.2: oggi con azione=togli e valore=tutto svuota invece di attivare tutte le sezioni.
      w.pampai.setTodaySections(DEFAULT_TODAY_SECTIONS)
      val clearToday = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "oggi", "tutto", action = "togli")
      assertFalse(clearToday.text, clearToday.refused())
      assertTrue(w.pampai.current().todaySections.isEmpty())

      // C-4.3: tetto_spesa rifiuta negativi, decimali e piu' numeri.
      for (bad in listOf("-50", "10,5", "10.5", "da 20 a 30", "0")) {
        val out = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "tetto_spesa", bad)
        assertTrue("$bad deve essere rifiutato: ${out.text}", out.refused())
      }
      assertEquals(beforeCap, w.pampai.current().spendCapDailyRequests)
    } finally {
      w.pampai.setTrustedActions(beforeTrusted)
      w.pampai.setTodaySections(beforeToday)
      w.pampai.setSpendCapDailyRequests(beforeCap)
    }
  }

  @Test fun defaultNoOpThinkingAndChatModel() = runBlocking {
    // N-3: chiedere il valore gia' effettivo di default non crea una falsa modifica.
    val prevAuto = w.pampai.current().thinkingAuto
    val prevChoice = w.pampai.current().thinkingChoice
    try {
      w.pampai.restoreThinking(auto = true, choice = null)
      val think = w.impose(w.ctx(conversationId = w.chat()), "ragionamento", "auto")
      assertTrue(think.text, think.text.contains("già così"))
      w.ports.catalogues[ProviderId.GROQ] = dev.antigravity.fluidengine.ai.provider.ModelCatalogue(
        chat = listOf(dev.antigravity.fluidengine.ai.provider.ModelInfo("qwen/qwen3.8-27b", "Qwen", dev.antigravity.fluidengine.ai.provider.ModelKind.CHAT, free = true)),
        stt = emptyList(),
      )
      w.ai.setChatModel(ProviderId.GROQ, null)
      val model = w.impose(w.ctx(conversationId = w.chat()), "modello", "qwen/qwen3.8-27b", scope = "predefinito")
      assertTrue(model.text, model.text.contains("già così"))
      assertEquals(0, w.files.writes)
    } finally {
      w.pampai.restoreThinking(prevAuto, prevChoice)
    }
  }

  @Test fun openRouterPaidServiceRefusedWhenFreeOnly() = runBlocking {
    components.write("freeOnly", "true")
    w.ai.setChatModel(ProviderId.OPENROUTER, "anthropic/costoso-1")
    val out = w.impose(w.ctx(conversationId = w.chat()), "servizio", "openrouter")
    assertTrue(out.text, out.refused())
    assertTrue(out.text, out.text.contains("Solo modelli gratuiti"))
    assertEquals(0, w.files.writes)
  }
}
