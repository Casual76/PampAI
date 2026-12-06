package dev.pampa.pampai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.usable

/** Cosa mostra l'app mentre l'avvio dei dati gira, o se non riesce. */
internal sealed interface StartupScreen {
  /** Il primo secondo: niente, perche' su un avvio veloce un messaggio lampeggerebbe e basta. */
  data object Blank : StartupScreen

  /** Dopo un secondo: «Sto preparando le conversazioni…». */
  data object Waiting : StartupScreen

  /** L'avvio non e' riuscito: il perche' e «Riprova». Le pagine, e quindi i DAO, non si toccano. */
  data class Failed(val notice: String) : StartupScreen

  /** I dati si possono usare: le pagine vere. */
  data object Ready : StartupScreen
}

/** Dopo quanto il messaggio d'attesa prende il posto della pagina vuota. */
internal const val STARTUP_WAIT_NOTICE_MILLIS = 1_000L

/**
 * La schermata per lo stato dell'avvio dei dati. [waitedLong] e' vero passato
 * [STARTUP_WAIT_NOTICE_MILLIS] dall'apertura (o dopo un «Riprova»).
 */
internal fun startupScreen(state: DataStartupState, waitedLong: Boolean): StartupScreen = when {
  state.usable -> StartupScreen.Ready
  state is DataStartupState.Failed -> StartupScreen.Failed(state.notice)
  waitedLong -> StartupScreen.Waiting
  else -> StartupScreen.Blank
}

/** La pagina al posto dell'app finche' i dati non si possono usare. */
@Composable
internal fun StartupPage(screen: StartupScreen, onRetry: () -> Unit) {
  Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
      modifier = Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      when (screen) {
        StartupScreen.Blank, StartupScreen.Ready -> Unit
        StartupScreen.Waiting -> {
          CircularProgressIndicator()
          Spacer(Modifier.height(20.dp))
          Text("Sto preparando le conversazioni…", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        is StartupScreen.Failed -> {
          Text("Non riesco ad aprire le conversazioni", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
          Spacer(Modifier.height(12.dp))
          Text(screen.notice, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
          Spacer(Modifier.height(24.dp))
          Button(onClick = onRetry) { Text("Riprova") }
        }
      }
    }
  }
}
