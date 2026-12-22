package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.RunModel
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import java.util.Locale
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F12.pampai.6b1 (P-05, § 4, § 9.3.1–2) · I passi del ragionamento: vivi dallo stato, salvati dal run, sempre in italiano. */
class ChatStepsTest {

  private val app = AiStatusToolApp("dev.pampa.prova.registro", "Registro di prova")
  private fun resolve(name: String) = if (name == "voti_leggi") app else null

  private fun working(tool: String? = null, step: Int = 1) =
    if (tool == null) AssistantState.Working("Domanda", step, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    else AssistantState.Working("Domanda", step, 6, "voti", 0, ProviderId.GROQ, ModelTier.CHAT).let {
      // `toolName` ha un costruttore interno: lo stato con lo strumento lo fa l'orchestratore. Qui si passa dal riflesso.
      build(step, "voti", tool, emptyList())
    }

  /** Il costruttore intero si riconosce dall'ultimo campo: quello sintetico dei valori di serie ha altrettanti parametri. */
  private fun build(step: Int, key: String, tool: String?, reasoning: List<AiStatusStep>): AssistantState.Working {
    val whole = AssistantState.Working::class.java.declaredConstructors
      .single { c -> c.parameterTypes.lastOrNull() == List::class.java }
    whole.isAccessible = true
    return whole.newInstance("Domanda", step, 6, key, 0, ProviderId.GROQ, ModelTier.CHAT, tool, reasoning) as AssistantState.Working
  }

  @Test
  fun modelThoughtsStayOutOfTheRow() {
    val thought = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(0, "it"),
      icon = AiStatusPhrases.IconThinking, title = "sentinella-titolo", text = "sentinella-pensiero")
    val state = build(1, "thinking", null, listOf(thought))
    assertEquals("lo stato porta davvero un pensiero", thought, state.currentThought)
    val step = ChatSteps.stepOf(state, ::resolve)!!
    assertNull(step.title)
    assertNull(step.text)
    assertFalse(step.toString().contains("sentinella"))
  }

  @Test
  fun toolStepCarriesItsConnectedApp() {
    val step = ChatSteps.stepOf(working("voti_leggi"), ::resolve)!!
    assertEquals(app.packageName, step.app)
  }

  @Test
  fun thinkingIsItalianOnEnglishPhone() {
    val before = Locale.getDefault()
    Locale.setDefault(Locale.ENGLISH)
    try {
      val line = ChatSteps.stepOf(working(), ::resolve)!!.line
      val italian = (0 until 64).map { AiStatusPhrases.thinking(it, "it") }
      assertTrue("«$line» e' una frase di pensiero italiana", line in italian)
    } finally {
      Locale.setDefault(before)
    }
  }

  @Test
  fun waitAndSwitchNameTheService() {
    val wait = ChatSteps.stepOf(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20), ::resolve)!!
    assertEquals("Groq al limite: 20 s", wait.line)
    val switch = ChatSteps.stepOf(AssistantState.SwitchingProvider("Domanda", ProviderId.GROQ, ProviderId.GEMINI,
      dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED), ::resolve)!!
    assertEquals("Groq era al limite: passo a Gemini…", switch.line)
  }

  @Test
  fun repeatedStatesUpdateTheLastStep() {
    val steps = LiveSteps(::resolve)
    steps.onState(AssistantState.Idle)
    steps.onState(working())
    steps.onState(working("voti_leggi", step = 2))
    for (left in 20 downTo 18) steps.onState(AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left))
    repeat(5) { steps.onState(AssistantState.Answering("Domanda", "pezzo $it", ProviderId.GROQ)) }
    assertEquals(4, steps.steps.size)
    assertEquals("Groq al limite: 18 s", steps.steps[2].line)
    // Una domanda nuova riparte da zero.
    steps.onState(AssistantState.Idle)
    steps.onState(working())
    assertEquals(1, steps.steps.size)
  }

  /** Un tentativo rifiutato prima di fare qualunque cosa non è «Ho avviato un timer»: restano i passi di ciò che è successo. */
  @Test
  fun aRefusedAttemptIsNotAStep() {
    val refused = PampaiToolTrace("timer_crea", "{}", 1, false, 10, "", started = false)
    val sent = PampaiToolTrace("timer_crea", "{}", 1, true, 10, "")
    assertTrue(ChatSteps.fromRun(run(tools = listOf(refused))) { null }.isEmpty())
    assertEquals(listOf("Ho avviato un timer"), ChatSteps.fromRun(run(tools = listOf(refused, sent))) { null }.map { it.line })
  }

  @Test
  fun savedRunRebuildsTheSameSteps() {
    val run = run(tools = listOf(PampaiToolTrace("voti_leggi", "{}", 100, true, 10, "", app = "Registro di prova")))
    val steps = ChatSteps.fromRun(run) { label -> if (label == app.name) app.packageName else null }
    assertEquals(1, steps.size)
    assertEquals(app.packageName, steps.single().app)
    val active = AiStatusPhrases.tool(name = "voti_leggi", language = "it", hasApp = true, appName = "Registro di prova").line
    assertEquals(AiStatusPhrases.finished(active, language = "it"), steps.single().line)
    assertTrue(ChatSteps.fromRun(run.copy(outcome = LOCAL_OUTCOME)) { null }.isEmpty())
    // Correzioni dopo il collaudo (riga 6): senza strumenti non c'e' niente da raccontare.
    assertTrue("una risposta senza strumenti non ha passi", ChatSteps.fromRun(run.copy(tools = emptyList())) { null }.isEmpty())
    assertNull(ChatSteps.stepOf(AssistantState.Idle) { null })
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 6) · «Ci ho lavorato…» solo quando c'e' da raccontare: una risposta
   * salvata senza strumenti (anche quella del riprovo da solo, dopo 75 s d'attesa) non ha il blocco; con uno strumento si'.
   */
  @Test
  fun noWorkedBlockWithoutTools() {
    val plain = run(tools = emptyList())
    assertTrue(runHasSteps(plain))
    assertTrue("risposta del solo modello: niente blocco", ChatSteps.fromRun(plain) { null }.isEmpty())
    val afterAutoRetry = plain.copy(startedAtMillis = 0L, finishedAtMillis = 75_400L, waitedSeconds = 75)
    assertTrue("dopo il riprovo da solo: niente blocco", ChatSteps.fromRun(afterAutoRetry) { null }.isEmpty())
    val withTool = run(tools = listOf(PampaiToolTrace("meteo_previsioni", "{}", 300, true, 40, "")))
    assertEquals("con uno strumento il blocco c'e'", 1, ChatSteps.fromRun(withTool) { null }.size)
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 (decisione dell'orchestratore, § 4.2) · Il posto resta vuoto solo senza
   * strumenti **ne' ragionamento**: col modello che ragiona (`tierReached` DEEP, o `deepModel`) un passo di pensiero; la
   * ricerca approfondita (esito «research», senza strumenti ne' modelli) ha il suo blocco. Lo stato vivo dice lo stesso.
   */
  @Test
  fun reasoningAndResearchKeepTheBlock() {
    val deep = run(tools = emptyList()).copy(tierReached = ModelTier.DEEP, deepModel = "modello-che-ragiona")
    val thought = ChatSteps.fromRun(deep) { null }.single()
    assertEquals(AiStatusPhrases.IconThinking, thought.icon)
    assertFalse("nella forma fatta", thought.line.endsWith("…"))
    assertEquals("anche solo col modello profondo salvato", 1, ChatSteps.fromRun(run(tools = emptyList()).copy(deepModel = "modello-che-ragiona")) { null }.size)
    val research = run(tools = emptyList()).copy(outcome = ChatSteps.RESEARCH_OUTCOME, chatModel = null, tierReached = null, models = emptyList())
    assertFalse("la ricerca non ha modelli ne' strumenti salvati", runHasSteps(research))
    assertEquals("ma ha il suo blocco", 1, ChatSteps.fromRun(research) { null }.size)
    val both = deep.copy(tools = listOf(PampaiToolTrace("meteo_previsioni", "{}", 300, true, 40, "")))
    assertEquals("ragionamento e strumento", 2, ChatSteps.fromRun(both) { null }.size)
    // Lo stato vivo: la stessa regola prima che il run arrivi.
    assertTrue(ChatSteps.storyOf(AssistantState.Answering("Domanda", "x", ProviderId.GROQ, ModelTier.DEEP)))
    assertFalse(ChatSteps.storyOf(AssistantState.Answering("Domanda", "x", ProviderId.GROQ)))
    assertTrue(ChatSteps.storyOf(AssistantState.Done("Domanda", "x", emptyList(), ProviderId.GROQ, dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT, null, listOf("fonti_leggi"), 1L)))
  }

  /**
   * R38 (P-68) · Un passo di una risposta finita usa la forma al passato di `AiStatusPhrases.finished` in italiano:
   * «Ho frullato le idee», «Ho letto il meteo», «Ho controllato i voti», senza puntini finali e col glifo.
   */
  @Test
  fun finishedStepsReadAsDone() {
    val deep = run(tools = emptyList()).copy(tierReached = ModelTier.DEEP, deepModel = "modello-che-ragiona")
    val index = AiStatusPhrases.firstThinking(deep.messageId.hashCode())
    val thinking = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, "it"), icon = AiStatusPhrases.IconThinking)
    assertTrue(thinking.line.endsWith("…"))
    val done = ChatSteps.fromRun(deep) { null }.single()
    assertEquals(ChatSteps.done(thinking), done)
    assertEquals(AiStatusPhrases.finished(thinking.line, "it"), done.line)
    assertFalse("senza puntini: ${done.line}", done.line.endsWith("…") || done.line.endsWith("."))
    assertEquals(AiStatusPhrases.IconThinking, done.icon)
    val weather = ChatSteps.fromRun(run(tools = listOf(PampaiToolTrace("meteo_previsioni", "{}", 300, true, 40, "")))) { null }.single()
    assertEquals(AiStatusPhrases.finished(AiStatusPhrases.tool("meteo_previsioni", "it").line, "it"), weather.line)
    assertFalse(weather.line.endsWith("…"))
    assertTrue("lo strumento ha il glifo", weather.icon != null)
  }

  /** R38 (P-68) + PA-08 · Le frasi al passato restano in italiano anche quando il telefono ha lingua inglese. */
  @Test
  fun finishedStepsItalianOnEnglishLocale() {
    val before = Locale.getDefault()
    Locale.setDefault(Locale.ENGLISH)
    try {
      val run = run(tools = listOf(
        PampaiToolTrace("meteo_previsioni", "{}", 300, true, 40, ""),
        PampaiToolTrace("voti_leggi", "{}", 100, true, 10, "", app = "Registro di prova"),
      )).copy(tierReached = ModelTier.DEEP, deepModel = "modello-che-ragiona")
      val steps = ChatSteps.fromRun(run) { label -> if (label == app.name) app.packageName else null }
      assertEquals(3, steps.size)
      val thought = steps[0].line
      val weather = steps[1].line
      val grades = steps[2].line
      assertEquals(AiStatusPhrases.finished(AiStatusPhrases.thinking(AiStatusPhrases.firstThinking(run.messageId.hashCode()), "it"), "it"), thought)
      assertTrue("meteo al passato italiano: «$weather»", weather.startsWith("Ho ") && !weather.endsWith("…"))
      assertTrue("voti al passato italiano: «$grades»", grades.startsWith("Ho ") && !grades.endsWith("…"))
      val custom = ChatSteps.done(AiStatusStep(AiStatusPhrases.KindTool, "Groq era al limite: passo a Gemini…", icon = AiStatusPhrases.IconTool))
      assertEquals("Groq era al limite: passo a Gemini", custom.line)
    } finally {
      Locale.setDefault(before)
    }
  }

  private fun run(tools: List<PampaiToolTrace>) = Run(
    id = 1, conversationId = 1, messageId = 11, startedAtMillis = 0L, finishedAtMillis = 8_000L, steps = 1, provider = ProviderId.GROQ,
    routerModel = null, chatModel = "modello-di-prova", deepModel = null, tierReached = ModelTier.CHAT, groups = emptyList(),
    promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0, tools = tools, outcome = "ok", error = null,
    contextTokens = null, contextWindow = null, models = listOf(RunModel(ProviderId.GROQ, ModelTier.CHAT, "modello-di-prova")),
  )
}
