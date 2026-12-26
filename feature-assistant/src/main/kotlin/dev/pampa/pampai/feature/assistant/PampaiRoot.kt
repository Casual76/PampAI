package dev.pampa.pampai.feature.assistant

import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidDrawerObscured
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.tools.device.AppLauncher
import dev.pampa.pampai.feature.assistant.assist.AssistAppsRoute
import dev.pampa.pampai.feature.assistant.assist.AssistantRole
import dev.pampa.pampai.feature.assistant.assist.FromAppsRoute
import dev.pampa.pampai.feature.assistant.chat.ChatBackdrops
import dev.pampa.pampai.feature.assistant.chat.ChatRoute
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import dev.pampa.pampai.feature.assistant.chat.IncomingShare
import dev.pampa.pampai.feature.assistant.chat.IncomingShareSheet
import dev.pampa.pampai.feature.assistant.chat.findActivity
import dev.pampa.pampai.feature.assistant.chat.Microphone
import dev.pampa.pampai.feature.assistant.chat.SearchDestination
import dev.pampa.pampai.feature.assistant.chat.rememberChatBackdrops
import dev.pampa.pampai.feature.assistant.consent.consentItems
import dev.pampa.pampai.feature.assistant.history.AriaDrawer
import dev.pampa.pampai.feature.assistant.history.AriaHistoryContent
import dev.pampa.pampai.feature.assistant.history.HistoryViewModel
import dev.pampa.pampai.feature.assistant.memory.MemoryRoute
import dev.pampa.pampai.feature.assistant.memory.RemindersRoute
import dev.pampa.pampai.feature.assistant.profile.ProfileRoute
import dev.pampa.pampai.feature.assistant.personality.PersonalityRoute
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import dev.pampa.pampai.feature.assistant.settings.SettingChangesRoute
import dev.pampa.pampai.feature.assistant.profile.ProfilePage
import dev.pampa.pampai.feature.assistant.onboarding.OnboardingRoute
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import dev.pampa.pampai.feature.assistant.settings.SettingsRoute
import dev.pampa.pampai.feature.assistant.settings.SettingsPage
import dev.pampa.pampai.feature.assistant.usage.UsageRoute
import kotlinx.coroutines.launch

/**
 * Le rotte. La home mostra la chat. Si torna qui dalla cronologia e dalle
 * impostazioni senza creare una seconda istanza della chat.
 */
internal object Routes {
  const val Onboarding = "onboarding"
  const val Home = "home"
  const val History = "conversazioni"
  const val Consent = "consent"
  const val Usage = "usage"
  const val Settings = "settings"
  const val Memory = "memory"
  const val Reminders = "reminders"
  /** Le fonti, gli aggiornamenti e le esclusioni della ricerca («Fonti e apprendimento», era «Il tuo profilo»). */
  const val Profile = "profile"
  /** F12.pampai.20a · «La personalità di Aria», sotto «Aria e tu». */
  const val Personality = "personality"
  /** F12.pampai.20b · «Cosa ho cambiato», sotto «Aria e tu». */
  const val SettingChanges = "setting-changes"
  const val FromApps = "from-apps"
  const val AssistApps = "assist-apps"

  /** F12.pampai.4b: la chat dei file di un'altra app («Continua in PampAI»). */
  const val AssistChat = "assist-chat/{chatId}"
  fun assistChat(chatId: String): String = "assist-chat/$chatId"
  fun profile(page: ProfilePage): String = if (page == ProfilePage.HUB) Profile else "profile/${page.name.lowercase()}"

  /** Le impostazioni, aperte su una sezione (il chip `[[impostazioni:azioni]]`) o in cima. */
  const val SettingsWithSection = "settings?section={section}"
  fun settings(section: String? = null): String = if (section.isNullOrBlank()) Settings else "settings?section=$section"
}

internal fun historyUsesDrawer(widthDp: Int, smallestWidthDp: Int): Boolean =
  widthDp >= 600 && smallestWidthDp >= 600

private val entryStampSeq = java.util.concurrent.atomic.AtomicLong(0L)

private fun nextEntryStamp(): Long =
  entryStampSeq.updateAndGet { prev -> maxOf(prev + 1L, System.currentTimeMillis()) }

/**
 * Cosa l'app chiede da fuori: aprire una conversazione (una notifica, la sessione che si espande),
 * la voce (una scorciatoia, il trampolino), una chat nuova, l'ultima, o un testo e dei file condivisi.
 */
data class EntryRequest(
  val handoffToken: String? = null,
  val settingsSection: String? = null,
  val conversationId: Long? = null,
  val voice: Boolean = false,
  val newChat: Boolean = false,
  val last: Boolean = false,
  val sharedText: String? = null,
  val sharedUris: List<Uri> = emptyList(),
  val stamp: Long = nextEntryStamp(),
  /**
   * F12.pampai.4a1 (C10): solo la home, senza aprire ne' cambiare conversazioni (l'Activity di passaggio dell'assistenza,
   * `AiAssistChatLink.Target.Home`): da Profilo, Impostazioni, Memoria o Consumi si torna alla chat.
   */
  val home: Boolean = false,
  val assistChatId: String? = null,
  val assistApp: String? = null,
)

/**
 * F12.pampai.6a · Quello che la home da' al cassetto, che sta alla radice e non nella home: aprire una conversazione e
 * cominciarne una nuova passano dalla chat (il suo `ChatViewModel`), che la home registra finche' e' composta.
 */
internal class HomeDrawerActions(val open: (Long) -> Unit, val openHit: (SearchDestination) -> Unit, val newChat: () -> Unit)

/**
 * La radice dell'app: `FluidNavHost`, le pagine del design system (opache, da destra, il back sotto
 * il dito: una pagina in arrivo non sfuma mai), poi il cassetto delle conversazioni (`FluidDrawer`, PA-11), e sopra
 * di loro — sopra ogni pagina e sopra il cassetto — l'unico host dei modali e delle notifiche.
 *
 * Un host solo, qui, perche' un modale che una pagina o un cassetto possono coprire non e' un
 * modale: con l'host dentro la home il selettore del modello nelle impostazioni non trovava
 * nessun host e non si apriva, e il menu di una conversazione nel cassetto veniva disegnato dal
 * contenuto, cioe' dietro al cassetto stesso.
 */
@Composable
fun PampaiRoot(
  startAtOnboarding: Boolean,
  entry: EntryRequest?,
  onEntryConsumed: (Long) -> Unit = {},
) {
  val navController = rememberNavController()
  val chrome = rememberFluidChromeController()
  val scrollToTop = remember { FluidScrollToTopBus() }
  val modalHost = rememberFluidGlassModalHostState()
  val notificationHost = rememberFluidNotificationHostState()
  // Il fondale della chat sale qui, e il cassetto ha una registrazione sua: sta davanti alla chat, e un menu aperto sopra
  // di lui deve rifrangere lui.
  val chatBackdrops = rememberChatBackdrops()
  val drawerBackdrop = rememberGlassBackdrop()
  // Anche in orizzontale un telefono usa la pagina intera. Su un tablet in finestra stretta
  // si passa alla pagina quando la larghezza non basta più per il cassetto.
  val config = LocalConfiguration.current
  val useDrawer = historyUsesDrawer(config.screenWidthDp, config.smallestScreenWidthDp)
  val drawerEnabled by androidx.compose.runtime.rememberUpdatedState(useDrawer)
  val drawerState = rememberFluidDrawerState()
  // Come nel cassetto, una cancellazione confermata deve sopravvivere al ritorno alla chat.
  val historyOwner = checkNotNull(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current)
  var homeDrawer by remember { mutableStateOf<HomeDrawerActions?>(null) }
  val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
  // Il cassetto e' della home: una pagina che le arriva sopra (una richiesta da fuori, un chip) lo chiude.
  HistoryLayoutEffect(navController, currentRoute, useDrawer, drawerState)
  // F12.pampai.6b1 (§ 1.3, R-6): anche la chat e' una FluidScreen e si registra nel chrome come le altre pagine, quindi
  // `activeBackdrop` e' la pagina davanti: la pila canvas + corpo della chat quando la home e' davanti. Le tre garanzie:
  // 1. il cassetto rifrange la pagina della chat (messaggi compresi), mai se stesso;
  // 2. un menu aperto sopra il cassetto rifrange il cassetto (`drawerBackdrop`);
  // 3. modali e notifiche sopra la chat rifrangono la chat; sulle altre pagine rifrangono quella pagina.
  // Il primo fotogramma, prima che la chat si registri, c'e' solo il fondale.
  val rootGlass = rememberRootGlass(chrome.activeBackdrop.value, chatBackdrops.canvas, drawerBackdrop, onHome = currentRoute == Routes.Home)
  val chatStack = rootGlass.drawer
  val rootBackdrop = rootGlass.modals

  // F12.pampai.20b · `imposta` ha aperto una pagina dalla chat dell'app (le chiavi, i permessi, «Cosa ho cambiato»).
  SettingsPageRequestsEffect(navController)

  // Ogni richiesta da fuori si consuma una volta sola. La home esce dalla composizione quando
  // un'altra rotta le sta sopra, e rientrando rilancerebbe l'ultima richiesta come fosse nuova.
  var consumedStamp by rememberSaveable { mutableStateOf(0L) }
  var assistEntryApp by rememberSaveable { mutableStateOf<String?>(null) }
  var fromNotice by remember { mutableStateOf<EntryRequest?>(null) }
  val pending = (entry ?: fromNotice)?.takeIf { it.stamp != consumedStamp }

  val markConsumed: (EntryRequest) -> Unit = { req ->
    consumedStamp = req.stamp
    if (fromNotice?.stamp == req.stamp) fromNotice = null else onEntryConsumed(req.stamp)
  }

  // La richiesta e' per la chat (o per «Dalle app» se porta extra assist): se sopra c'e' un'altra pagina si torna alla
  // home o si apre «Dalle app». Durante l'onboarding non c'e' nessuna pagina in cui andare, e la richiesta cade.
  val replies: HistoryViewModel = hiltViewModel(historyOwner)
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  val keyguard = LocalContext.current.getSystemService(android.app.KeyguardManager::class.java)
  LaunchedEffect(replies, lifecycle, notificationHost) {
    // Ogni avviso si consegna una volta sola: un'Activity in pausa può essere già chiusa, e lo mostrerebbe a nessuno.
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      replies.replyNotices.collect { batch ->
        val chats = replies.answeredChats(batch.ids)
        if (chats.isEmpty() || keyguard?.isDeviceLocked == true || keyguard?.isKeyguardLocked == true) return@collect
        notificationHost.show(dev.pampa.pampai.feature.assistant.chat.replyNotice(chats,
          failed = batch.failed,
          open = { id -> fromNotice = EntryRequest(conversationId = id) },
          all = {
            navController.popBackStack(Routes.Home, inclusive = false)
            if (drawerEnabled) drawerState.open() else navController.navigate(Routes.History) { launchSingleTop = true }
          }))
      }
    }
  }
  val assistLinks: dev.pampa.pampai.feature.assistant.assist.AssistChatLinkViewModel = hiltViewModel()
  EntryNavigationEffect(
    navController = navController,
    pending = pending,
    onDropped = markConsumed,
    onOpenFromApps = { request ->
      assistEntryApp = request.assistApp
      markConsumed(request)
    },
    resolveAssistChat = assistLinks::ready,
  )

  CompositionLocalProvider(
    LocalFluidGlassModalHostState provides modalHost,
    LocalFluidNotificationHostState provides notificationHost,
  ) {
    Box(Modifier.fillMaxSize()) {
      ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = scrollToTop) {
        // Sotto il cassetto aperto pagina e barra non si raggiungono con TalkBack (`fluidDrawerObscured`).
        Box(Modifier.fillMaxSize().fluidGlassModalObscured().then(if (useDrawer) Modifier.fluidDrawerObscured(drawerState) else Modifier)) {
          // Le pagine sono quelle del design system: opache, da destra, con la pagina sotto che
          // arretra di un terzo, e il back che tiene la pagina sotto il dito (mai il progresso del
          // gesto di sistema passato per un easing, che la portava a mezzo schermo a un quinto).
          FluidNavHost(
            navController = navController,
            startDestination = if (startAtOnboarding) Routes.Onboarding else Routes.Home,
          ) {
            composable(Routes.Onboarding) {
              OnboardingRoute(onDone = { navController.navigate(Routes.Home) { popUpTo(Routes.Onboarding) { inclusive = true } } })
            }
            chatPages(
              nav = navController,
              chatOf = { entry -> hiltViewModel(entry) },
              home = { chat, pausedBehind ->
              Home(
                navController = navController,
                // L1: alla home solo le sue richieste; «Continua in PampAI» (una chat, o «Dalle app» di un'app) lo porta
                // EntryNavigationEffect, che deve poter cercare la chat su IO senza che la home la consumi prima.
                entry = homeEntry(pending),
                onConsumed = markConsumed,
                onOpenFromApps = {
                  assistEntryApp = null
                  navController.navigate(Routes.FromApps)
                },
                backdrops = chatBackdrops,
                drawerState = drawerState,
                onShowHistory = {
                  if (drawerEnabled) drawerState.open()
                  else if (navController.currentDestination?.route == Routes.Home) {
                    navController.navigate(Routes.History) { launchSingleTop = true }
                  }
                },
                registerDrawer = { actions ->
                  homeDrawer = actions
                  // Solo la home che l'ha registrata la toglie: quella che arriva dopo non resta senza.
                  val unregister: () -> Unit = { if (homeDrawer === actions) homeDrawer = null }
                  unregister
                },
                pausedBehind = pausedBehind,
                chat = chat,
              )
              },
              history = { chat, finish ->
              AriaHistoryContent(
                viewModel = hiltViewModel<HistoryViewModel>(historyOwner),
                onBack = { finish {} },
                onOpen = { id -> finish { chat.open(id) } },
                onOpenHit = { hit -> finish { chat.open(hit) } },
                onNewChat = { finish(chat::newConversation) },
                onSettings = { navController.navigate(Routes.Settings) },
                onUsage = { navController.navigate(Routes.Usage) },
                onPersonality = { navController.navigate(Routes.Personality) },
                onMemoryPage = { navController.navigate(Routes.Memory) },
                onReminders = { navController.navigate(Routes.Reminders) },
                onFromApps = { assistEntryApp = null; navController.navigate(Routes.FromApps) },
              )
              },
            )
            composable(Routes.Consent) { ConsentRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.Usage) { UsageRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.Memory) { MemoryRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.Personality) { PersonalityRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.SettingChanges) { SettingChangesRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.Reminders) { RemindersRoute(onBack = { navController.popBackStack() }) }
            composable(Routes.FromApps) {
              FromAppsRoute(
                onBack = { navController.popBackStack() },
                onOpenApps = { navController.navigate(Routes.AssistApps) },
                initialApp = assistEntryApp,
                onOpenChat = { chatId -> navController.navigate(Routes.assistChat(chatId)) },
              )
            }
            // F12.pampai.4b: la chat dei file di un'altra app («Continua in PampAI»).
            composable(
              Routes.AssistChat,
              arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
            ) {
              dev.pampa.pampai.feature.assistant.assist.AssistFileChatRoute(onBack = { navController.popBackStack() })
            }
            composable(Routes.AssistApps) {
              AssistAppsRoute(onBack = { navController.popBackStack() })
            }
            ProfilePage.entries.forEach { page ->
              composable(Routes.profile(page)) { entry ->
                ProfileRoute(page = page, onBack = { navController.popBackStack() },
                  onOpen = { navController.navigate(Routes.profile(it)) },
                  onMemory = { navController.navigate(Routes.Memory) },
                  onReminders = { navController.navigate(Routes.Reminders) },
                  viewModel = hiltViewModel(remember(entry) {
                    navController.profileOwnerEntry(entry)
                  }))
              }
            }
            composable(
              Routes.SettingsWithSection,
              arguments = listOf(navArgument("section") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { backStackEntry ->
              SettingsRoute(
                chat = hiltViewModel(remember(backStackEntry) { navController.getBackStackEntry(Routes.Home) }),
                section = backStackEntry.arguments?.getString("section"),
                onOpenSection = navController::openSettingsSection,
                bottomInset = 0.dp,
                onBack = {
                  navController.backFromSettings()
                },
                onOpenConsent = { navController.navigate(Routes.Consent) },
                onOpenUsage = { navController.navigate(Routes.Usage) },
                onOpenPersonality = { navController.navigate(Routes.Personality) },
                onOpenSettingChanges = { navController.navigate(Routes.SettingChanges) },
                onOpenSources = { navController.navigate(Routes.Profile) },
                onOpenMemoryPage = { navController.navigate(Routes.Memory) },
                onOpenReminders = { navController.navigate(Routes.Reminders) },
                onOpenAssistApps = { navController.navigate(Routes.AssistApps) },
              )
            }
          }
        }
      }
      // F12.pampai.6a (PA-11): il cassetto delle conversazioni, dopo le pagine (le copre) e prima degli host dei modali e
      // delle notifiche (il menu di una riga gli sta sopra). Sul telefono il cassetto non è montato.
      // Rifrange la chat (mai se stesso: niente auto-campionamento); il contenitore lo registra in `drawerBackdrop`,
      // cosi' un menu aperto sopra il cassetto rifrange il cassetto e non la chat dietro, e applica
      // `fluidGlassModalObscured()` (B1) cosi' TalkBack non raggiunge le righe del cassetto sotto un menu o dialogo.
      if (useDrawer) Box(Modifier.fillMaxSize().fluidGlassModalObscured().glassBackdropSource(drawerBackdrop)) {
        AriaDrawer(
          state = drawerState,
          // Il cassetto rifrange la chat, mai se stesso.
          backdrop = chatStack,
          onOpen = { id -> homeDrawer?.open?.invoke(id) },
          onOpenHit = { hit -> homeDrawer?.openHit?.invoke(hit) },
          onNewChat = { homeDrawer?.newChat?.invoke() },
          onOpenSettings = { navController.navigate(Routes.Settings) },
          onOpenUsage = { navController.navigate(Routes.Usage) },
          onOpenPersonality = { navController.navigate(Routes.Personality) },
          onOpenMemoryPage = { navController.navigate(Routes.Memory) },
          onOpenReminders = { navController.navigate(Routes.Reminders) },
          onOpenFromApps = {
            assistEntryApp = null
            navController.navigate(Routes.FromApps)
          },
          enabled = homeDrawer != null,
        )
      }
      // Sopra il NavHost e sopra il cassetto. Ogni portal — il selettore del modello nelle
      // impostazioni, il menu di una conversazione, il "+" del composer — lo trova dal local.
      FluidGlassModalHost(state = modalHost, backdrop = rootBackdrop)
      FluidNotificationHost(state = notificationHost, backdrop = rootBackdrop, modifier = Modifier.align(Alignment.TopCenter))
    }
  }
}

/**
 * La chat e, sul telefono, «Conversazioni» come pagina sopra di lei, con le regole del riprovo da solo.
 *
 * PampaiRoot e le prove montano le due rotte con questa funzione: le prove non ricopiano piu' `pausedBehind`
 * (verifica 2 del design, nota 6), passano dalla stessa navigazione.
 * - Aprire «Conversazioni» mette in pausa il conto della chat che va dietro (`pausedBehind`); Indietro lo fa ripartire.
 * - Dalla cronologia, l'app in secondo piano o un'altra pagina sopra (impostazioni, consumi, memoria…) lo fermano come
 *   uscire dalla chat (F6b1, giro 2, punto 1). La chat e' gia' ferma dietro e non vede questi passaggi: lo dice la
 *   cronologia quando si ferma lei, a meno che stia tornando alla chat o che l'attivita' si stia ricreando (una rotazione).
 * - Scegliere una conversazione o «Nuova chat» passa da [ChatViewModel.open] e [ChatViewModel.newConversation], che
 *   fermano il conto da sé; `finish` lo fa solo se la cronologia e' ancora la pagina in cima.
 */
internal fun NavGraphBuilder.chatPages(
  nav: NavHostController,
  chatOf: @Composable (home: NavBackStackEntry) -> ChatViewModel,
  home: @Composable (chat: ChatViewModel, pausedBehind: () -> Boolean) -> Unit,
  history: @Composable (chat: ChatViewModel, finish: (() -> Unit) -> Unit) -> Unit,
) {
  composable(Routes.Home) { entry ->
    home(chatOf(entry)) { nav.currentDestination?.route == Routes.History }
  }
  composable(Routes.History) { historyEntry ->
    val homeEntry = remember(historyEntry) { nav.getBackStackEntry(Routes.Home) }
    val chat = chatOf(homeEntry)
    HistoryStopsRetry(historyEntry, chat) { nav.currentDestination?.route == Routes.Home }
    // La ricerca nel ramo è asincrona. Un risultato tardivo non può far uscire
    // da una pagina aperta nel frattempo né cambiare la chat dietro le spalle.
    val finish: (() -> Unit) -> Unit = { select ->
      if (nav.currentBackStackEntry === historyEntry) {
        select()
        nav.popBackStack()
      }
    }
    history(chat, finish)
  }
}

/** Quando la cronologia si ferma senza tornare alla chat (secondo piano, un'altra pagina sopra), il riprovo si ferma. */
@Composable
private fun HistoryStopsRetry(entry: NavBackStackEntry, chat: ChatViewModel, backToChat: () -> Boolean) {
  val activity = LocalContext.current.findActivity()
  DisposableEffect(entry, chat) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true && !backToChat()) {
        chat.onChatHidden(changingConfigurations = false)
      }
    }
    entry.lifecycle.addObserver(observer)
    onDispose { entry.lifecycle.removeObserver(observer) }
  }
}

/** Al cambio di larghezza la cronologia aperta cambia forma senza sovrapporre pagina e cassetto. */
@Composable
internal fun HistoryLayoutEffect(
  nav: NavHostController,
  route: String?,
  wide: Boolean,
  drawer: FluidDrawerState,
) {
  LaunchedEffect(route, wide) {
    if (route == null || route != nav.currentDestination?.route) return@LaunchedEffect
    when {
      !wide -> {
        val resume = drawer.isOpen && route == Routes.Home
        drawer.snapTo(false)
        if (resume) nav.navigate(Routes.History) { launchSingleTop = true }
      }
      route == Routes.History -> {
        if (nav.popBackStack(Routes.Home, inclusive = false)) drawer.open()
      }
      route != Routes.Home -> drawer.close()
    }
  }
}

/**
 * La home mostra la chat. La cronologia ha una pagina sul telefono e un cassetto sul tablet.
 *
 * Niente barra a schede in fondo. Quel posto, in una chat, e' del campo di testo, e una scheda
 * "Cronologia" accanto alla conversazione fa sembrare la conversazione una delle pagine invece che
 * l'app.
 */
@Composable
private fun Home(
  navController: NavHostController,
  entry: EntryRequest?,
  onConsumed: (EntryRequest) -> Unit,
  onOpenFromApps: () -> Unit,
  backdrops: ChatBackdrops,
  drawerState: FluidDrawerState,
  onShowHistory: () -> Unit,
  registerDrawer: (HomeDrawerActions) -> () -> Unit,
  pausedBehind: () -> Boolean,
  chat: ChatViewModel,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val focus = androidx.compose.ui.platform.LocalFocusManager.current
  val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
  // Il cassetto (alla radice) apre e comincia le conversazioni passando da questa chat, finche' c'e'.
  DisposableEffect(chat) {
    val unregister = registerDrawer(HomeDrawerActions(open = chat::open, openHit = chat::open, newChat = chat::newConversation))
    onDispose { unregister() }
  }

  // Una notifica, una scorciatoia, il tasto di accensione tenuto premuto dentro l'app: si apre la
  // conversazione chiesta (o la voce, in quella aperta).
  EntryRequestEffect(
    entry = entry,
    onConsumed = onConsumed,
    onCloseDrawer = { drawerState.close() },
    confirmSwitch = chat::confirmSwitch,
    acceptHandoff = chat::acceptHandoff,
    openSettingsSection = navController::openSettingsSection,
    openConversation = chat::open,
    openLast = chat::openLast,
    newConversation = chat::newConversation,
    receiveShare = chat::receiveShare,
    isListening = { chat.state.value.live is AssistantState.Listening },
    startVoice = chat::startVoice,
    stopVoice = chat::stopVoice,
    onMicDenied = chat::microphoneDenied,
  )

  val onChip: (AnswerChip) -> Unit = { chip ->
    when (chip.id) {
      AriaChips.URL -> chip.value?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
      AriaChips.CONVERSATION -> chip.value?.toLongOrNull()?.let { chat.open(it) }
      AriaChips.SETTINGS -> when (chip.value) {
        "assistente" -> AssistantRole.openSettings(context)
        "consumi" -> navController.navigate(Routes.Usage)
        "personalita" -> navController.navigate(Routes.Personality)
        else -> navController.openSettingsSection(chip.value)
      }
      AriaChips.PLACE -> chip.value?.let { scope.launch { chat.send("E a $it?", suggestion = true) } }
      AriaChips.APP -> chip.value?.let { name -> openApp(context, name) }
      AriaChips.REMINDER -> navController.navigate(Routes.Reminders)
      else -> Unit
    }
  }

  // PA-11: il cassetto non e' piu' qui dentro ma alla radice (`AriaDrawer` su `FluidDrawer`), anche sul tablet.
  ChatRoute(
    bottomInset = 0.dp,
    backdrops = backdrops,
    onChip = onChip,
    onOpenMenu = {
      focus.clearFocus()
      keyboard?.hide()
      onShowHistory()
    },
    onOpenSettings = { navController.openSettingsSection("chiavi") },
    onOpenConsent = { navController.navigate(Routes.Consent) },
    onOpenMemory = { navController.navigate(Routes.Memory) },
    onOpenPersonality = { navController.navigate(Routes.Personality) },
    onOpenSettingChanges = { navController.navigate(Routes.SettingChanges) },
    onOpenKeys = { navController.openSettingsSection("chiavi") },
    onOpenModels = { navController.openSettingsSection("modelli") },
    onOpenUpdate = { navController.openSettingsSection("informazioni") },
    // Sul telefono «Conversazioni» e' una pagina: la chat ci va dietro come dietro al cassetto, e il riprovo aspetta.
    pausedBehind = pausedBehind,
    viewModel = chat,
  )
}

/**
 * Apre un'app per nome: le app Pampa per il loro nome breve, le altre per etichetta, come fa lo
 * strumento `apri_app`. Prima qui c'era una tabella a parte, e un chip `[[apri:WhatsApp]]` cercava
 * un pacchetto chiamato "WhatsApp" e non apriva niente. Se l'app non c'e' lo dice.
 */
fun openApp(context: android.content.Context, name: String) {
  if (!AppLauncher.open(context, name)) {
    android.widget.Toast.makeText(context, "Non trovo l'app \"$name\" su questo telefono", android.widget.Toast.LENGTH_SHORT).show()
  }
}

/** La pagina di consenso a se', raggiunta dall'interruttore "Aria" delle impostazioni. */
@Composable
private fun ConsentRoute(onBack: () -> Unit, viewModel: AssistantSettingsViewModel = hiltViewModel()) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  FluidScreen(ambient = FluidAmbient(tone = FluidHeroTone.Primary), title = "Il consenso", subtitle = "Cosa parte, verso chi, cosa resta qui.", onBack = onBack, itemSpacing = 12.dp) {
    consentItems(
      canAccept = state.verified.isNotEmpty(),
      onAccept = {
        // Indietro solo a scritture finite: le impostazioni che si ritrovano devono gia' dire "accesa".
        scope.launch {
          viewModel.acceptConsentAndEnable().join()
          onBack()
        }
      },
      onLater = onBack,
    )
  }
}

/**
 * Un collegamento esterno passa dall'indice. Dentro le impostazioni ogni livello conserva il proprio ritorno.
 * C5: le pagine dedicate raggiungibili da chip o pop-up («personalita», «consumi», «ricordi», «fonti») aprono la loro rotta.
 */
internal fun NavHostController.openSettingsSection(section: String?) {
  when (section) {
    "personalita" -> { navigate(Routes.Personality); return }
    "consumi" -> { navigate(Routes.Usage); return }
    "ricordi" -> { navigate(Routes.Memory); return }
    "fonti" -> { navigate(Routes.Profile); return }
    // F12.pampai.20b · «Cosa ho cambiato» (chip `[[impostazioni:cambi]]`, «Cronologia» sulla card) e le app collegate.
    "cambi" -> { navigate(Routes.SettingChanges); return }
    "consensi" -> { navigate(Routes.AssistApps); return }
    "limiti-globali" -> { navigate(Routes.profile(ProfilePage.UPDATES)); return }
  }
  val target = SettingsPage.fromSection(section)
  if (currentDestination?.route != Routes.SettingsWithSection) navigate(Routes.Settings)
  val current = currentBackStackEntry?.arguments?.getString("section")
  if (target == SettingsPage.HUB) {
    while (currentDestination?.route == Routes.SettingsWithSection &&
      currentBackStackEntry?.arguments?.getString("section") != null) {
      if (!popBackStack()) break
    }
  } else if (target != SettingsPage.fromSection(current)) {
    navigate(Routes.settings(section))
  }
}

internal fun NavHostController.backFromSettings() { popBackStack() }

/**
 * Ritorna la voce di `Routes.Profile` se presente sullo stack (per condividere `ProfileViewModel`), oppure [entry]
 * stessa quando una sottopagina come `ProfilePage.UPDATES` (`"limiti-globali"`) viene aperta direttamente dalle Impostazioni.
 */
internal fun NavHostController.profileOwnerEntry(
  entry: androidx.navigation.NavBackStackEntry,
): androidx.navigation.NavBackStackEntry = runCatching { getBackStackEntry(Routes.Profile) }.getOrDefault(entry)

/**
 * F12.pampai.20b · Le pagine aperte da `imposta` mentre si usa l'app ([Surface.APP][dev.pampa.pampai.core.assistant.tools.Surface.APP]):
 * «assistente» apre le impostazioni di sistema dell'assistente, il resto passa da [openSettingsSection] come un chip.
 */
@Composable
private fun SettingsPageRequestsEffect(navController: NavHostController) {
  val context = LocalContext.current
  LaunchedEffect(navController) {
    dev.pampa.pampai.core.assistant.settings.SettingsPageRequests.requests.collect { request ->
      if (request.surface != dev.pampa.pampai.core.assistant.tools.Surface.APP) return@collect
      if (request.page == "assistente") AssistantRole.openSettings(context) else navController.openSettingsSection(request.page)
    }
  }
}

/** Route only after an explicit, valid, one-shot draft claim. Stale/recreated entries do nothing. */
internal fun importEntryHandoff(request: EntryRequest, importDraft: (String, Long?) -> Boolean, openSection: (String?) -> Unit): Boolean {
  val token = request.handoffToken ?: return false
  if (!importDraft(token, request.conversationId)) return false
  request.settingsSection?.let(openSection)
  return true
}

/**
 * L1: la richiesta che tocca alla home. Quelle dell'assistenza (una chat dei file, «Dalle app» di un'app) le porta
 * [EntryNavigationEffect]: se la home le consumasse, la ricerca della chat (su IO) verrebbe annullata e PampAI resterebbe
 * sulla home.
 */
internal fun homeEntry(pending: EntryRequest?): EntryRequest? = pending?.takeIf { it.assistChatId == null && it.assistApp == null }

/**
 * La richiesta da fuori e' per la chat: se sopra c'e' un'altra pagina (Profilo, Impostazioni, Memoria, Consumi) si torna
 * alla home, che poi la consuma ([EntryRequestEffect]). Durante l'onboarding non c'e' nessuna chat in cui andare, e la
 * richiesta cade ([onDropped]).
 */
@Composable
internal fun EntryNavigationEffect(
  navController: NavHostController,
  pending: EntryRequest?,
  onDropped: (EntryRequest) -> Unit,
  onOpenFromApps: (EntryRequest) -> Unit = {},
  /** F12.pampai.4b: la chat dei file esiste ed e' pronta? (`OPEN_ASSIST_CHAT`) */
  resolveAssistChat: suspend (String) -> Boolean = { false },
) {
  LaunchedEffect(pending?.stamp) {
    val request = pending ?: return@LaunchedEffect
    val current = navController.currentBackStackEntry?.destination?.route
    if (current == Routes.Onboarding) {
      onDropped(request)
      return@LaunchedEffect
    }
    // F12.pampai.4b (`OPEN_ASSIST_CHAT`): la chat dei file si apre dentro «Dalle app» se c'e' ed e' pronta; un nome che
    // non c'e' (o non pronto) porta alla home, senza dire altro (C10).
    val chatId = request.assistChatId
    if (chatId != null) {
      val ready = try {
        resolveAssistChat(chatId)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (ignored: Exception) {
        false
      }
      onOpenFromApps(request)
      if (ready) {
        if (current == Routes.AssistChat) navController.popBackStack()
        if (navController.currentBackStackEntry?.destination?.route != Routes.FromApps) {
          navController.navigate(Routes.FromApps) { launchSingleTop = true }
        }
        navController.navigate(Routes.assistChat(chatId))
      } else {
        when (current) {
          Routes.Home, null -> Unit
          else -> navController.popBackStack(Routes.Home, inclusive = false)
        }
      }
      return@LaunchedEffect
    }
    if (request.assistApp != null) {
      onOpenFromApps(request)
      if (current != Routes.FromApps) {
        navController.navigate(Routes.FromApps) { launchSingleTop = true }
      }
      return@LaunchedEffect
    }
    when (current) {
      Routes.Home, null -> Unit
      else -> navController.popBackStack(Routes.Home, inclusive = false)
    }
  }
}

@Composable
internal fun EntryRequestEffect(
  entry: EntryRequest?,
  onConsumed: (EntryRequest) -> Unit,
  onCloseDrawer: () -> Unit = {},
  acceptHandoff: (String, Long?) -> Boolean = { _, _ -> false },
  openSettingsSection: (String?) -> Unit = {},
  openConversation: (Long) -> Unit = {},
  openLast: () -> Unit = {},
  newConversation: () -> Unit = {},
  receiveShare: (String?, List<Uri>) -> Unit = { _, _ -> },
  isListening: () -> Boolean = { false },
  startVoice: () -> Unit = {},
  stopVoice: () -> Unit = {},
  onMicDenied: () -> Unit = {},
  confirmSwitch: (Long?) -> IncomingShare? = { null },
) {
  val context = LocalContext.current
  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) startVoice() else onMicDenied()
  }
  fun accept(request: EntryRequest) {
    if (request.handoffToken != null) {
      importEntryHandoff(request, acceptHandoff, openSettingsSection)
    } else when {
      request.conversationId != null -> openConversation(request.conversationId)
      request.last -> openLast()
      request.sharedText != null || request.sharedUris.isNotEmpty() -> receiveShare(request.sharedText, request.sharedUris)
      request.newChat -> newConversation()
    }
    if (request.voice) {
      when {
        isListening() -> stopVoice()
        Microphone.granted(context) -> startVoice()
        else -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }
    onConsumed(request)
  }
  // La richiesta resta alla Home anche se nel frattempo si gira il telefono.
  var choice by remember(entry?.stamp) { mutableStateOf<IncomingShare?>(null) }
  LaunchedEffect(entry?.stamp) {
    val request = homeEntry(entry) ?: return@LaunchedEffect
    onCloseDrawer()
    if (request.conversationId != null || request.handoffToken != null) {
      choice = confirmSwitch(request.conversationId)
      if (choice != null) return@LaunchedEffect
    }
    accept(request)
  }
  IncomingShareSheet(choice, onAdd = null, onOpen = {
    if (entry != null && choice != null) {
      choice = null
      accept(entry)
    }
  }, onDismiss = {
    if (entry != null && choice != null) {
      choice = null
      entry.handoffToken?.let(DraftHandoffs::discard)
      onConsumed(entry)
    }
  })
}

/**
 * F12.pampai.6b1 (§ 1.3, R-6) · Cosa rifrangono il cassetto e gli host dei modali e delle notifiche della radice.
 *
 * @param drawer quello che rifrange il cassetto: la pagina davanti (la chat), o il solo fondale al primo fotogramma; mai il
 *   cassetto stesso.
 * @param modals quello che rifrangono modali e notifiche: sulla home la pila chat + cassetto (un menu aperto sopra il
 *   cassetto rifrange il cassetto); sulle altre pagine la pagina davanti.
 */
internal class RootGlass(val drawer: GlassBackdropState, val modals: GlassBackdropState)

/** Le tre garanzie dei vetri della radice ([RootGlass]), in un posto solo: le prove la montano con vetri finti. */
@Composable
internal fun rememberRootGlass(
  active: GlassBackdropState?,
  canvas: GlassBackdropState,
  drawerBackdrop: GlassBackdropState,
  onHome: Boolean,
): RootGlass {
  val chatStack = active ?: canvas
  val homeBackdrop = rememberCombinedGlassBackdrop(chatStack, drawerBackdrop)
  return RootGlass(drawer = chatStack, modals = if (onHome) homeBackdrop else chatStack)
}
