package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TranscriptionModels
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.antigravity.fluidengine.aiui.settings.FluidAiBrands
import dev.antigravity.fluidengine.aiui.settings.FluidModelPickRequest
import dev.antigravity.fluidengine.aiui.settings.FluidModelPickerPortal
import dev.antigravity.fluidengine.aiui.settings.FluidProviderOrderList
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.assist.transcribe.BillingSelection
import kotlinx.coroutines.launch

internal fun LazyListScope.transcriptionItems(
  state: AssistantSettingsUiState,
  viewModel: AssistantSettingsViewModel,
  brands: FluidAiBrands,
) {
  val order = (state.settings.sttOrder + ProviderId.transcriptionOrder).distinct()
  item(key = "transcription-header") {
    FluidSectionHeader("Ordine dei servizi", detail = "La dettatura e le trascrizioni lunghe usano lo stesso ordine e gli stessi modelli.")
  }
  if (state.verified.isNotEmpty()) item(key = "transcription-order") {
    FluidProviderOrderList(order, state.verified, { viewModel.setSttOrder(it) },
      strings = AriaAiStrings, glass = true, brands = brands)
  }
  item(key = "transcription-models") {
    FluidSectionHeader("Modelli di trascrizione", detail = if (state.settings.modelStyle.freeOnly)
      "«Solo modelli gratuiti» è attivo. Puoi cambiarlo in «Modelli predefiniti»."
    else "Per avere i tempi di ogni parola scegli un modello che li offre.")
  }
  order.forEach { id ->
    item(key = "transcription-model-${id.id}") { ServiceModel(id, state, viewModel, brands) }
  }
}

private fun ModelInfo.timingLabel() = when (timing) {
  TranscriptionTiming.WORD -> "Tempi per parola"
  TranscriptionTiming.SEGMENT -> "Tempi per segmento"
  TranscriptionTiming.NONE -> "Senza tempi"
}

@Composable
private fun ServiceModel(
  id: ProviderId, state: AssistantSettingsUiState, viewModel: AssistantSettingsViewModel, brands: FluidAiBrands,
) {
  val catalogue = state.catalogues[id]
  val billing = state.keys[id]?.billing ?: AiKeyBilling.Unknown
  val options = TranscriptionModels.selectable(id, state.settings, billing, catalogue)
  val selected = TranscriptionModels.select(id, state.settings, billing, catalogue)
  val model = options.firstOrNull { it.id == selected }
  val verified = id in state.verified
  val choose = verified && options.isNotEmpty()
  val detail = when {
    !verified -> "Verifica la chiave in «Chiavi e privacy»."
    catalogue == null || catalogue.sttRetryAtMillis != null -> "Catalogo non disponibile"
    catalogue.stt.isEmpty() -> "Nessun modello di trascrizione disponibile"
    !choose && AiKeyBilling.applies(id) && billing == AiKeyBilling.Unknown ->
      "Indica la fatturazione in «Chiavi e privacy»."
    !choose -> "Nessun modello gratuito disponibile"
    model == null -> "Scegli un modello"
    else -> {
      val price = when (TranscriptionModels.cost(id, billing, model.id, catalogue)) {
        AiKeyCost.Ask -> "Fatturazione da indicare"
        AiKeyCost.Free -> "Gratuito"
        AiKeyCost.Paid -> if (id == ProviderId.OPENROUTER) "Prezzo al minuto sconosciuto" else "A pagamento"
        AiKeyCost.Unavailable -> "Non disponibile"
      }
      "${model.displayName} · ${model.timingLabel()} · $price"
    }
  }
  var open by remember { mutableStateOf(false) }
  FluidListGroup(glass = true) {
    FluidListRow("Modello di ${id.label}", detail, onClick = if (choose) ({ open = true }) else null)
    if (verified && !choose) {
      FluidListDivider()
      FluidListRow("Aggiorna il catalogo di ${id.label}", "Cerca modelli di trascrizione", onClick = { viewModel.refreshCatalogue(id) })
    }
  }
  if (catalogue != null && choose) {
    val models = options.map { it.copy(displayName = "${it.displayName} · ${it.timingLabel()}") }
    FluidModelPickerPortal(
      request = if (open) FluidModelPickRequest(id, null, stt = true) else null,
      catalogues = mapOf(id to catalogue.copy(stt = models)),
      selectedModel = { selected }, fallbacks = emptyList(), onFallbacks = {},
      onSelect = { _, value -> viewModel.setSttModel(id, value) }, onDismiss = { open = false },
      strings = AriaAiStrings, brands = brands,
    )
  }
}

internal fun LazyListScope.billingItems(state: AssistantSettingsUiState, viewModel: AssistantSettingsViewModel) {
  val keys = state.keys.filter { (id, key) -> key.present && AiKeyBilling.applies(id) }
  if (keys.isEmpty()) return
  item(key = "billing-header") {
    FluidSectionHeader("Fatturazione delle chiavi", detail =
      "Per le trascrizioni lunghe «Sì» e «Non lo so» contano a pagamento. Con «Solo modelli gratuiti» PampAI salta queste chiavi.")
  }
  keys.forEach { (id, key) ->
    item(key = "billing-${id.id}") { BillingRow(id, key, viewModel) }
  }
}

private fun AiKeyBilling.answer() = when (this) {
  AiKeyBilling.Unknown -> "Non detto"
  AiKeyBilling.Billing -> "Sì"
  AiKeyBilling.Free -> "No"
  AiKeyBilling.BillingAssumed -> "Non lo so (conta a pagamento)"
}

@Composable
private fun BillingRow(id: ProviderId, key: KeyState, viewModel: AssistantSettingsViewModel) {
  val scope = rememberCoroutineScope()
  var shown by remember { mutableStateOf<BillingSelection?>(null) }
  var failed by remember { mutableStateOf(false) }
  FluidListGroup(glass = true) {
    FluidListRow("Fatturazione di ${id.label}",
      if (failed) "La chiave è cambiata o la scelta non è stata salvata. Riprova." else key.billing.answer(),
      onClick = {
        scope.launch {
          shown = runCatching { viewModel.billingFor(id) }.getOrNull()
          failed = shown == null
        }
      })
  }
  shown?.let { current ->
    FluidAlert(
      title = "Questa chiave di ${id.label} ha la fatturazione attiva?",
      message = "Se rispondi «No», PampAI usa il livello gratuito fino al limite del servizio.",
      onDismissRequest = { shown = null },
      actions = listOf(AiKeyBilling.Billing, AiKeyBilling.Free, AiKeyBilling.BillingAssumed).map { answer ->
        FluidAlertAction(answer.answer(), {
          shown = null
          scope.launch { failed = !runCatching { viewModel.setBilling(current, answer) }.getOrDefault(false) }
        })
      } + FluidAlertAction("Annulla", { shown = null }),
    )
  }
}
