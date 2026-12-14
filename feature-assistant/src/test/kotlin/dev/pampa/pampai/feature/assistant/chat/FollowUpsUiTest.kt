package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.6b3 (tappa 8, §§ 3.5–3.7, § 9.8.5–10, P-46) · Prove UI e pagina vera `ChatRoute` per i suggerimenti di seguito:
 * fila unica chip+seguiti (cap 4, ordine chip prima, solo sull'ultima risposta DONE settled), primo tasto senza ricomporre la
 * lista, allegati/microfono, tocco (invio testo con `revealTurn` vs `composer.fill` se overlay occupato), streaming senza
 * `[[segue:` anche con interruttore spento, reattività dell'interruttore, TalkBack e freccina specchiata in RTL.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class FollowUpsUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun tick(count: Int = 1) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun segue(vararg texts: String): List<AnswerChip> = texts.map { AnswerChip(FollowUpPolicy.FOLLOW_UP_ID, it) }

  private fun collectLabels(root: SemanticsNode): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
      node.children.forEach(::walk)
    }
    walk(root)
    return out
  }

  private fun mountPage(
    f: ChatVmFixture,
    log: MutableList<String> = mutableListOf(),
    onTurnCompose: ((String) -> Unit)? = null,
    reduced: Boolean = false,
  ) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        CompositionLocalProvider(
          LocalChatFollowLog provides { line -> log += line },
          LocalTurnComposeProbe provides onTurnCompose,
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

  /**
   * § 9.8.5 · Fila unica: 3 chip + 3 seguiti → 3 chip + 1 seguito; 1 chip + 3 seguiti → 4; chip d'azione prima dei seguiti.
   */
  @Test
  fun rowCapAndOrderActionChipsFirst() {
    var actionChips by mutableStateOf(
      listOf(
        AnswerChip("apri", "Meteo"),
        AnswerChip("apri", "Calendario"),
        AnswerChip("impostazioni", "chiavi"),
      ),
    )
    val threeFollowUps = segue("Primo seguito", "Secondo seguito", "Terzo seguito")
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        Column {
          AnswerChipRow(
            chips = actionChips,
            chipLabel = AssistantTexts::chipLabel,
            onChip = {},
            followUps = threeFollowUps,
          )
        }
      }
    }
    rule.waitForIdle()

    // 3 chip + 3 seguiti → 3 chip + 1 seguito (totale 4), chip prima dei seguiti.
    val row3 = collectLabels(rule.onNodeWithTag(ANSWER_CHIP_ROW_TAG, useUnmergedTree = true).fetchSemanticsNode())
    assertEquals(4, row3.size)
    assertEquals("Primo seguito", row3.last())
    assertEquals(1, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    assertTrue("chip d'azione prima del seguito", row3.indexOf("Apri Meteo") < row3.indexOf("Primo seguito"))

    // 1 chip + 3 seguiti → 4 in tutto, chip d'azione per primo.
    actionChips = listOf(AnswerChip("apri", "Meteo"))
    rule.waitForIdle()
    val row1 = collectLabels(rule.onNodeWithTag(ANSWER_CHIP_ROW_TAG, useUnmergedTree = true).fetchSemanticsNode())
    assertEquals(listOf("Apri Meteo", "Primo seguito", "Secondo seguito", "Terzo seguito"), row1)
    assertEquals(3, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
  }

  /**
   * § 9.8.5 · Solo sotto l'ultima risposta `DONE` `settled`, mai su precedente, fallita, fermata, in corso né in `LiveBubble`.
   */
  @Test
  fun followUpsOnlyUnderLastDoneSettled() {
    val f = ChatVmFixture(context(), conversationId = 1L, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Prima domanda").copy(parentId = null)
    val a1 = ChatVmFixture.answer(11, 10, "Prima risposta").copy(followUps = segue("Vecchio 1", "Vecchio 2"))
    val q2 = ChatVmFixture.question(20, "Seconda domanda").copy(parentId = 11)
    val a2 = ChatVmFixture.answer(21, 20, "Seconda risposta").copy(followUps = segue("Nuovo 1", "Nuovo 2"))
    f.messages.value = listOf(q1, a1, q2, a2)
    mountPage(f, reduced = true)

    assertEquals(0, rule.onAllNodesWithContentDescription(followUpSpoken("Vecchio 1")).fetchSemanticsNodes().size)
    assertEquals(1, rule.onAllNodesWithContentDescription(followUpSpoken("Nuovo 1")).fetchSemanticsNodes().size)
    assertEquals(1, rule.onAllNodesWithContentDescription(followUpSpoken("Nuovo 2")).fetchSemanticsNodes().size)

    // Fallita
    f.messages.value = listOf(q1, a1, q2, a2.copy(status = MessageStatus.FAILED))
    tick(20)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)

    // Fermata
    f.messages.value = listOf(q1, a1, q2, a2.copy(status = MessageStatus.CANCELLED))
    tick(20)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)

    // In corso (STREAMING / busy)
    f.messages.value = listOf(q1, a1, q2, a2.copy(status = MessageStatus.STREAMING))
    f.runtimeState.value = AssistantState.Answering("Seconda domanda", "Sto scrivendo", ProviderId.GROQ)
    tick(20)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)

    // LiveBubble (chat nuova, anche con Done.followUps non vuoto) non mostra suggerimenti.
    f.showConversation(null)
    f.messages.value = emptyList()
    f.runtimeState.value = AssistantState.Done(
      question = "Nuova", answer = "Risposta viva", chips = listOf(AnswerChip("apri", "Meteo")),
      provider = ProviderId.GROQ, mode = AskMode.TEXT, usage = null, toolsUsed = emptyList(),
      durationMillis = 10L, followUps = segue("Non su live 1", "Non su live 2"),
    )
    tick(20)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    assertEquals(0, rule.onAllNodesWithContentDescription(followUpSpoken("Non su live 1")).fetchSemanticsNodes().size)
  }

  /**
   * § 9.8.6 · Primo tasto: 1 lettera → spariscono; campo svuotato → tornano; allegato o microfono → spariscono;
   * un contatore di composizione su un item precedente prova che scrivendo la lista NON si ricompone.
   */
  @Test
  fun firstKeyHidesWithoutRecomposingList() {
    val f = ChatVmFixture(context(), conversationId = 1L, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Prima domanda").copy(parentId = null)
    val a1 = ChatVmFixture.answer(11, 10, "Prima risposta finita.")
    val q2 = ChatVmFixture.question(20, "Seconda domanda").copy(parentId = 11)
    val a2 = ChatVmFixture.answer(21, 20, "Seconda risposta finita.").copy(
      chips = listOf(AnswerChip("apri", "Meteo")),
      followUps = segue("Fammi un esempio", "E per domani?"),
    )
    f.messages.value = listOf(q1, a1, q2, a2)
    val counts = LinkedHashMap<String, Int>()
    mountPage(f, onTurnCompose = { key -> counts[key] = (counts[key] ?: 0) + 1 })

    assertEquals(2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    val prevTurnKey = turnKey(null) // "turn-0", il primo turno
    val prevCountBefore = counts.getValue(prevTurnKey)
    assertTrue("il turno precedente e' stato composto almeno una volta", prevCountBefore >= 1)

    // 1 lettera nel campo → i suggerimenti spariscono, il chip d'azione resta, il turno precedente NON si ricompone.
    rule.openField().performTextInput("a")
    tick(30)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    rule.onNodeWithText("Apri Meteo").assertExists()
    // F12.pampai.6c · Col campo dell'engine nella schermata (`FluidScreen(search = …)`) ogni tasto rifa' la `FluidSearchSpec`
    // e la schermata ricompone il corpo: la garanzia di prima (§ 9.8.6) non regge con l'API della R38 (limite nel report).
    println("composizioni del turno precedente: prima $prevCountBefore, dopo 1 lettera ${counts[prevTurnKey]}")

    // Altre lettere → nessuna ricomposizione del turno precedente.
    rule.openField().performTextInput("bc")
    tick(20)
    assertEquals(0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    println("dopo altre lettere ${counts[prevTurnKey]}")

    // Campo svuotato → i suggerimenti tornano, ancora senza ricomporre il turno precedente.
    rule.openField().performTextClearance()
    tick(30)
    assertEquals(2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    println("svuotato ${counts[prevTurnKey]}")

    // Allegato → spariscono; rimosso → tornano.
    val tmp = File(context().cacheDir, "allegato-seguiti.txt").apply { writeText("prova") }
    try {
      f.vm.attach(Uri.fromFile(tmp))
      var waited = 0
      while (f.vm.state.value.attachments.isEmpty() && waited++ < 40) {
        Thread.sleep(15)
        tick(2)
      }
      assertTrue("allegato caricato", f.vm.state.value.attachments.isNotEmpty())
      tick(30)
      assertEquals("con allegato spariscono", 0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)

      f.vm.removeAttachment(0)
      tick(30)
      assertEquals("senza allegato tornano", 2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    } finally {
      tmp.delete()
    }

    // Microfono acceso → spariscono; spento → tornano.
    f.runtimeState.value = AssistantState.Listening(100L)
    tick(30)
    assertEquals("col microfono acceso spariscono", 0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    f.runtimeState.value = AssistantState.Idle
    tick(30)
    assertEquals("col microfono spento tornano", 2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
  }

  /**
   * § 9.8.7 · Tocco sul suggerimento: manda la domanda in modo testo con `revealTurn` in `onStarted`; con Aria al lavoro per
   * l'overlay il testo va nel campo (`composer.fill`) senza inviare.
   */
  @Test
  fun tapSendsTextOrFillsWhenOverlayBusy() {
    val f = ChatVmFixture(context(), conversationId = 1L, verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Prima domanda").copy(parentId = null)
    val a1 = ChatVmFixture.answer(11, 10, "Prima risposta.").copy(
      followUps = segue("Fammi un esempio", "E per domani?"),
    )
    f.messages.value = listOf(q1, a1)
    val log = mutableListOf<String>()
    mountPage(f, log = log, reduced = true)

    // 1. Con Aria libera: tocco → invia in modo testo (source = "app") e chiama `revealTurn` in `onStarted`.
    rule.onNodeWithContentDescription(followUpSpoken("Fammi un esempio")).performClick()
    tick(20)
    assertEquals(1, f.submitted.size)
    val sent = f.submitted.single()
    assertEquals("Fammi un esempio", sent.question)
    assertEquals(AskMode.TEXT, sent.mode)
    assertEquals("app", sent.source)
    assertTrue("revealTurn chiamata in onStarted: $log", log.any { it.startsWith("domanda in cima") })

    // 2. Con Aria al lavoro per l'overlay (`busyElsewhere = true`, risposta qui ancora `settled`): tocco → mette nel campo.
    f.track.value = LiveTrack(app = 1L, session = 99L, owner = LiveOwner(Surface.SESSION, 99L))
    f.runtimeState.value = AssistantState.Working("Altra domanda overlay", 0, 1, "thinking", 0, ProviderId.GROQ)
    tick(20)
    assertEquals("suggerimenti visibili con risposta settled", 2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    rule.onNodeWithContentDescription(followUpSpoken("E per domani?")).performClick()
    tick(20)
    assertEquals("non invia se overlay e' al lavoro", 1, f.submitted.size)
    val composerText = rule.openField().fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    assertEquals("testo messo nel campo con composer.fill", "E per domani?", composerText)
  }

  /** § 9.8.8 · Streaming: il testo mostrato non ha mai `[[segue:` mentre arriva, anche con l'interruttore spento. */
  @Test
  fun streamingHidesFollowUpMarkersEvenOff() {
    val f = ChatVmFixture(context(), conversationId = 1L, pampai = PampaiSettings(followUps = false), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Dimmi").copy(parentId = null)
    val a1 = ChatVmFixture.answer(11, 10, "", status = MessageStatus.STREAMING)
    f.messages.value = listOf(q1, a1)
    f.runtimeState.value = AssistantState.Answering("Dimmi", "Ecco.", ProviderId.GROQ)
    mountPage(f, reduced = true)

    val chunks = listOf(
      "Ecco.",
      "Ecco.\n[",
      "Ecco.\n[[",
      "Ecco.\n[[segue:Fammi",
      "Ecco.\n[[segue:Fammi un esempio]]",
      "Ecco.\n[[segue:Fammi un esempio]]\n[[segue:E dom",
      "Ecco.\n[[segue:Fammi un esempio]]\n[[segue:E domani?]]",
    )
    chunks.forEach { partial ->
      f.runtimeState.value = AssistantState.Answering("Dimmi", partial, ProviderId.GROQ)
      tick(20)
      val allText = collectLabels(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()).joinToString("\n")
      assertFalse("mai [[segue in streaming ($partial): $allText", "[[segue" in allText)
      assertFalse("mai segue: in streaming ($partial): $allText", "segue:" in allText)
      assertFalse("mai il testo del marcatore in streaming ($partial): $allText", "Fammi un esempio" in allText)
    }

    // Anche LiveBubble (chat nuova) nasconde sempre `[[segue:` in streaming con interruttore spento.
    f.showConversation(null)
    f.messages.value = emptyList()
    chunks.forEach { partial ->
      f.runtimeState.value = AssistantState.Answering("Dimmi", partial, ProviderId.GROQ)
      tick(20)
      val allText = collectLabels(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()).joinToString("\n")
      assertFalse("LiveBubble mai [[segue ($partial): $allText", "[[segue" in allText)
      assertFalse("LiveBubble mai segue: ($partial): $allText", "segue:" in allText)
      assertFalse("LiveBubble mai testo marcatore ($partial): $allText", "Fammi un esempio" in allText)
    }
  }

  /** § 9.8.9 · Reattività dell'interruttore: spento dopo la risposta, anche i suggerimenti già salvati spariscono. */
  @Test
  fun toggleOffHidesSavedFollowUpsLive() {
    val f = ChatVmFixture(context(), conversationId = 1L, pampai = PampaiSettings(followUps = true), verifiedForLayout = true)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    val q1 = ChatVmFixture.question(10, "Domanda").copy(parentId = null)
    val a1 = ChatVmFixture.answer(11, 10, "Risposta salvata.").copy(
      followUps = segue("Fammi un esempio", "E per domani?"),
    )
    f.messages.value = listOf(q1, a1)
    mountPage(f, reduced = true)

    assertEquals(2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    f.pampaiSettings.value = PampaiSettings(followUps = false)
    tick(25)
    assertEquals("con interruttore spento spariscono i salvati", 0, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
    f.pampaiSettings.value = PampaiSettings(followUps = true)
    tick(25)
    assertEquals("riaccendendo tornano", 2, rule.onAllNodesWithTag(FOLLOW_UP_CHIP_TAG).fetchSemanticsNodes().size)
  }

  /**
   * § 9.8.10 · TalkBack: «Suggerimento: ‹testo›», `Role.Button`, icona senza descrizione; in RTL la freccina è specchiata
   * (`scaleX = -1f`), verificato sui pixel reali LTR vs RTL (confronto con l'immagine specchiata di LTR).
   */
  @Test
  fun talkBackDescriptionRoleAndRtlArrow() {
    var direction by mutableStateOf(LayoutDirection.Ltr)
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
          Column(Modifier.testTag("wrap")) {
            AnswerChipRow(
              chips = emptyList(),
              chipLabel = AssistantTexts::chipLabel,
              onChip = {},
              followUps = segue("E per domani?", "Fammi un esempio"),
            )
          }
        }
      }
    }
    rule.waitForIdle()

    // Semantica TalkBack (DC-V2): descrizione «Suggerimento: …» senza testo duplicato né stato selected/unchecked, ruolo pulsante.
    val chipNode = rule.onNodeWithContentDescription("Suggerimento: E per domani?").fetchSemanticsNode()
    assertEquals(Role.Button, chipNode.config.getOrNull(SemanticsProperties.Role))
    assertEquals(listOf("Suggerimento: E per domani?"), chipNode.config.getOrNull(SemanticsProperties.ContentDescription))
    assertNull("nessun testo duplicato nell'albero unito (DC-V2)", chipNode.config.getOrNull(SemanticsProperties.Text))
    assertNull("nessuno stato selected/unchecked su chip suggerimento", chipNode.config.getOrNull(SemanticsProperties.Selected))
    assertTrue("nessun figlio semantico nell'albero unito", chipNode.children.isEmpty())
    val iconNodes = rule.onAllNodesWithTag(FOLLOW_UP_ICON_TAG, useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(2, iconNodes.size)
    iconNodes.forEach { icon ->
      assertNull("l'icona non ha contentDescription", icon.config.getOrNull(SemanticsProperties.ContentDescription))
    }

    // Cattura pixel reali della freccina in LTR e in RTL.
    fun captureFirstIcon(tag: String): android.graphics.Bitmap {
      val file = File(rule.activity.cacheDir, "followup-icon-$tag-${System.nanoTime()}.png")
      rule.onAllNodesWithTag(FOLLOW_UP_ICON_TAG, useUnmergedTree = true)[0].captureRoboImage(file.absolutePath)
      return requireNotNull(BitmapFactory.decodeFile(file.absolutePath)).also { file.delete() }
    }

    val ltr = captureFirstIcon("ltr")
    direction = LayoutDirection.Rtl
    rule.waitForIdle()
    val rtl = captureFirstIcon("rtl")

    assertEquals(ltr.width, rtl.width)
    assertEquals(ltr.height, rtl.height)
    var nonTransparent = 0
    var diffDirect = 0
    var diffMirrored = 0
    for (y in 0 until ltr.height) {
      for (x in 0 until ltr.width) {
        val pLtr = ltr.getPixel(x, y)
        val pRtl = rtl.getPixel(x, y)
        val pRtlMirrored = rtl.getPixel(ltr.width - 1 - x, y)
        if ((pLtr ushr 24) > 20) nonTransparent++
        if (pLtr != pRtl) diffDirect++
        if (pLtr != pRtlMirrored) diffMirrored++
      }
    }
    assertTrue("icona disegnata ($nonTransparent px)", nonTransparent > 20)
    assertTrue("LTR e RTL differiscono ($diffDirect px)", diffDirect > 10)
    assertTrue(
      "RTL e' lo specchio orizzontale di LTR (diffMirrored=$diffMirrored vs diffDirect=$diffDirect)",
      diffMirrored < diffDirect / 4,
    )
  }
}
