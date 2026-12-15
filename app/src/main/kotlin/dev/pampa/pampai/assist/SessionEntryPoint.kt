package dev.pampa.pampai.assist

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.startup.DataStartup

/**
 * Cio' che la sessione di sistema prende dal grafo di Hilt: non e' un'Activity, quindi se lo cerca da
 * sola. La sessione nasce sul filo principale e puo' essere la prima porta del processo: quello che
 * legge il database (il runtime, le conversazioni) arriva pigro e si usa solo con l'avvio dei dati
 * usabile (la prova `DataStartupWiringTest` lo controlla).
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SessionEntryPoint {
  fun dataStartup(): DataStartup
  fun runtime(): dagger.Lazy<AssistantRuntime>
  fun conversations(): dagger.Lazy<ConversationsRepository>
  /** F12.pampai.3 (C9): la sessione chiude lo snapshot D4 = B della conversazione che lascia. Pigro come il runtime. */
  fun engine(): dagger.Lazy<AssistantEngine>
  fun screen(): ScreenContextStore
  fun pampaiSettings(): PampaiSettingsStore
  fun engineSettings(): EngineSettingsStore
  fun remote(): RemoteSwitches
  /**
   * F12.pampai.8a · Le app Pampa collegate, per le bolle dei suggerimenti del pop-up. Non apre il database (e' gia'
   * nell'elenco `withoutDatabase` di `DataStartupWiringTest`): legge i cataloghi dai provider delle app.
   */
  fun remoteCatalogs(): RemoteCatalogs
  /** F12.pampai.20a (B1) · La cassaforte della personalità per «Annulla» dalla card nel pop-up. Pigra come le conversazioni. */
  fun personality(): dagger.Lazy<PersonalityStore>
  /** F12.pampai.20b · I cambi di impostazione fatti da Aria, per «Annulla» e «Chiudi» dalla card nel pop-up. Pigri: aprono Room. */
  fun settingChanges(): dagger.Lazy<SettingChangeExecutor>
}
