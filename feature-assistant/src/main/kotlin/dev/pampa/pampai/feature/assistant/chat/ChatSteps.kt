package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AiStatusToolApp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.toAiStatusStep
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.core.assistant.runtime.STOPPED_OUTCOME

/**
 * F12.pampai.6b1 (P-05, § 4) · I passi del ragionamento di una risposta: mentre lavora dallo stato vivo
 * ([AssistantState.toAiStatusStep], le stesse frasi del ponte), a risposta finita dal `Run` salvato, cosi' una chat
 * riaperta ha lo stesso blocco. **La lingua si passa sempre** ([PampaiLanguage.TAG]): di serie l'engine legge
 * `FluidLanguage.current`, che su un telefono inglese puo' non essere italiana.
 */
internal object ChatSteps {

  /**
   * Il passo di uno stato vivo. Due eccezioni [O], perche' C3 vuole i servizi detti per nome: nell'attesa per un limite e
   * nel cambio di servizio la riga e' la frase di PampAI («Groq ha raggiunto il limite: riprovo fra 20 s», «Groq era al limite: passo
   * a Gemini…»), con il tipo e l'icona dell'engine.
   */
  fun stepOf(state: AssistantState, resolveToolApp: (String) -> AiStatusToolApp?): AiStatusStep? {
    val step = state.toAiStatusStep(language = PampaiLanguage.TAG, resolveToolApp = resolveToolApp) ?: return null
    return when (state) {
      is AssistantState.WaitingRateLimit, is AssistantState.SwitchingProvider ->
        AssistantTexts.statusLine(state)?.let { step.copy(line = it) } ?: step
      else -> step
    }
  }

  /**
   * I passi di una risposta salvata: uno per strumento, con l'app (il pacchetto dal registro degli strumenti, dal nome che
   * la traccia porta: [appPackage]). Gli strumenti di PampAI stessi non hanno un'app: glifo. Una risposta con un modello e
   * senza strumenti ha il suo ragionamento; un comando rapido, nessun passo (il posto resta vuoto, come oggi).
   */
  fun fromRun(run: Run, appPackage: (String) -> String?): List<AiStatusStep> {
    if (run.outcome == LOCAL_OUTCOME || run.outcome == STOPPED_OUTCOME) return emptyList()
    val tools = run.tools.map { trace ->
      val pkg = trace.app?.let(appPackage)
      val phrase = AiStatusPhrases.tool(name = trace.name, language = PampaiLanguage.TAG, hasApp = pkg != null, appName = trace.app)
      AiStatusStep(kind = phrase.kind, line = phrase.line, app = pkg, icon = phrase.icon)
    }
    if (tools.isNotEmpty()) return tools.takeLast(AiStatusStep.MaxSteps)
    if (run.models.isEmpty() && run.chatModel == null && run.deepModel == null) return emptyList()
    val index = AiStatusPhrases.firstThinking(run.messageId.hashCode())
    return listOf(AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, PampaiLanguage.TAG), icon = AiStatusPhrases.IconThinking))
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
  private var lastKey: String? = null
  private var busy = false

  /** Vero se i passi sono cambiati. */
  fun onState(state: AssistantState): Boolean {
    val before = steps
    if (state.isBusy && !busy) {
      steps = emptyList()
      lastKey = null
    }
    busy = state.isBusy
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
