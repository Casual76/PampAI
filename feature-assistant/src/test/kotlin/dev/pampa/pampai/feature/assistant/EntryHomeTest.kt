package dev.pampa.pampai.feature.assistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C10: una richiesta di sola home ([EntryRequest.home], dall'Activity di passaggio dell'assistenza)
 * riporta alla chat da Profilo, Impostazioni, Memoria e Consumi ([EntryNavigationEffect]), e la home la consuma chiudendo
 * il cassetto senza aprire ne' cambiare conversazioni ([EntryRequestEffect]). Durante l'onboarding la richiesta cade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EntryHomeTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun openHistorySurvivesWindowSizeChange() {
    lateinit var nav: NavHostController
    val drawer = FluidDrawerState(initiallyOpen = true)
    var wide by mutableStateOf(true)
    rule.setContent {
      nav = rememberNavController()
      val route = nav.currentBackStackEntryAsState().value?.destination?.route
      HistoryLayoutEffect(nav, route, wide, drawer)
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) { Text("chat") }
        composable(Routes.History) { Text("cronologia") }
      }
    }
    rule.runOnIdle { wide = false }
    rule.runOnIdle {
      assertEquals(Routes.History, nav.currentDestination?.route)
      assertTrue(!drawer.isOnScreen)
      wide = true
    }
    rule.runOnIdle {
      assertEquals(Routes.Home, nav.currentDestination?.route)
      assertTrue(drawer.isOpen)
    }
  }

  @Test
  fun homeEntryReturnsFromAnyPage() {
    lateinit var nav: NavHostController
    var pending by mutableStateOf<EntryRequest?>(null)
    val dropped = mutableListOf<Long>()
    rule.setContent {
      nav = rememberNavController()
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) { Text("home") }
        composable(Routes.Profile) { Text("profilo") }
        composable(
          Routes.SettingsWithSection,
          arguments = listOf(navArgument("section") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { Text("impostazioni") }
        composable(Routes.Memory) { Text("memoria") }
        composable(Routes.Usage) { Text("consumi") }
      }
      EntryNavigationEffect(nav, pending, onDropped = { dropped += it.stamp })
    }
    listOf(Routes.Profile, Routes.Settings, Routes.Memory, Routes.Usage).forEachIndexed { i, route ->
      rule.runOnIdle { nav.navigate(route) }
      rule.waitForIdle()
      assertTrue("$route: ${nav.currentDestination?.route}", nav.currentDestination?.route != Routes.Home)
      rule.runOnIdle { pending = EntryRequest(home = true, stamp = 1_000L + i) }
      rule.waitForIdle()
      assertEquals("da $route si torna alla home", Routes.Home, nav.currentDestination?.route)
    }
    assertTrue(dropped.isEmpty())
  }

  @Test
  fun homeEntryOnlyClosesDrawer() {
    val events = mutableListOf<String>()
    rule.setContent {
      EntryRequestEffect(
        entry = EntryRequest(home = true, stamp = 7L),
        onConsumed = { events += "consumata" },
        onCloseDrawer = { events += "cassetto" },
        acceptHandoff = { _, _ -> events += "consegna"; false },
        openConversation = { events += "conversazione" },
        openLast = { events += "ultima" },
        newConversation = { events += "nuova" },
        attach = { events += "allegato" },
        quoteShared = { events += "testo" },
        startVoice = { events += "voce" },
      )
    }
    rule.waitForIdle()
    assertEquals(listOf("cassetto", "consumata"), events)
  }

  /**
   * F12.pampai.4b: una richiesta con la sola app apre «Dalle app» su quell'app; con una chat la apre se e' pronta, se no
   * la home (`AssistFileChatUiTest.openAssistChatEntryRoutes`).
   */
  @Test
  fun assistExtrasOpenFromAppsRoute() {
    lateinit var nav: NavHostController
    var pending by mutableStateOf<EntryRequest?>(null)
    val dropped = mutableListOf<Long>()
    rule.setContent {
      nav = rememberNavController()
      NavHost(nav, startDestination = Routes.Home) {
        composable(Routes.Home) { Text("home") }
        composable(Routes.FromApps) { Text("dalle-app") }
      }
      EntryNavigationEffect(nav, pending, onDropped = { dropped += it.stamp })
    }
    rule.runOnIdle {
      pending = EntryRequest(assistApp = "dev.pampa.fluidweather", stamp = 99L)
    }
    rule.waitForIdle()
    assertEquals(Routes.FromApps, nav.currentDestination?.route)
    assertTrue(dropped.isEmpty())
  }
}
