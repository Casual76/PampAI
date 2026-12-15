package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Bundle
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * F12.pampai.5a · Il foglio di PampAI per una scelta della trascrizione lunga (P-36 § 4–7), aperto da
 * `pampai://transcribe/confirm/<jobId>`: dalla notifica di PampAI o dal `confirmUri` che Notes apre quando la scelta e'
 * di PampAI. Trasparente, fuori dai recenti, senza storia, nello stile di [AssistConfirmActivity].
 *
 * - Dall'indirizzo prende solo il `jobId`; il foglio (testi, scelte, `decisionId`) lo costruisce [TranscribeChoices] dal
 *   lavoro in Room, fuori dal filo principale. Un lavoro che non e' in pausa con una scelta: si chiude senza mostrare
 *   niente.
 * - Ogni tasto e' una risposta; Indietro o un tocco fuori chiudono senza rispondere (la pausa resta, la notifica pure).
 * - La risposta finisce anche se il foglio se ne va; poi toglie la notifica della pausa.
 */
class TranscribeChoiceActivity : Activity() {

  private var dialog: AlertDialog? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val uri = intent?.data
    val jobId = uri?.let { TranscribeChoices.jobIdOf(it.scheme, it.host, it.pathSegments.orEmpty()) }
    val choices = (applicationContext as? AssistHostSource)?.transcribeChoices()
    if (jobId == null || choices == null) {
      finish()
      return
    }
    scope.launch {
      val sheet = runCatching { choices.sheet(jobId) }.getOrNull()
      if (sheet == null || isFinishing || isDestroyed) {
        finish()
        return@launch
      }
      show(choices, sheet)
    }
  }

  override fun onDestroy() {
    scope.cancel()
    dialog?.setOnCancelListener(null)
    dialog?.dismiss()
    dialog = null
    super.onDestroy()
  }

  private fun show(choices: TranscribeChoices, sheet: TranscribeChoices.Sheet) {
    val builder = AlertDialog.Builder(this)
      .setTitle(sheet.title)
      .setMessage(sheet.message)
      .setCancelable(true)
      .setOnCancelListener { finish() }
    val buttons = listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)
    val order = if (sheet.options.size == 3) listOf(0, 2, 1) else listOf(0, 1)
    sheet.options.forEachIndexed { i, option ->
      val listener = DialogInterface.OnClickListener { _, _ -> answer(choices, sheet, option.id) }
      when (buttons[order[i]]) {
        DialogInterface.BUTTON_POSITIVE -> builder.setPositiveButton(option.label, listener)
        DialogInterface.BUTTON_NEGATIVE -> builder.setNegativeButton(option.label, listener)
        else -> builder.setNeutralButton(option.label, listener)
      }
    }
    val shown = builder.create()
    shown.setCanceledOnTouchOutside(false)
    shown.show()
    // Difesa dal tapjacking sui tasti che decidono una spesa.
    buttons.forEach { shown.getButton(it)?.filterTouchesWhenObscured = true }
    dialog = shown
  }

  private fun answer(choices: TranscribeChoices, sheet: TranscribeChoices.Sheet, option: String) {
    val app = applicationContext
    answers.launch {
      if (runCatching { choices.answer(sheet, option) }.getOrDefault(false)) {
        TranscribeNotifications.cancelChoice(app, sheet.packageName, sheet.jobId)
      }
    }
    dialog?.setOnCancelListener(null)
    dialog = null
    finish()
  }

  companion object {
    /** Le risposte non muoiono col foglio: l'ospite le scrive in Room, fuori dal filo principale. */
    private val answers = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }
}
