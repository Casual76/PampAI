package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.duringConfirmation
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.4d · Una conferma di una domanda di un'altra app ([dev.pampa.pampai.core.assistant.tools.Surface.ASSIST])
 * in attesa del sì della persona: cosa sta per fare lo strumento dell'app che chiede ([title], [detail]: per Pampa Mail
 * l'azione, l'oggetto e i destinatari, AI-51), di quale app, e il gettone una tantum ([token]) che la finestra e la
 * notifica di PampAI riportano al broker.
 *
 * SEC-35: [toString] non dice mai il titolo, il dettaglio, lo strumento, l'app o il gettone (un log o un'eccezione non
 * portano mai fuori il testo di una mail).
 */
class AssistPendingConfirmation(
  val id: Long,
  val token: String,
  val appPackage: String,
  val appLabel: String,
  val toolName: String,
  val title: String,
  val detail: String?,
) {
  override fun toString(): String = "AssistPendingConfirmation(id=$id)"
}

/**
 * F12.pampai.4d · Chi mostra una conferma di [AssistConfirmationBroker] alla persona. In PampAI e' la finestra
 * trasparente sopra l'app che chiede, col ripiego della notifica ad alta priorita' (`AndroidAssistConfirmationPresenter`
 * di `:app`); nelle prove un finto. Ogni metodo puo' arrivare da qualunque filo e non deve mai lanciare.
 */
interface AssistConfirmationPresenter {
  /** Prova a mostrare [request] (la finestra). [onShown] quando la persona la vede davvero (sopprime il ripiego). */
  fun present(request: AssistPendingConfirmation, onShown: () -> Unit)

  /** La finestra non si e' vista in tempo (Android ha bloccato l'avvio dallo sfondo): la notifica ad alta priorita'. */
  fun showFallbackNotification(request: AssistPendingConfirmation)

  /** Vero se le notifiche di ripiego sono attive sul dispositivo; falso quando il permesso e' spento (N-4). */
  fun notificationsEnabled(): Boolean = true

  /** [request] e' chiusa (sì, no, scaduta, annullata): via la finestra e la notifica. */
  fun dismiss(request: AssistPendingConfirmation)

  /** Nessuna superficie: nessuno vede la conferma, che scade da sola ([AssistConfirmationBroker.timeoutMillis]). */
  object None : AssistConfirmationPresenter {
    override fun present(request: AssistPendingConfirmation, onShown: () -> Unit) = Unit
    override fun showFallbackNotification(request: AssistPendingConfirmation) = Unit
    override fun dismiss(request: AssistPendingConfirmation) = Unit
  }
}

/**
 * F12.pampai.4d (P-02, M-15) · Il sì della persona per le **scritture confermate dell'app che chiede**, nelle domande
 * fidate delle altre app. Una strada sua, isolata dalla chat di PampAI (.4a1): non usa mai `PampaiConfirmationGate` ne'
 * le azioni fidate (`trustedActions`): ogni scrittura da un'app si conferma sempre, in modo esplicito.
 *
 * [ask], nell'ordine:
 * 1. una domanda **non fidata** ([FluidUntrusted]) non chiede mai niente: l'ospite lo sa (`Use.Confirmation`), e torna
 *    [ConfirmationOutcome.REJECTED] senza toccare ne' la superficie ne' il sink;
 * 2. l'attesa sta dentro [duringConfirmation]: l'ospite ferma il tempo massimo della domanda (e lo dice all'app con
 *    `confirm waiting`/`done`); se non concede l'attesa (domanda finita, senza strumenti, tetto delle attese finito) torna
 *    [ConfirmationOutcome.REJECTED] senza mostrare niente. L'attesa si chiude sempre (`confirmationDone`);
 * 3. un [Mutex] equo (FIFO) mette in fila le conferme dello stesso turno e di due app insieme: una sola alla volta in
 *    [active], nessuna persa o schiacciata. Una conferma annullata mentre e' in fila esce dalla fila e chiude l'attesa;
 * 4. la richiesta ha un id crescente e un gettone casuale una tantum; la superficie la mostra ([AssistConfirmationPresenter.present]);
 * 5. se la finestra non si vede entro [fallbackDelayMillis] (Android blocca l'avvio dallo sfondo), la notifica di
 *    ripiego. La finestra che si vede ([markShown]) e il tempo del ripiego si escludono (una sola transizione atomica);
 * 6. il sì, il no o il tempo ([timeoutMillis]): [ConfirmationOutcome.CONFIRMED], [ConfirmationOutcome.REJECTED],
 *    [ConfirmationOutcome.TIMEOUT];
 * 7. sempre, anche annullata (l'app chiude, l'ospite ferma la domanda): [active] torna vuoto e la superficie si chiude
 *    ([AssistConfirmationPresenter.dismiss]).
 *
 * [current], [markShown] e [resolve] valgono solo per la richiesta attiva, col suo id **e** il suo gettone (confronto a
 * tempo costante); una richiesta chiusa, gia' risolta o con un gettone sbagliato non fa niente.
 */
@Singleton
class AssistConfirmationBroker(
  private val presenter: AssistConfirmationPresenter,
  /** Quanto si aspetta il sì di una conferma (dentro il tetto di tutte le attese dell'ospite, 120 s). */
  val timeoutMillis: Long,
  /** Quanto si aspetta che la finestra si veda prima della notifica di ripiego. */
  val fallbackDelayMillis: Long,
) {

  @Inject constructor(presenter: AssistConfirmationPresenter) : this(presenter, DEFAULT_TIMEOUT_MILLIS, DEFAULT_FALLBACK_DELAY_MILLIS)

  private val mutex = Mutex()
  private val ids = AtomicLong()
  private val slot = AtomicReference<Slot?>(null)
  private val activeFlow = MutableStateFlow<AssistPendingConfirmation?>(null)

  /** La conferma che aspetta adesso il sì della persona (al piu' una), per la finestra che la mostra. */
  val active: StateFlow<AssistPendingConfirmation?> = activeFlow

  /**
   * Chiede il sì per lo strumento [toolName] dell'app [appPackage] ([appLabel]): [title] e [detail] sono cosa vede la
   * persona. Vedi la classe per l'ordine dei passi.
   */
  suspend fun ask(
    sink: AiAssistSink,
    appPackage: String,
    appLabel: String,
    toolName: String,
    title: String,
    detail: String?,
  ): ConfirmationOutcome {
    FluidUntrusted.current()?.let { untrusted ->
      untrusted.refused(FluidUntrusted.Use.Confirmation, "conferma")
      return ConfirmationOutcome.REJECTED
    }
    return sink.duringConfirmation {
      mutex.withLock { askInLine(appPackage, appLabel, toolName, title, detail) }
    } ?: ConfirmationOutcome.REJECTED
  }

  private suspend fun askInLine(
    appPackage: String,
    appLabel: String,
    toolName: String,
    title: String,
    detail: String?,
  ): ConfirmationOutcome {
    val request = AssistPendingConfirmation(ids.incrementAndGet(), newToken(), appPackage, appLabel, toolName, title, detail)
    val current = Slot(request)
    slot.set(current)
    activeFlow.value = request
    try {
      val answer = coroutineScope {
        val fallback = launch {
          delay(fallbackDelayMillis)
          // Una transizione sola: o la finestra si e' vista (SHOWN), o parte il ripiego (FALLBACK), mai tutte e due.
          triggerFallback(current, fromState = PENDING)
        }
        runCatching { presenter.present(request) { shown(current) } }
        try {
          withTimeoutOrNull(timeoutMillis) { current.answer.await() }
        } finally {
          fallback.cancel()
        }
      }
      return when (answer) {
        true -> ConfirmationOutcome.CONFIRMED
        false -> ConfirmationOutcome.REJECTED
        null -> ConfirmationOutcome.TIMEOUT
      }
    } finally {
      // Anche annullata: la richiesta si chiude (nessun sì tardivo vale piu'), e la superficie sparisce senza corse.
      synchronized(current.lock) {
        current.closed = true
        current.answer.cancel()
        slot.compareAndSet(current, null)
        activeFlow.compareAndSet(request, null)
      }
      runCatching { presenter.dismiss(request) }
    }
  }

  /** La richiesta attiva [id] col suo gettone [token], se e' ancora da decidere; null altrimenti. */
  fun current(id: Long, token: String): AssistPendingConfirmation? = matching(id, token)?.request

  /** La finestra di [id] si vede: il ripiego non parte piu' (o si chiude se era gia' partito). */
  fun markShown(id: Long, token: String): Boolean {
    val current = matching(id, token) ?: return false
    shown(current)
    return true
  }

  /**
   * F12.pampai.4d (N-3): la finestra si e' chiusa senza risposta (es. tasto Home con `noHistory`): ripropone la notifica
   * di ripiego cosi' la persona puo' ancora rispondere senza attendere 60 s a schermo vuoto (o rifiuta subito se le
   * notifiche sono spente).
   */
  fun reopenFallback(id: Long, token: String): Boolean {
    val current = matching(id, token) ?: return false
    return triggerFallback(current, fromState = SHOWN)
  }

  /** Il sì ([confirmed] vero) o il no della persona per [id]. Vale una volta sola: poi, e con un gettone sbagliato, falso. */
  fun resolve(id: Long, token: String, confirmed: Boolean): Boolean {
    val current = matching(id, token) ?: return false
    return current.answer.complete(confirmed)
  }

  private fun shown(current: Slot) {
    var clearFallback = false
    synchronized(current.lock) {
      if (current.closed || current.answer.isCompleted || slot.get() !== current) return
      if (current.state.compareAndSet(PENDING, SHOWN)) return
      if (current.state.compareAndSet(FALLBACK, SHOWN)) clearFallback = true
    }
    if (clearFallback) runCatching { presenter.dismiss(current.request) }
  }

  private fun triggerFallback(current: Slot, fromState: Int): Boolean {
    synchronized(current.lock) {
      if (current.closed || current.answer.isCompleted || slot.get() !== current) return false
      if (!current.state.compareAndSet(fromState, FALLBACK)) return false
      val enabled = runCatching { presenter.notificationsEnabled() }.getOrDefault(true)
      if (!enabled) {
        current.answer.complete(false)
        return true
      }
      runCatching { presenter.showFallbackNotification(current.request) }
      return true
    }
  }

  private fun matching(id: Long, token: String): Slot? {
    val current = slot.get() ?: return null
    if (current.request.id != id || current.answer.isCompleted) return null
    val expected = current.request.token.toByteArray(Charsets.UTF_8)
    val given = token.toByteArray(Charsets.UTF_8)
    return current.takeIf { MessageDigest.isEqual(expected, given) }
  }

  private class Slot(val request: AssistPendingConfirmation) {
    val lock = Any()
    @Volatile var closed = false
    val answer = CompletableDeferred<Boolean>()
    val state = AtomicInteger(PENDING)
    override fun toString(): String = "Slot(id=${request.id})"
  }

  companion object {
    /** Il tempo di una conferma: 60 s (il tetto di tutte le attese dell'ospite e' `AiAssistLimits.confirmMillis`, 120 s). */
    const val DEFAULT_TIMEOUT_MILLIS = 60_000L

    /** Quanto la finestra ha per farsi vedere prima della notifica di ripiego. */
    const val DEFAULT_FALLBACK_DELAY_MILLIS = 400L

    private const val PENDING = 0
    private const val SHOWN = 1
    private const val FALLBACK = 2

    /** Un gettone casuale una tantum (UUID casuale, da `SecureRandom`): non si deduce dall'id. */
    private fun newToken(): String = UUID.randomUUID().toString()
  }
}
