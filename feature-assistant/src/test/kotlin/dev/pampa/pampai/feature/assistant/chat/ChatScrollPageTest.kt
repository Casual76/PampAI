package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.mockk.every
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.media.FluidAttachmentPanelTags
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Version
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.Duration
import kotlin.math.abs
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
 * F12.pampai.6b3 (tappa 7, § 2, § 9.7, E-9) · Lo scorrimento sulla **pagina vera `ChatRoute`**
 * pilotata con la regola Compose v2 (`junit4.v2.createAndroidComposeRule`): turni `fluidChatTurn`,
 * `revealTurn` su tutti i percorsi, domanda lunga compatta in cima, risalita di 4 px + 2 s + pillola ↓,
 * tastiera simulata (`questionOnTopWithKeyboard`) + coda, Nota 16 su «Rigenera», rotazione e N-T3.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class ChatScrollPageTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val log = mutableListOf<String>()
  private var topBarPx = 0f
  private var anchoredTopPx = 0f

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun tick(count: Int = 1) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun history(turns: Int): List<Message> = (0 until turns).flatMap { i ->
    val qId = 100L + i * 2
    val aId = 101L + i * 2
    listOf(
      ChatVmFixture.question(qId, "Domanda storica numero $i").copy(parentId = if (i == 0) null else qId - 1),
      ChatVmFixture.answer(aId, qId, "Risposta storica $i: paragrafo di riferimento per riempire la pagina della conversazione."),
    )
  }

  private fun longParagraphs(count: Int, prefix: String = "Paragrafo"): String =
    (1..count).joinToString("\n\n") { "$prefix $it: testo abbastanza lungo da occupare due righe nella colonna di lettura della chat." }

  private fun mountPage(f: ChatVmFixture, reduced: Boolean = false) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        topBarPx = with(rule.density) { FluidScreenDefaults.topBarHeight().toPx() }
        anchoredTopPx = topBarPx + with(rule.density) { ChatTurnTopClearance.toPx() }
        CompositionLocalProvider(
          LocalChatFollowLog provides { line -> log += line },
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
        ) {
          SessionModalRoot(1L) {
            ChatRoute(
              bottomInset = 0.dp,
              backdrops = rememberChatBackdrops(),
              onChip = {},
              onOpenMenu = {},
              onOpenSettings = {},
              viewModel = f.vm,
            )
          }
        }
      }
    }
    tick(60)
  }

  @Test fun recentPageStartsAtGreeting() {
    val chats = (1L..5L).map { ChatVmFixture.conversation(it).copy(title = "Prova $it", updatedAtMillis = it) }
    val f = ChatVmFixture(context(), conversationId = null, verifiedForLayout = true) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(chats)
    }
    every { f.runtime.replies.unread } returns MutableStateFlow(setOf(5L))
    mountPage(f)
    val greeting = rule.onNodeWithTag(EMPTY_GREETING_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("Inizio del saluto a ${greeting.top} sotto la barra a $topBarPx", greeting.top >= topBarPx - 2)
    rule.onNodeWithText("Prova 5").performScrollTo().assertIsDisplayed()
    rule.onNodeWithContentDescription("Nuova risposta").assertIsDisplayed()
  }

  @Test fun waitingForOtherChatsIsExplained() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    val q = dev.pampa.pampai.core.assistant.runtime.AssistantRequest(1L, "Quarta", dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT)
    f.track.value = f.track.value.copy(queued = listOf(dev.pampa.pampai.core.assistant.runtime.QueuedRequest(q, 4L)))
    mountPage(f)
    rule.onNodeWithText("una delle altre chat", substring = true).assertIsDisplayed()
    rule.onNodeWithText("Quarta").assertIsDisplayed()
  }

  private fun composerBounds() = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun dragList(dyPx: Float, steps: Int = 6, settleFrames: Int = 25) {
    val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val start = Offset(root.center.x, root.height * 0.45f)
    val slop = ViewConfiguration.get(rule.activity).scaledTouchSlop.toFloat()
    val sign = if (dyPx >= 0f) 1f else -1f
    val total = dyPx + sign * slop
    val step = total / steps
    rule.onNodeWithTag(CHAT_PAGE_TAG, useUnmergedTree = true).performTouchInput {
      down(start)
      repeat(steps) {
        moveBy(Offset(0f, step))
        advanceEventTime(20)
      }
      up()
    }
    if (settleFrames > 0) tick(settleFrames)
  }

  /** § 9.7.2 · Chat nuova: l'item vivo ha chiave `turn-0` e quando Room scrive non salta la posizione della domanda. */
  @Test
  fun newChatLiveToSavedKeepsTurnZero() {
    val f = ChatVmFixture(context(), conversationId = null, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.runtimeState.value = AssistantState.Answering("Prima domanda nuova", "Sto scrivendo la prima risposta.", ProviderId.GROQ)
    mountPage(f)

    val liveKeyIndex = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IndexForKey))
      .fetchSemanticsNodes().map { it.config[SemanticsProperties.IndexForKey] }
      .first { it("turn-0") >= 0 }
    assertTrue("turn-0 presente in LiveBubble", liveKeyIndex("turn-0") >= 0)
    val topBefore = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNode().boundsInRoot.top

    // Room salva la conversazione 1L con Q1(parentId=null) + A1(parentId=10): la chiave resta "turn-0".
    f.showConversation(1L)
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Prima domanda nuova").copy(parentId = null),
      ChatVmFixture.answer(11, 10, "Sto scrivendo la prima risposta."),
    )
    f.runtimeState.value = AssistantState.Done(
      question = "Prima domanda nuova",
      answer = "Sto scrivendo la prima risposta.",
      chips = emptyList(),
      provider = ProviderId.GROQ,
      mode = dev.antigravity.fluidengine.ai.orchestrator.AskMode.TEXT,
      usage = null,
      toolsUsed = emptyList(),
      durationMillis = 100L,
    )
    tick(40)

    val savedKeyIndex = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IndexForKey))
      .fetchSemanticsNodes().map { it.config[SemanticsProperties.IndexForKey] }
      .first { it("turn-0") >= 0 }
    assertEquals("stesso indice di turn-0", liveKeyIndex("turn-0"), savedKeyIndex("turn-0"))
    val topAfter = rule.onNodeWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNode().boundsInRoot.top
    assertEquals("nessun salto della domanda (prima=$topBefore dopo=$topAfter)", topBefore, topAfter, 2f)
  }

  /** § 9.7.3 · Dopo invio la domanda sale in cima, resta ferma con risposta corta, poi segue quando supera il fondo. */
  @Test
  fun sendPutsQuestionOnTopThenFollows() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(14)
    f.messages.value = before
    mountPage(f)

    rule.onNode(hasSetTextAction()).performTextInput("Domanda nuova in cima")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(10)
    assertTrue("log domanda in cima: $log", log.any { it == "domanda in cima turno=15" })

    val leafId = before.last().id
    val qNew = ChatVmFixture.question(300, "Domanda nuova in cima").copy(parentId = leafId)
    f.messages.value = before + qNew + ChatVmFixture.answer(301, 300, "Risposta corta.", status = MessageStatus.STREAMING)
    tick(90)

    val qBounds = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().last().boundsInRoot
    val composer = composerBounds()
    val dp = rule.density.density
    assertTrue(
      "domanda sotto la barra + clearance 24dp entro 2 dp (DC-V1): top=${qBounds.top / dp}dp atteso=${anchoredTopPx / dp}dp",
      abs(qBounds.top - anchoredTopPx) <= 2f * dp,
    )

    // Risposta cresce poco (resta dentro lo schermo): la domanda non si muove dalla cima.
    f.messages.value = before + qNew + ChatVmFixture.answer(301, 300, "Risposta corta.\n\nSeconda riga breve.", status = MessageStatus.STREAMING)
    tick(40)
    val qBoundsStill = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().last().boundsInRoot
    assertEquals("domanda resta ferma in cima", qBounds.top, qBoundsStill.top, 2f)

    // Risposta supera il fondo: la lista segue e l'ultimo paragrafo sta sopra il composer.
    f.messages.value = before + qNew + ChatVmFixture.answer(301, 300, longParagraphs(22, "Crescita"), status = MessageStatus.DONE)
    tick(120)
    val endNode = rule.onNode(hasText("Crescita 22", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("fine risposta sopra il campo: ${endNode.bottom} <= ${composer.top}", endNode.bottom <= composer.top + 4f)
  }

  /** § 9.7.3 · `revealTurn` sui percorsi: coda (acceso vs spento), modifica, rigenera/varianti/chiedi a. */
  @Test
  fun revealTurnKeysAllPathsAndQueue() {
    val f = ChatVmFixture(context(), verifiedForLayout = true, verifiedProviders = listOf(ProviderId.GEMINI))
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val base = history(12)
    val editable = base[base.size - 2].copy(version = Version(1, 2, null, 999L))
    val lastAnswer = base.last()
    val initialMessages = base.dropLast(2) + editable + lastAnswer
    f.messages.value = initialMessages
    mountPage(f)
    f.vm.onChatVisible()
    tick(10)

    // 2. Invio con Aria al lavoro -> va in coda, NON chiama revealTurn
    f.runtimeState.value = AssistantState.Working("Lavoro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    log.clear()
    rule.onNode(hasSetTextAction()).performTextInput("Domanda in coda 1")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(15)
    assertEquals(1, f.vm.state.value.queued.size)
    assertTrue("in coda non chiama revealTurn: $log", log.none { it.startsWith("domanda in cima") })

    // 3. La domanda in coda parte col seguito ACCESO e compare in Room -> chiama revealTurn!
    f.runtimeState.value = AssistantState.Idle
    f.startNextQueued()
    f.vm.onChatVisible()
    tick(10)
    val qQueued1 = ChatVmFixture.question(500, "Domanda in coda 1").copy(parentId = lastAnswer.id)
    val aQueued1 = ChatVmFixture.answer(501, 500, "Risposta coda 1")
    f.messages.value = initialMessages + qQueued1 + aQueued1
    tick(60)
    assertTrue("coda partita col seguito acceso chiama revealTurn: $log", log.any { it.startsWith("domanda in cima") })

    // 4. Seconda domanda in coda: l'utente risale (seguito SPENTO), poi la coda parte -> NESSUNA chiamata a revealTurn!
    f.runtimeState.value = AssistantState.Working("Lavoro 2", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    rule.onNode(hasSetTextAction()).performTextInput("Domanda in coda 2")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(15)
    assertEquals(1, f.vm.state.value.queued.size)
    dragList(dyPx = 300f)
    tick(20)
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed()
    log.clear()
    f.runtimeState.value = AssistantState.Idle
    f.startNextQueued()
    f.vm.onChatVisible()
    tick(10)
    val qQueued2 = ChatVmFixture.question(502, "Domanda in coda 2").copy(parentId = aQueued1.id)
    f.messages.value = initialMessages + qQueued1 + aQueued1 + qQueued2
    tick(40)
    assertTrue("col seguito spento la coda NON sposta chi legge: $log", log.none { it.startsWith("domanda in cima") })
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed()

    // 5. Torna in fondo con la pillola, poi «Rigenera» («Di nuovo»), variante («Più breve») e «Chiedi a Gemini» -> revealTurn!
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).performClick()
    tick(60)
    log.clear()
    rule.onNodeWithText("Risposta coda 1", substring = true, useUnmergedTree = true).performClick()
    tick(15)
    rule.onNodeWithContentDescription(REGENERATE_LABEL).performClick()
    tick(15)
    rule.onNodeWithText("Di nuovo").performClick()
    tick(25)
    assertTrue("Rigenera chiama revealTurn: $log", log.any { it == "domanda in cima turno=13" })

    log.clear()
    rule.onNodeWithContentDescription(REGENERATE_LABEL).performClick()
    tick(15)
    rule.onNodeWithText("Più breve").performClick()
    tick(25)
    assertTrue("Variante chiama revealTurn: $log", log.any { it == "domanda in cima turno=13" })

    log.clear()
    rule.onNodeWithContentDescription(REGENERATE_LABEL).performClick()
    tick(15)
    rule.onNodeWithText("Chiedi a Gemini").performClick()
    tick(25)
    assertTrue("Chiedi a servizio chiama revealTurn: $log", log.any { it == "domanda in cima turno=13" })

    // 6. «Modifica e rinvia» (via matita) -> revealTurn sul turno modificato
    f.messages.value = initialMessages
    tick(40)
    log.clear()
    rule.onNodeWithTag(EDIT_QUESTION_TAG).performClick()
    tick(10)
    rule.onNode(hasSetTextAction()).performTextInput(" corretta")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(20)
    assertTrue("Modifica e rinvia chiama revealTurn: $log", log.any { it == "domanda in cima turno=12" })
  }

  /** Verifica 5-8 DC-1 · La coda partita subito dopo un turno `Failed` non azzera `awaitingQueuedQuestion` sul vecchio errore. */
  @Test
  fun queuedAfterFailedStillRevealsTurn() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val initialMessages = history(12)
    f.messages.value = initialMessages
    mountPage(f)
    f.vm.onChatVisible()
    tick(10)

    f.runtimeState.value = AssistantState.Working("Lavoro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    rule.onNode(hasSetTextAction()).performTextInput("Domanda in coda dopo errore")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(15)
    assertEquals(1, f.vm.state.value.queued.size)
    log.clear()

    // Il turno precedente fallisce: flushQueue(Failed) fa partire la coda mentre state.live e' ancora il vecchio Failed.
    f.runtimeState.value = AssistantState.Failed("Lavoro", FailureKind.NETWORK, null, null, null, ProviderId.GROQ)
    f.startNextQueued()
    tick(10)
    val qQueued = ChatVmFixture.question(510, "Domanda in coda dopo errore").copy(parentId = initialMessages.last().id)
    val aQueued = ChatVmFixture.answer(511, 510, "Risposta coda dopo errore")
    f.messages.value = initialMessages + qQueued + aQueued
    tick(60)
    assertTrue("coda dopo Failed chiama comunque revealTurn: $log", log.any { it.startsWith("domanda in cima") })
  }

  /** Verifica 5-8 DC-2 · Se `live` torna `Idle` (`null`) dopo essere stato occupato prima di Room, `cancelReveal` chiude l'attesa. */
  @Test
  fun cancelRevealWhenLiveReturnsIdle() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(12)
    f.messages.value = before
    mountPage(f)

    rule.onNode(hasSetTextAction()).performTextInput("Domanda che torna a riposo")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(5)
    f.runtimeState.value = AssistantState.Working("Domanda che torna a riposo", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    // Lo stato torna Idle (`state.live == null`) prima che Room scriva la domanda: `cancelReveal` deve annullare l'ancora.
    f.runtimeState.value = AssistantState.Idle
    tick(10)

    // Un turno arrivato dopo senza un nuovo invio non viene ancorato in cima sotto la barra.
    val qLate = ChatVmFixture.question(520, "Domanda arrivata dopo").copy(parentId = before.last().id)
    val aLate = ChatVmFixture.answer(521, 520, "Risposta corta.")
    f.messages.value = before + qLate + aLate
    tick(60)
    val qBounds = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().last().boundsInRoot
    val dp = rule.density.density
    assertTrue(
      "dopo cancelReveal su Idle la domanda non resta ancorata in cima: top=${qBounds.top / dp}dp bar=${topBarPx / dp}dp",
      qBounds.top > topBarPx + 100f * dp,
    )
  }

  /** § 9.7.3 · Un suggerimento della pagina vuota chiama `revealTurn("turn-0")` tramite `onStarted`. */
  @Test
  fun emptySuggestionRevealsTurnZero() {
    val f = ChatVmFixture(context(), conversationId = null, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    mountPage(f)
    rule.onAllNodesWithTag(SUGGESTION_TAG)[0].performClick()
    tick(25)
    assertEquals(1, f.submitted.size)
    assertTrue("pagina vuota -> turno=1 (turn-0): $log", log.any { it == "domanda in cima turno=1" })
  }

  /** § 9.7.4 · Una domanda lunga mandata sta in cima, compatta («Mostra tutto»), e sotto si vede l'inizio della risposta. */
  @Test
  fun longQuestionCompactAtTopShowsHeader() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(12)
    f.messages.value = before
    mountPage(f)

    val longQ = buildString {
      append("Domanda molto lunga in cima. ")
      while (length < 460) append("Questa frase allunga la domanda oltre i quattrocento caratteri di soglia. ")
    }.trim()
    rule.onNode(hasSetTextAction()).performTextInput(longQ)
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(10)

    val qNew = ChatVmFixture.question(400, longQ).copy(parentId = before.last().id)
    val aNew = ChatVmFixture.answer(401, 400, "Inizio visibile della risposta.", status = MessageStatus.STREAMING)
    f.messages.value = before + qNew + aNew
    tick(90)

    val showAll = rule.onNodeWithText("Mostra tutto", useUnmergedTree = true)
    showAll.assertIsDisplayed()
    val answerStart = rule.onNode(hasText("Inizio visibile della risposta.", substring = true), useUnmergedTree = true)
    answerStart.assertIsDisplayed()
    val composer = composerBounds()
    val qSurface = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().last().boundsInRoot
    val aBounds = answerStart.fetchSemanticsNode().boundsInRoot
    assertTrue("domanda lunga in cima: ${qSurface.top} < ${composer.top * 0.4f}", qSurface.top < composer.top * 0.4f)
    assertTrue("risposta sotto la domanda e sopra il composer: ${aBounds.top} >= ${qSurface.bottom} e ${aBounds.bottom} <= ${composer.top}", aBounds.top >= qSurface.bottom && aBounds.bottom <= composer.top)
  }

  /** § 9.7.5 · Risalita di 4 px durante la risposta -> seguito spento, 2 s ferma, pillola ↓ torna in fondo, ritorno col dito riaggancia. */
  @Test
  fun smallUpDragStopsFollowAndShowsPill() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(4)
    val q = ChatVmFixture.question(600, "Spiegami tutto nel dettaglio").copy(parentId = before.last().id)
    var count = 18
    f.messages.value = before + q + ChatVmFixture.answer(601, 600, longParagraphs(count, "Blocco"), status = MessageStatus.STREAMING)
    mountPage(f)

    // In fondo col seguito acceso: nessuna pillola.
    assertEquals(0, rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size)
    log.clear()

    // Risalita minima di 4 px oltre lo touchSlop.
    dragList(dyPx = 4f, steps = 4)
    tick(20)
    assertTrue("seguito spento registrato: $log", log.any { it.startsWith("seguito spento") })
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed()
    rule.onNodeWithContentDescription(CHAT_JUMP_LABEL).assertIsDisplayed()

    // Ricordiamo la posizione di un paragrafo visibile; la risposta cresce per 2 s (125 frame x 16 ms) -> la lista resta ferma.
    val visibleAnchor = rule.onAllNodes(hasText("Blocco ", substring = true), useUnmergedTree = true).fetchSemanticsNodes().first()
    val anchorText = visibleAnchor.config[SemanticsProperties.Text].first().text.take(18)
    val yBefore = visibleAnchor.boundsInRoot.top
    repeat(10) {
      count += 1
      f.messages.value = before + q + ChatVmFixture.answer(601, 600, longParagraphs(count, "Blocco"), status = MessageStatus.STREAMING)
      tick(13) // 10 * 13 * 16 ms = 2080 ms > 2 s
    }
    val yAfter = rule.onNode(hasText(anchorText, substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    assertEquals("lista ferma per >2s mentre la risposta cresce", yBefore, yAfter, 2f)
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed()

    // Tocco sulla pillola ↓ -> torna in fondo, seguito acceso, pillola sparisce.
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).performClick()
    tick(90)
    assertTrue("seguito acceso registrato: $log", log.any { it.startsWith("seguito acceso") })
    assertEquals("pillola sparita in fondo", 0, rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size)
    rule.onNode(hasText("Blocco $count", substring = true), useUnmergedTree = true).assertIsDisplayed()

    // Nuova risalita -> pillola ricompare; ritorno in fondo col dito -> seguito acceso e pillola sparisce.
    dragList(dyPx = 120f, steps = 6)
    tick(20)
    rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG).assertIsDisplayed()
    dragList(dyPx = -240f, steps = 8)
    tick(40)
    assertEquals("tornando in fondo col dito la pillola sparisce", 0, rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size)
  }

  /** § 9.7.6 · La pillola: mai su pagina vuota, sopra il composer anche a tastiera aperta, istantanea con «Riduci movimento». */
  @Test
  fun jumpPillRulesPositionAndReduced() {
    val f = ChatVmFixture(context(), conversationId = null, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    mountPage(f, reduced = true)
    assertEquals("mai sulla pagina vuota", 0, rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size)

    f.showConversation(1L)
    f.messages.value = history(12)
    tick(60)
    assertEquals("nascosta col seguito acceso", 0, rule.onAllNodesWithTag(CHAT_JUMP_BUTTON_TAG).fetchSemanticsNodes().size)

    // Con «Riduci movimento» entra subito (senza attendere animazioni di comparsa).
    dragList(dyPx = 200f, steps = 4, settleFrames = 0)
    tick(2)
    val pill = rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG)
    pill.assertIsDisplayed()
    val composerClosed = composerBounds()
    val pillClosed = pill.fetchSemanticsNode().boundsInRoot
    assertTrue("pillola sopra il campo: ${pillClosed.bottom} <= ${composerClosed.top}", pillClosed.bottom <= composerClosed.top + 1f)

    // Tastiera simulata aperta: il campo sale e la pillola resta sopra il campo (mai sopra tastiera o campo).
    rule.runOnUiThread { rule.activity.simulateKeyboard(280) }
    tick(30)
    val composerOpen = composerBounds()
    val pillOpen = pill.fetchSemanticsNode().boundsInRoot
    assertTrue("il campo e' salito con la tastiera", composerOpen.top < composerClosed.top - 100f)
    assertTrue("pillola sopra il campo a tastiera aperta: ${pillOpen.bottom} <= ${composerOpen.top}", pillOpen.bottom <= composerOpen.top + 1f)
  }

  /** § 9.7.7 · `questionOnTopWithKeyboard`: tastiera aperta, domanda in cima visibile sopra il campo, crescita sopra la tastiera. */
  @Test
  fun questionOnTopWithKeyboard() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(12)
    f.messages.value = before
    mountPage(f)

    rule.runOnUiThread { rule.activity.simulateKeyboard(260) }
    tick(30)
    val composer = composerBounds()

    rule.onNode(hasSetTextAction()).performTextInput("Domanda a tastiera aperta")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(10)

    val qNew = ChatVmFixture.question(700, "Domanda a tastiera aperta").copy(parentId = before.last().id)
    f.messages.value = before + qNew + ChatVmFixture.answer(701, 700, "Inizio risposta sopra tastiera.", status = MessageStatus.STREAMING)
    tick(90)

    val qBounds = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().last().boundsInRoot
    val dp = rule.density.density
    assertTrue(
      "domanda sotto la barra + clearance 24dp entro 2 dp e visibile sopra il campo: top=${qBounds.top / dp}dp atteso=${anchoredTopPx / dp}dp bottom=${qBounds.bottom} composerTop=${composer.top}",
      abs(qBounds.top - anchoredTopPx) <= 2f * dp && qBounds.bottom <= composer.top,
    )

    // La risposta cresce oltre lo spazio libero sopra la tastiera: il fondo resta sopra il composer alzato.
    f.messages.value = before + qNew + ChatVmFixture.answer(701, 700, longParagraphs(16, "Tastiera"), status = MessageStatus.DONE)
    tick(120)
    val lastPara = rule.onNode(hasText("Tastiera 16", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("fondo risposta sopra il campo alzato: ${lastPara.bottom} <= ${composer.top}", lastPara.bottom <= composer.top + 4f)
  }

  /** § 9.7.7 · `questionOnTopWithKeyboard` con una domanda in coda dopo il turno ancorato. */
  @Test
  fun questionOnTopWithKeyboardAndQueue() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(10)
    f.messages.value = before
    mountPage(f)

    rule.runOnUiThread { rule.activity.simulateKeyboard(240) }
    tick(30)
    val composer = composerBounds()

    // Manda domanda 1 (parte subito -> revealTurn)
    rule.onNode(hasSetTextAction()).performTextInput("Turno ancorato con coda")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(10)

    val qNew = ChatVmFixture.question(710, "Turno ancorato con coda").copy(parentId = before.last().id)
    f.runtimeState.value = AssistantState.Answering("Turno ancorato con coda", "Risposta breve in arrivo.", ProviderId.GROQ)
    f.messages.value = before + qNew + ChatVmFixture.answer(711, 710, "Risposta breve in arrivo.", status = MessageStatus.STREAMING)
    tick(30)

    // Mentre Aria lavora, mette una domanda in coda (item dopo il turno ancorato!).
    rule.onNode(hasSetTextAction()).performTextInput("Seconda in coda visibile")
    tick(5)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(60)

    assertEquals(1, f.vm.state.value.queued.size)
    val qNode = rule.onNode(hasText("Turno ancorato con coda", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("domanda ancorata visibile sopra il campo: bottom=${qNode.bottom} <= ${composer.top}", qNode.bottom <= composer.top)
    val queuedNode = rule.onNode(hasText("Seconda in coda visibile", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("domanda in coda visibile sopra il campo (non spinta sotto dallo spazio del turno): ${queuedNode.bottom} <= ${composer.top}", queuedNode.bottom <= composer.top + 4f)
  }

  /** § 9.7.9 · Nota 16: nel fotogramma del taglio di «Rigenera» su una risposta lunga la domanda non salta e taglia netto. */
  @Test
  fun regenerateNoJumpNota16() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(8)
    val q = ChatVmFixture.question(800, "Domanda da rigenerare").copy(parentId = before.last().id)
    val oldA = ChatVmFixture.answer(801, 800, longParagraphs(14, "Vecchia"))
    f.messages.value = before + q + oldA
    mountPage(f)

    // Apri riga azioni sull'ultima risposta e tocca Rigenera -> Di nuovo
    rule.onNode(hasText("Vecchia 14", substring = true), useUnmergedTree = true).performClick()
    tick(15)
    rule.onNodeWithContentDescription(REGENERATE_LABEL).performClick()
    tick(15)
    rule.onNodeWithText("Di nuovo").performClick()
    tick(5)

    // Room inserisce la nuova versione PENDING (taglio netto via slotCuts)
    val newA = ChatVmFixture.answer(802, 800, "Nuova versione in arrivo.", status = MessageStatus.PENDING)
    f.messages.value = before + q + newA
    var together = 0
    var seenNew = false
    var maxDeltaAfterArrival = 0f
    var prevQTop: Float? = null
    repeat(60) {
      tick(1)
      val oldShown = rule.onAllNodesWithText("Vecchia 14", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
      val newShown = rule.onAllNodesWithText("Nuova versione in arrivo.", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
      if (oldShown > 0 && newShown > 0) together++
      if (newShown > 0) seenNew = true
      val qNodes = rule.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes()
      if (qNodes.isNotEmpty() && rule.onAllNodesWithText("Domanda da rigenerare", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
        val top = qNodes.last().boundsInRoot.top
        prevQTop?.let { p -> maxDeltaAfterArrival = maxOf(maxDeltaAfterArrival, abs(top - p)) }
        prevQTop = top
      }
    }
    val dp = rule.density.density
    assertTrue("nuova versione comparsa", seenNew)
    assertEquals("taglio netto mantenuto (mai vecchia e nuova insieme)", 0, together)
    assertTrue(
      "domanda ancorata sotto la barra + clearance 24dp: top=${prevQTop?.div(dp)}dp atteso=${anchoredTopPx / dp}dp",
      prevQTop != null && abs(prevQTop!! - anchoredTopPx) <= 2f * dp,
    )
    assertTrue("nessun salto > 48 dp tra fotogrammi (Nota 16): ${maxDeltaAfterArrival / dp}dp", maxDeltaAfterArrival <= 48f * dp)
  }

  /** § 9.7.10 · Rotazione a meta' risposta (`StateRestorationTester`): domanda resta in cima e seguito preservato. */
  @Test
  fun rotationMidAnswerKeepsTopAndFollow() {
    val tester = StateRestorationTester(rule)
    var scroll: FluidChatScroll? = null
    var answerHeight by mutableIntStateOf(120)
    rule.mainClock.autoAdvance = false
    tester.setContent {
      val s = rememberFluidChatScroll("rot-chat")
      scroll = s
      ChatFollow(s)
      LazyColumn(state = s.list, modifier = Modifier.fillMaxSize().testTag("rot-list"), contentPadding = PaddingValues(bottom = 120.dp)) {
        items(14, key = { "old-$it" }) { Box(Modifier.fillMaxWidth().height(120.dp)) }
        fluidChatTurn(s, key = "turn-14") {
          Box(Modifier.fillMaxWidth().height(64.dp).testTag("rot-q")) { Text("Domanda rotazione") }
          Spacer(Modifier.height(26.dp))
          Box(Modifier.fillMaxWidth().height(answerHeight.dp)) { Text("Risposta in corso") }
        }
        item(key = KEYBOARD_ITEM_KEY) { Box(Modifier.height(0.dp)) }
      }
    }
    tick(40)
    rule.runOnUiThread { scroll!!.revealTurn("turn-14") }
    tick(60)
    val topBefore = rule.onNodeWithTag("rot-q").fetchSemanticsNode().boundsInRoot.top
    assertTrue("seguito acceso prima della rotazione", scroll!!.following.value)

    tester.emulateSavedInstanceStateRestore()
    tick(40)
    val topAfter = rule.onNodeWithTag("rot-q").fetchSemanticsNode().boundsInRoot.top
    assertEquals("domanda resta in cima dopo rotazione", topBefore, topAfter, 2f)
    assertTrue("seguito preservato dopo rotazione", scroll!!.following.value)

    // Anche con seguito spento (lettore staccato): ripristina seguito spento.
    rule.runOnUiThread { scroll!!.list.dispatchRawDelta(-with(rule.density) { 120.dp.toPx() }) }
    tick(30)
    assertFalse("seguito spento prima della rotazione", scroll!!.following.value)
    tester.emulateSavedInstanceStateRestore()
    tick(40)
    assertFalse("seguito spento preservato dopo rotazione", scroll!!.following.value)
  }

  /** § 9.7.11 · N-T3 sulla pagina vera (normale e con «Riduci movimento»): la riga aperta scorre sopra il campo. */
  @Test
  fun actionsRowRevealOnRealPage() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(4)
    val q = ChatVmFixture.question(900, "Racconta una storia lunga").copy(parentId = before.last().id)
    val a = ChatVmFixture.answer(901, 900, longParagraphs(16, "Storia"))
    f.messages.value = before + q + a
    mountPage(f)

    dragList(dyPx = 90f, steps = 5)
    tick(20)
    rule.onNode(hasText("Storia 14", substring = true), useUnmergedTree = true).performClick()
    tick(120)

    val row = rule.onNodeWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val composer = composerBounds()
    assertTrue("riga azioni N-T3 sopra il campo: ${row.bottom} <= ${composer.top}", row.bottom <= composer.top + 2f)
  }

  /** § 9.7.11 · N-T3 sulla pagina vera con «Riduci movimento»: la riga aperta salta subito sopra il campo. */
  @Test
  fun actionsRowRevealReducedRealPage() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val before = history(4)
    val q = ChatVmFixture.question(900, "Racconta una storia lunga").copy(parentId = before.last().id)
    val a = ChatVmFixture.answer(901, 900, longParagraphs(16, "Storia"))
    f.messages.value = before + q + a
    mountPage(f, reduced = true)

    dragList(dyPx = 90f, steps = 5)
    tick(10)
    rule.onNode(hasText("Storia 14", substring = true), useUnmergedTree = true).performClick()
    tick(5)

    val row = rule.onNodeWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val composer = composerBounds()
    assertTrue("riga azioni N-T3 (riduci movimento) subito sopra il campo: ${row.bottom} <= ${composer.top}", row.bottom <= composer.top + 2f)
  }

  /**
   * F12.pampai.6c («ibrido pulito») · Il «+» sulla pagina vera: `FluidAttachmentPanelHost` accorcia la pagina e ne consuma gli
   * inset in fondo, e il composer aria-minimale (`navigationBarsPadding`, `imePadding`, `ariaBottomClearance`) si posa subito
   * sopra il pannello, con i soli 8 dp del suo margine: niente barra di sistema o tastiera contate due volte. La pillola ↓
   * resta subito sopra il composer, alla stessa distanza di prima. Chiuso il pannello, il composer torna al suo posto.
   */
  @Test
  fun plusPanelUnderComposerAndJumpPill() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = history(12)
    mountPage(f, reduced = true)
    dragList(dyPx = 200f, steps = 4, settleFrames = 0)
    tick(2)
    val dp = rule.density.density
    val pill = rule.onNodeWithTag(CHAT_JUMP_BUTTON_TAG)
    pill.assertIsDisplayed()
    val closed = composerBounds()
    val pillGap = (closed.top - pill.fetchSemanticsNode().boundsInRoot.bottom) / dp
    assertTrue("pillola subito sopra il composer: $pillGap dp", pillGap in 0f..24f)

    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    tick(30)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertIsDisplayed()
    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).assertIsDisplayed()
    val panel = rule.onNodeWithTag(FluidAttachmentPanelTags.Panel, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val open = composerBounds()
    assertEquals("il composer 8 dp sopra il pannello: ${open.bottom} / ${panel.top}", 8f, (panel.top - open.bottom) / dp, 1f)
    // La capsula resta la stessa (il suggerimento della prima volta, se c'era, se ne va aprendo il «+»).
    rule.onNodeWithTag(ACTIONS_HINT_TAG, useUnmergedTree = true).assertDoesNotExist()
    val capsule = rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals("la capsula in fondo al composer", open.bottom, capsule.bottom, 1f)
    assertTrue("il pannello ha sollevato il composer", open.bottom < closed.bottom - 100f * dp)
    pill.assertIsDisplayed()
    val openGap = (open.top - pill.fetchSemanticsNode().boundsInRoot.bottom) / dp
    assertEquals("la pillola resta subito sopra il composer", pillGap, openGap, 1f)

    rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL).performClick()
    tick(30)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertDoesNotExist()
    assertEquals("chiuso, il composer torna giu'", closed.bottom, composerBounds().bottom, 1f)
  }

  /**
   * F12.pampai.6c («ibrido pulito») · Con la tastiera aperta il «+» mette il pannello al suo posto e alla sua altezza: il
   * composer non salta ne' aprendo il pannello ne' mentre la tastiera scende e lo scopre.
   */
  @Test
  fun plusPanelTakesKeyboardPlaceNoJump() {
    val f = ChatVmFixture(context(), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = history(6)
    mountPage(f)
    rule.runOnUiThread { rule.activity.simulateKeyboard(336) }
    tick(30)
    val typing = composerBounds()
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    tick(3)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertExists()
    assertEquals("nessun salto aprendo il pannello", typing.bottom, composerBounds().bottom, 1f)
    rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
    tick(30)
    rule.onNodeWithTag(PLUS_PANEL_TAG).assertIsDisplayed()
    assertEquals("nessun salto mentre la tastiera scende", typing.bottom, composerBounds().bottom, 1f)
  }

}
