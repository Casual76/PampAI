package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.CopyFailure
import dev.pampa.pampai.core.assistant.db.CopyResult
import dev.pampa.pampai.core.assistant.db.ForkOrigin
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F12.pampai.6b2-bis (§ 1.3, § 1.4, §§ 6.6–6.8, § 9.1.4–5, § 9.5.8, § 9.5.11–13) · «Nuova chat da qui» sulla pagina vera: la
 * voce nel menu (solo su una risposta riuscita, non con Aria al lavoro qui) e l'azione di TalkBack; la copia che si apre al
 * posto di questa (con `keep` per le temporanee) e la notifica; un doppio tocco, una copia; gli errori; la barra di un ramo,
 * col sottotitolo «Continuata da» e il segno che apre la chat di partenza, o resta spento se e' stata cancellata (D-5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class NewChatFromHereTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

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

  private fun chat(vararg answers: String): List<Message> = answers.flatMapIndexed { i, text ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, text),
    )
  }

  private fun longPress(text: String) {
    rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { longClick() }
    rule.waitForIdle()
  }

  /** Chiude il menu aperto, come Indietro. */
  private fun back() {
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
  }

  private fun menuHasNewChat(): Boolean = rule.onAllNodes(hasText(NEW_CHAT_LABEL)).fetchSemanticsNodes().isNotEmpty()

  /** § 9.1.4 · La voce c'e' su una risposta riuscita; non su una fermata, non con Aria al lavoro su questa conversazione. */
  @Test
  fun menuOffersNewChatOnlyWhenAllowed() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Mezza risposta fermata", status = MessageStatus.CANCELLED),
    )
    show(f)
    longPress("Prima risposta")
    assertTrue("su una riuscita", menuHasNewChat())
    back()
    longPress("Mezza risposta")
    assertFalse("non su una fermata", menuHasNewChat())
    back()
    // Aria lavora su questa conversazione: sulle risposte di prima la voce non c'e'.
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Sto scrivendo", status = MessageStatus.STREAMING),
    )
    f.runtimeState.value = AssistantState.Answering("Domanda 1", "Sto scrivendo", ProviderId.GROQ)
    rule.waitForIdle()
    longPress("Prima risposta")
    assertFalse("non con Aria al lavoro qui", menuHasNewChat())
  }

  /** § 9.1.5 · TalkBack: «Nuova chat da qui» su ogni risposta riuscita, senza la riga; non su una fermata. */
  @Test
  fun talkBackOffersNewChatOnDone() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.") + listOf(
      ChatVmFixture.question(104, "Domanda 2").copy(parentId = 103L),
      ChatVmFixture.answer(105, 104, "Mezza risposta fermata", status = MessageStatus.CANCELLED),
    )
    coEvery { f.conversations.copyBranch(1L, 101L, any()) } returns CopyResult.Copied(2L, 0)
    show(f)
    val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
      .map { node -> node.config[SemanticsActions.CustomActions] }
      .filter { actions -> actions.any { it.label == COPY_PLAIN_LABEL } }
    assertEquals("tre risposte col testo (le domande hanno solo «Copia»)", 3, nodes.size)
    assertEquals("solo sulle due riuscite", 2, nodes.count { actions -> actions.any { it.label == NEW_CHAT_LABEL } })
    rule.runOnIdle { nodes.first().single { it.label == NEW_CHAT_LABEL }.action() }
    rule.waitForIdle()
    coVerify(exactly = 1) { f.conversations.copyBranch(1L, 101L, any()) }
    verify { f.runtime.selectConversation(2L) }
  }

  /**
   * § 9.5.11, § 6.6 · Dal menu: la copia si apre (con `keep` = la copia, per le temporanee), il campo vuoto, la notifica; i
   * chiamanti di sempre di `dropTemporary` restano senza `keep`.
   */
  @Test
  fun newChatOpensTheCopyWithNotice() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.", "Seconda risposta.")
    coEvery { f.conversations.copyBranch(1L, 101L, any()) } returns CopyResult.Copied(7L, 0)
    show(f)
    // Le chiamate di prima (l'osservatore all'apertura della chat 1 butta le temporanee, senza `keep`) non contano.
    io.mockk.clearMocks(f.engine, answers = false, recordedCalls = true, childMocks = false, verificationMarks = true, exclusionRules = false)
    longPress("Prima risposta")
    rule.onNodeWithText(NEW_CHAT_LABEL).performClick()
    rule.waitForIdle()
    verify { f.runtime.selectConversation(7L) }
    // Giro 2 · Il modello della chat di partenza passa alla copia, prima di aprirla.
    val selection = f.runtime.modelSelection
    io.mockk.coVerifyOrder {
      selection.copyChoice(1L, 7L)
      f.runtime.selectConversation(7L)
    }
    coVerify { f.engine.dropTemporary(7L) }
    coVerify(exactly = 0) { f.engine.dropTemporary(null) }
    assertEquals(NEW_CHAT_NOTICE, ShadowToast.getTextOfLatestToast())
    // «Nuova chat» non tiene niente.
    f.vm.newConversation()
    rule.waitForIdle()
    coVerify { f.engine.dropTemporary(null) }
  }

  /** § 9.5.10–11 · Gli allegati che mancavano, lo spazio, gli altri errori: le notifiche; senza copia si resta qui. */
  @Test
  fun copyNoticesTellWhatHappened() {
    assertEquals("Nuova chat: riparti da qui. 1 allegato non c'era più.", newChatNotice(1))
    assertEquals("Nuova chat: riparti da qui. 3 allegati non c'erano più.", newChatNotice(3))
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.")
    val results = ArrayDeque(listOf<CopyResult>(CopyResult.Copied(7L, 2), CopyResult.Failed(CopyFailure.SPACE), CopyResult.Failed(CopyFailure.COPY)))
    coEvery { f.conversations.copyBranch(1L, 101L, any()) } answers { results.removeFirst() }
    show(f)
    val answer = f.messages.value.last()
    f.vm.newChatFromHere(answer)
    rule.waitForIdle()
    assertEquals(newChatNotice(2), ShadowToast.getTextOfLatestToast())
    f.vm.newChatFromHere(answer)
    rule.waitForIdle()
    assertEquals(NEW_CHAT_NO_SPACE, ShadowToast.getTextOfLatestToast())
    f.vm.newChatFromHere(answer)
    rule.waitForIdle()
    assertEquals(NEW_CHAT_FAILED, ShadowToast.getTextOfLatestToast())
    verify(exactly = 1) { f.runtime.selectConversation(7L) }
    // Il modello solo per la copia fatta.
    val selection = f.runtime.modelSelection
    coVerify(exactly = 1) { selection.copyChoice(any(), any()) }
  }

  /** § 6.7, § 9.5.11 · Un doppio tocco fa una copia sola; intanto la voce del menu e' spenta e TalkBack non la offre. */
  @Test
  fun doubleTapMakesOneCopy() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.")
    val gate = CompletableDeferred<CopyResult>()
    coEvery { f.conversations.copyBranch(1L, 101L, any()) } coAnswers { gate.await() }
    show(f)
    val answer = f.messages.value.last()
    f.vm.newChatFromHere(answer)
    f.vm.newChatFromHere(answer)
    rule.waitForIdle()
    assertTrue(f.vm.copying.value)
    longPress("Prima risposta")
    val item = rule.onNode(hasText(NEW_CHAT_LABEL)).fetchSemanticsNode()
    assertTrue("la voce e' spenta durante la copia", SemanticsProperties.Disabled in item.config)
    back()
    gate.complete(CopyResult.Copied(9L, 0))
    rule.waitForIdle()
    coVerify(exactly = 1) { f.conversations.copyBranch(any(), any(), any()) }
    assertFalse(f.vm.copying.value)
  }

  /**
   * Giro 2 (verifica 3, nota 3) · Mentre la copia e' in corso parte una domanda in questa chat: a copia finita la pagina resta
   * qui (la risposta e' qui) e una notifica dice che la chat nuova e' pronta fra le chat.
   */
  @Test
  fun busyChatDoesNotJumpToTheCopy() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.")
    val gate = CompletableDeferred<CopyResult>()
    coEvery { f.conversations.copyBranch(1L, 101L, any()) } coAnswers { gate.await() }
    show(f)
    f.vm.newChatFromHere(f.messages.value.last())
    rule.waitForIdle()
    // Intanto una domanda: Aria lavora su questa conversazione.
    f.messages.value = chat("Prima risposta.") + listOf(
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Sto scrivendo", status = MessageStatus.STREAMING),
    )
    f.runtimeState.value = AssistantState.Answering("Domanda 1", "Sto scrivendo", ProviderId.GROQ)
    rule.waitForIdle()
    gate.complete(CopyResult.Copied(9L, 1))
    rule.waitForIdle()
    verify(exactly = 0) { f.runtime.selectConversation(9L) }
    assertEquals(1L, f.active.value)
    assertEquals("La chat nuova è pronta: la trovi fra le chat. 1 allegato non c'era più.", ShadowToast.getTextOfLatestToast())
    assertEquals(newChatNotice(1, opened = false), ShadowToast.getTextOfLatestToast())
    // La copia c'e' anche se non si apre: il suo modello passa lo stesso.
    val selection = f.runtime.modelSelection
    coVerify { selection.copyChoice(1L, 9L) }
  }

  /** La chat aperta e' un ramo della chat 1: le due righe si cambiano a mano (un cambio di nome, la cancellazione). */
  private class Branch(val branch: MutableStateFlow<Conversation?>, val origin: MutableStateFlow<Conversation?>)

  private fun branchFixture(temporary: Boolean = false): Pair<ChatVmFixture, Branch> {
    val rows = Branch(
      MutableStateFlow(ChatVmFixture.conversation(2L, temporary).copy(title = "Gita finta al lago", forkedFromId = 1L, forkedFromTitle = "Gita finta al lago")),
      MutableStateFlow(ChatVmFixture.conversation(1L).copy(title = "Gita finta al lago")),
    )
    val f = ChatVmFixture(context, conversationId = 2L, temporary = temporary) { repo ->
      every { repo.observeConversation(2L) } returns rows.branch
      every { repo.observeConversation(1L) } returns rows.origin
    }
    // La copia ha il ramo copiato.
    f.messages.value = listOf(ChatVmFixture.question(20, "Dove andiamo?", conversationId = 2L), ChatVmFixture.answer(21, 20, "Al lago finto.", conversationId = 2L))
    return f to rows
  }

  /**
   * § 9.5.12–13 (D-2, D-5, D-6) · La barra di un ramo: il titolo, «Continuata da «‹nome›»» sotto e il segno, che apre la chat
   * di partenza. Rinominata la chat di partenza, il nome nuovo. Cancellata: il nome di allora resta, il segno e' spento e il
   * tocco non apre niente, e TalkBack lo dice.
   */
  @Test
  fun branchBarFollowsTheOrigin() {
    val (f, rows) = branchFixture()
    show(f)
    rule.onNodeWithText("Continuata da «Gita finta al lago»", substring = true, useUnmergedTree = true).assertExists()
    rows.origin.value = rows.origin.value!!.copy(title = "Gita al lago, nome nuovo")
    rule.waitForIdle()
    val open = branchButtonLabel(ForkOrigin(1L, "Gita al lago, nome nuovo"))
    assertEquals("Continuata da «Gita al lago, nome nuovo»: apri la chat di partenza", open)
    rule.onNodeWithText("Continuata da «Gita al lago, nome nuovo»", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription(open).performClick()
    rule.waitForIdle()
    verify { f.runtime.selectConversation(1L) }
    // D-5 · Cancellata: `delete` mette a NULL il legame; il nome del ramo resta, il segno e' spento.
    rows.origin.value = null
    rows.branch.value = rows.branch.value!!.copy(forkedFromId = null)
    rule.waitForIdle()
    rule.onNodeWithText("Continuata da «Gita finta al lago»", substring = true, useUnmergedTree = true).assertExists()
    val deleted = "Continuata da «Gita finta al lago». La chat di partenza è stata cancellata."
    // F12.pampai.6b3 (§ 7) · La riga della provenienza dice la stessa frase: qui si guarda il segno della barra.
    val button = rule.onNode(
      androidx.compose.ui.test.hasContentDescription(deleted) and !androidx.compose.ui.test.hasTestTag(CHAT_ORIGIN_ROW_TAG),
    )
    assertTrue("il segno e' spento", SemanticsProperties.Disabled in button.fetchSemanticsNode().config)
    button.performClick()
    rule.waitForIdle()
    verify(exactly = 1) { f.runtime.selectConversation(1L) }
  }

  /** § 6.8 (D-6) · Una copia temporanea: «Temporanea · Continuata da …»; una chat che non e' un ramo non ha il segno. */
  @Test
  fun temporaryBranchSubtitle() {
    assertEquals("Temporanea · Continuata da «Gita»", chatSubtitle(true, ForkOrigin(null, "Gita")))
    assertEquals("Continuata da «una chat senza titolo»", chatSubtitle(false, ForkOrigin(3L, "")))
    assertEquals("Temporanea", chatSubtitle(true, null))
    assertEquals(null, chatSubtitle(false, null))
    val (f, _) = branchFixture(temporary = true)
    show(f)
    rule.onNodeWithText("Temporanea · Continuata da «Gita finta al lago»", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription(branchButtonLabel(ForkOrigin(1L, "Gita finta al lago"))).assertExists()
  }

  /** Il nodo della riga della provenienza in cima alla conversazione (giro 3, D-3). */
  private fun originRow() = rule.onNodeWithTag("chat-origin-row", useUnmergedTree = true)

  /**
   * Giro 3 (D-3) · «Continuata da ‹nome›» si vede: una riga in cima alla conversazione, sopra il primo messaggio, sullo schermo
   * (il sottotitolo della barra si vede solo a titolo agganciato, e nella chat non si aggancia mai). E' un'intestazione. Il
   * tocco apre la chat di partenza; cancellata, niente.
   *
   * F12.pampai.6b3 (§ 7) · TalkBack la legge **senza il titolo** (lo dice gia' la barra): «Continuata da «‹nome›»». Nell'albero
   * unito e' un nodo solo, con una descrizione sola, nessun testo ripetuto, il ruolo pulsante e il tocco «Apri la chat di
   * partenza».
   */
  @Test
  fun originRowShowsAboveTheFirstMessage() {
    val (f, rows) = branchFixture()
    show(f)
    val row = originRow()
    row.assertIsDisplayed()
    val node = row.fetchSemanticsNode()
    assertEquals(listOf("Continuata da «Gita finta al lago»"), node.config.getOrNull(SemanticsProperties.ContentDescription))
    assertTrue("e' l'intestazione della pagina", SemanticsProperties.Heading in node.config)
    assertOneNodeForTalkBack(ORIGIN_OPEN_LABEL)
    val first = rule.onNodeWithText("Dove andiamo?", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("sopra il primo messaggio: ${node.boundsInRoot} / $first", node.boundsInRoot.bottom <= first.top)
    rule.onNodeWithTag(CHAT_ORIGIN_TEXT_TAG, useUnmergedTree = true).assertIsDisplayed()
    row.performClick()
    rule.waitForIdle()
    verify(exactly = 1) { f.runtime.selectConversation(1L) }
    // D-5 · Cancellata: la riga resta, il tocco non apre niente.
    rows.origin.value = null
    rows.branch.value = rows.branch.value!!.copy(forkedFromId = null)
    rule.waitForIdle()
    originRow().assertIsDisplayed()
    originRow().performClick()
    rule.waitForIdle()
    verify(exactly = 1) { f.runtime.selectConversation(1L) }
  }

  /**
   * F12.pampai.6b3 (§ 7, nota 5 della verifica 4) · La chat di partenza cancellata: la frase della riga lo dice, come il segno
   * della barra, e la riga non ha piu' il tocco ne' il ruolo pulsante.
   */
  @Test
  fun originRowSaysOriginWasDeleted() {
    val (f, rows) = branchFixture()
    rows.origin.value = null
    rows.branch.value = rows.branch.value!!.copy(forkedFromId = null)
    show(f)
    val node = originRow().fetchSemanticsNode()
    assertEquals(
      listOf("Continuata da «Gita finta al lago». La chat di partenza è stata cancellata."),
      node.config.getOrNull(SemanticsProperties.ContentDescription),
    )
    assertTrue("cancellata: niente tocco", SemanticsActions.OnClick !in node.config)
    assertEquals(null, node.config.getOrNull(SemanticsProperties.Role))
    assertOneNodeForTalkBack(null)
    assertEquals(
      "Temporanea, continuata da «Gita». La chat di partenza è stata cancellata.",
      originSpoken(true, ForkOrigin(null, "Gita")),
    )
  }

  /**
   * Il nodo della riga nell'albero unito: una descrizione sola, nessun testo (quello che si vede non si legge una seconda
   * volta), nessun figlio con la sua semantica; col tocco, il ruolo pulsante e l'etichetta [clickLabel].
   */
  private fun assertOneNodeForTalkBack(clickLabel: String?) {
    val merged = rule.onNodeWithTag(CHAT_ORIGIN_ROW_TAG).fetchSemanticsNode()
    assertEquals(1, merged.config.getOrNull(SemanticsProperties.ContentDescription)?.size)
    assertEquals("nessun testo ripetuto", null, merged.config.getOrNull(SemanticsProperties.Text))
    assertTrue("nessun figlio letto a parte", merged.children.isEmpty())
    if (clickLabel != null) {
      assertEquals(androidx.compose.ui.semantics.Role.Button, merged.config.getOrNull(SemanticsProperties.Role))
      assertEquals(clickLabel, merged.config[SemanticsActions.OnClick].label)
    }
  }

  /**
   * F12.pampai.6b3 (§ 7, N-2 della `.6b2`) · Al 200 % su 320 dp «Temporanea · Continuata da …» va a capo: il segno sta dentro il
   * testo, quindi il suo centro e' nella prima riga del testo (prima restava staccato, solo, accanto a due righe).
   */
  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun originMarkWrapsWithTheText() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
          androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f),
        ) {
          androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width(320.dp)) {
            ChatOriginRow(
              text = chatSubtitle(true, ForkOrigin(1L, "Gita finta al lago con gli amici"))!!,
              spoken = "",
              branch = true,
              onOpen = {},
            )
          }
        }
      }
    }
    rule.waitForIdle()
    val mark = rule.onNodeWithTag(CHAT_ORIGIN_MARK_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val textNode = rule.onNodeWithTag(CHAT_ORIGIN_TEXT_TAG, useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val layout = layouts.single()
    assertTrue("al 200 % su 320 dp va a capo: ${layout.lineCount} righe", layout.lineCount >= 2)
    val top = textNode.boundsInRoot.top
    val firstLine = (top + layout.getLineTop(0))..(top + layout.getLineBottom(0))
    assertTrue("il centro del segno (${mark.center.y}) nella prima riga ($firstLine)", mark.center.y in firstLine)
    assertTrue("il segno ha una misura: $mark", mark.width > 0f && mark.height > 0f)
  }

  /** Giro 3 (D-3) · Una temporanea: «Temporanea», e «Temporanea · Continuata da ‹nome›» se e' anche un ramo. */
  @Test
  fun originRowSaysTemporary() {
    val f = ChatVmFixture(context, temporary = true)
    f.messages.value = chat("Prima risposta.")
    show(f)
    rule.onNodeWithText("Temporanea", substring = true, useUnmergedTree = true).assertIsDisplayed()
    assertEquals(listOf("Temporanea"), originRow().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
    assertTrue("la riga solo «Temporanea» non si tocca", SemanticsActions.OnClick !in originRow().fetchSemanticsNode().config)
    assertOneNodeForTalkBack(null)
  }

  @Test
  fun originRowTemporaryBranch() {
    val (f, _) = branchFixture(temporary = true)
    show(f)
    rule.onNodeWithText("Temporanea · Continuata da «Gita finta al lago»", substring = true, useUnmergedTree = true).assertIsDisplayed()
    assertEquals(
      listOf("Temporanea, continuata da «Gita finta al lago»"),
      originRow().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription),
    )
    assertOneNodeForTalkBack(ORIGIN_OPEN_LABEL)
  }

  /**
   * Giro 3 (N-E, N-T1) · Dalla copia il segno del ramo apre la chat di partenza, e Indietro torna alla copia invece di uscire
   * dall'app. Una volta tornati, Indietro e' di nuovo quello di sempre; aperta un'altra chat dalla partenza, Indietro non
   * riporta alla copia; con la copia cancellata intanto, nemmeno.
   */
  @Test
  fun backFromTheOriginReturnsToTheCopy() {
    val (f, _) = branchFixture()
    every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) }
    show(f)
    rule.onNodeWithContentDescription(branchButtonLabel(ForkOrigin(1L, "Gita finta al lago"))).performClick()
    rule.waitForIdle()
    assertEquals(1L, f.active.value)
    back()
    assertEquals("Indietro torna alla copia", 2L, f.active.value)
    assertFalse(rule.activity.isFinishing)
    // Dalla riga, lo stesso; poi un'altra chat dalla partenza: Indietro non riporta piu' alla copia.
    originRow().performClick()
    rule.waitForIdle()
    assertEquals(1L, f.active.value)
    rule.runOnIdle { f.vm.open(5L) }
    rule.waitForIdle()
    back()
    assertEquals("un'altra chat aperta: Indietro e' quello di sempre", 5L, f.active.value)
  }

  @Test
  fun backSkipsADeletedCopy() {
    val (f, rows) = branchFixture()
    every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) }
    show(f)
    rule.onNodeWithContentDescription(branchButtonLabel(ForkOrigin(1L, "Gita finta al lago"))).performClick()
    rule.waitForIdle()
    assertEquals(1L, f.active.value)
    // La copia cancellata dal cassetto mentre si e' sulla partenza.
    rows.branch.value = null
    rule.waitForIdle()
    back()
    assertEquals(1L, f.active.value)
    assertTrue("Indietro esce come sempre", rule.activity.isFinishing)
  }

  /** § 6.8 · Una chat che non e' un ramo: niente segno ne' «Continuata da» (e il centro della barra resta libero). */
  @Test
  fun plainChatHasNoBranchMark() {
    val f = ChatVmFixture(context)
    f.messages.value = chat("Prima risposta.")
    show(f)
    assertTrue(rule.onAllNodes(hasText("Continuata da", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    assertEquals(null, f.vm.state.value.forkOrigin)
    assertTrue("nessuna riga della provenienza", rule.onAllNodes(androidx.compose.ui.test.hasTestTag("chat-origin-row"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
  }
}
