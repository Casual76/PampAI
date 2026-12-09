package dev.pampa.pampai.feature.assistant.assist

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.search.FluidSearchHit
import dev.antigravity.fluidengine.search.FluidSearchState
import dev.antigravity.fluidengine.search.rememberFluidSearchState
import dev.pampa.pampai.core.assistant.search.PampaiSearchAttributes
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidButtonRole
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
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
  // F12.pampai.6a: la ricerca nell'indice di «Dalle app» (null finche' l'indice non e' pronto).
  val searchIndex by viewModel.searchIndex.collectAsStateWithLifecycle()
  val search = rememberFluidSearchState(searchIndex)
  search.ClearQueryOnClose()
  val searchResults = search.results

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
    search = if (searchIndex != null) search.spec(prompt = "Cerca nelle app") else null,
    searchQuery = search.query,
    // I risultati valgono solo per la domanda di adesso (null: si sta ancora cercando); failure ha priorita'.
    searchHits = if (!search.searching && search.failure == null && searchResults.query == search.query) {
      searchResults.hits.mapNotNull(::fromAppsHitKey)
    } else {
      null
    },
    searchFailed = search.failure != null,
  )
}

/**
 * Collaudo Tab S9 (9/12): «Chiudi la ricerca» e il Back dell'engine chiudono solo il campo (`active = false`) e lasciano
 * il testo, cosi' la pagina restava filtrata («1 risultato», senza i gruppi). Quando il campo si chiude la domanda si
 * svuota e la pagina torna intera. Un campo che resta sempre aperto (`active` sempre falso) non cambia.
 */
@Composable
internal fun FluidSearchState.ClearQueryOnClose() {
  var wasOpen by remember(this) { mutableStateOf(active) }
  LaunchedEffect(this, active) {
    if (wasOpen && !active) query = ""
    wasOpen = active
  }
}

/** F12.pampai.6a · Un risultato della ricerca di «Dalle app»: il tipo e la chiave della voce (`requestId`) o della chat. */
internal data class FromAppsHitKey(val kind: String, val key: String)

/** La chiave di un risultato dell'indice: solo i tipi di «Dalle app» (una conversazione non c'e' in questo indice). */
internal fun fromAppsHitKey(hit: FluidSearchHit): FromAppsHitKey? = when (hit.kind) {
  PampaiSearchKinds.AssistHistory -> hit.attributes[PampaiSearchAttributes.RequestId]?.firstOrNull()?.let { FromAppsHitKey(hit.kind, it) }
  PampaiSearchKinds.AssistChat, PampaiSearchKinds.AssistImport ->
    hit.attributes[PampaiSearchAttributes.ChatId]?.firstOrNull()?.let { FromAppsHitKey(hit.kind, it) }
  else -> null
}

/** Il segno del riassunto della ricerca (quanti risultati, o nessuno). */
internal const val FROM_APPS_SEARCH_SUMMARY_TAG = "from-apps-search-summary"

/** Una voce o una chat trovata, con la sua app (per il nome nelle card). */
private sealed interface FromAppsFound {
  val group: FromAppsGroup

  data class Entry(override val group: FromAppsGroup, val entry: AiAssistHistoryEntry) : FromAppsFound
  data class Chat(override val group: FromAppsGroup, val chat: FromAppsFileChat) : FromAppsFound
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
  search: FluidSearchSpec? = null,
  /** Il testo cercato: vuoto, la pagina di sempre. */
  searchQuery: String = "",
  /** I risultati per [searchQuery], dal piu' pertinente; null mentre si cerca. */
  searchHits: List<FromAppsHitKey>? = null,
  /** Vero se l'indice di ricerca ha restituito un errore (NB5: mai mostrare «Nessun risultato» su un errore). */
  searchFailed: Boolean = false,
) {
  var selectedApp by rememberSaveable(initialApp) { mutableStateOf(initialApp) }
  var confirmDeleteApp by remember { mutableStateOf<FromAppsGroup?>(null) }
  var confirmClearAll by remember { mutableStateOf(false) }
  var confirmDeleteChat by remember { mutableStateOf<FromAppsFileChat?>(null) }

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
    val entries = groups.flatMap { g -> g.entries.map { it.requestId to FromAppsFound.Entry(g, it) } }.toMap()
    val chats = groups.flatMap { g -> g.chats.map { it.chatId to FromAppsFound.Chat(g, it) } }.toMap()
    searchHits.orEmpty().distinct().mapNotNull { key ->
      if (key.kind == PampaiSearchKinds.AssistHistory) entries[key.key] else chats[key.key]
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
          message = "${diagnostics.size} avvisi di scrittura recenti (${diagnostics.last()}).",
          tone = FluidTone.Warning,
          glass = true,
          modifier = Modifier.testTag(FROM_APPS_DIAGNOSTICS_TAG),
        )
      }
    }

    if (asked.isNotEmpty()) {
      // F12.pampai.6a: cercando, le card delle voci e delle chat trovate, nell'ordine della pertinenza.
      item(key = "search-summary") {
        val summary = when {
          searchFailed -> "Impossibile cercare adesso"
          searchHits == null -> "Cerco…"
          found.isEmpty() -> "Nessun risultato per «$asked»"
          found.size == 1 -> "1 risultato"
          else -> "${found.size} risultati"
        }
        Text(
          text = summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag(FROM_APPS_SEARCH_SUMMARY_TAG).semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
      items(
        items = found,
        key = { hit -> if (hit is FromAppsFound.Entry) "found-entry-${hit.entry.requestId}" else "found-chat-${(hit as FromAppsFound.Chat).chat.chatId}" },
      ) { hit ->
        when (hit) {
          is FromAppsFound.Chat -> FromAppsFileChatCard(
            chat = hit.chat,
            formattedDate = remember(hit.chat.lastAtMillis) { hit.chat.lastAtMillis?.let { dateFormatter.format(Date(it)) }.orEmpty() },
            onOpen = { onOpenChat(hit.chat.chatId) },
            onDelete = { confirmDeleteChat = hit.chat },
          )
          is FromAppsFound.Entry -> FromAppsEntryCard(
            entry = hit.entry,
            appLabel = hit.group.label,
            formattedDate = remember(hit.entry.atMillis) { dateFormatter.format(Date(hit.entry.atMillis)) },
            onOpenPage = onOpenPage,
            onDelete = { onDeleteEntry(hit.entry.requestId) },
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
          appLabel = group.label,
          formattedDate = remember(entry.atMillis) { dateFormatter.format(Date(entry.atMillis)) },
          onOpenPage = onOpenPage,
          onDelete = { onDeleteEntry(entry.requestId) },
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
 * F12.pampai.4b · Una chat dei file in «Dalle app»: il nome del file, le domande, se la copia c'e' ancora, il segno
 * «Non fidata»; un tocco la apre in PampAI, «Elimina» la toglie (con la conferma). Testo semplice.
 */
@Composable
private fun FromAppsFileChatCard(
  chat: FromAppsFileChat,
  formattedDate: String,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  FluidCard(glass = true, onClick = onOpen, modifier = Modifier.testTag("from-apps-chat-${chat.chatId}")) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
      Text(
        text = chat.fileName,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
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
          style = FluidButtonStyle.Plain,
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
  appLabel: String,
  formattedDate: String,
  onOpenPage: (app: String, appName: String, uri: Uri) -> Unit,
  onDelete: () -> Unit,
) {
  // K11 (Promessa 6): per voci untrusted == true omette sempre il pulsante "Apri in <app>".
  val safeUri = remember(entry.pageAddress, entry.app, entry.untrusted) {
    if (entry.untrusted) null else SafePageAddress.validate(entry.pageAddress, entry.app)
  }
  val isBackground = entry.origin == AiAssistOrigin.Background

  FluidCard(glass = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

      if (!entry.pageTitle.isNullOrBlank()) {
        Text(
          text = "Pagina: ${entry.pageTitle}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // Promessa 6 (untrustedContract): testo semplice puro, mai link cliccabili ne' immagini/anteprime remote.
      Text(
        text = entry.question,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (entry.answer.isNotBlank()) {
        Text(
          text = entry.answer,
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
          style = FluidButtonStyle.Plain,
          size = FluidButtonSize.Small,
          modifier = Modifier.testTag("from-apps-delete-${entry.requestId}"),
        )
      }
    }
  }
}

private fun outcomeLabel(outcome: String): String = when (outcome) {
  AiAssistHistoryEntry.OutcomeDone -> "Completata"
  "cancelled" -> "Annullata"
  "timeout" -> "Tempo scaduto"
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
