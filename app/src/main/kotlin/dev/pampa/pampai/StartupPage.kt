package dev.pampa.pampai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

  /**
   * L'avvio non e' riuscito: porta con se' l'istanza esatta di [DataStartupState.Failed] (con la
   * sua identita' di tentativo [attempt], quarto giro B2) cosi' due fallimenti con lo stesso
   * messaggio sono distinti e il dialogo di conferma si lega al fallimento che lo ha aperto.
   */
  data class Failed(val state: DataStartupState.Failed) : StartupScreen {
    val notice: String get() = state.notice
    val freshStart: Boolean get() = state.freshStart
    val attempt: Long get() = state.attempt
  }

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
  state is DataStartupState.Failed -> StartupScreen.Failed(state)
  waitedLong -> StartupScreen.Waiting
  else -> StartupScreen.Blank
}

/**
 * Il fallimento per cui il dialogo di conferma resta aperto (quarto giro, B2): solo lo **stesso**
 * fallimento che ha aperto il dialogo (`===`), mai uno vecchio o cambiato, e mai mentre il cambio
 * e' gia' in corso.
 */
internal fun dialogTarget(
  askingFor: DataStartupState.Failed?,
  current: DataStartupState.Failed?,
  busy: Boolean,
): DataStartupState.Failed? = askingFor?.takeIf { !busy && current != null && it === current }

/**
 * La pagina al posto dell'app finche' i dati non si possono usare. «Ricomincia con un archivio nuovo»
 * chiede sempre conferma: e' la sola strada per cui PampAI apre un archivio vuoto, e lo fa solo con un
 * si' della persona. [archiveName] e' il file dell'archivio di adesso, che resta intero. Con [busy] (il
 * cambio d'archivio in corso) i pulsanti sono spenti.
 */
@Composable
internal fun StartupPage(
  screen: StartupScreen,
  onRetry: () -> Unit,
  archiveName: String? = null,
  freshStartError: String? = null,
  onFreshStart: (DataStartupState.Failed) -> Unit = {},
  busy: Boolean = false,
) {
  val currentFailed = (screen as? StartupScreen.Failed)?.state
  var askingFor by remember { mutableStateOf<DataStartupState.Failed?>(null) }
  LaunchedEffect(currentFailed) {
    if (askingFor !== currentFailed) askingFor = null
  }
  val activeDialog = dialogTarget(askingFor, currentFailed, busy)
  Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
      modifier = Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(32.dp),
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
          Button(onClick = onRetry, enabled = !busy) { Text("Riprova") }
          if (screen.freshStart) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { askingFor = screen.state }, enabled = !busy) { Text("Ricomincia con un archivio nuovo") }
          }
          freshStartError?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
          }
        }
      }
    }
  }
  activeDialog?.let { confirmed ->
    AlertDialog(
      onDismissRequest = { askingFor = null },
      title = { Text("Ricomincio con un archivio nuovo?") },
      text = { Text(freshStartText(archiveName)) },
      confirmButton = {
        TextButton(onClick = {
          askingFor = null
          onFreshStart(confirmed)
        }) { Text("Ricomincia") }
      },
      dismissButton = { TextButton(onClick = { askingFor = null }) { Text("Annulla") } },
    )
  }
}

/** Il testo del dialogo: cosa succede all'archivio di adesso (niente) e a quello nuovo (vuoto, con un altro nome). */
internal fun freshStartText(archiveName: String?): String =
  "Apro un archivio vuoto, in un file con un altro nome. Le conversazioni di prima restano da parte, intatte, " +
    "nel file «${archiveName ?: "di adesso"}», dove sono ora: non cancello e non sposto niente."
