package dev.pampa.pampai.feature.assistant.chat

import android.app.KeyguardManager
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestrator
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.settings.DEFAULT_TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.today.TodayBriefing
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.today.TodayTile
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import dev.pampa.pampai.feature.assistant.settings.TODAY_SETTINGS_FOOTNOTE
import dev.pampa.pampai.feature.assistant.settings.TodaySettingsGroup
import dev.pampa.pampai.feature.assistant.settings.searchSettings
import dev.pampa.pampai.feature.assistant.settings.settingsLinks
import dev.pampa.pampai.feature.assistant.settings.todayToggleTag
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7b (Tappa 3) · Striscia «Oggi» in [ChatEmptyPage] + interruttori Impostazioni «Oggi»:
 * - default (`meteo`, `trasporti`), mai `calendario` ne' `scuola` finche' spenti;
 * - impostazioni «Oggi» + persistenza [PampaiSettingsStore] + ricerca [SettingsDirectory];
 * - `locked = true` e `temporary = true`: nascosta, 0 chiamate, nessuna corsa stale su `load` in volo;
 * - tocco e TalkBack su albero unito (`useUnmergedTree = false`) con `CustomAccessibilityAction`;
 * - layout al 200% (impilamento verticale senza sovrapposizioni), tablet (`w840dp`), movimento ridotto,
 *   e `EmptyGreeting` che non spinge «Oggi» fuori schermo;
 * - zero chiamate a `AiOrchestrator` / `ProviderFactory`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class TodayStripTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

  private val weatherTile = TodayTile(
    section = "meteo",
    card = SmartCard.WeatherNow(
      place = "Firenze",
      condition = "Sereno",
      conditionCode = "clear",
      temperatureC = 14.0,
      observedAt = "09:00",
      rainProbability = 20,
    ),
    appPackage = "dev.pampa.fluidweather",
    appLabel = "Fluid Weather",
    openPrompt = "Com'è il meteo oggi?",
    openUri = "fluidweather://open/home?placeId=gps",
  )

  private val busTile = TodayTile(
    section = "trasporti",
    card = SmartCard.BusDepartures(
      stopName = "Stazione SMN",
      departures = listOf(
        SmartCard.BusDepartures.Departure("23", "Sorgane", 0, source = "live", lineColor = "#1565C0"),
        SmartCard.BusDepartures.Departure("14", "Careggi", 7, source = "scheduled", lineColor = "#FFEB3B"),
      ),
    ),
    appPackage = "dev.antigravity.fluidtransit",
    appLabel = "Fluid Transit",
    openPrompt = "Quando passa il prossimo autobus?",
    openUri = "fluidtransit://stop/a1b2c3d4",
  )

  private val calendarTile = TodayTile(
    section = "calendario",
    card = SmartCard.CalendarDay(
      date = "2026-12-21",
      events = listOf(
        SmartCard.CalendarDay.Event("Riunione", time = "10:00", endTime = "11:00", place = "Studio"),
        SmartCard.CalendarDay.Event("Dentista", time = "15:30"),
      ),
    ),
    appPackage = null,
    appLabel = "Calendario",
    openPrompt = "Che impegni ho oggi?",
    openUri = null,
  )

  private val schoolTile = TodayTile(
    section = "scuola",
    card = SmartCard.SchoolAgenda(
      date = "2026-12-22",
      items = listOf(
        SmartCard.SchoolAgenda.Item("Esercizi pag. 42", kind = "homework", subject = "Matematica"),
        SmartCard.SchoolAgenda.Item("Verifica storia", kind = "test", subject = "Storia"),
      ),
    ),
    appPackage = "dev.antigravity.classevivaexpressive",
    appLabel = "ClasseViva",
    openPrompt = "Che compiti ho per domani?",
    openUri = null,
  )

  private val fullSnapshot = TodaySnapshot(
    tiles = listOf(weatherTile, busTile, calendarTile, schoolTile),
    loadedAtMillis = System.currentTimeMillis(),
  )

  private val readOnlyHost = object : RemoteToolHost<PampaiToolContext> {
    override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? =
      ToolOutput.error("sola lettura")
    override fun language(ctx: PampaiToolContext): String = ctx.language
    override fun actionsEnabled(ctx: PampaiToolContext): Boolean = ctx.actionsEnabled
  }

  private fun remoteSet(
    pkg: String,
    domain: String,
    label: String,
    toolName: String,
    schema: JsonObject = Schema.obj(emptyMap()),
    card: ToolCard,
  ): RemoteToolSet<PampaiToolContext> {
    val bridge = object : BridgeCalls {
      override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? = null
      override suspend fun status(authority: String, jobId: String): RemoteResult = error("no jobs")
      override suspend fun cancel(authority: String, jobId: String) = Unit
      override fun readPart(part: RemotePart): ByteArray? = null
      override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult =
        RemoteResult.Done("ok", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = card))
    }
    val catalog = RemoteCatalog(
      protocol = 2,
      authority = "$pkg.ai.tools",
      packageName = pkg,
      appId = pkg,
      domain = domain,
      appLabel = label,
      appVersion = "1.0",
      hint = null,
      vocabulary = emptyList(),
      categories = emptyList(),
      groups = listOf(RemoteGroupInfo("g", "g", "g", null, null, true, false)),
      tools = listOf(RemoteToolInfo(toolName, "g", toolName, schema, false, false, false)),
    )
    return RemoteToolSet.of(bridge, catalog, readOnlyHost)
  }

  private fun pumpMainUntil(timeoutMillis: Long = 10_000L, condition: () -> Boolean) {
    rule.waitUntil(timeoutMillis) {
      shadowOf(Looper.getMainLooper()).idle()
      condition()
    }
  }

  // ── 1. Default (meteo + trasporti): mai calendario ne' scuola finche' spenti ──

  @Test
  fun defaultSectionsShowOnlyWeatherAndBusNeverCalendarOrSchool() {
    val weatherCard = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":14.0,"observedAt":"09:00","rainProbability":20}"""),
      open = "fluidweather://open/home?placeId=gps",
    )
    val busCard = ToolCard(
      "bus", "departures", 1,
      obj("""{"stopName":"Stazione SMN","departures":[{"line":"23","destination":"Sorgane","minutes":4,"source":"live","lineColor":"#1565C0"}]}"""),
      open = "fluidtransit://stop/a1b2c3d4",
    )
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", card = weatherCard),
      remoteSet(
        "dev.antigravity.fluidtransit",
        "bus",
        "Fluid Transit",
        "prossimi_passaggi",
        schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))),
        card = busCard,
      ),
    ))
    val pampaiStore = mockk<PampaiSettingsStore>(relaxed = true)
    val settingsFlow = MutableStateFlow(PampaiSettings(todaySections = DEFAULT_TODAY_SECTIONS))
    every { pampaiStore.settings } returns settingsFlow
    coEvery { pampaiStore.current() } answers { settingsFlow.value }

    // ResearchForeground esplode se venisse mai toccato con le sezioni di serie!
    val realBriefing = TodayBriefing(
      context = context,
      pampaiSettings = pampaiStore,
      registryHolder = registry,
      researchForeground = dagger.Lazy<ResearchForeground> { error("scuola non deve essere toccata di serie") },
    )
    val fixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = realBriefing,
      registryHolder = registry,
      pampaiStoreOverride = pampaiStore,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by fixture.vm.state.collectAsState()
        LazyColumn(Modifier.fillMaxSize()) {
          item { ChatEmptyPage(fixture.vm, state, onSuggestion = {}) }
        }
      }
    }
    pumpMainUntil { fixture.vm.today.value.tiles.size == 2 }
    rule.waitForIdle()

    rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Oggi", ignoreCase = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(todayTileTag("meteo"), useUnmergedTree = false).assertExists()
    rule.onNodeWithTag(todayTileTag("trasporti"), useUnmergedTree = false).assertExists()
    rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = true).assertDoesNotExist()
  }

  // ── 2. Impostazioni «Oggi»: 4 interruttori, persistenza + opt-in + ricerca SettingsDirectory ──

  @Test
  fun todaySettingsGroupPersistsOptInShowsTilesAndSearchFindsActions() {
    val realStore = PampaiSettingsStore(context)
    runBlocking { realStore.setTodaySections(null) }
    try {
      val aiStore = mockk<AiSettingsStore>(relaxed = true).also {
        every { it.settings } returns MutableStateFlow(AiSettings())
      }
      val keyStore = mockk<AiKeyStore>(relaxed = true).also {
        every { it.states } returns MutableStateFlow(emptyMap())
      }
      val catalogs = mockk<ModelCatalogStore>(relaxed = true).also {
        every { it.catalogues } returns MutableStateFlow(emptyMap())
      }
      val verifier = mockk<AiKeyVerifier>(relaxed = true).also {
        every { it.keyInfo } returns MutableStateFlow(emptyMap())
      }
      val remoteCatalogs = mockk<RemoteCatalogs>(relaxed = true).also {
        every { it.state } returns MutableStateFlow(emptyList())
        every { it.isRefreshing } returns MutableStateFlow(false)
      }
      val engineStore = mockk<EngineSettingsStore>(relaxed = true).also {
        every { it.settings } returns MutableStateFlow(EngineSettings())
      }
      val settingsVm = AssistantSettingsViewModel(
        settingsStore = aiStore,
        keyStore = keyStore,
        verifier = verifier,
        catalogs = catalogs,
        diagnostics = AiDiagnosticsLog(),
        pampaiStore = realStore,
        registryHolder = RegistryHolder(),
        remoteCatalogs = remoteCatalogs,
        engineStore = engineStore,
      )

      val dynamicBriefing = mockk<TodayBriefing>()
      coEvery { dynamicBriefing.load(any(), any(), any()) } coAnswers {
        val sections = realStore.current().todaySections
        val tiles = buildList {
          if ("meteo" in sections) add(weatherTile)
          if ("trasporti" in sections) add(busTile)
          if ("calendario" in sections) add(calendarTile)
          if ("scuola" in sections) add(schoolTile)
        }
        TodaySnapshot(tiles, loadedAtMillis = 1_700_000_000_000L)
      }
      val chatFixture = ChatVmFixture(
        context = context,
        conversationId = null,
        todayBriefing = dynamicBriefing,
        pampaiStoreOverride = realStore,
      ) { repo ->
        every { repo.observeConversations() } returns MutableStateFlow(emptyList())
      }

      rule.setContent {
        PampaiTheme(EngineSettings()) {
          val settingsState by settingsVm.state.collectAsState()
          val chatState by chatFixture.vm.state.collectAsState()
          LazyColumn(Modifier.fillMaxSize()) {
            item {
              Column {
                TodaySettingsGroup(settingsState.pampai.todaySections, settingsVm::setTodaySection)
                FluidSectionFootnote(TODAY_SETTINGS_FOOTNOTE)
              }
            }
            item { ChatEmptyPage(chatFixture.vm, chatState, onSuggestion = {}) }
          }
        }
      }
      pumpMainUntil { chatFixture.vm.today.value.tiles.map { it.section } == listOf("meteo", "trasporti") }
      rule.waitForIdle()

      // Stato iniziale: meteo e trasporti accesi, calendario e scuola spenti
      rule.onNodeWithTag(todayToggleTag("meteo")).assertIsOn()
      rule.onNodeWithTag(todayToggleTag("trasporti")).assertIsOn()
      rule.onNodeWithTag(todayToggleTag("calendario")).assertIsOff()
      rule.onNodeWithTag(todayToggleTag("scuola")).assertIsOff()
      assertTrue("nota esplicativa di Oggi presente", TODAY_SETTINGS_FOOTNOTE.contains("Calendario") && TODAY_SETTINGS_FOOTNOTE.contains("Scuola"))
      rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = true).assertDoesNotExist()
      rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = true).assertDoesNotExist()

      // Accendi calendario e scuola tramite UI -> persistono in DataStore e fanno comparire le tessere
      rule.onNodeWithTag(todayToggleTag("calendario")).performClick()
      rule.onNodeWithTag(todayToggleTag("scuola")).performClick()
      pumpMainUntil {
        runBlocking { realStore.current().todaySections } == TODAY_SECTIONS.toSet() &&
          chatFixture.vm.today.value.tiles.map { it.section } == TODAY_SECTIONS
      }
      rule.waitForIdle()

      rule.onNodeWithTag(todayToggleTag("calendario")).assertIsOn()
      rule.onNodeWithTag(todayToggleTag("scuola")).assertIsOn()
      rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = true).assertExists()
      rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = true).assertExists()

      // Sezione non valida ignorata
      val invalidJob = settingsVm.setTodaySection("sconosciuta", true)
      pumpMainUntil { invalidJob.isCompleted }
      assertEquals(TODAY_SECTIONS.toSet(), runBlocking { realStore.current().todaySections })

      // Verifica cablaggio nella pagina SettingsPage.ACTIONS
      val itemsSource = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt").readText()
      val actionsSection = itemsSource.substringAfter("SettingsPage.ACTIONS ->").substringBefore("SettingsPage.PERMISSIONS")
      assertTrue("today-settings-header presente in ACTIONS", "today-settings-header" in actionsSection)
      assertTrue("TodaySettingsGroup presente in ACTIONS", "TodaySettingsGroup(" in actionsSection)
      assertTrue("today-settings-note presente in ACTIONS", "today-settings-note" in actionsSection)

      // Ricerca in SettingsDirectory trova «azioni» per tutte le parole di «Oggi»
      val links = settingsLinks(null, null, hasMemories = false, hasReminders = false, hasAssistApps = false)
      listOf("oggi", "schermata iniziale", "meteo", "trasporti", "calendario", "scuola").forEach { query ->
        assertTrue(
          "cercando «$query» deve comparire la sezione «azioni»",
          searchSettings(links.values, query).any { it.section == "azioni" },
        )
      }
    } finally {
      runBlocking { realStore.setTodaySections(null) }
    }
  }

  // ── 3. Sicurezza: locked = true, temporary = true, 0 chiamate e corsa in volo ──

  @Test
  fun lockedAndTemporaryHideStripMakeZeroCallsAndPreventStaleInFlightRace() {
    val km = context.getSystemService(KeyguardManager::class.java)
    val lockedBriefing = mockk<TodayBriefing>()
    coEvery { lockedBriefing.load(any(), any(), any()) } returns fullSnapshot

    // A. locked = true -> striscia nascosta e 0 chiamate a TodayBriefing.load
    // B. temporary = true -> striscia nascosta e 0 chiamate a TodayBriefing.load (anche via UI ChatEmptyPage)
    val tempBriefing = mockk<TodayBriefing>()
    coEvery { tempBriefing.load(any(), any(), any()) } returns fullSnapshot
    val tempFixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = tempBriefing,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }
    tempFixture.vm.newTemporaryConversation()
    val showTempPage = androidx.compose.runtime.mutableStateOf(false)

    shadowOf(km).setIsDeviceLocked(true)
    try {
      val lockedFixture = ChatVmFixture(
        context = context,
        conversationId = null,
        todayBriefing = lockedBriefing,
      ) { repo ->
        every { repo.observeConversations() } returns MutableStateFlow(emptyList())
      }
      rule.setContent {
        PampaiTheme(EngineSettings()) {
          val isTemp = showTempPage.value
          val activeVm = if (isTemp) tempFixture.vm else lockedFixture.vm
          val state by activeVm.state.collectAsState()
          LazyColumn(Modifier.fillMaxSize()) {
            item(key = if (isTemp) "temp" else "locked") {
              ChatEmptyPage(activeVm, state, onSuggestion = {})
            }
          }
        }
      }
      rule.waitForIdle()
      shadowOf(Looper.getMainLooper()).idle()

      rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertDoesNotExist()
      assertEquals(TodaySnapshot.EMPTY, lockedFixture.vm.today.value)
      coVerify(exactly = 0) { lockedBriefing.load(any(), any(), any()) }

      // Sblocca il telefono e passa alla chat temporanea nella stessa Activity Compose
      shadowOf(km).setIsDeviceLocked(false)
      rule.runOnUiThread { showTempPage.value = true }
      rule.waitForIdle()
      shadowOf(Looper.getMainLooper()).idle()

      rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertDoesNotExist()
      assertEquals(TodaySnapshot.EMPTY, tempFixture.vm.today.value)
      coVerify(exactly = 0) { tempBriefing.load(any(), any(), any()) }
    } finally {
      shadowOf(km).setIsDeviceLocked(false)
    }

    // C. Corsa in volo: load() parte sbloccato, ma prima che completi arriva locked = true (e poi temporary = true)
    //    -> MAI scrivere tessere stale!
    val startedLock = CompletableDeferred<Unit>()
    val releaseLock = CompletableDeferred<TodaySnapshot>()
    val raceBriefing = mockk<TodayBriefing>()
    coEvery { raceBriefing.load(locked = false, temporary = false, force = any()) } coAnswers {
      startedLock.complete(Unit)
      // Simula persino una sorgente che completa ignorando la cancellazione
      kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { releaseLock.await() }
    }
    val raceFixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = raceBriefing,
    )
    raceFixture.vm.refreshToday(locked = false, temporary = false)
    pumpMainUntil { startedLock.isCompleted }

    // Arriva il blocco schermo mentre il load precedente e' ancora in volo
    raceFixture.vm.refreshToday(locked = true, temporary = false)
    assertEquals(TodaySnapshot.EMPTY, raceFixture.vm.today.value)

    // Ora il vecchio load completa: il contatore di generazione deve scartarlo
    releaseLock.complete(fullSnapshot)
    repeat(10) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals("corsa con locked = true non deve mai esporre tessere stale", TodaySnapshot.EMPTY, raceFixture.vm.today.value)
    coVerify(exactly = 1) { raceBriefing.load(locked = false, temporary = false, force = any()) }
    coVerify(exactly = 0) { raceBriefing.load(locked = true, temporary = any(), force = any()) }

    // Stessa corsa verso temporary = true
    val startedTemp = CompletableDeferred<Unit>()
    val releaseTemp = CompletableDeferred<TodaySnapshot>()
    val raceTempBriefing = mockk<TodayBriefing>()
    coEvery { raceTempBriefing.load(locked = false, temporary = false, force = any()) } coAnswers {
      startedTemp.complete(Unit)
      kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { releaseTemp.await() }
    }
    val raceTempFixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = raceTempBriefing,
    )
    raceTempFixture.vm.refreshToday(locked = false, temporary = false)
    pumpMainUntil { startedTemp.isCompleted }
    raceTempFixture.vm.refreshToday(locked = false, temporary = true)
    releaseTemp.complete(fullSnapshot)
    repeat(10) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals("corsa con temporary = true non deve mai esporre tessere stale", TodaySnapshot.EMPTY, raceTempFixture.vm.today.value)
  }

  // ── 4. Tocco e TalkBack sull'albero UNITO (useUnmergedTree = false) ──────────

  @Test
  fun tileTapInvokesOpenPromptAndMergedTalkBackPreservesAllTextsAndCustomAction() {
    val clicked = mutableListOf<String>()
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        TodayStrip(snapshot = fullSnapshot, onTileClick = { clicked += it.openPrompt })
      }
    }
    rule.waitForIdle()

    val expectations = listOf(
      "meteo" to listOf("Firenze", "14°", "Sereno", "20%"),
      "trasporti" to listOf("Stazione SMN", "23", "Sorgane", "Adesso", "In tempo reale"),
      "calendario" to listOf("2 impegni", "10:00", "Riunione", "Dentista"),
      "scuola" to listOf("2 voci", "Compito", "Matematica", "Esercizi pag. 42", "Verifica"),
    )

    expectations.forEach { (section, expectedParts) ->
      val tile = fullSnapshot.tiles.first { it.section == section }
      val nodeInteraction = rule.onNodeWithTag(todayTileTag(section), useUnmergedTree = false)
      val merged = nodeInteraction.fetchSemanticsNode()

      assertTrue(
        "la tessera «$section» non deve avere ContentDescription esterna che oscura i testi fusi",
        merged.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty(),
      )
      val mergedText = merged.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
      expectedParts.forEach { part ->
        assertTrue("TalkBack fuso per «$section» deve contenere «$part», trovato: $mergedText", part in mergedText)
      }

      val customActions = merged.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
      val askAction = customActions.firstOrNull { it.label == "Chiedi ad Aria: ${tile.openPrompt}" }
      assertTrue("azione custom TalkBack presente su «$section»: $customActions", askAction != null)

      nodeInteraction.performScrollTo().performClick()
      rule.waitForIdle()
      assertEquals(tile.openPrompt, clicked.last())
    }

    assertEquals(fullSnapshot.tiles.map { it.openPrompt }, clicked)

    // Anche l'azione custom TalkBack invoca onTileClick
    val meteoNode = rule.onNodeWithTag(todayTileTag("meteo"), useUnmergedTree = false).fetchSemanticsNode()
    val meteoAction = meteoNode.config[SemanticsActions.CustomActions].first { it.label.contains("meteo") }
    assertTrue(meteoAction.action())
    assertEquals(weatherTile.openPrompt, clicked.last())
  }

  // ── 5. Scala testo 200%, movimento ridotto e EmptyGreeting visibile ──────────

  @Test
  fun largeFontScale200StacksVerticallyWithoutOverlapAndEmptyGreetingShowsStripOnScreen() {
    // A. fontScale = 2.0f + FluidMotionPolicy.Reduced: impilamento verticale pulito senza sovrapposizioni ne' uscite
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val base = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(base.density, 2.0f),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Column(
            Modifier
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(16.dp),
          ) {
            TodayStrip(snapshot = fullSnapshot, onTileClick = {})
          }
        }
      }
    }
    rule.waitForIdle()

    val rootBounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val stackedRects = TODAY_SECTIONS.map { section ->
      val node = rule.onNodeWithTag(todayTileTag(section), useUnmergedTree = false).fetchSemanticsNode()
      val pos = node.positionInRoot
      androidx.compose.ui.geometry.Rect(pos.x, pos.y, pos.x + node.size.width, pos.y + node.size.height)
    }
    stackedRects.forEach { bounds ->
      assertTrue("tessera al 200% ha altezza positiva: $bounds", bounds.height > 0f)
      assertTrue("tessera al 200% non esce a destra: $bounds vs $rootBounds", bounds.right <= rootBounds.right + 1f)
    }
    stackedRects.zipWithNext().forEach { (top, bottom) ->
      assertTrue(
        "al 200% le tessere devono impilarsi verticalmente senza sovrapposizioni: $top vs $bottom",
        top.bottom <= bottom.top + 1f,
      )
    }
    // Verifica anche che ogni tessera sia scorrevole e visibile nel viewport 400x860dp
    TODAY_SECTIONS.forEach { section ->
      val interaction = rule.onNodeWithTag(todayTileTag(section), useUnmergedTree = false)
      interaction.performScrollTo()
      val visible = interaction.fetchSemanticsNode().boundsInRoot
      assertTrue("tessera «$section» visibile dopo scroll al 200%: $visible", visible.height > 0f && visible.right <= rootBounds.right + 1f)
    }
  }

  @Test
  fun emptyGreetingWithTodayStripAndNoRecentChatsKeepsStripOnScreen() {
    val briefing = mockk<TodayBriefing>()
    coEvery { briefing.load(locked = false, temporary = false, force = any()) } returns TodaySnapshot(
      tiles = listOf(weatherTile, busTile),
      loadedAtMillis = 1_700_000_000_000L,
    )
    val fixture = ChatVmFixture(
      context = context,
      conversationId = null,
      pampai = PampaiSettings(todaySections = TODAY_SECTIONS.toSet()),
      todayBriefing = briefing,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by fixture.vm.state.collectAsState()
        LazyColumn(Modifier.fillMaxSize()) {
          item { ChatEmptyPage(fixture.vm, state, onSuggestion = {}) }
        }
      }
    }
    pumpMainUntil { fixture.vm.today.value.tiles.size == 2 }
    rule.waitForIdle()

    val rootBounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val stripBounds = rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(
      "EmptyGreeting non deve spingere TodayStrip sotto il bordo inferiore dello schermo: strip=$stripBounds vs root=$rootBounds",
      stripBounds.top < rootBounds.bottom && stripBounds.height > 0f,
    )
  }

  // ── 6. Layout tablet (w840dp) + movimento ridotto + zero chiamate AI ──────────

  @Test
  @Config(qualifiers = "w840dp-h900dp-xxhdpi")
  fun tabletLayoutComposesCleanlyAndTodayPathMakesZeroModelOrOrchestratorCalls() {
    val briefing = mockk<TodayBriefing>()
    coEvery { briefing.load(locked = false, temporary = false, force = any()) } returns fullSnapshot
    val fixture = ChatVmFixture(
      context = context,
      conversationId = null,
      pampai = PampaiSettings(todaySections = TODAY_SECTIONS.toSet()),
      todayBriefing = briefing,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val state by fixture.vm.state.collectAsState()
          LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
            item { ChatEmptyPage(fixture.vm, state, onSuggestion = {}) }
          }
        }
      }
    }
    pumpMainUntil { fixture.vm.today.value.tiles.size == 4 }
    rule.waitForIdle()

    val rootBounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val meteoBounds = rule.onNodeWithTag(todayTileTag("meteo"), useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
    val busBounds = rule.onNodeWithTag(todayTileTag("trasporti"), useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
    val calBounds = rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = false).fetchSemanticsNode().boundsInRoot
    val schoolBounds = rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = false).fetchSemanticsNode().boundsInRoot

    // Su tablet (w840dp) le tessere stanno comodamente dentro la larghezza, affiancate senza sovrapposizioni
    listOf(meteoBounds, busBounds, calBounds, schoolBounds).forEach { b ->
      assertTrue("su tablet la tessera non esce a destra: $b vs $rootBounds", b.right <= rootBounds.right + 1f)
      assertTrue("su tablet la tessera ha altezza positiva: $b", b.height > 0f)
    }
    assertTrue("meteo e trasporti affiancate su tablet: $meteoBounds vs $busBounds", meteoBounds.right <= busBounds.left + 1f)

    // Zero chiamate a AiOrchestrator / ProviderFactory / AssistantEngine sul percorso «Oggi»
    val forbidden = setOf(AiOrchestrator::class.java, ProviderFactory::class.java)
    TodayBriefing::class.java.declaredConstructors.forEach { ctor ->
      assertTrue(
        "TodayBriefing non deve dipendere da AiOrchestrator/ProviderFactory: ${ctor.parameterTypes.toList()}",
        ctor.parameterTypes.none { it in forbidden },
      )
    }
    TodayBriefing::class.java.declaredFields.forEach { field ->
      assertFalse(
        "TodayBriefing non deve tenere campi AiOrchestrator/ProviderFactory: ${field.name}",
        field.type in forbidden,
      )
    }
    assertTrue("caricare Oggi non deve inviare nulla al runtime", fixture.submitted.isEmpty())
    verify(exactly = 0) { fixture.runtime.submit(any()) }
    verify(exactly = 0) { fixture.runtime.submitIfCurrent(any(), any(), any()) }
  }

  // ── 7. Revisione Tappa 3: fotogramma 0 su chat temporanea attiva e open() in volo ──

  @Test
  fun activeTemporaryConversationFrameZeroMakesZeroTodayCallsAndOpenCancelsInFlight() {
    val activeTempBriefing = mockk<TodayBriefing>()
    coEvery { activeTempBriefing.load(any(), any(), any()) } returns fullSnapshot
    val activeTempFixture = ChatVmFixture(
      context = context,
      conversationId = 42L,
      temporary = true,
      pampai = PampaiSettings(todaySections = TODAY_SECTIONS.toSet()),
      todayBriefing = activeTempBriefing,
    ) { repo ->
      // Simula Room ancora lento sul fotogramma 0: observeConversation non ha ancora emesso.
      every { repo.observeConversation(42L) } returns MutableSharedFlow(replay = 0)
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by activeTempFixture.vm.state.collectAsState()
        LazyColumn(Modifier.fillMaxSize()) {
          item { ChatEmptyPage(activeTempFixture.vm, state, onSuggestion = {}) }
        }
      }
    }
    repeat(5) {
      rule.waitForIdle()
      shadowOf(Looper.getMainLooper()).idle()
    }

    rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(TodaySnapshot.EMPTY, activeTempFixture.vm.today.value)
    coVerify(exactly = 0) { activeTempBriefing.load(any(), any(), any()) }

    // Anche open(42L) mentre un load e' in volo deve cancellare e svuotare subito senza pubblicare stale.
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<TodaySnapshot>()
    val openBriefing = mockk<TodayBriefing>()
    coEvery { openBriefing.load(locked = false, temporary = false, force = any()) } coAnswers {
      started.complete(Unit)
      kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { release.await() }
    }
    val openFixture = ChatVmFixture(
      context = context,
      conversationId = null,
      pampai = PampaiSettings(todaySections = TODAY_SECTIONS.toSet()),
      todayBriefing = openBriefing,
    )
    every { openFixture.runtime.selectConversation(any()) } answers {
      val id = firstArg<Long>()
      openFixture.showConversation(id)
    }
    openFixture.vm.refreshToday(locked = false, temporary = false)
    pumpMainUntil { started.isCompleted }

    openFixture.vm.open(42L)
    assertEquals(TodaySnapshot.EMPTY, openFixture.vm.today.value)

    release.complete(fullSnapshot)
    repeat(10) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals("open() deve scartare il risultato stale del load in volo", TodaySnapshot.EMPTY, openFixture.vm.today.value)
  }

  // ── 8. Revisione Tappa 3: spegnimento immediato sezioni personali e zero doppio avvio a freddo ──

  @Test
  fun disablingPersonalSectionPrunesTileImmediatelyWhileReloadSuspendsAndNoColdDoubleLoad() {
    val settingsFlow = MutableSharedFlow<PampaiSettings>(replay = 1)
    var currentSettings = PampaiSettings(todaySections = TODAY_SECTIONS.toSet())
    val pampaiStore = mockk<PampaiSettingsStore>(relaxed = true).also {
      every { it.settings } returns settingsFlow
      coEvery { it.current() } answers { currentSettings }
    }

    val slowReloadStarted = CompletableDeferred<Unit>()
    val releaseSlowReload = CompletableDeferred<TodaySnapshot>()
    var loadCalls = 0
    val briefing = mockk<TodayBriefing>()
    coEvery { briefing.load(locked = false, temporary = false, force = any()) } coAnswers {
      loadCalls++
      if (loadCalls == 1) {
        fullSnapshot
      } else {
        slowReloadStarted.complete(Unit)
        releaseSlowReload.await()
      }
    }

    val fixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = briefing,
      pampaiStoreOverride = pampaiStore,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val state by fixture.vm.state.collectAsState()
        LazyColumn(Modifier.fillMaxSize()) {
          item { ChatEmptyPage(fixture.vm, state, onSuggestion = {}) }
        }
      }
    }
    repeat(3) {
      rule.waitForIdle()
      shadowOf(Looper.getMainLooper()).idle()
    }
    // Prima della prima emissione di DataStore non parte alcun load ridondante coi default.
    assertEquals("nessun caricamento prima della prima emissione reale di DataStore", 0, loadCalls)

    // Prima emissione reale di DataStore con tutte e 4 le sezioni -> 1 solo load.
    settingsFlow.tryEmit(currentSettings)
    pumpMainUntil { fixture.vm.today.value.tiles.size == 4 }
    rule.waitForIdle()
    assertEquals("a freddo con sezioni personalizzate deve partire un solo load", 1, loadCalls)
    rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = true).assertExists()

    // Spegni scuola e calendario mentre il ricaricamento successivo resta sospeso (simula fonte da 2,5 s).
    currentSettings = PampaiSettings(todaySections = setOf("meteo", "trasporti"))
    settingsFlow.tryEmit(currentSettings)
    pumpMainUntil { slowReloadStarted.isCompleted }
    rule.waitForIdle()

    assertEquals(
      "tessere personali appena spente devono sparire subito mentre le altre ricaricano",
      listOf("meteo", "trasporti"),
      fixture.vm.today.value.tiles.map { it.section },
    )
    rule.onNodeWithTag(todayTileTag("scuola"), useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(todayTileTag("calendario"), useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(todayTileTag("meteo"), useUnmergedTree = true).assertExists()

    // Spegni tutte le sezioni -> striscia sparisce subito e il vecchio load non puo' riscriverla.
    currentSettings = PampaiSettings(todaySections = emptySet())
    settingsFlow.tryEmit(currentSettings)
    rule.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(TodaySnapshot.EMPTY, fixture.vm.today.value)
    rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertDoesNotExist()

    releaseSlowReload.complete(TodaySnapshot(listOf(weatherTile, busTile), loadedAtMillis = 2L))
    repeat(5) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals(TodaySnapshot.EMPTY, fixture.vm.today.value)
  }

  // ── 9. Revisione Tappa 3: ON_RESUME dopo permesso Calendario, Heading «Oggi» e bus senza taglio ──

  @Test
  fun onResumeRefreshesCalendarHeadingIsSetAndBusLiveLabelFitsPhoneTile() {
    var calendarGranted = false
    var loadCalls = 0
    val settingsFlow = MutableStateFlow(PampaiSettings(todaySections = setOf("calendario")))
    val pampaiStore = mockk<PampaiSettingsStore>(relaxed = true).also {
      every { it.settings } returns settingsFlow
      coEvery { it.current() } answers { settingsFlow.value }
    }
    val allDayCalendarTile = TodayTile(
      section = "calendario",
      card = SmartCard.CalendarDay(
        date = "2026-12-21",
        events = listOf(SmartCard.CalendarDay.Event("Giornata intera con titolo molto lungo", time = null)),
      ),
      appPackage = null,
      appLabel = "Calendario",
      openPrompt = "Che impegni ho oggi?",
      openUri = null,
    )
    val resumeBriefing = mockk<TodayBriefing>()
    coEvery { resumeBriefing.load(locked = false, temporary = false, force = any()) } coAnswers {
      loadCalls++
      if (calendarGranted) TodaySnapshot(listOf(allDayCalendarTile), loadedAtMillis = 1_766_307_600_000L)
      else TodaySnapshot.EMPTY
    }
    val fixture = ChatVmFixture(
      context = context,
      conversationId = null,
      todayBriefing = resumeBriefing,
      pampaiStoreOverride = pampaiStore,
    ) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(emptyList())
    }
    val owner = object : LifecycleOwner {
      val registry = LifecycleRegistry(this)
      override val lifecycle: Lifecycle get() = registry
    }
    rule.runOnUiThread { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }

    val showBusPreview = androidx.compose.runtime.mutableStateOf(false)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalLifecycleOwner provides owner) {
          val state by fixture.vm.state.collectAsState()
          LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item { ChatEmptyPage(fixture.vm, state, onSuggestion = {}) }
            if (showBusPreview.value) {
              item {
                TodayStrip(
                  snapshot = TodaySnapshot(listOf(busTile, allDayCalendarTile), loadedAtMillis = System.currentTimeMillis()),
                  onTileClick = {},
                )
              }
            }
          }
        }
      }
    }
    pumpMainUntil { loadCalls >= 1 }
    rule.waitForIdle()
    assertEquals("al primo montaggio ON_RESUME non deve duplicare il load", 1, loadCalls)
    rule.onNodeWithTag(TODAY_STRIP_TAG, useUnmergedTree = true).assertDoesNotExist()

    // Ritorno da Impostazioni dopo aver concesso READ_CALENDAR -> ON_RESUME ricarica la tessera.
    calendarGranted = true
    rule.runOnUiThread {
      owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
      owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }
    pumpMainUntil { fixture.vm.today.value.tiles.map { it.section } == listOf("calendario") }
    rule.waitForIdle()
    assertEquals("ON_RESUME successivo deve ricaricare Oggi", 2, loadCalls)

    // Intestazione «Oggi» espone SemanticsProperties.Heading.
    val headerNode = rule.onNodeWithText("Oggi", ignoreCase = true, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(
      "l'intestazione «Oggi» deve esporre SemanticsProperties.Heading",
      headerNode.config.contains(SemanticsProperties.Heading),
    )

    // Tessera bus su telefono standard (w400dp): «In tempo reale» non viene troncato.
    rule.runOnUiThread { showBusPreview.value = true }
    rule.waitForIdle()
    val layoutResults = mutableListOf<TextLayoutResult>()
    rule.onNodeWithText("In tempo reale", useUnmergedTree = true)
      .fetchSemanticsNode()
      .config[SemanticsActions.GetTextLayoutResult]
      .action?.invoke(layoutResults)
    assertTrue("TextLayoutResult disponibile per «In tempo reale»", layoutResults.isNotEmpty())
    val layout = layoutResults.first()
    val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
    assertFalse("«In tempo reale» non deve essere ellissato su telefono", layout.isLineEllipsized(0))
    assertFalse("«In tempo reale» non deve andare in overflow verticale", layout.didOverflowHeight)
    assertTrue(
      "«In tempo reale» deve stare comodamente nello spazio disponibile senza taglio " +
        "(lineWidth=$lineWidth, size=${layout.size}, maxW=${layout.layoutInput.constraints.maxWidth})",
      lineWidth <= layout.size.width + 1f && layout.size.width < layout.layoutInput.constraints.maxWidth,
    )
  }
}
