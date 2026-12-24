package dev.pampa.pampai.feature.assistant.settings

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiKeyUse
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.foto.ModelliFoto
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.BillingSelection
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.settings.PhotoEditChoice
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.chat.modelName
import dev.pampa.pampai.feature.assistant.theme.BrandMark
import dev.pampa.pampai.feature.assistant.theme.ModelMark
import dev.pampa.pampai.feature.assistant.theme.brand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val PHOTO_FREE_ONLY_TITLE = "Nessun modello gratuito modifica le foto"
internal const val PHOTO_FREE_ONLY_DETAIL = "Se lo spegni, anche Aria e la trascrizione potranno usare modelli a pagamento"
internal const val PHOTO_GEMINI_429_DETAIL = "Il servizio ha rifiutato la modifica. Controlla se la tua chiave ha la fatturazione"
internal const val PHOTO_OPEN_KEYS_ACTION = "Vai a Chiavi e privacy"
internal const val PHOTO_OPEN_GLOBAL_CAPS_ACTION = "Vai ai limiti globali"
internal const val PHOTO_CHOOSE_MODEL_LABEL = "Scegli un modello"

/** Etichetta del costo indicativo per una singola modifica foto (formato italiano con virgola). */
internal fun photoEditCostLabel(
  provider: ProviderId,
  model: String,
  catalogue: ModelCatalogue?,
  billing: AiKeyBilling,
): String {
  val free = ModelliFoto.eGratuito(provider, model, catalogue)
  val costKind = AiFreeOnly.cost(provider, billing, AiKeyUse.Image, free)
  if (costKind == AiKeyCost.Free) return "Gratuito"
  if (costKind == AiKeyCost.Unavailable) return ModelliFoto.MOTIVO_FATTURAZIONE
  val usd = ModelliFoto.prezzoIndicativo(provider, model)
  return if (usd != null && usd > 0.0) {
    "Circa ${NotificheFoto.formattaUsd(usd)} a modifica"
  } else {
    "Prezzo non noto"
  }
}

/** Sintesi mostrata nella riga «Modifica delle foto» dentro Modelli e nella ricerca impostazioni. */
/** C'è un'app che modifica le foto con Aria? Senza, «Modifica delle foto» non porterebbe a niente. */
internal fun photoEditAppInstalled(packages: PackageManager, policy: AiAssistPolicy = AiAssistPolicy()): Boolean =
  policy.apps.keys.filter { policy.allows(it, AiAssistPolicy.ScopeImageEdit) }.any { base ->
    (listOf("") + AiAssistPolicy.DEV_SUFFIXES).any { suffix -> runCatching { packages.getApplicationInfo(base + suffix, 0) }.isSuccess }
  }

internal fun photoEditDirectorySummary(state: AssistantSettingsUiState?): String {
  if (state == null) return PHOTO_CHOOSE_MODEL_LABEL
  val choice = state.pampai.photoEdit ?: return PHOTO_CHOOSE_MODEL_LABEL
  val billing = state.keys[choice.provider]?.billing ?: AiKeyBilling.Unknown
  val catalogue = state.catalogues[choice.provider]
  val name = modelName(ExactModel(choice.provider, choice.model), state.catalogues)
  val cost = photoEditCostLabel(choice.provider, choice.model, catalogue, billing)
  return "${choice.provider.label} · $name · $cost"
}

internal fun hasEligibleFreePhotoOption(state: AssistantSettingsUiState): Boolean =
  ModelliFoto.SERVIZI_FOTO.any { provider ->
    if (provider !in state.verified) return@any false
    val catalogue = state.catalogues[provider] ?: return@any false
    if (catalogue.imageRetryAtMillis != null) return@any false
    val billing = state.keys[provider]?.billing ?: AiKeyBilling.Unknown
    catalogue.image.any { model ->
      val free = ModelliFoto.eGratuito(provider, model.id, catalogue)
      AiFreeOnly.cost(provider, billing, AiKeyUse.Image, free) == AiKeyCost.Free
    }
  }

internal fun photoEditSelectedWarning(state: AssistantSettingsUiState, choice: PhotoEditChoice): String? {
  val catalogue = state.catalogues[choice.provider]
  val billing = state.keys[choice.provider]?.billing ?: AiKeyBilling.Unknown
  val free = ModelliFoto.eGratuito(choice.provider, choice.model, catalogue)
  val costKind = AiFreeOnly.cost(choice.provider, billing, AiKeyUse.Image, free)
  return when {
    choice.provider !in state.verified -> "Chiave da verificare"
    costKind == AiKeyCost.Unavailable -> ModelliFoto.MOTIVO_FATTURAZIONE
    state.settings.modelStyle.freeOnly && costKind != AiKeyCost.Free -> "Bloccato da «Solo modelli gratuiti»"
    catalogue == null || catalogue.imageRetryAtMillis != null -> "Catalogo non disponibile"
    catalogue.image.none { it.id == choice.model } -> "Modello non più disponibile nel catalogo. Scegli un altro modello."
    else -> null
  }
}

private data class PendingGeminiBilling(
  val selection: BillingSelection,
  val modelId: String,
)

internal fun LazyListScope.photoEditItems(
  state: AssistantSettingsUiState,
  viewModel: AssistantSettingsViewModel,
  notifications: PhotoNotificationsState? = null,
  onOpenSection: (String) -> Unit,
) {
  val selected = state.pampai.photoEdit
  val verifiedPhotoServices = ModelliFoto.SERVIZI_FOTO.filter { it in state.verified }
  val freeOnly = state.settings.modelStyle.freeOnly
  val freeOnlyBlocked = freeOnly && !hasEligibleFreePhotoOption(state)
  val geminiBilling = state.keys[ProviderId.GEMINI]?.billing ?: AiKeyBilling.Unknown
  val showGemini429 = state.photoStatus.geminiPhoto429 &&
    selected?.provider == ProviderId.GEMINI &&
    (geminiBilling == AiKeyBilling.Unknown || geminiBilling == AiKeyBilling.BillingAssumed)

  // Senza una chiave conta solo quella: gli altri avvisi parlano di modifiche che ancora non si possono fare.
  if (verifiedPhotoServices.isEmpty()) {
    item(key = "photo-no-keys") {
      FluidInlineMessage(
        title = "Verifica una chiave per iniziare",
        message = "Per modificare le foto di MyCloud Gallery e Fluid Keyboard serve una chiave verificata di Gemini o OpenRouter.",
        tone = FluidTone.Info,
        action = PHOTO_OPEN_KEYS_ACTION,
        onClick = { onOpenSection("chiavi") },
        glass = true,
        modifier = Modifier.testTag("photo-no-keys-banner"),
      )
    }
  }

  if (state.photoStatus.globalProfileCap) {
    item(key = "photo-global-cap") {
      FluidInlineMessage(
        title = "Modifica bloccata dai limiti globali",
        message = ModelliFoto.MOTIVO_LIMITI,
        tone = FluidTone.Warning,
        action = PHOTO_OPEN_GLOBAL_CAPS_ACTION,
        onClick = { onOpenSection("limiti-globali") },
        glass = true,
        modifier = Modifier.testTag("photo-global-cap-banner"),
      )
    }
  }

  if (showGemini429) {
    item(key = "photo-gemini-429") {
      FluidInlineMessage(
        title = "Modifica rifiutata dal servizio",
        message = PHOTO_GEMINI_429_DETAIL,
        tone = FluidTone.Warning,
        action = PHOTO_OPEN_KEYS_ACTION,
        onClick = { onOpenSection("chiavi") },
        glass = true,
        modifier = Modifier.testTag("photo-gemini-429-banner"),
      )
    }
  }

  if (freeOnlyBlocked && verifiedPhotoServices.isNotEmpty()) {
    item(key = "photo-free-only") {
      FluidInlineMessage(
        title = PHOTO_FREE_ONLY_TITLE,
        message = PHOTO_FREE_ONLY_DETAIL,
        tone = FluidTone.Warning,
        action = "Vai a Modelli predefiniti",
        onClick = { onOpenSection("predefiniti") },
        glass = true,
        modifier = Modifier.testTag("photo-free-only-banner"),
      )
    }
  }

  // Prima quello che blocca le modifiche, poi le notifiche.
  if (notifications != null && !notifications.enabled && verifiedPhotoServices.isNotEmpty()) {
    item(key = "photo-notifications") {
      PhotoNotificationsBanner(notifications)
    }
  }

  item(key = "photo-current-header") {
    FluidSectionHeader(
      title = "Modello scelto",
      detail = "Scelta unica per MyCloud Gallery e Fluid Keyboard, distinta da «Supporto per le immagini» della chat.",
    )
  }

  item(key = "photo-current-card") {
    FluidListGroup(glass = true) {
      if (selected == null) {
        FluidListRow(
          title = PHOTO_CHOOSE_MODEL_LABEL,
          subtitle = "Nessun modello scelto. PampAI non sceglie mai un modello da sola.",
          disclosure = false,
          modifier = Modifier.testTag("photo-current-empty"),
        )
      } else {
        val catalogue = state.catalogues[selected.provider]
        val billing = state.keys[selected.provider]?.billing ?: AiKeyBilling.Unknown
        val identity = ExactModel(selected.provider, selected.model)
        val free = ModelliFoto.eGratuito(selected.provider, selected.model, catalogue)
        val costKind = AiFreeOnly.cost(selected.provider, billing, AiKeyUse.Image, free)
        val costText = photoEditCostLabel(selected.provider, selected.model, catalogue, billing)
        val warning = photoEditSelectedWarning(state, selected)
        val openKeys = selected.provider !in state.verified || costKind == AiKeyCost.Unavailable
        val subtitle = listOfNotNull(
          "${selected.provider.label} · $costText",
          warning?.takeIf { it != costText },
        ).joinToString("\n")
        FluidListRow(
          title = modelName(identity, state.catalogues),
          subtitle = subtitle,
          leading = { ModelMark(identity) },
          leadingTile = false,
          disclosure = openKeys,
          onClick = if (openKeys) {
            { onOpenSection("chiavi") }
          } else {
            null
          },
          modifier = Modifier.testTag("photo-current-selected"),
        )
        FluidListDivider()
        FluidListRow(
          title = "Rimuovi scelta",
          subtitle = "Nessuna app potrà modificare foto finché non scegli di nuovo un modello.",
          disclosure = false,
          onClick = { viewModel.clearPhotoEditModel() },
          modifier = Modifier.testTag("photo-clear-choice"),
        )
      }
    }
  }

  if (verifiedPhotoServices.isNotEmpty()) {
    verifiedPhotoServices.forEach { provider ->
      item(key = "photo-provider-header-${provider.id}") {
        FluidSectionHeader(
          title = provider.label,
          detail = when {
            provider == ProviderId.GEMINI && geminiBilling == AiKeyBilling.Free -> ModelliFoto.MOTIVO_FATTURAZIONE
            freeOnly -> "Con «Solo modelli gratuiti» attivo sono selezionabili solo i modelli gratuiti."
            else -> "Tocca un modello per sceglierlo manualmente."
          },
        )
      }
      item(key = "photo-provider-list-${provider.id}") {
        PhotoProviderModelsCard(
          provider = provider,
          state = state,
          viewModel = viewModel,
          onOpenSection = onOpenSection,
        )
      }
    }
  }

  item(key = "photo-footnote") {
    FluidSectionFootnote(
      "I prezzi indicativi per modifica sono stime. La modifica delle foto usa sempre e solo il modello che hai scelto qui.",
    )
  }
}

@Composable
private fun PhotoProviderModelsCard(
  provider: ProviderId,
  state: AssistantSettingsUiState,
  viewModel: AssistantSettingsViewModel,
  onOpenSection: (String) -> Unit,
) {
  val scope = rememberCoroutineScope()
  val catalogue = state.catalogues[provider]
  val billing = state.keys[provider]?.billing ?: AiKeyBilling.Unknown
  val selected = state.pampai.photoEdit
  val freeOnly = state.settings.modelStyle.freeOnly
  var pendingGeminiBilling by remember { mutableStateOf<PendingGeminiBilling?>(null) }
  var billingError by remember { mutableStateOf(false) }

  val models: List<ModelInfo> = if (catalogue != null && catalogue.imageRetryAtMillis == null) catalogue.image else emptyList()
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (billingError) {
      FluidInlineMessage(
        title = "Fatturazione non salvata",
        message = stringResource(R.string.billing_failed),
        tone = FluidTone.Danger,
        onDismiss = { billingError = false },
        glass = true,
      )
    }

    FluidListGroup(glass = true) {
    when {
      catalogue == null || catalogue.imageRetryAtMillis != null -> {
        FluidListRow(
          title = "Catalogo non disponibile",
          subtitle = "Aggiorna il catalogo per vedere i modelli di ${provider.label}.",
          leading = { BrandMark(provider.brand) },
          leadingTile = false,
          disclosure = false,
        )
        FluidListDivider()
        FluidListRow(
          title = "Aggiorna il catalogo di ${provider.label}",
          subtitle = "Cerca modelli per modificare le foto",
          onClick = { viewModel.refreshCatalogue(provider) },
          disclosure = false,
        )
      }

      models.isEmpty() -> {
        FluidListRow(
          title = "Nessun modello per le foto disponibile",
          subtitle = "${provider.label} non elenca modelli di modifica foto nel catalogo attuale.",
          leading = { BrandMark(provider.brand) },
          leadingTile = false,
          disclosure = false,
        )
        FluidListDivider()
        FluidListRow(
          title = "Aggiorna il catalogo di ${provider.label}",
          subtitle = "Ricarica l'elenco dal servizio",
          onClick = { viewModel.refreshCatalogue(provider) },
          disclosure = false,
        )
      }

      else -> {
        Column(modifier = Modifier.selectableGroup()) {
          models.forEachIndexed { index, model ->
            if (index > 0) FluidListDivider()
            val identity = ExactModel(provider, model.id)
            val isSelected = selected?.provider == provider && selected.model == model.id
            val isFree = ModelliFoto.eGratuito(provider, model.id, catalogue)
            val costKind = AiFreeOnly.cost(provider, billing, AiKeyUse.Image, isFree)
            val noBilling = costKind == AiKeyCost.Unavailable
            val blockedByFreeOnly = freeOnly && costKind != AiKeyCost.Free
            val enabled = !noBilling && !blockedByFreeOnly
            val costLabel = photoEditCostLabel(provider, model.id, catalogue, billing)
            val subtitle = when {
              noBilling -> ModelliFoto.MOTIVO_FATTURAZIONE
              blockedByFreeOnly -> "$costLabel · Escluso da «Solo modelli gratuiti»"
              else -> "${provider.label} · $costLabel"
            }
            FluidChoiceRow(
              title = modelName(identity, state.catalogues),
              subtitle = subtitle,
              selected = isSelected,
              enabled = enabled,
              leading = { ModelMark(identity) },
              leadingTile = false,
              modifier = Modifier.testTag("photo-option-${provider.id}-${model.id}"),
              onSelect = {
                billingError = false
                if (provider == ProviderId.GEMINI && billing == AiKeyBilling.Unknown && !isFree) {
                  scope.launch {
                    val current = try {
                      viewModel.billingFor(ProviderId.GEMINI)
                    } catch (e: CancellationException) {
                      throw e
                    } catch (_: Exception) {
                      null
                    }
                    when {
                      current == null -> billingError = true
                      current.billing == AiKeyBilling.Unknown -> pendingGeminiBilling = PendingGeminiBilling(current, model.id)
                      current.billing == AiKeyBilling.Free -> Unit
                      else -> viewModel.setPhotoEditModel(provider, model.id)
                    }
                  }
                } else {
                  viewModel.setPhotoEditModel(provider, model.id)
                }
              },
            )
          }
        }
        if (provider == ProviderId.GEMINI && billing == AiKeyBilling.Free) {
          FluidListDivider()
          FluidListRow(
            title = PHOTO_OPEN_KEYS_ACTION,
            subtitle = "Aggiorna la fatturazione della chiave di Gemini.",
            onClick = { onOpenSection("chiavi") },
          )
        }
      }
    }
  }
  }

  pendingGeminiBilling?.let { pending ->
    fun submitBilling(answer: AiKeyBilling, selectModel: Boolean) {
      pendingGeminiBilling = null
      scope.launch {
        val ok = try {
          viewModel.setBillingAndPhotoEditModel(
            shown = pending.selection,
            answer = answer,
            modelIfSelected = pending.modelId.takeIf { selectModel },
          )
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          false
        }
        if (!ok) billingError = true
      }
    }
    FluidAlert(
      title = stringResource(R.string.billing_question, ProviderId.GEMINI.label),
      message = stringResource(R.string.billing_explanation),
      onDismissRequest = { pendingGeminiBilling = null },
      actions = listOf(
        FluidAlertAction(stringResource(R.string.billing_yes), {
          submitBilling(AiKeyBilling.Billing, selectModel = true)
        }, billingEmphasis(AiKeyBilling.Billing)),
        FluidAlertAction(stringResource(R.string.billing_no), {
          submitBilling(AiKeyBilling.Free, selectModel = false)
        }, billingEmphasis(AiKeyBilling.Free)),
        FluidAlertAction(stringResource(R.string.billing_unsure), {
          submitBilling(AiKeyBilling.BillingAssumed, selectModel = true)
        }, billingEmphasis(AiKeyBilling.BillingAssumed)),
        FluidAlertAction(stringResource(R.string.billing_cancel), {
          pendingGeminiBilling = null
        }, billingEmphasis(null)),
      ),
    )
  }
}
