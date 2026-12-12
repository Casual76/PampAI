package dev.pampa.pampai.feature.assistant.chat

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow

/**
 * F12.pampai.6b1 giro 2 (Sonnet 5) · Le frasi che TalkBack dice da sola nella chat: «Risposta pronta.», la frase di un
 * errore, il conto del riprovo quando comincia (`ChatViewModel.announcements`). Prima, a fine risposta la riga di stato
 * spariva e non parlava nessuno.
 *
 * Solo con la chat almeno `RESUMED` (fuori c'e' la notifica) e solo con TalkBack acceso (l'esplorazione al tocco): chi non
 * lo usa non riceve niente. Come l'engine (`FluidAskAria`, `FluidAssistantDock`), con `announceForAccessibility`.
 */
@Composable
internal fun ChatAnnouncer(
  announcements: Flow<String>,
  talkBackOn: (View) -> Boolean = ::touchExplorationOn,
  speak: (View, String) -> Unit = { view, text -> @Suppress("DEPRECATION") view.announceForAccessibility(text) },
) {
  val view = LocalView.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val currentOn by rememberUpdatedState(talkBackOn)
  val currentSpeak by rememberUpdatedState(speak)
  LaunchedEffect(announcements, lifecycle, view) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      announcements.collect { text -> if (currentOn(view)) currentSpeak(view, text) }
    }
  }
}

private fun touchExplorationOn(view: View): Boolean {
  val manager = view.context.getSystemService(AccessibilityManager::class.java) ?: return false
  return manager.isEnabled && manager.isTouchExplorationEnabled
}
