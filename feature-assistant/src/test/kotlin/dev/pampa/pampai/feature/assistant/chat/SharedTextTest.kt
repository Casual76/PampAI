package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.EntryRequest
import dev.pampa.pampai.feature.assistant.EntryRequestEffect
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * Un testo di un'altra app («Condividi con Aria», «Chiedi ad Aria»): sta sopra il campo come citazione, parte solo con un
 * tocco, porta la sua provenienza e non finisce nello stato salvato. Sopra il campo vuoto, «Riassumi», «Traduci», «Spiega».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class SharedTextTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val english = "The meeting has been moved to Thursday because the room was not available, and they will send the new address tomorrow."
  private val italian = "La riunione è stata spostata a giovedì perché la sala non era libera, e domani mandano il nuovo indirizzo."

  private fun tick(count: Int = 1) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun fixture(ai: AiSettings = AiSettings(enabled = true), pampai: PampaiSettings = PampaiSettings()) =
    ChatVmFixture(context, conversationId = null, pampai = pampai, aiSettings = MutableStateFlow(ai), verifiedForLayout = true)

  private fun mount(f: ChatVmFixture, registry: SaveableStateRegistry? = null, font: () -> Float = { 1f }) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          val page = @androidx.compose.runtime.Composable {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
          CompositionLocalProvider(
            LocalSaveableStateRegistry provides (registry ?: LocalSaveableStateRegistry.current),
            LocalDensity provides Density(LocalDensity.current.density, font()),
          ) { page() }
        }
      }
    }
    tick(40)
  }

  private fun share(f: ChatVmFixture, text: String) {
    f.vm.newConversation()
    f.vm.quoteShared(text)
    tick(20)
  }

  private fun asks() = rule.onAllNodesWithTag(SHARED_ASKS_TAG).fetchSemanticsNodes().size
  private fun cards() = rule.onAllNodesWithTag(SHARED_TEXT_TAG).fetchSemanticsNodes().size

  /** Il tocco manda, ma prima passano la lingua e i controlli dell'invio. */
  private fun sentAfter(f: ChatVmFixture, tap: () -> Unit): AssistantRequest {
    val before = f.submitted.size
    tap()
    rule.waitUntil(5_000) { tick(1); f.submitted.size > before }
    tick(10)
    assertEquals("una sola domanda", before + 1, f.submitted.size)
    return f.submitted.last()
  }

  @Test fun waitsAboveTheFieldAndLeavesWithAQuestion() {
    val f = fixture()
    mount(f)
    share(f, italian)
    rule.onNodeWithText(SHARED_FROM).assertIsDisplayed()
    rule.onNodeWithText(italian).assertExists()
    tick(60)
    assertTrue("non parte da solo", f.submitted.isEmpty())

    rule.onNode(hasSetTextAction()).performTextInput("A che ora comincia?")
    tick(10)
    assertEquals("chi scrive non vuole i tasti", 0, asks())
    assertEquals("ma il testo resta", 1, cards())
    val request = sentAfter(f) { rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick() }
    assertEquals("A che ora comincia?\n\n> $italian", request.question)
    assertEquals("share", request.source)
    assertEquals("le parole della persona, da sole", "A che ora comincia?", request.words)
    assertFalse(request.shareConfirmed)
    assertNull(request.conversationId)
    assertEquals("partito: non resta", 0, cards())
    assertNull(f.vm.shared.value)

    // La domanda dopo è della persona.
    val next = sentAfter(f) {
      rule.onNode(hasSetTextAction()).performTextInput("E dove?")
      tick(5)
      rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    }
    assertEquals("E dove?", next.question)
    assertEquals(next.question, next.words)
    assertEquals("app", next.source)
  }

  @Test fun eachButtonSendsItsRequestOnce() {
    val f = fixture()
    mount(f)
    val expected = listOf(
      Triple("Riassumi", italian, "Riassumi questo testo:"),
      Triple("Spiega", english, "Spiegami questo testo con parole semplici:"),
      Triple("Traduci", english, "Traduci questo testo in italiano:"),
      Triple("Traduci", italian, "Traduci questo testo in inglese:"),
      Triple("Traduci", "OK 42", "Traduci questo testo in italiano. Se è già in italiano, traducilo in inglese:"),
    )
    expected.forEach { (label, text, request) ->
      share(f, text)
      assertEquals(1, asks())
      val sent = sentAfter(f) { rule.onNodeWithText(label).performClick() }
      assertEquals("$request\n\n> $text", sent.question)
      assertEquals("share", sent.source)
      assertEquals("il tasto è una richiesta della persona", request, sent.words)
      assertFalse(sent.forceWebSearch)
      assertEquals("spariscono con l'invio", 0, asks())
      assertEquals(0, cards())
    }
  }

  /** Due tocchi di fila, anche su due tasti diversi: parte una domanda sola. */
  @Test fun aDoubleTapSendsOnce() {
    val f = fixture()
    mount(f)
    share(f, italian)
    val summarize = rule.onNodeWithText("Riassumi").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
    val explain = rule.onNodeWithText("Spiega").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
    rule.runOnUiThread { summarize(); summarize(); explain() }
    rule.waitUntil(5_000) { tick(1); f.submitted.isNotEmpty() }
    tick(40)
    assertEquals(listOf("Riassumi questo testo:\n\n> $italian"), f.submitted.map { it.question })
  }

  @Test fun removingTheTextRemovesTheButtons() {
    val f = fixture()
    mount(f)
    share(f, italian)
    assertEquals(1, asks())
    rule.onNode(hasSetTextAction()).performTextInput("c")
    tick(10)
    assertEquals(0, asks())
    rule.onNode(hasSetTextAction()).performTextReplacement("")
    tick(10)
    assertEquals("di nuovo vuoto", 1, asks())
    rule.onNodeWithContentDescription(REMOVE_SHARED).performClick()
    tick(20)
    assertEquals(0, asks())
    assertEquals(0, cards())
    val next = sentAfter(f) {
      rule.onNode(hasSetTextAction()).performTextInput("Tutt'altro")
      tick(5)
      rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    }
    assertEquals("Tutt'altro", next.question)
    assertEquals("tolto il testo, la domanda è della persona", "app", next.source)
  }

  /** «Novità» aspetta che il testo se ne vada, e torna. */
  @Test fun oneOfferAtATime() {
    val f = fixture(pampai = PampaiSettings(composerActionsHintSeen = false))
    f.vm.quoteShared(italian)
    mount(f)
    assertEquals(1, asks())
    rule.onNodeWithText(ACTIONS_HINT).assertDoesNotExist()
    f.vm.removeShared()
    tick(20)
    rule.onNodeWithText(ACTIONS_HINT).assertIsDisplayed()
    f.vm.quoteShared(italian)
    tick(20)
    rule.onNodeWithText(ACTIONS_HINT).assertDoesNotExist()
    assertEquals(1, asks())
  }

  /** Con Aria spenta il testo resta lì, con la strada per accenderla; i tasti non servirebbero. */
  @Test fun withAriaOffTheTextWaits() {
    val f = fixture(ai = AiSettings(enabled = false))
    mount(f)
    share(f, italian)
    assertEquals(1, cards())
    assertEquals(0, asks())
    rule.onNodeWithText("Aria è spenta: accendila").assertIsDisplayed()
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(30)
    assertTrue(f.submitted.isEmpty())
    assertEquals("non si perde", italian, f.vm.shared.value?.text)
    f.aiSettings.value = AiSettings(enabled = true)
    tick(20)
    assertEquals(1, asks())
  }

  /** Il testo da solo parte con la freccia, come prima; mentre Aria lavora altrove va in coda con la sua provenienza. */
  @Test fun theArrowSendsTheTextAlone() {
    val f = fixture()
    mount(f)
    share(f, "Prima riga\r\n\r\nseconda riga")
    f.runtimeState.value = AssistantState.Working("Altro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { tick(1); f.track.value.queued.isNotEmpty() }
    val queued = f.track.value.queued.single().request
    assertEquals("> Prima riga\n>\n> seconda riga", queued.question)
    assertEquals("share", queued.source)
    assertEquals("la persona non ha scritto niente", "", queued.words)
  }

  /** Con poco posto la scheda si accorcia; i tasti restano finché c'è spazio, e si dice sempre se il testo è accorciato. */
  @Test fun theCardFitsTheRoom() {
    assertEquals(SharedTextSize.Full, SharedTextSize.of(300f, 1f))
    assertEquals(SharedTextSize.Short, SharedTextSize.of(230f, 1f))
    assertEquals(SharedTextSize.Pill, SharedTextSize.of(120f, 1f))
    assertEquals("al 200 % serve più posto", SharedTextSize.Short, SharedTextSize.of(340f, 2f))
    assertEquals(SharedTextSize.Pill, SharedTextSize.of(300f, 2f))
  }

  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun landscapeKeepsTheButtons() {
    val f = fixture()
    mount(f)
    share(f, "parola ".repeat(6_000))
    assertEquals(1, asks())
    rule.onNodeWithText("$SHARED_FROM. $SHARED_START").assertIsDisplayed()
    rule.runOnUiThread { rule.activity.simulateKeyboard(200) }
    tick(30)
    assertEquals("con la tastiera non c'è posto", 0, asks())
    rule.onNodeWithText("$SHARED_START: «", substring = true).assertIsDisplayed()
    rule.onNodeWithContentDescription(REMOVE_SHARED, useUnmergedTree = true).assertIsDisplayed()
  }

  /** Tasti da 48 dp, che col testo grande vanno a capo interi. */
  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun bigTextWrapsTheButtons() {
    val f = fixture()
    mount(f, font = { 2f })
    share(f, italian)
    val density = rule.density.density
    val card = rule.onNodeWithTag(SHARED_TEXT_TAG).fetchSemanticsNode().boundsInRoot
    val buttons = SharedAsk.entries.map { rule.onNodeWithText(it.label).fetchSemanticsNode() }
    assertTrue("vanno a capo", buttons.map { it.boundsInRoot.top }.distinct().size > 1)
    (buttons + rule.onNodeWithContentDescription(REMOVE_SHARED).fetchSemanticsNode()).forEach {
      val target = it.touchBoundsInRoot
      assertTrue("bersaglio ${target.width / density} × ${target.height / density}", target.height >= 48 * density - 1 && target.width >= 48 * density - 1)
      assertTrue("dentro la scheda", it.boundsInRoot.left >= card.left - 1 && it.boundsInRoot.right <= card.right + 1 && it.boundsInRoot.bottom <= card.bottom + 1)
    }
  }

  /** Il saluto o si vede intero, fra la barra e il campo, o non c'è: mai tagliato dalla scheda, nemmeno con la tastiera. */
  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun theGreetingIsWholeOrGone() {
    val f = fixture()
    val font = mutableFloatStateOf(1f)
    mount(f, font = { font.floatValue })
    share(f, italian)
    fun greeting() = rule.onAllNodesWithText("Aria").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.map { it.boundsInRoot }
    fun field() = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("con lo spazio c'è, sopra il campo", greeting().single().bottom <= field().top)
    for (large in listOf(1f, 2f)) for (keyboard in listOf(0, 280)) {
      font.floatValue = large
      rule.runOnUiThread { rule.activity.simulateKeyboard(keyboard) }
      tick(60)
      greeting().forEach { assertTrue("testo $large, tastiera $keyboard: ${it.bottom} sotto ${field().top}", it.bottom <= field().top) }
    }
    assertEquals("al 200 % con la tastiera non c'è posto", 0, greeting().size)
  }

  /** «Oggi», le recenti e i suggerimenti aspettano: sopra il campo ci sono già i tasti di questo testo. */
  @Test fun theOtherSuggestionsWait() {
    val f = ChatVmFixture(context, conversationId = null, aiSettings = MutableStateFlow(AiSettings(enabled = true)), verifiedForLayout = true) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(listOf(ChatVmFixture.conversation(7L)))
    }
    mount(f)
    fun chips() = rule.onAllNodesWithTag(SUGGESTION_TAG).fetchSemanticsNodes().size
    fun recent() = rule.onAllNodesWithText("Conversazione di prova", useUnmergedTree = true).fetchSemanticsNodes().size
    assertTrue(chips() > 0 && recent() > 0)
    share(f, italian)
    assertEquals(0, chips())
    assertEquals(0, recent())
    f.vm.removeShared()
    tick(20)
    assertTrue(chips() > 0 && recent() > 0)
  }

  @Test fun anotherChatNeverInheritsTheText() {
    val f = fixture()
    f.vm.quoteShared(italian)
    f.vm.newConversation()
    assertNull(f.vm.shared.value)
    f.vm.quoteShared(italian)
    f.vm.open(5L)
    assertNull(f.vm.shared.value)
  }

  /** Un suggerimento della pagina vuota parla d'altro: il testo resta ad aspettare. */
  @Test fun aSuggestionDoesNotTakeTheText() = runBlocking {
    val f = fixture()
    f.vm.quoteShared(italian)
    assertTrue(f.vm.send("Che tempo fa domani?", suggestion = true))
    assertEquals("Che tempo fa domani?", f.submitted.single().question)
    assertNotNull(f.vm.shared.value)
  }

  /** Né la pagina né il ViewModel salvano il testo: può essere una mail o un messaggio di qualcun altro. */
  @Test fun theTextIsNeverSaved() {
    val f = fixture()
    val registry = SaveableStateRegistry(null) { true }
    mount(f, registry)
    share(f, "Un testo riservato e inventato")
    rule.onNode(hasSetTextAction()).performTextInput("domanda mia")
    tick(10)
    val page = registry.performSave().toString()
    assertTrue("il salvataggio della pagina funziona", "domanda mia" in page)
    assertFalse(page, "riservato" in page)
    val saved = f.savedState.keys().map { "$it=${f.savedState.get<Any?>(it)}" }.toString() + f.savedState.savedStateProvider().saveState()
    assertFalse(saved, "riservato" in saved)
  }

  @Test fun tooLongIsCutAndSaidSo() {
    val long = "parola ".repeat(6_000)
    val cut = SharedText.of(long)!!
    assertTrue(cut.cut)
    assertTrue("${cut.text.length}", cut.text.length in (SharedText.MAX_CHARS - 200)..SharedText.MAX_CHARS)
    assertTrue("non a metà di una parola", cut.text.endsWith("parola"))
    assertTrue("Aria sa che manca un pezzo", cut.under("").endsWith("\n>\n> […]"))
    assertFalse(SharedText.of("x".repeat(SharedText.MAX_CHARS))!!.cut)
    val emoji = SharedText.of("x".repeat(SharedText.MAX_CHARS - 1) + "😀".repeat(3))!!
    assertFalse("mai mezza emoji", emoji.text.last().isHighSurrogate())
    assertNull(SharedText.of(" \n\t "))
    val f = fixture()
    mount(f)
    share(f, long)
    rule.onNodeWithText(SHARED_CUT).assertIsDisplayed()
  }

  /** Due testi insieme hanno un tetto solo: di tutti e due resta qualcosa, e l'avviso resta anche se il secondo è intero. */
  @Test fun twoTextsShareTheLimit() {
    val long = SharedText.of("lungo ".repeat(5_000))!!
    val short = SharedText.of("Coda\u200B breve.")!!
    for ((name, sum) in listOf("lungo e breve" to long + short, "breve e lungo" to short + long, "due lunghi" to long + long)) {
      assertTrue(name, sum.cut)
      assertTrue("$name: ${sum.text.length}", sum.text.length in (SharedText.MAX_CHARS - 500)..SharedText.MAX_CHARS)
    }
    assertTrue((long + short).hidden)
    // Il segno sta dove manca un pezzo, non alla fine di un testo intero.
    assertTrue((long + short).under("Che dice?").endsWith("lungo\n>\n> […]\n>\n> Coda breve."))
    assertTrue((short + long).under("Che dice?").startsWith("Che dice?\n\n> Coda breve.\n>\n> lungo"))
    assertTrue((short + long).under("").endsWith("lungo\n>\n> […]"))
    val whole = short + short
    assertEquals("Coda breve.\n\nCoda breve.", whole.text)
    assertFalse(whole.cut)
  }

  /** Caratteri che non si vedono: si tolgono e si dice; se non resta altro non c'è niente da chiedere. */
  @Test fun hiddenCharactersAreRemovedAndSaidSo() {
    val hidden = SharedText.of("Una fra\u200Bse\u202E con sorprese")!!
    assertEquals("Una frase con sorprese", hidden.text)
    assertTrue(hidden.hidden)
    val hyphens = SharedText.of("impagina\u00ADzione")!!
    assertEquals("impaginazione", hyphens.text)
    assertFalse("un testo impaginato non inganna", hyphens.hidden)
    assertEquals("gli spazi di una tabella restano", "a      b", SharedText.of("a      b")!!.text)
    listOf("\u200B\u202E\u2060", "\u00AD\u00AD", "\uDB40\uDC41\uDB40\uDC42", " \n\u200B ").forEach { assertNull(SharedText.of(it)) }
    val f = fixture()
    mount(f)
    share(f, "Una fra\u200Bse con sorprese")
    rule.onNodeWithText(SHARED_HIDDEN).assertIsDisplayed()
  }

  /** Quello che si manda si sa ricomporre: le parole da una parte, il testo dall'altra. */
  @Test fun theMessageCanBeTakenApart() {
    for (text in listOf("Una riga", "Prima\n\n> già citata\nultima", "  rientrata\n\nfine")) for (words in listOf("", "Che cosa vuol dire?\nIn breve")) {
      val quote = SharedText.of(text)!!
      assertEquals(quote, SharedText.from(quote.under(words), words))
      assertEquals(quote.copy(cut = true), SharedText.from(quote.copy(cut = true).under(words), words))
    }
    assertNull("righe fuori dalla citazione", SharedText.from("Domanda\n\n> sì\nno", "Domanda"))
    assertNull(SharedText.from("Altro", "Domanda"))
    val both = SharedText("uno", cut = true) + SharedText("due")
    assertEquals("> uno\n>\n> […]\n>\n> due", both.under(""))
  }

  /** Il testo non può uscire dalla citazione e passare per parole della persona, con nessun tipo di a capo. */
  @Test fun everyLineStaysInTheQuote() {
    val sneaky = "uno\ndue\r\ntre\rquattro\u2028cinque\u2029sei\u0085sette"
    assertEquals(listOf("uno", "due", "tre", "quattro", "cinque", "sei", "sette").joinToString("\n") { "> $it" }, SharedText.of(sneaky)!!.under(""))
  }

  /** L'ingresso consegna testo e file insieme, una volta: dove metterli lo decide la chat. */
  @Test fun theEntryHandsEverythingOver() {
    val events = mutableListOf<String>()
    rule.setContent {
      EntryRequestEffect(
        entry = EntryRequest(sharedText = italian, stamp = 9L), onConsumed = { events += "usata" }, newConversation = { events += "nuova" },
        receiveShare = { text, files -> events += "testo ${text?.length}, file ${files.size}" }, openConversation = { events += "altra" },
        startVoice = { events += "voce" },
      )
    }
    rule.waitForIdle()
    assertEquals(listOf("testo ${italian.length}, file 0", "usata"), events)
  }
}
