package dev.pampa.pampai.core.assistant.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.AiToolClient
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.BridgeNegotiation
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.tools.ACTIONS_OFF
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "RemoteCatalogs"

/** Il ponte non distingue un elenco mancante da uno scritto in una versione che non sa leggere. */
enum class CatalogIssue { UNREADABLE, EMPTY, CONFLICT, INVALID }

/** Un'app Pampa vista dal bridge: c'e', risponde, quanti tool porta. */
data class ConnectedApp(
  val packageName: String,
  val label: String,
  val domain: String,
  val version: String,
  val availability: RemoteAvailability,
  val toolCount: Int,
  val hint: String?,
  val catalogIssue: CatalogIssue? = null,
) {
  val readyForAria: Boolean get() = availability == RemoteAvailability.INSTALLED_OK && toolCount > 0
}

/**
 * Le app collegate: all'avvio (e a ogni app installata, aggiornata o rimossa) si cercano i
 * provider con il meta-data del bridge, si leggono i cataloghi e si montano nel registry di Aria.
 * Niente cache su disco: un catalogo e' una chiamata Binder locale, e un catalogo vecchio dopo un
 * aggiornamento dell'app sarebbe peggio di nessuno.
 */
@Singleton
class RemoteCatalogs @Inject constructor(
  @ApplicationContext private val context: Context,
  private val registryHolder: RegistryHolder,
  /** Che build e': nella PampAI di prova le scritture verso le app vere sono spente (PA-24, [ProvaWrites]). */
  private val variant: PampaiVariant,
) {

  private val client = AiToolClient(context)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lock = Mutex()
  private val stateFlow = MutableStateFlow<List<ConnectedApp>>(emptyList())
  val state: StateFlow<List<ConnectedApp>> = stateFlow

  private val refreshing = MutableStateFlow(false)
  val isRefreshing: StateFlow<Boolean> = refreshing

  private val host: RemoteToolHost<PampaiToolContext> = AriaRemoteToolHost

  private var started = false

  /** Parte una volta per processo: il primo giro e il ricevitore dei pacchetti. */
  fun start() {
    if (started) return
    started = true
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_PACKAGE_ADDED)
      addAction(Intent.ACTION_PACKAGE_REPLACED)
      addAction(Intent.ACTION_PACKAGE_REMOVED)
      addDataScheme("package")
    }
    runCatching {
      context.registerReceiver(
        object : BroadcastReceiver() {
          override fun onReceive(context: Context, intent: Intent) {
            refreshAsync()
          }
        },
        filter,
      )
    }
    refreshAsync()
  }

  fun refreshAsync() {
    // Un giro fallito lascia il catalogo di prima: almeno che resti scritto perche'. (Due build
    // della stessa app non arrivano piu' qui: il registry ne monta una e lascia fuori l'altra.)
    scope.launch { runCatching { refresh() }.onFailure { Log.w(TAG, "app collegate non aggiornate", it) } }
  }

  suspend fun refresh() = lock.withLock {
    refreshing.value = true
    try {
      val hosts = client.discover().filter { it.packageName != context.packageName }
      val prepared = hosts.map { host ->
        val availability = client.availability(host)
        val catalog = if (availability == RemoteAvailability.NO_PERMISSION || availability == RemoteAvailability.NOT_INSTALLED) null else client.catalog(host)
        val agreement = catalog?.let { client.negotiation(it.authority) } ?: BridgeNegotiation()
        prepareHost(host.packageName, host.label, availability, catalog, agreement, client, this.host, variant)
      }
      val conflicts = mutableSetOf<RemoteToolSet<PampaiToolContext>>()
      registryHolder.setRemote(prepared.mapNotNull { it.mounted }, prepared.mapNotNull { it.assistCaller }) { conflicts += it }
      // Conta il set accettato, non il pacchetto: una stessa app può avere più provider.
      val mounted = registryHolder.catalog.value.rawSets.toSet()
      stateFlow.value = prepared.map { (set, app) ->
        if (set == null || set in mounted || set.tools.isEmpty()) app
        else if (app.availability != RemoteAvailability.INSTALLED_OK) app.copy(toolCount = 0)
        else app.copy(availability = RemoteAvailability.NOT_READY, toolCount = 0,
          catalogIssue = if (set in conflicts) CatalogIssue.CONFLICT else CatalogIssue.INVALID)
      }.sortedBy { it.label }
    } finally {
      refreshing.value = false
    }
  }
}

/**
 * Un'app collegata preparata: il set per la chat ([mounted], col ponte delle fonti), cosa mostrare nelle impostazioni
 * ([app]) e il set per le domande che l'app fa ad Aria **sui propri dati** ([assistCaller]): per le fonti protette quello
 * di sola lettura (C3, [assistCallerSet]); per le altre app (F12.pampai.4d) lo stesso ponte del set montato
 * ([SourceBridgeCalls] dentro [ProvaWrites.guard]) con le sole scritture confermate in piu' ([assistAppSet]).
 */
internal data class PreparedHost<C>(
  val mounted: RemoteToolSet<C>?,
  val app: ConnectedApp,
  val assistCaller: RemoteToolSet<C>? = null,
)

internal fun <C> prepareHost(
  packageName: String,
  label: String,
  availability: RemoteAvailability,
  catalog: RemoteCatalog?,
  agreement: BridgeNegotiation,
  calls: BridgeCalls,
  host: RemoteToolHost<C>,
  variant: PampaiVariant,
): PreparedHost<C> {
  val gated = catalog?.let { SourceBridgePolicy.catalog(it, agreement) }
  val mounted = gated?.let { mount(SourceBridgeCalls(calls, it), it, host, variant, raw = catalog) }
  val assistCaller = when {
    catalog == null || gated == null -> null
    // C3: ClasseViva e Fluidify restano di sola lettura nelle domande delle app, anche sui propri dati.
    SourceBridgePolicy.protectedSource(catalog) || SourceBridgePolicy.protectedSource(gated) ->
      assistCallerSet(calls, gated, catalog, host, variant)
    // F12.pampai.4d: le altre app (Pampa Mail) riusano il ponte del set montato, sotto PA-24.
    else -> assistAppSet(calls, gated, catalog, host, variant)
  }
  val issue = when {
    availability != RemoteAvailability.INSTALLED_OK -> null
    mounted == null -> CatalogIssue.UNREADABLE
    mounted.tools.isEmpty() -> CatalogIssue.EMPTY
    else -> null
  }
  val app = ConnectedApp(
    packageName = packageName,
    label = catalog?.appLabel ?: label,
    domain = catalog?.domain ?: packageName.substringAfterLast('.'),
    version = catalog?.appVersion ?: "",
    availability = if (issue == null) availability else RemoteAvailability.NOT_READY,
    toolCount = mounted?.tools?.size ?: 0,
    hint = catalog?.hint,
    catalogIssue = issue,
  )
  return PreparedHost(mounted, app, assistCaller)
}

/**
 * F12.pampai.4a1 · C3: il set di una fonte protetta (ClasseViva, Fluidify) per le domande che l'app fa ad Aria sui
 * **propri** dati. Il ponte e' di sola lettura ([AssistCallerReadBridgeCalls]) dentro la guardia di PA-24
 * ([ProvaWrites.guard]); i segni di scrittura del catalogo grezzo non si abbassano mai (`action`, `needsConfirmation`,
 * `longRunning` del grezzo **o** del normalizzato): uno strumento nuovo che scrive resta una scrittura, e la tabella delle
 * domande delle app lo tiene fuori. La chat di PampAI non lo usa (resta su [SourceBridgeCalls]).
 */
internal fun <C> assistCallerSet(
  calls: BridgeCalls,
  gated: RemoteCatalog,
  raw: RemoteCatalog,
  host: RemoteToolHost<C>,
  variant: PampaiVariant,
): RemoteToolSet<C> {
  val flagged = flaggedForAssist(gated, raw)
  val bridge = ProvaWrites.guard(AssistCallerReadBridgeCalls(calls, flagged, raw), flagged, variant, raw)
  return RemoteToolSet.of(bridge, ProvaWrites.offered(variant, flagged, raw), host)
}

/**
 * F12.pampai.4d (P-02, M-15) · Il set di un'app **non protetta** (Pampa Mail, Fluid Weather) per le domande che fa ad Aria
 * sui propri dati. Il ponte e' quello del set montato della chat ([SourceBridgeCalls] dentro la guardia di PA-24,
 * [ProvaWrites.guard]), cosi' `describe` e `run(confirmed = true)` arrivano davvero all'app quando la tabella delle
 * domande ammette una scrittura confermata. Sopra c'e' [AssistCallerAppBridgeCalls]: le letture restano quelle di
 * [AssistCallerReadBridgeCalls] (un lavoro lungo inatteso si annulla, promessa 3); delle scritture passano solo quelle
 * confermate e non lunghe del catalogo. Nella PampAI di prova, verso un'app vera, le scritture restano fuori dal catalogo
 * offerto e ferme sul ponte (PA-24); verso le build `.debug`/`.dev` vanno.
 */
internal fun <C> assistAppSet(
  calls: BridgeCalls,
  gated: RemoteCatalog,
  raw: RemoteCatalog,
  host: RemoteToolHost<C>,
  variant: PampaiVariant,
): RemoteToolSet<C> {
  val flagged = flaggedForAssist(gated, raw)
  val bridge = ProvaWrites.guard(AssistCallerAppBridgeCalls(SourceBridgeCalls(calls, gated), flagged, raw), flagged, variant, raw)
  return RemoteToolSet.of(bridge, ProvaWrites.offered(variant, flagged, raw), host)
}

/** I segni di scrittura del catalogo grezzo non si abbassano mai (`action`, `needsConfirmation`, `longRunning`). */
private fun flaggedForAssist(gated: RemoteCatalog, raw: RemoteCatalog): RemoteCatalog = gated.copy(
  tools = gated.tools.map { tool ->
    val original = raw.tools.firstOrNull { it.name == tool.name }
    tool.copy(
      action = tool.action || original?.action == true,
      needsConfirmation = tool.needsConfirmation || original?.needsConfirmation == true,
      longRunning = tool.longRunning || original?.longRunning == true,
    )
  },
)

/**
 * Il set di strumenti di un'app collegata, come si monta nel registry di Aria. Nella PampAI di prova (PA-24, [ProvaWrites]),
 * per un'app vera: gli strumenti che scrivono **non si offrono** (il catalogo montato e' senza di loro) e una chiamata che
 * arriva lo stesso al ponte **non parte** (le chiamate passano dalla guardia).
 */
internal fun <C> mount(
  calls: BridgeCalls,
  gated: RemoteCatalog,
  host: RemoteToolHost<C>,
  variant: PampaiVariant,
  raw: RemoteCatalog = gated,
): RemoteToolSet<C> =
  RemoteToolSet.of(mountedCalls(calls, gated, variant, raw), ProvaWrites.offered(variant, gated, raw).withoutNotReady(), host)

/**
 * Uscita 2.0.0 · Le azioni di un'app che da qui non possono ancora riuscire. Per creare, rinominare o riempire una playlist Aria
 * deve prima leggere l'account e la playlist, ma in una domanda d'azione quelle letture sono vietate (`TurnPrivacy.read`): si
 * fallirebbe **dopo** il si' della persona. Finche' non funzionano non si offrono, e Aria dice subito che non puo'.
 * Per rimetterle basta togliere questo filtro.
 */
private val NOT_READY = mapOf("fluidify" to setOf("playlist_create", "playlist_rename", "playlist_append"))

private fun RemoteCatalog.withoutNotReady(): RemoteCatalog =
  NOT_READY[domain]?.let { names -> copy(tools = tools.filterNot { it.name in names }) } ?: this

/** Le chiamate verso l'ospite di [gated] che il set montato usa: con la guardia delle scritture nella PampAI di prova. */
internal fun mountedCalls(
  calls: BridgeCalls,
  gated: RemoteCatalog,
  variant: PampaiVariant,
  raw: RemoteCatalog = gated,
): BridgeCalls =
  ProvaWrites.guard(calls, gated, variant, raw)

/**
 * Come i tool remoti chiedono conferma, parlano e rispettano l'interruttore delle azioni: con il contesto di Aria. Il catalogo
 * di un'app non dice (ancora) se un'azione si puo' annullare: finche' non si sa, il si' vale solo col tocco (2.0.1, G1).
 */
internal object AriaRemoteToolHost : RemoteToolHost<PampaiToolContext> {
  override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? = ctx.confirmOnScreen(toolName, text.title, text.detail)
  override fun language(ctx: PampaiToolContext): String = ctx.language
  override fun actionsEnabled(ctx: PampaiToolContext): Boolean = ctx.actionsEnabled
  override val actionsOffText: String get() = ACTIONS_OFF
}
