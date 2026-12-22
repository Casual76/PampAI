package dev.pampa.pampai.feature.assistant.usage

import android.database.sqlite.SQLiteException
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.core.assistant.usage.SpendCapSyncFailure
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_BLOCKED_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_WARNING_TAG
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Consumi per app ([UsageViewModel]) e avvisi 80% / blocco 100% in [UsageScreen].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class UsagePerAppTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun correctionTotalsUseReportedCost() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val store = ViewModelStore()
    try {
      runBlocking {
        val row = UsageEvent(System.currentTimeMillis(), ProviderId.GEMINI, "prova", "CORRECT",
          80, 20, 0.003, null, 180L, null, false, null, null, callerApp = "app.prova")
        val repo = mockk<UsageRepository>()
        every { repo.observeSince(any()) } returns MutableStateFlow(listOf(row, row.copy(kind = "CHAT")))
        val vm = UsageViewModel(repo)
        store.put("usage", vm)
        val summary = withTimeout(5_000) { vm.load.mapNotNull { it.summary }.first() }
        assertEquals(0.003, summary.paidUsd, 1e-6)
        assertEquals(0.003, summary.apps.single().billedUsd, 1e-6)
      }
    } finally {
      store.clear()
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun usageGroupsByCallerApp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val store = ViewModelStore()
    try {
      runBlocking {
        val now = System.currentTimeMillis()
        val events = listOf(
          UsageEvent(now, ProviderId.GROQ, "m1", "CHAT", 100, 50, 0.001, null, 200L, null, false, null, null, callerApp = null),
          UsageEvent(now, ProviderId.GROQ, "m1", "CHAT", 200, 100, 0.002, null, 250L, null, false, null, null, callerApp = null),
          UsageEvent(now, ProviderId.GEMINI, "m2", "CHAT", 80, 20, 0.003, null, 180L, null, false, null, null, callerApp = "dev.pampa.fluidweather"),
          UsageEvent(now, ProviderId.OPENROUTER, "m3", "CHAT", 300, 100, 0.015, null, 300L, null, false, null, null, callerApp = "dev.pampa.mail"),
        )
        val repo = mockk<UsageRepository>(relaxed = true)
        every { repo.observeSince(any()) } returns MutableStateFlow(events)

        val vm = UsageViewModel(repo)
        store.put("usage", vm)
        val summary = withTimeout(5_000L) { vm.load.mapNotNull { it.summary }.first { it.requests == 4 } }

        assertEquals(3, summary.apps.size)
        val byCaller = summary.apps.associateBy { it.callerApp }
        val chat = byCaller[null]!!
        assertEquals("PampAI", chat.label)
        assertEquals(2, chat.requests)
        assertEquals(450, chat.tokens)

        val weather = byCaller["dev.pampa.fluidweather"]!!
        assertEquals("Fluid Weather", weather.label)
        assertEquals(1, weather.requests)
        assertEquals(100, weather.tokens)

        val mail = byCaller["dev.pampa.mail"]!!
        assertEquals("Pampa Mail", mail.label)
        assertEquals(1, mail.requests)
        assertEquals(400, mail.tokens)
        assertEquals(0.015, mail.billedUsd, 1e-6)
      }
    } finally {
      store.clear()
      Dispatchers.resetMain()
    }
  }

  @Test
  fun usageUiShowsWarning80AndBlocked100() {
    var status by mutableStateOf<SpendCapStatus>(SpendCapStatus.Warning80(used = 8, cap = 10, percent = 80))
    val apps = listOf(
      AppUsage(null, "PampAI", requests = 5, tokens = 1200, costUsd = 0.004, billedUsd = 0.0),
      AppUsage("dev.pampa.fluidweather", "Fluid Weather", requests = 3, tokens = 600, costUsd = 0.002, billedUsd = 0.0),
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        UsageScreen(
          summary = UsageSummary(requests = 8, tokens = 1800, apps = apps, spendCap = status),
          ready = true,
          period = UsagePeriod.DAY,
          onPeriod = {},
          onSetDailyCap = {},
          onClear = {},
          onBack = {},
        )
      }
    }
    rule.onNodeWithTag(USAGE_SPEND_CAP_WARNING_TAG).assertIsDisplayed()
    rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Per app", ignoreCase = true))
    rule.onAllNodesWithText("Per app", ignoreCase = true).onFirst().assertIsDisplayed()
    rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Fluid Weather"))
    rule.onAllNodesWithText("PampAI").onFirst().assertIsDisplayed()
    rule.onAllNodesWithText("Fluid Weather").onFirst().assertIsDisplayed()

    rule.runOnIdle { status = SpendCapStatus.Blocked100(used = 10, cap = 10) }
    rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
    rule.waitForIdle()
    rule.onNodeWithTag(USAGE_SPEND_CAP_BLOCKED_TAG).assertIsDisplayed()
    rule.onNodeWithText("Tetto giornaliero raggiunto").assertIsDisplayed()
  }

  @Test
  fun customCapDialogRejectsInvalidKeepsActiveCap() {
    var activeCap by mutableStateOf<Int?>(20)
    val updates = mutableListOf<Int?>()
    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          val status = activeCap?.let { SpendCapStatus.Ok(used = 5, cap = it, percent = (5 * 100) / it) }
            ?: SpendCapStatus.None
          UsageScreen(
            summary = UsageSummary(requests = 5, tokens = 1000, spendCap = status),
            ready = true,
            period = UsagePeriod.DAY,
            onPeriod = {},
            onSetDailyCap = { next ->
              updates += next
              activeCap = next
            },
            onClear = {},
            onBack = {},
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }

    rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Altro…"))
    rule.onNodeWithText("Altro…").performClick()
    rule.waitForIdle()

    // Valori invalidi: non devono mai chiamare onSetDailyCap(null), mantengono 20 e mostrano errore nel dialogo.
    for (bad in listOf("", "-1", "abc", "999999999999")) {
      rule.onNode(hasSetTextAction()).performTextReplacement(bad)
      rule.waitForIdle()
      // Anche provando a toccare "Salva", il dialogo resta aperto e il tetto resta 20.
      rule.onAllNodesWithText("Salva").onFirst().performClick()
      rule.waitForIdle()
      assertEquals("input '$bad' non deve modificare il tetto attivo", 20, activeCap)
      assertTrue("input '$bad' non deve chiamare onSetDailyCap", updates.isEmpty())
      rule.onNodeWithText("Tetto giornaliero di richieste").assertIsDisplayed()
    }

    // Solo "0" esplicito rimuove il tetto.
    rule.onNode(hasSetTextAction()).performTextReplacement("0")
    rule.waitForIdle()
    rule.onAllNodesWithText("Salva").onFirst().performClick()
    rule.waitForIdle()
    assertNull("0 esplicito deve rimuovere il tetto", activeCap)
    assertEquals(listOf<Int?>(null), updates)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun usageVmExposesActionErrorOnCapFailure() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val store = ViewModelStore()
    try {
      runBlocking {
        val repo = mockk<UsageRepository>(relaxed = true)
        every { repo.observeSince(any()) } returns MutableStateFlow(emptyList())
        val spendCap = mockk<SpendCapCoordinator>(relaxed = true)
        every { spendCap.observeStatus() } returns MutableStateFlow(SpendCapStatus.Ok(0, 20, 0))
        coEvery { spendCap.setDailyRequestCap(any()) } throws SQLiteException("disk full")

        val vm = UsageViewModel(repo, spendCap)
        store.put("usage-err", vm)
        vm.setDailyCap(5)

        val err = withTimeout(3_000L) { vm.actionError.filterNotNull().first() }
        assertNotNull(err)
        // Parole per la persona, mai il nome tecnico dell'errore.
        assertEquals("Non sono riuscita ad aggiornare il tetto giornaliero. Il limite precedente resta attivo.", err)
      }
    } finally {
      store.clear()
      Dispatchers.resetMain()
    }
  }

  @Test
  fun pampaiChatLabelIsPlainPampai() {
    assertEquals("PampAI", UsageViewModel.PAMPAI_CHAT_LABEL)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun usageVmSyncFailureNeverClaimsOldCap() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val store = ViewModelStore()
    try {
      runBlocking {
        val repo = mockk<UsageRepository>(relaxed = true)
        every { repo.observeSince(any()) } returns MutableStateFlow(emptyList())
        val spendCap = mockk<SpendCapCoordinator>(relaxed = true)
        every { spendCap.observeStatus() } returns MutableStateFlow(SpendCapStatus.Ok(0, 20, 0))
        coEvery { spendCap.setDailyRequestCap(any()) } throws SpendCapSyncFailure(SQLiteException("disk"), java.io.IOException("ds"))

        val vm = UsageViewModel(repo, spendCap)
        store.put("usage-sync-err", vm)
        vm.setDailyCap(null)

        val err = withTimeout(3_000L) { vm.actionError.filterNotNull().first() }
        assertTrue("deve segnalare il disallineamento", err.contains("non è allineato"))
        assertTrue("non deve garantire che il limite precedente resta attivo", !err.contains("limite precedente resta attivo"))
      }
    } finally {
      store.clear()
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun usageVmResetsWindowOnTimezoneRefresh() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val store = ViewModelStore()
    try {
      runBlocking {
        val zone = AtomicReference(ZoneId.of("UTC"))
        val now = LocalDate.of(2026, 12, 7).atTime(23, 30).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        // Evento delle 21:30 UTC (22:30 UTC+1): 7 dicembre in entrambi i fusi; a UTC+1 (00:30 dell'8) esce da "Oggi".
        val oldEvent = UsageEvent(
          atMillis = now - 2 * 3_600_000L, provider = ProviderId.GEMINI, model = "gemini-2.5-flash",
          kind = "CHAT", promptTokens = 10, completionTokens = 5, costUsd = 0.0, audioSeconds = null,
          durationMillis = 150L, error = null, rateLimited = false, remainingRequests = null,
          remainingTokens = null, callerApp = null,
        )
        val repo = mockk<UsageRepository>(relaxed = true)
        every { repo.observeSince(any()) } answers {
          val since = firstArg<Long>()
          MutableStateFlow(if (oldEvent.atMillis >= since) listOf(oldEvent) else emptyList())
        }
        val vm = UsageViewModel(
          usage = repo,
          spendCap = null,
          zoneProvider = { zone.get() },
          clock = { now },
          rolloverDelay = { awaitCancellation() },
        )
        store.put("usage-tz", vm)

        val before = withTimeout(3_000L) { vm.load.mapNotNull { it.summary }.first { it.requests == 1 } }
        assertEquals(1, before.requests)

        // Cambio fuso da UTC (23:30) a UTC+1 (00:30 del giorno dopo) senza aspettare la vecchia mezzanotte.
        zone.set(ZoneId.of("UTC+1"))
        vm.refreshTimeWindow()

        val after = withTimeout(3_000L) { vm.load.mapNotNull { it.summary }.first { it.requests == 0 } }
        assertEquals(0, after.requests)
      }
    } finally {
      store.clear()
      Dispatchers.resetMain()
    }
  }
}
