package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.toAiStatusStep
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.STOPPED_OUTCOME

/**
 * F12.pampai.6b1 (P-05, § 4) · I passi del ragionamento di una risposta: mentre lavora dallo stato vivo
 * ([AssistantState.toAiStatusStep], le stesse frasi del ponte), a risposta finita dal `Run` salvato, cosi' una chat
 * riaperta ha lo stesso blocco. **La lingua si passa sempre** ([PampaiLanguage.TAG]): di serie l'engine legge
 * `FluidLanguage.current`, che su un telefono inglese puo' non essere italiana.
 */
internal object ChatSteps {

  /** L'esito del run di una ricerca approfondita (`ConversationsRepository.acceptResearch`): la costante del core. */
  const val RESEARCH_OUTCOME = dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME

  /**
   * Il passo di uno stato vivo. Due eccezioni [O], perche' C3 vuole i servizi detti per nome: nell'attesa per un limite e
   * nel cambio di servizio la riga e' la frase di PampAI («Groq al limite: 20 s», «Groq era al limite: passo
   * a Gemini…»), con il tipo e l'icona dell'engine.
   */
  fun stepOf(state: AssistantState, resolveToolApp: (String) -> AiStatusToolApp?): AiStatusStep? {
    // R39 (P-94): i pensieri del modello restano fuori dalla riga finche' non si salvano col `Run` e non si e' deciso dove
    // si vedono (schermata di blocco, chat temporanea). Di serie l'engine li mostrerebbe.
    val step = state.toAiStatusStep(language = PampaiLanguage.TAG, resolveToolApp = resolveToolApp, modelThoughts = false) ?: return null
    return when (state) {
      is AssistantState.WaitingRateLimit, is AssistantState.SwitchingProvider ->
        AssistantTexts.statusLine(state)?.let { step.copy(line = it) } ?: step
      else -> step
    }
  }

  /**
   * I passi di una risposta salvata: uno per strumento, con l'app (il pacchetto dal registro degli strumenti, dal nome che
   * la traccia porta: [appPackage]). Gli strumenti di PampAI stessi non hanno un'app: glifo. Un comando rapido, nessun passo.
   *
   * Correzioni dopo il collaudo sul Tab S9 (riga 6): **una risposta senza strumenti né ragionamento non ha passi**, quindi niente «Ci ho
   * lavorato…» e il posto resta vuoto (§ 4.2). Prima una risposta del solo modello riceveva un passo di ragionamento
   * inventato («Frullo le idee…»): il run non salva il ragionamento, e sopra una risposta rifatta al volo o arrivata dopo
   * 75 s d'attesa si leggeva «Ci ho lavorato meno di un secondo». I passi sono nella forma «fatta» ([done]): un tentativo
   * rifiutato prima di fare qualunque cosa non e' un passo.
   */
  fun fromRun(run: Run, appPackage: (String) -> String?): List<AiStatusStep> {
    if (run.outcome == LOCAL_OUTCOME || run.outcome == STOPPED_OUTCOME) return emptyList()
    val tools = run.tools.filter { it.started }.map { trace ->
      toolStep(trace.name, trace.app, trace.app?.let(appPackage))
    }
    // Correzioni dopo il collaudo sul Tab S9, giro 2 (decisione dell'orchestratore, § 4.2: il posto resta vuoto solo «senza
    // strumenti **né ragionamento**»). Il run non salva il ragionamento, ma sa se e' entrato il modello che ragiona
    // ([reasoned]): allora **un** passo di pensiero, nella forma fatta. Lo stesso per la ricerca approfondita, che salva il
    // suo run senza strumenti ne' modelli (`acceptResearch`, esito «research»).
    val thought = if (reasoned(run)) listOf(thinkingStep(run.messageId.hashCode())) else emptyList()
    return (thought + tools).takeLast(AiStatusStep.MaxSteps)
  }

  /** Vero se nella risposta salvata ha lavorato il modello che ragiona, o se e' una ricerca approfondita. */
  fun reasoned(run: Run): Boolean =
    run.outcome == RESEARCH_OUTCOME || run.tierReached == ModelTier.DEEP || run.deepModel != null ||
      run.models.any { it.tier == ModelTier.DEEP }

  /** Dopo la tenuta, finché manca il run, bastano i fatti già presenti in Done. */
  fun fromDone(state: AssistantState.Done): List<AiStatusStep> {
    val thought = if (state.tierReached == ModelTier.DEEP) listOf(thinkingStep(0)) else emptyList()
    return (thought + state.toolsUsed.map { toolStep(it) }).takeLast(AiStatusStep.MaxSteps)
  }

  private fun toolStep(name: String, app: String? = null, pkg: String? = null): AiStatusStep {
    val phrase = AiStatusPhrases.tool(name = name, language = PampaiLanguage.TAG, hasApp = pkg != null, appName = app)
    return done(AiStatusStep(kind = phrase.kind, line = phrase.line, app = pkg, icon = phrase.icon))
  }

  /** Col run la frase è stabile per messaggio, prima di conoscerne l'id si usa la prima. */
  fun thinkingStep(seed: Int): AiStatusStep {
    val index = AiStatusPhrases.firstThinking(seed)
    return done(AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, PampaiLanguage.TAG), icon = AiStatusPhrases.IconThinking))
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · Se una domanda appena finita (o che sta scrivendo) avra' il blocco «Ci ho
   * lavorato»: uno strumento usato, il modello che ragiona, o una ricerca (che a `Done` porta le sue letture in `toolsUsed`).
   * E' la stessa regola di [fromRun], letta dallo stato vivo prima che il run arrivi: senza blocco la riga di stato se ne va
   * al primo testo (o a `Done`), e il testo non sale quando la risposta finisce.
   */
  fun storyOf(state: AssistantState): Boolean = when (state) {
    is AssistantState.Working -> state.toolName != null || state.tier == ModelTier.DEEP || state.statusKey == "deep_model"
    is AssistantState.Answering -> state.tier == ModelTier.DEEP
    is AssistantState.Done -> state.toolsUsed.isNotEmpty() || state.tierReached == ModelTier.DEEP
    else -> false
  }

  /**
   * R38 (P-68) · Un passo di una risposta **finita**: usa [AiStatusPhrases.finished] con lingua esplicita
   * ([PampaiLanguage.TAG], PA-08) cosi' i passi passano nativamente al passato italiano («Ho letto il meteo», «Ho frullato
   * le idee», «Ho controllato i voti») anche su un telefono in inglese, e qualsiasi riga fuori catalogo perde eventuali
   * puntini finali. In R38 `FluidAssistantReasoning` mostra gia' l'icona anche per un passo di pensiero senza riassunto.
   */
  fun done(step: AiStatusStep): AiStatusStep {
    val line = AiStatusPhrases.finished(step.line, language = PampaiLanguage.TAG)
      .trimEnd().removeSuffix("…").removeSuffix("...").trimEnd()
    return step.copy(
      line = line,
      icon = step.icon ?: if (step.thinking) AiStatusPhrases.IconThinking else AiStatusPhrases.IconTool,
    )
  }
}

/**
 * I passi della domanda in corso, come li raccoglie il `ChatViewModel` (`ChatUiState.liveSteps`): a ogni stato nuovo il
 * suo passo, con la regola dell'engine ([AiStatusStep.append]: un ragionamento che continua prende il posto dell'ultimo, uno
 * strumento e' sempre un passo in piu'), al piu' [AiStatusStep.MaxSteps]. Lo stesso stato ripetuto (ogni pezzo di testo e'
 * un `Answering`, ogni secondo d'attesa un `WaitingRateLimit`) aggiorna l'ultimo passo invece di aggiungerne uno.
 */
internal class LiveSteps(private val resolveToolApp: (String) -> AiStatusToolApp?) {
  var steps: List<AiStatusStep> = emptyList()
    private set

  /**
   * Correzioni dopo il collaudo sul Tab S9, giro 2 · Vero se la domanda in corso (o appena finita) avra' il blocco «Ci ho
   * lavorato» ([ChatSteps.storyOf] su uno qualunque dei suoi stati). Si azzera quando parte una domanda nuova.
   */
  var story: Boolean = false
    private set
  private var lastKey: String? = null
  private var busy = false

  /** Vero se i passi sono cambiati. */
  fun onState(state: AssistantState): Boolean {
    val before = steps
    if (state.isBusy && !busy) {
      steps = emptyList()
      lastKey = null
      story = false
    }
    busy = state.isBusy
    if (ChatSteps.storyOf(state)) story = true
    if (!state.isBusy) return steps != before
    val step = ChatSteps.stepOf(state, resolveToolApp) ?: return steps != before
    val key = keyOf(state)
    steps = if (key != null && key == lastKey && steps.isNotEmpty()) steps.dropLast(1) + step else AiStatusStep.append(steps, step)
    lastKey = key
    return steps != before
  }

  /** Quando due stati sono lo stesso passo. */
  private fun keyOf(state: AssistantState): String? = when (state) {
    is AssistantState.Working -> "lavoro:${state.step}:${state.toolName ?: state.statusKey}:${state.statusExtra}"
    is AssistantState.Answering -> "scrivo"
    is AssistantState.WaitingRateLimit -> "attesa:${state.provider.id}"
    is AssistantState.SwitchingProvider -> "cambio:${state.from.id}:${state.to.id}"
    is AssistantState.Classifying -> "capisco"
    is AssistantState.AwaitingConfirmation -> "conferma:${state.confirmation.id}"
    is AssistantState.Listening -> "ascolto"
    AssistantState.Transcribing -> "trascrivo"
    else -> null
  }
}
