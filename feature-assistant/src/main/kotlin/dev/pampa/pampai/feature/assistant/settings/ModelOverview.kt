package dev.pampa.pampai.feature.assistant.settings

import dev.pampa.pampai.feature.assistant.theme.ModelMark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.chat.ChatUiState
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import dev.pampa.pampai.feature.assistant.chat.ExactModelControl
import dev.pampa.pampai.feature.assistant.chat.modelName

private fun AssistantSettingsUiState.describe(id: ExactModel): String =
  "${modelName(id, catalogues)} · ${id.provider.label}"

private fun AssistantSettingsUiState.unavailable(id: ExactModel): String? = when {
  id.provider !in verified -> "Chiave da verificare"
  AiFreeOnly.applies(settings, id.provider) && !AiFreeOnly.isFree(id.model, catalogues[id.provider]) ->
    "Solo gratuiti · Scegli un altro modello"
  else -> null
}

/** La scelta per il prossimo invio può essere diversa dall'ultimo modello che ha risposto. */
internal fun modelSummary(state: AssistantSettingsUiState, ui: ChatUiState): String {
  if (state.verified.isEmpty()) return "Verifica una chiave per scegliere il modello"
  val selected = ui.selection.selected(ui.conversation?.id)?.identity
  val name = selected?.let { state.describe(it) } ?: "Scelta automatica"
  if (!state.settings.enabled) return "Aria spenta · $name"
  val warning = selected?.let { state.unavailable(it) }
  return if (warning == null) name else "$name · $warning"
}

/** Solo la risposta conclusa più recente del ramo visibile. Il router non scrive la risposta. */
internal fun lastReplyModel(ui: ChatUiState): ExactModel? {
  val chat = ui.conversation?.id ?: return null
  val response = ui.messages.lastOrNull {
    it.conversationId == chat && it.role == MessageRole.ASSISTANT && it.status == MessageStatus.DONE
  } ?: return null
  val run = ui.runs[response.id]?.takeIf {
    it.messageId == response.id && it.conversationId == chat && it.finishedAtMillis != null
  } ?: return null
  val recorded = run.models.lastOrNull { it.tier != ModelTier.ROUTER }
  val provider = recorded?.provider ?: run.provider ?: return null
  // Senza uso misurato contextModel è la stima fatta prima della risposta. Può essere
  // il nome del servizio a rotazione, anche quando il run ha registrato il modello reale.
  val model = run.contextModel?.takeIf { run.contextMeasured == true && it.isNotBlank() }
    ?: recorded?.model?.takeIf { it.isNotBlank() } ?: when (run.tierReached) {
    ModelTier.DEEP -> run.deepModel
    ModelTier.CHAT -> run.chatModel
    else -> null
  }
  return model?.takeIf { it.isNotBlank() }?.let { ExactModel(provider, it) }
}

@Composable
internal fun ModelOverview(state: AssistantSettingsUiState, chat: ChatViewModel, onOpenSection: (String) -> Unit) {
  val ui by chat.state.collectAsStateWithLifecycle()
  ModelOverviewContent(state, ui, onOpenSection)
}

@Composable
internal fun ModelOverviewContent(state: AssistantSettingsUiState, ui: ChatUiState, onOpenSection: (String) -> Unit) {
  val selection = ui.modelSelection
  val policy = ui.selection.selected(ui.conversation?.id)
  val active = selection?.activeAttempt?.collectAsStateWithLifecycle()?.value?.takeIf { ui.live?.isBusy == true }
  val previous = lastReplyModel(ui)
  FluidListGroup(glass = true) {
    if (state.verified.isEmpty()) {
      FluidListRow(title = "Nessun servizio verificato", subtitle = "Collega un servizio per scegliere il modello.",
        onClick = { onOpenSection("chiavi") })
    } else if (selection != null) {
      ExactModelControl(selection, ui.conversation?.id, state.catalogues, settings = state.settings, showActiveAttempt = active != null, launcher = { choose ->
        FluidListRow(
          title = policy?.identity?.let { modelName(it, state.catalogues) } ?: "Scelta automatica",
          // Verifica 1 (impostazioni, rilievo 6): la scelta cambia anche la chat lasciata aperta, e la riga lo dice.
          eyebrow = if (ui.conversation == null) "Prossima chat" else "Questa chat · prossimi invii",
          subtitle = when {
            policy == null -> "Scegli un modello"
            else -> policy.identity.provider.label + " · " + (state.unavailable(policy.identity) ?: "Cambia modello")
          },
          leadingTile = false, leading = { ModelMark(policy?.identity) },
          onClick = choose, modifier = Modifier.testTag("model-overview-choice"),
        )
      })
      if (!state.settings.enabled) {
        FluidListDivider()
        FluidListRow(title = "Aria spenta", subtitle = "Apri lo stato di Aria per attivarla.", onClick = { onOpenSection("ai") })
      }
      policy?.helper?.let {
        FluidListDivider()
        FluidListRow(title = "Supporto per le immagini", leadingTile = false, leading = { ModelMark(it) }, subtitle = state.describe(it) + "\nRiceve le foto anche nelle nuove chat.")
      }
    } else {
      FluidListRow(title = "Modello della conversazione", subtitle = "Caricamento…")
    }
    active?.let {
      FluidListDivider()
      FluidListRow(title = "Richiesta in corso", leadingTile = false, leading = { ModelMark(it.identity) }, subtitle = state.describe(it.identity))
    }
    previous?.let {
      FluidListDivider()
      FluidListRow(title = "Ultima risposta", eyebrow = "In questa chat", leadingTile = false, leading = { ModelMark(it) }, subtitle = state.describe(it))
    }
  }
}
