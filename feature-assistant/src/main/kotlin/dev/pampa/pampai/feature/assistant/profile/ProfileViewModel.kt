package dev.pampa.pampai.feature.assistant.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pampa.pampai.core.assistant.durable.*
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.research.*
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

internal data class ProfileState(
  val loading: Boolean = true, val items: List<ProfileItem> = emptyList(),
  val areas: List<AreaConfiguration> = emptyList(), val exclusions: List<ProfileExclusion> = emptyList(),
  val candidates: List<SourceCandidate> = emptyList(), val detail: RetrievedProfile? = null,
  val grants: List<SourceGrant> = emptyList(), val plans: List<AreaReadPlan> = emptyList(),
  val connectedReads: List<ResearchRead> = emptyList(), val areaDraft: AreaDraft? = null,
  val busy: Boolean = false, val message: String? = null,
  val loadFailed: Boolean = false,
  val caps: List<BudgetCap> = emptyList(),
  val schedules: List<AreaScheduleStatus> = emptyList(),
  val vaultProblem: MemoryVaultProblem? = null,
) {
  /** Numero di esclusioni `unmapped` che tengono fermo il passaggio del profilo nella memoria unica. */
  val unmappedExclusionsCount: Int get() = exclusions.count { ProfileFieldLabels.isUnmappedForMigration(it) }
}

internal fun profileFailure(error: Throwable): String = when ((error as? ResearchUnavailable)?.code) {
  "ACCOUNT_MISMATCH", "AUTHORIZATION_CHANGED", "SCHOOL_SCOPE_MISMATCH" -> "L’account o l’autorizzazione è cambiata. Scegli di nuovo la fonte; nessun account è stato sostituito."
  "LOCAL_REVOKED", "SOURCE_REVOKED" -> "Fonte scollegata. Per usarla serve un nuovo collegamento esplicito."
  "BOUNDS_UNSUPPORTED" -> "Aggiornamenti sospesi: i limiti del modello non sono verificati. Scegli un modello supportato."
  else -> when (error) {
    is java.time.format.DateTimeParseException -> "Controlla le date: usa il formato AAAA-MM-GG."
    is NumberFormatException, is ArithmeticException -> "Controlla i numeri e il tetto di spesa: il valore non è valido."
    is IllegalArgumentException -> error.message ?: "Controlla i campi richiesti."
    else -> "Operazione non completata. La fonte può essere offline o richiedere l’accesso. Riprova senza cambiare account."
  }
}

/** No raw DAO, conversation draft or active-chat model writes are permitted here. */
@HiltViewModel
class ProfileViewModel private constructor(
  private val profile: ResearchProfile,
  private val sources: ResearchSources,
  val models: ModelSelection,
  private val setup: ResearchSetup,
  private val foundation: DurableFoundation,
  private val scheduler: ResearchScheduler,
  private val connections: ResearchConnections,
  private val memoryVaultProvider: () -> MemoryVault?,
) : ViewModel() {

  @Inject
  constructor(
    profile: ResearchProfile,
    sources: ResearchSources,
    models: ModelSelection,
    setup: ResearchSetup,
    foundation: DurableFoundation,
    scheduler: ResearchScheduler,
    connections: ResearchConnections,
    memoryVault: MemoryVault,
  ) : this(profile, sources, models, setup, foundation, scheduler, connections, { memoryVault })

  internal constructor(
    profile: ResearchProfile,
    sources: ResearchSources,
    models: ModelSelection,
    setup: ResearchSetup,
    foundation: DurableFoundation,
    scheduler: ResearchScheduler,
    connections: ResearchConnections,
  ) : this(profile, sources, models, setup, foundation, scheduler, connections, { null })
  private val mutable = MutableStateFlow(ProfileState())
  private val actions = Mutex()
  internal val state: StateFlow<ProfileState> = mutable.asStateFlow()
  private var observer: kotlinx.coroutines.Job? = null
  init {
    viewModelScope.launch {
      try { connections.reads.collect { rows -> mutable.update { it.copy(connectedReads = rows) } } }
      catch (cancel: CancellationException) { throw cancel }
      catch (error: Exception) { mutable.update { it.copy(message = profileFailure(error)) } }
    }
    viewModelScope.launch {
      try { scheduler.statuses.collect { rows -> mutable.update { it.copy(schedules = rows) } } }
      catch (cancel: CancellationException) { throw cancel }
      catch (_: Exception) { mutable.update { it.copy(message = "Stato degli aggiornamenti non disponibile. Nessuna esecuzione confermata.") } }
    }
    reloadProfile()
    action { refreshExclusionsNow(); val rows = foundation.grants(); mutable.update { it.copy(grants = rows) } }
    viewModelScope.launch {
      try {
        combine(setup.plans, setup.caps) { rows, caps ->
          rows to caps.filter { it.id != USER_DAILY_CAP_ID }
        }.collect { (rows, caps) -> mutable.update { it.copy(plans = rows, caps = caps) } }
      }
      catch (cancel: CancellationException) { throw cancel }
      catch (error: Exception) { mutable.update { it.copy(message = profileFailure(error)) } }
    }
    memoryVaultProvider()?.let { vault ->
      viewModelScope.launch {
        vault.problemFlow.collect { problem -> mutable.update { it.copy(vaultProblem = problem) } }
      }
    }
  }
  fun reloadProfile() {
    observer?.cancel()
    mutable.update { it.copy(loading = true, loadFailed = false) }
    observer = viewModelScope.launch {
      try {
        combine(profile.management, profile.settings, profile.grants, profile.exclusions) { items, settings, grants, exclusions ->
          ProfileState(loading = false, items = items, areas = settings, grants = grants, exclusions = exclusions)
        }.collect { fresh ->
          mutable.update { it.copy(loading = false, loadFailed = false, items = fresh.items, areas = fresh.areas, grants = fresh.grants, exclusions = fresh.exclusions) }
        }
      } catch (cancel: CancellationException) { throw cancel }
      catch (error: Exception) { mutable.update { it.copy(loading = false, loadFailed = true, message = profileFailure(error)) } }
    }
  }
  private fun action(block: suspend () -> Unit) = viewModelScope.launch {
    actions.withLock {
      mutable.update { it.copy(busy = true, message = null) }
      try { block() }
      catch (cancel: CancellationException) { throw cancel }
      catch (error: Exception) { mutable.update { it.copy(message = profileFailure(error)) } }
      finally { mutable.update { it.copy(busy = false) } }
    }
  }
  fun discover() = action { val found = sources.discover(); mutable.update { it.copy(candidates = found) } }
  internal fun detail(id: String) = action { mutable.update { it.copy(detail = null) }; val result = profile.detail(id); mutable.update { it.copy(detail = result, message = if (result == null) "Questa informazione non è più disponibile." else null) } }
  fun dismissDetail() { mutable.update { it.copy(detail = null) } }
  internal fun correct(item: ProfileItem, value: String) = action {
    require(value.isNotBlank()) { "Scrivi il valore corretto." }
    // C2: l'esito e' esplicito. Un valore che sembra un segreto o una memoria illeggibile non cambiano niente.
    when (profile.correct("correction:${java.util.UUID.randomUUID()}", item.field, value)) {
      ResearchProfile.Correction.Saved ->
        mutable.update { it.copy(detail = null, message = "Correzione salvata. La tua dichiarazione ha precedenza sulle deduzioni.") }
      ResearchProfile.Correction.RefusedSecret ->
        mutable.update { it.copy(message = "Non salvo valori che sembrano dati sensibili (codici, PIN, password). La correzione non è stata salvata.") }
      ResearchProfile.Correction.MemoryUnavailable ->
        mutable.update { it.copy(message = "La memoria è in sola lettura: la correzione non è stata salvata. Riprova quando torna disponibile.") }
      ResearchProfile.Correction.Failed ->
        mutable.update { it.copy(message = "La correzione non è stata salvata nella memoria (limite raggiunto o errore di scrittura). Riprova più tardi.") }
    }
  }
  internal fun forget(item: ProfileItem) = action {
    profile.forget(item.field); refreshExclusionsNow()
    mutable.update { it.copy(detail = null, message = "Informazione dimenticata dal profilo e dalla memoria. Le app sorgenti non cambiano.") }
  }
  internal fun exclude(grant: SourceGrant) = action {
    profile.exclude(ProfileExclusion("source:${grant.id}", null, grant.id, null, false)); refreshExclusionsNow()
    mutable.update { it.copy(message = "Fonte esclusa dall’apprendimento. I dati dell’app sorgente restano invariati.") }
  }
  internal fun reenable(key: String) = action {
    profile.reenable(key); refreshExclusionsNow()
    mutable.update { it.copy(message = "Esclusione rimossa. Fonti e aggiornamenti restano da autorizzare separatamente.") }
  }
  /**
   * «Mantieni l'esclusione» su un'esclusione da chiarire (C12, Opus M5): diventa un'esclusione concreta per la fonte
   * (o, senza fonti, l'apprendimento automatico si spegne), la protezione resta, e il profilo puo' passare nella memoria.
   */
  internal fun keepExclusion(key: String) = action {
    val kept = profile.keepExclusion(key); refreshExclusionsNow()
    mutable.update {
      it.copy(message = if (kept) "Esclusione mantenuta: Aria continua a non imparare da qui, e il profilo può passare in «Cosa ricordo di te»."
        else "Esclusione non cambiata: la memoria non è disponibile adesso. Riprova più tardi.")
    }
  }
  private suspend fun refreshExclusionsNow() { val rows = profile.exclusions(); mutable.update { it.copy(exclusions = rows) } }
  fun refreshExclusions() = action { refreshExclusionsNow() }
  internal fun connect(draft: SourceDraft, reconnect: Boolean, onConnected: (ResearchRead) -> Unit) = action {
    val read = draft.read(); sources.connect(read, reconnect); onConnected(read)
    val grants = foundation.grants()
    mutable.update { it.copy(grants = grants, connectedReads = (it.connectedReads + read).distinct(), message = "Fonte collegata per la sola sezione scelta. Gli aggiornamenti automatici sono ancora spenti.") }
  }
  internal fun renew(reads: List<ResearchRead>) = action {
    sources.renew(reads); mutable.update { it.copy(message = "Autorizzazione ricontrollata. Account e sezioni restano quelli scelti.") }
  }
  internal fun revoke(grantId: String) = action {
    sources.revoke(grantId); val grants = foundation.grants(); mutable.update { it.copy(grants = grants, message = "Fonte scollegata. Gli aggiornamenti che ne dipendono non possono proseguire.") }
  }
  fun refreshGrants() = action { val rows = foundation.grants(); mutable.update { it.copy(grants = rows) } }
  internal fun editArea(area: String) = action {
    val plan = setup.plan(area); val configuration = setup.configuration(area)
    val zone = java.time.ZoneId.systemDefault()
    fun date(value: Long) = java.time.Instant.ofEpochMilli(value).atZone(zone).toLocalDate().toString()
    mutable.update { it.copy(areaDraft = AreaDraft(area, plan?.policy(), plan?.reads.orEmpty(),
      configuration?.requestCap?.toString() ?: "0", configuration?.tokenCap?.toString() ?: "0",
      configuration?.moneyCap?.let { java.math.BigDecimal.valueOf(it, 6).toPlainString() } ?: "0", configuration != null && configuration.moneyCap == null,
      configuration?.cadenceMillis?.div(3_600_000)?.toString() ?: "24", configuration?.wifiOnly ?: true,
      configuration?.batteryNotLow ?: true, configuration?.enabled ?: false,
      configuration?.windowStart?.let(::date) ?: "", configuration?.windowEnd?.let(::date) ?: "", plan?.maxRecords?.toString() ?: "100")) }
  }
  internal fun changeArea(draft: AreaDraft?) { mutable.update { it.copy(areaDraft = draft) } }
  internal fun saveArea(draft: AreaDraft) = action {
    val configuration = draft.configuration(); val policy = requireNotNull(draft.policy)
    // A partial multi-store save stays off; invalidation precedes changing scopes/models.
    setup.configure(configuration.copy(enabled = false), emptyList())
    setup.savePlan(AreaReadPlan(draft.area, reads = draft.reads, provider = policy.identity.provider.name,
      model = policy.identity.model, effort = policy.effort?.name, helperProvider = policy.helper?.provider?.name,
      helperModel = policy.helper?.model, profilingConsent = true, maxRecords = draft.maxRecords.toInt()))
    setup.configure(configuration, listOfNotNull(AreaModel(draft.area, policy.identity.provider.name, policy.identity.model),
      policy.helper?.let { AreaModel(draft.area, it.provider.name, it.model) }))
    scheduler.reconcile()
    mutable.update { it.copy(areaDraft = null, message = "Scelte salvate. Controlla lo stato della programmazione: autorizzare non significa aver completato un aggiornamento.") }
  }
  internal fun disable(area: String) = action {
    val configuration = setup.configuration(area) ?: AreaConfiguration(area)
    setup.configure(configuration.copy(enabled = false), setup.models(area))
    scheduler.reconcile()
    mutable.update { it.copy(message = "Aggiornamenti di quest’area disattivati.") }
  }
  internal fun saveCap(cap: BudgetCap) = action {
    require(cap.id != USER_DAILY_CAP_ID) { "Il tetto giornaliero si modifica nella sezione Consumi." }
    require(cap.start > System.currentTimeMillis()) { "Scegli una finestra futura: il traffico precedente può avere un costo sconosciuto." }
    setup.configureCap(cap)
    scheduler.reconcile()
    mutable.update { it.copy(message = "Limiti salvati per la finestra scelta. Il tetto globale vale anche per le richieste in chat. Non è una quota del provider.") }
  }
}
