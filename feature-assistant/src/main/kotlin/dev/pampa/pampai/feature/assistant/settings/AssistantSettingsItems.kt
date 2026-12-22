package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.pampa.pampai.feature.assistant.R
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.aiui.settings.FluidAiBrands
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsPart
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsActions
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsOptions
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsState
import dev.antigravity.fluidengine.aiui.settings.fluidAiSettingsSection
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.settings.SttMode
import dev.pampa.pampai.core.assistant.settings.TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.settings.TtsEngine
import dev.pampa.pampai.core.assistant.settings.TypingHaptics
import dev.pampa.pampai.feature.assistant.assist.AssistantRoleCard

fun ThinkingLevel.label(): String = when (this) {
  ThinkingLevel.LOW -> "Basso"
  ThinkingLevel.MEDIUM -> "Medio"
  ThinkingLevel.HIGH -> "Alto"
}

fun SttMode.label(): String = when (this) {
  SttMode.DUAL -> "Telefono e Whisper"
  SttMode.WHISPER -> "Whisper"
  SttMode.SYSTEM -> "Telefono"
}

fun TtsEngine.label(): String = when (this) {
  TtsEngine.SYSTEM -> "Voce del telefono"
  TtsEngine.GEMINI -> "Gemini"
  TtsEngine.GROQ_EN -> "Groq in inglese"
}

/**
 * Le parole di Aria nelle impostazioni dell'assistente: il default dell'engine, con il nome
 * dell'assistente e le frasi che dicono cosa fa PampAI (quali strumenti, cosa parte, cosa resta).
 */
internal val AriaAiStrings = FluidAiSettingsStrings(
  enabledTitle = "Usa Aria",
  enabledNeedsKey = "Verifica una chiave in «Chiavi e privacy» per attivare Aria.",
  enabledOn = "Aria può rispondere alle tue domande.",
  enabledOff = "Aria è spenta. Non invia richieste ai servizi.",
  keysTitle = "Servizi IA",
  keysDetail = "Basta un servizio. Apri la guida per ottenere la chiave, incollala e tocca «Verifica».",
  keyHowTo = "Guida",
  keySavedUnverified = "Chiave salvata, da verificare",
  orderTitle = "Priorità",
  orderDetail = "Sposta in alto il servizio che preferisci. La scelta fatta nella singola chat resta valida.",
  orderChat = "Risposte",
  orderStt = "Dettatura",
  orderFirst = "Prima scelta",
  orderBackup = "Scelta successiva, se disponibile",
  styleTitle = "Stile delle risposte",
  styleDetail = "Lo stile imposta i modelli per ogni compito. Puoi cambiarli singolarmente più sotto.",
  styleFastDetail = "Per domande brevi e comandi di tutti i giorni.",
  styleBalancedDetail = "Dedica più tempo alle domande difficili.",
  styleAccurateDetail = "Ragiona più a lungo. Con alcuni servizi può costare di più.",
  styleCustomDetail = "Hai scelto i modelli a mano. Scegli uno stile per sostituirli.",
  freeOnlyDetail = "Esclude i modelli a pagamento. I servizi gratuiti possono avere limiti di utilizzo.",
  tasksTitle = "Modelli per attività",
  tasksDetail = "Servizio principale · %1\$s. Tocca una voce per cambiare modello.",
  taskChat = "Risposte in chat",
  taskDeep = "Domande complesse e allegati",
  taskStt = "Trascrizione della voce",
  taskRouter = "Scelta degli strumenti",
  taskRouterHint = "Selezione degli strumenti e riassunti",
  serviceTitle = "Servizio principale",
  serviceDetail = "La dettatura segue il suo ordine. Una scelta esplicita nella chat ha la precedenza.",
  advancedTitle = "Altre opzioni",
  guideAgain = "Scelta guidata",
  guideAgainDetail = "Rispondi a tre domande per trovare uno stile.",
  modelSameAsChat = " · stesso modello usato per la chat",
  orPolicyDenyDetail = "Aria chiede a OpenRouter di escludere chi registra le richieste. Alcuni modelli gratuiti potrebbero non rispondere.",
  thinkingDetailAuto = "L’impegno e il supporto per le immagini si scelgono in «Modelli».",
  actionsDetail = "Permette ad Aria di agire sul telefono e nelle app collegate, per esempio creando eventi. I promemoria di PampAI funzionano sempre. Un'azione chiesta da un'altra app parte solo se la confermi.",
  failoverDetail = "La scelta esplicita di un modello nella chat ha la precedenza.",
  privacyNote = "Le chiavi restano cifrate sul telefono e vengono inviate solo ai rispettivi servizi. Per rispondere, il servizio scelto riceve la domanda, gli allegati e i dati letti dagli strumenti. Chat e ricordi restano sul telefono.",
  recentTitle = "Ultime richieste",
  recentDetail = "Questo elenco si svuota alla chiusura dell’app. Per lo storico apri «Consumi».",
)

@Composable
internal fun ariaKeyStrings(): FluidAiSettingsStrings {
  val paste = stringResource(R.string.key_paste)
  val replace = stringResource(R.string.key_replace)
  return remember(paste, replace) { AriaAiStrings.copy(keyPlaceholderNew = paste, keyPlaceholderKeep = replace) }
}

/** Cosa l'engine mostra della sezione Aria: tutto, tranne le righe che PampAI tiene nel suo gruppo «Voce». */
private val AriaAiOptions = FluidAiSettingsOptions(
  requireConsent = true,
  initiallyExpandFirstKey = false,
  // La lettura delle risposte e il microfono stanno nel gruppo «Voce», con il riconoscimento e il motore.
  speakReplies = false,
  microphone = false,
)

/** Lo stato delle impostazioni di Aria nei termini della sezione dell'engine (dati puri). */
internal fun AssistantSettingsUiState.toFluidAiState(): FluidAiSettingsState = FluidAiSettingsState(
  settings = settings,
  keys = keys,
  catalogues = catalogues,
  keyInfo = keyInfo,
  recent = recent,
  thinkingAuto = pampai.thinkingAuto,
  failoverEnabled = pampai.failoverEnabled,
)

/** I tocchi della sezione, legati ai metodi del ViewModel. */
internal fun AssistantSettingsViewModel.fluidAiActions(onRequestConsent: () -> Unit): FluidAiSettingsActions = FluidAiSettingsActions(
  saveAndVerify = ::saveAndVerify,
  removeKey = { removeKey(it) },
  setEnabled = { setEnabled(it) },
  setChatOrder = { setChatOrder(it) },
  setSttOrder = { setSttOrder(it) },
  setModel = { provider, tier, model -> setModel(provider, tier, model) },
  setSttModel = { provider, model -> setSttModel(provider, model) },
  setOpenRouterFallbacks = { setOpenRouterFallbacks(it) },
  setOpenRouterDataPolicy = { setOpenRouterDataPolicy(it) },
  refreshCatalogue = { refreshCatalogue(it) },
  setThinking = { setThinking(it) },
  setThinkingAuto = { setThinkingAuto(it) },
  setActionsEnabled = { setActionsEnabled(it) },
  setFailoverEnabled = { setFailoverEnabled(it) },
  onRequestConsent = onRequestConsent,
  // PA-05: gli stili di Aria (F9.12). Di serie sono vuoti nell'engine: senza questi due, toccare «Accurata» non cambiava niente.
  applyModelStyle = { applyModelStyle(it) },
  saveModelStyle = { saveModelStyle(it) },
)

/**
 * Le voci «Aria» delle impostazioni: la sezione dell'assistente dell'engine (interruttore, chiavi con
 * la guida, ordine dei servizi, modelli, preferenze, ultime richieste) e, negli slot, quello che e' di
 * PampAI: comandi rapidi, voce, permessi, azioni fidate e app collegate.
 *
 * Le chiavi degli item sono `aria-*` (`aria-keys-header`, `aria-models-header`...): [SettingsPage]
 * porta il chip `[[impostazioni:chiavi]]` all'intestazione giusta.
 */
internal fun LazyListScope.assistantSettingsItems(
  viewModel: AssistantSettingsViewModel,
  state: AssistantSettingsUiState,
  onOpenConsent: () -> Unit,
  page: SettingsPage = SettingsPage.AI,
  brands: FluidAiBrands = FluidAiBrands.None,
  strings: FluidAiSettingsStrings = AriaAiStrings,
  onOpenSection: (String) -> Unit = {},
  photoNotifications: PhotoNotificationsState? = null,
) {
  val parts = when (page) {
    SettingsPage.KEYS -> setOf(FluidAiSettingsPart.Keys, FluidAiSettingsPart.Privacy)
    SettingsPage.MODELS -> setOf(FluidAiSettingsPart.Models)
    SettingsPage.SERVICES -> setOf(FluidAiSettingsPart.Order)
    SettingsPage.POLICY -> setOf(FluidAiSettingsPart.Recent)
    SettingsPage.AI -> setOf(FluidAiSettingsPart.Enabled)
    else -> emptySet()
  }
  if (parts.isNotEmpty()) fluidAiSettingsSection(
    state = state.toFluidAiState(), actions = viewModel.fluidAiActions(onOpenConsent),
    strings = strings, options = AriaAiOptions.copy(actions = false),
    parts = parts, glass = true, keyPrefix = "aria", brands = brands,
  )
  when (page) {
    SettingsPage.TRANSCRIPTION -> transcriptionItems(state, viewModel, brands, onOpenSection)
    SettingsPage.PHOTO_EDIT -> photoEditItems(state, viewModel, photoNotifications, onOpenSection)
    SettingsPage.KEYS -> billingItems(state, viewModel)
    SettingsPage.POLICY -> if (state.recent.isEmpty()) item(key = "aria-recent-empty") {
      FluidListGroup(glass = true) {
        FluidListRow("Nessuna richiesta recente", "Qui vedrai le richieste di questa sessione. Per lo storico apri «Consumi».")
      }
    }
    SettingsPage.VOICE -> {
      item(key = "voice-input") { VoicePreferences(viewModel, state) }
      item(key = "voice-assistant-header") { FluidSectionHeader("Assistente del telefono") }
      item(key = "voice-assistant") { AssistantRoleCard() }
      item(key = "voice-shortcut") {
        FluidListGroup(glass = true) {
          FluidToggleRow(
            title = "Apri con la tastiera",
            subtitle = "Dal tasto di accensione, Aria aspetta che tu scriva invece di attivare il microfono.",
            checked = state.pampai.startInText,
            onCheckedChange = viewModel::setStartInText,
          )
        }
      }
    }
    SettingsPage.ACTIONS -> {
      item(key = "aria-actions-header") { FluidSectionHeader("Cosa può fare Aria") }
      item(key = "aria-actions") {
        FluidListGroup(glass = true) {
          FluidToggleRow(
            title = "Azioni di Aria", subtitle = AriaAiStrings.actionsDetail,
            checked = state.settings.actionsEnabled, onCheckedChange = viewModel::setActionsEnabled,
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Comandi rapidi",
            subtitle = "Esegui subito i comandi riconosciuti, anche senza internet.",
            checked = state.pampai.quickCommands, onCheckedChange = viewModel::setQuickCommands,
          )
          FollowUpsToggle(checked = state.pampai.followUps, onCheckedChange = viewModel::setFollowUps)
        }
      }
      item(key = "aria-actions-note") {
        FluidSectionFootnote(
          "Puoi saltare alcune conferme in «Azioni fidate». Chiamate, installazioni e cancellazioni richiedono sempre conferma.",
        )
      }
      item(key = "today-settings-header") { FluidSectionHeader("Schermata iniziale · Oggi") }
      item(key = "today-settings") { TodaySettingsGroup(state.pampai.todaySections, viewModel::setTodaySection) }
      item(key = "today-settings-note") { FluidSectionFootnote(TODAY_SETTINGS_FOOTNOTE) }
    }
    SettingsPage.PERMISSIONS -> item { PermissionsSection(state.pampai, viewModel::onAlertsDenied) }
    SettingsPage.TRUSTED -> item { TrustedActionsSection(viewModel, state) }
    SettingsPage.APPS -> item { ConnectedAppsSection(viewModel) }
    else -> Unit
  }
}

/** L'interruttore mostra l'effetto reale. Se c'è una scelta esplicita si può tornare ad Auto. */
@Composable
internal fun TypingHapticsRow(choice: TypingHaptics, onChoice: (TypingHaptics) -> Unit) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  FluidToggleRow(
    title = TYPING_HAPTICS_TITLE,
    subtitle = typingHapticsSubtitle(choice, reducedMotion),
    checked = choice.allowsTicks(reducedMotion),
    onCheckedChange = { on -> onChoice(if (on) TypingHaptics.On else TypingHaptics.Off) },
  )
  if (choice != TypingHaptics.Auto) {
    FluidListDivider()
    FluidListRow(
      title = "Segui il telefono",
      subtitle = "Ripristina la modalità automatica per la vibrazione.",
      onClick = { onChoice(TypingHaptics.Auto) },
      disclosure = false,
    )
  }
}

internal const val TYPING_HAPTICS_TITLE = "Vibrazione mentre scrive"

internal fun typingHapticsSubtitle(choice: TypingHaptics, reducedMotion: Boolean): String =
  when {
    choice == TypingHaptics.Auto && reducedMotion -> "Disattivata automaticamente perché «Riduci animazioni» è attivo."
    choice == TypingHaptics.Auto -> "Automatica. Un tocco leggero durante la risposta e le attese."
    else -> "Un tocco leggero durante la risposta e le attese."
  }

@Composable
private fun VoicePreferences(viewModel: AssistantSettingsViewModel, state: AssistantSettingsUiState) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSectionHeader("Parla ad Aria")
    FluidListGroup(glass = true) {
      RuntimePermissionRow(
        title = "Microfono",
        why = "Per fare domande a voce.",
        permissions = listOf(Manifest.permission.RECORD_AUDIO),
      )
      FluidListDivider()
      DictationPreference(state.pampai.sttMode, viewModel::setSttMode)
    }
    FluidSectionHeader("Risposte")
    FluidListGroup(glass = true) {
      FluidToggleRow(
        title = "Leggi le risposte",
        subtitle = "Dopo una domanda a voce, Aria legge la risposta ad alta voce.",
        checked = state.settings.speakReplies,
        onCheckedChange = viewModel::setSpeakReplies,
      )
      FluidListDivider()
      ReadingVoicePreference(state.pampai.ttsEngine, viewModel::setTtsEngine)
    }
    FluidListGroup(glass = true) { TypingHapticsRow(state.pampai.typingHaptics, viewModel::setTypingHaptics) }
  }
}

/** F12.pampai.6b3 (§ 3.7) · Il titolo e la riga dell'interruttore dei suggerimenti di seguito. */
internal const val FOLLOW_UPS_TITLE = "Suggerimenti dopo la risposta"
internal const val FOLLOW_UPS_DETAIL = "Quando c'è un passo utile, Aria propone due o tre domande per continuare."

/**
 * F12.pampai.6b3 (§ 3.7, DC-2) · «Suggerimenti dopo la risposta», nella pagina «Cosa può fare Aria» dopo «Comandi rapidi».
 * Si vede solo se i suggerimenti ci sono davvero ([available], cioe' `FollowUpPolicy.AVAILABLE`): sulla R36 un interruttore
 * che non fa niente non si mostra. Nella tappa 8 della `.6b3` (la R38, P-46) si vede.
 */
@Composable
internal fun FollowUpsToggle(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  available: Boolean = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.AVAILABLE,
) {
  if (!available) return
  FluidListDivider()
  FluidToggleRow(title = FOLLOW_UPS_TITLE, subtitle = FOLLOW_UPS_DETAIL, checked = checked, onCheckedChange = onCheckedChange)
}

/** F12.pampai.7b · Nota esplicativa sotto gli interruttori di «Oggi» nella schermata iniziale. */
internal const val TODAY_SETTINGS_FOOTNOTE =
  "«Oggi» legge direttamente dalle app collegate senza usare modelli IA e non compare mai su schermo bloccato o in chat temporanea. Calendario e Scuola sono spenti di serie perché mostrano dati personali all'apertura."

internal fun todayToggleTag(section: String): String = "today-toggle-$section"

/** F12.pampai.7b · Gruppo dei 4 interruttori «Oggi» nell'ordine canonico [TODAY_SECTIONS]. */
@Composable
internal fun TodaySettingsGroup(
  sections: Set<String>,
  onToggle: (String, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  FluidListGroup(modifier = modifier, glass = true) {
    TODAY_SECTIONS.forEachIndexed { index, section ->
      if (index > 0) FluidListDivider()
      val (title, subtitle) = todaySectionCopy(section)
      FluidToggleRow(
        title = title,
        subtitle = subtitle,
        checked = section in sections,
        onCheckedChange = { enabled -> onToggle(section, enabled) },
        modifier = Modifier.testTag(todayToggleTag(section)),
      )
    }
  }
}

private fun todaySectionCopy(section: String): Pair<String, String> = when (section) {
  "meteo" -> "Meteo" to "Condizioni attuali da Fluid Weather."
  "trasporti" -> "Trasporti" to "Prossimi passaggi da Fluid Transit."
  "calendario" -> "Calendario" to "Impegni di oggi sul telefono (richiede il permesso Calendario)."
  "scuola" -> "Scuola" to "Compiti e verifiche da ClasseViva (solo se collegata e consentita)."
  else -> section to ""
}
