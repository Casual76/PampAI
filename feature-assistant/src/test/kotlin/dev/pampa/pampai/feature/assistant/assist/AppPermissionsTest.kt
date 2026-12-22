package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.Allowed
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.Denied
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.NotAsked
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * «App che usano PampAI» ha una scelta sola per permesso. I permessi gia' dati non cambiano: la pagina legge il registro vero
 * (le `SharedPreferences` dell'app) e scrive solo quando si tocca un tasto. L'ospite e' quello vero e le azioni della pagina
 * si raccolgono a mano: MockK confonde `setAppConsent`, `setBlocked` e `setNeedConsent`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h4000dp-xhdpi")
class AppPermissionsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context get() = ApplicationProvider.getApplicationContext<Context>()
  private val prefs get() = context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
  private val owner = ViewModelStore()
  private lateinit var host: AiAssistHost
  private lateinit var vm: AssistAppsViewModel

  @After fun tearDown() {
    owner.clear()
    prefs.edit().clear().commit()
  }

  private fun open(vararg stored: Pair<String, String?>) {
    prefs.edit().clear().apply { stored.forEach { (key, value) -> if (value != null) putString(key, value) } }.commit()
    val dao = mockk<AssistHistoryDao>(relaxed = true)
    every { dao.observeAppCounts() } returns flowOf(emptyList())
    val history = AssistHistoryStore(dagger.Lazy { dao })
    host = PampaiAssistHosting.build(context = context, executor = { _, _ -> }, history = history, ready = { ReadyState(true) }, devBuild = true)
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    // Niente trascrizioni ne' foto in corso: la revoca non ha altro da pulire.
    val hosting = mockk<PampaiAssistHosting> {
      every { this@mockk.host } returns this@AppPermissionsTest.host
      every { transcriptionParts } returns null
      every { photos } returns null
    }
    val revocations = AssistRevocationCoordinator(hosting, history, memory, mockk(relaxed = true), mockk(relaxed = true))
    vm = AssistAppsViewModel(context, { host }, history, memory, revocations, PampaiVariant(testBuild = false))
    owner.put("app", vm)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          val apps by vm.apps.collectAsState()
          if (apps.isNotEmpty()) AssistAppsScreen(
            apps = apps, onBack = {}, onSetAppConsent = vm::setAppConsent, onSetBlocked = vm::setBlocked,
            onSetPageConsent = vm::setPageConsent, onSetFileConsent = vm::setFileConsent,
            onSetMemoryProposalAllowed = vm::setMemoryProposalAllowed, onClearHistory = vm::clearHistory,
            onForgetMemories = vm::forgetMemories, onForgetApp = vm::forgetApp, initialExpanded = PKG, onCorrection = vm::setCorrection,
          )
        }
      }
    }
    waitFor { shown("assist-app") != null }
  }

  private fun settle() = repeat(2) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }
  private fun waitFor(condition: () -> Boolean) = rule.waitUntil(10_000) { settle(); condition() }

  private fun isSelected(tag: String): Boolean? = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().singleOrNull()
    ?.config?.getOrNull(SemanticsProperties.Selected)

  /** Il tasto acceso di una scelta, o null se la scelta non c'e' o non ne ha acceso esattamente uno. */
  private fun shown(choice: String): AiAssistConsentState? =
    mapOf("allow" to Allowed, "ask" to NotAsked, "deny" to Denied).filterKeys { isSelected("$choice-$it-$PKG") == true }.values.singleOrNull()

  /** Come il registro legge ogni valore salvato: un valore che non conosce vale «da chiedere», mai un sì. */
  private val meanings = linkedMapOf(null to NotAsked, "not_asked" to NotAsked, "allowed" to Allowed, "denied" to Denied, "boh" to NotAsked)

  /** Tutte le combinazioni di app × pagina, file e correzione: il tasto giusto si accende e il registro resta identico. */
  @Test fun everySavedCombinationShowsItsButtonAndChangesNothing() {
    open()
    for ((app, appMeans) in meanings) for ((need, needMeans) in meanings) {
      val stored = mapOf("app:$PKG" to app, "page:$PKG" to need, "file:$PKG" to need, "need:correct:$PKG" to need).filterValues { it != null }
      prefs.edit().clear().apply { stored.forEach { (key, value) -> putString(key, value) } }.commit()
      vm.refresh()
      waitFor { shown("assist-app") == appMeans && shown("assist-app-page") == needMeans }
      val where = "app=$app, resto=$need"
      assertEquals(where, needMeans, shown("assist-app-file"))
      assertEquals("$where: il registro non cambia", stored, prefs.all)
      // Che cosa puo' fare davvero l'app, letto dall'ospite: la pagina non lo tocca.
      assertEquals(where, appMeans, host.consents.appConsent(PKG))
      assertEquals(where, needMeans, host.consents.pageConsent(PKG))
    }
  }

  /** Ogni passaggio scrive quello che scrivevano i due interruttori: acceso, spento, bloccata. Il resto non si muove. */
  @Test fun everyTapWritesWhatTheOldSwitchesWrote() {
    open()
    val ids = mapOf("allow" to "allowed", "ask" to "not_asked", "deny" to "denied")
    for (from in ids.values) for ((button, expected) in ids) {
      prefs.edit().clear().putString("app:$PKG", from).putString("page:$PKG", "allowed").putString("file:$PKG", "denied").commit()
      vm.refresh()
      waitFor { shown("assist-app") == meanings[from] }
      rule.onNodeWithTag("assist-app-$button-$PKG").performScrollTo().performClick()
      waitFor { prefs.getString("app:$PKG", null) == expected && shown("assist-app") == meanings[expected] }
      assertEquals("$from → $expected: la pagina resta com'era", "allowed", prefs.getString("page:$PKG", null))
      assertEquals("denied", prefs.getString("file:$PKG", null))
      assertEquals(null, vm.actionError.value)
    }
  }

  // ---- Quale azione parte, tasto per tasto

  private val calls = mutableListOf<String>()
  private fun screen(state: () -> AiAssistConsentState) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          AssistAppsScreen(
            apps = listOf(AssistAppItem(PKG, "App di prova", installed = true, appConsent = state())), onBack = {},
            onSetAppConsent = { _, next -> calls += "scelta:$next" }, onSetBlocked = { _, blocked -> calls += "blocco:$blocked" },
            onSetPageConsent = { _, _ -> }, onSetFileConsent = { _, _ -> }, onSetMemoryProposalAllowed = { _, _ -> },
            onClearHistory = {}, onForgetMemories = {}, onForgetApp = {}, initialExpanded = PKG,
          )
        }
      }
    }
    settle()
  }

  @Test fun eachButtonCallsItsOwnAction() {
    var state by mutableStateOf(Allowed)
    screen { state }
    fun tap(from: AiAssistConsentState, button: String): List<String> {
      calls.clear()
      state = from
      settle()
      rule.onNodeWithTag("assist-app-$button-$PKG").performClick()
      settle()
      return calls.toList()
    }
    assertEquals("già scelto: niente", emptyList<String>(), tap(Allowed, "allow"))
    assertEquals(emptyList<String>(), tap(NotAsked, "ask"))
    assertEquals(emptyList<String>(), tap(Denied, "deny"))
    assertEquals("Nega blocca davvero", listOf("blocco:true"), tap(Allowed, "deny"))
    assertEquals(listOf("blocco:true"), tap(NotAsked, "deny"))
    assertEquals(listOf("scelta:NotAsked"), tap(Allowed, "ask"))
    assertEquals("sbloccare riporta a «Chiedi», mai a «Consenti»", listOf("blocco:false"), tap(Denied, "ask"))
    assertEquals(listOf("scelta:Allowed"), tap(NotAsked, "allow"))
    assertEquals(listOf("scelta:Allowed"), tap(Denied, "allow"))
  }

  @Test fun oneChoiceOnlyAndEveryButtonExplained() {
    screen { NotAsked }
    rule.onNodeWithText("Può chiedere").assertDoesNotExist()
    rule.onNodeWithText("Blocca app").assertDoesNotExist()
    listOf("allow", "ask", "deny").forEach { button ->
      val described = rule.onNodeWithTag("assist-app-$button-$PKG").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
      assertTrue("$button si spiega: $described", described.orEmpty().joinToString().length > 20)
    }
  }

  @Test fun appsNotInstalledStayAtTheBottom() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          AssistAppsScreen(
            apps = listOf(AssistAppItem("app.assente", "App assente", installed = false, appConsent = Allowed, historyCount = 3),
              AssistAppItem("app.presente", "App presente", installed = true)),
            onBack = {}, onSetAppConsent = { _, _ -> }, onSetBlocked = { _, _ -> }, onSetPageConsent = { _, _ -> }, onSetFileConsent = { _, _ -> },
            onSetMemoryProposalAllowed = { _, _ -> }, onClearHistory = {}, onForgetMemories = {}, onForgetApp = {},
          )
        }
      }
    }
    settle()
    fun top(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    rule.onNodeWithText("Non installate", ignoreCase = true, useUnmergedTree = true).assertIsDisplayed()
    assertTrue(top("App presente") < top("App assente"))
  }

  private companion object {
    /** Pampa Notes: puo' mandare pagina, file e correzioni. */
    const val PKG = "dev.pampa.pampanotes"
  }
}
