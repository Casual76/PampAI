package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.memory.SharedMessageProvenance
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import java.time.Duration
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import org.robolectric.util.ReflectionHelpers

/**
 * Un testo o dei file di un'altra app che arrivano mentre qui c'era qualcosa di non inviato: prima si chiede, e niente sparisce
 * senza che la persona lo sappia.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class IncomingShareTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(Dispatchers.Main.immediate)
  private val said = mutableListOf<String>()
  private val text = "Una frase inventata di un'altra app"

  @After fun tearDown() {
    scope.cancel()
    SharedMessageProvenance(context).clearAll()
  }

  private fun tick(count: Int = 1) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun mount(f: ChatVmFixture, registry: SaveableStateRegistry = SaveableStateRegistry(null) { true }) {
    rule.mainClock.autoAdvance = false
    scope.launch { f.vm.notices.collect { said += it } }
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
            ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
        }
      }
    }
    tick(40)
  }

  private fun fixture(id: Long? = 1L, temporary: Boolean = false) = ChatVmFixture(context, conversationId = id, temporary = temporary,
    aiSettings = MutableStateFlow(AiSettings(enabled = true)), verifiedForLayout = true).also { f ->
    every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) }
    if (id != null) f.messages.value = listOf(ChatVmFixture.question(10, "Domanda di prima"), ChatVmFixture.answer(11, 10, "Risposta di prima"))
  }

  private val field get() = rule.onNode(hasSetTextAction())
  private fun written() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
  private fun type(value: String) { field.performTextInput(value); tick(10) }
  private fun sheets() = rule.onAllNodesWithTag(INCOMING_SHARE_TAG).fetchSemanticsNodes().size
  private fun share(f: ChatVmFixture, value: String? = text, files: List<Uri> = emptyList()) { f.vm.receiveShare(value, files); tick(60) }
  private fun choose(label: String) { rule.onNodeWithText(label, useUnmergedTree = true).performClick(); tick(60) }
  private fun tray(f: ChatVmFixture) = ReflectionHelpers.getField<MutableStateFlow<List<PendingAttachment>>>(f.vm, "pendingAttachments")
  private fun landed(f: ChatVmFixture, count: Int) = rule.waitUntil(5_000) { tick(1); tray(f).value.size == count }

  /** Un file finto di un'altra app, che si legge davvero; [ready] lo fa arrivare più tardi. */
  private fun file(name: String, ready: CountDownLatch? = null): Uri = Uri.parse("content://prova/$name").also { uri ->
    shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { ready?.await(); name.toByteArray().inputStream() }
  }

  private fun photo() = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "foto.jpg", byteArrayOf(1, 2, 3))

  private fun send(f: ChatVmFixture): AssistantRequest {
    val before = f.submitted.size
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { tick(1); f.submitted.size > before }
    tick(10)
    return f.submitted.last()
  }

  @Test fun withNothingToLoseItOpensAtOnce() {
    val f = fixture()
    mount(f)
    val before = f.vm.composerEpoch.value
    share(f)
    assertEquals(0, sheets())
    assertEquals(text, f.vm.shared.value?.text)
    assertEquals("in una chat nuova", before + 1, f.vm.composerEpoch.value)
  }

  @Test fun addHereLosesNothing() {
    val f = fixture()
    mount(f)
    type("La domanda che stavo scrivendo")
    share(f)
    assertEquals(1, sheets())
    rule.onNodeWithText(IncomingShare.UNSENT_TITLE).assertIsDisplayed()
    rule.onNodeWithText(IncomingShare.LOSES_UNSENT, useUnmergedTree = true).assertExists()
    assertNull("aspetta la scelta", f.vm.shared.value)
    assertEquals("La domanda che stavo scrivendo", written())
    choose(IncomingShare.ADD)
    assertEquals(0, sheets())
    assertEquals("La domanda che stavo scrivendo", written())
    rule.onNodeWithText(text).assertExists()
    val sent = send(f)
    assertEquals("nella chat aperta", 1L, sent.conversationId)
    assertEquals("La domanda che stavo scrivendo\n\n> $text", sent.question)
    assertEquals("La domanda che stavo scrivendo", sent.words)
    assertEquals("share", sent.source)
  }

  @Test fun review5ContinueWithQuoteOnExistingChat() {
    val f = fixture()
    mount(f)
    type("Continua la storia")
    share(f, "Nella casa viveva un gufo.")
    choose(IncomingShare.ADD)
    val sent = send(f)
    assertEquals(1L, sent.conversationId)
    assertEquals("Continua la storia\n\n> Nella casa viveva un gufo.", sent.question)
    assertEquals("Continua la storia", sent.words)
    assertEquals("share", sent.source)
  }

  @Test fun openANewChatWhenThePersonSaysSo() {
    val f = fixture()
    mount(f)
    type("Da perdere")
    share(f)
    choose(IncomingShare.OPEN)
    assertEquals("", written())
    assertEquals(text, f.vm.shared.value?.text)
    val sent = send(f)
    assertNull(sent.conversationId)
    assertEquals("> $text", sent.question)
    assertEquals("", sent.words)
  }

  @Test fun closingTheSheetChangesNothing() {
    val f = fixture()
    mount(f)
    type("Resta qui")
    share(f)
    choose(IncomingShare.CANCEL)
    assertEquals(0, sheets())
    assertEquals("Resta qui", written())
    assertNull("si scarta", f.vm.shared.value)
    assertNull(f.vm.incoming.value)
    val sent = send(f)
    assertEquals("Resta qui", sent.question)
    assertEquals("app", sent.source)
  }

  /** Allegati, una modifica in corso, un testo che aspettava già, una chat temporanea coi suoi messaggi. */
  @Test fun everythingUnsentCounts() {
    fun asked(f: ChatVmFixture): IncomingShare {
      f.vm.receiveShare(text, emptyList())
      return checkNotNull(f.vm.incoming.value)
    }
    val photos = fixture()
    photos.vm.field = ComposerState()
    val tray = ReflectionHelpers.getField<MutableStateFlow<List<PendingAttachment>>>(photos.vm, "pendingAttachments")
    tray.value = listOf(photo())
    asked(photos).let { assertTrue(it.unsent && !it.temporary) }
    photos.vm.addIncoming()
    assertEquals("la foto resta", 1, tray.value.size)
    assertEquals(text, photos.vm.shared.value?.text)

    val waiting = fixture()
    waiting.vm.quoteShared("Il primo testo")
    assertTrue(asked(waiting).unsent)
    waiting.vm.addIncoming()
    assertEquals("Il primo testo\n\n$text", waiting.vm.shared.value?.text)
  }

  @Test fun aTemporaryChatIsNotThrownAway() {
    val f = fixture(temporary = true)
    mount(f)
    share(f)
    rule.onNodeWithText(IncomingShare.TEMPORARY_TITLE).assertIsDisplayed()
    rule.onNodeWithText(IncomingShare.LOSES_TEMPORARY, useUnmergedTree = true).assertExists()
    choose(IncomingShare.ADD)
    assertEquals(1L, send(f).conversationId)
    type("E poi?")
    share(f)
    rule.onNodeWithText(IncomingShare.LOSES_BOTH, useUnmergedTree = true).assertExists()
  }

  /** Il testo aggiunto durante «Modifica» parte con la modifica, e resta distinto. */
  @Test fun anEditTakesTheTextWithIt() {
    val f = fixture()
    mount(f)
    f.vm.field!!.startEditing(f.messages.value.first())
    tick(10)
    share(f)
    assertEquals("la modifica conta", 1, sheets())
    choose(IncomingShare.ADD)
    val sent = send(f)
    assertEquals(Anchor.Edit(10), sent.anchor)
    assertEquals("Domanda di prima\n\n> $text", sent.question)
    assertEquals("Domanda di prima", sent.words)
    assertEquals("share", sent.source)
    assertNull(f.vm.shared.value)
  }

  @Test fun filesFollowTheSameRule() {
    val f = fixture()
    mount(f)
    type("Con un file")
    share(f, null, listOf(Uri.parse("content://prova/uno")))
    assertEquals(1, sheets())
    choose(IncomingShare.CANCEL)
    assertEquals("Con un file", written())
    assertEquals("senza file la provenienza resta sua", "app", f.vm.currentDraftSource())
    share(f, null, listOf(Uri.parse("content://prova/uno")))
    choose(IncomingShare.ADD)
    assertEquals("Con un file", written())
    assertEquals("share", f.vm.currentDraftSource())
  }

  /** Tiene la domanda in partenza: il motore non l'ha ancora accettata. */
  private fun hold(f: ChatVmFixture) = CompletableDeferred<Unit>().also { gate -> coEvery { f.engine.preflight(any()) } coAnswers { gate.await() } }

  private fun arrow() { rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick(); tick(10) }

  /** Una domanda che sta ancora partendo non è inviata: chi arriva intanto chiede. */
  @Test fun aQuestionStillLeavingCounts() {
    val f = fixture()
    mount(f)
    type("Sto partendo")
    val gate = hold(f)
    arrow()
    assertEquals("il campo è già vuoto", "", written())
    share(f)
    assertEquals(1, sheets())
    choose(IncomingShare.ADD)
    gate.complete(Unit)
    tick(30)
    assertEquals("Sto partendo" to "app", f.submitted.single().let { it.question to it.source })
    assertEquals("il testo aspetta la domanda dopo", text, f.vm.shared.value?.text)
    assertEquals("", written())
  }

  /** Rifiutata: tutto com'era, e davanti a quello scritto nel frattempo. */
  @Test fun aRefusedQuestionComesBackWithEverything() {
    val f = fixture()
    mount(f)
    f.vm.field!!.startEditing(f.messages.value.first())
    tick(10)
    share(f, text, listOf(file("uno")))
    choose(IncomingShare.ADD)
    landed(f, 1)
    val gate = hold(f)
    arrow()
    type("Scritto dopo")
    assertEquals("Scritto dopo", written())
    gate.completeExceptionally(IllegalStateException("Non si può adesso"))
    tick(30)
    assertEquals("Domanda di prima\n\nScritto dopo", written())
    assertEquals(ComposerState.Edit(1, 10), f.vm.field!!.editing)
    assertEquals(text, f.vm.shared.value?.text)
    assertEquals(1, tray(f).value.size)
    assertEquals("share", f.vm.currentDraftSource())
    assertTrue("si dice perché", "Non si può adesso" in said)
    assertTrue(f.submitted.isEmpty())
  }

  /** Lo schermo gira, o Android chiude l'app, mentre la domanda parte: torna nel campo, una volta sola. */
  @Test fun aRotationMeanwhileLosesNothing() {
    val f = fixture()
    val before = SaveableStateRegistry(null) { true }
    var registry by mutableStateOf<SaveableStateRegistry?>(before)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        SessionModalRoot(1L) {
          registry?.let {
            CompositionLocalProvider(LocalSaveableStateRegistry provides it) {
              ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
            }
          }
        }
      }
    }
    tick(40)
    type("La domanda")
    val gate = hold(f)
    arrow()
    type("E poi")
    assertEquals("E poi", written())
    val saved = before.performSave()
    assertTrue("$saved", "La domanda" in saved.toString())
    registry = null
    tick(10)
    registry = SaveableStateRegistry(saved) { true }
    tick(40)
    assertEquals("La domanda\n\nE poi", written())
    gate.complete(Unit)
    tick(30)
    assertTrue("quella di prima non parte più", f.submitted.isEmpty())
    assertEquals("La domanda\n\nE poi", written())
    assertEquals("La domanda\n\nE poi", send(f).question)
    assertEquals("", written())
  }

  /** Un testo di soli caratteri invisibili non apre niente, e si dice. */
  @Test fun nothingToReadOpensNothing() {
    val f = fixture()
    mount(f)
    val before = f.vm.composerEpoch.value
    share(f, "\u200B\u202E\uDB40\uDC41")
    assertEquals(before, f.vm.composerEpoch.value)
    assertEquals(0, sheets())
    assertNull(f.vm.shared.value)
    assertEquals(listOf(SHARED_NOTHING), said)
  }

  /** Quello che aspetta la scelta sta solo in memoria. */
  @Test fun theIncomingTextIsNeverSaved() {
    val f = fixture()
    val registry = SaveableStateRegistry(null) { true }
    mount(f, registry)
    type("domanda mia")
    share(f, "Un testo riservato e inventato")
    val saved = registry.performSave().toString() + f.savedState.keys().map { f.savedState.get<Any?>(it) } + f.savedState.savedStateProvider().saveState()
    assertTrue("domanda mia" in saved)
    assertFalse(saved, "riservato" in saved)
  }

  /** La X di una domanda in coda: le parole tornano nel campo, il testo citato sopra, e niente finisce nello stato salvato. */
  @Test fun aQueuedQuestionComesBackInTwoPieces() {
    val f = fixture()
    val registry = SaveableStateRegistry(null) { true }
    mount(f, registry)
    type("Che vuol dire?")
    share(f, "Un testo riservato e inventato")
    choose(IncomingShare.ADD)
    f.runtimeState.value = AssistantState.Working("Altro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { tick(1); f.vm.state.value.queued.isNotEmpty() }
    tick(10)
    f.vm.unqueue(f.vm.state.value.queued.single())
    tick(20)
    assertEquals("Che vuol dire?", written())
    assertEquals("Un testo riservato e inventato", f.vm.shared.value?.text)
    assertEquals("app", f.vm.field!!.source)
    assertFalse("riservato" in registry.performSave().toString())
  }

  /** Una «Modifica» in coda col solo testo citato torna com'era: il campo vuoto, il testo sopra, la modifica in corso. */
  @Test fun aQueuedEditOfOnlyTheQuoteComesBackAsAQuote() {
    val f = fixture()
    val registry = SaveableStateRegistry(null) { true }
    mount(f, registry)
    f.vm.field!!.startEditing(f.messages.value.first())
    f.vm.field!!.text = ""
    share(f, "Un testo riservato e inventato")
    choose(IncomingShare.ADD)
    f.runtimeState.value = AssistantState.Working("Altro", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    tick(10)
    rule.onNodeWithTag("aria-final-action", useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { tick(1); f.vm.state.value.queued.isNotEmpty() }
    tick(10)
    f.vm.unqueue(f.vm.state.value.queued.single())
    tick(20)
    assertEquals("", written())
    assertEquals("Un testo riservato e inventato", f.vm.shared.value?.text)
    assertEquals(ComposerState.Edit(1, 10), f.vm.field!!.editing)
    assertFalse("riservato" in registry.performSave().toString())
    f.runtimeState.value = AssistantState.Idle
    tick(10)
    val sent = send(f)
    assertEquals(Anchor.Edit(10), sent.anchor)
    assertEquals("> Un testo riservato e inventato", sent.question)
    assertEquals("" to "share", sent.words to sent.source)
  }

  /** Chi sta dettando ha una domanda non inviata: si chiede, e la voce si butta solo se la persona apre una chat nuova. */
  @Test fun dictationIsNotThrownAway() {
    val f = fixture()
    mount(f)
    fun thrownAway(times: Int) = verify(exactly = times) { f.runtime.cancelListening(any()) }
    for (state in listOf(AssistantState.Listening(0L), AssistantState.Transcribing)) {
      f.runtimeState.value = state
      tick(10)
      share(f, null, listOf(file("durante")))
      assertEquals("$state, un file", 1, sheets())
      choose(IncomingShare.CANCEL)
      thrownAway(0)
      share(f)
      assertEquals("$state, un testo", 1, sheets())
      rule.onNodeWithText(IncomingShare.UNSENT_TITLE).assertIsDisplayed()
      choose(IncomingShare.ADD)
      thrownAway(0)
      assertEquals("aspetta la domanda dopo", text, f.vm.shared.value?.text)
      f.vm.removeShared()
    }
    share(f)
    rule.onNodeWithText(IncomingShare.LOSES_UNSENT, useUnmergedTree = true).assertExists()
    thrownAway(0)
    choose(IncomingShare.OPEN)
    thrownAway(1)
  }

  /** Anche il momento prima dell'ascolto è già una dettatura. */
  @Test fun aDictationAboutToStartCounts() {
    val f = fixture()
    f.vm.field = ComposerState()
    coEvery { f.runtime.preflight(any()) } coAnswers { awaitCancellation() }
    f.vm.startVoice()
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue(f.vm.preparingVoice.value)
    f.vm.receiveShare(text, emptyList())
    assertTrue(checkNotNull(f.vm.incoming.value).unsent)
    f.vm.addIncoming()
    assertTrue("la voce va avanti", f.vm.preparingVoice.value)
  }

  /** Quello che arriva mentre il foglio aspetta si aggiunge: una scelta sola vale per tutto. */
  @Test fun arrivalsWhileAskingAddUp() {
    val f = fixture()
    mount(f)
    type("La mia domanda")
    share(f, "Primo testo")
    share(f, "Secondo testo", listOf(file("uno")))
    share(f, null, listOf(file("due")))
    share(f, "\u200B")
    assertEquals(1, sheets())
    choose(IncomingShare.ADD)
    assertEquals("Primo testo\n\nSecondo testo", f.vm.shared.value?.text)
    landed(f, 2)
    assertEquals(setOf("uno", "due"), tray(f).value.map { it.name }.toSet())
    assertEquals("La mia domanda", written())
    // Se non ci stanno tutti, si dice.
    said.clear()
    share(f, null, listOf(file("tre"), file("quattro")))
    share(f, null, listOf(file("cinque"), file("sei")))
    choose(IncomingShare.ADD)
    landed(f, 5)
    rule.waitUntil(5_000) { tick(1); said.isNotEmpty() }
    assertEquals("Al massimo 5 allegati per messaggio.", said.first())
    share(f, "Terzo testo")
    share(f, "Quarto testo")
    choose(IncomingShare.OPEN)
    assertEquals("Terzo testo\n\nQuarto testo", f.vm.shared.value?.text)
  }

  /** Un file di un'altra app aggiunto durante «Modifica»: il messaggio resta condiviso, quello dopo è della persona. */
  @Test fun anEditWithASharedFileStaysShared() {
    val f = fixture()
    mount(f)
    f.vm.field!!.startEditing(f.messages.value.first())
    tick(10)
    share(f, null, listOf(file("uno")))
    choose(IncomingShare.ADD)
    landed(f, 1)
    val sent = send(f)
    assertEquals(Anchor.Edit(10), sent.anchor)
    assertEquals(1, sent.attachments.size)
    assertEquals("share", sent.source)
    assertEquals("Domanda di prima", sent.words)
    assertEquals("app", f.vm.currentDraftSource())
    type("Grazie")
    assertEquals("app", send(f).source)
  }

  /** Nel campo di una modifica possono tornare parole di altri: valgono come nell'invio di sempre. */
  @Test fun othersWordsInAnEditAreNotHers() {
    val f = fixture()
    mount(f)
    f.vm.field!!.startEditing(f.messages.value.first())
    f.vm.field!!.fill("Parole di un'altra app", ComposerState.SOURCE_SHARE)
    tick(10)
    val sent = send(f)
    assertEquals(Anchor.Edit(10), sent.anchor)
    assertEquals("" to "share", sent.words to sent.source)
  }

  /** Un file lento arriva quando la domanda è già partita: quella dopo, che lo porta, è condivisa. */
  @Test fun aLateFileKeepsItsOrigin() {
    val f = fixture()
    mount(f)
    val ready = CountDownLatch(1)
    share(f, null, listOf(file("lento", ready)))
    type("Intanto dimmi questo")
    assertEquals(0, send(f).attachments.size)
    share(f)
    assertEquals("si sta ancora leggendo: una chat nuova lo perderebbe", 1, sheets())
    choose(IncomingShare.CANCEL)
    ready.countDown()
    landed(f, 1)
    type("Riassumi il file")
    val sent = send(f)
    assertEquals(1, sent.attachments.size)
    assertEquals("share", sent.source)
    assertEquals("app", f.vm.currentDraftSource())
  }

  /** Il file condiviso di una domanda ripresa resta nel vassoio mentre parte altro, scritto o a voce: resta condiviso. */
  @Test fun aFileTakenBackKeepsItsOrigin() {
    for (meanwhile in listOf("un suggerimento", "la voce")) {
      val f = fixture()
      val composer = ComposerState()
      f.vm.field = composer
      val request = AssistantRequest(1L, "Riassumi il file", AskMode.TEXT, listOf(photo()), source = "share", words = "Riassumi il file")
      f.track.value = f.track.value.copy(queued = listOf(QueuedRequest(request, 5L)))
      every { f.runtime.takenBack(5L) } returns QueuedRequest(request, 5L)
      shadowOf(Looper.getMainLooper()).idle()
      f.vm.unqueue(QueuedQuestion(request.question, request.attachments, 1L, request, 5L))
      assertEquals("Riassumi il file", composer.text)
      runBlocking {
        if (meanwhile == "la voce") {
          f.vm.startVoice(hasComposerText = false)
          shadowOf(Looper.getMainLooper()).idle()
          verify(exactly = 1) { f.runtime.startListening(any(), any(), any(), any(), any(), any(), any()) }
        } else {
          assertTrue(f.vm.send("Fammi un esempio", suggestion = true))
          assertEquals(0, f.submitted.last().attachments.size)
        }
        assertEquals(meanwhile, 1, tray(f).value.size)
        assertTrue(f.vm.send(composer.text, composer.source))
      }
      assertEquals(meanwhile, 1, f.submitted.last().attachments.size)
      assertEquals(meanwhile, "share", f.submitted.last().source)
      assertEquals(meanwhile, "app", f.vm.currentDraftSource())
    }
  }

  /** Corretto e poi annullato, un messaggio con un testo di altri non diventa della persona. */
  @Test fun wordsLeftByACancelledEditAreNotHers() = runBlocking {
    val f = fixture()
    SharedMessageProvenance(context).markShared(1L, 10L)
    val composer = ComposerState()
    f.vm.field = composer
    val message = f.messages.value.first()
    composer.startEditing(message, f.vm.fromAnotherApp(message))
    composer.text += " e altro"
    composer.cancelEditing(f.messages.value)
    assertTrue(f.vm.send(composer.text, composer.source))
    val sent = f.submitted.single()
    assertEquals("share", sent.source)
    assertEquals("nel dubbio, tutto di altri", "", sent.words)
    assertFalse("una domanda sua no", f.vm.fromAnotherApp(f.messages.value.last()))
  }
}
