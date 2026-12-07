package dev.pampa.pampai.feature.assistant.usage

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_BLOCKED_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_WARNING_TAG
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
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
        val summary = withTimeout(5_000L) { vm.summary.filterNotNull().first { it.requests == 4 } }

        assertEquals(3, summary.apps.size)
        val byCaller = summary.apps.associateBy { it.callerApp }
        val chat = byCaller[null]!!
        assertEquals("PampAI (chat)", chat.label)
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
      AppUsage(null, "PampAI (chat)", requests = 5, tokens = 1200, costUsd = 0.004, billedUsd = 0.0),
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
    rule.onAllNodesWithText("PampAI (chat)").onFirst().assertIsDisplayed()
    rule.onAllNodesWithText("Fluid Weather").onFirst().assertIsDisplayed()

    rule.runOnIdle { status = SpendCapStatus.Blocked100(used = 10, cap = 10) }
    rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
    rule.waitForIdle()
    rule.onNodeWithTag(USAGE_SPEND_CAP_BLOCKED_TAG).assertIsDisplayed()
    rule.onNodeWithText("Tetto giornaliero raggiunto").assertIsDisplayed()
  }
}
