package dev.pampa.pampai.feature.assistant.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.search.FluidSearchSnippet
import dev.antigravity.fluidengine.search.fluidSearchHighlight
import dev.antigravity.fluidengine.search.toAnnotatedString
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidBadge
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarRow
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarSection
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.fluidClip
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidNotificationAvoidance
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.pampa.pampai.core.assistant.db.Conversation
import dev.pampa.pampai.core.assistant.db.SearchHit
import dev.pampa.pampai.feature.assistant.chat.SearchDestination
import dev.pampa.pampai.core.assistant.runtime.NewChat
import dev.pampa.pampai.core.assistant.runtime.unsentLoss
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Il cassetto delle conversazioni: quello che in una chat sta dietro l'hamburger.
 *
 * F12.pampai.6a (PA-11) · E' un [FluidDrawer] dell'engine, **sempre un cassetto** (anche sul tablet: la chat resta al
 * centro, la cronologia si apre quando serve e si richiude col gesto, toccando fuori o con Indietro; mai un pannello fisso
 * accanto). Composto alla radice ([dev.pampa.pampai.feature.assistant.PampaiRoot]) dopo le pagine e prima degli host
 * dei modali e delle notifiche, cosi' copre la chat e il menu di una riga gli sta sopra. Le righe sono quelle della barra
 * laterale dell'engine ([FluidSidebarSection], [FluidSidebarRow], a 48 dp perche' si toccano col dito).
 *
 * In testa, ferme: «Nuova chat» e la ricerca (`engine-search`, da 2 lettere, con gli errori di battitura). Nella lista:
 * le scorciatoie di Aria, poi le conversazioni fissate e quelle del giorno, o i passaggi trovati. In fondo, ferma:
 * «Impostazioni». Ogni scelta chiude il cassetto.
 */
@Composable
internal fun AriaDrawer(
  state: FluidDrawerState,
  backdrop: GlassBackdropState?,
  onOpenSettings: () -> Unit,
  onOpenUsage: () -> Unit,
  /**
   * Aprire e cominciare passano dalla chat, non da qui: e' la chat a tenere il plugin, "pensa piu'
   * a fondo" e la chat temporanea armata, e una conversazione aperta alle sue spalle se li portava
   * dietro (la chat nuova dal cassetto restava temporanea, il plugin di prima finiva su un'altra).
   */
  onOpen: (Long) -> Unit,
  onNewChat: () -> Unit,
  /** F12.pampai.20a · «La personalità di Aria» (al posto di «Il tuo profilo»). */
  onOpenPersonality: () -> Unit = {},
  onOpenMemoryPage: (() -> Unit)? = null,
  onOpenReminders: (() -> Unit)? = null,
  onOpenFromApps: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  /** Un risultato della ricerca: la chat si apre sul messaggio trovato. */
  onOpenHit: (SearchDestination) -> Unit,
  /**
   * Vero quando la home c'e' (e quindi il tasto che lo apre): solo allora si prende la cronologia (Room, il runtime),
   * come quando il cassetto stava nella home. Il cassetto resta composto comunque, chiuso.
   */
  enabled: Boolean = true,
) {
  val onScreen by remember(state) { derivedStateOf { state.isOnScreen } }
  // Il ViewModel della cronologia vive nell'Activity: preso una volta, resta lo stesso a ogni ritorno alla home.
  // NB4: un solo call-site di DrawerWorkspace, cosi' navigare fuori dalla home non distrugge lo stato/scroll del cassetto.
  val viewModel: HistoryViewModel? = if (enabled || onScreen) hiltViewModel() else null
  AriaHistoryContent(
    viewModel = viewModel, drawer = state, backdrop = backdrop, modifier = modifier,
    onOpen = onOpen, onOpenHit = onOpenHit, onNewChat = onNewChat, onSettings = onOpenSettings, onUsage = onOpenUsage,
    onPersonality = onOpenPersonality, onMemoryPage = onOpenMemoryPage, onReminders = onOpenReminders,
    onFromApps = onOpenFromApps,
  )
}

/** Stessa cronologia, azioni e conferme. Solo il tablet mantiene il cassetto. */
@Composable
internal fun AriaHistoryContent(
  viewModel: HistoryViewModel?,
  onOpen: (Long) -> Unit,
  onNewChat: () -> Unit,
  onSettings: () -> Unit,
  onUsage: () -> Unit,
  onPersonality: () -> Unit,
  onMemoryPage: (() -> Unit)?,
  onReminders: (() -> Unit)?,
  onFromApps: (() -> Unit)?,
  modifier: Modifier = Modifier,
  drawer: FluidDrawerState? = null,
  backdrop: GlassBackdropState? = null,
  onBack: (() -> Unit)? = null,
  onOpenHit: (SearchDestination) -> Unit = { onOpen(it.conversationId) },
) {
  val locked = dev.pampa.pampai.feature.assistant.chat.rememberLocked()
  val rows = if (viewModel != null && !locked) viewModel.rows.collectAsStateWithLifecycle().value else ChatRows()
  val items = rows.saved
  val unread = if (viewModel != null) viewModel.unread.collectAsStateWithLifecycle().value else emptySet()
  val active: Long? = if (viewModel != null) viewModel.activeConversationId.collectAsStateWithLifecycle().value else null
  val query: String = if (viewModel != null) viewModel.query.collectAsStateWithLifecycle().value else ""
  val search: HistorySearch = if (viewModel != null) viewModel.results.collectAsStateWithLifecycle().value else HistorySearch()
  val unlisted = if (viewModel != null && !locked) viewModel.unlisted.collectAsStateWithLifecycle().value else emptyList()
  val unsent: Int = if (viewModel != null) viewModel.unsent.collectAsStateWithLifecycle().value else 0
  val results = remember(search, items, unlisted) { search.forExistingChats(items, unlisted) }
  var renaming by remember { mutableStateOf<Conversation?>(null) }
  // Titolo, testo e azione della conferma.
  var deleting by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
  var deletingAll by remember { mutableStateOf(false) }
  // Chi esce di qui ha scelto altro: un risultato che si sta ancora aprendo si lascia perdere.
  val closing: (() -> Unit) -> () -> Unit = { action -> { viewModel?.cancelOpening(); drawer?.close(); action() } }
  DisposableEffect(viewModel) { onDispose { viewModel?.cancelOpening() } }
  val rowActions = if (viewModel != null) {
    DrawerRowActions(
      unread = unread,
      open = { id -> drawer?.close(); onOpen(id) },
      rename = { renaming = it },
      delete = { deleting = Triple("Eliminare la conversazione?", "\"${it.title}\" sparisce con tutti i suoi messaggi e allegati.") { viewModel.delete(it.id) } },
      deleteUnsent = { deleting = Triple("Eliminare la domanda?", "\"${it.title}\" sparisce con i suoi allegati.") { viewModel.deleteUnsent(it) } },
      pin = { viewModel.pin(it.id, !it.pinned) },
      openHit = { hit -> drawer?.close(); viewModel.openHit(hit, onOpenHit) },
      deleteAll = { deletingAll = true },
      retrySearch = viewModel::retrySearch,
      deleteFound = { hit ->
        deleting = Triple("Eliminare la conversazione?", "\"${hit.conversationTitle}\" sparisce con tutti i suoi messaggi e allegati.") { viewModel.delete(hit.conversationId) }
      },
      showMore = viewModel::showMore,
    )
  } else {
    null
  }

  val phone = drawer == null
  val cards = phone && historyInTwoColumns(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale)
  val content: LazyListScope.() -> Unit = {
    if (rowActions != null && !locked) {
      drawerHistory(items, active, query, results, rowActions, cards = cards, showDeleteAll = !phone, pending = rows.pending, unlisted = unlisted.size)
    }
  }
  if (drawer != null) {
    DrawerWorkspace(
      query = query, onQuery = { viewModel?.setQuery(it) },
      onNewChat = closing(onNewChat), onSettings = closing(onSettings),
      onPersonality = closing(onPersonality), onMemoryPage = onMemoryPage?.let(closing),
      onReminders = onReminders?.let(closing), onFromApps = onFromApps?.let(closing),
      onUsage = closing(onUsage), state = drawer, backdrop = backdrop, modifier = modifier,
      history = content,
    )
  } else {
    PhoneHistoryPage(
      query = query, onQuery = { viewModel?.setQuery(it) }, onBack = closing(requireNotNull(onBack)),
      onNewChat = closing(onNewChat),
      menu = {
        buildList {
          onFromApps?.let { add(FluidContextAction("Dalle app", Icons.Rounded.Apps, onClick = closing(it))) }
          add(FluidContextAction(PERSONALITY_LABEL, Icons.Rounded.Face, onClick = closing(onPersonality)))
          onMemoryPage?.let { add(FluidContextAction("Cosa ricordo di te", Icons.Rounded.Psychology, onClick = closing(it))) }
          onReminders?.let { add(FluidContextAction("Promemoria", Icons.Rounded.NotificationsActive, onClick = closing(it))) }
          add(FluidContextAction("Consumi", Icons.Rounded.Insights, onClick = closing(onUsage)))
          add(FluidContextAction("Impostazioni", Icons.Rounded.Settings, onClick = closing(onSettings)))
          if (query.isBlank() && (items.isNotEmpty() || unlisted.isNotEmpty()) && rowActions != null) {
            add(FluidContextAction("Elimina tutte le conversazioni", Icons.Rounded.DeleteSweep,
              destructive = true, startsSection = true, onClick = rowActions.deleteAll))
          }
        }
      },
      history = content,
    )
  }

  if (viewModel == null || locked) return

  renaming?.let { conversation ->
    FluidPromptAlert(
      title = "Rinomina",
      onDismissRequest = { renaming = null },
      onConfirm = { title ->
        // Il testo arriva gia' ripulito (`trim`) e non vuoto (`validate`).
        viewModel.rename(conversation.id, title.take(80))
        renaming = null
      },
      initialValue = conversation.title,
      placeholder = "Titolo della conversazione",
    )
  }
  deleting?.let { (title, message, delete) ->
    FluidAlert(
      onDismissRequest = { deleting = null },
      title = title,
      message = message,
      actions = listOf(
        FluidAlertAction("Annulla", { deleting = null }),
        FluidAlertAction("Elimina", {
          delete()
          deleting = null
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
  if (deletingAll) {
    FluidAlert(
      onDismissRequest = { deletingAll = false },
      title = "Eliminare tutto?",
      message = deleteAllMessage(items.size, unlisted.size, unsent),
      actions = listOf(
        FluidAlertAction("Annulla", { deletingAll = false }),
        FluidAlertAction("Elimina tutto", {
          viewModel.deleteAll()
          deletingAll = false
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
}

/**
 * Le due colonne di schede solo dove una parola lunga ci sta intera: col testo ingrandito o su un telefono stretto, una riga
 * per conversazione. A 360 dp ogni scheda ha 129 dp per il titolo, che bastano fino al testo di serie.
 */
internal fun historyInTwoColumns(widthDp: Int, fontScale: Float): Boolean =
  widthDp >= 350 && (widthDp - HistoryTileChromeDp) / 2f >= HistoryTileTextDp * fontScale.coerceAtLeast(1f)

/** I bordi della pagina e della riga, lo spazio fra le schede e i loro margini. */
private const val HistoryTileChromeDp = 102

/** La larghezza che serve a una parola di quattordici lettere col testo di serie. */
private const val HistoryTileTextDp = 124f

/**
 * La domanda di «Elimina tutte le conversazioni». [listed] sono quelle in elenco, [commands] quelle di soli comandi rapidi, che
 * in elenco non ci sono ma se ne vanno anche loro, [unsent] le domande in coda o non inviate di qualunque chat.
 */
internal fun deleteAllMessage(listed: Int, commands: Int = 0, unsent: Int = 0): String {
  val all = listed + commands
  if (all == 0 && unsent > 0) return unsentLoss(unsent, alone = true) + "Non si può annullare."
  val which = when {
    all == 1 && commands == 1 -> "L'unica conversazione che hai, di soli comandi rapidi e quindi fuori dall'elenco"
    all == 1 -> "L'unica conversazione che hai"
    commands == 0 -> "Tutte le $all conversazioni"
    listed == 0 -> "Tutte le $all conversazioni, di soli comandi rapidi e quindi fuori dall'elenco"
    commands == 1 -> "Tutte le $all conversazioni, compresa 1 di soli comandi rapidi che non è in elenco"
    else -> "Tutte le $all conversazioni, comprese $commands di soli comandi rapidi che non sono in elenco"
  }
  return "$which, con messaggi e allegati. ${unsentLoss(unsent)}Non si può annullare."
}

/** Cosa si puo' fare con una riga: aprirla, le voci del suo menu, un passaggio trovato, «elimina tutte». */
internal class DrawerRowActions(
  val open: (Long) -> Unit,
  val rename: (Conversation) -> Unit,
  val delete: (Conversation) -> Unit,
  val pin: (Conversation) -> Unit,
  val openHit: (SearchHit) -> Unit = {},
  val deleteAll: () -> Unit = {},
  val unread: Set<Long> = emptySet(),
  val deleteUnsent: (NewChat) -> Unit = {},
  /** «Riprova» sotto una ricerca non riuscita. */
  val retrySearch: () -> Unit = {},
  /** «Elimina» su una conversazione trovata cercando: può non essere in elenco. */
  val deleteFound: (SearchHit) -> Unit = {},
  /** «Mostra altri» in fondo ai passaggi trovati. */
  val showMore: () -> Unit = {},
)

/** I segni del cassetto per le prove. */
internal object DrawerTags {
  const val Search = "aria-drawer-search"
  const val NewChat = "aria-drawer-new-chat"
  const val HitsFor = "aria-drawer-hits-for"
  const val SearchFailed = "aria-drawer-search-failed"
  const val ShowMore = "aria-drawer-show-more"
  fun conversation(id: Long) = "aria-drawer-conversation-$id"
  fun hit(messageId: Long) = "aria-drawer-hit-$messageId"
  fun hitTitle(conversationId: Long) = "aria-drawer-hit-title-$conversationId"
  /** F12.pampai.6b2-bis (§ 6.8) · Il segno del ramo di una conversazione (riga, scheda, titolo di un risultato). */
  fun branch(conversationId: Long) = "aria-drawer-branch-$conversationId"
}

/**
 * F12.pampai.6b2-bis (§ 6.8, D-2) · Il segno del ramo di una chat nata con «Nuova chat da qui», piccolo: sulle righe del
 * cassetto sta in `trailing` (le righe delle chat non hanno icona, cosi' il testo delle altre non si sposta). Si legge dalla
 * lista che il cassetto ha gia' (`forkedFromTitle`): nessuna query per riga. La stessa icona della voce del menu (`FluidIcons`
 * non ne ha una: nota per l'engine).
 */
@Composable
internal fun BranchMark(conversationId: Long, forkedFromTitle: String) {
  Icon(
    Icons.AutoMirrored.Rounded.CallSplit,
    contentDescription = "Continuata da «${dev.pampa.pampai.core.assistant.db.ForkOrigin(null, forkedFromTitle).shownTitle}»",
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.size(16.dp).testTag(DrawerTags.branch(conversationId)),
  )
}

/**
 * Giro 3 (N-I) · Un figlio che non conta in altezza: misurato per intero e disegnato centrato sulla riga, ma per la riga e'
 * alto zero. Il segno del ramo accanto alla data della scheda non la fa piu' alta di quella delle altre schede.
 */
private fun Modifier.withoutHeight(): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
  layout(placeable.width, 0) { placeable.place(0, -placeable.height / 2) }
}

/** Da quante lettere la ricerca cerca (engine-search trova gli inizi di parola: «ri» trova «riunione»). */
internal const val DrawerSearchMinChars = 2

/**
 * Il pannello: [FluidDrawer] con la testa e il piede fermi. Cercando cambia solo la lista: «Nuova chat», il campo e
 * «Impostazioni» restano dove sono, le scorciatoie di Aria lasciano il posto ai risultati e tornano a ricerca vuota (scelta di
 * Alessio, 23/12: sul Tab S9 in orizzontale i risultati nascevano sotto la tastiera). La lista riparte dalla cima a ogni parola.
 */
@Composable
internal fun DrawerWorkspace(
  query: String,
  onQuery: (String) -> Unit,
  onNewChat: () -> Unit,
  onSettings: () -> Unit,
  onPersonality: () -> Unit,
  onMemoryPage: (() -> Unit)? = null,
  onReminders: (() -> Unit)? = null,
  onFromApps: (() -> Unit)? = null,
  onUsage: (() -> Unit)? = null,
  state: FluidDrawerState = rememberFluidDrawerState(initiallyOpen = true),
  backdrop: GlassBackdropState? = null,
  modifier: Modifier = Modifier,
  history: LazyListScope.() -> Unit,
) {
  val asked = query.trim().takeIf { it.length >= DrawerSearchMinChars }
  val listState = rememberLazyListState()
  // Anche dopo una rotazione: si torna in cima solo se la parola è cambiata, non a ogni composizione nuova.
  var shown by rememberSaveable { mutableStateOf(asked) }
  LaunchedEffect(asked) {
    if (shown != asked) {
      shown = asked
      listState.scrollToItem(0)
    }
  }
  FluidDrawer(
    state = state,
    listState = listState,
    backdrop = backdrop,
    modifier = modifier,
    // PA-11 e docs/aria-adaptive-layout.md: 360 dp al piu', e mai oltre l'85% della finestra (il tetto dell'engine).
    width = DrawerWidth,
    paneTitle = "Conversazioni",
    header = {
      // R38 (P-55): la testa di FluidDrawer usa lo stesso margine orizzontale della lista (8 dp), senza bleed artificiale.
      FluidSidebarRow(
        label = "Nuova chat",
        selected = false,
        onClick = onNewChat,
        icon = Icons.Rounded.Add,
        minHeight = FluidSidebarDefaults.ComfortableRowHeight,
        modifier = Modifier.testTag(DrawerTags.NewChat),
      )
      FluidTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = HistorySearchPrompt,
        // E-392: il campo dell'engine 4.0.1 chiude l'app se gli resta meno della sua altezza minima (telefono girato, tastiera e testo
        // al 200 %). Qui si misura sempre per intero; quello che non ci sta esce sotto. Si toglie con l'engine 4.1.0.
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(DrawerTags.Search).wrapContentHeight(Alignment.Top, unbounded = true),
      )
    },
    footer = {
      FluidSidebarRow(
        label = "Impostazioni",
        selected = false,
        onClick = onSettings,
        icon = Icons.Rounded.Settings,
        minHeight = FluidSidebarDefaults.ComfortableRowHeight,
        // Un avviso in basso si posa sopra «Impostazioni», non addosso.
        modifier = Modifier.fluidNotificationAvoidance(),
      )
    },
  ) {
    if (asked == null) {
      item(key = "aria-section") { FluidSidebarSection(title = "Aria") }
      if (onFromApps != null) item(key = "nav-from-apps") { NavRow(Icons.Rounded.Apps, "Dalle app", onFromApps) }
      item(key = "nav-personality") { NavRow(Icons.Rounded.Face, PERSONALITY_LABEL, onPersonality) }
      if (onMemoryPage != null) item(key = "nav-memory") { NavRow(Icons.Rounded.Psychology, "Cosa ricordo di te", onMemoryPage) }
      if (onReminders != null) item(key = "nav-reminders") { NavRow(Icons.Rounded.NotificationsActive, "Promemoria", onReminders) }
      if (onUsage != null) item(key = "nav-usage") { NavRow(Icons.Rounded.Insights, "Consumi", onUsage) }
    }
    history()
  }
}

/** F12.pampai.20a · La scorciatoia del cassetto e del menu della cronologia (al posto di «Il tuo profilo»). */
internal const val PERSONALITY_LABEL = "La personalità di Aria"

/** La larghezza del cassetto: quella di prima (docs/aria-adaptive-layout.md), anche sul tablet. */
internal val DrawerWidth = 360.dp

@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  FluidSidebarRow(
    label = label,
    selected = false,
    onClick = onClick,
    icon = icon,
    minHeight = FluidSidebarDefaults.ComfortableRowHeight,
  )
}

/**
 * La lista sotto le scorciatoie: con almeno [DrawerSearchMinChars] lettere nel campo i passaggi trovati (raggruppati per
 * conversazione, la conversazione come titolo della sezione), se no le fissate, i giorni e «Elimina tutte». [unlisted]: quante
 * conversazioni di soli comandi rapidi ci sono fuori dall'elenco.
 */
internal fun LazyListScope.drawerHistory(
  items: List<Conversation>,
  active: Long?,
  query: String,
  results: HistorySearch,
  actions: DrawerRowActions,
  cards: Boolean = false,
  showDeleteAll: Boolean = true,
  pending: List<NewChat> = emptyList(),
  unlisted: Int = 0,
) {
  val asked = query.trim()
  val drafts = pending.filter { asked.length < DrawerSearchMinChars || it.title.contains(asked, ignoreCase = true) }
  if (drafts.isNotEmpty()) item(key = "new-h") { FluidSidebarSection(title = "In attesa") }
  drafts.forEach { draft ->
    item(key = "new-${draft.key}") { NewChatRow(draft, active, actions.open, actions.deleteUnsent) }
  }
  if (asked.length >= DrawerSearchMinChars) {
    // Fra una lettera e l'altra restano i risultati di prima, e la riga in cima dice sempre di quale parola sono: cambia
    // insieme a loro, mai prima. Una riga di sotto apre la conversazione che c'e' scritta.
    val current = results.query == asked
    val hits = results.hits
    when {
      current && results.failed -> item(key = "hits-failed") { SearchFailedNote(actions.retrySearch) }
      hits.isNotEmpty() -> item(key = "hits-for") {
        DrawerNote("Risultati per «${results.query}»", Modifier.testTag(DrawerTags.HitsFor))
      }
      !current -> item(key = "hits-none") { DrawerNote("Cerco «$asked»…") }
      // Le chat in vista possono essere state eliminate tutte: con altri passaggi da mostrare, non è «niente».
      drafts.isEmpty() && !results.more -> item(key = "hits-none") { DrawerNote("Niente per «$asked»") }
    }
    // Un gruppo per conversazione, nell'ordine del primo passaggio trovato.
    hits.groupBy { it.conversationId }.forEach { (conversationId, found) ->
      // Collaudo Tab S9 (9/12): il titolo era un'intestazione di sezione e toccarlo non faceva niente. Ora e' una riga
      // che apre la conversazione com'e' (il ramo attivo); i passaggi sotto aprono il ramo che li contiene.
      item(key = "hits-h-$conversationId") {
        val first = found.first()
        val menu = { listOf(FluidContextAction("Elimina", Icons.Rounded.Delete, destructive = true) { actions.deleteFound(first) }) }
        FluidSidebarRow(
          label = first.conversationTitle,
          selected = false,
          onClick = { actions.open(conversationId) },
          detail = if (found.size > 1) found.size.toString() else null,
          // .6b2-bis (§ 6.8) · Il segno del ramo anche nei risultati, da `SearchHit`.
          trailing = {
            if (conversationId in actions.unread) UnreadDot()
            first.forkedFromTitle?.let { BranchMark(conversationId, it) }
            RowMenuButton(menu)
          },
          contextActions = menu,
          // Giro 3: 48 dp come le altre righe toccabili del cassetto.
          minHeight = FluidSidebarDefaults.ComfortableRowHeight,
          modifier = Modifier.testTag(DrawerTags.hitTitle(conversationId)).opensChat()
            .semantics { customActions = listOf(CustomAccessibilityAction("Elimina") { actions.deleteFound(first); true }) },
        )
      }
      // La chiave e' il messaggio: conversazione e ora potevano ripetersi.
      found.forEach { hit ->
        item(key = "hit-${hit.messageId}") {
          // Prima il ramo che contiene il passaggio diventa quello mostrato, poi si apre.
          DrawerHitRow(hit = hit, onClick = { actions.openHit(hit) }, modifier = Modifier.testTag(DrawerTags.hit(hit.messageId)))
        }
      }
    }
    if (current && results.more) item(key = "hits-more") {
      FluidButton(
        text = "Mostra altri",
        onClick = actions.showMore,
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp).testTag(DrawerTags.ShowMore),
      )
    }
    return
  }
  val zone = ZoneId.systemDefault()
  val today = LocalDate.now(zone)
  val pinned = items.filter { it.pinned }
  if (cards) {
    // Solo i titoli già disponibili nella cronologia. Non leggiamo né duplichiamo i corpi dei messaggi.
    val ordered = pinned + items.filterNot { it.pinned }
    items((ordered.size + 1) / 2, key = { index -> "pair-${ordered[2 * index].id}" }) { index ->
      Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(2) { column ->
          val conversation = ordered.getOrNull(index * 2 + column)
          if (conversation == null) Spacer(Modifier.weight(1f))
          else androidx.compose.runtime.key(conversation.id) {
            val day = Instant.ofEpochMilli(conversation.updatedAtMillis).atZone(zone).toLocalDate()
            val date = when (day) {
              today -> "Oggi"
              today.minusDays(1) -> "Ieri"
              else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(conversation.updatedAtMillis))
            }
            ConversationTile(conversation, date, conversation.id == active, actions, Modifier.weight(1f))
          }
        }
      }
    }
  } else {
    val grouped = items.filterNot { it.pinned }.groupBy { Instant.ofEpochMilli(it.updatedAtMillis).atZone(zone).toLocalDate() }
    if (pinned.isNotEmpty()) {
      item(key = "pin-h") { FluidSidebarSection(title = "Fissate") }
      pinned.forEach { conversation ->
        item(key = "pin-${conversation.id}") { ConversationRow(conversation, active, actions) }
      }
    }
    grouped.forEach { (day, conversations) ->
      item(key = "h-$day") {
        FluidSidebarSection(
          title = when (day) {
            today -> "Oggi"
            today.minusDays(1) -> "Ieri"
            else -> DateFormat.getDateInstance(DateFormat.LONG).format(Date(conversations.first().updatedAtMillis))
          },
        )
      }
      conversations.forEach { conversation ->
        item(key = "c-${conversation.id}") { ConversationRow(conversation, active, actions) }
      }
    }
  }
  if (items.isEmpty() && drafts.isEmpty()) {
    item(key = "empty") {
      DrawerNote("Le conversazioni che farai restano qui." + if (unlisted > 0) " I comandi rapidi non sono in elenco: si trovano con la ricerca." else "")
    }
  }
  if (showDeleteAll && (items.isNotEmpty() || drafts.isNotEmpty() || unlisted > 0)) {
    item(key = "delete-all") {
      FluidSidebarRow(
        label = "Elimina tutte le conversazioni",
        selected = false,
        onClick = actions.deleteAll,
        icon = Icons.Rounded.DeleteSweep,
        tint = MaterialTheme.colorScheme.error,
        minHeight = FluidSidebarDefaults.ComfortableRowHeight,
        modifier = Modifier.padding(top = 12.dp),
      )
    }
  }
}

/**
 * Il pezzo trovato fra i «…», con gli intervalli di `engine-search` spostati di uno (il «…» davanti), per
 * `FluidSearchSnippet.toAnnotatedString`.
 */
internal fun drawerHitSnippet(hit: SearchHit): FluidSearchSnippet {
  val text = "…${hit.snippet}…"
  val ranges = hit.snippetHighlights
    .map { (it.first + 1)..(it.last + 1) }
    .filter { it.first >= 1 && it.last <= hit.snippet.length }
  return FluidSearchSnippet(text, ranges)
}

/**
 * Ritocchi .6a (collaudo Tab S9) · Un passaggio trovato, sotto il titolo della sua conversazione: rientrato come una
 * riga di livello 1 della barra laterale, piu' piccolo, e le parole trovate con l'evidenza di `engine-search`
 * ([fluidSearchHighlight], come `FluidSearchResultRow`). `FluidSidebarRow` scrive solo testo semplice: per questo la
 * riga e' qui, con le misure di quella dell'engine (48 dp, 12 + 16 dp a sinistra, angoli `FluidRadius.Control`).
 *
 * Giro 3, come `FluidSidebarRow`:
 * - due righe al testo di serie, **tre** col testo grande (dal 130%, la soglia dell'engine `fluidSidebarWrapLines`);
 * - l'inchiostro `onSurface` **pieno**, lo stesso del testo principale di `FluidSidebarRow`: con l'alfa 0,85 sul vetro
 *   faceva circa 3,8:1, sotto i 4,5:1 che l'engine promette (e il grigio del tema scendeva a ~2,2:1);
 * - TalkBack la annuncia come un tasto (`Role.Button`): apre una conversazione, non e' una scheda di un gruppo.
 */
/**
 * Riga di un passaggio cercato nel cassetto. Valutata anche l'adozione di `FluidSidebarRow(AnnotatedString)` (R38 · P-57,
 * `FluidSidebar.kt:475-495`), ma l'overload dell'engine limita il testo a 1 riga sotto il 130 % e usa `bodyLarge`, mentre
 * qui gli snippet cercati richiedono 2 righe (3 a >= 130 %) in `bodyMedium` per restare leggibili e subordinati ai titoli.
 */
@Composable
private fun DrawerHitRow(hit: SearchHit, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val shape = ContinuousCornerShape(FluidRadius.Control)
  val text = drawerHitSnippet(hit).toAnnotatedString(fluidSearchHighlight())
  Box(
    modifier = modifier
      .fillMaxWidth()
      .fluidClip(shape)
      .fluidPressable(onClick = onClick, pressedScale = 0.98f, role = Role.Button)
      .heightIn(min = FluidSidebarDefaults.ComfortableRowHeight)
      .padding(start = 12.dp + FluidSidebarDefaults.IndentPerLevel, end = 12.dp, top = 8.dp, bottom = 8.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = drawerHitLines(LocalDensity.current.fontScale),
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * Le righe di un passaggio trovato alla scala del testo [fontScale]: due, tre col testo grande. La soglia e' quella di
 * `FluidSidebarRow` (`FluidSidebarLargeTextScale` = 1,3 in `FluidWordFit.kt`, `internal`).
 */
internal fun drawerHitLines(fontScale: Float): Int = if (fontScale >= LargeTextScale) 3 else 2

/**
 * La soglia del testo grande dell'engine (`FluidSidebarLargeTextScale` = 1,3 in `FluidWordFit.kt`, `internal`): dal 130% le
 * righe del cassetto vanno a capo e il riepilogo di «Dalle app» mette il tasto sotto il testo.
 */
internal const val LargeTextScale = 1.3f

/** La ricerca non e' riuscita: lo dice, e si riprova da qui. */
@Composable
private fun SearchFailedNote(onRetry: () -> Unit) {
  Column(Modifier.fillMaxWidth().testTag(DrawerTags.SearchFailed)) {
    DrawerNote("Non sono riuscita a cercare. Le tue conversazioni ci sono ancora.")
    FluidButton(
      text = "Riprova",
      onClick = onRetry,
      style = FluidButtonStyle.Tinted,
      size = FluidButtonSize.Small,
      modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
    )
  }
}

@Composable
private fun DrawerNote(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.padding(horizontal = 12.dp, vertical = 14.dp),
  )
}

/** `FluidSidebarRow` si annuncia come una scheda di un gruppo: una riga che apre una chat e' un tasto. */
private fun Modifier.opensChat(): Modifier = semantics { role = Role.Button }

@Composable
private fun ConversationRow(conversation: Conversation, active: Long?, actions: DrawerRowActions) {
  val menuActions = { conversationActions(conversation, actions) }
  FluidSidebarRow(
    label = conversation.title,
    selected = conversation.id == active,
    onClick = { actions.open(conversation.id) },
    minHeight = FluidSidebarDefaults.ComfortableRowHeight,
    modifier = Modifier
      .testTag(DrawerTags.conversation(conversation.id))
      .opensChat()
      .semantics { customActions = conversationAccessibility(conversation, actions) },
    trailing = {
      // .6b2-bis (§ 6.8) · Il segno del ramo prima di «…».
      if (conversation.id in actions.unread) UnreadDot()
      conversation.forkedFromTitle?.let { title -> BranchMark(conversation.id, title) }
      RowMenuButton(menuActions)
    },
    contextActions = menuActions,
  )
}

/** Il tasto «…» apre lo stesso menu ancorato a se': la pressione lunga sulla riga lo apre sulla riga. */
@Composable
private fun RowMenuButton(actions: () -> List<FluidContextAction>) {
  val menu = rememberFluidContextMenu(actions = actions)
  Box(
    Modifier.size(48.dp).fluidContextMenuAnchor(menu)
      .fluidPressable(onClick = { menu.open() }, role = Role.Button, haptic = null, grip = FluidPressGrip.YieldsToScroll),
    contentAlignment = Alignment.Center,
  ) {
    Icon(Icons.Rounded.MoreHoriz, contentDescription = "Altre azioni", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
  }
}

private fun conversationActions(conversation: Conversation, actions: DrawerRowActions) = listOf(
  FluidContextAction(if (conversation.pinned) "Togli dalle fissate" else "Fissa in alto", Icons.Rounded.PushPin) { actions.pin(conversation) },
  FluidContextAction("Rinomina", Icons.Rounded.Edit) { actions.rename(conversation) },
  // Dalla 3.0 il pannello dei menu e' uno solo: non serve tenere il conto di quello aperto.
  FluidContextAction("Elimina", Icons.Rounded.Delete, destructive = true, startsSection = true) { actions.delete(conversation) },
)

private fun conversationAccessibility(conversation: Conversation, actions: DrawerRowActions) = listOf(
  CustomAccessibilityAction(if (conversation.pinned) "Togli dalle fissate" else "Fissa in alto") { actions.pin(conversation); true },
  CustomAccessibilityAction("Rinomina") { actions.rename(conversation); true },
  CustomAccessibilityAction("Elimina") { actions.delete(conversation); true },
)

@Composable
private fun ConversationTile(
  conversation: Conversation,
  date: String,
  active: Boolean,
  actions: DrawerRowActions,
  modifier: Modifier,
) {
  val menu = rememberFluidContextMenu(actions = { conversationActions(conversation, actions) })
  val colors = MaterialTheme.colorScheme
  Column(
    modifier.heightIn(min = 116.dp)
      .background(if (active) colors.surfaceContainerHighest else colors.surface, ContinuousCornerShape(FluidRadius.Card))
      .testTag(DrawerTags.conversation(conversation.id))
      .fluidContextMenuAnchor(menu)
      .fluidPressable(onClick = { actions.open(conversation.id) }, onLongClick = { menu.open() },
        grip = FluidPressGrip.YieldsToScroll, role = Role.Button, haptic = null)
      .semantics(mergeDescendants = true) {
        selected = active
        customActions = conversationAccessibility(conversation, actions)
      }
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      if (conversation.id in actions.unread) UnreadDot()
      Text(if (conversation.pinned) "Fissata" else date, style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
      // .6b2-bis (§ 6.8) · Il segno del ramo accanto alla data, non sopra il titolo. Giro 3 (N-I): senza alzare la riga della
      // data (16 dp contro la riga piu' bassa di `labelSmall`), cosi' il titolo della scheda non scende rispetto alle altre.
      conversation.forkedFromTitle?.let { title -> Box(Modifier.withoutHeight()) { BranchMark(conversation.id, title) } }
    }
    Text(conversation.title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
      maxLines = 5, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun UnreadDot() {
  FluidBadge(count = null, contentDescription = "Nuova risposta")
}

@Composable
private fun NewChatRow(chat: NewChat, active: Long?, open: (Long) -> Unit, delete: ((NewChat) -> Unit)? = null) {
  // Si elimina solo una domanda non inviata: una in coda si toglie dalla sua chat, con la X.
  val remove = delete?.takeIf { chat.failed }?.let { { it(chat) } }
  val menu = remove?.let { { listOf(FluidContextAction("Elimina", Icons.Rounded.Delete, destructive = true, onClick = it)) } }
  FluidSidebarRow(
    label = chat.title,
    detail = when {
      chat.failed -> "Non inviata"
      chat.running -> null
      else -> "In coda"
    },
    selected = chat.key == active,
    onClick = { open(chat.key) },
    minHeight = FluidSidebarDefaults.ComfortableRowHeight,
    modifier = Modifier.testTag(DrawerTags.conversation(chat.key))
      .opensChat()
      .semantics { remove?.let { customActions = listOf(CustomAccessibilityAction("Elimina") { it(); true }) } },
    trailing = menu?.let { { RowMenuButton(it) } },
    contextActions = menu,
  )
}

@Composable
internal fun RecentChats(rows: ChatRows, unread: Set<Long>, open: (Long) -> Unit, all: () -> Unit) {
  val date = remember { DateFormat.getDateInstance(DateFormat.SHORT, java.util.Locale.ITALIAN) }
  Column(Modifier.fillMaxWidth()) {
    FluidSidebarSection(title = "Chat recenti")
    rows.pending.forEach { chat -> NewChatRow(chat, null, open) }
    rows.saved.forEach { chat ->
      FluidSidebarRow(
        label = chat.title,
        selected = false,
        onClick = { open(chat.id) },
        icon = if (chat.pinned) Icons.Rounded.PushPin else null,
        detail = date.format(Date(chat.updatedAtMillis)),
        trailing = if (chat.id in unread) ({ UnreadDot() }) else null,
        minHeight = FluidSidebarDefaults.ComfortableRowHeight,
        modifier = Modifier.opensChat(),
      )
    }
    FluidSidebarRow(label = "Tutte le chat", selected = false, onClick = all, modifier = Modifier.opensChat(),
      minHeight = FluidSidebarDefaults.ComfortableRowHeight)
  }
}
