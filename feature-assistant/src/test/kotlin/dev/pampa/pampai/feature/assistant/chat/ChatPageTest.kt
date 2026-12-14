package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.navigation.compose.rememberNavController
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.chatPages
import dev.pampa.pampai.feature.assistant.history.PhoneHistoryPage
import dev.pampa.pampai.feature.assistant.history.DrawerTags
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F12.pampai.6b1 (§ 1, § 9.1) · La chat su `FluidScreen`: la barra dichiarata, il titolo piccolo, il fondo al primo
 * fotogramma, il seguito di oggi dentro la schermata, la tastiera nella misura, la radice dei vetri.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatPageTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  // Niente `Dispatchers.setMain(Unconfined)` qui: il salto in fondo di FluidFollowBottom riprenderebbe dentro la misura della
  // lista (in Robolectric il filo principale vero lo fa al giro dopo, come sul telefono).

  /** Una conversazione vera: ogni domanda ha per padre la risposta prima (le chiavi dei posti sono il padre e il ruolo). */
  private fun conversation(count: Int): List<Message> = (0 until count).flatMap { i ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, "Risposta $i, abbastanza lunga da occupare una riga intera della pagina."),
    )
  }

  private fun show(f: ChatVmFixture) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun modelAtTopOpensQuickMenu() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = listOf(
      ChatVmFixture.question(1, "Domani vado a Bologna in treno."),
      ChatVmFixture.answer(2, 1, "A che ora parti?"),
      ChatVmFixture.question(3, "Alle 8:40 da Milano Centrale.").copy(parentId = 2L),
      ChatVmFixture.answer(4, 3, "Esci di casa alle 7:50. Con la metro ci metti 25 minuti e hai un po’ di margine per trovare il binario."),
      ChatVmFixture.question(5, "E per il ritorno?").copy(parentId = 4L),
      ChatVmFixture.answer(6, 5, "A che ora pensi di finire a Bologna?"),
    )
    show(f)
    val shots = System.getenv("SCREENSHOT_DIR")
    if (shots != null) rule.onRoot().captureRoboImage(File(shots, "aria-page.png").absolutePath)
    val anchor = rule.onNodeWithTag("aria-toolbar-model", useUnmergedTree = true)
    val bounds = anchor.fetchSemanticsNode().boundsInRoot
    val field = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    assertTrue("modello in alto a destra", bounds.center.x > field.center.x && bounds.bottom < field.top / 3)
    // Verifica 1 (chat, rilievo 6): il comando e' alto 48 dp, e un tocco nel dp sopra il disegno di 46 dp lo apre gia'.
    val layout = anchor.fetchSemanticsNode().size
    assertTrue("altezza ${layout.height / rule.density.density} dp", layout.height / rule.density.density >= 47.9f)
    anchor.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 1f)) }
    rule.onNodeWithText("Tutti i modelli").assertIsDisplayed()
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    rule.onNodeWithText("Tutti i modelli").assertDoesNotExist()
    anchor.performClick()
    rule.onNodeWithText("Tutti i modelli").assertIsDisplayed()
    if (shots != null) rule.onRoot().captureRoboImage(File(shots, "aria-menu.png").absolutePath)
    rule.onNodeWithText("Tutti i modelli").performClick()
    rule.onNodeWithTag("picker-sheet", useUnmergedTree = true).assertExists()
  }

  @Test
  fun editingSurvivesHistoryAndSettings() {
    val message = ChatVmFixture.question(12, "Prova")
    val composer = ComposerState().apply { startEditing(message); text = "Correzione" }
    val bundle = with(ComposerState.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(composer) }
    val restored = requireNotNull(ComposerState.Saver.restore(requireNotNull(bundle)))
    assertEquals("Correzione", restored.text)
    assertEquals(message, restored.editing?.resolve(listOf(message)))
    assertEquals(null, restored.editing?.resolve(listOf(message.copy(conversationId = 99L))))
    assertEquals(null, restored.editing?.resolve(emptyList()))
    restored.cancelEditing(listOf(message))
    assertEquals("Correzione", restored.text)
    assertEquals(null, restored.editing)
  }

  @Test
  fun historyBackKeepsDraftButNewChatClearsIt() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.messages.value = conversation(1)
    lateinit var nav: androidx.navigation.NavHostController
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        nav = rememberNavController()
        FluidNavHost(navController = nav, startDestination = Routes.Home) {
          composable(Routes.Home) {
            ChatRoute(0.dp, rememberChatBackdrops(), onChip = {}, onOpenMenu = { nav.navigate(Routes.History) },
              onOpenSettings = {}, viewModel = f.vm)
          }
          composable(Routes.History) {
            PhoneHistoryPage("", {}, onBack = { nav.popBackStack() },
              onNewChat = { f.vm.newConversation(); nav.popBackStack() }, menu = { emptyList() }) {}
          }
        }
      }
    }
    rule.onNode(hasSetTextAction()).performTextInput("Bozza da conservare")
    fun openHistory() {
      rule.onNodeWithContentDescription("Conversazioni").performClick()
      rule.waitForIdle()
      rule.onNodeWithTag("aria-history-page", useUnmergedTree = true).assertIsDisplayed()
      // FluidPageHost mantiene la pagina sotto per il back predittivo. La pagina coperta
      // è fuori dall'albero accessibile e non deve offrire un campo in cui scrivere.
      assertEquals(Routes.History, nav.currentDestination?.route)
      rule.onNodeWithTag("aria-composer").assertDoesNotExist()
      rule.onNodeWithContentDescription("Allega o scegli").assertDoesNotExist()
    }
    openHistory()
    rule.runOnIdle { nav.popBackStack() }
    rule.onNodeWithText("Bozza da conservare", useUnmergedTree = true).assertIsDisplayed()
    openHistory()
    rule.onNodeWithTag(DrawerTags.NewChat).performClick()
    rule.onNodeWithText("Bozza da conservare", useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag("aria-composer").assertIsDisplayed()
    assertTrue(f.submitted.isEmpty())
  }

  @Test
  fun composerLeavesRoomForHomeGesture() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.messages.value = conversation(1)
    show(f)
    val field = rule.onNodeWithTag("aria-composer").fetchSemanticsNode().boundsInRoot
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val gap = (screen.bottom - field.bottom) / rule.density.density
    assertTrue("margine inferiore $gap dp", gap >= 20f)
  }

  @Test
  fun barHasMenuNewAndTemporaryEye() {
    val f = ChatVmFixture(context(), temporary = true)
    f.messages.value = conversation(1)
    show(f)
    rule.onNodeWithContentDescription("Conversazioni").assertExists()
    rule.onNodeWithContentDescription("Allega o scegli").assertIsDisplayed()
    // R38 (P-82) · «Temporanea» sta nel sottotitolo in linea della barra, unito al titolo in un nodo heading.
    rule.onNodeWithText("Temporanea", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription("Chat temporanea, non resta").performClick()
    rule.waitForIdle()
    assertEquals(TEMPORARY_EXPLANATION, ShadowToast.getTextOfLatestToast())
    rule.onNodeWithContentDescription("Allega o scegli").performClick()
    rule.onNodeWithText("Nuova conversazione").assertExists()
  }

  @Test
  fun normalChatLeavesTitleOutOfToolbar() {
    val f = ChatVmFixture(context())
    f.messages.value = conversation(1)
    show(f)
    // Il titolo è nella cronologia. La barra della chat ordinaria tiene soltanto i comandi.
    assertEquals(0, rule.onAllNodes(hasText("Conversazione di prova")).fetchSemanticsNodes().size)
    // La chat nuova (titolo `None`) non si puo' montare qui: la lista vuota col saluto fa ripartire il seguito dentro la
    // misura (§ 6.4). Resta la regola del sorgente.
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("FluidToolbarTitleMode.None" in page)
  }

  /**
   * Giro 1 (Sonnet M2) · Sulla pagina vera, «Rigenera» arriva a `MessageSlot` col taglio: la risposta vecchia sparisce nel
   * fotogramma in cui compare la nuova, mai le due insieme. Se la pagina non passasse il taglio, il crossfade le terrebbe
   * insieme per qualche fotogramma.
   */
  @Test
  fun regenerateCutsOnThePage() {
    val f = ChatVmFixture(context())
    f.messages.value = listOf(ChatVmFixture.question(10, "Domanda"), ChatVmFixture.answer(11, 10, "Risposta vecchia"))
    show(f)
    rule.onNode(hasText("Risposta vecchia", substring = true)).assertExists()
    rule.mainClock.autoAdvance = false
    // Giro 2 (Sonnet 8, N3): la risposta nuova di «Rigenera» nasce `PENDING` (`ConversationsRepository.startTurn`).
    f.messages.value = listOf(ChatVmFixture.question(10, "Domanda"), ChatVmFixture.answer(12, 10, "Risposta nuova", status = MessageStatus.PENDING))
    var together = 0
    var seenNew = false
    repeat(20) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      rule.mainClock.advanceTimeByFrame()
      val old = rule.onAllNodes(hasText("Risposta vecchia", substring = true)).fetchSemanticsNodes().size
      val new = rule.onAllNodes(hasText("Risposta nuova", substring = true)).fetchSemanticsNodes().size
      if (old > 0 && new > 0) together++
      if (new > 0) seenNew = true
    }
    assertTrue("la risposta nuova compare", seenNew)
    assertEquals("mai le due risposte nello stesso fotogramma", 0, together)
  }

  /** Una chat con la risposta 11 fallita per un limite di 75 s, e il conto del riprovo partito sulla pagina vera. */
  private fun countdownOnThePage(): ChatVmFixture {
    val f = ChatVmFixture(context())
    val seconds = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    f.vm.autoRetryPause = { seconds.receive() }
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Domanda"),
      ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = dev.antigravity.fluidengine.ai.orchestrator.FailureKind.RATE_LIMITED),
    )
    show(f)
    // La Perla e' animata mentre Aria lavora: l'orologio va a mano, la pagina non sarebbe mai «ferma».
    rule.mainClock.autoAdvance = false
    f.runtimeState.value = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    rule.mainClock.advanceTimeByFrame()
    val error = dev.antigravity.fluidengine.ai.net.AiErrorMapper.map(429, mapOf("retry-after" to listOf("75")), """{"error":{"message":"requests per minute (RPM)"}}""")
    f.runtimeState.value = AssistantState.Failed("Domanda", dev.antigravity.fluidengine.ai.orchestrator.FailureKind.RATE_LIMITED, error, 75, null, provider = ProviderId.GROQ)
    repeat(5) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      rule.mainClock.advanceTimeByFrame()
    }
    assertEquals(75, f.vm.autoRetry.value?.secondsLeft)
    return f
  }

  /**
   * Giro 2 (Opus 7) · La rotazione sulla `ChatRoute` vera: l'attivita' si ricrea, la pagina legge `isChangingConfigurations`
   * in `ON_STOP` e in `onDispose`, e il conto resta (in pausa). Un'uscita vera dalla pagina invece lo ferma.
   */
  @Test
  fun rotationOnThePageKeepsCountdown() {
    val f = countdownOnThePage()
    rule.activityRule.scenario.recreate()
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("la rotazione non toglie il conto", 75, f.vm.autoRetry.value?.secondsLeft)
  }

  @Test
  fun leavingThePageStopsCountdown() {
    val f = countdownOnThePage()
    rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("l'app va dietro: il conto si ferma", null, f.vm.autoRetry.value)
  }

  /**
   * § 9.1.3–5 · Il fondo e il seguito dentro `FluidScreen`. Le prove dinamiche (aprire 40 messaggi in fondo, la risposta che
   * cresce e il dito che stacca, la riga dei controlli che riporta in cima) **non si possono pilotare in Robolectric**: col
   * dispatcher delle prove Compose l'effetto di `FluidFollowBottom` riprende dentro la misura della lista quando un item si
   * compone (`performMeasureAndLayout called during measure layout`, da `FluidFollowBottom.jumpToEnd`); col
   * `StandardTestDispatcher` lo stato del ViewModel non arriva piu' alla pagina. Sul telefono gli effetti riprendono al
   * fotogramma dopo. Si guardano nel collaudo (passi 1 e 2) e sono la richiesta di prova P-45 all'engine. Qui la struttura:
   * la lista della schermata e' quella di `FluidChatScroll`, il seguito e' montato, e finche' la lista non e' in fondo la
   * schermata (lista e composer) non si disegna.
   */
  @Test
  fun followBottomRunsOnTheScreenList() {
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("val listState = scroll.list" in page && "ChatFollow(scroll)" in page)
    val follow = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatFollow.kt").readText()
    assertTrue("il seguito dell'engine dentro ChatFollow", "FluidFollowBottom(scroll)" in follow)
    val screen = page.substringAfter("FluidScreen(")
    assertTrue("la lista di FluidChatScroll, non una nuova", "listState = listState," in screen.substringBefore("toolbar ="))
    assertTrue("il primo fotogramma e' gia' in fondo", ".drawWithContent { if (scroll.positioned) drawContent() }" in screen.substringBefore("toolbar ="))
    assertTrue("turni con fluidChatTurn", "fluidChatTurn(scroll, key = turn.key)" in page)
    assertTrue("domanda in cima con revealTurn", "scroll.revealTurn(key)" in page)
    assertTrue("pillola ↓ nell'overlay", "ChatJumpButton(" in page)
    assertFalse("nessuna chiamata a revealLatest nella chat", "revealLatest" in page)
  }

  /**
   * Giro 1 (Opus 9, Sonnet B) · La tastiera e' **l'ultimo** item della lista: lo dice la lista stessa (l'indice della sua
   * chiave subito dopo l'ultima risposta), non una stringa del sorgente. Che non si legga in composizione resta una regola
   * del sorgente (Robolectric non fa salire la tastiera: collaudo, passo della tastiera).
   */
  @Test
  fun keyboardItemLastAndWithoutSemantics() {
    val f = ChatVmFixture(context())
    val messages = conversation(3)
    f.messages.value = messages
    show(f)
    val indexOf = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IndexForKey)).fetchSemanticsNodes()
      .map { it.config[SemanticsProperties.IndexForKey] }
      .first { it(KEYBOARD_ITEM_KEY) >= 0 }
    val keyboard = indexOf(KEYBOARD_ITEM_KEY)
    val turns = chatTurns(messages)
    assertEquals("la tastiera subito dopo l'ultimo turno", indexOf(turns.last().key) + 1, keyboard)
    assertTrue("e dopo ogni turno", turns.all { indexOf(it.key) < keyboard })
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    val list2 = page.substringAfter("FluidScreen(")
    assertTrue("misurata", list2.contains("windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))"))
    val modifierOfScreen = list2.substringAfter("modifier = Modifier").substringBefore("toolbar =")
    assertFalse("mai imePadding sulla schermata", "imePadding" in modifierOfScreen)
    assertFalse("niente semantica sull'item della tastiera", list2.substringAfter("item(key = KEYBOARD_ITEM_KEY)").substringBefore("}").contains("semantics"))
    // La tastiera non si legge in composizione: niente getBottom nella pagina.
    assertFalse("WindowInsets.ime.getBottom" in page)
  }

  /**
   * Giro 1 (Opus 9) · Le tre garanzie dei vetri della radice, montate con vetri finti ([rememberRootGlass]): il cassetto
   * rifrange la chat (o il fondale al primo fotogramma), mai se stesso; sulla home modali e notifiche rifrangono la pila chat
   * + cassetto; sulle altre pagine la pagina davanti.
   */
  @Test
  fun rootGlassKeepsItsThreeGuarantees() {
    var glass: List<dev.pampa.pampai.feature.assistant.RootGlass> = emptyList()
    lateinit var canvas: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
    lateinit var page: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
    lateinit var drawer: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
    rule.setContent {
      canvas = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
      page = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
      drawer = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
      glass = listOf(
        dev.pampa.pampai.feature.assistant.rememberRootGlass(null, canvas, drawer, onHome = true),
        dev.pampa.pampai.feature.assistant.rememberRootGlass(page, canvas, drawer, onHome = true),
        dev.pampa.pampai.feature.assistant.rememberRootGlass(page, canvas, drawer, onHome = false),
      )
    }
    rule.waitForIdle()
    val (firstFrame, home, other) = glass
    assertTrue("al primo fotogramma il cassetto rifrange il fondale", firstFrame.drawer === canvas)
    assertTrue("il cassetto rifrange la chat", home.drawer === page)
    assertTrue("mai se stesso", glass.none { it.drawer === drawer })
    assertTrue("sulla home la pila chat + cassetto", home.modals !== page && home.modals !== drawer && home.modals !== canvas)
    assertTrue("sulle altre pagine la pagina", other.modals === page)
    val root = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt").readText()
    assertTrue("la radice usa la regola", "rememberRootGlass(chrome.activeBackdrop.value, chatBackdrops.canvas, drawerBackdrop" in root)
    assertTrue("il cassetto si registra a parte", ".fluidGlassModalObscured().glassBackdropSource(drawerBackdrop)" in root)
    val backdrops = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatBackdrops.kt").readText()
    assertFalse("niente corpo e pila di PampAI", "val body" in backdrops || "val chrome" in backdrops)
    assertFalse("ChatTopBar non c'e' piu'", File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatTopBar.kt").exists())
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 2) · Una risposta che fallisce con un pezzo di testo gia' scritto, in fondo
   * alla pagina: la sua ultima fila di tasti deve finire sopra il campo, con una fila («Riprova · Dettagli», senza rete) e
   * con due («Apri le chiavi», poi «Riprova · Dettagli», il limite del giorno). Il bordo basso dell'ultimo tasto sta sopra il
   * bordo alto del campo. La pagina parte corta (in Robolectric il salto della lista appena aperta cade dentro la misura,
   * vedi sopra) e cresce tutta insieme al fallimento: l'ultimo item esce di vista e l'engine scorre in fondo animato.
   */
  private fun failAtTheBottom(failed: (String) -> AssistantState.Failed, kind: dev.antigravity.fluidengine.ai.orchestrator.FailureKind) {
    val f = ChatVmFixture(context())
    val before = conversation(1)
    val question = ChatVmFixture.question(200, "Quante pale ha un mulino?").copy(parentId = before.last().id)
    f.messages.value = before + question + ChatVmFixture.answer(201, 200, status = MessageStatus.PENDING)
    show(f)
    rule.mainClock.autoAdvance = false
    f.runtimeState.value = AssistantState.Working("Quante pale ha un mulino?", 1, 6, "thinking", 0, ProviderId.GROQ, dev.antigravity.fluidengine.ai.provider.ModelTier.CHAT)
    repeat(30) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      rule.mainClock.advanceTimeByFrame()
    }
    val partial = (1..24).joinToString("\n\n") { "Paragrafo $it della risposta interrotta dal limite, abbastanza lungo da andare a capo." }
    f.runtimeState.value = failed(partial)
    f.messages.value = before + question + ChatVmFixture.answer(201, 200, partial, status = MessageStatus.FAILED, failureKind = kind)
    repeat(180) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      rule.mainClock.advanceTimeByFrame()
    }
    val details = rule.onAllNodes(hasText("Dettagli"), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
    val field = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("l'ultimo tasto (fino a ${details.bottom}) sta sopra il campo (da ${field.top})", details.bottom <= field.top)
  }

  @Test
  fun oneRowOfFailureButtonsAboveField() = failAtTheBottom(
    { partial -> AssistantState.Failed("Quante pale ha un mulino?", dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NETWORK, null, null, partial, provider = ProviderId.GROQ) },
    dev.antigravity.fluidengine.ai.orchestrator.FailureKind.NETWORK,
  )

  @Test
  fun twoRowsOfFailureButtonsAboveField() {
    val error = dev.antigravity.fluidengine.ai.net.AiErrorMapper.map(429, mapOf("retry-after" to listOf("420")), """{"error":{"message":"tokens per day (TPD)"}}""")
    failAtTheBottom(
      { partial -> AssistantState.Failed("Quante pale ha un mulino?", dev.antigravity.fluidengine.ai.orchestrator.FailureKind.RATE_LIMITED, error, 420, partial, provider = ProviderId.GROQ) },
      dev.antigravity.fluidengine.ai.orchestrator.FailureKind.RATE_LIMITED,
    )
  }

  private fun context() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

  /** Una risposta lunga come quella del copione `lungo` (circa 4.000 caratteri, con elenco, tabella e codice), inventata. */
  private val longAnswer: String = buildString {
    append("## Una risposta lunga di prova\n\n")
    repeat(26) { i ->
      append("Paragrafo ${i + 1}: una frase di prova abbastanza lunga da andare a capo piu' volte sulla pagina del telefono, senza dati veri.\n\n")
    }
    append("- primo punto\n- secondo punto\n- terzo punto\n\n")
    append("| Colonna A | Colonna B |\n|---|---|\n| 1 | 2 |\n\n")
    append("```kotlin\nfun prova() = 42\n```\n")
  }

  /**
   * F12.pampai.6b3 (§ 7, N-T2 della `.6b2`) · Con una risposta molto lunga (tre volte quella di `lungo`) il campo, «+» e il
   * microfono restano nell'albero unito: nodi loro, non nascosti, sullo schermo, col loro tocco (o la scrittura). Sul Tab
   * l'albero di `agent-device` non li riportava: al PC ci sono, quindi non e' la semantica di PampAI (si guarda con TalkBack
   * vero nel collaudo, E1). La pagina parte corta e cresce, come in [failAtTheBottom].
   */
  @Test
  fun longAnswerKeepsComposerReachable() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    val before = conversation(1)
    f.messages.value = before
    show(f)
    rule.mainClock.autoAdvance = false
    val question = ChatVmFixture.question(200, "Raccontami tutto").copy(parentId = before.last().id)
    f.messages.value = before + question + ChatVmFixture.answer(201, 200, List(3) { longAnswer }.joinToString("\n\n"))
    repeat(120) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      rule.mainClock.advanceTimeByFrame()
    }
    assertTrue("la risposta e' davvero lunga", f.messages.value.last().text.length > 10_000)
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
    listOf(
      "il campo" to rule.onNode(hasSetTextAction()),
      "«+»" to rule.onNodeWithContentDescription(PLUS_LABEL),
      "il microfono" to rule.onNodeWithContentDescription(AriaChatStrings.voiceStart),
    ).forEach { (name, node) ->
      node.assertIsDisplayed()
      val found = node.fetchSemanticsNode()
      assertFalse("$name nascosto", androidx.compose.ui.semantics.SemanticsProperties.HideFromAccessibility in found.config)
      val acts = androidx.compose.ui.semantics.SemanticsActions.OnClick in found.config || androidx.compose.ui.semantics.SemanticsActions.SetText in found.config
      assertTrue("$name si tocca", acts)
      assertTrue("$name sullo schermo: ${found.boundsInRoot}", found.boundsInRoot.bottom <= screen.bottom && found.boundsInRoot.top >= screen.top)
    }
  }


  /** La pila Home → Conversazioni / Impostazioni di PampaiRoot, con la chat vera nella Home. */
  private fun mountWithPages(f: ChatVmFixture): () -> androidx.navigation.NavHostController {
    lateinit var nav: androidx.navigation.NavHostController
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          nav = rememberNavController()
          FluidNavHost(navController = nav, startDestination = Routes.Home) {
            // Le rotte di PampaiRoot (giro 2, punto 1), non una copia di `pausedBehind`.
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
    }
    rule.waitForIdle()
    return { nav }
  }

  /**
   * Verifica 1 (chat, rilievo 4) · Dalla pagina «Conversazioni» si sceglie un'altra chat (come fa `finish { chat.open(id) }` in
   * PampaiRoot): la bozza della chat lasciata non passa e si apre quella scelta.
   */
  @Test
  fun otherChatFromHistoryOpensItWithoutTheDraft() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.messages.value = conversation(1)
    val nav = mountWithPages(f)
    rule.onNode(hasSetTextAction()).performTextInput("Bozza della chat 1")
    rule.onNodeWithContentDescription("Conversazioni").performClick()
    rule.waitForIdle()
    assertEquals(Routes.History, nav().currentDestination?.route)
    rule.runOnIdle {
      f.vm.open(2L)
      f.showConversation(2L)
      nav().popBackStack()
    }
    rule.waitForIdle()
    io.mockk.verify { f.runtime.selectConversation(2L) }
    rule.onNodeWithText("Bozza della chat 1", useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag("aria-composer").assertIsDisplayed()
    assertTrue(f.submitted.isEmpty())
  }

  /**
   * Verifica 1 (chat, rilievo 4) · Il giro vero: si comincia a modificare l'ultima domanda, si aprono le impostazioni e si torna
   * con Indietro. Resta una modifica (la pillola «Modifico il messaggio») e l'invio e' una correzione, non una domanda nuova.
   */
  @Test
  fun editingSurvivesARealTripToSettings() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = listOf(
      ChatVmFixture.question(100, "Domanda da correggere").copy(version = dev.pampa.pampai.core.assistant.db.Version(1, 2, null, 4L)),
      ChatVmFixture.answer(101, 100, "Risposta di prova."),
    )
    val nav = mountWithPages(f)
    rule.onNodeWithTag(EDIT_QUESTION_TAG).performClick()
    rule.onNodeWithText("Modifico il messaggio", useUnmergedTree = true).assertExists()
    rule.onNode(hasSetTextAction()).performTextReplacement("Domanda corretta")
    rule.runOnIdle { nav().navigate(Routes.Settings) }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.onNodeWithTag("aria-composer").assertDoesNotExist()
    rule.runOnIdle { nav().popBackStack() }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.onNodeWithText("Modifico il messaggio", useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Domanda corretta", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    val request = f.submitted.single()
    assertEquals("e' la correzione della domanda 100", dev.pampa.pampai.core.assistant.db.Anchor.Edit(100L), request.anchor)
    assertEquals("Domanda corretta", request.question)
  }

  /**
   * Verifica 1 (impostazioni, rilievo 10) · Si sceglie un modello nel menu della barra in alto: la domanda dopo, nella chat
   * aperta, parte con quel modello.
   */
  @Test
  fun modelChosenInPickerIsUsedByTheNextQuestion() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = conversation(1)
    val first = dev.pampa.pampai.core.assistant.runtime.ExactModel(ProviderId.GROQ, "qwen/qwen3-32b")
    val second = dev.pampa.pampai.core.assistant.runtime.ExactModel(ProviderId.GROQ, "llama-3.3-70b-versatile")
    // La selezione si prende una volta: `every { f.runtime.modelSelection.choose(…) }` registrerebbe di nuovo la catena e
    // sostituirebbe la selezione del runtime con un'altra finta.
    val selection = f.runtime.modelSelection
    @Suppress("UNCHECKED_CAST")
    val picker = selection.state as kotlinx.coroutines.flow.MutableStateFlow<dev.pampa.pampai.core.assistant.runtime.ModelPickerState>
    picker.value = dev.pampa.pampai.core.assistant.runtime.ModelPickerState(
      options = listOf(first, second).map { dev.pampa.pampai.core.assistant.runtime.ModelOption(it, it.model, dev.pampa.pampai.core.assistant.runtime.ImageCapability.NO) },
      last = dev.pampa.pampai.core.assistant.runtime.ModelPolicy(first),
    )
    io.mockk.every { selection.choose(any(), any(), any()) } answers {
      val chat = firstArg<Long?>()
      val policy = dev.pampa.pampai.core.assistant.runtime.ModelPolicy(secondArg())
      picker.value = picker.value.copy(choices = if (chat == null) picker.value.choices else picker.value.choices + (chat to policy), last = policy)
    }
    show(f)
    rule.onNodeWithTag("aria-toolbar-model", useUnmergedTree = true).performClick()
    rule.onNode(hasText("llama", substring = true, ignoreCase = true) and androidx.compose.ui.test.hasClickAction()).performClick()
    rule.waitForIdle()
    io.mockk.verify { selection.choose(1L, second, false) }
    rule.onNode(hasSetTextAction()).performTextInput("Quale treno prendo?")
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(second, f.submitted.single().modelPolicy?.identity)
  }
}
