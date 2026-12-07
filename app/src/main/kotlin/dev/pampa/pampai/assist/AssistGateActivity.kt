package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.MainActivity

/**
 * F12.pampai.4a1 · L'Activity di passaggio dell'assistenza, per le due azioni dell'engine:
 * - `ASSIST_CONSENT` ([AiAssistConsent]): il foglio del sì per un'app della tabella. Chi chiede lo dice **il sistema**
 *   (`callingPackage`, con la stessa firma o la firma di sviluppo della tabella), mai l'intent: un chiamante assente o
 *   fuori tabella riceve `RESULT_CANCELED` senza vedere niente; un consenso gia' deciso torna subito; altrimenti si
 *   chiede con i tasti dell'engine e si risponde `RESULT_OK` con la scelta.
 * - `OPEN_ASSIST_CHAT` ([AiAssistChatLink]): apre PampAI. Sulla chat chiesta solo se e' davvero dell'app che chiede
 *   (in .4a1 non ce ne sono: si apre la home), e senza mai dire se una chat d'altri esiste.
 *
 * Trasparente, fuori dai recenti, senza storia e **non** `singleTask`: con `singleTask` il sistema non direbbe chi chiama.
 */
class AssistGateActivity : Activity() {

  private var dialog: AlertDialog? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val host = (applicationContext as? AssistHostSource)?.assistHost()
    when {
      host == null -> close(RESULT_CANCELED)
      AiAssistConsent.isRequest(intent) -> consent(host)
      AiAssistChatLink.isRequest(intent) -> openChat(host)
      else -> close(RESULT_CANCELED)
    }
  }

  override fun onDestroy() {
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun consent(host: AiAssistHost) {
    val flow = AiAssistConsent(host)
    val caller = AiAssistConsent.callerOf(this, host.policy)
    when (val step = flow.begin(caller, AiAssistConsent.wantsPage(intent), AiAssistConsent.wantsFile(intent))) {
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
    dialog = builder.show()
  }

  private fun decide(flow: AiAssistConsent, step: AiAssistConsent.Step.Ask, choice: AiAssistConsent.Choice) {
    val decided = flow.answer(step, choice)
    setResult(RESULT_OK, AiAssistConsent.resultIntent(decided))
    finish()
  }

  private fun openChat(host: AiAssistHost) {
    val target = AiAssistChatLink(host).resolve(this)
    val next = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (target is AiAssistChatLink.Target.Chat) {
      next.putExtra(EXTRA_ASSIST_CHAT, target.chatId).putExtra(EXTRA_ASSIST_APP, target.packageName)
    }
    startActivity(next)
    finish()
  }

  private fun close(code: Int) {
    setResult(code)
    finish()
  }

  companion object {
    /** La chat «Dalle app» da aprire in PampAI (solo una chat dell'app che chiede; .4a2 la legge). */
    const val EXTRA_ASSIST_CHAT = "dev.pampa.pampai.extra.ASSIST_CHAT"

    /** Il pacchetto dell'app di quella chat. */
    const val EXTRA_ASSIST_APP = "dev.pampa.pampai.extra.ASSIST_APP"
  }
}
