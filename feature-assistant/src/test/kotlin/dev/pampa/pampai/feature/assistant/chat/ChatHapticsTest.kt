package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 7.1, § 9.5.3–4) · I momenti dell'aptica dal `ChatViewModel`: ogni momento della tabella lascia il suo
 * evento una volta, e tornare nella chat non rivibra. Vale per la chat nuova (conversazione nulla) e per una salvata: il
 * ViewModel guarda lo stato del runtime, non i messaggi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatHapticsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() {
    scope.cancel()
    Dispatchers.resetMain()
  }

  private fun record(f: ChatVmFixture): MutableList<FluidHapticEvent> {
    val events = mutableListOf<FluidHapticEvent>()
    scope.launch { f.vm.hapticEvents.collect { events += it } }
    return events
  }

  private fun working() = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
  private fun answering(text: String) = AssistantState.Answering("Domanda", text, ProviderId.GROQ)
  private fun done() = AssistantState.Done("Domanda", "Risposta", emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 10L)

  private fun fixtures() = listOf(ChatVmFixture(context), ChatVmFixture(context, conversationId = null))

  /**
   * F12.pampai.6b2 (D-4) · Un orologio dei colpi che avanza di un secondo a ogni lettura: ogni `Error` e' «vecchio» quando
   * arriva il tick dopo. Robolectric tiene fermo `SystemClock`, e le prove che non parlano di D-4 vogliono i tick di prima.
   */
  private fun ChatVmFixture.ticking() = apply {
    var now = 0L
    vm.hapticClock = { now += 1_000L; now }
  }

  @Test
  fun everyMomentLeavesItsEventOnce() = fixtures().map { it.ticking() }.forEach { f ->
    val events = record(f)
    f.runtimeState.value = working()
    f.runtimeState.value = answering("Ciao")
    f.runtimeState.value = answering("Ciao a te")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.ReplyReady), events)
    events.clear()

    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    f.runtimeState.value = AssistantState.SwitchingProvider("Domanda", ProviderId.GROQ, ProviderId.GEMINI)
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.PROVIDER, null, null, null, provider = ProviderId.GEMINI)
    // Decisione del 10/12: un tick quando l'attesa comincia, nessuno a ogni secondo; qui finisce col cambio di servizio, che
    // ha il suo colpo.
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.ProviderSwitched, FluidHapticEvent.Error), events)
    events.clear()

    // L'engine aspetta e riprova lo stesso servizio: un tick quando comincia, uno quando riprova.
    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    f.runtimeState.value = answering("Eccomi")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick, FluidHapticEvent.ReplyReady), events)
    events.clear()

    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Cancelled("Domanda", null)
    f.runtimeState.value = AssistantState.Listening(0)
    f.runtimeState.value = AssistantState.Transcribing
    assertEquals(listOf(FluidHapticEvent.Stop, FluidHapticEvent.ListenStart, FluidHapticEvent.ListenEnd), events)
    events.clear()

    f.vm.resolve(7L, confirmed = true)
    f.vm.resolve(8L, confirmed = false)
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.Reject), events)
    assertEquals(listOf(7L to true, 8L to false), f.resolved)
  }

  @Test
  fun trustedActionReceiptConfirmsOnce() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    // Una lettura e una scrittura ancora in corso: niente.
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-lettura", ToolOutcome.COMPLETED, write = false), dispatched("op-sveglia")))
    assertTrue(events.isEmpty())
    // La sveglia fatta, senza foglio: un colpo, e uno solo anche se Room riemette.
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-lettura", ToolOutcome.COMPLETED, write = false), receipt("op-sveglia", ToolOutcome.COMPLETED)))
    f.messages.value = f.messages.value.toList()
    f.runtimeState.value = answering("Fatto")
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed), events)
  }

  @Test
  fun yesInSheetAndReceiptSoundOnce() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.COMPLETED)))
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed), events)
  }

  @Test
  fun returningToTheChatDoesNotVibrate() {
    listOf(done(), AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)).forEach { last ->
      // Un ViewModel ricreato (rotazione, processo riaperto) davanti a una risposta gia' finita o fallita: il primo stato
      // che vede gli arriva in silenzio.
      val recreated = ChatVmFixture(context, initial = last)
      assertEquals("$last", 0, recreated.vm.hapticsEmitted)
      // Tornare dalle impostazioni: la chat raccoglie di nuovo gli eventi, lo stato e' lo stesso, niente si ripete.
      val back = record(recreated)
      recreated.vm.onChatHidden()
      recreated.vm.onChatVisible()
      recreated.runtimeState.value = last
      assertTrue("$last: $back", back.isEmpty())
      assertEquals(0, recreated.vm.hapticsEmitted)
    }
  }

  /**
   * Decisione del 10/12: il conto del riprovo da solo da' un tick quando comincia e uno quando Aria riprova, non a ogni secondo.
   * F12.pampai.6b2 (D-4 di Alessio, 10/12): con l'`Error` appena suonato (meno di 300 ms) il tick d'inizio si salta, un colpo
   * solo; resta quello di quando Aria riprova. Con l'`Error` piu' vecchio, i due tick come prima.
   */
  @Test
  fun autoRetryTicksAtStartAndRetry() {
    listOf(100L to listOf(FluidHapticEvent.Error), 400L to listOf(FluidHapticEvent.Error, FluidHapticEvent.WaitTick)).forEach { (gap, start) ->
      val f = ChatVmFixture(context)
      // L'errore a 1.000 ms, il tick d'inizio [gap] dopo; poi il riprovo, molto dopo.
      val clock = ArrayDeque(listOf(1_000L, 1_000L + gap))
      f.vm.hapticClock = { clock.removeFirstOrNull() ?: 100_000L }
      val seconds = Channel<Unit>(Channel.UNLIMITED)
      f.vm.autoRetryPause = { seconds.receive() }
      f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
      f.vm.onChatVisible()
      val events = record(f)
      val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf("75")), """{"error":{"message":"requests per minute (RPM)"}}""")
      f.runtimeState.value = working()
      f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, error, 75, null, provider = ProviderId.GROQ)
      assertEquals("errore e tick a $gap ms", start, events)
      events.clear()
      repeat(74) { seconds.trySend(Unit) }
      assertTrue("nessun tick a ogni secondo: $events", events.isEmpty())
      seconds.trySend(Unit)
      assertEquals("Aria riprova: un tick", listOf(FluidHapticEvent.WaitTick), events)
      f.runtimeState.value = working()
      f.runtimeState.value = answering("Eccomi")
      f.runtimeState.value = done()
      assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.ReplyReady), events)
    }
  }

  /**
   * F12.pampai.6b2 (verifica 3 della `.6b1`, rilievo 1) · Un «Si'» toccato quando il raccoglitore non aveva ancora visto
   * nessuna scrittura aperta (nessuna candidata) non zittisce una scrittura nata **dopo** il tocco: l'azione fidata T suona.
   */
  @Test
  fun yesWithoutCandidatesSparesLaterWrite() {
    val f = ChatVmFixture(context)
    f.vm.wallClock = { 5_000L }
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
    showReceipts(f, dispatched("op-t").copy(createdAtMillis = 6_000L))
    showReceipts(f, receipt("op-t", ToolOutcome.COMPLETED).copy(createdAtMillis = 6_000L))
    assertEquals("il «Si'» e poi l'azione fidata nata dopo", listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ActionConfirmed), events)
  }

  /**
   * F12.pampai.6b2 (verifica 3, rilievo 2) · Due attese dell'engine nell'ordine vero: la ripresa dopo la prima attesa passa
   * (il `Channel` la lascia andare) e trova di nuovo il limite. Un tick all'inizio, uno alla ripresa, uno all'attesa nuova
   * (dopo una ripresa gia' suonata e' l'inizio di un'altra attesa), uno alla ripresa dopo.
   */
  @Test
  fun twoEngineWaitsInRealOrder() {
    val f = ChatVmFixture(context)
    val restart = Channel<Unit>(Channel.UNLIMITED)
    f.vm.engineRetryPause = { restart.receive() }
    val events = record(f)
    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    restart.trySend(Unit)
    for (left in 60 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    restart.trySend(Unit)
    f.runtimeState.value = answering("Eccomi")
    f.runtimeState.value = done()
    assertEquals(List(4) { FluidHapticEvent.WaitTick } + FluidHapticEvent.ReplyReady, events)
  }

  /**
   * F12.pampai.6b2 (verifica 3, rilievo 3) · L'annuncio di TalkBack dice la stessa frase della bolla: coi servizi gia' al
   * limite per la domanda (una versione sorella al limite del giorno di OpenRouter) e coi cambi del passaggio (Groq al limite,
   * poi Gemini).
   */
  @Test
  fun announcementNamesAllLimited() {
    val sibling = ChatVmFixture.answer(12, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED)
    val f = ChatVmFixture(context, repoSetup = { repo -> io.mockk.coEvery { repo.message(12L) } returns sibling })
    val said = mutableListOf<String>()
    scope.launch { f.vm.announcements.collect { said += it } }
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    f.runs.value = listOf(
      limitRun(1, 12, ProviderId.OPENROUTER, "Rate limit exceeded: free-models-per-day"),
      limitRun(2, 11, ProviderId.GEMINI, "Resource has been exhausted").copy(
        switches = listOf(dev.antigravity.fluidengine.ai.orchestrator.ProviderSwitch(ProviderId.GROQ, ProviderId.GEMINI, dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED)),
      ),
    )
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, null, null, null, provider = ProviderId.GEMINI)
    val line = said.first()
    listOf("OpenRouter", "Groq", "Gemini").forEach { assertTrue("$it in «$line»", line.contains(it)) }
    assertTrue(line, line.endsWith("hanno raggiunto il limite."))
  }

  private fun limitRun(id: Long, messageId: Long, provider: ProviderId, message: String) = dev.pampa.pampai.core.assistant.db.Run(
    id = id, conversationId = 1, messageId = messageId, startedAtMillis = id, finishedAtMillis = id + 1, steps = 1,
    provider = provider, routerModel = null, chatModel = null, deepModel = null, tierReached = null,
    groups = emptyList(), promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0, tools = emptyList(),
    outcome = "error", error = null, contextTokens = null, contextWindow = null,
    failure = dev.pampa.pampai.core.assistant.db.FailureDetail(provider, dev.antigravity.fluidengine.ai.orchestrator.SwitchReason.RATE_LIMITED, 429, message),
  )

  /** Giro 1 (Opus 7) · Un «Si'» seguito da un'azione fallita non zittisce l'azione fidata che viene dopo. */
  @Test
  fun yesThenFailedActionKeepsTheNext() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.ERROR)))
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(receipt("op-sveglia", ToolOutcome.ERROR), receipt("op-promemoria", ToolOutcome.COMPLETED)))
    assertEquals("il «Si'» e poi l'azione fidata", listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ActionConfirmed), events)
  }

  /**
   * Giro 1 (Opus 8) · Tornare in una chat finita senza `reset()` (una notifica, l'overlay che passa la mano): il primo stato
   * della conversazione riaperta non suona.
   */
  @Test
  fun backToFinishedChatWithoutReset() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.runtimeState.value = working()
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.ReplyReady), events)
    events.clear()
    f.showConversation(2L)
    f.showConversation(1L)
    assertTrue("$events", events.isEmpty())
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)
    f.showConversation(2L)
    f.showConversation(1L)
    assertEquals("solo l'errore vero, una volta", listOf(FluidHapticEvent.Error), events)
  }

  /** Giro 2 (Opus 1, a) · Ordine vero: `DISPATCHED` → conferma → «Si'» → `COMPLETED`. Un colpo solo, quello del «Si'». */
  @Test
  fun realOrderConfirmedDoneSoundsOnce() {
    val f = ChatVmFixture(context)
    val events = record(f)
    confirmX(f)
    showReceipts(f, receipt("op-x", ToolOutcome.COMPLETED))
    showReceipts(f, receipt("op-x", ToolOutcome.COMPLETED))
    f.runtimeState.value = answering("Fatto")
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed), events)
  }

  /** Giro 2 (Opus 1, b) · Ordine vero: dopo l'azione confermata, l'azione fidata (`DISPATCHED` → `COMPLETED`) suona. */
  @Test
  fun realOrderTrustedAfterConfirmedSounds() {
    val f = ChatVmFixture(context)
    val events = record(f)
    confirmX(f)
    showReceipts(f, receipt("op-x", ToolOutcome.COMPLETED))
    showReceipts(f, receipt("op-x", ToolOutcome.COMPLETED), dispatched("op-t"))
    assertEquals("la fidata ancora aperta non suona", listOf(FluidHapticEvent.ActionConfirmed), events)
    showReceipts(f, receipt("op-x", ToolOutcome.COMPLETED), receipt("op-t", ToolOutcome.COMPLETED))
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ActionConfirmed), events)
  }

  /** Giro 2 (Opus 1, c) · Ordine vero: l'azione confermata fallisce; l'azione fidata dopo suona lo stesso. */
  @Test
  fun realOrderConfirmedFailedKeepsTheNext() {
    val f = ChatVmFixture(context)
    val events = record(f)
    confirmX(f)
    showReceipts(f, receipt("op-x", ToolOutcome.ERROR))
    showReceipts(f, receipt("op-x", ToolOutcome.ERROR), dispatched("op-t"))
    showReceipts(f, receipt("op-x", ToolOutcome.ERROR), receipt("op-t", ToolOutcome.COMPLETED))
    assertEquals(listOf(FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ActionConfirmed), events)
  }

  /** Giro 2 (Opus 1) · Un «No» del foglio: l'azione rifiutata si chiude senza colpo, e non lega niente. */
  @Test
  fun realOrderRejectedThenTrustedSounds() {
    val f = ChatVmFixture(context)
    val events = record(f)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    showReceipts(f, dispatched("op-x"))
    f.vm.resolve(3L, confirmed = false)
    showReceipts(f, receipt("op-x", ToolOutcome.ERROR))
    showReceipts(f, receipt("op-x", ToolOutcome.ERROR), receipt("op-t", ToolOutcome.COMPLETED))
    assertEquals(listOf(FluidHapticEvent.Reject, FluidHapticEvent.ActionConfirmed), events)
  }

  /**
   * Giro 2 (Opus 2) · Due attese dell'engine di fila (il riprovo dopo la prima trova di nuovo il limite): il conto che risale
   * e' un'attesa nuova. Un tick all'inizio, uno quando riparte piu' in alto, uno quando Aria riprova.
   */
  @Test
  fun secondEngineWaitTicksAgain() {
    val f = ChatVmFixture(context)
    f.vm.engineRetryPause = { kotlinx.coroutines.awaitCancellation() }
    val events = record(f)
    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    for (left in 60 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    f.runtimeState.value = answering("Eccomi")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick, FluidHapticEvent.ReplyReady), events)
  }

  /**
   * Giro 2 (Opus 2) · L'engine riprova un secondo dopo `WaitingRateLimit(…, 1)` senza pubblicare uno stato: il tick «Aria
   * riprova» suona li', quando la richiesta riparte davvero, e non di nuovo col primo testo della risposta.
   */
  @Test
  fun engineRetryTicksWhenItRestarts() {
    val f = ChatVmFixture(context)
    val restart = Channel<Unit>(Channel.UNLIMITED)
    f.vm.engineRetryPause = { restart.receive() }
    val events = record(f)
    f.runtimeState.value = working()
    for (left in 3 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, left)
    assertEquals(listOf(FluidHapticEvent.WaitTick), events)
    restart.trySend(Unit)
    assertEquals("la richiesta riparte: il tick", listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick), events)
    f.runtimeState.value = answering("Eccomi")
    f.runtimeState.value = done()
    assertEquals(listOf(FluidHapticEvent.WaitTick, FluidHapticEvent.WaitTick, FluidHapticEvent.ReplyReady), events)
  }

  /** Giro 2 (Sonnet 8, N4) · Un'attesa che finisce in errore o in uno stop: solo il loro colpo, nessun tick in piu'. */
  @Test
  fun waitEndingInErrorOrStopNoTick() {
    val f = ChatVmFixture(context)
    f.vm.engineRetryPause = { kotlinx.coroutines.awaitCancellation() }
    val events = record(f)
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20)
    events.clear()
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.RATE_LIMITED, null, 75, null, provider = ProviderId.GROQ)
    assertEquals(listOf(FluidHapticEvent.Error), events)
    events.clear()
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda", ProviderId.GROQ, 20)
    events.clear()
    f.runtimeState.value = AssistantState.Cancelled("Domanda", null)
    assertEquals(listOf(FluidHapticEvent.Stop), events)
  }

  /**
   * Giro 2 (Opus 4) · Chat nuova: lo `StateFlow` salta lo stato al lavoro e il runtime arriva gia' fallito insieme al nuovo
   * id (`NO_KEYS`, lanciato prima di ogni chiamata). E' la stessa conversazione: l'errore vibra, una volta.
   */
  @Test
  fun newChatErrorWithSkippedStateVibrates() {
    // Il filo principale a mano: due cambi prima che il ViewModel li raccolga arrivano insieme, come quando lo `StateFlow`
    // salta uno stato perche' il filo e' occupato a comporre la chat nuova.
    val main = kotlinx.coroutines.test.StandardTestDispatcher()
    Dispatchers.setMain(main)
    val f = ChatVmFixture(context, conversationId = null)
    val events = record(f)
    main.scheduler.runCurrent()
    f.runtimeState.value = working()
    main.scheduler.runCurrent()
    f.track.value = LiveTrack(5L, null, LiveOwner(Surface.APP, 5L))
    f.active.value = 5L
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.NO_KEYS, null, null, null)
    main.scheduler.runCurrent()
    assertEquals(listOf(FluidHapticEvent.Error), events)
    // Aprire una chat gia' fallita dalla pagina della chat nuova (a riposo) resta in silenzio.
    val g = ChatVmFixture(context, conversationId = null)
    val quiet = record(g)
    main.scheduler.runCurrent()
    g.track.value = LiveTrack(null, null, LiveOwner(Surface.APP, 7L))
    g.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)
    main.scheduler.runCurrent()
    g.showConversation(7L)
    main.scheduler.runCurrent()
    assertTrue("$quiet", quiet.isEmpty())
  }

  /** Giro 2 (Sonnet 5) · TalkBack: «Risposta pronta.» a fine risposta, la frase dell'errore quando fallisce. */
  @Test
  fun talkBackHearsTheEndAndTheError() {
    val f = ChatVmFixture(context)
    val said = mutableListOf<String>()
    scope.launch { f.vm.announcements.collect { said += it } }
    f.runtimeState.value = working()
    f.runtimeState.value = answering("Ciao")
    f.runtimeState.value = done()
    assertEquals(listOf("Risposta pronta."), said)
    said.clear()
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Failed("Domanda", FailureKind.NETWORK, null, null, null)
    assertEquals(listOf("Niente rete: controlla la connessione. La domanda resta qui."), said)
    said.clear()
    f.runtimeState.value = working()
    f.runtimeState.value = AssistantState.Cancelled("Domanda", null)
    assertTrue("uno stop non si annuncia: $said", said.isEmpty())
  }

  private fun answerWith(vararg receipts: ToolReceipt): Message =
    ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING).copy(receipts = receipts.toList())

  private fun receipt(id: String, outcome: ToolOutcome, write: Boolean = true, settled: Boolean = true) =
    ToolReceipt(id, if (write) "sveglia_imposta" else "calendario_leggi", "fatto", ToolResultDetails(outcome), 1L, isWrite = write, settled = settled)

  /** La riga `DISPATCHED` del registro: scritta prima di eseguire lo strumento, con l'esito provvisorio `UNCERTAIN`. */
  private fun dispatched(id: String) = receipt(id, ToolOutcome.UNCERTAIN, settled = false)

  private fun showReceipts(f: ChatVmFixture, vararg receipts: ToolReceipt) {
    f.messages.value = listOf(ChatVmFixture.question(10), answerWith(*receipts))
  }

  /**
   * L'ordine vero del runtime fino al «Si'»: il registro scrive la riga `DISPATCHED` dell'azione X, poi lo strumento chiede la
   * conferma (`AwaitingConfirmation`), poi la persona tocca «Si'».
   */
  private fun confirmX(f: ChatVmFixture) {
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.STREAMING))
    f.runtimeState.value = working()
    showReceipts(f, dispatched("op-x"))
    f.runtimeState.value = AssistantState.AwaitingConfirmation("Domanda", PendingConfirmation(3L, "Imposto la sveglia", null), ProviderId.GROQ)
    f.vm.resolve(3L, confirmed = true)
    f.runtimeState.value = working()
  }
}
