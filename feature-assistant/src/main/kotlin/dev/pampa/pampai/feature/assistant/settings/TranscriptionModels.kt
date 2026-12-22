package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TranscriptionModels
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import dev.antigravity.fluidengine.aiui.settings.FluidAiBrands
import dev.antigravity.fluidengine.aiui.settings.FluidModelWords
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
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.theme.BrandMark
import dev.pampa.pampai.feature.assistant.theme.brand
import kotlinx.coroutines.launch

internal fun LazyListScope.transcriptionItems(
  state: AssistantSettingsUiState,
  viewModel: AssistantSettingsViewModel,
  brands: FluidAiBrands,
  onOpenSection: (String) -> Unit,
) {
  val order = (state.settings.sttOrder + ProviderId.transcriptionOrder).distinct()
  val verified = state.verified
  // Senza servizi verificati non c'e' un ordine da mostrare, quindi nemmeno il suo titolo.
  if (verified.isNotEmpty()) item(key = "transcription-header") {
    FluidSectionHeader(stringResource(R.string.stt_order), detail = stringResource(R.string.stt_order_detail))
  }
  if (verified.isNotEmpty()) item(key = "transcription-order") {
    val only = verified.singleOrNull()
    if (only != null) {
      FluidListGroup(glass = true) {
        FluidListRow(only.label, AriaAiStrings.orderFirst, leadingTile = false, leading = { BrandMark(only.brand) })
      }
    } else {
      FluidProviderOrderList(order, verified, { viewModel.setSttOrder(it) },
        strings = AriaAiStrings, glass = true, brands = brands)
    }
  }
  item(key = "transcription-models") {
    FluidSectionHeader(stringResource(R.string.stt_models), detail = stringResource(
      if (state.settings.modelStyle.freeOnly) R.string.stt_free_only else R.string.stt_timing_hint))
  }
  order.forEach { id ->
    item(key = "transcription-model-${id.id}") { ServiceModel(id, state, viewModel, brands, onOpenSection) }
  }
}

@Composable
private fun ModelInfo.timingLabel() = when (timing) {
  TranscriptionTiming.WORD -> stringResource(R.string.stt_word)
  TranscriptionTiming.SEGMENT -> stringResource(R.string.stt_segment)
  TranscriptionTiming.NONE -> stringResource(R.string.stt_no_timing)
}

@Composable
private fun ServiceModel(
  id: ProviderId, state: AssistantSettingsUiState, viewModel: AssistantSettingsViewModel, brands: FluidAiBrands,
  onOpenSection: (String) -> Unit,
) {
  val catalogue = state.catalogues[id]
  val billing = state.keys[id]?.billing ?: AiKeyBilling.Unknown
  val options = TranscriptionModels.selectable(id, state.settings, billing, catalogue)
  val selected = TranscriptionModels.select(id, state.settings, billing, catalogue)
  // Con il filtro attivo il modello in attesa di fatturazione è scelto, ma non ancora selezionabile.
  val model = catalogue?.stt?.firstOrNull { it.id == selected }
  val verified = id in state.verified
  val choose = verified && options.isNotEmpty()
  val needsBilling = !choose && AiKeyBilling.applies(id) && billing == AiKeyBilling.Unknown
  val hint = when {
    !verified -> R.string.stt_verify
    catalogue == null || catalogue.sttRetryAtMillis != null -> R.string.stt_no_catalogue
    catalogue.stt.isEmpty() -> R.string.stt_no_models
    needsBilling -> R.string.stt_indicate_billing
    !choose -> R.string.stt_no_free
    model == null -> R.string.stt_choose
    else -> null
  }
  val name = model?.let { FluidModelWords.name(id, it.id, catalogue, AriaAiStrings) }
  val detail = if (hint != null) {
    listOfNotNull(name, stringResource(hint)).joinToString(" · ")
  } else {
    val current = requireNotNull(model)
    val price = when (TranscriptionModels.cost(id, billing, current.id, catalogue)) {
      AiKeyCost.Ask -> R.string.stt_billing_missing
      AiKeyCost.Free -> R.string.stt_free
      AiKeyCost.Paid -> if (id == ProviderId.OPENROUTER) R.string.stt_price_unknown else R.string.stt_paid
      AiKeyCost.Unavailable -> R.string.stt_unavailable
    }
    "$name · ${current.timingLabel()} · ${stringResource(price)}"
  }
  var open by remember { mutableStateOf(false) }
  FluidListGroup(glass = true) {
    FluidListRow(stringResource(R.string.stt_model, id.label), detail, onClick = when {
      choose -> { { open = true } }
      hint == R.string.stt_verify || hint == R.string.stt_indicate_billing -> { { onOpenSection("chiavi") } }
      hint == R.string.stt_no_free -> { { onOpenSection("predefiniti") } }
      else -> null
    })
    if (verified && !choose) {
      FluidListDivider()
      FluidListRow(stringResource(R.string.stt_refresh, id.label), stringResource(R.string.stt_search), onClick = { viewModel.refreshCatalogue(id) })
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
    FluidSectionHeader(stringResource(R.string.billing_title), detail = stringResource(R.string.billing_detail))
  }
  keys.forEach { (id, key) ->
    item(key = "billing-${id.id}") { BillingRow(id, key, viewModel) }
  }
}

@Composable
private fun AiKeyBilling.answer() = stringResource(when (this) {
  AiKeyBilling.Unknown -> R.string.billing_missing
  AiKeyBilling.Billing -> R.string.billing_yes
  AiKeyBilling.Free -> R.string.billing_no
  AiKeyBilling.BillingAssumed -> R.string.billing_unsure
})

/** Nella domanda sulla fatturazione spicca una risposta sola, «Sì»; null e' «Annulla». Vale anche per le foto. */
internal fun billingEmphasis(answer: AiKeyBilling?): FluidAlertAction.Emphasis =
  if (answer == AiKeyBilling.Billing) FluidAlertAction.Emphasis.Preferred else FluidAlertAction.Emphasis.Normal

@Composable
private fun BillingRow(id: ProviderId, key: KeyState, viewModel: AssistantSettingsViewModel) {
  val scope = rememberCoroutineScope()
  var shown by remember { mutableStateOf<BillingSelection?>(null) }
  var failed by remember { mutableStateOf(false) }
  FluidListGroup(glass = true) {
    FluidListRow(stringResource(R.string.billing_service, id.label),
      if (failed) stringResource(R.string.billing_failed) else key.billing.answer(),
      onClick = {
        scope.launch {
          shown = runCatching { viewModel.billingFor(id) }.getOrNull()
          failed = shown == null
        }
      })
  }
  shown?.let { current ->
    FluidAlert(
      title = stringResource(R.string.billing_question, id.label),
      message = stringResource(R.string.billing_explanation),
      onDismissRequest = { shown = null },
      actions = listOf(AiKeyBilling.Billing, AiKeyBilling.Free, AiKeyBilling.BillingAssumed).map { answer ->
        FluidAlertAction(answer.answer(), {
          shown = null
          scope.launch { failed = !runCatching { viewModel.setBilling(current, answer) }.getOrDefault(false) }
        }, billingEmphasis(answer))
      } + FluidAlertAction(stringResource(R.string.billing_cancel), { shown = null }, billingEmphasis(null)),
    )
  }
}
