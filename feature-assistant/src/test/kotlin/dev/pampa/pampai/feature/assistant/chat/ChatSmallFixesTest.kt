package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.overlay.FluidFailureReport
import dev.antigravity.fluidengine.foundation.EngineCompatibility
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.today.TodayTile
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I ritocchi della revisione grafica del 21/12 nella chat: tasti che portano al posto giusto e frasi che si leggono intere. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class ChatSmallFixesTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val context get() = ApplicationProvider.getApplicationContext<Context>()

  private fun host(fontScale: Float = 1f, content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          SessionModalRoot(1L) { content() }
        }
      }
    }
  }

  private fun advance(ms: Long) {
    repeat((ms / 100).toInt()) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(100) }
    rule.waitForIdle()
  }

  private fun chat(f: ChatVmFixture, onSettings: () -> Unit = {}, onUpdate: () -> Unit = {}, onModels: () -> Unit = {}) = host {
    ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = onSettings,
      onOpenModels = onModels, onOpenUpdate = onUpdate, viewModel = f.vm)
  }

  // ---- 1 · l'avviso dell'aggiornamento
  @Test fun updateBannerOpensTheUpdatePage() {
    val f = ChatVmFixture(context, verifiedForLayout = true)
    f.messages.value = listOf(ChatVmFixture.question(1), ChatVmFixture.answer(2, 1, "Risposta di prova"))
    f.remoteStatus.value = RemoteStatus(compatibility = EngineCompatibility.UPDATE_REQUIRED)
    var settings = 0
    var update = 0
    chat(f, onSettings = { settings++ }, onUpdate = { update++ })
    rule.waitForIdle()
    rule.onNodeWithText("Cerca l'aggiornamento").performClick()
    rule.runOnIdle {
      assertEquals("apre la pagina dell'aggiornamento", 1, update)
      assertEquals("non quella delle chiavi", 0, settings)
    }
  }

  // ---- 11 · i secondi dell'attesa
  private fun secondsReadable(provider: ProviderId, seconds: Int) {
    val f = ChatVmFixture(context, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = listOf(ChatVmFixture.question(1), ChatVmFixture.answer(2, 1, "", status = MessageStatus.STREAMING))
    f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda di prova", provider, seconds)
    rule.mainClock.autoAdvance = false
    chat(f)
    advance(1_500)
    val words = "${provider.label} al limite: ${AriaFailures.waitWords(seconds)}"
    val node = rule.onAllNodes(hasText(words, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
    val layout = layouts.first()
    val shown = layout.layoutInput.text.text.substring(0, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    assertTrue("si legge «$shown»", words in shown)
  }

  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun shortWaitIsReadableAt360() = secondsReadable(ProviderId.GROQ, 42)
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun longWaitIsReadableAt360() = secondsReadable(ProviderId.OPENROUTER, 75)

  // ---- 12 · la barra ferma a ogni invio
  private fun barStaysPut() {
    var live by mutableStateOf<AssistantState?>(null)
    rule.mainClock.autoAdvance = false
    host {
      Composer(rememberGlassBackdrop(),
        ChatUiState(settings = AiSettings(enabled = true), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L)), live = live),
        rememberComposerState())
    }
    advance(800)
    fun height() = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot.height
    val still = height()
    live = AssistantState.Working("Domanda di prova", 1, 6, "thinking", 0, ProviderId.GROQ)
    advance(1_500)
    rule.onNodeWithText(AriaChatStrings.composerBusyPlaceholder, useUnmergedTree = true).assertExists()
    assertEquals("la barra non cambia altezza", still, height(), 1f)
  }

  @Test fun barStaysPutAt400() = barStaysPut()
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun barStaysPutAt360() = barStaysPut()
  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun barStaysPutAt320() = barStaysPut()

  // ---- 15 · il modello che non c'e' piu'
  @Test fun missingModelOffersTheChoice() {
    val f = ChatVmFixture(context, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = listOf(ChatVmFixture.question(1),
      ChatVmFixture.answer(2, 1, "", status = MessageStatus.FAILED, failureKind = FailureKind.MODEL_UNAVAILABLE))
    var models = 0
    chat(f, onModels = { models++ })
    rule.waitForIdle()
    rule.onNodeWithText("Scegli il modello").assertIsDisplayed().performClick()
    rule.runOnIdle { assertEquals(1, models) }
  }

  @Test fun otherFailuresDoNotOfferTheModel() {
    host { FailureActionRow(AriaFailures.classify(FailureKind.NETWORK), null, null, true, {}, {}, {}, onModels = {}) }
    rule.waitForIdle()
    rule.onNodeWithText("Scegli il modello").assertDoesNotExist()
  }

  // ---- 16 · il chip del modello col testo grande
  @Test fun modelChipGrowsWithTextAndLeavesRoomForBack() {
    assertEquals(108.dp, modelChipWidth(named = false, fontScale = 1f, screenWidthDp = 400))
    assertEquals(156.dp, modelChipWidth(named = true, fontScale = 1f, screenWidthDp = 400))
    assertTrue(modelChipWidth(named = false, fontScale = 2f, screenWidthDp = 400) >= 170.dp)
    assertTrue("a 320 dp resta il posto per Indietro", modelChipWidth(named = true, fontScale = 2f, screenWidthDp = 320) <= 224.dp)
  }

  @Test fun chipHidesAnUnreadableName() {
    var width by mutableStateOf(70)
    host(fontScale = 2f) {
      Box(Modifier.width(width.dp)) {
        AssistantModelControl("Modello di prova", onClick = {}, identity = ExactModel(ProviderId.GROQ, "modello-di-prova"))
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Modello di prova", useUnmergedTree = true).assertDoesNotExist()
    // TalkBack dice sempre il nome intero.
    rule.onNode(androidx.compose.ui.test.hasContentDescription("Modello: Modello di prova")).assertExists()
  }

  /** Senza un modello scelto: «Conf…» non dice niente, resta il segno dei modelli; se torna il posto torna la scritta. */
  @Test fun chipWithoutAModelIsAMarkWhenNarrow() {
    val label = "Configura un modello"
    var width by mutableStateOf(110)
    host(fontScale = 2f) { Box(Modifier.width(width.dp)) { AssistantModelControl(label, onClick = {}) } }
    rule.waitForIdle()
    rule.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag("aria-art-Models", useUnmergedTree = true).assertExists()
    rule.onNode(androidx.compose.ui.test.hasContentDescription("Modello: $label")).assertExists()
    width = 380
    rule.waitForIdle()
    rule.onNodeWithText(label, useUnmergedTree = true).assertExists()
    rule.onNodeWithTag("aria-art-Models", useUnmergedTree = true).assertDoesNotExist()
  }

  // ---- 18 · un avviso alla volta
  private var hints = 0

  @Test fun offPillStandsAlone() {
    host {
      Composer(rememberGlassBackdrop(),
        ChatUiState(settings = AiSettings(enabled = false), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L))),
        rememberComposerState(), model = ComposerModel(actionsHintSeen = false), actions = ComposerActions(onActionsHintShown = { hints++ }))
    }
    rule.waitForIdle()
    rule.onNodeWithText("Aria è spenta: accendila").assertIsDisplayed()
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals("non visto, quindi non segnato", 0, hints)
  }

  @Test fun hintWaitsForTheKey() {
    var ready by mutableStateOf(false)
    host {
      Composer(rememberGlassBackdrop(),
        ChatUiState(settings = AiSettings(enabled = true), keys = if (ready) mapOf(ProviderId.GROQ to KeyState(true, 1L)) else emptyMap()),
        rememberComposerState(), model = ComposerModel(actionsHintSeen = false), actions = ComposerActions(onActionsHintShown = { hints++ }))
    }
    rule.waitForIdle()
    rule.onNodeWithText("Aggiungi una chiave").assertIsDisplayed()
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    ready = true
    rule.waitForIdle()
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertExists()
    assertEquals(1, hints)
  }

  @Test @Config(qualifiers = "it-rIT-w860dp-h400dp-land-xhdpi") fun hintWaitsInLandscape() {
    host {
      Composer(rememberGlassBackdrop(),
        ChatUiState(settings = AiSettings(enabled = true), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L))),
        rememberComposerState(), model = ComposerModel(actionsHintSeen = false), actions = ComposerActions(onActionsHintShown = { hints++ }))
    }
    rule.waitForIdle()
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    assertEquals(0, hints)
  }

  /** Girato il telefono e usato Aria, tornando in verticale il suggerimento non ricompare. */
  @Test fun hintDoesNotComeBackAfterUse() {
    var high by mutableStateOf(true)
    var seen by mutableStateOf(false)
    val composer = ComposerState()
    host {
      val base = LocalConfiguration.current
      val turned = android.content.res.Configuration(base).apply { screenHeightDp = if (high) 860 else 400 }
      CompositionLocalProvider(LocalConfiguration provides turned) {
        Composer(rememberGlassBackdrop(),
          ChatUiState(settings = AiSettings(enabled = true), keys = mapOf(ProviderId.GROQ to KeyState(true, 1L))),
          composer, model = ComposerModel(actionsHintSeen = seen), actions = ComposerActions(onActionsHintShown = { seen = true }, onSend = { true }))
      }
    }
    fun hint() = rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true)
    rule.waitForIdle()
    hint().assertExists()
    high = false
    rule.waitForIdle()
    hint().assertDoesNotExist()
    high = true
    rule.waitForIdle()
    hint().assertExists()
    high = false
    rule.waitForIdle()
    composer.text = "Domanda di prova"
    rule.waitForIdle()
    rule.onNodeWithContentDescription(AriaChatStrings.send).performClick()
    rule.waitForIdle()
    high = true
    rule.waitForIdle()
    hint().assertDoesNotExist()
  }

  // ---- 19 · «Oggi»
  private val weather = TodayTile("meteo", SmartCard.WeatherNow("Città di prova", "Sereno", "clear", 14.0, "09:00", rainProbability = 20), null, "Meteo", "Meteo", null)
  private val bus = TodayTile("trasporti", SmartCard.BusDepartures("Fermata di prova", listOf(
    SmartCard.BusDepartures.Departure("23", "Capolinea A", 0, source = "live"),
    SmartCard.BusDepartures.Departure("14", "Capolinea B", 7, source = "scheduled"))), null, "Trasporti", "Bus", null)

  private fun today(vararg tiles: TodayTile) {
    host { TodayStrip(TodaySnapshot(tiles.toList(), System.currentTimeMillis()), {}) }
    rule.waitForIdle()
  }
  private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun busMinutesOnScreen() {
    today(weather, bus)
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val eta = rule.onNodeWithText("Adesso", useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("i minuti dell'autobus stanno sullo schermo: ${eta.positionInRoot.x + eta.size.width} / ${screen.right}",
      eta.positionInRoot.x >= 0f && eta.positionInRoot.x + eta.size.width <= screen.right + 1f)
    val a = bounds(todayTileTag("meteo"))
    val b = bounds(todayTileTag("trasporti"))
    if (a.top == b.top) assertEquals("tessere alte uguali", a.height, b.height, 1f)
  }

  @Test fun busMinutesOnScreenAt400() = busMinutesOnScreen()
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun busMinutesOnScreenAt360() = busMinutesOnScreen()
  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun busMinutesOnScreenAt320() = busMinutesOnScreen()
  @Test @Config(qualifiers = "it-rIT-w840dp-h1200dp-xhdpi") fun busMinutesOnScreenOnTablet() = busMinutesOnScreen()

  /** La tessera dice che si tocca: una riga in fondo per chi vede, il ruolo e il nome dell'azione per TalkBack. */
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun tilesSayTheyCanBeTapped() {
    val asked = mutableListOf<String>()
    host { TodayStrip(TodaySnapshot(listOf(weather, bus), System.currentTimeMillis()), { asked += it.section }) }
    rule.waitForIdle()
    val rows = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(TODAY_ASK_TAG), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(2, rows.size)
    assertEquals("alla stessa altezza", rows[0].boundsInRoot.top, rows[1].boundsInRoot.top, 1f)
    listOf("meteo", "trasporti").forEach { section ->
      val tile = rule.onNodeWithTag(todayTileTag(section)).fetchSemanticsNode().config
      assertEquals(androidx.compose.ui.semantics.Role.Button, tile[androidx.compose.ui.semantics.SemanticsProperties.Role])
      assertEquals("chiedere ad Aria", tile[SemanticsActions.OnClick].label)
      rule.onNodeWithTag(todayTileTag(section)).performClick()
    }
    assertEquals(listOf("meteo", "trasporti"), asked)
  }

  /** Con tre tessere la terza spunta dal bordo. */
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xxhdpi") fun thirdTilePeeks() {
    today(weather, bus, weather.copy(section = "calendario"))
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val third = bounds(todayTileTag("calendario"))
    assertTrue("terza tessera a ${third.left}, schermo ${screen.right}", third.left < screen.right - 8f && third.width > 0f)
  }

  @Test @Config(qualifiers = "it-rIT-w840dp-h1200dp-xhdpi") fun lonelyTileFillsTheRow() {
    today(weather)
    val strip = bounds(TODAY_STRIP_TAG)
    assertEquals(strip.width, bounds(todayTileTag("meteo")).width, 1f)
  }

  // ---- 36 · i dettagli dell'errore
  @Test fun serviceMessageGetsAnItalianLine() {
    val report = FluidFailureReport(kind = FailureKind.RATE_LIMITED, provider = ProviderId.OPENROUTER, httpCode = 429, providerMessage = "Rate limit exceeded")
    assertEquals("Rate limit exceeded\nIn italiano: troppe richieste, il limite è stato raggiunto.", report.withMeaning().providerMessage)
    assertEquals("il servizio ha un problema, non dipende da te.", failureMeaning(503, FailureKind.PROVIDER))
    assertEquals("la connessione non funziona.", failureMeaning(null, FailureKind.NETWORK))
    assertNull("senza un messaggio non c'e' niente da spiegare", report.copy(providerMessage = null).withMeaning().providerMessage)
    assertEquals("Boh", FluidFailureReport(kind = FailureKind.UNKNOWN, provider = null, providerMessage = "Boh").withMeaning().providerMessage)
  }
}
