package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.pampa.pampai.core.assistant.assist.transcribe.ModelApproval
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.ConsentChoiceException
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.PhotoAppState
import dev.pampa.pampai.core.assistant.assist.foto.PhotoEditSettings
import dev.pampa.pampai.core.assistant.assist.foto.PhotoModelApproval
import dev.pampa.pampai.core.assistant.assist.foto.RegoleFoto
import dev.pampa.pampai.core.assistant.assist.requireSaved
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.survivingDatabaseErrors
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stato di un'app nella pagina «App che usano PampAI». */
data class AssistAppItem(
  val packageName: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val installed: Boolean = false,
  val appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val fileConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val supportsPage: Boolean = false,
  val supportsFile: Boolean = false,
  val fileHostReady: Boolean = false,
  val memoryProposalAllowed: Boolean = true,
  val memoryAvailable: Boolean = true,
  val historyCount: Int = 0,
  val approvals: List<ModelApproval> = emptyList(),
  val correction: AiAssistConsentState? = null,
  val imageEdit: AiAssistConsentState? = null,
  val imageEditPerDay: Int = RegoleFoto.PER_GIORNO,
  val photoApprovals: List<PhotoModelApproval> = emptyList(),
  val isKeyboard: Boolean = false,
)

/**
 * ViewModel di «App che usano PampAI» (F12.pampai.4a2 § B, K6/K7/K9):
 * - osserva live le `SharedPreferences` dei consensi (`PampaiAssistHosting.CONSENTS`) + `refresh()` su `ON_RESUME`;
 * - usa la query aggregata `COUNT(*) GROUP BY app` di `AssistHistoryStore.observeAppCounts()` senza caricare testi;
 * - osserva `memoryRepository.observeVaultProblem()` disabilitando il toggle memoria se il vault e' illeggibile;
 * - sbloccare un'app la riporta a `NotAsked` (mai `Allowed`, K7); fra tocchi veloci vince l'ultimo ([choose]);
 * - gestisce sempre le eccezioni delle azioni utente esponendo [actionError] senza mai far crashare l'app (K6).
 */
@HiltViewModel
class AssistAppsViewModel internal constructor(
  context: Context,
  private val hostProvider: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revocations: AssistRevocationCoordinator,
  private val variant: PampaiVariant,
  private val transcription: TranscriptionSettings? = null,
  private val photoSettings: PhotoEditSettings? = null,
  private val writes: AssistPermissionWrites = AssistPermissionWrites(),
  /** Dove si prepara la lista. Le prove della pagina la vogliono sul loro thread. */
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

  @Inject constructor(
    @ApplicationContext context: Context,
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    revocations: AssistRevocationCoordinator,
    variant: PampaiVariant,
    transcription: TranscriptionSettings,
    photoSettings: PhotoEditSettings,
    writes: AssistPermissionWrites,
  ) : this(context, { hosting.host }, historyStore, memoryRepository, revocations, variant, transcription, photoSettings, writes)

  private val metaCache = AppMetaCache(context, hostProvider().policy)
  private val consentPrefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
  private val revision = MutableStateFlow(0)
  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val consentListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> bump() }

  private val host: AiAssistHost get() = hostProvider()

  init {
    consentPrefs.registerOnSharedPreferenceChangeListener(consentListener)
    viewModelScope.launch {
      runCatching { memoryRepository.ensureOpen() }
    }
  }

  override fun onCleared() {
    consentPrefs.unregisterOnSharedPreferenceChangeListener(consentListener)
    gone = true
    // Le domande erano ancora aperte: senza un sì il permesso resta.
    while (_permissionConfirm.value != null) dismissPermission()
    super.onCleared()
  }

  fun refresh() {
    bump()
  }

  fun clearActionError() {
    _actionError.value = null
  }

  private val modelStates = combine(
    transcription?.approvalChanges()?.survivingDatabaseErrors(emptyList(), "assist-models")
      ?: kotlinx.coroutines.flow.flowOf(emptyList()),
    photoSettings?.observeAppState()?.survivingDatabaseErrors(PhotoAppState(), "assist-photo-models")
      ?: kotlinx.coroutines.flow.flowOf(PhotoAppState()),
  ) { approvals, photoState -> approvals to photoState }

  val apps: StateFlow<List<AssistAppItem>> = combine(
    revision,
    historyStore.observeAppCounts().survivingDatabaseErrors(emptyList(), "assist-apps-history"),
    memoryRepository.observeBlockedApps().survivingDatabaseErrors(emptySet(), "assist-apps-memory"),
    memoryRepository.observeVaultProblem().survivingDatabaseErrors(null, "assist-apps-vault"),
    modelStates,
  ) { _, counts, blockedMemoryApps, vaultProblem, (approvals, photoState) ->
    val memoryAvailable = vaultProblem == null
    val policy = host.policy
    val historyByApp = counts.associateBy { it.app }
    val packages = linkedSetOf<String>()
    // Dall'elenco dell'engine solo le app installate: nomina anche app non ancora uscite. Le altre entrano qui sotto, per una
    // traccia vera (un consenso, una risposta, un blocco, un tetto): quelle scelte non si nascondono mai.
    packages.addAll(policy.apps.keys.filter(metaCache::isInstalled))
    if (variant.testBuild) {
      policy.apps.keys.forEach { base ->
        val debugPkg = "$base.debug"
        if (metaCache.isInstalled(debugPkg)) packages.add(debugPkg)
      }
    }
    packages.addAll(host.consents.known())
    packages.addAll(historyByApp.keys)
    packages.addAll(blockedMemoryApps)
    packages.addAll(approvals.map { it.pkg })
    packages.addAll(photoState.approvals.map { it.pkg })
    packages.addAll(photoState.perDayByApp.keys)

    packages.map { pkg ->
      val fallbackName = historyByApp[pkg]?.appName
      val meta = metaCache.resolve(pkg, fallbackName)
      AssistAppItem(
        packageName = pkg,
        label = meta.label,
        icon = meta.icon,
        installed = meta.installed,
        appConsent = host.consents.appConsent(pkg),
        pageConsent = host.consents.pageConsent(pkg),
        fileConsent = host.consents.fileConsent(pkg),
        supportsPage = policy.allows(pkg, AiAssistPolicy.ScopePage),
        supportsFile = policy.allows(pkg, AiAssistPolicy.ScopeFile),
        fileHostReady = host.files != null,
        memoryProposalAllowed = memoryAvailable && pkg !in blockedMemoryApps,
        memoryAvailable = memoryAvailable,
        historyCount = historyByApp[pkg]?.count ?: 0,
        approvals = approvals.filter { it.pkg == pkg },
        correction = if (policy.allows(pkg, AiAssistPolicy.ScopeCorrect) && host.parts.any { it is AiAssistCorrectHost })
          host.consents.needConsent(pkg, AiAssistError.NeedsCorrect) else null,
        imageEdit = if (policy.allows(pkg, AiAssistPolicy.ScopeImageEdit))
          host.consents.needConsent(pkg, AiAssistError.NeedsImageEdit) else null,
        imageEditPerDay = photoState.perDayByApp[pkg] ?: RegoleFoto.PER_GIORNO,
        photoApprovals = photoState.approvals.filter { it.pkg == pkg },
        isKeyboard = NotificheFoto.eTastiera(pkg),
      )
    }.sortedWith(
      compareByDescending<AssistAppItem> { it.appConsent == AiAssistConsentState.Allowed || it.historyCount > 0 }
        .thenByDescending { it.installed }
        .thenBy { it.label.lowercase() },
    )
  }
    .flowOn(io)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  suspend fun revocationWarning(pkg: String): String? = try {
    revocations.warning(pkg)
  } catch (_: Exception) {
    "Non è possibile leggere la spesa. La revoca annulla anche le trascrizioni in corso."
  }

  private suspend fun photoRevocationWarning(pkg: String): String? = try {
    revocations.photoWarning(pkg)
  } catch (_: Exception) {
    NotificheFoto.AVVISO_REVOCA
  }

  // ---- I permessi: Consenti, Chiedi, Nega

  /** Togliere un permesso ferma del lavoro in corso: si chiede prima, con [message]. */
  class PermissionConfirm internal constructor(
    val packageName: String, val permission: AssistPermission, val message: String, internal val ask: AssistPermissionWrites.Ask,
  )

  private val _permissionConfirm = MutableStateFlow<PermissionConfirm?>(null)
  val permissionConfirm: StateFlow<PermissionConfirm?> = _permissionConfirm.asStateFlow()

  /** Le domande ancora senza risposta, una alla volta: quella di un altro permesso non cancella quella di prima. */
  private val questions = ArrayList<PermissionConfirm>()
  private fun showQuestion() {
    questions.removeAll { !writes.isLast(it.ask) }
    _permissionConfirm.value = questions.firstOrNull()
  }

  /** La pagina non c'e' piu': nessuno puo' rispondere a una domanda. */
  private var gone = false

  /**
   * Un tocco su Consenti, Chiedi o Nega. Si passano tutti, anche quelli sul tasto acceso: se c'e' una scelta ancora da scrivere
   * il tasto acceso e' vecchio, e decide [AssistPermissionWrites] con l'ultima chiesta.
   */
  fun choose(packageName: String, permission: AssistPermission, next: AiAssistConsentState) {
    if (next == (writes.asked(packageName, permission) ?: stored(packageName, permission))) return
    val ask = writes.ask(packageName, permission, next)
    // Una domanda aperta su questo permesso parlava della scelta di prima.
    showQuestion()
    writes.inTurn(packageName) {
      if (!writes.isLast(ask)) return@inTurn
      val message = revokeMessage(ask)
      if (!writes.isLast(ask)) return@inTurn
      // Chi ha toccato «Nega» ed e' uscito ha negato: non resta un permesso aperto per una domanda che nessuno vede.
      if (message == null || gone) {
        write(ask)
      } else {
        questions += PermissionConfirm(packageName, permission, message, ask)
        showQuestion()
      }
    }
  }

  /** «Togli permesso». */
  fun confirmPermission() {
    val open = _permissionConfirm.value ?: return
    questions.remove(open)
    showQuestion()
    writes.inTurn(open.packageName) { if (writes.isLast(open.ask)) write(open.ask) }
  }

  /** «Annulla»: resta il permesso di prima. */
  fun dismissPermission() {
    val open = _permissionConfirm.value ?: return
    writes.done(open.ask)
    questions.remove(open)
    showQuestion()
  }

  private fun stored(packageName: String, permission: AssistPermission): AiAssistConsentState = host.consents.run {
    when (permission) {
      AssistPermission.APP -> appConsent(packageName)
      AssistPermission.PAGE -> pageConsent(packageName)
      AssistPermission.FILE -> fileConsent(packageName)
      AssistPermission.CORRECT -> needConsent(packageName, AiAssistError.NeedsCorrect)
      AssistPermission.IMAGE_EDIT -> needConsent(packageName, AiAssistError.NeedsImageEdit)
    }
  }

  /** Che cosa si ferma togliendo il permesso, o null. Togliere il blocco («Chiedi» dopo «Nega») non ferma niente. */
  private suspend fun revokeMessage(ask: AssistPermissionWrites.Ask): String? = when {
    ask.state == AiAssistConsentState.Allowed || stored(ask.packageName, ask.permission) == AiAssistConsentState.Denied -> null
    ask.permission == AssistPermission.APP -> revocationWarning(ask.packageName)
    ask.permission == AssistPermission.IMAGE_EDIT -> photoRevocationWarning(ask.packageName)
    else -> null
  }

  /** Dopo, riuscita o no, la pagina rilegge il registro: si vede sempre il permesso vero. */
  private suspend fun write(ask: AssistPermissionWrites.Ask) = try {
    val (packageName, next) = ask.packageName to ask.state
    guarded(failureOf(ask.permission)) {
      when (ask.permission) {
        AssistPermission.APP -> revocations.changeAppConsent(packageName, next)
        AssistPermission.IMAGE_EDIT -> revocations.changeImageEditConsent(packageName, next)
        AssistPermission.CORRECT -> withContext(Dispatchers.IO) { host.setNeedConsent(packageName, AiAssistError.NeedsCorrect, next).requireSaved() }
        AssistPermission.PAGE -> withContext(Dispatchers.IO) {
          host.setPageConsent(packageName, next)
          if (next != AiAssistConsentState.Allowed) historyStore.discardTimings(packageName)
        }
        AssistPermission.FILE -> withContext(Dispatchers.IO) { host.setFileConsent(packageName, next) }
      }
    }
  } finally {
    writes.done(ask)
  }

  private fun failureOf(permission: AssistPermission): String = when (permission) {
    AssistPermission.APP -> "Non sono riuscita ad aggiornare il permesso dell'app"
    AssistPermission.PAGE -> "Non sono riuscita ad aggiornare il permesso per la pagina"
    AssistPermission.FILE -> "Non sono riuscita ad aggiornare il permesso per i file"
    AssistPermission.CORRECT -> "Non sono riuscita ad aggiornare il permesso per la correzione"
    AssistPermission.IMAGE_EDIT -> "Non sono riuscita ad aggiornare il permesso per la modifica delle foto"
  }

  fun setImageEditPerDay(pkg: String, perDay: Int) {
    runAsyncAction("Non sono riuscita a salvare il limite giornaliero delle foto") {
      requireNotNull(photoSettings).setPerDay(pkg, perDay)
    }
  }

  fun revokePhotoApproval(approval: PhotoModelApproval) {
    runAsyncAction("Non sono riuscita a revocare il permesso per il modello foto") {
      requireNotNull(photoSettings).revokeApproval(approval)
    }
  }

  fun revokeApproval(approval: ModelApproval) {
    runAsyncAction("Non sono riuscita a revocare la scelta del prezzo") {
      requireNotNull(transcription).revoke(approval)
    }
  }

  fun setMemoryProposalAllowed(packageName: String, allowed: Boolean) {
    runAsyncAction("Non sono riuscita ad aggiornare il permesso memoria") {
      memoryRepository.setAppBlocked(packageName, !allowed)
    }
  }

  fun clearHistory(packageName: String) {
    runAsyncAction("Non sono riuscita a togliere la cronologia dell'app") {
      revocations.clearAppHistory(packageName)
    }
  }

  fun forgetMemories(packageName: String) {
    runAsyncAction("Non sono riuscita a togliere i ricordi dell'app") {
      revocations.forgetAppMemories(packageName)
    }
  }

  /** In fila coi permessi della stessa app: dopo «Dimentica» un tocco di prima non ne riporta uno. */
  fun forgetApp(packageName: String) {
    writes.inTurn(packageName) {
      guarded("Alcuni passi di «Dimentica l'app» non sono riusciti") { revocations.forgetApp(packageName) }
    }
  }

  private fun runAsyncAction(fallbackMessage: String, block: suspend () -> Unit) {
    viewModelScope.launch { guarded(fallbackMessage, block) }
  }

  private suspend fun guarded(fallbackMessage: String, block: suspend () -> Unit) {
    _actionError.value = null
    try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: ConsentChoiceException) {
      _actionError.value = e.userMessage
    } catch (e: Throwable) {
      _actionError.value = "$fallbackMessage. Riprova."
    } finally {
      bump()
    }
  }

  private fun bump() {
    revision.update { it + 1 }
  }
}
