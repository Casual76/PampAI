package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiKeyStates
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.USER_DAILY_CAP_ID
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import dev.pampa.pampai.core.assistant.settings.PhotoEditChoice
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.Callable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Stato letto da Room per la pagina «Modifica delle foto»:
 * - [globalProfileCap]: e' salvato un limite globale del Profilo (attivo, scaduto o non ancora iniziato, incluso
 *   `Long.MAX_VALUE`; esclusi i tetti di Notes, il tetto giornaliero AI-06 e i limiti dei soli aggiornamenti automatici).
 * - [geminiPhoto429]: l'ultimo esito foto (`usage_events`, `kind = IMAGE_EDIT`) del modello Gemini scelto e' un 429
 *   avvenuto con la chiave Gemini attualmente salvata (mai un cooldown da 200 OK e mai un 429 di una chiave sostituita).
 */
data class PhotoSettingsRuntimeStatus(
  val globalProfileCap: Boolean = false,
  val geminiPhoto429: Boolean = false,
)

/** Un modello foto autorizzato a prezzo ignoto (H4) in `assist_model_approvals` con prefisso `foto/`. */
data class PhotoModelApproval(
  val pkg: String,
  val service: String,
  val provider: ProviderId?,
  val serviceLabel: String,
  val model: String,
  val approvedAtMillis: Long,
)

/** Regole giornaliere (`RegoleFoto`) e sì permanenti H4 delle foto per la pagina «App che usano PampAI». */
data class PhotoAppState(
  val perDayByApp: Map<String, Int> = emptyMap(),
  val approvals: List<PhotoModelApproval> = emptyList(),
)

/**
 * F12.pampai.27a · Lettura e aggiornamento su `Dispatchers.IO` dei dati Room usati dalle schermate «Modifica delle foto»
 * e «App che usano PampAI» (PA-22: aspetta `DataStartup.usable` prima di aprire il database).
 */
@Singleton
class PhotoEditSettings private constructor(
  private val database: () -> PampaiDatabase,
  private val startup: StateFlow<DataStartupState>?,
  private val keyStore: AiKeyStore?,
  private val clock: () -> Long,
) {
  @Inject constructor(
    db: dagger.Lazy<PampaiDatabase>,
    startup: DataStartup,
    keyStore: AiKeyStore,
  ) : this(db::get, startup.state, keyStore, System::currentTimeMillis)

  companion object {
    /** Costruttore di prova con `keyStore` opzionale e orologio controllabile. */
    fun forTest(
      db: dagger.Lazy<PampaiDatabase>,
      startup: DataStartup,
      keyStore: AiKeyStore? = null,
      clock: () -> Long = System::currentTimeMillis,
    ): PhotoEditSettings = PhotoEditSettings(db::get, startup.state, keyStore, clock)
  }

  /** Osserva limiti globali del Profilo e stato 429 del modello foto Gemini scelto, senza toccare il filo principale. */
  fun observeSettingsStatus(selected: Flow<PhotoEditChoice?>): Flow<PhotoSettingsRuntimeStatus> = flow {
    if (startup != null && !startup.value.usable) {
      emit(PhotoSettingsRuntimeStatus())
      startup.first { it.usable }
    }
    val db = database()
    val triggers = db.invalidationTracker.createFlow("aria_budget_caps", "usage_events", "ai_key_states")
    val geminiKeyFlow = keyStore?.states?.map { it[ProviderId.GEMINI] }?.distinctUntilChanged() ?: flowOf(null)
    emitAll(
      combine(triggers, selected, geminiKeyFlow) { _, choice, geminiKey ->
        readSettingsStatus(db, choice, geminiKey)
      },
    )
  }.flowOn(Dispatchers.IO)

  private suspend fun readSettingsStatus(
    db: PampaiDatabase,
    choice: PhotoEditChoice?,
    geminiKey: KeyState?,
  ): PhotoSettingsRuntimeStatus {
    val globalCap = db.durable().caps().any { !it.backgroundOnly && it.id != USER_DAILY_CAP_ID }
    val gemini429 = if (choice != null && choice.provider == ProviderId.GEMINI) {
      val keySince = currentGeminiKeySince(db, geminiKey)
      if (keySince == null) {
        false
      } else {
        val latest = db.imageEdits().latestPhotoUsage(ProviderId.GEMINI.id, choice.model)
        latest?.rateLimited == true && latest.atMillis > keySince
      }
    } else {
      false
    }
    return PhotoSettingsRuntimeStatus(globalProfileCap = globalCap, geminiPhoto429 = gemini429)
  }

  /**
   * Istante da cui vale la chiave Gemini attuale (in `ai_key_states`), o `null` se nessuna chiave Gemini e' presente.
   * Quando la chiave cambia (`keyPrint` diversa), `PampaiKeyStates.observe` aggiorna `updatedAtMillis` all'istante del
   * cambio, azzerando i vecchi 429 della chiave precedente.
   */
  private suspend fun currentGeminiKeySince(db: PampaiDatabase, geminiKey: KeyState?): Long? {
    val store = keyStore ?: return db.aiKeyStates().get(ProviderId.GEMINI.id)?.updatedAtMillis ?: 0L
    if (geminiKey != null && !geminiKey.present) return null
    val fp = store.fingerprint(ProviderId.GEMINI) ?: return null
    val row = KeyStoreWriteLock.mutex.withLock {
      val before = db.aiKeyStates().get(ProviderId.GEMINI.id)
      val billing = store.billing(ProviderId.GEMINI)
      // Prima osservazione in assoluto (`before == null`): registriamo l'impronta con 0L per non oscurare un 429
      // preesistente sulla prima chiave, ma rilevare subito ogni sostituzione successiva.
      PampaiKeyStates({ db }, if (before == null) ({ 0L }) else clock).observe(ProviderId.GEMINI, fp, billing)
      db.aiKeyStates().get(ProviderId.GEMINI.id)
    }
    return row?.updatedAtMillis ?: 0L
  }

  /** Osserva tetti giornalieri (`assist_image_edit_policy`) e sì H4 (`assist_model_approvals` con prefisso `foto/`). */
  fun observeAppState(): Flow<PhotoAppState> = flow {
    if (startup != null && !startup.value.usable) {
      emit(PhotoAppState())
      startup.first { it.usable }
    }
    val db = database()
    emitAll(
      db.invalidationTracker.createFlow("assist_image_edit_policy", "assist_model_approvals").map {
        readAppState(db)
      },
    )
  }.flowOn(Dispatchers.IO)

  suspend fun readAppState(): PhotoAppState = withContext(Dispatchers.IO) { readAppState(database()) }

  private fun readAppState(db: PampaiDatabase): PhotoAppState = db.runInTransaction(Callable {
    val policies = db.imageEdits().policies().associateBy { it.packageName }
    val perDay = policies.mapValues { it.value.perDay }
    val approvals = db.modelApprovals().all().mapNotNull { row ->
      if (!row.service.startsWith(RicevuteFoto.PREFISSO)) return@mapNotNull null
      val policy = policies[row.packageName]
      val inRevoca = policy?.revoking == true
      val revisione = policy?.consentRevision ?: 0L
      if (inRevoca || row.consentRevision != revisione) return@mapNotNull null
      val rawProvider = row.service.removePrefix(RicevuteFoto.PREFISSO)
      val provider = ProviderId.fromId(rawProvider)
      PhotoModelApproval(
        pkg = row.packageName,
        service = row.service,
        provider = provider,
        serviceLabel = provider?.label ?: rawProvider,
        model = row.model,
        approvedAtMillis = row.approvedAtMillis,
      )
    }
    PhotoAppState(perDayByApp = perDay, approvals = approvals)
  })

  /** Salva il limite giornaliero di modifiche foto in 24 ore (intero positivo) su IO. */
  suspend fun setPerDay(pkg: String, perDay: Int) = withContext(Dispatchers.IO + NonCancellable) {
    require(perDay > 0) { "il tetto delle foto dev'essere positivo" }
    RegoleFoto(database).cambiaPerGiorno(pkg, perDay)
  }

  /**
   * Revoca il singolo sì H4 delle foto confrontando anche `approvedAtMillis`: non tocca altri modelli foto ne' i sì
   * di Notes (che non hanno prefisso `foto/`).
   */
  suspend fun revokeApproval(approval: PhotoModelApproval) = withContext(Dispatchers.IO + NonCancellable) {
    require(approval.service.startsWith(RicevuteFoto.PREFISSO)) { "non e' un consenso foto" }
    KeyStoreWriteLock.mutex.withLock {
      database().modelApprovals().revoke(approval.pkg, approval.service, approval.model, approval.approvedAtMillis)
    }
  }
}
