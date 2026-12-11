package dev.pampa.pampai.feature.assistant.settings

import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.applyModelStyle
import dev.pampa.pampai.core.assistant.settings.ModelStyleEdits
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore

/**
 * PA-05 · Uno stile scelto (nelle impostazioni o nella scelta guidata del consiglio in chat, F12.pampai.6b1 § 5.2): i modelli
 * di ogni servizio verificato, il ragionamento e la scelta, scritti dall'engine. Una strada sola: le impostazioni la
 * chiamano dentro il loro lucchetto, con [stillCurrent] che scarta una scelta superata da una piu' recente.
 */
internal suspend fun applyModelStyleNow(
  choice: AiModelStyleChoice,
  settingsStore: AiSettingsStore,
  keyStore: AiKeyStore,
  catalogs: ModelCatalogStore,
  pampaiStore: PampaiSettingsStore,
  stillCurrent: () -> Boolean = { true },
) {
  val verified = keyStore.currentStates().filterValues { it.verified }.keys
  val catalogues = verified.mapNotNull { provider -> (catalogs.catalogues.value[provider] ?: catalogs.load(provider))?.let { provider to it } }.toMap()
  ModelStyleEdits.update(settingsStore, write = { next ->
    if (stillCurrent()) {
      settingsStore.applyModelStyle(next, catalogues, verified)
      // PA-12: scegliere uno stile riporta il ragionamento allo stile, sopra un livello esplicito di prima.
      pampaiStore.useStyleThinking()
    }
  }) { choice }
}
