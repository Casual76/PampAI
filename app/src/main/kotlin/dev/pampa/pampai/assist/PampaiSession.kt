package dev.pampa.pampai.assist

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.service.voice.VoiceInteractionSession
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.MainActivity
import dev.pampa.pampai.R
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.feature.assistant.assist.AssistantRole
import dev.pampa.pampai.feature.assistant.openApp
import dev.pampa.pampai.feature.assistant.session.PampaiSessionOverlay
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import dev.pampa.pampai.feature.assistant.session.SessionActions
import dev.pampa.pampai.feature.assistant.session.SessionComposeHost
import dev.pampa.pampai.feature.assistant.session.SessionController
import dev.pampa.pampai.core.assistant.remote.PampaiFlags
import dev.pampa.pampai.core.assistant.settings.SettingsPageRequests
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La sessione di sistema: la finestra trasparente sopra qualsiasi app, con dentro l'overlay di Aria
 * in Compose. Il sistema consegna qui lo screenshot e la struttura dello schermo (se l'utente li
 * ha attivati), che finiscono nello store letto dai tool `schermo_*`. La domanda gira nel service
 * in primo piano: se la sessione si chiude a meta', la risposta arriva in notifica.
 *
 * La sessione nasce sul filo principale e puo' essere la prima porta del processo: il runtime e le
 * conversazioni leggono il database, quindi il [SessionController] nasce solo dopo l'avvio dei dati
 * usabile. Prima la finestra dice «un attimo…»; se l'avvio fallisce, dice perche' e offre «Riprova».
 */
class PampaiSession(context: Context) : VoiceInteractionSession(context) {

  private val entry = EntryPointAccessors.fromApplication(context.applicationContext, SessionEntryPoint::class.java)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val screen = entry.screen()
  private val dataStartup = entry.dataStartup()
  private val lazyRuntime = entry.runtime()
  private lateinit var host: SessionComposeHost

  /** Null finche' l'avvio dei dati non e' usabile: il controller legge il database. */
  private val controllerState = MutableStateFlow<SessionController?>(null)
  private val controller: SessionController? get() = controllerState.value

  /** Il perche' di un avvio dei dati fallito, da mostrare al posto dell'overlay; null se non e' fallito. */
  private val startupFailure = MutableStateFlow<String?>(null)

  /** Un'apparizione arrivata prima del controller: parte appena il controller c'e', se e' ancora a schermo. */
  private var pendingShow: PendingShow? = null

  private class PendingShow(val voice: Boolean, val locked: Boolean)

  /** Il runtime, solo con l'avvio dei dati usabile: prima crearlo aprirebbe il database sul filo principale. */
  private fun runtimeOrNull(): AssistantRuntime? = if (dataStartup.usable) lazyRuntime.get() else null

  /**
   * Deciso in [onPrepareShow] e valido fino a [onHide]: questa apparizione non mostra niente e
   * manda il microfono nella chat aperta. Una sola decisione per apparizione, perche' se la UI e'
   * spenta e poi non si reindirizza non si vede nulla.
   */
  private var redirecting = false

  /**
   * L'impostazione "parti in testo", tenuta a portata di mano: letta in `onShow` con un `first()`
   * costava un salto sul disco prima di poter decidere qualsiasi cosa. Null finche' DataStore non ha
   * risposto la prima volta.
   */
  @Volatile private var startInText: Boolean? = null

  /** Lo stamp dell'apparizione a schermo, zero da nascosta: chi aspetta qualcosa controlla che sia ancora quella. */
  @Volatile private var showing = 0L

  /** L'ultima apparizione e' nata sopra il blocco schermo, e da allora il telefono non e' mai stato sbloccato. */
  @Volatile private var openedLocked = false

  /**
   * Quello che fa lo schermo mentre Aria e' aperta. L'avviso del blocco ([onLockscreenShown]) da solo non basta: non dice se dopo
   * un'apertura dal blocco il telefono e' stato sbloccato, non e' detto che ogni telefono lo mandi, e aspetta il suo turno sul filo
   * principale. Su una macchina lenta, occupata a disegnare il pop-up, il turno arrivava dopo 3 secondi: riacceso subito lo schermo,
   * la pagina di prima si rivedeva sopra il blocco. Per questo qui si ascolta su un filo a parte ([lockWatch]).
   */
  private val screenEvents = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (showing == 0L) return
      when (intent.action) {
        // Sbloccato: da qui e' una sessione come le altre, e il prossimo blocco la chiude.
        Intent.ACTION_USER_PRESENT -> { openedLocked = false; startWatchingSleep() }
        // Lo schermo si spegne un attimo prima che il blocco ci sia: si riguarda per un poco, finche' c'e'.
        Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON -> closeWhenLocked(LockLooks)
      }
    }
  }
  private var watchingScreen = false

  /** [leave] ha gia' nascosto la finestra, e il giro per il sistema non e' ancora tornato in [onHide]. */
  @Volatile private var leaving = false

  /** Il filo che si accorge del blocco: parte alla prima apparizione e finisce con la sessione. */
  private val lockWatch = HandlerThread("aria-blocco")
  private val lockWatchHandler by lazy { lockWatch.start(); Handler(lockWatch.looper) }

  /** Passa davanti a tutto quello che il filo principale ha in coda, disegno compreso. */
  private val urgent = Handler.createAsync(Looper.getMainLooper())

  private val leaveForLock = Runnable { if (showing != 0L && !openedLocked) leave(locked = true) }
  private val leaveForSleep = Runnable { if (showing != 0L && !openedLocked) leave(locked = false) }

  private fun runUrgently(what: Runnable) {
    urgent.removeCallbacks(what)
    urgent.postAtFrontOfQueue(what)
  }

  private fun closeWhenLocked(looks: Int) {
    if (showing == 0L || openedLocked) return
    when {
      keyguardShown() -> runUrgently(leaveForLock)
      looks > 1 -> lockWatchHandler.postDelayed({ closeWhenLocked(looks - 1) }, LockLookEvery)
    }
  }

  /**
   * L'anticipo. Android sa che il telefono va a dormire da quando si preme il tasto: prima sfuma lo schermo, poi lo spegne, poi mostra
   * il blocco, e solo allora avvisa. Chiudersi subito vuol dire non esserci gia' piu' quando arriva il buio, anche se il filo
   * principale ci mette dei secondi. Non c'e' un annuncio per quel momento, quindi lo si guarda, e solo col pop-up aperto. Vale per
   * chi ha un PIN o un'impronta: senza, spegnere lo schermo non nasconde niente e Aria resta dov'era.
   */
  private val watchSleep = object : Runnable {
    override fun run() {
      if (showing == 0L || openedLocked || leaving) return
      if (goingToSleep()) runUrgently(leaveForSleep)
      lockWatchHandler.removeCallbacks(this)
      lockWatchHandler.postDelayed(this, SleepLookEvery)
    }
  }

  private fun startWatchingSleep() {
    lockWatchHandler.removeCallbacks(watchSleep)
    lockWatchHandler.post(watchSleep)
  }

  private fun goingToSleep() = context.getSystemService(PowerManager::class.java)?.isInteractive == false &&
    context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

  private fun keyguardShown() = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

  private fun watchScreen(on: Boolean) {
    if (on == watchingScreen) return
    watchingScreen = on
    if (!on) return context.unregisterReceiver(screenEvents)
    val events = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
    // Aperto agli altri: lo sblocco lo annuncia SystemUI, che non e' il sistema, e a un ricevitore chiuso non arriva (visto dal
    // vivo). Sono annunci protetti: nessun'altra app li puo' mandare.
    ContextCompat.registerReceiver(context, screenEvents, events, null, lockWatchHandler, ContextCompat.RECEIVER_EXPORTED)
  }

  override fun onCreate() {
    super.onCreate()
    setTheme(R.style.Theme_PampAI_Session)
    setUiEnabled(true)
    scope.launch { entry.pampaiSettings().settings.collect { startInText = it.startInText } }
    scope.launch { prepare() }
    // F12.pampai.20b · `imposta` ha aperto una pagina dal pop-up (le chiavi, i permessi): la apre l'app o Android, e chiude il pop-up.
    scope.launch {
      SettingsPageRequests.requests.collect { request ->
        if (request.surface != Surface.SESSION) return@collect
        if (request.page.startsWith(SettingsPageRequests.SYSTEM_PREFIX)) {
          val permission = request.page.removePrefix(SettingsPageRequests.SYSTEM_PREFIX)
          dev.pampa.pampai.core.assistant.settings.SystemSettingsPages.intent(context, permission)?.let { intent ->
            runCatching { context.startActivity(intent) }
          }
          hide()
        } else {
          onChip(AnswerChip(AriaChips.SETTINGS, request.page))
        }
      }
    }
  }

  /**
   * L'avvio dei dati (gira su IO, nel suo scope), poi il controller. Se l'avvio fallisce resta il
   * perche', e il «Riprova» (o la prossima apparizione) rifa' il giro.
   */
  private suspend fun prepare() {
    if (controller != null) return
    startupFailure.value = null
    val state = dataStartup.ensureStarted()
    if (!state.usable) {
      startupFailure.value = (state as? DataStartupState.Failed)?.notice ?: "Le conversazioni non sono pronte."
      return
    }
    val engine = entry.engine()
    val ready = controller ?: SessionController(lazyRuntime.get(), entry.conversations().get(), screen, scope,
      microphoneGranted = { dev.pampa.pampai.feature.assistant.chat.Microphone.granted(context) },
      onSessionClosed = { id -> engine.get().closeConversation(id) },
      // F12.pampai.8a: le app collegate per le bolle dei suggerimenti (mai sul telefono bloccato: lo decide la UI).
      connectedApps = entry.remoteCatalogs().state,
      // F12.pampai.20a (B1): «Annulla» sulla card «Ho cambiato la mia personalità» nel pop-up.
      personality = entry.personality().get(),
      // F12.pampai.20b: «Annulla» e «Chiudi» sulle card «Ho cambiato un'impostazione» nel pop-up.
      settingChanges = entry.settingChanges().get()).also { controllerState.value = it }
    val pending = pendingShow ?: return
    pendingShow = null
    if (showing != 0L) startShow(ready, pending.voice, pending.locked)
  }

  /**
   * Vero quando l'app e' davanti e sbloccata: il tasto di accensione tenuto premuto dentro Aria non
   * deve aprire Aria sopra Aria, deve accendere il microfono nella conversazione che si sta
   * guardando. Con lo schermo bloccato la sessione resta quella normale.
   */
  private fun redirectToApp(): Boolean {
    val keyguard = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    return runtimeOrNull()?.appInForeground == true && !keyguard
  }

  override fun onPrepareShow(args: Bundle?, showFlags: Int) {
    super.onPrepareShow(args, showFlags)
    // Prima che esista una finestra: con la UI spenta doShow() non la crea e non la mostra, quindi
    // non c'e' nemmeno un fotogramma di scrim sopra l'app.
    redirecting = redirectToApp()
    setUiEnabled(!redirecting)
  }

  override fun onCreateContentView(): View {
    host = SessionComposeHost(context).also { it.onBack = { if (controller?.onBack() != true) hide() } }
    window?.window?.let { w ->
      w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
      WindowCompat.setDecorFitsSystemWindows(w, false)
      // F12.pampai.8a (P-80, vincolo 1): la finestra resta a tutta altezza **sotto** la tastiera e non si ridimensiona
      // ne' si sposta (adjustNothing e' dichiarato in Theme.PampAI.Session su values-v30/themes.xml prima di
      // ViewRootImpl.setView(), e ribadito qui); il pop-up sale da se' con `WindowInsets.ime`. Solo cosi' copre la
      // zona dei tasti che la Fluid Keyboard lascia a PampAI in dettatura (K-14): il tocco che passa dalla tastiera
      // arriva qui e non all'app dietro. Su Android 10 (values/themes.xml) usa adjustResize e va in ripiego P4.
      w.setSoftInputMode(sessionSoftInputMode(Build.VERSION.SDK_INT))
      w.statusBarColor = Color.TRANSPARENT
      w.navigationBarColor = Color.TRANSPARENT
    }
    val actions = SessionActions(
      hide = { hide() },
      expand = { conversationId -> expandToApp(conversationId) },
      openAssistSettings = { AssistantRole.openSettings(context); hide() },
      chip = { chip -> onChip(chip) },
    )
    host.setContent {
      val engine by entry.engineSettings().settings.collectAsState(initial = EngineSettings())
      val ready by controllerState.collectAsState()
      val failure by startupFailure.collectAsState()
      PampaiTheme(settings = engine) {
        val current = ready
        if (current != null) {
          SessionModalRoot(current.shownStamp) {
            PampaiSessionOverlay(controller = current, actions = actions)
          }
        } else {
          SessionStartupCard(failure = failure, onClose = { hide() }, onRetry = { scope.launch { prepare() } })
        }
      }
    }
    return host
  }

  override fun onShow(args: Bundle?, showFlags: Int) {
    super.onShow(args, showFlags)
    if (redirecting) {
      // Niente EXTRA_NEW: la conversazione aperta continua, e una seconda pressione mentre ascolta
      // la ferma (lo decide la home). L'activity e' singleTask e gia' davanti: arriva in onNewIntent.
      //
      // Un lancio normale, non startAssistantActivity: quello apre un task di tipo "assistant", e
      // un'activity singleTask non riusa un task di tipo diverso — sul telefono nasceva una
      // seconda MainActivity con la sua splash screen, e l'onStop della prima spegneva
      // appInForeground con la seconda gia' davanti. L'app e' visibile, quindi il lancio dal
      // servizio e' consentito (BAL_ALLOW_VISIBLE_WINDOW).
      val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(MainActivity.EXTRA_VOICE, true)
      runCatching { context.startActivity(intent) }
      hide()
      return
    }
    val source = args?.getString(PampaiInteractionService.EXTRA_SOURCE) ?: PampaiInteractionService.SOURCE_ASSIST
    val keyguard = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    openedLocked = keyguard
    // A schermo gia' da qui: chi guarda il blocco sta su un altro filo, e un avviso arrivato adesso non va scartato.
    showing = WaitingStamp
    watchScreen(true)
    screen.beginShow(
      hasAssist = showFlags and SHOW_WITH_ASSIST != 0,
      hasScreenshot = showFlags and SHOW_WITH_SCREENSHOT != 0,
      source = source,
      lockscreen = keyguard,
    )
    // Riaperta mentre si stava chiudendo per il blocco: per Android la finestra non e' mai sparita, quindi non la rimostra lui.
    if (leaving) {
      leaving = false
      window?.show()
    }
    startWatchingSleep()
    val voice = source != PampaiInteractionService.SOURCE_TEXT
    val ready = controller
    if (ready == null) {
      // L'avvio dei dati non e' finito, o e' fallito: la finestra dice «un attimo…» o il perche'.
      // L'apparizione parte appena il controller c'e'; un avvio fallito si riprova qui.
      pendingShow = PendingShow(voice, keyguard)
      if (::host.isInitialized) host.resume()
      if (startupFailure.value != null) scope.launch { prepare() }
      return
    }
    startShow(ready, voice, keyguard)
  }

  private fun startShow(controller: SessionController, voice: Boolean, keyguard: Boolean) {
    // Prima di riaccendere la composizione, e senza aspettare niente: la conversazione, lo stamp
    // dell'entrata, gli allegati, lo stato. Era dopo `host.resume()` e dopo una lettura su disco,
    // e i primi fotogrammi mostravano lo scambio e la capsula della volta prima (oltre i due
    // minuti, la card vecchia che lampeggiava e spariva).
    val stamp = controller.onShow(startVoice = voice, locked = keyguard)
    showing = stamp
    if (::host.isInitialized) host.resume()
    scope.launch {
      // Il flag remoto `assistant_session` spegne l'overlay: si apre l'app, che funziona comunque.
      if (!entry.remote().isEnabled(PampaiFlags.AssistantSession)) {
        openApp(conversationId = null, fresh = true)
        return@launch
      }
      val textFirst = startInText ?: entry.pampaiSettings().settings.first().startInText
      controller.begin(stamp, startVoice = voice, startInText = textFirst)
    }
  }

  // Struttura e foto arrivano sempre dopo `onShow`. Se intanto la sessione si e' chiusa non si tengono: sono di una pagina che
  // non c'e' piu', e il telefono puo' essere bloccato.
  override fun onHandleAssist(state: AssistState) {
    if (showing == 0L) return
    val packageName = state.assistData?.getString(Intent.EXTRA_ASSIST_PACKAGE)
    screen.addWindow(state.assistStructure, packageName)
    if (state.index >= state.count - 1) screen.markAssistDone()
  }

  override fun onHandleScreenshot(screenshot: Bitmap?) {
    if (showing == 0L) return
    screen.setScreenshot(screenshot)
  }

  /**
   * Il telefono si e' bloccato. Aperta a telefono sbloccato, Aria si chiude (come fa Android di suo): lo store e il controller
   * svuotano subito foto, conversazione, bozza e allegati, ma a schermo spento una finestra non si ridisegna, e alla riaccensione
   * si rivedrebbe per un attimo l'ultimo fotogramma. Chiusa la finestra, quel fotogramma non c'e' piu'.
   * Aperta da bloccato resta: questo avviso puo' arrivare anche subito dopo l'apertura. Se poi si sblocca, il
   * blocco dopo la chiude ([screenEvents]).
   *
   * Non si ricontrolla se il telefono e' davvero bloccato: nel dubbio si chiude, mai il contrario.
   */
  override fun onLockscreenShown() {
    if (showing != 0L && !openedLocked) leave(locked = true) else screen.setLockscreen(true)
  }

  /**
   * Aria se ne va: per il blocco ([locked]), e allora si svuota subito tutto, o perche' il telefono va a dormire, e allora e' una
   * chiusura come le altre: se il blocco non arriva, riaperta entro poco riprende da dov'era.
   */
  private fun leave(locked: Boolean) {
    // La finestra per prima: `hide()` fa un giro per il sistema e torna in coda sul filo principale, e intanto resterebbe li'.
    window?.hide()
    if (locked) screen.setLockscreen(true)
    if (leaving) return
    leaving = true
    // Un'apparizione che aspettava i dati non riparte da sbloccata mentre la finestra si sta chiudendo.
    pendingShow = null
    // Una risposta non deve parlare da un telefono che dorme o e' bloccato: quella in arrivo si ferma, quella gia' finita si zittisce
    // (chiusa Aria non c'e' piu' il tasto per farlo).
    if (controller != null) runtimeOrNull()?.let { if (it.sessionState.value.isBusy) it.cancelSession(); it.stopSpeaking() }
    hide()
  }

  override fun onHide() {
    // Reindirizzata: il microfono lo ha acceso la chat, e controller.onHide() lo spegnerebbe
    // (cancelListening) in corsa con l'intent appena partito. Lo store dello schermo si svuota
    // comunque: la struttura e lo screenshot possono arrivare anche a UI spenta.
    if (!redirecting) controller?.onHide()
    redirecting = false
    showing = 0L
    leaving = false
    watchScreen(false)
    pendingShow = null
    screen.clear()
    if (::host.isInitialized) host.pause()
    super.onHide()
  }

  override fun onBackPressed() {
    if (::host.isInitialized) host.onBackPressedDispatcher.onBackPressed() else hide()
  }

  override fun onComputeInsets(outInsets: Insets) {
    super.onComputeInsets(outInsets)
    outInsets.contentInsets.set(0, 0, 0, 0)
    outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
  }

  override fun onDestroy() {
    // Una chiusura ancora in coda troverebbe la sessione gia' smontata, e le rifarebbe una finestra.
    showing = 0L
    urgent.removeCallbacksAndMessages(null)
    watchScreen(false)
    lockWatch.quitSafely()
    // R10: chiude sempre lo snapshot D4 della conversazione di sessione alla distruzione dell'overlay.
    val currentController = controller
    if (currentController != null) {
      currentController.onDestroy()
    } else {
      runtimeOrNull()?.sessionConversationId?.value?.let { id ->
        runCatching { entry.engine().get().closeConversation(id) }
      }
    }
    if (::host.isInitialized) host.dispose()
    scope.cancel()
    super.onDestroy()
  }

  /**
   * Il trascinamento in alto: la stessa conversazione continua nella chat a pagina intera.
   *
   * Sempre la conversazione **della sessione**, anche quando chi chiama non la passa (i chip).
   * Prima, senza id e con il runtime occupato, partiva `EXTRA_LAST`: l'app apriva la conversazione
   * piu' recente — fissate in testa — cioe' spesso un'altra, e aprirla fermava la risposta
   * dell'overlay. Se la domanda della sessione e' in volo e la sua conversazione non e' ancora
   * nata, si aspetta un attimo che nasca; se resta ignota la bozza resta nell'overlay
   * e si offre di riprovare, senza fermare niente.
   */
  private fun expandToApp(conversationId: Long?, settingsSection: String? = null) {
    if (showing == 0L) return
    val controller = controller ?: return
    val runtime = runtimeOrNull() ?: return
    val known = conversationId ?: runtime.sessionConversationId.value
    val sessionInFlight = runtime.sessionState.value.isBusy
    if (known != null || !sessionInFlight) {
      openApp(known, fresh = known == null, transferDraft = true, settingsSection = settingsSection)
      return
    }
    val stamp = showing
    scope.launch {
      val born = withTimeoutOrNull(ConversationWaitMillis) { runtime.sessionConversationId.filterNotNull().first() }
      // Chiusa nel frattempo: l'app non si apre da sola dopo che l'utente ha mandato via Aria.
      if (showing == stamp) {
        if (born != null) openApp(born, fresh = false, transferDraft = true, settingsSection = settingsSection)
        else controller.notice.value = "La conversazione si sta preparando. La bozza resta qui: riprova Apri in Aria."
      }
    }
  }

  /**
   * Porta davanti l'app. Con [conversationId] su quella conversazione (l'app non la ferma: e' la
   * stessa del lavoro in corso). Senza, [fresh] chiede una chat nuova senza fermare le altre.
   * Senza extra `MainActivity` non consuma nessuna richiesta e non tocca la chat aperta.
   */
  private fun openApp(conversationId: Long?, fresh: Boolean, transferDraft: Boolean = false, settingsSection: String? = null) {
    val intent = Intent(context, MainActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    when {
      conversationId != null -> intent.putExtra(AssistantNotifications.EXTRA_CONVERSATION, conversationId)
      fresh -> intent.putExtra(MainActivity.EXTRA_NEW, true)
    }
    val token = if (transferDraft) controller?.handoff(conversationId) else null
    token?.let { intent.putExtra(DraftHandoffs.EXTRA, it) }
    settingsSection?.let { intent.putExtra(DraftHandoffs.SETTINGS_EXTRA, it) }
    // Lancio normale anche qui, per lo stesso motivo del reindirizzamento in onShow: una sola
    // MainActivity, nel suo task. Con startAssistantActivity l'app espansa viveva in un task
    // "assistant" a parte, e da li' il tasto di accensione non trovava piu' la chat davanti. Il
    // servizio di sessione e' legato dal sistema con il permesso di aprire activity dallo sfondo.
    // Le impostazioni (le chiavi) non si aprono dietro lo schermo bloccato: prima si chiede lo sblocco.
    val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    val target = if (settingsSection != null && locked) SbloccaPrimaActivity.intent(context, intent) else intent
    runCatching { context.startActivity(target) }.onFailure { token?.let(DraftHandoffs::discard); return }
    hide()
  }

  private fun onChip(chip: AnswerChip) {
    when (chip.id) {
      AriaChips.URL -> chip.value?.let { runCatching { startAssistantActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; hide() }
      AriaChips.APP -> chip.value?.let { openApp(context, it); hide() }
      AriaChips.CONVERSATION -> chip.value?.toLongOrNull()?.let { expandToApp(it) }
      AriaChips.SETTINGS -> if (chip.value == "assistente") { AssistantRole.openSettings(context); hide() } else expandToApp(null, settingsSection = chip.value ?: "")
      AriaChips.PLACE -> chip.value?.let { controller?.ask("E a $it?") }
      AriaChips.REMINDER -> expandToApp(null)
      else -> Unit
    }
  }

  internal companion object {
    /**
     * F12.pampai.8a · Il modo della tastiera per la finestra del pop-up: `ADJUST_NOTHING` (P-80) da Android 11, dove
     * gli inset della tastiera arrivano comunque; su Android 10 `ADJUST_RESIZE`, senza cui il pop-up finirebbe sotto la
     * tastiera.
     */
    fun sessionSoftInputMode(sdk: Int): Int =
      if (sdk >= Build.VERSION_CODES.R) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE

    /** Quanto aspettare che nasca la conversazione di una domanda appena partita, prima di aprire l'app. */
    const val ConversationWaitMillis = 1_000L

    /** Lo stamp di un'apparizione che aspetta l'avvio dei dati: non zero (a schermo), non uno del controller. */
    const val WaitingStamp = -1L

    /** Quanto si riguarda se il blocco e' comparso dopo che lo schermo si e' spento o riacceso: 50 volte ogni 40 ms, due secondi. */
    const val LockLooks = 50
    const val LockLookEvery = 40L

    /** Ogni quanto si guarda se il telefono va a dormire, col pop-up aperto: lo schermo ci mette quasi mezzo secondo a sfumare. */
    const val SleepLookEvery = 100L
  }
}
