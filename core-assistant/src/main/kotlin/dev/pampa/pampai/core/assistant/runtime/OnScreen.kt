package dev.pampa.pampai.core.assistant.runtime

import java.util.Collections
import java.util.IdentityHashMap

/**
 * Chi è a schermo adesso, uno per uno. Di `MainActivity` per un attimo possono essercene due: chiusa con Indietro e riaperta
 * subito, o riaperta da fuori con `CLEAR_TASK`. L'`onStop` della vecchia arriva dopo l'`onStart` della nuova, quindi un solo
 * vero/falso direbbe che PampAI è dietro mentre è davanti. Qui chi se ne va toglie solo sé stesso.
 */
class OnScreen {
  private val shown = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())

  val any: Boolean @Synchronized get() = shown.isNotEmpty()

  /** Ripetere lo stesso stato non cambia niente. Torna se resta a schermo qualcuno. */
  @Synchronized fun set(owner: Any, visible: Boolean): Boolean {
    if (visible) shown += owner else shown -= owner
    return shown.isNotEmpty()
  }
}
