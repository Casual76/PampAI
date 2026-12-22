package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
 * tocco, porta la sua provenienza e non finisce nello stato salvato.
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

  private fun mount(f: ChatVmFixture, registry: SaveableStateRegistry? = null, font: Float = 1f) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          val page = @androidx.compose.runtime.Composable {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
          CompositionLocalProvider(
            LocalSaveableStateRegistry provides (registry ?: LocalSaveableStateRegistry.current),
            LocalDensity provides Density(LocalDensity.current.density, font),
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
    assertEquals("il testo resta", 1, cards())
    val request = sentAfter(f) { rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick() }
    assertEquals("A che ora comincia?\n\n> $italian", request.question)
    assertEquals("share", request.source)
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
    assertEquals("app", next.source)
  }

  /** Con Aria spenta il testo resta lì, con la strada per accenderla. */
  @Test fun withAriaOffTheTextWaits() {
    val f = fixture(ai = AiSettings(enabled = false))
    mount(f)
    share(f, italian)
    assertEquals(1, cards())
    rule.onNodeWithText("Aria è spenta: accendila").assertIsDisplayed()
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    tick(30)
    assertTrue(f.submitted.isEmpty())
    assertEquals("non si perde", italian, f.vm.shared.value?.text)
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
  }

  /** Con poco posto la scheda si accorcia. */
  @Test fun theCardFitsTheRoom() {
    assertEquals(SharedTextSize.Full, SharedTextSize.of(300f, 1f))
    assertEquals(SharedTextSize.Short, SharedTextSize.of(230f, 1f))
    assertEquals(SharedTextSize.Pill, SharedTextSize.of(120f, 1f))
    assertEquals("al 200 % serve più posto", SharedTextSize.Short, SharedTextSize.of(340f, 2f))
    assertEquals(SharedTextSize.Pill, SharedTextSize.of(300f, 2f))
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

  /** Il testo non può uscire dalla citazione e passare per parole della persona, con nessun tipo di a capo. */
  @Test fun everyLineStaysInTheQuote() {
    val sneaky = "uno\ndue\r\ntre\rquattro\u2028cinque\u2029sei\u0085sette"
    assertEquals(listOf("uno", "due", "tre", "quattro", "cinque", "sei", "sette").joinToString("\n") { "> $it" }, SharedText.of(sneaky)!!.under(""))
  }

  /** L'ingresso: una chat nuova, poi il testo; i file ricordano la provenienza per conto loro. */
  @Test fun theEntryOpensANewChatWithTheText() {
    val events = mutableListOf<String>()
    rule.setContent {
      EntryRequestEffect(
        entry = EntryRequest(sharedText = italian, stamp = 9L), onConsumed = { events += "usata" }, newConversation = { events += "nuova" },
        quoteShared = { events += "testo ${it.length}" }, onShareIncoming = { events += "file" }, openConversation = { events += "altra" },
        startVoice = { events += "voce" },
      )
    }
    rule.waitForIdle()
    assertEquals(listOf("nuova", "testo ${italian.length}", "usata"), events)
  }
}
