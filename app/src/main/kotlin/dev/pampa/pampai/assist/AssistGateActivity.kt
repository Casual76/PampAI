package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.MainActivity
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4a1 · L'Activity di passaggio dell'assistenza, per le due azioni dell'engine:
 * - `ASSIST_CONSENT` ([AiAssistConsent]): il foglio del sì per un'app della tabella. Chi chiede lo dice **il sistema**
 *   (`callingPackage`, con la stessa firma o la firma di sviluppo della tabella), mai l'intent: un chiamante assente o
 *   fuori tabella riceve `RESULT_CANCELED` senza vedere niente; un consenso gia' deciso torna subito; altrimenti si
 *   chiede con i tasti dell'engine e si risponde `RESULT_OK` con la scelta.
 * - `OPEN_ASSIST_CHAT` ([AiAssistChatLink]): apre PampAI. Sulla chat chiesta solo se e' davvero dell'app che chiede
 *   (F12.pampai.4b: la chat dei file pronta si apre dentro «Dalle app»; altrimenti la home, [MainActivity.EXTRA_HOME],
 *   qualunque pagina ci fosse davanti), e senza mai dire se una chat d'altri esiste. La query del registro gira su IO,
 *   ma questa Activity aspetta la risposta sul filo principale (prima dell'avvio dei dati al piu' 1,5 s, poi la home).
 *   L1: la chat verificata va a `MainActivity` con un biglietto una tantum ([AssistGateHandoff]): `MainActivity` e'
 *   esportata, e senza il biglietto non apre nessuna chat.
 * - C10: il chiamante si verifica **prima** di leggere qualunque extra, e un extra illeggibile non fa cadere il processo.
 *
 * Trasparente, fuori dai recenti, senza storia e **non** `singleTask`: con `singleTask` il sistema non direbbe chi chiama.
 */
class AssistGateActivity : Activity() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var dialog: AlertDialog? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = applicationContext as? AssistHostSource ?: return close(RESULT_CANCELED)
    when {
      AiAssistConsent.isRequest(intent) -> requestConsent(source)
      AiAssistChatLink.isRequest(intent) -> openChat(source.assistHost())
      else -> close(RESULT_CANCELED)
    }
  }

  override fun onDestroy() {
    scope.cancel()
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun requestConsent(source: AssistHostSource) {
    // C10: chi chiama prima di tutto, dal sistema; gli extra solo dopo, e solo se si leggono (un `Parcelable` sconosciuto
    // al processo di PampAI li rende illeggibili: la richiesta e' rifiutata, il processo resta in piedi).
    val policy = source.consentPolicy()
    val caller = AiAssistConsent.callerOf(this, policy) ?: return close(RESULT_CANCELED)
    if (policy.entryFor(caller) == null) return close(RESULT_CANCELED)
    val read = runCatching { AiAssistConsent.needsOf(intent) }
    forgetExtras()
    val requested = read.getOrElse { return close(RESULT_CANCELED) }
    val transcribe = AiAssistError.NeedsTranscribe in requested
    val correct = AiAssistError.NeedsCorrect in requested && policy.allows(caller, AiAssistError.NeedsCorrect)
    // L'avvio e la costruzione del grafo possono proseguire su IO dopo il limite del foglio.
    val loading = scope.async {
      runCatching { if (transcribe || correct) source.consentHost() else source.basicConsentHost() }.getOrNull()
    }
    scope.launch {
      if (!loading.isCompleted) {
        dialog = AlertDialog.Builder(this@AssistGateActivity)
          .setMessage("PampAI si sta avviando…")
          .setOnCancelListener { close(RESULT_CANCELED) }
          .show()
      }
      val host = withTimeoutOrNull(4_000L) { loading.await() }
      loading.cancel()
      dialog?.dismiss()
      if (isFinishing || isDestroyed) return@launch
      if (host == null || transcribe && host.parts.none { it is AiAssistTranscriptionHost } ||
        correct && host.parts.none { it is AiAssistCorrectHost }) {
        unavailable()
      } else {
        consent(host, caller, requested)
      }
    }
  }

  private fun unavailable() {
    // Nessun sì o no inventato. Il client distingue «non chiesto» da Indietro.
    val none = AiAssistConsentState.NotAsked
    dialog = AlertDialog.Builder(this)
      .setMessage("PampAI non è ancora pronta. Nessun permesso è stato cambiato. Riprova tra poco.")
      .setPositiveButton("Chiudi") { _, _ ->
        setResult(RESULT_OK, AiAssistConsent.resultIntent(AiAssistConsent.Step.Decided(none, none)))
        finish()
      }
      .setOnCancelListener { close(RESULT_CANCELED) }
      .show()
  }

  private fun consent(host: AiAssistHost, caller: String, requested: Set<String>) {
    val needs = requested.filterTo(mutableSetOf()) {
      when (it) {
        AiAssistError.NeedsPage -> true
        AiAssistError.NeedsFile -> host.files != null
        AiAssistError.NeedsCorrect -> host.parts.any { part -> part is AiAssistCorrectHost }
        AiAssistError.NeedsTranscribe -> host.parts.any { part -> part is AiAssistTranscriptionHost }
        else -> false
      }
    }
    val flow = AiAssistConsent(host)
    when (val step = runCatching { flow.begin(caller, needs) }.getOrElse { return close(RESULT_CANCELED) }) {
      AiAssistConsent.Step.Refused -> close(RESULT_CANCELED)
      is AiAssistConsent.Step.Decided -> {
        setResult(RESULT_OK, AiAssistConsent.resultIntent(step))
        finish()
      }
      is AiAssistConsent.Step.Ask -> ask(flow, step)
    }
  }

  /** Il foglio del sì: la domanda e i tasti dell'engine (due o tre), nella lingua del telefono. */
  private fun ask(flow: AiAssistConsent, step: AiAssistConsent.Step.Ask) {
    val choices = step.choices
    val builder = AlertDialog.Builder(this)
      .setTitle(step.appName)
      .setMessage(step.question)
      .setCancelable(true)
      .setOnCancelListener { close(RESULT_CANCELED) }
    choices.firstOrNull()?.let { c -> builder.setPositiveButton(c.label) { _, _ -> decide(flow, step, c) } }
    if (choices.size == 3) choices[1].let { c -> builder.setNeutralButton(c.label) { _, _ -> decide(flow, step, c) } }
    if (choices.size >= 2) choices.last().let { c -> builder.setNegativeButton(c.label) { _, _ -> decide(flow, step, c) } }
    dialog = builder.show().also { shown ->
      for (id in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
        shown.getButton(id)?.filterTouchesWhenObscured = true
      }
    }
  }

  private fun decide(flow: AiAssistConsent, step: AiAssistConsent.Step.Ask, choice: AiAssistConsent.Choice) {
    scope.launch {
      val decided = try {
        withContext(Dispatchers.IO) { flow.answer(step, choice) }
      } catch (_: Exception) {
        return@launch close(RESULT_CANCELED)
      }
      setResult(RESULT_OK, AiAssistConsent.resultIntent(decided))
      finish()
    }
  }

  private fun openChat(host: AiAssistHost) {
    // C10: prima chi chiama; la chat (un extra) si legge solo per un chiamante valido, e un extra illeggibile vale «nessuna».
    val caller = AiAssistConsent.callerOf(this, host.policy)
    val target = if (caller == null) {
      AiAssistChatLink.Target.Home
    } else {
      val chatId = runCatching { intent?.getStringExtra(AiAssistChatLink.EXTRA_CHAT) }.getOrNull()
      AiAssistChatLink(host).resolve(caller, chatId)
    }
    forgetExtras()
    val next = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    when (target) {
      is AiAssistChatLink.Target.Chat -> next.putExtra(EXTRA_ASSIST_CHAT, target.chatId).putExtra(EXTRA_ASSIST_APP, target.packageName)
        .putExtra(EXTRA_ASSIST_TICKET, AssistGateHandoff.issue(target.chatId, target.packageName))
      // La home davvero: anche se in PampAI c'e' davanti Profilo, Impostazioni, Memoria o Consumi.
      AiAssistChatLink.Target.Home -> next.putExtra(MainActivity.EXTRA_HOME, true)
    }
    startActivity(next)
    finish()
  }

  /**
   * C10: gli extra dell'app sono stati letti (o non si leggevano): l'Activity resta con un intent senza, perche' il
   * framework li rilegge da se' (per esempio `startActivity` controlla l'intent dell'Activity per l'autofill) e un extra
   * illeggibile farebbe cadere il processo li'.
   */
  private fun forgetExtras() {
    setIntent(Intent(intent?.action))
  }

  private fun close(code: Int) {
    forgetExtras()
    setResult(code)
    finish()
  }

  companion object {
    /** La chat «Dalle app» da aprire in PampAI (solo una chat dell'app che chiede; .4a2 la legge). */
    const val EXTRA_ASSIST_CHAT = "dev.pampa.pampai.extra.ASSIST_CHAT"

    /** Il pacchetto dell'app di quella chat. */
    const val EXTRA_ASSIST_APP = "dev.pampa.pampai.extra.ASSIST_APP"

    /** L1: il biglietto una tantum di [AssistGateHandoff]: senza, `MainActivity` non apre la chat. */
    const val EXTRA_ASSIST_TICKET = "dev.pampa.pampai.extra.ASSIST_TICKET"
  }
}
