package dev.pampa.pampai.feature.assistant

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureDetailsContent
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.receipts.ClockReceipts
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.today.TodayTile
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.assist.FromAppsGroup
import dev.pampa.pampai.feature.assistant.assist.FromAppsScreen
import dev.pampa.pampai.feature.assistant.chat.AnswerEvidence
import dev.pampa.pampai.feature.assistant.chat.AriaAssistantStrings
import dev.pampa.pampai.feature.assistant.chat.ChatRoute
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.chat.TodayStrip
import dev.pampa.pampai.feature.assistant.chat.rememberChatBackdrops
import dev.pampa.pampai.feature.assistant.chat.withMeaning
import dev.pampa.pampai.feature.assistant.history.DrawerRowActions
import dev.pampa.pampai.feature.assistant.history.HistorySearch
import dev.pampa.pampai.feature.assistant.history.PhoneHistoryPage
import dev.pampa.pampai.feature.assistant.history.drawerHistory
import dev.pampa.pampai.feature.assistant.history.historyInTwoColumns
import dev.pampa.pampai.feature.assistant.memory.RemindersScreen
import dev.pampa.pampai.feature.assistant.onboarding.OnboardingRoute
import dev.pampa.pampai.feature.assistant.personality.PersonalityScreen
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.pampa.pampai.feature.assistant.assist.AssistAppItem
import dev.pampa.pampai.feature.assistant.assist.AssistAppsScreen
import dev.pampa.pampai.feature.assistant.chat.SHARE_TAG
import dev.pampa.pampai.feature.assistant.personality.PERSONALITY_DEFAULT_TAG
import dev.pampa.pampai.feature.assistant.session.PampaiSessionOverlay
import dev.pampa.pampai.feature.assistant.session.SessionActions
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionRig
import dev.pampa.pampai.feature.assistant.session.SessionWindowGeometry
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import dev.pampa.pampai.feature.assistant.settings.SettingsPage
import dev.pampa.pampai.feature.assistant.settings.SettingsPageContent
import dev.pampa.pampai.feature.assistant.settings.ariaKeyStrings
import dev.pampa.pampai.feature.assistant.settings.assistantSettingsItems
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
import dev.pampa.pampai.feature.assistant.usage.UsagePeriod
import dev.pampa.pampai.feature.assistant.usage.UsageScreen
import dev.pampa.pampai.feature.assistant.usage.UsageSummary
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le schermate toccate dai ritocchi della revisione del 21/12, in cinque versioni: chiaro, scuro, 360 dp, tablet, testo al
 * 200 %. Girano solo con `-Pscreenshots` e scrivono in SCREENSHOT_DIR. Nomi e dati inventati.
 */
abstract class RitocchiScenes(private val variant: String, private val dark: Boolean = false, private val scale: Float = 1f) {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()
  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val context get() = ApplicationProvider.getApplicationContext<Context>()
  private val now = System.currentTimeMillis()
  private val day = 86_400_000L
  @After fun tearDown() = scope.cancel()

  private fun show(live: Boolean = false, content: @Composable () -> Unit) {
    if (live) rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, scale), LocalAnswerSourceOpener provides FakeSourceOpener(),
        ) { SessionModalRoot(1L) { content() } }
      }
    }
    settle(live)
  }
  private fun settle(live: Boolean = false) {
    if (live) repeat(15) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(100) }
    rule.waitForIdle()
  }
  private fun shot(name: String) = rule.onRoot().captureRoboImage(File(out, "$name-$variant.png").absolutePath)

  // ---- chat
  private fun chat(f: ChatVmFixture) = show(live = true) {
    ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
  }
  private fun fixture(status: MessageStatus, kind: FailureKind? = null) = ChatVmFixture(context, verifiedForLayout = true).also {
    it.aiSettings.value = it.aiSettings.value.copy(enabled = true)
    it.messages.value = listOf(ChatVmFixture.question(1, "Domani vado in treno, che mi consigli?"), ChatVmFixture.answer(2, 1, "", status = status, failureKind = kind))
  }

  @Test fun limite() {
    val f = fixture(MessageStatus.STREAMING)
    f.runtimeState.value = AssistantState.WaitingRateLimit("Domani vado in treno, che mi consigli?", ProviderId.OPENROUTER, 75)
    chat(f); shot("limite")
  }
  @Test fun erroreModello() { chat(fixture(MessageStatus.FAILED, FailureKind.MODEL_UNAVAILABLE)); shot("errore-modello") }
  private fun empty(name: String, keys: Boolean, on: Boolean) {
    val f = ChatVmFixture(context, conversationId = null, verifiedForLayout = keys)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = on)
    chat(f); shot(name)
  }
  @Test fun vuotaSenzaChiavi() = empty("vuota-senza-chiavi", keys = false, on = true)
  @Test fun vuotaSpenta() = empty("vuota-spenta", keys = true, on = false)
  @Test fun vuota() = empty("vuota", keys = true, on = true)
  @Test fun dettagli() {
    show {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
        FluidFailureDetailsContent(FluidFailureReport(kind = FailureKind.RATE_LIMITED, provider = ProviderId.OPENROUTER, model = "modello/di-prova",
          httpCode = 429, providerMessage = "Rate limit exceeded: free-models-per-day").withMeaning(), AriaAssistantStrings)
      }
    }
    shot("dettagli")
  }

  // ---- schede
  private fun bus(readAt: Long) = ToolReceipt("op-bus", "bus_prossimi_passaggi", "esito", ToolResultDetails(ToolOutcome.COMPLETED, sources = listOf(ToolSourceRef("app")),
    card = ToolCard("bus", "departures", 1, Json.parseToJsonElement(
      """{"stopName":"Fermata di prova","departures":[{"line":"23","destination":"Capolinea A","minutes":0,"source":"live","delayMinutes":3,"lineColor":"#1565C0"},{"line":"14","destination":"Capolinea B","minutes":6,"source":"scheduled","lineColor":"#FFEB3B"}]}""").jsonObject)),
    updatedAtMillis = readAt)
  private fun evidence(name: String, receipt: ToolReceipt) {
    show { Column(Modifier.padding(16.dp)) { AnswerEvidence(listOf(receipt), AnswerSourceSet()) } }
    shot(name)
  }
  @Test fun busAdesso() = evidence("bus-adesso", bus(now))
  @Test fun busIeri() = evidence("bus-ieri", bus(now - 26 * 3_600_000L))
  @Test fun timer() {
    val out = ClockReceipts.timer(600, "Pasta")
    evidence("timer", ToolReceipt("op-timer", "timer_crea", out.text, requireNotNull(out.result), now, isWrite = true))
  }

  private val tiles = listOf(
    TodayTile("meteo", SmartCard.WeatherNow("Città di prova", "Sereno", "clear", 14.0, "09:00", rainProbability = 20), null, "Meteo", "Meteo", null),
    TodayTile("trasporti", SmartCard.BusDepartures("Fermata di prova", listOf(
      SmartCard.BusDepartures.Departure("23", "Capolinea A", 0, source = "live", lineColor = "#1565C0"),
      SmartCard.BusDepartures.Departure("14", "Capolinea B", 7, source = "scheduled", lineColor = "#FFEB3B"))), null, "Trasporti", "Bus", null),
    TodayTile("calendario", SmartCard.CalendarDay("2026-12-21", listOf(
      SmartCard.CalendarDay.Event("Riunione", time = "10:00", endTime = "11:00"), SmartCard.CalendarDay.Event("Dentista", time = "15:30"))), null, "Calendario", "Calendario", null))
  private fun today(name: String, count: Int) {
    show { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) { TodayStrip(TodaySnapshot(tiles.take(count), now), {}) } }
    shot(name)
  }
  @Test fun oggiUna() = today("oggi-una", 1)
  @Test fun oggiDue() = today("oggi-due", 2)
  @Test fun oggiTre() = today("oggi-tre", 3)

  /** Il pop-up di Aria senza un modello scelto. */
  @Test fun popup() {
    val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val rig = SessionRig(main)
      val selection = rig.controller.modelSelection
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      rig.controller.onShow(startVoice = false)
      show(live = true) {
        val size = LocalWindowInfo.current.containerSize
        PampaiSessionOverlay(rig.controller, SessionActions(hide = {}, expand = {}, openAssistSettings = {}, chip = {}),
          testWindow = SessionWindowGeometry(0, 0, size.width, size.height, size.width, size.height, imeBottom = 0))
      }
      shot("popup")
    } finally {
      main.cancel()
    }
  }

  // ---- «Condividi» e «App che usano PampAI»
  @Test fun condividi() {
    val f = fixture(MessageStatus.DONE)
    f.messages.value = listOf(ChatVmFixture.question(1, "Come si fa la carbonara?"), ChatVmFixture.answer(2, 1, "Con uova, guanciale e pecorino."))
    chat(f)
    rule.onNodeWithText("Con uova", substring = true, useUnmergedTree = true).performClick()
    settle(live = true)
    rule.onNodeWithTag(SHARE_TAG, useUnmergedTree = true).performClick()
    settle(live = true)
    shot("condividi")
  }
  private fun apps(name: String, consent: AiAssistConsentState) {
    show {
      AssistAppsScreen(
        apps = listOf(
          AssistAppItem("app.di.prova", "App di prova", installed = true, appConsent = consent, pageConsent = AiAssistConsentState.Allowed,
            fileConsent = AiAssistConsentState.NotAsked, supportsPage = true, supportsFile = true, fileHostReady = true, historyCount = 3),
          AssistAppItem("app.altra", "Altra app", installed = true),
          AssistAppItem("app.assente", "App assente", installed = false, appConsent = AiAssistConsentState.Allowed),
        ),
        onBack = {}, onSetAppConsent = { _, _ -> }, onSetBlocked = { _, _ -> }, onSetPageConsent = { _, _ -> }, onSetFileConsent = { _, _ -> },
        onSetMemoryProposalAllowed = { _, _ -> }, onClearHistory = {}, onForgetMemories = {}, onForgetApp = {}, initialExpanded = "app.di.prova",
      )
    }
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag("assist-app-allow-app.di.prova"))
    settle()
    shot(name)
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToKey("app-card-app.assente")
    settle()
    shot("$name-fondo")
  }
  @Test fun appConsentita() = apps("app-consenti", AiAssistConsentState.Allowed)
  @Test fun appNegata() = apps("app-nega", AiAssistConsentState.Denied)
  @Test fun azioni() = settings("azioni", SettingsPage.ACTIONS)

  // ---- conversazioni
  private val chats = listOf(
    "Piano della giornata con gli orari dei treni" to now - 60_000, "Ricetta della carbonara" to now - 3 * 3_600_000, "Contratto di affitto" to now - day,
    "Verifica di storia: Rivoluzione francese" to now - 5 * day, "Allenamento a casa" to now - 9 * day, "Viaggio a Lisbona" to now - 70 * day,
  ).mapIndexed { i, (t, at) -> Conversation(i + 1L, t, at, at, null, "app", pinned = i == 3, loadedGroups = emptyList(), autoTitled = true) }
  private fun history(name: String, query: String, results: HistorySearch) {
    show {
      val cards = historyInTwoColumns(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)
      PhoneHistoryPage(query, {}, onBack = {}, onNewChat = {}, menu = { emptyList() }) {
        drawerHistory(chats, 2L, query, results, DrawerRowActions({}, {}, {}, {}), cards = cards, showDeleteAll = false)
      }
    }
    shot(name)
  }
  private val hits = listOf(SearchHit(6L, "Viaggio a Lisbona", 11L, MessageRole.ASSISTANT, "il viaggio dura tre ore", now, listOf(3..8)))
  @Test fun cronologia() = history("cronologia", "", HistorySearch())
  @Test fun ricerca() = history("ricerca-altra-lettera", "viagg", HistorySearch("viag", hits))
  @Test fun ricercaErrore() = history("ricerca-errore", "viagg", HistorySearch("viagg", failed = true))

  // ---- «Dalle app», personalità, consumi, promemoria
  @Test fun dalleApp() {
    fun entry(i: Int, answer: String) = AiAssistHistoryEntry(requestId = "r$i", app = "app.di.prova", appName = "App di prova", atMillis = now - i * 3_600_000L,
      kind = "answer", style = null, question = "Riassumi questa pagina", inputChars = 120, pageTitle = "Riunione di giovedì", answer = answer, receipts = emptyList(), outcome = "done")
    show {
      FromAppsScreen(groups = listOf(FromAppsGroup("app.di.prova", "App di prova", null, listOf(
        entry(1, "**Riassunto**\n\n- La riunione è *giovedì* alle 15\n- Porta il `report`\n\n| Ora | Cosa |\n|---|---|\n| 15 | Riunione |"),
        entry(2, "La pagina chiede una conferma entro venerdì.")))), diagnostics = emptyList(), onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> },
        onDeleteEntry = {}, onDeleteApp = {}, onClearAll = {}, search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {})
    }
    shot("dalle-app")
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag("from-apps-delete-r1"))
    rule.onNodeWithTag("from-apps-delete-r1").performClick()
    settle()
    shot("dalle-app-conferma")
  }
  @Test fun personalita() {
    val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
    runBlocking { store.ensureLoaded() }
    val loaded = store.state.value
    show { PersonalityScreen(state = loaded, onBack = {}, onSave = {}, onRestoreDefault = {}, onRestoreVersion = {}) }
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasSetTextAction())
    rule.onNode(hasSetTextAction()).performTextReplacement("Ti do del tu e scherzo un po'.")
    settle()
    rule.onNodeWithContentDescription("Indietro").performClick()
    settle()
    shot("personalita-domanda")
  }
  private fun personality(name: String, saving: Boolean, act: () -> Unit) {
    val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
    runBlocking { store.applyUserEdit("Una versione salvata.", now) }
    val text = "Ti do del tu e scherzo un po'."
    val saved = store.state.value
    show { PersonalityScreen(state = saved, onBack = {}, onSave = {}, onRestoreDefault = {}, onRestoreVersion = {}, saving = text.takeIf { saving }) }
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasSetTextAction())
    rule.onNode(hasSetTextAction()).performTextReplacement(text)
    settle()
    act()
    settle()
    shot(name)
  }
  @Test fun personalitaSalvataggioLento() = personality("personalita-sto-salvando", saving = true) {
    rule.onNodeWithContentDescription("Indietro").performClick()
    settle()
    rule.mainClock.advanceTimeBy(1_500)
  }
  @Test fun personalitaOriginaleConBozza() = personality("personalita-originale-con-bozza", saving = false) {
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag(PERSONALITY_DEFAULT_TAG))
    rule.onNodeWithTag(PERSONALITY_DEFAULT_TAG).performClick()
  }
  private fun usage(name: String, summary: UsageSummary, ready: Boolean, failed: Boolean = false) {
    show { UsageScreen(summary = summary, ready = ready, period = UsagePeriod.DAY, onPeriod = {}, onSetDailyCap = {}, onClear = {}, onBack = {}, failed = failed, capFailed = failed) }
    shot(name)
  }
  @Test fun consumiCaricamento() = usage("consumi-caricamento", UsageSummary(), false)
  @Test fun consumiErrore() = usage("consumi-errore", UsageSummary(), ready = false, failed = true)
  @Test fun consumi() = usage("consumi", UsageSummary(requests = 38, tokens = 125_400, costUsd = 0.12, series = listOf(0f, 4f, 9f, 3f, 12f, 6f), seriesLabel = "token per ora"), true)
  @Test fun promemoria() {
    show { RemindersScreen(listOf(ReminderEntity(id = 1L, text = "Chiamare l'idraulico per il preventivo", atMillis = now + 3_600_000),
      ReminderEntity(id = 2L, text = "Bolletta della luce", atMillis = now + 3 * day)), {}, {}) }
    shot("promemoria")
  }

  // ---- primo avvio e impostazioni
  private class PlainCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:")
  }
  private fun settingsModel(verified: Boolean): AssistantSettingsViewModel = runBlocking {
    val dir = tmp.newFolder()
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), PlainCipher())
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    val verifier = mockk<AiKeyVerifier>(relaxed = true)
    every { verifier.keyInfo } returns MutableStateFlow(emptyMap())
    if (verified) { keys.set(ProviderId.GROQ, "chiave-di-prova"); keys.markVerified(ProviderId.GROQ, 1_766_000_000_000L) }
    val pampai = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampai.settings } returns MutableStateFlow(PampaiSettings())
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    AssistantSettingsViewModel(settings, keys, verifier, ModelCatalogStore(File(dir, "models")), AiDiagnosticsLog(), pampai, RegistryHolder(), mockk(relaxed = true), engine)
  }
  @Test fun avvio() {
    val vm = settingsModel(verified = true)
    show { OnboardingRoute(onDone = {}, viewModel = vm) }
    rule.waitUntil(30_000) { shadowOf(Looper.getMainLooper()).idle(); vm.state.value.verified.isNotEmpty() }
    settle(); shot("avvio-1-ciao")
    fun next(label: String, name: String) {
      rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText(label))
      settle()
      rule.onNodeWithText(label).performClick()
      settle(); shot(name)
    }
    next("Iniziamo", "avvio-2-chiavi")
    next("Continua", "avvio-3-consenso")
    rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText("Cosa non fa", ignoreCase = true))
    settle(); shot("avvio-3-consenso-meta")
    next("Ho capito, accendi Aria", "avvio-4-voce")
  }
  private fun settings(name: String, page: SettingsPage) {
    val vm = settingsModel(verified = false)
    show {
      val state = vm.state.collectAsState().value
      val brands = rememberAriaAiBrands()
      val strings = ariaKeyStrings()
      SettingsPageContent(page, onBack = {}, onOpenSection = {}, onOpenUsage = {}, state = state) {
        assistantSettingsItems(vm, state, onOpenConsent = {}, page = page, brands = brands, strings = strings, onOpenSection = {})
      }
    }
    repeat(5) { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    shot(name)
  }
  @Test fun foto() = settings("foto-senza-chiavi", SettingsPage.PHOTO_EDIT)
  @Test fun trascrizione() = settings("trascrizione-senza-chiavi", SettingsPage.TRANSCRIPTION)
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class RitocchiChiaroScreenshots : RitocchiScenes("chiaro")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class RitocchiScuroScreenshots : RitocchiScenes("scuro", dark = true)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xxhdpi")
class RitocchiStrettoScreenshots : RitocchiScenes("360")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class RitocchiGrandeScreenshots : RitocchiScenes("200", scale = 2f)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w1280dp-h800dp-land-xhdpi")
class RitocchiTabletScreenshots : RitocchiScenes("tablet")
