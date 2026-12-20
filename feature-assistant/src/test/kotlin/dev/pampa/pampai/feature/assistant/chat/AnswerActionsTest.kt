package dev.pampa.pampai.feature.assistant.chat

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.awaitCancellation
import org.robolectric.annotation.GraphicsMode
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.db.Version
import dev.pampa.pampai.core.assistant.runtime.LOCAL_OUTCOME
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 1, § 7.1, § 9.1, § 9.6) · La riga delle azioni a richiesta su ogni risposta riuscita, i menu di
 * «Rigenera ▾», di «⋯» e della pressione lunga, le azioni di TalkBack, il contrasto delle icone, «Seleziona testo».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AnswerActionsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private fun show(f: ChatVmFixture, toolbar: TextContextMenuProvider? = null) {
    rule.setContent {
      val content: @androidx.compose.runtime.Composable () -> Unit = {
        PampaiTheme(EngineSettings()) {
          SessionModalRoot(1L) {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = { chips += it }, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
        }
      }
      if (toolbar != null) {
        CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbar) { content() }
      } else {
        content()
      }
    }
    rule.waitForIdle()
  }

  private val chips = mutableListOf<AnswerChip>()

  private fun chat(vararg answers: String): List<Message> = answers.flatMapIndexed { i, text ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, text),
    )
  }

  private fun rows() = rule.onAllNodesWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNodes()

  /** Le etichette dei tasti della riga aperta, nell'ordine. */
  private fun buttons(): List<String> = rule.onNodeWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNode().children
    .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() }

  /**
   * Il tocco sul testo della risposta, nell'albero non unito: il nodo unito della bolla comprende anche la riga aperta, e il
   * suo centro puo' cadere su un tasto.
   */
  private fun tapAnswer(text: String) {
    rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
  }

  /** § 9.1.1 · Nessuna riga a riposo; un tocco sull'ultima mostra Copia, Rigenera, Condividi e Altre azioni; frecce, «Riprova» e «Dettagli» restano. */
  @Test
  fun rowHiddenUntilTapEvenOnLast() {
    val f = ChatVmFixture(context)
    val versioned = ChatVmFixture.answer(103, 102, "Seconda risposta, con due versioni.").copy(version = Version(1, 2, null, 105))
    f.messages.value = chat("Prima risposta, riuscita.") + listOf(ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L), versioned)
    show(f)
    assertTrue("nessuna riga a riposo", rows().isEmpty())
    assertTrue("le frecce delle versioni restano", rule.onAllNodes(hasText("2", substring = true) and hasText("/", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    tapAnswer("Seconda risposta")
    assertEquals(listOf(COPY_LABEL, READ_LABEL, REGENERATE_LABEL, SHARE_LABEL, MORE_LABEL), buttons())
  }

  @Test
  fun failedAnswerKeepsRetryAndDetails() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Risposta riuscita.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    show(f)
    rule.onNodeWithText("Riprova").assertExists()
    rule.onNodeWithText("Dettagli").assertExists()
    assertTrue("Condividi anche sotto una fallita", rule.onAllNodesWithTag(SHARE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }

  /** § 9.1.2 · Il tocco apre, il secondo chiude, un'altra risposta prende la riga; una domanda nuova o un'altra conversazione la chiudono. */
  @Test
  fun tapMovesAndClosesTheRow() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.")
    show(f)
    tapAnswer("Prima risposta")
    assertEquals(1, rows().size)
    tapAnswer("Prima risposta")
    assertTrue(rows().isEmpty())
    tapAnswer("Prima risposta")
    tapAnswer("Seconda risposta")
    assertEquals("una riga sola", 1, rows().size)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.", "Terza risposta.")
    rule.waitForIdle()
    assertTrue("una domanda nuova la chiude", rows().isEmpty())
    tapAnswer("Terza risposta")
    assertEquals(1, rows().size)
    f.showConversation(2L)
    rule.waitForIdle()
    f.showConversation(1L)
    rule.waitForIdle()
    assertTrue("cambiando conversazione si azzera", rows().isEmpty())
  }

  /** § 9.1.3 · Un tocco su un chip fa solo la sua cosa: niente riga. */
  @Test
  fun chipTapOpensNoRow() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Ecco il meteo.").copy(chips = listOf(AnswerChip("apri", "Meteo"))),
    )
    show(f)
    rule.onNodeWithText("Apri Meteo", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertTrue(rows().isEmpty())
  }

  /**
   * R38 (P-43) · La pressione lunga su una risposta finita attiva la selezione nativa (Copia una porzione, Seleziona tutto
   * e `selectionActions`), senza aprire la riga azioni; il tocco singolo continua ad aprire/chiudere la riga; «⋯» apre
   * `answerMenu` senza «Seleziona testo» e senza riferimenti residui a `SelectTextSheet`.
   */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(shadows = [QuietMagnifier::class])
  fun nativeSelectionCopiesAndOffersActions() {
    var menu: TextContextMenuDataProvider? = null
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    val session = object : TextContextMenuSession { override fun close() {} }
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima **risposta** di prova.", "Seconda risposta.")
    show(f, toolbar = toolbar)
    val node = rule.onNode(
      hasText("risposta", substring = true) and hasText("Prima", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
      useUnmergedTree = true,
    ).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    rule.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
    val layout = layouts.single()
    val idx = layout.layoutInput.text.text.indexOf("risposta") + 2
    val point = node.positionInRoot + layout.getBoundingBox(idx).center
    rule.onRoot().performTouchInput { longClick(point) }
    rule.waitUntil(3_000) { menu != null }
    assertTrue("la selezione nativa non apre la riga azioni", rows().isEmpty())
    val items = rule.runOnIdle { menu!!.data().components.filterIsInstance<TextContextMenuItem>() }
    val labels = items.map { it.label }
    assertTrue("manca Seleziona tutto: $labels", items.any { it.label.contains("tutto", true) || it.label.contains("all", true) })
    assertTrue("manca $COPY_PLAIN_LABEL: $labels", COPY_PLAIN_LABEL in labels)
    assertTrue("manca $READ_LABEL: $labels", READ_LABEL in labels)
    assertTrue("manca $NEW_CHAT_LABEL: $labels", NEW_CHAT_LABEL in labels)
    rule.runOnIdle { items.single { it.label.equals("Copia", true) || it.label.equals("Copy", true) }.onClick(session) }
    rule.waitForIdle()
    assertEquals("copiata la parola selezionata", "risposta", clipboard())
    rule.runOnIdle { items.single { it.label == COPY_PLAIN_LABEL }.onClick(session) }
    rule.waitForIdle()
    assertEquals("Prima risposta di prova.", clipboard())
    // Il tocco singolo apre la riga, e «⋯» mostra `answerMenu` senza «Seleziona testo».
    tapAnswer("Seconda risposta")
    assertEquals(1, rows().size)
    rule.onNodeWithTag(MORE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText(COPY_PLAIN_LABEL).assertExists()
    rule.onNodeWithText(READ_LABEL).assertExists()
    rule.onNodeWithText(NEW_CHAT_LABEL).assertExists()
    rule.onNodeWithText("Seleziona testo").assertDoesNotExist()
    val chatRoute = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    val actionsFile = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerActions.kt").readText()
    assertFalse("SelectTextSheet" in chatRoute)
    assertFalse("SelectTextSheet" in actionsFile)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(shadows = [QuietMagnifier::class])
  fun noMenuWhileAriaWrites() {
    var menu: TextContextMenuDataProvider? = null
    val toolbar = object : TextContextMenuProvider {
      override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        menu = dataProvider
        awaitCancellation()
      }
    }
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Sto scrivendo la risposta", status = MessageStatus.STREAMING),
    )
    f.runtimeState.value = AssistantState.Answering("Domanda 1", "Sto scrivendo la risposta", ProviderId.GROQ)
    show(f, toolbar = toolbar)
    rule.onNodeWithText("Sto scrivendo", substring = true, useUnmergedTree = true).performTouchInput { longClick() }
    rule.waitForIdle()
    assertTrue("nessuna selezione nativa mentre Aria scrive", menu == null)
    rule.onNodeWithText(COPY_PLAIN_LABEL).assertDoesNotExist()
    assertTrue(rows().isEmpty())
    // Giro 1 di correzioni (nota 6 dell'interfaccia): anche un tocco sulla risposta che arriva non apre la riga.
    tapAnswer("Sto scrivendo")
    assertTrue("nessuna riga sotto la risposta che arriva", rows().isEmpty())
  }

  /** § 9.1.5 · TalkBack: le azioni su ogni risposta finita, anche senza la riga (senza «Seleziona testo»). */
  @Test
  fun talkBackActionsWithoutTheRow() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.")
    show(f)
    val labels = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
      .map { node -> node.config[SemanticsActions.CustomActions].map { it.label } }
      .filter { COPY_PLAIN_LABEL in it }
    assertEquals("su tutte e due le risposte", 2, labels.size)
    labels.forEach {
      assertTrue("$it", it.containsAll(listOf(COPY_LABEL, COPY_PLAIN_LABEL, READ_LABEL, REGENERATE_LABEL, SHARE_LABEL, NEW_CHAT_LABEL)))
      assertFalse("Seleziona testo" in it)
    }
  }

  /** § 9.1.6 · DC-4 e DC-3: nessun pollice e nessun «Pensa di più», nella pagina e nei menu aperti. */
  @Test
  fun noThumbsAndNoThinkMore() {
    val f = ChatVmFixture(context)
    f.aiSettings.value = f.aiSettings.value.copy(enabled = true)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.")
    show(f)
    val forbidden = listOf("Mi piace", "Non mi piace", "👍", "👎", "Pensa di più")
    fun check(where: String) {
      val nodes = rule.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = true).fetchSemanticsNodes()
      val words = nodes.flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
          node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
          node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
      }
      forbidden.forEach { word -> assertFalse("$where: «$word»", words.any { word in it }) }
    }
    check("a riposo")
    tapAnswer("Seconda risposta")
    check("riga aperta")
    rule.onNodeWithTag(REGENERATE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Di nuovo").assertExists()
    check("menu di Rigenera")
    rule.activity.onBackPressedDispatcher.onBackPressed()
    rule.waitForIdle()
    rule.onNodeWithTag(MORE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText(COPY_PLAIN_LABEL).assertExists()
    check("menu Altre azioni")
  }

  /**
   * § 9.1.7 · Il colore delle icone dai colori del tema: almeno 4,5:1 sul fondale della chat, in chiaro e in scuro (e 7:1 sul
   * colore dichiarato, il margine per l'antialiasing del tratto sottile). La misura sui pixel e' del collaudo.
   */
  @Test
  fun iconContrastInBothThemes() {
    val measured = HashMap<dev.antigravity.fluidengine.foundation.ThemeMode, Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>>()
    val modes = listOf(dev.antigravity.fluidengine.foundation.ThemeMode.LIGHT, dev.antigravity.fluidengine.foundation.ThemeMode.DARK)
    rule.setContent {
      modes.forEach { mode ->
        PampaiTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
          measured[mode] = answerActionTint(enabled = true) to chatBackground()
        }
      }
    }
    rule.waitForIdle()
    modes.forEach { mode ->
      val (tint, background) = measured.getValue(mode)
      val ratio = contrastRatio(tint.compositeOver(background), background)
      // I numeri per il report (G4): l'alfa scelta e il rapporto fra il colore dichiarato e il fondale del tema.
      println("contrasto $mode: alfa=${"%.2f".format(java.util.Locale.ROOT, tint.alpha)} rapporto=${"%.2f".format(java.util.Locale.ROOT, ratio)}:1")
      assertTrue("$mode: $ratio", ratio >= 7.0)
    }
  }

  /** § 9.1.8 · Un comando rapido non ha Rigenera; con Aria al lavoro altrove Rigenera e' spento, Copia no. */
  @Test
  fun quickCommandHasNoRegenerate() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Timer di 10 minuti avviato.")
    f.runs.value = listOf(localRun(101))
    show(f)
    tapAnswer("Timer di 10 minuti")
    assertEquals(listOf(COPY_LABEL, READ_LABEL, SHARE_LABEL, MORE_LABEL), buttons())
  }

  /**
   * Giro 1 di correzioni (rilievo 4 della logica, § 5.4) · Una risposta della ricerca: la riga la riconosce dal `Run` con
   * l'esito che scrive `acceptResearch` (la costante del core, `ResearchAcceptanceTest`), e «Rigenera ▾» non ha varianti.
   */
  @Test
  fun researchRunHasNoVariants() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Risposta dalle fonti.")
    f.runs.value = listOf(localRun(101).copy(outcome = dev.pampa.pampai.core.assistant.runtime.RESEARCH_OUTCOME))
    show(f)
    tapAnswer("Risposta dalle fonti")
    rule.onNodeWithTag(REGENERATE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Di nuovo").assertExists()
    rule.onNodeWithText("Più breve").assertDoesNotExist()
  }

  @Test
  fun busyElsewhereDisablesRegenerate() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.")
    show(f)
    tapAnswer("Prima risposta")
    // Aria lavora per l'overlay: la chat non lo mostra, ma «Rigenera» aspetta.
    f.track.value = f.track.value.copy(owner = dev.pampa.pampai.core.assistant.runtime.LiveOwner(dev.pampa.pampai.core.assistant.tools.Surface.SESSION, null))
    f.runtimeState.value = AssistantState.Working("Altro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    rule.waitForIdle()
    val regenerate = rule.onNodeWithTag(REGENERATE_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("Rigenera spento", SemanticsProperties.Disabled in regenerate.config)
    val copy = rule.onNodeWithTag(COPY_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertFalse("Copia acceso", SemanticsProperties.Disabled in copy.config)
    // Giro 1 di correzioni (nota 6 dell'interfaccia, § 9.1.8): con Aria al lavoro altrove «Leggi» resta acceso.
    val read = rule.onNodeWithTag(READ_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertFalse("Leggi acceso", SemanticsProperties.Disabled in read.config)
  }

  /**
   * Giro 1 di correzioni (rilievo 2 dell'interfaccia) · Un tocco su un tasto spento non chiude la riga: «Rigenera» con Aria al
   * lavoro altrove (e il suo menu non si apre), la freccia «‹» della prima versione.
   */
  @Test
  fun offButtonKeepsTheRow() {
    val f = ChatVmFixture(context)
    val versioned = ChatVmFixture.answer(101, 100, "Prima risposta, la prima di due.").copy(version = Version(1, 2, null, 105))
    f.messages.value = listOf(ChatVmFixture.question(100, "Domanda 0"), versioned)
    show(f)
    tapAnswer("Prima risposta")
    assertEquals(1, rows().size)
    rule.onNodeWithContentDescription("Versione precedente", useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals("la freccia ferma non chiude la riga", 1, rows().size)
    f.track.value = f.track.value.copy(owner = dev.pampa.pampai.core.assistant.runtime.LiveOwner(dev.pampa.pampai.core.assistant.tools.Surface.SESSION, null))
    f.runtimeState.value = AssistantState.Working("Altro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    rule.waitForIdle()
    rule.onNodeWithTag(REGENERATE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals("Rigenera spento non chiude la riga", 1, rows().size)
    rule.onNodeWithText("Di nuovo").assertDoesNotExist()
  }

  /**
   * R38 (P-43) · Con la selezione nativa nella bolla nessuna ancora `fluidContextMenuAnchor` sta sulla bolla (non si gonfia
   * al contatto), e il menu di «Rigenera» per TalkBack mantiene la sua ancora dedicata alta zero.
   */
  @Test
  fun oneAnchorOnTheBubble() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta, da toccare.")
    show(f)
    val bubble = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasText("Prima risposta", substring = true))
    val rest = bubble.fetchSemanticsNode().boundsInRoot.width
    rule.mainClock.autoAdvance = false
    bubble.performTouchInput { down(center) }
    rule.mainClock.advanceTimeBy(600)
    val pressed = bubble.fetchSemanticsNode().boundsInRoot.width
    bubble.performTouchInput { cancel() }
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    assertEquals("nessun gonfiore sulla bolla", rest, pressed, 0.5f)
    val anchor = rule.onNodeWithTag(REGENERATE_TALKBACK_ANCHOR_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertEquals(0f, anchor.boundsInRoot.height)
  }

  /**
   * Giro 1 di correzioni (nota 3 dell'interfaccia) · TalkBack: su una risposta fermata col suo testo l'azione si chiama
   * «Riprova» (il menu che apre), e la bolla non ha un «tocca due volte» muto. Su una riuscita il doppio tocco apre e chiude
   * la riga.
   */
  @Test
  fun talkBackRetryAndDoubleTap() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Risposta riuscita.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Mezza risposta fermata", status = MessageStatus.CANCELLED),
    )
    show(f)
    val stopped = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and hasText("Mezza risposta", substring = true)).fetchSemanticsNode()
    val labels = stopped.config[SemanticsActions.CustomActions].map { it.label }
    assertTrue("$labels", RETRY_LABEL in labels && REGENERATE_LABEL !in labels)
    assertFalse("nessun tocco muto", SemanticsActions.OnClick in stopped.config)
    // La fermata ha sempre la sua riga; la riuscita parte chiusa.
    val before = rows().size
    val done = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasText("Risposta riuscita", substring = true))
    done.performSemanticsAction(SemanticsActions.OnClick)
    rule.waitForIdle()
    assertEquals("il doppio tocco apre", before + 1, rows().size)
    rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasText("Risposta riuscita", substring = true)).performSemanticsAction(SemanticsActions.OnClick)
    rule.waitForIdle()
    assertEquals("e chiude", before, rows().size)
  }

  /**
   * Giro 1 di correzioni (nota 6 dell'interfaccia, § 9.1.3) · Un tocco su un link apre il link e non la riga; un tocco
   * sull'intestazione «Ci ho lavorato» fa la sua cosa e non apre la riga.
   */
  @Test
  fun linkAndHeaderOpenNoRow() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("[la pagina di prova](https://example.com/pampai/prova)")
    f.runs.value = listOf(localRun(101).copy(outcome = "ok", steps = 1, startedAtMillis = 0L, finishedAtMillis = 4_000L, provider = ProviderId.GROQ, chatModel = "modello-di-prova",
      tools = listOf(dev.pampa.pampai.core.assistant.tools.PampaiToolTrace("meteo_previsioni", "{}", 100, true, 10, ""))))
    show(f)
    rule.onNodeWithText("la pagina di prova", substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    val opened = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity
    assertEquals("il link si apre", "https://example.com/pampai/prova", opened?.dataString)
    assertTrue("il link non apre la riga", rows().isEmpty())
    rule.onNode(androidx.compose.ui.test.hasContentDescription("Ci ho lavorato", substring = true)).performClick()
    rule.waitForIdle()
    assertTrue("l'intestazione non apre la riga", rows().isEmpty())
  }

  /** Giro 1 di correzioni (nota 6 dell'interfaccia) · Con «Riduci movimento» la riga compare di colpo, al primo fotogramma. */
  @Test
  fun reducedMotionRowAtOnce() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta, senza movimento.")
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        androidx.compose.runtime.CompositionLocalProvider(
          dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy provides dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy(durationScale = 0f),
        ) {
          SessionModalRoot(1L) {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.autoAdvance = false
    rule.onNodeWithText("Prima risposta", substring = true, useUnmergedTree = true).performClick()
    // R39: il tocco arriva dal Looper di Android, che l'orologio di Compose non muove. Nessun fotogramma passa qui.
    rule.waitForIdle()
    rule.mainClock.advanceTimeByFrame()
    rule.mainClock.advanceTimeByFrame()
    val first = rule.onNodeWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
    rule.mainClock.advanceTimeBy(2_000)
    val settled = rule.onNodeWithTag(ANSWER_ACTIONS_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
    rule.mainClock.autoAdvance = true
    assertTrue("la riga c'e'", settled > 0f)
    assertEquals("intera subito, senza l'altezza che si apre", settled, first)
  }

  /**
   * Giro 1 di correzioni (N-A del collaudo) · L'anteprima della pressione lunga ha il suo margine, anche per una risposta
   * breve: la prima lettera non tocca il bordo della card.
   */
  @Test
  fun liftPreviewHasItsMargin() {
    val preview = liftPreview("Risposta breve da sollevare.")!!
    rule.setContent { PampaiTheme(EngineSettings()) { preview() } }
    rule.waitForIdle()
    val box = rule.onNodeWithTag(LIFT_PREVIEW_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val text = rule.onNodeWithText("Risposta breve", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    // Il minimo e' scritto qui, non letto da PREVIEW_PADDING: la prova cade anche se il margine torna a zero.
    val margin = with(rule.density) { 16.dp.toPx() }
    assertTrue("margine a sinistra: ${text.left - box.left} px", text.left - box.left >= margin - 0.5f)
    assertTrue(liftPreview("") == null)
  }

  /**
   * R38 (P-60) · Con il parser nativo della R38 `np.array([[1, 2]])` resta intero nella bolla senza alcun U+2060 ne'
   * override di `contentDescription`; TalkBack legge il testo pulito e «Copia» da' il testo salvato.
   */
  @Test
  fun talkBackReadsNoWordJoiner() {
    val text = "Usa `np.array([[1, 2]])` qui."
    val f = ChatVmFixture(context)
    f.messages.value = chat(text)
    show(f)
    val joiner = "\u2060"
    val shown = rule.onAllNodes(hasText("np.array", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
      .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
    assertTrue("il codice in linea resta intero nativamente: $shown", shown.any { "np.array([[1, 2]])" in it })
    assertFalse("nessun word joiner nel testo mostrato: $shown", shown.any { joiner in it })
    tapAnswer("Usa")
    rule.onNodeWithTag(COPY_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(text, clipboard())
  }

  /** § 9.2.9 · Copia: negli appunti `message.text` identico; Copia come testo semplice: il testo senza Markdown, il codice intero. */
  @Test
  fun copyAndPlainCopy() {
    val text = "Usa **sempre** `np.array([[1, 2]])`:\n\n- uno\n- due"
    val f = ChatVmFixture(context)
    f.messages.value = chat(text)
    show(f)
    tapAnswer("Usa")
    rule.onNodeWithTag(COPY_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals(text, clipboard())
    rule.onNodeWithTag(MORE_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onNodeWithText(COPY_PLAIN_LABEL).performClick()
    rule.waitForIdle()
    assertEquals("Usa sempre np.array([[1, 2]]):\n- uno\n- due", clipboard())
  }

  /**
   * `.6b2-bis`, punto 0 · «Copia» su una risposta fermata a meta' (in Room il testo grezzo del giro): niente marcatori dei
   * chip fuori dal codice, ne' interi ne' tagliati in coda, come il file e «Copia come testo semplice»; il codice resta
   * intero.
   */
  @Test
  fun stoppedCopyHasNoChipMarkers() {
    val raw = "Ecco `x[[1]]` fatto. [[apri:Meteo]]\n\nE poi [[segue:Fa"
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, raw, status = MessageStatus.CANCELLED),
    )
    show(f)
    rule.onNodeWithTag(COPY_TAG, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    assertEquals("Ecco `x[[1]]` fatto. \n\nE poi", clipboard())
  }

  /**
   * Verifica 2 del giro 1, punto 2 · L'anteprima sollevata del menu TalkBack di «Rigenera» non si calcola a ogni pezzo di
   * testo mentre Aria scrive: solo a risposta finita.
   */
  @Test
  fun previewWaitsForTheFinishedAnswer() {
    liftPreviewBuilds.set(0)
    val f = ChatVmFixture(context)
    val question = ChatVmFixture.question(100, "Domanda 0")
    f.messages.value = listOf(question, ChatVmFixture.answer(101, 100, "Sto", status = MessageStatus.STREAMING))
    f.runtimeState.value = AssistantState.Answering("Domanda 0", "Sto", ProviderId.GROQ)
    show(f)
    // Si conta dai pezzi: al primo fotogramma la risposta aperta su disco puo' sembrare finita finche' non arriva lo stato
    // vivo (una risposta aperta senza nessuno che la scriva e' finita, `AssistantMessage`), e l'anteprima si fa una volta.
    liftPreviewBuilds.set(0)
    var text = "Sto"
    repeat(5) { step ->
      text += " scrivendo ancora $step"
      f.messages.value = listOf(question, ChatVmFixture.answer(101, 100, text, status = MessageStatus.STREAMING))
      f.runtimeState.value = AssistantState.Answering("Domanda 0", text, ProviderId.GROQ)
      rule.waitForIdle()
    }
    assertEquals("nessuna anteprima mentre arriva", 0, liftPreviewBuilds.get())
    f.messages.value = listOf(question, ChatVmFixture.answer(101, 100, "$text. Fine."))
    f.runtimeState.value = AssistantState.Idle
    rule.waitForIdle()
    assertTrue("l'anteprima a risposta finita: ${liftPreviewBuilds.get()}", liftPreviewBuilds.get() >= 1)
    rule.runOnIdle { talkBackAction(REGENERATE_LABEL).action() }
    rule.waitForIdle()
    rule.onNodeWithText("Di nuovo").assertExists()
  }

  /** L'azione di TalkBack [label] della prima risposta che ce l'ha. */
  private fun talkBackAction(label: String): CustomAccessibilityAction =
    rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
      .flatMap { it.config[SemanticsActions.CustomActions] }.first { it.label == label }

  /**
   * Verifica 2 del giro 1, punto 3 · L'azione di TalkBack «Rigenera» apre il menu delle varianti dalla sua ancora alta zero,
   * con la riga chiusa.
   */
  @Test
  fun talkBackRegenerateOpensItsMenu() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.")
    show(f)
    assertTrue(rows().isEmpty())
    rule.runOnIdle { talkBackAction(REGENERATE_LABEL).action() }
    rule.waitForIdle()
    rule.onNodeWithText("Di nuovo").assertExists()
    dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.entries.forEach { rule.onNodeWithText(it.label).assertExists() }
    assertTrue("niente parte da solo", f.submitted.isEmpty())
  }

  /**
   * Verifica 2 del giro 1, punto 3 · «Riprova» su una fallita **senza testo** (quindi senza anteprima) e con due servizi:
   * l'azione di TalkBack apre il menu di «Riprova» con «Chiedi a…», e non riprova da sola.
   */
  @Test
  fun talkBackRetryMenuWithoutText() {
    val f = ChatVmFixture(context, verifiedProviders = listOf(ProviderId.GROQ, ProviderId.GEMINI))
    f.messages.value = chat("Risposta riuscita.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    show(f)
    rule.runOnIdle { talkBackAction(RETRY_LABEL).action() }
    rule.waitForIdle()
    rule.onNodeWithText("Chiedi a ${ProviderId.GEMINI.label}").assertExists()
    assertTrue("il menu, non il riprovo subito", f.submitted.isEmpty())
  }

  /**
   * Giro 2 (verifica 3, nota 5) · «Riprova» di TalkBack con un servizio solo: riprova subito, come la pillola, senza menu.
   */
  @Test
  fun talkBackRetryOneServiceRetries() {
    // Aria accesa (con una chiave e Aria spenta «Riprova» si ferma sulla notifica del consenso).
    val f = ChatVmFixture(
      context, verifiedProviders = listOf(ProviderId.GROQ),
      aiSettings = kotlinx.coroutines.flow.MutableStateFlow(dev.antigravity.fluidengine.ai.keys.AiSettings(enabled = true)),
    )
    f.messages.value = chat("Risposta riuscita.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    show(f)
    rule.runOnIdle { talkBackAction(RETRY_LABEL).action() }
    rule.waitForIdle()
    // La domanda parte dopo un passo in `Dispatchers.IO` (il segno della condivisione), che torna sul looper principale.
    repeat(250) {
      if (f.submitted.isEmpty()) {
        Thread.sleep(20)
        rule.waitForIdle()
      }
    }
    assertTrue("nessun menu", rule.onAllNodes(hasText("Chiedi a ${ProviderId.GROQ.label}")).fetchSemanticsNodes().isEmpty())
    assertEquals("riprova subito, una volta", 1, f.submitted.size)
  }

  private fun clipboard(): String =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()

  private fun localRun(messageId: Long) = Run(
    id = 1, conversationId = 1, messageId = messageId, startedAtMillis = 1, finishedAtMillis = 2, steps = 0, provider = null,
    routerModel = null, chatModel = null, deepModel = null, tierReached = null, groups = emptyList(), promptTokens = null,
    completionTokens = null, costUsd = null, waitedSeconds = 0, tools = emptyList(), outcome = LOCAL_OUTCOME, error = null,
    contextTokens = null, contextWindow = null,
  )
}

/** La lente di Android, finta: sotto Robolectric la vera cade quando si chiude (la sua superficie non c'e'). */
@org.robolectric.annotation.Implements(android.widget.Magnifier::class)
class QuietMagnifier {
  @org.robolectric.annotation.Implementation
  fun show(sourceCenterX: Float, sourceCenterY: Float) = Unit

  @org.robolectric.annotation.Implementation
  fun show(sourceCenterX: Float, sourceCenterY: Float, magnifierCenterX: Float, magnifierCenterY: Float) = Unit

  @org.robolectric.annotation.Implementation
  fun dismiss() = Unit

  @org.robolectric.annotation.Implementation
  fun update() = Unit
}
