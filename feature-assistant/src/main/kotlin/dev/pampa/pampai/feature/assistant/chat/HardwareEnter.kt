package dev.pampa.pampai.feature.assistant.chat

import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent

/**
 * Invio di una tastiera vera, sopra un campo a più righe: manda. Con Maiusc va a capo, e lo fa il campo; con Alt, Ctrl o Meta non
 * manda.
 *
 * Quello che arriva dalla tastiera sullo schermo passa sempre al campo, che va a capo: alcune mandano Invio come un tasto,
 * e lì si manda solo con la freccia.
 */
internal class HardwareEnter {
  /** Un accento premuto da solo aspetta la sua lettera: la parola non è finita. */
  private var accent = false

  /** La pressione è stata presa qui: il campo non deve vedere nemmeno il rilascio. */
  private var taken = false

  fun handle(event: KeyEvent, composing: Boolean, onConfirmWord: () -> Unit, onSend: () -> Unit): Boolean {
    if (!event.fromRealKeyboard()) return false
    val enter = event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
    if (event.action == KeyEvent.ACTION_UP) return (enter && taken).also { if (enter) taken = false }
    if (event.action != KeyEvent.ACTION_DOWN) return false
    if (!enter) {
      if (!KeyEvent.isModifierKey(event.keyCode)) accent = event.unicodeChar and KeyCharacterMap.COMBINING_ACCENT != 0
      return false
    }
    if (event.isShiftPressed || event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) return false
    taken = true
    when {
      // Il tasto tenuto premuto non manda due volte.
      event.repeatCount > 0 -> Unit
      accent -> accent = false
      composing -> onConfirmWord()
      else -> onSend()
    }
    return true
  }
}

/** Una tastiera vera ha un numero suo: 0 e [KeyCharacterMap.VIRTUAL_KEYBOARD] non lo sono. */
private fun KeyEvent.fromRealKeyboard(): Boolean = flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0 && deviceId > 0

/**
 * [HardwareEnter] sul campo. [composing]: la tastiera sta ancora componendo una parola; allora Invio la conferma
 * ([onConfirmWord]) e non manda.
 */
@Composable
internal fun Modifier.hardwareEnterSends(
  onSend: () -> Unit,
  composing: () -> Boolean,
  onConfirmWord: () -> Unit,
): Modifier {
  val enter = remember { HardwareEnter() }
  // Niente `rememberUpdatedState`: due riferimenti alla stessa funzione locale («::submit») per lui sono uguali anche se il
  // testo che ricordano è cambiato, e manderebbe quello di prima.
  return onPreviewKeyEvent { enter.handle(it.nativeKeyEvent, composing(), onConfirmWord, onSend) }
}
