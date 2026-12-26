package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.chat.AriaFailure
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import io.mockk.every
import io.mockk.spyk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 6.3, § 9.4.5) · Il riprovo da solo di PampAI: solo per le attese che l'engine lascia (61–90 s, o fino a
 * 90 s dopo le sue due attese), una volta per domanda, con la chat davanti, senza azioni; a zero la stessa strada di
 * «Riprova». Il secondo del conto e' un canale: la prova lo fa avanzare a mano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AutoRetryTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val seconds = Channel<Unit>(Channel.UNLIMITED)

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() = Dispatchers.resetMain()

  private fun limit(seconds: Int, body: String = MINUTE): AssistantState.Failed {
    val error = AiErrorMapper.map(429, mapOf("retry-after" to listOf(seconds.toString())), body) as AiError.RateLimited
    return AssistantState.Failed("Domanda di prova", FailureKind.RATE_LIMITED, error, seconds, null, provider = ProviderId.GROQ)
  }

  private fun working() = AssistantState.Working("Domanda di prova", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)

  // In R39.4 soltanto l'orchestratore puo' costruire lo stato con il nome dello strumento.
  private fun usingTool(visibleName: String): AssistantState.Working {
    val state = spyk(AssistantState.Working("Domanda di prova", 1, 6, "tool", 0, ProviderId.GROQ))
    every { state.toolName } returns visibleName
    return state
  }

  /** Una chat con la domanda 10 e la risposta 11 fallita; la VM e' davanti. */
  private fun fixture(receipts: Boolean = false): ChatVmFixture {
    val f = ChatVmFixture(context)
    val failed = ChatVmFixture.answer(11, parentId = 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED)
    f.messages.value = listOf(
      ChatVmFixture.question(10),
      if (receipts) failed.copy(receipts = listOf(ToolReceipt("op-1", "sveglia_imposta", "Sveglia alle 7", ToolResultDetails(ToolOutcome.COMPLETED), 1L))) else failed,
    )
    f.vm.autoRetryPause = { seconds.receive() }
    f.vm.onChatVisible()
    return f
  }

  private fun fail(f: ChatVmFixture, failed: AssistantState.Failed, waits: Int = 0) {
    f.runtimeState.value = working()
    repeat(waits) {
      for (left in 20 downTo 1) f.runtimeState.value = AssistantState.WaitingRateLimit("Domanda di prova", ProviderId.GROQ, left)
      f.runtimeState.value = working()
    }
    f.runtimeState.value = failed
  }

  private fun tick(n: Int) = repeat(n) { seconds.trySend(Unit) }

  @Test
  fun retriesOnceAfterTheCountdown() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    assertEquals(AutoRetryCountdown(11, 75, 10), f.vm.autoRetry.value)
    tick(1)
    assertEquals(AutoRetryCountdown(11, 74, 10), f.vm.autoRetry.value)
    tick(74)
    withTimeout(2_000) { while (f.submitted.isEmpty()) kotlinx.coroutines.delay(5) }
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
    assertEquals(Anchor.Regenerate(11), f.submitted.single().anchor)
    // Fallisce di nuovo: una volta sola per domanda.
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
  }

  @Test
  fun cancelStopsTheCountdown() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    tick(3)
    assertEquals(72, f.vm.autoRetry.value?.secondsLeft)
    f.vm.cancelAutoRetry()
    assertNull(f.vm.autoRetry.value)
    tick(80)
    kotlinx.coroutines.delay(50)
    assertTrue(f.submitted.isEmpty())
  }

  @Test
  fun tapOnRetryOrNewQuestionStopsIt() = runBlocking {
    val f = fixture()
    fail(f, limit(80))
    f.vm.regenerate(f.messages.value.last()).join()
    assertNull(f.vm.autoRetry.value)
    assertEquals(1, f.submitted.size)
    tick(90)
    kotlinx.coroutines.delay(50)
    assertEquals("il tocco su «Riprova» e' la sola domanda partita", 1, f.submitted.size)
  }

  @Test
  fun noRetryAtThirtySeconds() {
    val f = fixture()
    fail(f, limit(30))
    assertNull("sotto i 60 s ha gia' aspettato l'engine", f.vm.autoRetry.value)
  }

  @Test
  fun noRetryBeyondNinetySeconds() {
    val f = fixture()
    fail(f, limit(120))
    assertNull(f.vm.autoRetry.value)
  }

  @Test
  fun noRetryForTheDayLimit() {
    val f = fixture()
    fail(f, limit(75, DAY))
    assertNull(f.vm.autoRetry.value)
  }

  @Test
  fun noRetryAfterAnAction() {
    val f = fixture(receipts = true)
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
  }

  /** 2.0.1 · G6: `imposta` non e' un'«azione», ma rifare «annulla l'ultimo cambio» ne annullerebbe un altro. */
  @Test
  fun noRetryAfterASettingChange() {
    for (tool in listOf("imposta", "aggiorna_personalita")) {
      val f = fixture()
      f.runtimeState.value = usingTool(tool)
      f.runtimeState.value = limit(75)
      assertNull(tool, f.vm.autoRetry.value)
    }
  }

  @Test
  fun theReadAloneStillAllowsRetry() {
    val f = fixture()
    f.runtimeState.value = usingTool("impostazioni_pampai")
    f.runtimeState.value = limit(75)
    assertEquals(AutoRetryCountdown(11, 75, 10), f.vm.autoRetry.value)
    f.vm.cancelAutoRetry()
  }

  @Test
  fun noRetryWhenOnlyTheReadWasVisibleButTheChangeHasACard() {
    val f = fixture()
    val card = PersistedMemoryNotice("cambio", PersistedMemoryNotice.KIND_SETTING_CHANGED, text = "Suggerimenti spenti", atMillis = 1L)
    f.messages.value = f.messages.value.map { if (it.id == 11L) it.copy(memoryNotices = listOf(card)) else it }
    f.runtimeState.value = usingTool("impostazioni_pampai")
    f.runtimeState.value = limit(75)
    assertNull(f.vm.autoRetry.value)
    tick(75)
    assertTrue(f.submitted.isEmpty())
  }

  @Test
  fun noRetryWhenTheSecondToolChangedSomethingWithoutACard() {
    val f = fixture()
    f.runtimeState.value = usingTool("impostazioni_pampai")
    f.track.value = f.track.value.copy(blocksAutoRetry = true)
    f.runtimeState.value = limit(75)
    assertNull(f.vm.autoRetry.value)
    tick(75)
    assertTrue(f.submitted.isEmpty())
  }

  @Test
  fun noRetryWithTheChatInBackground() {
    val f = fixture()
    f.vm.onChatHidden()
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
    val g = fixture()
    g.foreground = false
    fail(g, limit(75))
    assertNull(g.vm.autoRetry.value)
  }

  @Test
  fun retriesThirtyAfterTwoEngineWaits() {
    val f = fixture()
    fail(f, limit(30), waits = 2)
    assertEquals(AutoRetryCountdown(11, 30, 10), f.vm.autoRetry.value)
    val g = fixture()
    fail(g, limit(30), waits = 1)
    assertNull(g.vm.autoRetry.value)
  }

  @Test
  fun firstStateSeenNeverRetries() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    f.runtimeState.value = limit(75)
    f.vm.onChatVisible()
    assertNull("una risposta fallita prima di aprire la chat non riparte", f.vm.autoRetry.value)
  }

  @Test
  fun policyTable() {
    fun short(sec: Int?) = AriaFailure(FailureKind.RATE_LIMITED, AriaFailureCase.LIMIT_SHORT, ProviderId.GROQ, sec)
    assertEquals(61, AutoRetryPolicy.delaySec(short(61), 0, acted = false, visible = true, retried = false))
    assertEquals(90, AutoRetryPolicy.delaySec(short(90), 0, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(60), 0, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(91), 2, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(null), 2, acted = false, visible = true, retried = false))
    assertEquals(5, AutoRetryPolicy.delaySec(short(5), 2, acted = false, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = true, visible = true, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = false, visible = false, retried = false))
    assertNull(AutoRetryPolicy.delaySec(short(75), 0, acted = false, visible = true, retried = true))
    val unknown = short(75).copy(case = AriaFailureCase.LIMIT_UNKNOWN)
    assertEquals(75, AutoRetryPolicy.delaySec(unknown, 0, acted = false, visible = true, retried = false))
    listOf(AriaFailureCase.LIMIT_DAY, AriaFailureCase.KEY_REFUSED, AriaFailureCase.OFFLINE, AriaFailureCase.OTHER).forEach { case ->
      assertNull("$case", AutoRetryPolicy.delaySec(short(75).copy(case = case), 2, acted = false, visible = true, retried = false))
    }
  }

  /**
   * Giro 1 (Opus 9, Sonnet B) · Il riprovo da solo manda **la stessa domanda** di un tocco su «Riprova» (stessa ancora, stessa
   * politica del modello, stessa ricerca da riprendere): una prova sull'oggetto, non sul sorgente. Che quella strada abbia
   * la validazione stretta degli strumenti lo prova `StrictToolExecutionTest` sul motore vero, anche con «Rigenera».
   */
  @Test
  fun autoRetrySendsTheRetryRequest() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    tick(75)
    withTimeout(2_000) { while (f.submitted.isEmpty()) kotlinx.coroutines.delay(5) }
    val g = fixture()
    fail(g, limit(75))
    g.vm.regenerate(g.messages.value.last()).join()
    assertEquals("il riprovo da solo e' la domanda di «Riprova»", g.submitted.single(), f.submitted.single())
    assertEquals(Anchor.Regenerate(11), f.submitted.single().anchor)
  }

  /**
   * F12.pampai.6b2, giro 1 di correzioni (nota 6 della logica) · «Più breve» finisce in un limite al minuto: il riprovo da solo
   * rifa' **la stessa variante** sulla stessa risposta d'origine (prima rifaceva «Di nuovo» sulla fallita). «Riprova» toccato
   * a mano resta senza variante (§ 1.2), e un «Di nuovo» dopo fa dimenticare la variante.
   */
  @Test
  fun variantRetryKeepsTheVariant() = runBlocking {
    val f = ChatVmFixture(context)
    val origin = ChatVmFixture.answer(11, parentId = 10, text = "Per quattro persone ti servono 400 g di spaghetti e 6 uova.")
    f.messages.value = listOf(ChatVmFixture.question(10), origin)
    f.vm.autoRetryPause = { seconds.receive() }
    f.vm.onChatVisible()
    f.vm.regenerate(origin, rewrite = dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.SHORTER).join()
    // La variante e' fallita: la fallita e' l'ultima risposta del ramo.
    f.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(12, parentId = 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    fail(f, limit(75))
    tick(75)
    withTimeout(2_000) { while (f.submitted.size < 2) kotlinx.coroutines.delay(5) }
    val retry = f.submitted[1]
    assertEquals("sulla risposta d'origine", Anchor.Regenerate(11), retry.anchor)
    assertEquals(dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.SHORTER, retry.rewrite)
    assertEquals("la stessa politica del modello", f.submitted[0].modelPolicy, retry.modelPolicy)

    // «Di nuovo» dopo: la variante e' dimenticata, e il suo riprovo da solo e' «Riprova» di sempre.
    val g = ChatVmFixture(context)
    g.messages.value = listOf(ChatVmFixture.question(10), origin)
    g.vm.autoRetryPause = { seconds.receive() }
    g.vm.onChatVisible()
    g.vm.regenerate(origin, rewrite = dev.pampa.pampai.core.assistant.runtime.AnswerRewrite.SHORTER).join()
    g.vm.regenerate(origin).join()
    g.messages.value = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(13, parentId = 10, status = MessageStatus.FAILED, failureKind = FailureKind.RATE_LIMITED))
    fail(g, limit(75))
    tick(75)
    withTimeout(2_000) { while (g.submitted.size < 3) kotlinx.coroutines.delay(5) }
    assertEquals(Anchor.Regenerate(13), g.submitted[2].anchor)
    assertNull(g.submitted[2].rewrite)
  }

  /** Giro 1 (Opus 1, Sonnet 1) · Ruotare il tablet a meta' conto: il conto resta, riparte da dov'era, e a zero riprova. */
  @Test
  fun rotationKeepsTheCountdown() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    tick(5)
    assertEquals(70, f.vm.autoRetry.value?.secondsLeft)
    f.vm.onChatHidden(changingConfigurations = true)
    assertEquals("la rotazione non toglie il conto", AutoRetryCountdown(11, 70, 10), f.vm.autoRetry.value)
    f.vm.onChatVisible()
    tick(1)
    assertEquals(69, f.vm.autoRetry.value?.secondsLeft)
    tick(69)
    withTimeout(2_000) { while (f.submitted.isEmpty()) kotlinx.coroutines.delay(5) }
    assertEquals(Anchor.Regenerate(11), f.submitted.single().anchor)
  }

  /** Giro 1 (Sonnet 1) · Uscire davvero ferma il conto, ma non consuma l'unico riprovo: la prossima volta riparte. */
  @Test
  fun leavingDoesNotSpendTheRetry() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    f.vm.onChatHidden()
    assertNull(f.vm.autoRetry.value)
    f.vm.onChatVisible()
    f.vm.regenerate(f.messages.value.last()).join()
    fail(f, limit(75))
    assertEquals("il riprovo non era partito: c'e' ancora", AutoRetryCountdown(11, 75, 10), f.vm.autoRetry.value)
  }

  /**
   * Giro 2 (Opus 5) · La domanda del conto se ne va col conto: dopo un tocco su «Riprova» un «Annulla» rimasto indietro non
   * segna la domanda come gia' riprovata, e il riprovo da solo resta disponibile.
   */
  @Test
  fun retryTapLeavesNoStaleQuestion() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    f.vm.regenerate(f.messages.value.last()).join()
    assertNull(f.vm.autoRetry.value)
    f.vm.cancelAutoRetry()
    fail(f, limit(75))
    assertEquals(AutoRetryCountdown(11, 75, 10), f.vm.autoRetry.value)
  }

  /** «Annulla» e' una scelta della persona: per quella domanda il riprovo da solo non torna. */
  @Test
  fun cancelSpendsTheRetry() = runBlocking {
    val f = fixture()
    fail(f, limit(75))
    f.vm.cancelAutoRetry()
    f.vm.regenerate(f.messages.value.last()).join()
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
  }

  /** Giro 1 (Opus 6) · Se l'ultima risposta di Aria non e' quella fallita, niente conto sotto una risposta di prima. */
  @Test
  fun onlyTheAnswerJustFailedCountsDown() {
    val f = fixture()
    f.messages.value = f.messages.value + ChatVmFixture.question(12).copy(parentId = 11) + ChatVmFixture.answer(13, 12, "Fatto")
    fail(f, limit(75))
    assertNull(f.vm.autoRetry.value)
  }

  private companion object {
    const val MINUTE = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per minute (RPM): Limit 30, Used 30, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
    const val DAY = """{"error":{"message":"Rate limit reached for model `modello-di-prova` in organization `org_prova01` service tier `on_demand` on requests per day (RPD): Limit 1000, Used 1000, Requested 1.","type":"requests","code":"rate_limit_exceeded"}}"""
  }
}
