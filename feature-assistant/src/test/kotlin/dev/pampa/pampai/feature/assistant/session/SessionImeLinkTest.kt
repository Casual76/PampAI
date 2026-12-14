package dev.pampa.pampai.feature.assistant.session

import android.app.Application
import android.app.KeyguardManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.imelink.FluidVoiceCanvas
import dev.antigravity.fluidengine.imelink.FluidVoiceCommand
import dev.antigravity.fluidengine.imelink.FluidVoiceLinkContract
import dev.antigravity.fluidengine.imelink.fluidNoPersonalizedLearning
import dev.pampa.pampai.feature.assistant.chat.LINKED_FIELD_TAG
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.8a · Il pop-up di Aria con la Fluid Keyboard in «modo Aria» (P-80, contratto «Tastiera su misura» v1.1):
 * il campo vero dichiara aspetto e dettatura unica, i comandi della tastiera (affidabile: elenco e firma Pampa)
 * comandano **un solo** microfono, la dettatura scrive nel campo senza chiedere ad Aria, il tocco sulle parole dal vivo
 * le inserisce così come sono (P5), e la zona dei tasti (`canvas`) decide dove stanno le parole e il fascio (P4, P7).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi", shadows = [PampaSignedKeyboardShadow::class])
class SessionImeLinkTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val sent = mutableListOf<Pair<String, Bundle?>>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private lateinit var rig: SessionRig
  private lateinit var composeView: View
  private lateinit var info: EditorInfo
  private val window = mutableStateOf(geometry(imeBottom = 0))
  private val actions = SessionActions(hide = {}, expand = {}, openAssistSettings = {}, chip = {})

  @Before fun setUp() {
    PampaKeyboardRig.activate(context)
    PampaKeyboardRig.record(context, sent)
  }

  @After fun tearDown() {
    scope.cancel()
  }

  /** Uno schermo di 1200 × 2580 px (400 × 860 dp a 3x) con la finestra del pop-up a tutto schermo. */
  private fun geometry(imeBottom: Int) = SessionWindowGeometry(0, 0, 1200, 2580, 1200, 2580, imeBottom = imeBottom)

  private fun mount(dark: Boolean = false, locked: Boolean = false, imeBottom: Int = 0, rigSetup: (SessionRig) -> Unit = {}) {
    window.value = geometry(imeBottom)
    rig = SessionRig(scope).also(rigSetup)
    rig.controller.onShow(startVoice = false, locked = locked)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      composeView = LocalView.current
      PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, actions, testWindow = window.value) }
      }
    }
    advance()
  }

  /**
   * L'orologio e' a mano (la Perla e il fascio non stanno mai fermi): prima si lasciano arrivare i flussi, poi si danno
   * i fotogrammi per ricomporre, poi si lasciano girare gli effetti che ne nascono.
   */
  private fun advance(ms: Long = 160) {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(ms)
    rule.waitForIdle()
    rule.mainClock.advanceTimeByFrame()
    rule.waitForIdle()
  }

  /** La tastiera apre il campo vero del pop-up: `EditorInfo` e la connessione dalla vista di Compose. */
  private fun openField(): InputConnection {
    rule.onNodeWithTag(LINKED_FIELD_TAG).performClick()
    advance()
    info = EditorInfo()
    val ic = composeView.onCreateInputConnection(info)
    assertNotNull("il campo del pop-up deve avere una sessione di scrittura", ic)
    sent.clear()
    return ic!!
  }

  private fun InputConnection.send(command: FluidVoiceCommand, data: Bundle? = null) {
    assertTrue(performPrivateCommand(command.action, data))
    advance()
  }

  private fun states() = PampaKeyboardRig.states(sent)

  private fun tapLiveWords(tag: String) {
    rule.onNode(hasClickAction() and hasAnyAncestor(hasTestTag(tag))).performClick()
    advance()
  }

  private fun tagged(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes()

  @Test fun fieldDeclaresLookAndVoiceToken() {
    mount()
    openField()
    assertEquals(AriaKeyboardLookTest.P80_LINE, info.privateImeOptions)
    assertTrue(info.privateImeOptions.startsWith("dev.pampa.keyboard.look=1;"))
    assertTrue(info.privateImeOptions.endsWith(",dev.pampa.voice=1"))
  }

  @Test fun darkThemeFieldDeclaresModeDark() {
    mount(dark = true)
    openField()
    assertEquals(AriaKeyboardLookTest.P80_LINE.replace(";mode:light;", ";mode:dark;"), info.privateImeOptions)
  }

  @Test fun keyboardListenDictatesIntoTheField() {
    mount()
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    assertEquals(1, rig.dictations)
    assertEquals(listOf("listening"), states())
    rig.micLevel.value = MicLevel(level = 0.7f, speaking = true)
    advance()
    assertTrue("il livello va alla tastiera", sent.any { it.first == FluidVoiceLinkContract.Level })
    ic.send(FluidVoiceCommand.Stop)
    assertEquals(1, rig.stops)
    rig.state.value = AssistantState.Transcribing
    advance()
    rig.finishDictation("ciao mondo")
    advance()
    assertEquals(listOf("listening", "processing", "done"), states())
    assertEquals("Ciao mondo", rig.controller.draft.value)
    verify(exactly = 0) { rig.runtime.submitIfCurrent(any(), any(), any()) }
    verify(exactly = 0) { rig.runtime.startListening(any(), any(), any(), any(), any(), any(), any()) }
  }

  @Test fun listenTwiceReusesTheSameMicrophone() {
    mount()
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Listen)
    assertEquals("un microfono solo", 1, rig.dictations)
    val sessions = sent.filter { it.first == FluidVoiceLinkContract.State }.map { it.second!!.getInt(FluidVoiceLinkContract.ExtraSession) }.toSet()
    assertEquals("la stessa sessione d'ascolto", 1, sessions.size)
    assertTrue(states().all { it == "listening" })
  }

  @Test fun popupVoiceIsContinuedByTheKeyboard() {
    mount()
    val ic = openField()
    // Aria sta gia' ascoltando una domanda a voce: la tastiera continua quello stesso ascolto.
    rig.state.value = AssistantState.Listening(0L)
    advance()
    ic.send(FluidVoiceCommand.Listen)
    assertEquals(0, rig.dictations)
    assertEquals("listening", states().last())
  }

  @Test fun tapOnLiveWordsCommitsRawInListening() {
    mount()
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    rig.partial.value = "metti il latte"
    advance()
    tapLiveWords(SessionOverlayTags.WordsField)
    assertEquals("Metti il latte", rig.controller.draft.value)
    assertEquals("dritto da listening a done", listOf("listening", "done"), states())
    assertTrue("ascolto annullato", rig.cancels >= 1)
    verify(exactly = 0) { rig.runtime.submitIfCurrent(any(), any(), any()) }
  }

  @Test fun tapOnLiveWordsCommitsRawInProcessing() {
    mount()
    rig.controller.draft.value = "Allora"
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Stop)
    rig.state.value = AssistantState.Transcribing
    rig.partial.value = "ci vediamo domani"
    advance()
    tapLiveWords(SessionOverlayTags.WordsField)
    // Niente punteggiatura di Aria: spazio, e la frase continua com'era.
    assertEquals("Allora ci vediamo domani", rig.controller.draft.value)
    assertEquals(listOf("listening", "processing", "done"), states())
    assertTrue("trascrizione annullata", rig.cancels >= 1)
  }

  @Test fun keyboardCancelKeepsTheDraft() {
    mount()
    rig.controller.draft.value = "bozza"
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Cancel)
    assertEquals(listOf("listening", "idle"), states())
    assertEquals("bozza", rig.controller.draft.value)
    assertEquals(1, rig.cancels)
  }

  @Test fun canvasPutsWordsInKeyZoneWithCeiling() {
    mount(imeBottom = 900)
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(120, 60)))
    rig.partial.value = "ciao"
    advance()
    assertEquals(1, tagged(SessionOverlayTags.WordsKeyboard).size)
    assertTrue(tagged(SessionOverlayTags.WordsField).isEmpty())
    // La zona: 2580 − 900 + 120 = 1800 px dall'alto, fino a 2580 − 60 = 2520.
    val words = rule.onNodeWithTag(SessionOverlayTags.WordsKeyboard).fetchSemanticsNode().boundsInRoot
    assertEquals(1800f, words.top, 1f)
    assertEquals(720f, words.height, 1f)
    val glow = rule.onNodeWithTag(SessionOverlayTags.Glow).fetchSemanticsNode().config
    assertEquals(GlowPlace.Keyboard, glow[SessionOverlayTags.GlowPlaceKey])
    assertEquals(600.dp, glow[SessionOverlayTags.GlowCeilingKey])
    // Il foglio continua sotto la tastiera.
    assertEquals(1, tagged(SessionOverlayTags.ImeBacking).size)
    // Il tocco sulle parole nella zona dei tasti: dentro cosi' com'e', e `done`.
    tapLiveWords(SessionOverlayTags.WordsKeyboard)
    assertEquals("Ciao", rig.controller.draft.value)
    assertEquals("done", states().last())
  }

  @Test fun canvasFalseShowsWordsAboveTheField() {
    mount(imeBottom = 900)
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.Unavailable))
    rig.partial.value = "ciao"
    advance()
    assertEquals(1, tagged(SessionOverlayTags.WordsField).size)
    assertTrue(tagged(SessionOverlayTags.WordsKeyboard).isEmpty())
    assertTrue("P4: nessun fascio di PampAI sotto la tastiera", tagged(SessionOverlayTags.Glow).isEmpty())
  }

  @Test fun incognitoFallsBackAndDropsVocabulary() {
    mount(imeBottom = 900)
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen, FluidVoiceLinkContract.commandData(FluidVoiceCommand.Listen, incognito = true))
    assertEquals(true, rig.lastIncognito)
    ic.send(FluidVoiceCommand.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(120, 60)))
    rig.partial.value = "ciao"
    advance()
    assertEquals(1, tagged(SessionOverlayTags.WordsField).size)
    assertTrue(tagged(SessionOverlayTags.WordsKeyboard).isEmpty())
    assertTrue(tagged(SessionOverlayTags.Glow).isEmpty())
  }

  @Test fun closedKeyboardGlowRisesFromTheSheet() {
    mount(imeBottom = 0)
    rig.state.value = AssistantState.Listening(0L)
    advance()
    val glow = rule.onNodeWithTag(SessionOverlayTags.Glow).fetchSemanticsNode().config
    assertEquals(GlowPlace.Sheet, glow[SessionOverlayTags.GlowPlaceKey])
    assertEquals(Dp.Unspecified, glow[SessionOverlayTags.GlowCeilingKey])
    rig.state.value = AssistantState.Working("domanda", 0, 1, "thinking", 0, ProviderId.defaultOrder.first())
    advance()
    assertEquals(GlowPlace.Sheet, rule.onNodeWithTag(SessionOverlayTags.Glow).fetchSemanticsNode().config[SessionOverlayTags.GlowPlaceKey])
    rig.state.value = AssistantState.Idle
    advance()
    assertTrue(tagged(SessionOverlayTags.Glow).isEmpty())
  }

  @Test fun voicePlanCoversP4AndP7() {
    val listening = AssistantState.Listening(0L)
    val thinking = AssistantState.Working("d", 0, 1, "thinking", 0, ProviderId.defaultOrder.first())
    assertEquals(SessionVoicePlan(GlowPlace.Keyboard, false, WordsPlace.Keyboard), SessionVoicePlan.of(listening, imeVisible = true, canvas = true, hasWords = true))
    assertEquals(SessionVoicePlan(GlowPlace.Keyboard, true, WordsPlace.Keyboard), SessionVoicePlan.of(AssistantState.Transcribing, imeVisible = true, canvas = true, hasWords = true))
    assertEquals(SessionVoicePlan(GlowPlace.None, false, WordsPlace.AboveField), SessionVoicePlan.of(listening, imeVisible = true, canvas = false, hasWords = true))
    assertEquals(SessionVoicePlan(GlowPlace.Sheet, false, WordsPlace.AboveField), SessionVoicePlan.of(listening, imeVisible = false, canvas = false, hasWords = true))
    assertEquals(SessionVoicePlan(GlowPlace.Sheet, true, WordsPlace.None), SessionVoicePlan.of(thinking, imeVisible = false, canvas = false, hasWords = false))
    assertEquals(SessionVoicePlan(GlowPlace.None, false, WordsPlace.None), SessionVoicePlan.of(thinking, imeVisible = true, canvas = false, hasWords = false))
    assertEquals(SessionVoicePlan(GlowPlace.None, false, WordsPlace.None), SessionVoicePlan.of(AssistantState.Idle, imeVisible = false, canvas = false, hasWords = false))
  }

  @Test fun hostNeverFiltersObscuredTouches() {
    val host = SessionComposeHost(context)
    assertFalse(host.filterTouchesWhenObscured)
    assertFalse(host.content.filterTouchesWhenObscured)
    mount()
    assertFalse(composeView.filterTouchesWhenObscured)
  }

  @Test fun lockedPhoneMutesLinkAndBubbles() {
    shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
    mount(locked = true) { rig ->
      rig.apps.value = listOf(SessionRig.app("dev.pampa.weather", "Fluid Weather", "meteo"))
      rig.screen.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = true)
      rig.screen.setScreenshot(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    }
    val ic = openField()
    // A schermo bloccato nessun aspetto, ma la dettatura unica resta dichiarata: la tastiera non ascolta per conto suo.
    assertEquals(FluidVoiceLinkContract.Token, info.privateImeOptions)
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null))
    advance()
    assertEquals("nessun microfono dalla tastiera", 0, rig.dictations)
    assertTrue("niente alla tastiera", sent.isEmpty())
    assertTrue("nessuna bolla sul telefono bloccato", tagged(SessionSuggestionTags.Row).isEmpty())
    assertTrue(rig.controller.lockedState.value)
  }

  @Test fun unlockedPhoneShowsBubblesAndAsks() {
    mount { rig ->
      rig.apps.value = listOf(SessionRig.app("dev.pampa.weather", "Fluid Weather", "meteo"))
      rig.screen.beginShow(hasAssist = true, hasScreenshot = false, source = "assist", lockscreen = false)
      rig.screen.addWindow(null, "dev.pampa.weather")
    }
    advance()
    assertEquals(1, tagged(SessionSuggestionTags.Row).size)
    rule.onNodeWithTag(SessionSuggestionTags.bubble("app:dev.pampa.weather")).performClick()
    advance()
    verify(exactly = 1) { rig.runtime.submitIfCurrent(match { it.question == "Che tempo fa oggi?" }, any(), false) }
  }

  @Test fun barStopInTranscribingSendsIdle() {
    mount()
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Stop)
    rig.state.value = AssistantState.Transcribing
    advance()
    assertEquals(listOf("listening", "processing"), states())
    // B-1: il tasto Stop nel campo durante la trascrizione deve azzerare `dictationActive` e mandare `idle`.
    rule.onNodeWithTag("aria-final-action").performClick()
    advance()
    assertFalse(rig.controller.dictationActive.value)
    assertEquals(listOf("listening", "processing", "idle"), states())
  }

  @Test fun listenInTranscribingRepliesAtOnce() {
    mount()
    val ic = openField()
    // B-2 (caso 1): trascrizione di una domanda del pop-up (non dettatura) -> `error(busy)` subito.
    rig.state.value = AssistantState.Transcribing
    advance()
    sent.clear()
    ic.send(FluidVoiceCommand.Listen)
    assertEquals(listOf("error"), states())
    assertEquals("busy", sent.last { it.first == FluidVoiceLinkContract.State }.second!!.getString(FluidVoiceLinkContract.ExtraError))

    // B-2 (caso 2): trascrizione di una dettatura nostra -> `processing` subito (nessun timeout 1 s).
    rig.state.value = AssistantState.Idle
    advance()
    ic.send(FluidVoiceCommand.Listen)
    rig.state.value = AssistantState.Transcribing
    advance()
    sent.clear()
    ic.send(FluidVoiceCommand.Listen)
    assertEquals(listOf("processing"), states())
  }

  @Test fun onHideDuringVoiceSendsIdleSync() {
    mount()
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    sent.clear()
    // B-4: `idle` deve partire in modo sincrono dentro `onHide()` (prima di `host.pause()` / `advance()`).
    rule.runOnIdle { rig.controller.onHide() }
    assertEquals(listOf("idle"), states())
    assertFalse(rig.controller.dictationActive.value)
  }

  @Test fun keyboardStopAfterPopupVoiceWritesDraft() {
    mount()
    val ic = openField()
    // C-1: il pop-up stava gia' ascoltando in modalita' voce -> domanda; `Listen` la promuove a dettatura nel campo.
    rig.state.value = AssistantState.Listening(0L)
    advance()
    ic.send(FluidVoiceCommand.Listen)
    assertEquals("nessun secondo microfono", 0, rig.dictations)
    assertEquals("ascolto promosso a dettatura", 1, rig.promotions)
    ic.send(FluidVoiceCommand.Stop)
    rig.state.value = AssistantState.Transcribing
    advance()
    rig.finishDictation("testo nel campo")
    advance()
    assertEquals("Testo nel campo", rig.controller.draft.value)
    assertEquals("done", states().last())
    verify(exactly = 0) { rig.runtime.submitIfCurrent(any(), any(), any()) }
  }

  @Test fun doubleTapLiveWordsCommitsOnlyOnce() {
    mount()
    rig.clearPartialOnCancel = false
    val ic = openField()
    ic.send(FluidVoiceCommand.Listen)
    rig.partial.value = "ciao"
    advance()
    // C-2: due tocchi rapidi prima che `partial` venga azzerato in modo asincrono scrivono una sola volta.
    assertTrue(rig.controller.commitLiveDictation())
    assertFalse(rig.controller.commitLiveDictation())
    assertEquals("Ciao", rig.controller.draft.value)
  }

  @Test fun lateLockscreenClearsSessionAndDraft() {
    mount { rig ->
      rig.conversation.value = 42L
      rig.apps.value = listOf(SessionRig.app("dev.pampa.weather", "Fluid Weather", "meteo"))
      rig.screen.beginShow(hasAssist = true, hasScreenshot = true, source = "assist", lockscreen = false)
      rig.screen.setScreenshot(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
    }
    rig.controller.draft.value = "bozza segreta"
    assertTrue(rig.controller.attachScreen())
    advance()
    // C-6: `onLockscreenShown()` tardiva isola subito conversazione, bozza, allegati e suggerimenti.
    rig.screen.setLockscreen(true)
    advance()
    assertTrue(rig.controller.lockedState.value)
    assertEquals(null, rig.conversation.value)
    assertEquals("", rig.controller.draft.value)
    assertTrue(rig.controller.attachments.value.isEmpty())
    assertTrue(tagged(SessionSuggestionTags.Row).isEmpty())
  }

  @Test fun temporaryChatSetsFlagAndDropsCanvas() {
    mount(imeBottom = 900) { rig -> rig.controller.temporaryChat.value = true }
    val ic = openField()
    assertTrue(info.fluidNoPersonalizedLearning())
    ic.send(FluidVoiceCommand.Listen)
    ic.send(FluidVoiceCommand.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(120, 60)))
    rig.partial.value = "segreto"
    advance()
    // N-2: con `temporaryChat = true` la zona tastiera non e' mai di PampAI (ripiego sopra il campo, 0 fascio sotto).
    assertEquals(1, tagged(SessionOverlayTags.WordsField).size)
    assertTrue(tagged(SessionOverlayTags.WordsKeyboard).isEmpty())
    assertTrue(tagged(SessionOverlayTags.Glow).isEmpty())
  }

  @Test fun fieldMicDictatesWhenKeyboardOpen() {
    mount(imeBottom = 900)
    openField()
    // N-1: a tastiera aperta toccare il microfono del campo apre la dettatura nel campo, non `startListening`.
    rule.onNodeWithTag("aria-final-action").performClick()
    advance()
    assertEquals(1, rig.dictations)
    assertEquals(listOf("listening"), states())
    verify(exactly = 0) { rig.runtime.startListening(any(), any(), any(), any(), any(), any(), any()) }
  }
}
