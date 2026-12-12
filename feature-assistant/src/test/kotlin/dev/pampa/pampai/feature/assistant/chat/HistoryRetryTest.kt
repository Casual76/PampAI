package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.history.PhoneHistoryPage
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifica 1 (chat, rilievo 1) · Sul telefono «Conversazioni» e' una pagina sopra la chat. Aprirla fa come il cassetto del
 * tablet: il riprovo da solo si mette in pausa e riparte tornando con Indietro. Scegliere un'altra conversazione lo ferma.
 * Le altre pagine (le impostazioni) lo fermano come prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class HistoryRetryTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val seconds = Channel<Unit>(Channel.UNLIMITED)

  private fun limit(seconds: Int): AssistantState.Failed {
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf(seconds.toString())), MINUTE) as AiError.RateLimited
    return AssistantState.Failed("Domanda di prova", FailureKind.RATE_LIMITED, error, seconds, null, provider = ProviderId.GROQ)
  }

  private lateinit var nav: NavHostController

  /** La chat con la domanda 10 e la risposta 11 fallita per un limite di 75 s, in una pila Home → Conversazioni come in PampaiRoot. */
  private fun mount(): ChatVmFixture {
    val f = ChatVmFixture(rule.activity, verifiedForLayout = true)
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Domanda di prova"),
      ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED),
    )
    f.vm.autoRetryPause = { seconds.receive() }
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        nav = rememberNavController()
        FluidNavHost(navController = nav, startDestination = Routes.Home) {
          composable(Routes.Home) {
            ChatRoute(0.dp, rememberChatBackdrops(), onChip = {}, onOpenMenu = { nav.navigate(Routes.History) },
              onOpenSettings = { nav.navigate(Routes.Settings) },
              pausedBehind = { nav.currentDestination?.route == Routes.History }, viewModel = f.vm)
          }
          composable(Routes.History) {
            PhoneHistoryPage("", {}, onBack = { nav.popBackStack() },
              onNewChat = { f.vm.newConversation(); nav.popBackStack() }, menu = { emptyList() }) {}
          }
          composable(Routes.Settings) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier) }
        }
      }
    }
    rule.waitForIdle()
    rule.runOnIdle {
      f.runtimeState.value = AssistantState.Working("Domanda di prova", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
      f.runtimeState.value = limit(75)
    }
    rule.waitForIdle()
    return f
  }

  private fun tick(n: Int) {
    repeat(n) { seconds.trySend(Unit) }
    rule.waitForIdle()
  }

  private fun go(route: String) {
    rule.runOnIdle { nav.navigate(route) }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.waitForIdle()
  }

  private fun back() {
    rule.runOnIdle { nav.popBackStack() }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.waitForIdle()
  }

  @Test
  fun historyPageHoldsTheCountdownAndBackResumesIt() {
    val f = mount()
    assertEquals(AutoRetryCountdown(11, 75, 10), f.vm.autoRetry.value)
    tick(5)
    assertEquals(70, f.vm.autoRetry.value?.secondsLeft)
    go(Routes.History)
    assertEquals(Routes.History, nav.currentDestination?.route)
    // Fermo, non cancellato. (I secondi del canale non si mandano qui: in pausa restano in coda e li consumerebbe la ripresa.)
    assertEquals("la cronologia mette il conto in pausa", AutoRetryCountdown(11, 70, 10), f.vm.autoRetry.value)
    back()
    tick(1)
    assertEquals("tornando con Indietro il conto riparte da dov'era", 69, f.vm.autoRetry.value?.secondsLeft)
  }

  @Test
  fun anotherChatFromHistoryStopsIt() {
    val f = mount()
    go(Routes.History)
    rule.runOnIdle { f.vm.open(99L); nav.popBackStack() }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    tick(80)
    assertNull("un'altra conversazione ferma il conto della chat lasciata", f.vm.autoRetry.value)
    assertEquals(0, f.submitted.size)
  }

  @Test
  fun settingsStillStopIt() {
    val f = mount()
    go(Routes.Settings)
    assertNull("le altre pagine fermano il conto come prima", f.vm.autoRetry.value)
    back()
    tick(80)
    assertNull(f.vm.autoRetry.value)
    assertEquals(0, f.submitted.size)
  }

  private companion object {
    /** Il corpo di un limite al minuto, lo stesso di `AutoRetryTest`. */
    const val MINUTE = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per minute (RPM): Limit 30, Used 30, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
  }
}
