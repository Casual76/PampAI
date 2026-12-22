package dev.pampa.pampai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.assist.AppShortcuts
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.FreshStart
import dev.pampa.pampai.core.assistant.startup.usable
import dev.pampa.pampai.feature.assistant.session.DraftHandoffs
import dev.pampa.pampai.feature.assistant.EntryRequest
import dev.antigravity.fluidengine.aiui.aria.FluidAriaWarmUp
import dev.pampa.pampai.feature.assistant.PampaiRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.chat.AriaHapticLog
import dev.pampa.pampai.feature.assistant.chat.ChatFollowLogcat
import dev.pampa.pampai.feature.assistant.chat.LocalChatFollowLog
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * L'Activity. Hilt la inietta sul filo principale: niente che apra il database (la prova
 * `DataStartupWiringTest` lo controlla). Le pagine, che lo leggono, si disegnano solo con l'avvio
 * dei dati ([DataStartup]) usabile; il runtime, che lo legge, arriva pigro e si tocca solo dopo.
 * Prima: una pagina vuota, dopo un secondo «Sto preparando le conversazioni…»; se l'avvio fallisce,
 * il perche' e «Riprova» ([StartupPage]), senza toccare un DAO, e se la causa non passa anche
 * «Ricomincia con un archivio nuovo» ([FreshStart], solo dopo una conferma). Con i dati pronti, sopra le
 * pagine, gli avvisi sull'archivio ([DataNotices]): il problema di adesso e la storia, separati.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

  @Inject lateinit var dataStartup: DataStartup
  @Inject lateinit var engineSettings: EngineSettingsStore
  @Inject lateinit var pampaiSettings: PampaiSettingsStore
  @Inject lateinit var runtime: dagger.Lazy<AssistantRuntime>
  @Inject lateinit var permissions: PermissionGate
  // Pigri: leggono dei piccoli file accanto ai database, e si chiedono su IO.
  @Inject lateinit var recovery: dagger.Lazy<DatabaseRecovery>
  @Inject lateinit var freshStart: dagger.Lazy<FreshStart>

  @Inject lateinit var alertsOffer: AlertsOffer

  /** Fra onResume e onPause: va nel runtime appena l'avvio dei dati e' finito. */
  private var visible = false

  /** La richiesta di permesso che il dialogo di sistema sta mostrando, per rispondere al tool giusto. */
  private var pendingPermissionId: Long? = null
  private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
    val id = pendingPermissionId
    pendingPermissionId = null
    if (id != null) permissions.resolve(id, result.isNotEmpty() && result.values.all { granted -> granted })
    // La chat può essere stata fermata mentre il dialogo di sistema era ancora sullo schermo.
    permissions.pending.value?.let(::showPermission)
  }

  /** Conserva la richiesta pendente attraverso rotazioni durante `DataStartup` lento fino al consumo (K10). */
  private fun showPermission(request: PermissionGate.Request) {
    if (pendingPermissionId != null || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
    if (request.id != permissions.pending.value?.id) return
    pendingPermissionId = request.id
    permissionLauncher.launch(request.permissions.toTypedArray())
    permissions.shown(request.id)
  }

  private val entryHolder: EntryHolderViewModel by viewModels()

  /** PA-08: le risorse in italiano anche sotto Android 13 (da li' in su lo fa la lingua dell'app). */
  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(newBase)
    PampaiLanguage.applyTo(this, newBase)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    navigationBarScrimOff()
    AppShortcuts.publish(this)
    entryHolder.created(entryOf(intent), isReplay(savedInstanceState, intent))
    // Di solito l'ha gia' fatto partire l'applicazione: qui si aspetta che finisca (su IO, non qui).
    // Se fallisce, il runtime aspetta il giro che riesce (il «Riprova» della pagina).
    lifecycleScope.launch {
      dataStartup.ensureStarted()
      dataStartup.state.first { it.usable }
      syncForeground()
    }
    // Un tool che gira nel service chiede un permesso: il dialogo lo mostra l'Activity, se e' davanti.
    lifecycleScope.launch {
      lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
        permissions.pending.collect { request -> request?.let(::showPermission) }
      }
    }
    setContent {
      val engine by engineSettings.settings.collectAsState(initial = EngineSettings())
      // Prima di tutto l'avvio dei dati: le pagine leggono il database, e se lo aprissero loro la
      // migrazione girerebbe qui, sul filo principale. Finche' non e' usabile, la pagina d'avvio.
      val startup by dataStartup.state.collectAsState()
      var waitedLong by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        delay(STARTUP_WAIT_NOTICE_MILLIS)
        waitedLong = true
      }
      // La prima schermata dipende da una lettura su disco: meglio un fotogramma vuoto che
      // l'onboarding che lampeggia davanti a chi l'ha gia' fatto.
      val pampai by produceState<PampaiSettings?>(initialValue = null) {
        value = pampaiSettings.settings.first()
      }
      val request by entryHolder.pending.collectAsState()
      val notices by produceState<DatabaseRecovery?>(initialValue = null) { value = withContext(Dispatchers.IO) { recovery.get() } }
      // Il nome dell'archivio di adesso, per il dialogo di «Ricomincia»: si legge quando serve, e tutto su
      // IO, anche la costruzione (FreshStart porta con se' DatabaseRecovery, che legge dei file).
      val archiveName by produceState<String?>(initialValue = null, startup) {
        value = if (startup is DataStartupState.Failed) withContext(Dispatchers.IO) { freshStart.get().archiveInUse() } else null
      }
      var freshStartError by remember { mutableStateOf<String?>(null) }
      // Vero mentre «Ricomincia» lavora: i pulsanti si spengono, e un secondo tocco non parte.
      var switching by remember { mutableStateOf(false) }
      PampaiTheme(settings = engine) {
        // F12.pampai.6a (PA-07, NB3): precompila il programma AGSL della Perla fuori schermo e a finestra ferma, sia
        // durante StartupPage sia negli avvii a caldo (non disegna, non occupa spazio, non tocca il database).
        FluidAriaWarmUp()
        val screen = startupScreen(startup, waitedLong)
        if (screen == StartupScreen.Ready) {
          Box(Modifier.fillMaxSize()) {
            pampai?.let {
              // F12.pampai.6b1 (§ 10.1): il registro dell'aptica nel logcat (tag AriaHaptics), solo in debug e prova.
              AriaHapticLog(enabled = BuildConfig.TEST_VARIANT) {
                // Correzioni dopo il collaudo sul Tab S9, giro 2 (riga 2): il registro del fondo della chat (tag ChatFollow),
                // solo nella `debug` (`BuildConfig.DEBUG` e' falso nella `prova`, che non e' debuggable, e nella release).
                CompositionLocalProvider(LocalChatFollowLog provides if (BuildConfig.DEBUG) ChatFollowLogcat else null) {
                  PampaiRoot(
                    startAtOnboarding = !it.onboardingDone,
                    entry = request,
                    onEntryConsumed = entryHolder::consume,
                  )
                }
              }
            }
            notices?.let { DataNotices(it, Modifier.align(Alignment.TopCenter).statusBarsPadding()) }
          }
        } else {
          StartupPage(
            screen = screen,
            busy = switching,
            onRetry = {
              if (!switching) {
                waitedLong = true
                freshStartError = null
                lifecycleScope.launch { dataStartup.ensureStarted() }
              }
            },
            archiveName = archiveName,
            freshStartError = freshStartError,
            onFreshStart = { confirmed ->
              // Il fallimento esatto per cui il dialogo e' stato aperto (quarto giro, B2):
              // «Ricomincia» vale solo per lui. Gli avvisi li rilegge confirm, su IO.
              if (!switching) {
                switching = true
                lifecycleScope.launch {
                  try {
                    freshStartError = withContext(Dispatchers.IO) { freshStart.get().confirm(confirmed.notice, confirmed) }
                  } finally {
                    switching = false
                  }
                }
              }
            },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    entryOf(intent)?.let(entryHolder::accept)
  }

  override fun onStart() {
    super.onStart()
    permissions.attach(this, true)
  }

  /** In pausa PampAI è già dietro: fra la pausa e l'arresto passa anche un secondo, e quello che finisce lì va detto. */
  override fun onResume() {
    super.onResume()
    shown(true)
  }

  override fun onPause() {
    shown(false)
    super.onPause()
  }

  override fun onStop() {
    permissions.attach(this, false)
    offerAlerts()
    super.onStop()
  }

  override fun onDestroy() {
    shown(false)
    permissions.attach(this, false)
    super.onDestroy()
  }

  private fun shown(now: Boolean) {
    visible = now
    syncForeground()
  }

  /**
   * F12.pampai.6d · Si è usciti da PampAI: se Aria sta rispondendo, al ritorno la chat chiede se avvisare ([AlertsOffer]).
   * Non è un'uscita una rotazione o un altro cambio di configurazione, né un foglio o un dialogo aperto da qui. I dialoghi
   * dei permessi e il pop-up di Aria lasciano l'Activity visibile: `onStop` non arriva proprio. Se davanti c'è già un'altra
   * `MainActivity`, in PampAI si è ancora.
   */
  private fun offerAlerts() {
    if (isChangingConfigurations || awaitingResult || pendingPermissionId != null || !dataStartup.usable) return
    val runtime = runtime.get()
    if (runtime.appInForeground) return
    // Le notifiche possono essersi accese dentro PampAI: uscendo l'avanzamento deve vedersi.
    runtime.alertsTurnedOn()
    val answering = runtime.chatAnswering
    runtime.scope.launch { alertsOffer.left(answering) }
  }

  /** Vero mentre è aperto un foglio chiesto da PampAI: file, foto, fotocamera, scanner, impostazioni delle notifiche. */
  private var awaitingResult = false

  @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
  override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
    super.startActivityForResult(intent, requestCode, options)
    if (requestCode >= 0) awaitingResult = true
  }

  @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    // Prima di super: chi riceve il risultato può aprire subito un altro foglio.
    awaitingResult = false
    super.onActivityResult(requestCode, resultCode, data)
  }

  /**
   * Il runtime legge il database: si crea solo con l'avvio dei dati usabile (prima, nessuna pagina lo
   * usa; dopo un avvio fallito non si crea, e il «Riprova» lo rimette in strada).
   */
  private fun syncForeground() {
    if (dataStartup.usable) runtime.get().appShown(this, visible)
  }

  companion object {
    /**
     * Vero se Android ricrea l'Activity con un intent che ha già consegnato: c'è uno stato salvato, oppure si torna dalle
     * app recenti, dove lo stato può mancare. L'intent arriva di nuovo intero, anche con gli extra tolti da [entryOf].
     */
    internal fun isReplay(savedInstanceState: Bundle?, intent: Intent?): Boolean =
      savedInstanceState != null || ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

    /**
     * F12.pampai.4a1 (C10): solo la home di PampAI, da qualunque pagina (l'Activity di passaggio dell'assistenza per
     * `AiAssistChatLink.Target.Home`): nessuna conversazione si apre o cambia.
     */
    const val EXTRA_HOME = "dev.pampa.pampai.extra.HOME"

    /**
     * Legge la richiesta e la toglie dall'intent. Una rotazione ricrea l'Activity con lo stesso
     * intent: senza questo ogni giro produrrebbe uno stamp nuovo, e il microfono ripartirebbe (o il
     * testo condiviso si riallegherebbe) da solo.
     */
    internal fun entryOf(intent: Intent?): EntryRequest? {
      intent ?: return null
      return runCatching {
        val conversation = intent.getLongExtra(AssistantNotifications.EXTRA_CONVERSATION, -1L)
          .takeIf { it > 0 || it < -2L } // Le chiavi provvisorie sono validate dal runtime di questo processo.
        val voice = intent.getBooleanExtra(EXTRA_VOICE, false)
        val newChat = intent.getBooleanExtra(EXTRA_NEW, false)
        val last = intent.getBooleanExtra(EXTRA_LAST, false)
        val handoff = intent.getStringExtra(DraftHandoffs.EXTRA)
        if (handoff != null && !DraftHandoffs.canClaim(handoff, conversation)) return@runCatching null
        val settingsSection = intent.getStringExtra(DraftHandoffs.SETTINGS_EXTRA)
        val shared = sharedOf(intent)
        val rawChat = intent.getStringExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT)?.takeIf { it.isNotBlank() }
        val rawApp = intent.getStringExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP)?.takeIf { it.isNotBlank() }
        val ticket = intent.getStringExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET)?.takeIf { it.isNotBlank() }
        // L1 (C10/K10): la chat solo col biglietto una tantum dell'Activity di passaggio, che ha verificato chi chiama e la
        // chat; gli extra da soli (un'app che apre direttamente questa Activity esportata) portano alla home.
        val claimed = dev.pampa.pampai.assist.AssistGateHandoff.claim(ticket)
        val assistChat = claimed?.chatId
        val assistApp = claimed?.app
        val forged = claimed == null && (rawChat != null || rawApp != null || ticket != null)
        val home = intent.getBooleanExtra(EXTRA_HOME, false) || forged
        if (conversation == null && !voice && !newChat && !last && shared == null && handoff == null && !home && assistChat == null && assistApp == null) {
          return@runCatching null
        }
        listOf(
          AssistantNotifications.EXTRA_CONVERSATION,
          EXTRA_VOICE,
          EXTRA_NEW,
          EXTRA_LAST,
          EXTRA_HOME,
          dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT,
          dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP,
          dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET,
          Intent.EXTRA_TEXT,
          Intent.EXTRA_STREAM,
          Intent.EXTRA_PROCESS_TEXT,
          Intent.EXTRA_PROCESS_TEXT_READONLY,
        )
          .filterNot { handoff != null && it == AssistantNotifications.EXTRA_CONVERSATION }
          .forEach(intent::removeExtra)
        EntryRequest(
          handoffToken = handoff,
          settingsSection = settingsSection,
          conversationId = conversation,
          voice = voice,
          newChat = newChat,
          last = last,
          sharedText = shared?.first,
          sharedUris = shared?.second.orEmpty(),
          home = home,
          assistChatId = assistChat,
          assistApp = assistApp,
        )
      }.getOrElse {
        runCatching { intent.replaceExtras(null as Bundle?) }
        null
      }
    }

    /**
     * "Condividi con Aria": il testo e i file dell'intent, se e' una condivisione. "Chiedi ad Aria" su un testo selezionato e'
     * la stessa cosa, col solo testo. All'app che lo manda non torna niente: PampAI si apre nel suo task, e Android le dice
     * subito che non c'e' una risposta.
     */
    private fun sharedOf(intent: Intent): Pair<String?, List<Uri>>? {
      if (intent.action == Intent.ACTION_PROCESS_TEXT) return textOf(intent, Intent.EXTRA_PROCESS_TEXT)?.let { it to emptyList() }
      val single = intent.action == Intent.ACTION_SEND
      val multiple = intent.action == Intent.ACTION_SEND_MULTIPLE
      if (!single && !multiple) return null
      val text = textOf(intent, Intent.EXTRA_TEXT)
      val uris: List<Uri> = when {
        single -> listOfNotNull(streamOf(intent))
        else -> streamsOf(intent)
      }
      if (text == null && uris.isEmpty()) return null
      return text to uris.take(5)
    }

    /** Anche un testo con gli stili (grassetti, link), che non e' una `String`. */
    private fun textOf(intent: Intent, extra: String): String? = intent.getCharSequenceExtra(extra)?.toString()?.takeIf { it.isNotBlank() }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? =
      if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsOf(intent: Intent): List<Uri> =
      (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()

    const val EXTRA_VOICE = "dev.pampa.pampai.extra.VOICE"
    const val EXTRA_NEW = "dev.pampa.pampai.extra.NEW"
    const val EXTRA_LAST = "dev.pampa.pampai.extra.LAST"
  }
}

/**
 * Conserva `EntryRequest` pendente in un `ViewModel` di Activity (nessuna dipendenza da Room/Hilt)
 * cosi' la rotazione durante `DataStartup` lento non perde il deep-link, e dopo il consumo non lo riattiva (K10).
 */
internal class EntryHolderViewModel(
  private val saved: androidx.lifecycle.SavedStateHandle,
) : ViewModel() {
  private val _pending = MutableStateFlow<EntryRequest?>(null)
  val pending: StateFlow<EntryRequest?> = _pending.asStateFlow()

  private var consumedStamp: Long = 0L

  // Il compito ripristina il marcatore anche se Android ha distrutto l'Activity e il ViewModel.
  // Solo nello stesso processo il runtime conserva ancora la selezione della chat.
  private companion object {
    val process = java.util.UUID.randomUUID().toString()
    const val PROCESS_KEY = "pampai.entry.process"

    /** C'è finché la richiesta della prima apertura non è stata usata dalle pagine. */
    const val WAITING_KEY = "pampai.entry.waiting"

    /** Dove porta la richiesta in attesa ([destinationOf]), finché le pagine non l'hanno usata. */
    const val DESTINATION_KEY = "pampai.entry.destination"
    const val CHAT = "chat:"
    const val HOME = "home"
    const val LAST = "last"
    const val NEW = "new"

    /**
     * La destinazione di [request] da tenere nello stato salvato: una chat, l'ultima, una nuova o la home. Mai il microfono,
     * un testo o dei file condivisi, una bozza, né la chat aperta col biglietto di un'altra app: quelli valgono una volta sola,
     * in questo processo.
     */
    fun destinationOf(request: EntryRequest): String? = when {
      request.assistChatId != null || request.assistApp != null -> null
      request.conversationId != null -> CHAT + request.conversationId
      request.sharedText != null || request.sharedUris.isNotEmpty() || request.handoffToken != null -> null
      request.last -> LAST
      request.home -> HOME
      request.newChat -> NEW
      else -> null
    }

    /** La richiesta di una destinazione salvata. Le chiavi negative delle chat valgono solo nel processo che le ha date. */
    fun requestFor(destination: String?, sameProcess: Boolean): EntryRequest? = when (destination) {
      HOME -> EntryRequest(home = true)
      LAST -> EntryRequest(last = true)
      NEW -> EntryRequest(newChat = true)
      else -> destination?.takeIf { it.startsWith(CHAT) }?.removePrefix(CHAT)?.toLongOrNull()
        ?.takeIf { it > 0 || sameProcess }?.let { EntryRequest(conversationId = it) }
    }
  }
  private var created = false

  /**
   * La prima `onCreate` di questa Activity. Un intent già servito ([replayed], o uno stato lasciato da un altro processo) non
   * si serve di nuovo. Se invece la sua richiesta non era mai arrivata alle pagine si serve adesso, ma senza riaprire il
   * microfono da solo. Lo stesso per un ingresso arrivato dopo e mai usato (un avviso appena toccato): si va dove portava.
   */
  fun created(request: EntryRequest?, replayed: Boolean = false) {
    if (created) return
    created = true
    val previous = saved.get<String>(PROCESS_KEY)
    saved[PROCESS_KEY] = process
    val fresh = when {
      !replayed && (previous == null || previous == process) -> request
      saved.contains(WAITING_KEY) -> request?.takeUnless { it.voice }
      else -> requestFor(saved.get<String>(DESTINATION_KEY), sameProcess = previous == process)
    }
    if (fresh != null || previous != process) accept(fresh ?: EntryRequest(newChat = true))
    // Solo per l'intent di questa Activity: una destinazione salvata non rimette in gioco quello vecchio.
    if (fresh != null && fresh === request) saved[WAITING_KEY] = process
  }

  fun accept(request: EntryRequest?) {
    if (request != null && request.stamp != consumedStamp) {
      saved.remove<String>(WAITING_KEY)
      saved[DESTINATION_KEY] = destinationOf(request)
      _pending.value = request
    }
  }

  fun consume(stamp: Long) {
    consumedStamp = stamp
    if (_pending.value?.stamp == stamp) {
      saved.remove<String>(WAITING_KEY)
      saved.remove<String>(DESTINATION_KEY)
      _pending.value = null
    }
  }
}
