package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Lo schermo resta acceso mentre Aria ascolta ([listening]) o legge ad alta voce ([speaking]), e solo allora: è il segno
 * della finestra, che vale finché la finestra si vede. Si toglie quando la voce finisce o si ferma, uscendo dalla pagina e
 * con l'app dietro.
 *
 * Una voce che per [ChatViewModel.READ_STALL_MS] non dà segni ([signs], una frase che comincia o finisce) è rimasta appesa:
 * non tiene più acceso niente finché non riparte.
 */
@Composable
internal fun ScreenAwake(listening: Boolean, speaking: Boolean, signs: () -> Flow<Long>) {
  var stalled by remember { mutableStateOf(false) }
  val currentSigns by rememberUpdatedState(signs)
  LaunchedEffect(speaking) {
    stalled = false
    if (speaking) currentSigns().collectLatest {
      stalled = false
      delay(ChatViewModel.READ_STALL_MS)
      stalled = true
    }
  }
  val awake = listening || speaking && !stalled
  val view = LocalView.current
  LifecycleStartEffect(view, awake) {
    if (awake) view.keepScreenOn = true
    onStopOrDispose { if (awake) view.keepScreenOn = false }
  }
}
