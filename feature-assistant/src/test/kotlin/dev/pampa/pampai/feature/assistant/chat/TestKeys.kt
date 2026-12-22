package dev.pampa.pampai.feature.assistant.chat

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View

/** Un tasto di una tastiera vera: viene dal sistema e da un dispositivo suo. */
internal fun realKey(code: Int, action: Int = KeyEvent.ACTION_DOWN, meta: Int = 0, repeat: Int = 0): KeyEvent {
  val now = SystemClock.uptimeMillis()
  return KeyEvent(now, now, action, code, repeat, meta, 7, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD)
}

/** Lo stesso tasto mandato dalla tastiera sullo schermo, come `InputMethodService.sendDownUpKeyEvents`. */
internal fun screenKey(code: Int, action: Int = KeyEvent.ACTION_DOWN): KeyEvent {
  val now = SystemClock.uptimeMillis()
  return KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
    KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE, InputDevice.SOURCE_KEYBOARD)
}

internal fun View.press(key: (Int) -> KeyEvent) {
  dispatchKeyEvent(key(KeyEvent.ACTION_DOWN))
  dispatchKeyEvent(key(KeyEvent.ACTION_UP))
}
