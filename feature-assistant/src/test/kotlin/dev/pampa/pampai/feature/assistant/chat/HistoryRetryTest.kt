package dev.pampa.pampai.feature.assistant.chat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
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
import dev.pampa.pampai.feature.assistant.chatPages
import dev.pampa.pampai.feature.assistant.history.DrawerTags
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
 *
 * F6b1, giro 2, punto 1 · Le rotte sono quelle di PampaiRoot ([chatPages]), non una copia di `pausedBehind`. Dalla
 * cronologia, l'app in secondo piano o un'altra pagina sopra fermano il conto come uscire dalla chat: Aria non deve mai
 * rimandare da sola una domanda vecchia quando si torna.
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

  /**
   * Le rotte Home e Conversazioni di PampaiRoot. [restored] e' la pila che il sistema rende all'attivita' ricreata (la
   * `ComposeView` rimessa a mano non la ritrova da sola), come in `PlusAfterRotationTest`.
   */
  @Composable
  private fun Pages(f: ChatVmFixture, restored: Bundle? = null) {
    PampaiTheme(EngineSettings()) {
      val controller = rememberNavController()
      if (restored != null) remember(controller) { controller.restoreState(restored); true }
      nav = controller
      FluidNavHost(navController = nav, startDestination = Routes.Home) {
        chatPages(
          nav = nav,
          chatOf = { f.vm },
          home = { chat, pausedBehind ->
            ChatRoute(0.dp, rememberChatBackdrops(), onChip = {}, onOpenMenu = { nav.navigate(Routes.History) },
              onOpenSettings = { nav.navigate(Routes.Settings) }, pausedBehind = pausedBehind, viewModel = chat)
          },
          history = { chat, finish ->
            PhoneHistoryPage("", {}, onBack = { finish {} }, onNewChat = { finish(chat::newConversation) }, menu = { emptyList() }) {}
          },
        )
        composable(Routes.Settings) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier) }
      }
    }
  }

  /** La chat con la domanda 10 e la risposta 11 fallita per un limite di 75 s, con le rotte Home e Conversazioni di PampaiRoot. */
  private fun mount(): ChatVmFixture {
    val f = ChatVmFixture(rule.activity, verifiedForLayout = true)
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Domanda di prova"),
      ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED),
    )
    f.vm.autoRetryPause = { seconds.receive() }
    rule.setContent { Pages(f) }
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

  private fun settle() {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.waitForIdle()
  }

  private fun go(route: String) {
    rule.runOnIdle { nav.navigate(route) }
    settle()
  }

  private fun back() {
    rule.runOnIdle { nav.popBackStack() }
    settle()
  }

  /** Indietro come lo da' il sistema (il gesto o il tasto), non una scorciatoia sul NavController. */
  private fun systemBack() {
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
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
    systemBack()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(1)
    assertEquals("tornando con Indietro il conto riparte da dov'era", 69, f.vm.autoRetry.value?.secondsLeft)
  }

  @Test
  fun anotherChatFromHistoryStopsIt() {
    val f = mount()
    go(Routes.History)
    rule.runOnIdle { f.vm.open(99L); nav.popBackStack() }
    settle()
    tick(80)
    assertNull("un'altra conversazione ferma il conto della chat lasciata", f.vm.autoRetry.value)
    assertEquals(0, f.submitted.size)
  }

  /** Giro 2, punto 1 · «Nuova chat» toccata davvero nella pagina della cronologia. */
  @Test
  fun newChatFromHistoryStopsIt() {
    val f = mount()
    go(Routes.History)
    rule.onNodeWithTag(DrawerTags.NewChat).performClick()
    settle()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(80)
    assertNull("una chat nuova ferma il conto della chat lasciata", f.vm.autoRetry.value)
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

  /** Giro 2, punto 1 · Conversazioni → Impostazioni: una pagina aperta dalla cronologia ferma il conto. */
  @Test
  fun pageOpenedFromHistoryStopsIt() {
    val f = mount()
    tick(5)
    go(Routes.History)
    go(Routes.Settings)
    assertNull("le impostazioni aperte dalla cronologia fermano il conto", f.vm.autoRetry.value)
    back()
    assertEquals(Routes.History, nav.currentDestination?.route)
    systemBack()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(80)
    assertNull("tornando alla chat il conto non riparte", f.vm.autoRetry.value)
    assertEquals("Aria non rimanda da sola la domanda vecchia", 0, f.submitted.size)
  }

  /** Giro 2, punto 1 · Dalla cronologia l'app va in secondo piano: al ritorno, Indietro non fa ripartire il conto. */
  @Test
  fun backgroundFromHistoryStopsIt() {
    val f = mount()
    tick(5)
    go(Routes.History)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    settle()
    assertNull("in secondo piano il conto si ferma come uscendo dalla chat", f.vm.autoRetry.value)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    settle()
    assertEquals(Routes.History, nav.currentDestination?.route)
    systemBack()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(80)
    assertNull(f.vm.autoRetry.value)
    assertEquals("Aria non rimanda da sola la domanda vecchia", 0, f.submitted.size)
  }

  /** La rotazione con la cronologia aperta non e' un'uscita: il conto resta in pausa e riparte tornando. */
  @Test
  fun rotationOnHistoryKeepsTheHold() {
    val f = mount()
    tick(5)
    go(Routes.History)
    rule.activityRule.scenario.recreate()
    // Dopo la ricreazione l'albero Compose della prova non c'e' piu' (come in `ChatPageTest`): basta il looper.
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("la rotazione non ferma il conto", 70, f.vm.autoRetry.value?.secondsLeft)
  }

  /**
   * Giro 3, punto 5 (verifica 3, rilievo 6) · Cronologia aperta, rotazione: l'attivita' si ricrea davvero, col contenuto
   * rimesso e la pila restituita. Il conto resta in pausa, e la cronologia dell'attivita' nuova deve ancora sapere fermarlo.
   */
  private fun rotateOnHistory(f: ChatVmFixture) {
    tick(5)
    go(Routes.History)
    val saved = rule.runOnIdle { nav.saveState() }
    rule.activityRule.scenario.recreate()
    rule.activityRule.scenario.onActivity { activity -> activity.setContent { Pages(f, saved) } }
    settle()
    assertEquals("la cronologia resta aperta dopo la rotazione", Routes.History, nav.currentDestination?.route)
    assertEquals("la rotazione non ferma il conto", AutoRetryCountdown(11, 70, 10), f.vm.autoRetry.value)
  }

  /** Giro 3, punto 5 · Dopo la rotazione con la cronologia aperta l'app va in secondo piano: il conto si ferma. */
  @Test
  fun rotationThenBackgroundFromHistoryStopsIt() {
    val f = mount()
    rotateOnHistory(f)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    settle()
    assertNull("in secondo piano, anche dopo la rotazione, il conto si ferma", f.vm.autoRetry.value)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    settle()
    systemBack()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(80)
    assertNull(f.vm.autoRetry.value)
    assertEquals("Aria non rimanda da sola la domanda vecchia", 0, f.submitted.size)
  }

  /** Giro 3, punto 5 · Dopo la rotazione con la cronologia aperta, Indietro riporta alla chat e il conto riparte. */
  @Test
  fun rotationThenBackFromHistoryResumesIt() {
    val f = mount()
    rotateOnHistory(f)
    systemBack()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    tick(1)
    assertEquals("tornando con Indietro il conto riparte da dov'era", 69, f.vm.autoRetry.value?.secondsLeft)
  }

  private companion object {
    /** Il corpo di un limite al minuto, lo stesso di `AutoRetryTest`. */
    const val MINUTE = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per minute (RPM): Limit 30, Used 30, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
  }
}
