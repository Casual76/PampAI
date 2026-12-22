package dev.pampa.pampai.feature.assistant.assist

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchCloseReason
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.search.FluidSearchHit
import dev.antigravity.fluidengine.search.FluidSearchIndex
import dev.antigravity.fluidengine.search.FluidSearchSnippet
import dev.antigravity.fluidengine.search.FluidSearchState
import dev.antigravity.fluidengine.search.fluidSearchHighlight
import dev.antigravity.fluidengine.search.rememberFluidSearchState
import dev.antigravity.fluidengine.search.toAnnotatedString
import dev.pampa.pampai.core.assistant.search.PampaiSearchAttributes
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.pampa.pampai.feature.assistant.chat.AriaPlainText
import dev.pampa.pampai.feature.assistant.history.LargeTextScale
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidButtonRole
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.AssistTimeout
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Pagina «Dalle app» v1 (F12.pampai.4a2 § C, K6/K11), costruita coi componenti Fluid Engine 4.0:
 * - voci di `assist_history` raggruppate per app (PA-15, nessuna cancellazione automatica);
 * - testo semplice senza mai caricare link, anteprime o immagini remote (Promessa 6 `untrustedContract`);
 * - badge `FluidStatusBadge` «In sottofondo» per `AiAssistOrigin.Background` (P-16);
 * - F12.pampai.4d (M-15): badge «Non fidata» anche sulle voci del protocollo 3 con `untrusted == true`;
 * - azione sicura «Apri in `<app>`» quando `untrusted == false` e `pageAddress` supera [SafePageAddress.validate] (P-14);
 * - banner diagnostica errori di scrittura da `AssistHistoryStore.diagnostics` (senza testo utente);
 * - fluida con 200+ voci su 3+ app grazie a item lazy con chiavi stabili;
 * - F12.pampai.4b: le chat dei file dell'app (protocollo 4) con il nome del file, le domande, la copia attiva o scaduta e
 *   «Non fidata»; un tocco apre la chat in PampAI, «Elimina» la toglie con la conferma (copia e turni subito).
 * - F12.pampai.19: le conversazioni importate dall'app (`assist_import`) sotto l'app sorgente, contate a parte
 *   («chat importate»), con «Chat importata · N domande» e conferme che non parlano mai di file.
 * - F12.pampai.6a: la ricerca (`engine-search`, `rememberFluidSearchState` + `state.spec(...)` in `FluidScreen(search)`)
 *   nell'indice di «Dalle app» (solo `assist_history`, `assist_chat`, `assist_import`). Cercando, la pagina mostra le
 *   **stesse card** delle voci e delle chat trovate (riconosciute fra quelle lette da Room: una voce tolta non c'e'
 *   piu'), in testo semplice come sempre (promessa 6); a campo vuoto la pagina e' quella di sempre.
 * - F12.pampai.6a (giro 3): la X premuta scrivendo svuota la domanda e riporta la pagina intera; Invio, tastiera che
 *   scende e Back lasciano i risultati, e il riepilogo in cima dice la parola con «Mostra tutto»
 *   ([rememberFromAppsSearch]).
 */
@Composable
fun FromAppsRoute(
  onBack: () -> Unit,
  onOpenApps: () -> Unit,
  initialApp: String? = null,
  onOpenChat: (String) -> Unit = {},
  viewModel: FromAppsViewModel = hiltViewModel(),
) {
  val groups by viewModel.groups.collectAsStateWithLifecycle()
  val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val notifications = LocalFluidNotificationHostState.current
  val scope = rememberCoroutineScope()
  // L11: al ritorno sulla pagina rilegge l'orologio cosi' una copia scaduta risulta subito scaduta.
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
  // F12.pampai.6a: la ricerca nell'indice di «Dalle app» (null finche' l'indice non e' pronto). Giro 3: tutto quello che
  // la pagina sa della ricerca arriva da rememberFromAppsSearch, la stessa funzione che usano le prove.
  val searchIndex by viewModel.searchIndex.collectAsStateWithLifecycle()
  val search = rememberFromAppsSearch(searchIndex)

  FromAppsScreen(
    groups = groups,
    diagnostics = diagnostics,
    onBack = onBack,
    onOpenApps = onOpenApps,
    onOpenPage = { app, appName, uri ->
      val intent = SafePageAddress.intentFor(uri, app)
      val opened = intent != null && runCatching { context.startActivity(intent) }.isSuccess
      if (!opened) {
        val msg = "$appName non può aprire questo indirizzo su questo telefono."
        val host = notifications
        if (host != null) {
          scope.launch {
            host.show(
              FluidNotification(
                id = "from-apps-open-fail-${System.nanoTime()}",
                title = "Pagina non apribile",
                message = msg,
                tone = FluidNotificationTone.Info,
                durationMillis = 3_500L,
                replaceGroup = "pampai-from-apps-open",
              ),
            )
          }
        } else {
          Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
      }
    },
    onDeleteEntry = viewModel::deleteEntry,
    onDeleteApp = viewModel::deleteApp,
    onClearAll = viewModel::clearAll,
    initialApp = initialApp,
    actionError = actionError,
    onDismissError = viewModel::clearActionError,
    onOpenChat = onOpenChat,
    onDeleteChat = viewModel::deleteFileChat,
    search = search.spec,
    searchQuery = search.query,
    searchHits = search.hits,
    searchFailed = search.failed,
    searchOpen = search.open,
    onShowAll = search::showAll,
  )
}

/**
 * F12.pampai.6a + R38 (P-56) · La ricerca di «Dalle app»: lo stato di `engine-search`, il campo gia' pronto per
 * `FluidScreen(search)` e quello che la pagina mostra. La usano [FromAppsRoute] e le prove, cosi' le prove passano dallo
 * stesso codice della pagina.
 *
 * **Quando la domanda si svuota.** Con R38 (P-56), `FluidSearchSpec.onClose` riceve il motivo esatto prima di
 * `onActiveChange(false)`:
 * - [FluidSearchCloseReason.Cancel] (tocco sulla ✕ «Chiudi la ricerca»): svuota la domanda e la pagina torna intera;
 * - ogni altro motivo ([FluidSearchCloseReason.Submit], [FluidSearchCloseReason.KeyboardDismissed],
 *   [FluidSearchCloseReason.Back], e futuri valori): i risultati restano, e in cima alla lista il riepilogo dice
 *   «Risultati per «…»» con il tasto «Mostra tutto» ([FromAppsSearch.showAll]).
 */
@Composable
internal fun rememberFromAppsSearch(index: FluidSearchIndex?): FromAppsSearch {
  val state = rememberFluidSearchState(index)
  val base = if (index != null) state.spec(prompt = "Cerca nelle app") else null
  val spec = base?.copy(
    onClose = { reason ->
      when (reason) {
        FluidSearchCloseReason.Cancel -> state.query = ""
        else -> Unit
      }
    },
  )
  return FromAppsSearch(state, spec)
}

/**
 * Lo stato della ricerca di «Dalle app» come lo legge la pagina (vedi [rememberFromAppsSearch]).
 *
 * @property state lo stato di `engine-search`.
 * @property spec il campo per `FluidScreen(search)`, gia' avvolto; null finche' l'indice non e' pronto.
 */
@Stable
internal class FromAppsSearch(val state: FluidSearchState, val spec: FluidSearchSpec?) {
  /** Il testo cercato: vuoto, la pagina di sempre. */
  val query: String get() = state.query

  /** Vero col campo aperto (si sta scrivendo); chiuso, la barra mostra solo la lente. */
  val open: Boolean get() = state.active

  /** Vero se l'indice ha restituito un errore (NB5: mai «Nessun risultato» su un errore). */
  val failed: Boolean get() = state.failure != null

  /** I risultati per la domanda di adesso, dal piu' pertinente; null mentre si cerca o con un errore. */
  val hits: List<FromAppsHitKey>?
    get() {
      val results = state.results
      return if (!state.searching && state.failure == null && results.query == state.query) {
        results.hits.mapNotNull(::fromAppsHitKey)
      } else {
        null
      }
    }

  /** «Mostra tutto»: svuota la domanda, la pagina torna intera. */
  fun showAll() {
    state.query = ""
  }
}

/**
 * F12.pampai.6a · Un risultato della ricerca di «Dalle app»: il tipo e la chiave della voce (`requestId`) o della chat.
 * Ritocchi .6a (collaudo Tab S9): con [title] e [snippet] di `engine-search` (le parole trovate), per l'evidenza.
 */
internal data class FromAppsHitKey(
  val kind: String,
  val key: String,
  val title: FluidSearchSnippet? = null,
  val snippet: FluidSearchSnippet? = null,
)

/** La chiave di un risultato dell'indice: solo i tipi di «Dalle app» (una conversazione non c'e' in questo indice). */
internal fun fromAppsHitKey(hit: FluidSearchHit): FromAppsHitKey? = when (hit.kind) {
  PampaiSearchKinds.AssistHistory -> hit.attributes[PampaiSearchAttributes.RequestId]?.firstOrNull()
  PampaiSearchKinds.AssistChat, PampaiSearchKinds.AssistImport -> hit.attributes[PampaiSearchAttributes.ChatId]?.firstOrNull()
  else -> null
}?.let { key -> FromAppsHitKey(hit.kind, key, hit.title, hit.snippet) }

/**
 * Ritocchi .6a · Le parole trovate da `engine-search` riportate dentro [texts], i testi interi che la card mostra (per
 * una voce: domanda e risposta, che nell'indice stanno nel corpo una dopo l'altra, separate da un a capo).
 *
 * L'indice da' un pezzo del documento ([found]) e dove stanno le parole dentro il pezzo. Il pezzo e' fatto come in
 * `engine-search` (`SearchSnippets.build`): i tagli diventano «…» e ogni gruppo di spazi e a capo diventa uno spazio.
 * Qui si fa lo stesso sui testi uniti, si ritrova il pezzo, e ogni intervallo torna nel suo testo. Un pezzo che non si
 * ritrova (testo cambiato, taglio dell'indice) lascia i testi senza evidenza. Un elenco di intervalli per testo.
 */
internal fun highlightsIn(texts: List<String>, found: FluidSearchSnippet?): List<List<IntRange>> {
  val none = texts.map { emptyList<IntRange>() }
  if (found == null || found.highlights.isEmpty()) return none
  val joined = texts.joinToString("\n")
  // Il testo unito «piatto», come il pezzo dell'engine, e per ogni carattere piatto il suo posto nel testo unito.
  val flat = StringBuilder(joined.length)
  val back = IntArray(joined.length)
  var lastSpace = false
  for (i in joined.indices) {
    val c = joined[i]
    if (c.isWhitespace()) {
      if (!lastSpace) {
        back[flat.length] = i
        flat.append(' ')
      }
      lastSpace = true
    } else {
      back[flat.length] = i
      flat.append(c)
      lastSpace = false
    }
  }
  val src = found.text
  var a = 0
  var b = src.length
  while (a < b && (src[a] == '…' || src[a] == ' ')) a++
  while (b > a && (src[b - 1] == '…' || src[b - 1] == ' ')) b--
  if (b <= a) return none
  val at = flat.indexOf(src.substring(a, b))
  if (at < 0) return none
  val starts = texts.runningFold(0) { from, text -> from + text.length + 1 }
  val out = texts.map { ArrayList<IntRange>() }
  for (h in found.highlights) {
    if (h.first < a || h.last >= b) continue
    val first = back[h.first - a + at]
    val last = back[h.last - a + at]
    val k = texts.indices.firstOrNull { first >= starts[it] && last < starts[it] + texts[it].length } ?: continue
    out[k] += (first - starts[k])..(last - starts[k])
  }
  return out.map { ranges -> ranges.distinct().sortedBy { it.first } }
}

/**
 * [text] senza i segni del Markdown ([AriaPlainText], lo stesso di «Copia come testo semplice») e le parole in [ranges]
 * riportate sul testo pulito: di ogni parola si tiene la stessa volta in cui compare (la prima, la seconda...). Una parola
 * che la pulizia ha spezzato o tolto resta senza evidenza.
 */
internal fun plainWithMarks(text: String, ranges: List<IntRange>): Pair<String, List<IntRange>> {
  val plain = AriaPlainText.of(text)
  if (plain == text || ranges.isEmpty()) return plain to ranges.filter { it.last < plain.length }
  fun places(where: String, word: String): List<Int> =
    generateSequence(where.indexOf(word).takeIf { it >= 0 }) { at -> where.indexOf(word, at + 1).takeIf { it >= 0 } }.toList()
  val marks = ranges.mapNotNull { range ->
    if (range.isEmpty() || range.last >= text.length) return@mapNotNull null
    val word = text.substring(range)
    val at = places(plain, word).getOrNull(places(text, word).indexOf(range.first)) ?: return@mapNotNull null
    at until at + word.length
  }
  return plain to marks.distinct().sortedBy { it.first }
}

/** [text] con le parole in [ranges] nell'evidenza di `engine-search` ([fluidSearchHighlight]); senza, com'e'. */
@Composable
private fun highlighted(text: String, ranges: List<IntRange>): AnnotatedString =
  if (ranges.isEmpty()) AnnotatedString(text) else FluidSearchSnippet(text, ranges).toAnnotatedString(fluidSearchHighlight())

/** Il segno della riga dell'app in una card trovata (cercando le intestazioni dei gruppi spariscono). */
internal fun fromAppsFoundAppTag(key: String) = "from-apps-found-app-$key"

/** Il segno del riassunto della ricerca (quanti risultati, o nessuno). */
internal const val FROM_APPS_SEARCH_SUMMARY_TAG = "from-apps-search-summary"

/** Il segno di «Mostra tutto» nel riepilogo, col campo chiuso e la domanda rimasta. */
internal const val FROM_APPS_SHOW_ALL_TAG = "from-apps-search-show-all"

/** Una voce o una chat trovata, con la sua app (per il nome nelle card). */
private sealed interface FromAppsFound {
  val group: FromAppsGroup
  val hit: FromAppsHitKey

  data class Entry(override val group: FromAppsGroup, val entry: AiAssistHistoryEntry, override val hit: FromAppsHitKey) : FromAppsFound
  data class Chat(override val group: FromAppsGroup, val chat: FromAppsFileChat, override val hit: FromAppsHitKey) : FromAppsFound
}

@Composable
internal fun FromAppsScreen(
  groups: List<FromAppsGroup>,
  diagnostics: List<String>,
  onBack: () -> Unit,
  onOpenApps: () -> Unit,
  onOpenPage: (app: String, appName: String, uri: Uri) -> Unit,
  onDeleteEntry: (String) -> Unit,
  onDeleteApp: (String) -> Unit,
  onClearAll: () -> Unit,
  initialApp: String? = null,
  actionError: String? = null,
  onDismissError: () -> Unit = {},
  onOpenChat: (String) -> Unit = {},
  onDeleteChat: (String) -> Unit = {},
  /** F12.pampai.6a: il campo della ricerca (`FluidSearchState.spec`), o null senza indice. */
  search: FluidSearchSpec?,
  /** Il testo cercato: vuoto, la pagina di sempre. */
  searchQuery: String,
  /** I risultati per [searchQuery], dal piu' pertinente; null mentre si cerca. */
  searchHits: List<FromAppsHitKey>?,
  /** Vero se l'indice di ricerca ha restituito un errore (NB5: mai mostrare «Nessun risultato» su un errore). */
  searchFailed: Boolean,
  /**
   * Giro 3: vero col campo aperto. Chiuso con una domanda rimasta (Invio, tastiera scesa) la barra mostra solo la
   * lente: il riepilogo in cima dice la parola, quanti risultati e «Mostra tutto».
   */
  searchOpen: Boolean,
  /** «Mostra tutto»: svuota la domanda ([FromAppsSearch.showAll]). */
  onShowAll: () -> Unit,
) {
  var selectedApp by rememberSaveable(initialApp) { mutableStateOf(initialApp) }
  var confirmDeleteApp by remember { mutableStateOf<FromAppsGroup?>(null) }
  var confirmClearAll by remember { mutableStateOf(false) }
  var confirmDeleteChat by remember { mutableStateOf<FromAppsFileChat?>(null) }
  var confirmDeleteEntry by rememberSaveable { mutableStateOf<String?>(null) }

  // L11 + F12.pampai.4c: le voci v3, le chat dei file v4 e le chat di testo v5 contano insieme (mai «0»).
  // F12.pampai.19: le conversazioni importate (anche loro chat di testo) contano a parte.
  val entriesCount = remember(groups) { groups.sumOf { it.entries.size } }
  val fileChatsCount = remember(groups) { groups.sumOf { g -> g.chats.count { !it.isText } } }
  val textChatsCount = remember(groups) { groups.sumOf { g -> g.chats.count { it.isText && !it.isImported } } }
  val importedChatsCount = remember(groups) { groups.sumOf { g -> g.chats.count { it.isImported } } }
  val totalCount = entriesCount + fileChatsCount + textChatsCount + importedChatsCount
  val activeFilter = selectedApp?.takeIf { pkg -> groups.any { it.app == pkg } }
  val visibleGroups = remember(groups, activeFilter) {
    if (activeFilter == null) groups else groups.filter { it.app == activeFilter }
  }
  val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.ITALIAN) }
  val asked = searchQuery.trim()
  // I risultati riconosciuti fra le voci e le chat lette da Room: quella tolta un istante fa non c'e' piu'.
  val found = remember(groups, searchHits) {
    val entries = groups.flatMap { g -> g.entries.map { it.requestId to (g to it) } }.toMap()
    val chats = groups.flatMap { g -> g.chats.map { it.chatId to (g to it) } }.toMap()
    searchHits.orEmpty().distinctBy { it.kind to it.key }.mapNotNull { key ->
      if (key.kind == PampaiSearchKinds.AssistHistory) {
        entries[key.key]?.let { (g, e) -> FromAppsFound.Entry(g, e, key) }
      } else {
        chats[key.key]?.let { (g, c) -> FromAppsFound.Chat(g, c, key) }
      }
    }
  }

  FluidScreen(
    title = "Dalle app",
    subtitle = if (totalCount == 0) {
      "Le risposte chieste ad Aria dalle altre app restano qui."
    } else {
      joinItalian(
        listOfNotNull(
          entriesCount.takeIf { it > 0 }?.let { if (it == 1) "1 risposta" else "$it risposte" },
          fileChatsCount.takeIf { it > 0 }?.let { if (it == 1) "1 chat con un file" else "$it chat con un file" },
          textChatsCount.takeIf { it > 0 }?.let { if (it == 1) "1 chat di testo" else "$it chat di testo" },
          importedChatsCount.takeIf { it > 0 }?.let { if (it == 1) "1 chat importata" else "$it chat importate" },
        ),
      ) + " da ${groups.size} app."
    },
    onBack = onBack,
    itemSpacing = 12.dp,
    ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
    search = search,
    toolbar = {
      button(
        id = "assist-apps",
        icon = Icons.Rounded.Tune,
        label = "App che usano PampAI",
        onClick = onOpenApps,
      )
      if (totalCount > 0) {
        button(
          id = "clear-all",
          icon = Icons.Rounded.DeleteSweep,
          label = "Svuota tutto",
          role = FluidButtonRole.Destructive,
          onClick = { confirmClearAll = true },
        )
      }
    },
  ) {
    if (actionError != null) {
      item(key = "from-apps-action-error") {
        FluidInlineMessage(
          title = "Operazione non completata",
          message = actionError,
          tone = FluidTone.Danger,
          onDismiss = onDismissError,
          glass = true,
          modifier = Modifier.testTag(FROM_APPS_ERROR_TAG),
        )
      }
    }

    if (diagnostics.isNotEmpty()) {
      item(key = "diagnostics-banner") {
        FluidInlineMessage(
          title = "Alcune voci non sono state salvate",
          message = "Qualche domanda recente potrebbe mancare qui.",
          tone = FluidTone.Warning,
          glass = true,
          modifier = Modifier.testTag(FROM_APPS_DIAGNOSTICS_TAG),
        )
      }
    }

    if (asked.isNotEmpty()) {
      // F12.pampai.6a: cercando, le card delle voci e delle chat trovate, nell'ordine della pertinenza.
      item(key = "search-summary") {
        // Giro 5: con zero risultati una frase sola, «Nessun risultato per «x»» (senza «Risultati per» sopra).
        val noResults = !searchFailed && searchHits != null && found.isEmpty()
        val summary: String? = when {
          searchFailed -> "Impossibile cercare adesso"
          searchHits == null -> "Cerco…"
          found.isEmpty() -> null
          found.size == 1 -> "1 risultato"
          else -> "${found.size} risultati"
        }
        val noResultsText = "Nessun risultato per «$asked»"
        // Giro 5: la regione viva legge anche la parola cercata («1 risultato per Pescia»).
        val spoken = when {
          searchFailed -> "Impossibile cercare adesso"
          searchHits == null -> "Cerco $asked"
          found.isEmpty() -> noResultsText
          else -> "$summary per $asked"
        }
        if (searchOpen) {
          Text(
            text = summary ?: noResultsText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(FROM_APPS_SEARCH_SUMMARY_TAG).semantics {
              liveRegion = LiveRegionMode.Polite
              contentDescription = spoken
            },
          )
        } else {
          // Giro 3: il campo chiuso non mostra la parola, quindi la dice il riepilogo, ben visibile, con il modo di
          // tornare alla pagina intera.
          FromAppsSearchRecap(
            title = if (noResults) noResultsText else "Risultati per «$asked»",
            summary = summary,
            spoken = spoken,
            onShowAll = onShowAll,
          )
        }
      }
      items(
        items = found,
        key = { hit -> if (hit is FromAppsFound.Entry) "found-entry-${hit.entry.requestId}" else "found-chat-${(hit as FromAppsFound.Chat).chat.chatId}" },
      ) { hit ->
        when (hit) {
          // Ritocchi .6a (collaudo Tab S9): cercando spariscono le intestazioni dei gruppi, quindi la card dice da quale
          // app arriva (icona e nome, come nel gruppo) e mette in evidenza le parole trovate.
          is FromAppsFound.Chat -> FromAppsFileChatCard(
            chat = hit.chat,
            formattedDate = remember(hit.chat.lastAtMillis) { hit.chat.lastAtMillis?.let { dateFormatter.format(Date(it)) }.orEmpty() },
            onOpen = { onOpenChat(hit.chat.chatId) },
            onDelete = { confirmDeleteChat = hit.chat },
            foundIn = hit.group,
            found = hit.hit,
          )
          is FromAppsFound.Entry -> FromAppsEntryCard(
            entry = hit.entry,
            timeout = hit.group.timeouts[hit.entry.requestId],
            appLabel = hit.group.label,
            formattedDate = remember(hit.entry.atMillis) { dateFormatter.format(Date(hit.entry.atMillis)) },
            onOpenPage = onOpenPage,
            onDelete = { confirmDeleteEntry = hit.entry.requestId },
            foundIn = hit.group,
            found = hit.hit,
          )
        }
      }
      return@FluidScreen
    }

    if (groups.size > 1) {
      item(key = "app-filter-chips") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FluidChip(
            label = "Tutte ($totalCount)",
            selected = activeFilter == null,
            onClick = { selectedApp = null },
          )
          groups.forEach { group ->
            FluidChip(
              label = "${group.label} (${group.entries.size + group.chats.size})",
              selected = activeFilter == group.app,
              onClick = { selectedApp = if (activeFilter == group.app) null else group.app },
            )
          }
        }
      }
    }

    if (groups.isEmpty()) {
      item(key = "empty-state") {
        FluidInlineMessage(
          title = "Nessuna richiesta dalle app",
          message = "Quando chiedi ad Aria da un'altra app Pampa, la domanda e la risposta compaiono qui finché non le togli.",
          tone = FluidTone.Info,
          glass = true,
        )
      }
    }

    visibleGroups.forEach { group ->
      item(key = "group-bar-${group.app}") {
        val groupFileChats = group.chats.count { !it.isText }
        val groupTextChats = group.chats.count { it.isText && !it.isImported }
        val groupImportedChats = group.chats.count { it.isImported }
        FluidListGroup(glass = true) {
          FluidListRow(
            title = group.label,
            subtitle = listOfNotNull(
              group.entries.size.takeIf { it > 0 }?.let { if (it == 1) "1 voce salvata" else "$it voci salvate" },
              groupFileChats.takeIf { it > 0 }?.let { if (it == 1) "1 chat con un file" else "$it chat con un file" },
              groupTextChats.takeIf { it > 0 }?.let { if (it == 1) "1 chat di testo" else "$it chat di testo" },
              groupImportedChats.takeIf { it > 0 }?.let { if (it == 1) "1 chat importata" else "$it chat importate" },
            ).joinToString(" · "),
            leading = { AppIconGlyph(group.icon, group.label) },
            leadingTile = group.icon == null,
            tone = FluidTone.Primary,
            badge = {
              FluidButton(
                text = "Togli app",
                onClick = { confirmDeleteApp = group },
                style = FluidButtonStyle.Plain,
                size = FluidButtonSize.Small,
                modifier = Modifier.testTag("from-apps-delete-app-${group.app}"),
              )
            },
          )
        }
      }
      // F12.pampai.4b: le chat dei file dell'app (protocollo 4), prima delle voci singole.
      items(items = group.chats, key = { "chat-${it.chatId}" }) { chat ->
        FromAppsFileChatCard(
          chat = chat,
          formattedDate = remember(chat.lastAtMillis) { chat.lastAtMillis?.let { dateFormatter.format(Date(it)) }.orEmpty() },
          onOpen = { onOpenChat(chat.chatId) },
          onDelete = { confirmDeleteChat = chat },
        )
      }
      // Ogni voce e' un item lazy separato con chiave stabile: fluido anche con 200+ voci su 3+ app.
      items(items = group.entries, key = { "entry-${it.requestId}" }) { entry ->
        FromAppsEntryCard(
          entry = entry,
          timeout = group.timeouts[entry.requestId],
          appLabel = group.label,
          formattedDate = remember(entry.atMillis) { dateFormatter.format(Date(entry.atMillis)) },
          onOpenPage = onOpenPage,
          onDelete = { confirmDeleteEntry = entry.requestId },
        )
      }
    }
  }

  confirmDeleteApp?.let { group ->
    val gFileChats = group.chats.count { !it.isText }
    val gTextChats = group.chats.count { it.isText && !it.isImported }
    val gImportedChats = group.chats.count { it.isImported }
    FluidAlert(
      onDismissRequest = { confirmDeleteApp = null },
      title = when {
        group.entries.isEmpty() && group.chats.isNotEmpty() -> "Togliere le chat di ${group.label}?"
        group.entries.isNotEmpty() && group.chats.isNotEmpty() -> "Togliere la cronologia di ${group.label}?"
        else -> "Togliere le voci di ${group.label}?"
      },
      message = "Cancella ${fromAppsWhat(group.entries.size, gFileChats, gTextChats, gImportedChats)} di ${group.label} da «Dalle app»" +
        (if (gFileChats > 0) ", con le copie dei file" else "") + ". Consensi e ricordi restano intatti.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDeleteApp = null }),
        FluidAlertAction("Togli cronologia", {
          onDeleteApp(group.app)
          confirmDeleteApp = null
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }

  confirmDeleteChat?.let { chat ->
    FluidAlert(
      onDismissRequest = { confirmDeleteChat = null },
      title = if (chat.isText) "Eliminare questa chat?" else "Eliminare la chat di ${chat.fileName}?",
      message = if (chat.isImported) {
        "Toglie da PampAI questa chat importata e le sue domande. Consensi, ricordi e chat normali di PampAI restano."
      } else if (chat.isText) {
        "Toglie da PampAI questa chat e le sue domande. Consensi, ricordi e chat normali di PampAI restano."
      } else {
        "Toglie da PampAI la chat, le sue domande e subito la copia del file. Consensi, ricordi e chat normali di PampAI restano."
      },
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDeleteChat = null }),
        FluidAlertAction("Elimina chat", {
          onDeleteChat(chat.chatId)
          confirmDeleteChat = null
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }

  // La voce puo' sparire mentre la domanda e' aperta (revoca, scadenza, un'altra finestra): la domanda va via con lei.
  val entryGone = confirmDeleteEntry?.let { id -> groups.none { g -> g.entries.any { it.requestId == id } } } == true
  LaunchedEffect(entryGone) { if (entryGone) confirmDeleteEntry = null }
  confirmDeleteEntry?.takeIf { !entryGone }?.let { requestId ->
    FluidAlert(
      onDismissRequest = { confirmDeleteEntry = null },
      title = "Eliminare questa voce?",
      message = "Toglie da «Dalle app» la domanda e la risposta. Non si può annullare.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDeleteEntry = null }),
        FluidAlertAction("Elimina", {
          onDeleteEntry(requestId)
          confirmDeleteEntry = null
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }

  if (confirmClearAll) {
    FluidAlert(
      onDismissRequest = { confirmClearAll = false },
      title = "Svuotare «Dalle app»?",
      message = "Cancella ${fromAppsWhat(entriesCount, fileChatsCount, textChatsCount, importedChatsCount)} di tutte le app" +
        (if (fileChatsCount > 0) ", con le copie dei file" else "") + ". Non tocca consensi, ricordi né le chat normali di PampAI.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmClearAll = false }),
        FluidAlertAction("Svuota tutto", {
          onClearAll()
          confirmClearAll = false
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
}

/**
 * L11 + F12.pampai.4c: cosa cancella una conferma, senza mai «0 voci»: voci, chat dei file e/o chat di testo.
 * F12.pampai.19: e le conversazioni importate ([importedChats]), senza parlare di file.
 */
internal fun fromAppsWhat(entries: Int, chats: Int, textChats: Int = 0, importedChats: Int = 0): String = joinItalian(
  listOfNotNull(
    entries.takeIf { it > 0 }?.let { if (it == 1) "la voce salvata" else "tutte le $it voci salvate" },
    chats.takeIf { it > 0 }?.let { if (it == 1) "la chat dei file" else "le $it chat dei file" },
    textChats.takeIf { it > 0 }?.let { if (it == 1) "la chat di testo" else "le $it chat di testo" },
    importedChats.takeIf { it > 0 }?.let { if (it == 1) "la chat importata" else "le $it chat importate" },
  ),
).ifEmpty { "tutto" }

private fun joinItalian(parts: List<String>): String = when (parts.size) {
  0 -> ""
  1 -> parts[0]
  2 -> "${parts[0]} e ${parts[1]}"
  else -> "${parts.dropLast(1).joinToString(", ")} e ${parts.last()}"
}

/**
 * Giro 3 · Il riepilogo della ricerca col campo chiuso: «Risultati per «Pescia»», quanti sono, e «Mostra tutto» che
 * svuota la domanda. Una card di vetro dell'engine come le altre della pagina, colori del tema.
 *
 * Giro 5:
 * - dal testo grande (130%, la soglia del cassetto, [LargeTextScale]) il tasto sta **sotto** il testo, cosi' la parola
 *   cercata si legge intera invece di finire sotto i puntini;
 * - con zero risultati [title] e' la frase sola «Nessun risultato per «x»» e [summary] e' null;
 * - il titolo e' un'intestazione per TalkBack; la regione viva legge [spoken] (anche la parola cercata);
 * - «Mostra tutto» ha un bersaglio di tocco di almeno 48 dp (`FluidButtonSize.Small` e' alto 40 dp).
 */
@Composable
private fun FromAppsSearchRecap(title: String, summary: String?, spoken: String, onShowAll: () -> Unit) {
  val stacked = LocalDensity.current.fontScale >= LargeTextScale
  val texts: @Composable () -> Unit = {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = if (stacked) 4 else 2,
        overflow = TextOverflow.Ellipsis,
        // Impilato, il titolo ha tutta la larghezza della card: la parola cercata non resta mai in una colonna stretta.
        modifier = (if (stacked) Modifier.fillMaxWidth() else Modifier).semantics {
          heading()
          // Senza la riga dei numeri, e' il titolo stesso la regione viva.
          if (summary == null) liveRegion = LiveRegionMode.Polite
        },
      )
      if (summary != null) {
        Text(
          text = summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = spoken
          },
        )
      }
    }
  }
  val showAll: @Composable () -> Unit = {
    Box(Modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
      FluidButton(
        text = "Mostra tutto",
        onClick = onShowAll,
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
        modifier = Modifier.testTag(FROM_APPS_SHOW_ALL_TAG),
      )
    }
  }
  FluidCard(glass = true, modifier = Modifier.testTag(FROM_APPS_SEARCH_SUMMARY_TAG)) {
    if (stacked) {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        texts()
        showAll()
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.weight(1f)) { texts() }
        showAll()
      }
    }
  }
}

/**
 * Ritocchi .6a · La riga dell'app in testa a una card trovata: l'icona dell'app ([AppIconGlyph], come nel gruppo) e il
 * suo nome. L'icona e' decorativa: il nome si legge accanto.
 */
@Composable
private fun FoundAppLine(group: FromAppsGroup, key: String) {
  Row(
    modifier = Modifier.fillMaxWidth().testTag(fromAppsFoundAppTag(key)),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.clearAndSetSemantics {}) { AppIconGlyph(group.icon, group.label) }
    Text(
      text = group.label,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * F12.pampai.4b · Una chat dei file in «Dalle app»: il nome del file, le domande, se la copia c'e' ancora, il segno
 * «Non fidata»; un tocco la apre in PampAI, «Elimina» la toglie (con la conferma). Testo semplice.
 */
@Composable
private fun FromAppsFileChatCard(
  chat: FromAppsFileChat,
  formattedDate: String,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
  /** Cercando: l'app da cui arriva (la riga in testa) e le parole trovate. */
  foundIn: FromAppsGroup? = null,
  found: FromAppsHitKey? = null,
) {
  FluidCard(glass = true, onClick = onOpen, modifier = Modifier.testTag("from-apps-chat-${chat.chatId}")) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (foundIn != null) FoundAppLine(foundIn, chat.chatId)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = formattedDate,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        if (chat.untrusted) {
          FluidStatusBadge(
            label = "Non fidata",
            tone = FluidTone.Warning,
            modifier = Modifier.testTag("from-apps-chat-untrusted-${chat.chatId}"),
          )
        }
      }
      // Cercando, il titolo con una parola trovata perde il grassetto, cosi' le parole trovate (in semibold, l'evidenza
      // dell'engine) si vedono, come nelle righe di FluidSearchResultRow. Senza evidenze resta in grassetto (giro 3).
      val nameMarks = remember(chat.fileName, found) { highlightsIn(listOf(chat.fileName), found?.title).single() }
      Text(
        text = highlighted(chat.fileName, nameMarks),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (nameMarks.isNotEmpty()) FontWeight.Normal else FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      // Il corpo della chat (i turni) nella card non c'e': cercando si mostra il pezzo trovato, con le parole in evidenza.
      val passage = remember(found) {
        found?.snippet?.takeIf { it.highlights.isNotEmpty() && it.text.isNotBlank() }?.let { snippet ->
          val (plain, marks) = plainWithMarks(snippet.text, snippet.highlights)
          FluidSearchSnippet(plain, marks)
        }
      }
      if (passage != null) {
        Text(
          text = passage.toAnnotatedString(fluidSearchHighlight()),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("from-apps-chat-passage-${chat.chatId}"),
        )
      }
      val questions = if (chat.questions == 1) "1 domanda" else "${chat.questions} domande"
      val metaLine = if (chat.isImported) {
        "Chat importata · $questions"
      } else if (chat.isText) {
        "Chat di testo · $questions"
      } else {
        val copy = when {
          chat.fileActive -> "Copia attiva"
          chat.fileExpired -> "Copia scaduta: la chat continua senza il file"
          else -> "Senza copia"
        }
        "$questions · $copy"
      }
      Text(
        text = metaLine,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        FluidButton(
          text = "Elimina",
          onClick = onDelete,
          style = FluidButtonStyle.Destructive,
          size = FluidButtonSize.Small,
          modifier = Modifier.testTag("from-apps-chat-delete-${chat.chatId}"),
        )
      }
    }
  }
}

@Composable
private fun FromAppsEntryCard(
  entry: AiAssistHistoryEntry,
  timeout: AssistTimeout?,
  appLabel: String,
  formattedDate: String,
  onOpenPage: (app: String, appName: String, uri: Uri) -> Unit,
  onDelete: () -> Unit,
  /** Cercando: l'app da cui arriva (la riga in testa) e le parole trovate. */
  foundIn: FromAppsGroup? = null,
  found: FromAppsHitKey? = null,
) {
  // K11 (Promessa 6): per voci untrusted == true omette sempre il pulsante "Apri in <app>".
  val safeUri = remember(entry.pageAddress, entry.app, entry.untrusted) {
    if (entry.untrusted) null else SafePageAddress.validate(entry.pageAddress, entry.app)
  }
  val isBackground = entry.origin == AiAssistOrigin.Background
  // Ritocchi .6a: cercando, le parole trovate nella domanda e nella risposta (il corpo dell'indice) e nel titolo.
  val bodyMarks = remember(entry.question, entry.answer, found) { highlightsIn(listOf(entry.question, entry.answer), found?.snippet) }
  // Il testo della risposta senza i segni del Markdown (`**`, `|---|`): qui e' testo semplice, e i segni non vogliono dire
  // niente per chi legge. Le parole trovate si cercano sul testo intero, come nell'indice, e si riportano su questo.
  val answer = remember(entry.answer, bodyMarks) { plainWithMarks(entry.answer, bodyMarks[1]) }
  val titleMarks = remember(entry.pageTitle, found) { highlightsIn(listOf(entry.pageTitle.orEmpty()), found?.title).single() }

  FluidCard(glass = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (foundIn != null) FoundAppLine(foundIn, entry.requestId)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = formattedDate,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        if (isBackground) {
          FluidStatusBadge(
            label = "In sottofondo",
            tone = FluidTone.Info,
            modifier = Modifier.testTag("from-apps-bg-${entry.requestId}"),
          )
        }
        // F12.pampai.4d (M-15): una domanda non fidata (una mail ricevuta) si riconosce anche nelle voci del protocollo 3,
        // come nelle chat dei file.
        if (entry.untrusted) {
          FluidStatusBadge(
            label = "Non fidata",
            tone = FluidTone.Warning,
            modifier = Modifier.testTag("from-apps-untrusted-${entry.requestId}"),
          )
        }
        Text(
          text = outcomeLabel(entry.outcome),
          style = MaterialTheme.typography.labelSmall,
          color = if (entry.outcome == AiAssistHistoryEntry.OutcomeDone) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.error
          },
        )
      }

      if (entry.outcome == AiAssistError.Timeout && timeout != null) {
        Text(
          text = timeout.description(),
          modifier = Modifier.fillMaxWidth(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (!entry.pageTitle.isNullOrBlank()) {
        Text(
          text = AnnotatedString("Pagina: ") + highlighted(entry.pageTitle.orEmpty(), titleMarks),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // Promessa 6 (untrustedContract): testo semplice puro, mai link cliccabili ne' immagini/anteprime remote. Le
      // evidenze della ricerca sono solo peso e colore (SpanStyle), mai link.
      // Cercando, la domanda con una parola trovata perde il grassetto, cosi' le parole trovate (in semibold) si vedono.
      // Senza evidenze (la parola era nella risposta o nel titolo) resta in grassetto (giro 3).
      Text(
        text = highlighted(entry.question, bodyMarks[0]),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (bodyMarks[0].isNotEmpty()) FontWeight.Normal else FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (answer.first.isNotBlank()) {
        Text(
          text = highlighted(answer.first, answer.second),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (entry.receipts.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          entry.receipts.forEach { receipt ->
            Text(
              text = "• ${receipt.line} (${receiptOutcomeLabel(receipt.outcome)})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(Modifier.height(2.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (safeUri != null) {
          FluidButton(
            text = "Apri in $appLabel",
            onClick = { onOpenPage(entry.app, appLabel, safeUri) },
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            modifier = Modifier.testTag("from-apps-open-${entry.requestId}"),
          )
        }
        Spacer(Modifier.weight(1f))
        FluidButton(
          text = "Elimina",
          onClick = onDelete,
          style = FluidButtonStyle.Destructive,
          size = FluidButtonSize.Small,
          modifier = Modifier.testTag("from-apps-delete-${entry.requestId}"),
        )
      }
    }
  }
}

private fun AssistTimeout.description(): String {
  val detail = when (step) {
    AssistTimeout.Step.ENTERED -> "Aria ha ricevuto la domanda"
    AssistTimeout.Step.PREPARING -> "Aria ha iniziato a preparare la domanda"
    AssistTimeout.Step.WAITING -> "Aria era in attesa dei primi dati"
    AssistTimeout.Step.REASONING -> "Aria stava ragionando"
    AssistTimeout.Step.RECEIVING -> "Aria ha iniziato a ricevere dati"
    AssistTimeout.Step.TOOL_STARTED -> "Aria ha richiesto l’uso di uno strumento"
    AssistTimeout.Step.TOOL_FINISHED -> "Aria ha concluso il passaggio con lo strumento"
    AssistTimeout.Step.WAITING_AFTER_TOOL -> "Dopo lo strumento, Aria era in attesa di altri dati"
  }
  val time = if (observedMillis < 1_000) "$observedMillis ms" else
    String.format(Locale.ITALIAN, "%.1f s", observedMillis / 1_000.0)
  return "$detail · Tempo misurato $time"
}

private fun outcomeLabel(outcome: String): String = when (outcome) {
  AiAssistHistoryEntry.OutcomeDone -> "Completata"
  "cancelled" -> "Annullata"
  AiAssistError.Timeout -> "Tempo scaduto"
  "limit_reached" -> "Limite raggiunto"
  "not_ready" -> "Non pronta"
  "not_authorized" -> "Non autorizzata"
  "consent_required" -> "Consenso richiesto"
  else -> "Non riuscita"
}

private fun receiptOutcomeLabel(outcome: String): String = when (outcome) {
  AiAssistReceipt.OutcomeDone -> "fatto"
  AiAssistReceipt.OutcomeUncertain -> "da verificare"
  AiAssistReceipt.OutcomeFailed -> "non riuscito"
  else -> outcome
}
