package dev.pampa.pampai.feature.assistant.settings

import dev.antigravity.fluidengine.map.FluidMapLicenses
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.pampa.pampai.feature.assistant.theme.AriaBrand
import dev.pampa.pampai.feature.assistant.theme.modelBrand
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dev.pampa.pampai.feature.assistant.R
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.foundation.AppUpdater
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.fluidUpdateSection
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.feature.assistant.theme.PampaiBrand
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import javax.inject.Inject

/**
 * L'aggiornamento in-app: lo stesso manifest che il Pampa Store legge. L'`AppUpdater` vive nell'app e
 * arriva qui via Hilt; il `FluidUpdateController` dell'engine (3.0.1) traduce i suoi passi negli stati della
 * sezione «Aggiornamenti». Sta nel ViewModel e non in `rememberFluidUpdateController`: uno scaricamento
 * non si ferma uscendo dalla pagina e tornandoci, e la sezione dice ancora a che punto e' arrivato.
 */
@HiltViewModel
class AboutViewModel @Inject constructor(updater: AppUpdater, @ApplicationContext context: Context) : ViewModel() {
  val updates = FluidUpdateController(updater, viewModelScope, appVersion(context))
}

/** Routes contain no chat state; leaving a page never changes or submits the draft. */
internal enum class SettingsPage(val title: String) {
  HUB("Impostazioni"), AI("Stato di Aria"), KEYS("Chiavi e privacy"), OVERVIEW("Modelli"),
  TRANSCRIPTION("Trascrizione"), PHOTO_EDIT("Modifica delle foto"), MODELS("Modelli predefiniti"), SERVICES("Ordine dei servizi"), POLICY("Attività recente"), VOICE("Voce e assistente"),
  ACTIONS("App e azioni"), PERMISSIONS("Permessi"), TRUSTED("Azioni fidate"),
  APPS("App collegate"), APPEARANCE("Aspetto"), ABOUT("Informazioni");
  companion object {
    fun fromSection(section: String?): SettingsPage = when (section?.lowercase()) {
      "aria", "ai" -> AI
      "chiavi" -> KEYS
      "ordine", "servizi" -> SERVICES
      "modelli" -> OVERVIEW
      "trascrizione" -> TRANSCRIPTION
      "foto", "modifica-foto" -> PHOTO_EDIT
      "predefiniti" -> MODELS
      "riserva", "preferenze" -> POLICY
      "voce", "assistente" -> VOICE
      "azioni" -> ACTIONS
      "permessi" -> PERMISSIONS
      "fidate" -> TRUSTED
      "app", "collegate" -> APPS
      "aspetto" -> APPEARANCE
      "informazioni" -> ABOUT
      else -> HUB
    }
  }
}

@Composable
fun SettingsRoute(
  bottomInset: Dp,
  onOpenConsent: () -> Unit,
  onBack: (() -> Unit)? = null,
  onOpenUsage: () -> Unit = {},
  /** F12.pampai.20a · «La personalità di Aria». */
  onOpenPersonality: () -> Unit = {},
  /** F12.pampai.20b · «Cosa ho cambiato». */
  onOpenSettingChanges: () -> Unit = {},
  /** F12.pampai.20a · «Fonti e apprendimento» (le pagine che erano «Il tuo profilo»). */
  onOpenSources: () -> Unit = {},
  onOpenMemoryPage: (() -> Unit)? = null,
  onOpenReminders: (() -> Unit)? = null,
  onOpenAssistApps: (() -> Unit)? = null,
  section: String? = null,
  onOpenSection: (String) -> Unit = {},
  viewModel: AssistantSettingsViewModel = hiltViewModel(),
  about: AboutViewModel = hiltViewModel(),
  chat: ChatViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val page = SettingsPage.fromSection(section)
  val photoNotifications = if (page == SettingsPage.PHOTO_EDIT) rememberPhotoNotificationsState() else null
  val brands = rememberAriaAiBrands()
  val strings = if (page == SettingsPage.KEYS) ariaKeyStrings() else AriaAiStrings
  val hubChat = if (page.showsCurrentModel) chat.state.collectAsStateWithLifecycle().value else null
  val currentModel = hubChat?.let { modelSummary(state, it) }
  val packages = LocalContext.current.packageManager
  val photoAppInstalled = androidx.compose.runtime.remember(packages) { photoEditAppInstalled(packages) }
  val currentBrand = hubChat?.takeIf { state.verified.isNotEmpty() }?.let {
    it.selection.selected(it.conversation?.id)?.identity?.model?.let(::modelBrand)
  }
  SettingsPageContent(page, bottomInset, onBack, onOpenSection, onOpenUsage = onOpenUsage,
    onOpenPersonality = onOpenPersonality, onOpenSettingChanges = onOpenSettingChanges, onOpenSources = onOpenSources, onOpenMemoryPage = onOpenMemoryPage,
    onOpenReminders = onOpenReminders, onOpenAssistApps = onOpenAssistApps,
    currentModel = currentModel, currentBrand = currentBrand, state = state,
    // Un modello già scelto resta sempre raggiungibile, anche se l'app che lo usava non c'è più.
    photoEditAvailable = photoAppInstalled || state.pampai.photoEdit != null,
    content = {
      if (page == SettingsPage.OVERVIEW) item(key = "models-current") {
        ModelOverview(state, chat, onOpenSection)
      }
      assistantSettingsItems(viewModel, state, onOpenConsent, page, brands, strings, onOpenSection, photoNotifications)
      if ((page == SettingsPage.MODELS && state.verified.isEmpty()) ||
        (page == SettingsPage.SERVICES && state.verified.size < 2)) {
        item { FluidListGroup(glass = true) {
          FluidListRow(title = if (state.verified.isEmpty()) "Collega un servizio" else "Aggiungi un secondo servizio", subtitle = if (state.verified.isEmpty())
            "Verifica una chiave per iniziare." else "Con due servizi verificati puoi scegliere quale usare per primo.",
            onClick = { onOpenSection("chiavi") })
        } }
      }
      if (page == SettingsPage.APPEARANCE) fluidAppearanceSection(
        settings = state.engine, onSettingsChange = viewModel::setEngineSettings,
        brand = PampaiBrand, glass = true, keyPrefix = "section-aspetto")
      if (page == SettingsPage.ABOUT) {
        item { AboutGroup() }
        fluidUpdateSection(state = about.updates.state, onCheck = about.updates::check,
          onInstall = about.updates::install, lastCheckedAtMillis = about.updates.lastCheckedAtMillis, glass = true)
        fluidLicensesSection(licences = PampaiLicenses)
      }
    })
}

/** Shared by production routes and navigation fixtures, with independently scrolling category pages. */
@Composable
internal fun SettingsPageContent(
  page: SettingsPage, bottomInset: Dp = 0.dp, onBack: (() -> Unit)?,
  onOpenSection: (String) -> Unit, onOpenUsage: () -> Unit,
  onOpenPersonality: () -> Unit = {},
  /** F12.pampai.20b · «Cosa ho cambiato» sotto «Aria e tu». */
  onOpenSettingChanges: () -> Unit = {},
  onOpenSources: () -> Unit = {},
  onOpenMemoryPage: (() -> Unit)? = null,
  onOpenReminders: (() -> Unit)? = null,
  onOpenAssistApps: (() -> Unit)? = null,
  currentModel: String? = null,
  currentBrand: AriaBrand? = null,
  state: AssistantSettingsUiState? = null,
  photoEditAvailable: Boolean = true,
  content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {},
) {
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  val list = rememberLazyListState()
  var query by rememberSaveable { mutableStateOf("") }
  val hub = page == SettingsPage.HUB
  val open: (String) -> Unit = { key ->
    focus.clearFocus()
    keyboard?.hide()
    when (key) {
      "consumi" -> onOpenUsage()
      "personalita" -> onOpenPersonality()
      "cambi" -> onOpenSettingChanges()
      "fonti" -> onOpenSources()
      "ricordi" -> onOpenMemoryPage?.invoke()
      "promemoria" -> onOpenReminders?.invoke()
      "consensi" -> onOpenAssistApps?.invoke()
      else -> onOpenSection(key)
    }
  }
  val defaultsDetail = if (page == SettingsPage.TRANSCRIPTION) stringResource(R.string.stt_defaults) else null
  val links = androidx.compose.runtime.remember(
    defaultsDetail,
    currentModel, currentBrand, state?.settings, state?.catalogues, state?.verified, state?.pampai?.photoEdit, state?.keys,
    onOpenMemoryPage != null, onOpenReminders != null, onOpenAssistApps != null, photoEditAvailable,
  ) {
    val directory = settingsLinks(currentModel, state, onOpenMemoryPage != null, onOpenReminders != null, onOpenAssistApps != null, currentBrand,
      photoEditAvailable = photoEditAvailable)
    if (defaultsDetail == null) directory
    else directory + ("predefiniti" to directory.getValue("predefiniti").copy(summary = defaultsDetail))
  }
  FluidScreen(
    ambient = FluidAmbient(tone = FluidHeroTone.Primary),
    title = page.title, onBack = onBack, listState = list, extraBottomPadding = bottomInset, itemSpacing = 12.dp,
  ) {
    if (hub) {
      item(key = "find-settings") {
        FluidSearchField(
          query, onQueryChange = { query = it }, autoFocus = false,
          // F6b1, giro 2, punto 10 (N-10, cattura 126): al 200 % il segnaposto lungo diventava «Cerca nelle impostazi…».
          placeholder = settingsSearchPlaceholder(androidx.compose.ui.platform.LocalDensity.current.fontScale),
          onSearch = { focus.clearFocus(); keyboard?.hide() },
          modifier = Modifier.fillMaxWidth().testTag("settings-search"),
        )
      }
      settingsDirectory(links, query, open)
      item(key = "settings-ime") {
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars)))
      }
    } else {
      content()
      when (page) {
        SettingsPage.OVERVIEW -> {
          if (state?.verified?.isEmpty() != true) {
            settingsGroup("Configurazione", links, open, "predefiniti", "trascrizione", "foto", "servizi", "chiavi")
          } else settingsGroup("Configurazione", links, open, "trascrizione", "foto", "chiavi")
          settingsGroup("Utilizzo", links, open, "preferenze", "consumi")
        }
        SettingsPage.TRANSCRIPTION -> settingsGroup(null, links, open, "chiavi", "predefiniti")
        SettingsPage.AI -> settingsGroup(null, links, open, "chiavi", "modelli")
        SettingsPage.ACTIONS -> settingsGroup("Accessi", links, open, "permessi", "fidate", "app", "consensi")
        SettingsPage.PERMISSIONS -> settingsGroup("Microfono", links, open, "voce")
        SettingsPage.POLICY -> settingsGroup(null, links, open, "consumi")
        else -> Unit
      }
    }
  }
}

@Composable
private fun AboutGroup() {
  val context = LocalContext.current
  FluidListGroup(glass = true) {
    FluidListRow(title = "Versione", subtitle = "PampAI ${appVersion(context)}")
    FluidListDivider()
    FluidListRow(
      title = "Codice sorgente",
      subtitle = "github.com/Casual76/PampAI · GPL-3.0",
      onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Casual76/PampAI"))) } },
    )
  }
}

private fun appVersion(context: Context): String = runCatching {
  context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull() ?: "?"

/**
 * Verifica 1 (impostazioni, rilievo 5) · Le pagine con la riga «Modelli» che dice il modello attuale col suo logo: l'indice e
 * «Stato di Aria». Prima solo l'indice, e la stessa voce aveva due testi diversi.
 */
internal val SettingsPage.showsCurrentModel: Boolean get() = this == SettingsPage.HUB || this == SettingsPage.AI

/**
 * Verifica 1 (impostazioni, rilievo 1) · Le licenze della pagina Informazioni: quelle dell'engine più Lobe Icons, i loghi di
 * modelli e servizi (il testo intero MIT è in `assets/licenses/lobe-icons.txt`). F12.pampai.7a · Con la cartolina della
 * mappa anche quelle di `engine-map` (MapLibre Native, OpenStreetMap ODbL, OpenFreeMap, OpenMapTiles). Protocol Buffers
 * arriva con DataStore (`datastore-preferences-external-protobuf`): il testo intero BSD è in `assets/licenses/protobuf.txt`.
 */
internal val PampaiLicenses: List<FluidLicense> = FluidEngineLicenses + FluidMapLicenses + FluidLicense(
  name = "Lobe Icons",
  author = "LobeHub — Copyright 2023",
  licence = "MIT License",
  url = "https://github.com/lobehub/lobe-icons",
  role = "I loghi dei modelli e dei servizi. I marchi appartengono ai rispettivi titolari.",
) + FluidLicense(
  name = "Protocol Buffers",
  author = "Copyright 2008 Google Inc. All rights reserved.",
  licence = "BSD-3-Clause",
  url = "https://github.com/protocolbuffers/protobuf/blob/main/LICENSE",
  role = "Il formato con cui si salvano le impostazioni sul telefono.",
)

/**
 * Il segnaposto della ricerca nelle impostazioni: intero finche' ci sta, «Cerca» con i caratteri grandi. Dal 130 % in su
 * la frase intera non sta nel campo di un telefono stretto (360 dp) e finiva coi puntini (N-10).
 */
internal fun settingsSearchPlaceholder(fontScale: Float): String =
  if (fontScale >= 1.3f) "Cerca" else "Cerca nelle impostazioni"
