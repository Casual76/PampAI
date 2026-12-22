package dev.pampa.pampai.assist

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Una finestra di PampAI sopra l'app che chiede: il nome dell'app ([titolo]), cosa vuole ([messaggio]) e i tasti.
 *
 * Vale **una risposta sola**: il primo tocco, su un tasto o per chiudere, spegne tutto il resto. Indietro e il tocco fuori
 * sono sempre un «no» ([chiudi]).
 */
internal class Finestra(
  val titolo: String,
  val messaggio: String,
  val tasti: List<Tasto> = emptyList(),
  /** Un pezzo in piu' sotto il messaggio (l'avviso delle notifiche nel consenso per le foto). */
  val avviso: (@Composable () -> Unit)? = null,
  private val chiudi: () -> Unit,
) {
  /** [irreversibile]: cio' che fa non si puo' annullare, e il tasto ha il colore delle azioni che cancellano. */
  class Tasto(val testo: String, val irreversibile: Boolean = false, val azione: () -> Unit)

  var risposta by mutableStateOf(false)
    private set

  fun premi(tasto: Tasto) = rispondi(tasto.azione)

  fun chiudi() = rispondi(chiudi)

  private fun rispondi(azione: () -> Unit) {
    if (risposta) return
    risposta = true
    azione()
  }
}

/**
 * La base delle Activity trasparenti che mostrano una [Finestra] alla volta ([mostra], [togli]), nel tema di PampAI: chiaro o
 * scuro come l'app, anche se il telefono e' nell'altro. I tocchi coperti da un'altra finestra non contano, ne' qui ne' nella
 * finestra di dialogo.
 */
abstract class FinestraActivity : ComponentActivity() {
  internal var finestra: Finestra? by mutableStateOf(null)
    private set
  private var montata = false

  internal fun mostra(nuova: Finestra) {
    finestra = nuova
    if (montata) return
    montata = true
    window.decorView.filterTouchesWhenObscured = true
    val source = applicationContext as? AssistHostSource
    setContent {
      TemaFinestre(source) {
        finestra?.let { key(it) { FinestraConferma(it) } }
      }
    }
  }

  protected fun togli() {
    finestra = null
  }
}

/**
 * Il tema scelto in PampAI attorno a una finestra sopra un'altra app. Si aspetta la prima lettura delle impostazioni: senza,
 * con l'app scura la finestra nasceva chiara e cambiava colore. Se non arriva in [ATTESA_TEMA_MILLIS] vale quello di serie.
 */
@Composable
internal fun TemaFinestre(source: AssistHostSource?, content: @Composable () -> Unit) {
  val scelto by produceState<EngineSettings?>(null, source) {
    value = withTimeoutOrNull(ATTESA_TEMA_MILLIS) { runCatching { source?.themeSettings()?.first() }.getOrNull() } ?: EngineSettings()
  }
  scelto?.let { PampaiTheme(settings = it, content = content) }
}

/**
 * La finestra nel disegno dell'engine ([FluidAlert]), sempre in una finestra di dialogo sua.
 *
 * Un testo lungo scorre sotto il nome dell'app, coi tasti fermi ([scorreSottoIlTitolo]). Se pero' lo schermo e' cosi' basso
 * che coi tasti fermi del messaggio non resterebbero due righe (un telefono piccolo girato, col testo al 200 %), scorre tutto
 * e i tasti vengono dopo il messaggio: nessuno dice di si' a una domanda che non vede.
 */
@Composable
internal fun FinestraConferma(finestra: Finestra) {
  var stretta by remember { mutableStateOf(false) }
  FluidAlert(
    onDismissRequest = finestra::chiudi,
    title = finestra.titolo,
    actions = if (stretta) emptyList() else finestra.tasti.map { tasto ->
      FluidAlertAction(
        label = tasto.testo,
        onClick = { finestra.premi(tasto) },
        emphasis = if (tasto.irreversibile) FluidAlertAction.Emphasis.Destructive else FluidAlertAction.Emphasis.Normal,
        enabled = !finestra.risposta,
      )
    },
    inHost = false,
  ) {
    // FluidAlert apre una finestra di dialogo propria: si protegge anche la sua radice.
    val view = LocalView.current
    SideEffect { view.rootView.filterTouchesWhenObscured = true }
    Column(
      Modifier.testTag(FINESTRA_MESSAGGIO_TAG).fillMaxWidth().then(if (stretta) Modifier else Modifier.scorreSottoIlTitolo { stretta = true }),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(finestra.messaggio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      finestra.avviso?.invoke()
    }
    if (stretta) finestra.tasti.forEach { tasto ->
      FluidButton(
        text = tasto.testo,
        onClick = { finestra.premi(tasto) },
        modifier = Modifier.padding(top = 12.dp),
        enabled = !finestra.risposta,
        style = if (tasto.irreversibile) FluidButtonStyle.Destructive else FluidButtonStyle.Tinted,
        fillWidth = true,
      )
    }
  }
}

/**
 * `FluidAlert` tiene fermi i tasti ma fa scorrere il titolo col messaggio, e qui il titolo e' il nome dell'app che chiede: deve
 * restare in vista. Quando il corpo non ci sta, questo pezzo si ferma all'altezza che si vede e scorre lui; se di quell'altezza
 * non restano due righe lo dice a [nonCiSta].
 */
@Composable
private fun Modifier.scorreSottoIlTitolo(nonCiSta: () -> Unit): Modifier {
  val density = LocalDensity.current
  val sotto = with(density) { CORPO_MARGINE_SOTTO.roundToPx() }
  val minimo = with(density) { (MaterialTheme.typography.bodyMedium.lineHeight * CORPO_RIGHE_MINIME).roundToPx() }
  var tetto by remember { mutableStateOf<Int?>(null) }
  val scorrimento = rememberScrollState()
  val misurato = this.onGloballyPositioned { posto ->
    val visto = posto.altezzaVista() ?: return@onGloballyPositioned
    if (visto >= posto.size.height) return@onGloballyPositioned
    val nuovo = visto - sotto
    if (nuovo < minimo) nonCiSta() else if (nuovo < (tetto ?: Int.MAX_VALUE)) tetto = nuovo
  }
  return tetto?.let { misurato.heightIn(max = with(density) { it.toDp() }).verticalScroll(scorrimento) } ?: misurato
}

/** Quanti dei suoi pixel d'altezza si vedono dentro chi lo contiene. La scala dell'entrata della finestra non conta. */
private fun LayoutCoordinates.altezzaVista(): Int? {
  if (!isAttached || size.height == 0) return null
  val intera = boundsInWindow(clipBounds = false).height
  if (intera <= 0f) return null
  return (boundsInWindow().height / intera * size.height).roundToInt()
}

/** Sotto il corpo `FluidAlert` tiene questo stacco dai tasti (`FluidAlertDefaults.HeaderToActionsSpacing`). */
private val CORPO_MARGINE_SOTTO = 18.dp

/** Le righe di messaggio che si devono vedere insieme ai tasti fermi. */
private const val CORPO_RIGHE_MINIME = 2

private const val ATTESA_TEMA_MILLIS = 500L

internal const val FINESTRA_MESSAGGIO_TAG = "finestra-messaggio"
