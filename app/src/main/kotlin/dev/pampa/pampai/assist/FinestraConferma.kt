package dev.pampa.pampai.assist

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.scrollSign
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Una finestra di PampAI sopra l'app che chiede: il nome dell'app ([titolo]), che cosa vuole fare ([azione]), i dettagli
 * ([messaggio]) e i tasti.
 *
 * Vale **una risposta sola**: il primo tocco su un tasto, o Indietro, spegne tutto il resto. Indietro e' sempre un «no»
 * ([chiudi]); un tocco fuori non fa niente, perche' la finestra si apre dove la persona stava gia' toccando un'altra app.
 */
internal class Finestra(
  val titolo: String,
  val messaggio: String,
  val tasti: List<Tasto> = emptyList(),
  /** Resta ferma sotto il nome dell'app mentre [messaggio] scorre: chi dice di sì vede sempre a che cosa. */
  val azione: String? = null,
  /** Un avviso di PampAI sul testo dell'altra app, prima dei dettagli. */
  val allerta: String? = null,
  /** Un pezzo in piu' sotto il messaggio (l'avviso delle notifiche nel consenso per le foto). Riceve falso a risposta data. */
  val avviso: (@Composable (attivo: Boolean) -> Unit)? = null,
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

  /** Finche' si legge il tema la finestra di dialogo non c'e', e Indietro arriva qui: e' un «no» anche lui. */
  private val indietro = object : OnBackPressedCallback(false) {
    override fun handleOnBackPressed() {
      finestra?.chiudi()
    }
  }

  internal fun mostra(nuova: Finestra) {
    finestra = nuova
    indietro.isEnabled = true
    if (montata) return
    montata = true
    onBackPressedDispatcher.addCallback(this, indietro)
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
    indietro.isEnabled = false
  }
}

/**
 * Il tema scelto in PampAI attorno a una finestra sopra un'altra app. Si aspetta la prima lettura delle impostazioni: senza,
 * con l'app scura la finestra nasceva chiara e cambiava colore. Se non arriva in [ATTESA_TEMA_MILLIS] vale quello di serie; se
 * cambia a finestra aperta la finestra lo segue.
 */
@Composable
internal fun TemaFinestre(source: AssistHostSource?, content: @Composable () -> Unit) {
  val scelto by produceState<EngineSettings?>(null, source) {
    val tema = source?.themeSettings()
    value = withTimeoutOrNull(ATTESA_TEMA_MILLIS) { runCatching { tema?.first() }.getOrNull() } ?: EngineSettings()
    runCatching { tema?.collect { value = it } }
  }
  scelto?.let { PampaiTheme(settings = it, content = content) }
}

/**
 * La finestra nel disegno dell'engine ([FluidAlert]), sempre in una finestra di dialogo sua.
 *
 * Il nome dell'app e [Finestra.azione] stanno fermi in alto e i tasti in basso; in mezzo scorrono i dettagli, col segno che
 * scorrono ([scrollSign]). Se lo schermo e' cosi' basso che dei dettagli non si vedrebbero due righe (un telefono piccolo
 * girato, col testo al 200 %) i tasti scorrono in fondo ai dettagli, uguali e nello stesso ordine: nome e azione restano fermi.
 * Lo spazio si rimisura ogni volta che cambia ([Spazio]).
 */
@Composable
internal fun FinestraConferma(finestra: Finestra) {
  val densita = LocalDensity.current
  val schermo = LocalWindowInfo.current.containerSize
  var alta by remember { mutableIntStateOf(0) }
  val spazio = remember(densita, schermo, alta) { Spazio() }
  val stretta = spazio.stretta
  FluidAlert(
    // Qui arrivano sia Indietro sia il tocco fuori: Indietro lo prendono BackHandler ed Esc qui sotto, il tocco fuori nessuno.
    onDismissRequest = {},
    title = finestra.titolo,
    modifier = Modifier
      .onKeyEvent { tasto ->
        if (tasto.key != Key.Escape) return@onKeyEvent false
        if (tasto.type == KeyEventType.KeyUp) finestra.chiudi()
        true
      }
      .layout { misurabile, limiti ->
        if (limiti.hasBoundedHeight) alta = limiti.maxHeight
        val posto = misurabile.measure(limiti)
        layout(posto.width, posto.height) { posto.place(0, 0) }
      }
      .then(if (stretta) Modifier.widthIn(min = with(densita) { minOf(schermo.width.toDp() - MARGINE * 2, LARGA).coerceAtLeast(0.dp) }) else Modifier),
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
    BackHandler { finestra.chiudi() }
    // FluidAlert apre una finestra di dialogo propria: si protegge anche la sua radice.
    val view = LocalView.current
    SideEffect { view.rootView.filterTouchesWhenObscured = true }
    Corpo(finestra, spazio, stretta)
  }
}

/** Quanto spazio c'e' per il corpo della finestra. Uno nuovo a ogni cambio di schermo, cosi' quello che torna si riusa. */
private class Spazio {
  /** I tasti non stanno fermi sotto: dei dettagli non si vedrebbe abbastanza. */
  var stretta by mutableStateOf(false)
  /** L'altezza del corpo quando intero non ci sta. Null: ci sta, o non si e' ancora misurato. */
  var tetto by mutableStateOf<Int?>(null)
}

@Composable
private fun Corpo(finestra: Finestra, spazio: Spazio, stretta: Boolean) {
  val densita = LocalDensity.current
  val stile = MaterialTheme.typography
  val tetto = spazio.tetto
  val stacco = with(densita) { (STACCO * 2).roundToPx() }
  val rigaDettagli = with(densita) { stile.bodyMedium.lineHeight.roundToPx() }
  val rigaAzione = with(densita) { stile.titleSmall.lineHeight.roundToPx() }
  val sotto = with(densita) { (if (stretta) SOTTO_SENZA_TASTI else SOTTO_COI_TASTI).roundToPx() }
  val testa = if (finestra.azione.isNullOrEmpty()) 0 else rigaAzione + stacco
  var tagliata by remember(spazio, stretta) { mutableStateOf(false) }
  // Senza spazio per tutto l'azione tiene le righe che lasciano vedere i dettagli, almeno una; intera sta in cima ai dettagli.
  val righe = if (tetto == null) Int.MAX_VALUE else ((tetto - stacco - rigaDettagli * (if (stretta) RIGHE_MINIME else RIGHE_CON_AZIONE)) / rigaAzione).coerceAtLeast(1)
  Column(
    Modifier
      .fillMaxWidth()
      .onGloballyPositioned { posto ->
        val visto = posto.altezzaVista() ?: return@onGloballyPositioned
        // La misura vale solo per la disposizione che si sta guardando.
        if (stretta != spazio.stretta || visto >= posto.size.height) return@onGloballyPositioned
        val nuovo = visto - sotto
        when {
          !stretta && nuovo < testa + rigaDettagli * RIGHE_MINIME -> { spazio.stretta = true; spazio.tetto = null }
          // Nemmeno cosi': scorre tutto, niente resta irraggiungibile.
          nuovo < testa + rigaDettagli -> spazio.tetto = null
          else -> spazio.tetto = nuovo
        }
      }
      .then(if (tetto == null) Modifier else Modifier.heightIn(max = with(densita) { tetto.toDp() })),
  ) {
    if (!finestra.azione.isNullOrEmpty()) {
      Text(
        finestra.azione,
        style = stile.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = righe,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { tagliata = it.hasVisualOverflow },
        modifier = Modifier.testTag(FINESTRA_AZIONE_TAG),
      )
      if (finestra.haDettagli || stretta || tagliata) {
        HorizontalDivider(Modifier.padding(vertical = STACCO), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
      }
    }
    val scorrimento = rememberScrollState()
    Column(
      if (tetto == null) Modifier else Modifier.weight(1f, fill = false).scrollSign(scorrimento, outset = 10.dp).verticalScroll(scorrimento),
    ) {
      Column(Modifier.testTag(FINESTRA_MESSAGGIO_TAG).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(STACCO)) {
        // Per TalkBack l'azione e' gia' stata letta per intero sopra.
        if (tagliata) Text(finestra.azione.orEmpty(), Modifier.clearAndSetSemantics {}, style = stile.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        finestra.allerta?.let { Text(it, style = stile.bodyMedium, color = MaterialTheme.colorScheme.error) }
        if (finestra.messaggio.isNotEmpty()) Text(finestra.messaggio, style = stile.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        finestra.avviso?.let { Box(Modifier.testTag(FINESTRA_AVVISO_TAG)) { it(!finestra.risposta) } }
      }
      if (stretta) TastiInFondo(finestra)
    }
  }
}

private val Finestra.haDettagli: Boolean get() = messaggio.isNotEmpty() || allerta != null || avviso != null

/** I tasti di [FluidAlert] in fondo a cio' che scorre: affiancati o in colonna con la stessa regola, e quello che agisce sopra. */
@Composable
private fun TastiInFondo(finestra: Finestra) {
  val affiancati = finestra.tasti.size == 2 && LocalDensity.current.fontScale < SCALA_IN_COLONNA
  if (affiancati) {
    Row(Modifier.fillMaxWidth().padding(top = STACCO * 2), Arrangement.spacedBy(FRA_I_TASTI)) {
      finestra.tasti.forEach { TastoInFondo(finestra, it, Modifier.weight(1f)) }
    }
  } else {
    Column(Modifier.fillMaxWidth().padding(top = STACCO * 2), Arrangement.spacedBy(FRA_I_TASTI)) {
      (if (finestra.tasti.size == 2) finestra.tasti.reversed() else finestra.tasti).forEach { TastoInFondo(finestra, it, Modifier.fillMaxWidth()) }
    }
  }
}

/** La capsula dei tasti di [FluidAlert], che l'engine disegna solo in fondo alla sua finestra. */
@Composable
private fun TastoInFondo(finestra: Finestra, tasto: Finestra.Tasto, modifier: Modifier) {
  val colori = MaterialTheme.colorScheme
  val forma = ContinuousCornerShape(24.dp)
  val inchiostro = if (tasto.irreversibile) colori.error else colori.onSurface
  Box(
    modifier
      .clip(forma)
      .background(colori.onSurface.copy(alpha = 0.1f))
      .border(1.dp, colori.onSurface.copy(alpha = 0.1f), forma)
      .clickable(enabled = !finestra.risposta, role = Role.Button) { finestra.premi(tasto) }
      .heightIn(min = 48.dp)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      tasto.testo,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
      color = if (finestra.risposta) inchiostro.copy(alpha = 0.4f) else inchiostro,
      textAlign = TextAlign.Center,
    )
  }
}

/** Quanti dei suoi pixel d'altezza si vedono dentro chi lo contiene. La scala dell'entrata della finestra non conta. */
private fun LayoutCoordinates.altezzaVista(): Int? {
  if (!isAttached || size.height == 0) return null
  val intera = boundsInWindow(clipBounds = false).height
  if (intera <= 0f) return null
  return (boundsInWindow().height / intera * size.height).roundToInt()
}

/** Sotto il corpo `FluidAlert` tiene questi margini, coi tasti e senza (`FluidAlertDefaults`, che l'engine non apre). */
private val SOTTO_COI_TASTI = 18.dp
private val SOTTO_SENZA_TASTI = 23.dp

/** Le righe di dettagli che si devono vedere insieme ai tasti fermi. */
private const val RIGHE_MINIME = 2

/** Quelle che un'azione lunga lascia ai dettagli, se la finestra non e' stretta. */
private const val RIGHE_CON_AZIONE = 3

/** Da questa scala del testo `FluidAlert` mette due tasti in colonna. */
private const val SCALA_IN_COLONNA = 1.6f

private val STACCO = 8.dp
private val FRA_I_TASTI = 10.dp

/** Con poca altezza la finestra si allarga, al piu' fino a [LARGA] e coi margini di sempre ai lati. */
private val MARGINE = 16.dp
private val LARGA = 560.dp

private const val ATTESA_TEMA_MILLIS = 500L

internal const val FINESTRA_AZIONE_TAG = "finestra-azione"
internal const val FINESTRA_MESSAGGIO_TAG = "finestra-messaggio"
internal const val FINESTRA_AVVISO_TAG = "finestra-avviso"
