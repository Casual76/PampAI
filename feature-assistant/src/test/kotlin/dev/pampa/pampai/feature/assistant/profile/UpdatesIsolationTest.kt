package dev.pampa.pampai.feature.assistant.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchScheduler
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · K1: l'editor «Limiti globali» di `UpdatesRoute` non deve mai mostrare ne' sovrascrivere
 * `spend-cap-daily` (tetto giornaliero Consumi AI-06), scegliendo sempre per id esplicito `profile-global`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class UpdatesIsolationTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun updatesSheetEditsProfileGlobalNotDailyCap() {
    val zone = ZoneId.systemDefault()
    val tomorrow = LocalDate.now(zone).plusDays(1)
    val nextWeek = tomorrow.plusDays(7)
    val startOld = tomorrow.atStartOfDay(zone).toInstant().toEpochMilli()
    val endOld = nextWeek.atStartOfDay(zone).toInstant().toEpochMilli()
    // spend-cap-daily ha uno start PIU' RECENTE di profile-global: maxByOrNull { start } lo sceglierebbe per errore!
    val startNewer = tomorrow.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
    val endNewer = tomorrow.plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli()

    val savedCaps = mutableListOf<BudgetCap>()
    val capsFlow = MutableStateFlow(
      listOf(
        BudgetCap("profile-global", false, startOld, endOld, 100, 50_000, null),
        BudgetCap("spend-cap-daily", false, startNewer, endNewer, 20, Long.MAX_VALUE, null),
      ),
    )

    val profile = mockk<ResearchProfile>(relaxed = true)
    val sources = mockk<ResearchSources>(relaxed = true)
    val setup = mockk<ResearchSetup>(relaxed = true)
    val foundation = mockk<DurableFoundation>(relaxed = true)
    val models = mockk<ModelSelection>(relaxed = true)
    val connections = mockk<ResearchConnections>(relaxed = true)
    val scheduler = mockk<ResearchScheduler>(relaxed = true)

    every { connections.reads } returns MutableStateFlow(emptyList())
    every { scheduler.statuses } returns MutableStateFlow(emptyList())
    every { profile.management } returns MutableStateFlow(emptyList())
    every { profile.settings } returns MutableStateFlow(emptyList())
    every { profile.grants } returns MutableStateFlow(emptyList())
    every { profile.exclusions } returns MutableStateFlow(emptyList())
    every { setup.plans } returns MutableStateFlow(emptyList())
    every { setup.caps } returns capsFlow
    every { models.state } returns MutableStateFlow(ModelPickerState())
    coEvery { profile.exclusions() } returns emptyList()
    coEvery { foundation.grants() } returns emptyList()
    coEvery { setup.configureCap(any()) } answers {
      val cap = firstArg<BudgetCap>()
      savedCaps += cap
      capsFlow.value = capsFlow.value.filterNot { it.id == cap.id } + cap
    }

    val store = ViewModelStore()
    val vm = ProfileViewModel(profile, sources, models, setup, foundation, scheduler, connections)
    store.put("profile", vm)
    try {
      rule.setContent {
        val modalHost = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        PampaiTheme(EngineSettings()) {
          CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
            UpdatesRoute(onBack = {}, viewModel = vm)
            FluidGlassModalHost(state = modalHost, backdrop = backdrop)
          }
        }
      }
      rule.waitForIdle()

      // spend-cap-daily non compare mai nell'elenco di Aggiornamenti del profilo.
      assertTrue(
        "spend-cap-daily non deve apparire in UpdatesRoute",
        rule.onAllNodes(hasText(Long.MAX_VALUE.toString(), substring = true)).fetchSemanticsNodes().isEmpty(),
      )

      // Apre il foglio "Limiti globali" (precompilato con profile-global = 100, non spend-cap-daily = 20) e salva.
      rule.onNodeWithText("Limiti globali").performClick()
      rule.waitForIdle()
      rule.onNode(hasSetTextAction() and hasText("100")).performTextReplacement("150")
      rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText("Salva questi limiti"))
      rule.onNode(hasText("Salva questi limiti")).performClick()
      rule.waitForIdle()

      assertEquals(1, savedCaps.size)
      assertEquals("profile-global", savedCaps.single().id)
      assertEquals(150L, savedCaps.single().requests)
      // spend-cap-daily e' rimasto intatto nella tabella.
      val dailyAfter = capsFlow.value.firstOrNull { it.id == "spend-cap-daily" }
      assertEquals(20L, dailyAfter?.requests)
    } finally {
      store.clear()
    }
  }
}
