package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.presentApps
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.permissions.SpecialAccess
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.runtime.readChatChoice
import dev.pampa.pampai.core.assistant.runtime.savedModelChoices
import dev.pampa.pampai.core.assistant.runtime.writeChatChoice
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first

/**
 * F12.pampai.20b · Le parti dell'app che `imposta` tocca fuori dai tre store delle preferenze: i servizi verificati e i loro
 * cataloghi, il modello di una chat, la memoria, i consensi delle altre app, la cronologia «Dalle app», le pagine da aprire.
 * Un'interfaccia sola, cosi' [SettingChangeExecutor] si prova senza Android: [None] (tutto spento) e i finti delle prove.
 */
interface SettingPorts {
  /** I servizi con una chiave verificata. */
  suspend fun verifiedProviders(): Set<ProviderId> = emptySet()

  /** Il catalogo salvato di [provider], o null prima della verifica. */
  suspend fun catalogue(provider: ProviderId): ModelCatalogue? = null

  /** I modelli gia' scelti dall'utente (menu del modello, `PROVIDER|model`): un modello a pagamento gia' usato. */
  suspend fun chosenModels(): Set<String> = emptySet()

  /** La scelta del modello della chat [conversationId] in una riga (`""` = nessuna, vale quella di serie). */
  suspend fun chatChoice(conversationId: Long): String = ""

  suspend fun setChatChoice(conversationId: Long, raw: String) = Unit

  /** «Ricorda da solo»; null se la cassaforte della memoria non e' pronta. */
  suspend fun memoryAutoSave(): Boolean? = null

  /** Falso se la cassaforte della memoria e' in sola lettura: niente cambia. */
  suspend fun setMemoryAutoSave(on: Boolean): Boolean = false

  /** Cancella tutti i ricordi; falso se non si e' potuto. */
  suspend fun forgetAllMemories(): Boolean = false

  /** Le app note all'ospite dell'assistenza: pacchetto → nome leggibile. */
  fun knownApps(): Map<String, String> = emptyMap()

  fun appConsent(packageName: String): AiAssistConsentState? = null

  /** Falso se non si e' potuto scrivere. */
  fun setAppConsent(packageName: String, state: AiAssistConsentState): Boolean = false

  suspend fun forgetApp(packageName: String): Boolean = false

  /** Cancella la cronologia «Dalle app»: tutta con [packageName] null, o solo quella di un'app. */
  suspend fun clearAssistHistory(packageName: String?): Boolean = false

  /** Le notifiche di PampAI sono permesse da Android. */
  fun notificationsAllowed(): Boolean = true

  /** Gli strumenti che si possono mettere fra le azioni fidate (con conferma e fidabili). */
  fun trustableTools(): Set<String> = emptySet()

  /** Apre una pagina delle impostazioni di PampAI (`chiavi`, `permessi`, `consensi`, `assistente`…) sulla superficie giusta. */
  fun openSettingsPage(page: String, surface: Surface) = Unit

  /** Apre la pagina di Android per [permission] (una voce di [SystemSettingsPages]); falso se non c'e'. */
  fun openSystemPage(permission: String, surface: Surface = Surface.APP): Boolean = false

  /** Imposta o rimuove il tetto giornaliero di richieste allineando DataStore e BudgetLedger (AI-06, B-2). */
  suspend fun setSpendCap(limit: Int?): Boolean = false

  /** Le porte spente: dove `imposta` non c'e' (e il ripiego dell'engine nelle prove). */
  object None : SettingPorts
}

/** F12.pampai.20b · Una pagina delle impostazioni chiesta da `imposta` dopo il tocco, per la superficie da cui e' partita. */
data class SettingsPageRequest(val page: String, val surface: Surface)

/**
 * F12.pampai.20b · Le aperture di pagina chieste da `imposta`: la radice dell'app (superficie [Surface.APP]) e il pop-up
 * ([Surface.SESSION]) le raccolgono e aprono la pagina. Senza nessuno in ascolto si perdono: resta il chip nella risposta.
 */
object SettingsPageRequests {
  /** Prefisso sul bus per aprire una pagina di sistema Android chiudendo il pop-up (`Surface.SESSION`, C-3). */
  const val SYSTEM_PREFIX = "system:"

  private val flow = MutableSharedFlow<SettingsPageRequest>(extraBufferCapacity = 8)

  val requests: SharedFlow<SettingsPageRequest> = flow.asSharedFlow()

  fun emit(request: SettingsPageRequest): Boolean = flow.tryEmit(request)
}

/** F12.pampai.20b · Le pagine di Android per i permessi di `permesso_android`. */
object SystemSettingsPages {
  /** I valori di `permesso_android`, con il nome leggibile. */
  val LABELS: Map<String, String> = linkedMapOf(
    "microfono" to "il microfono",
    "calendario" to "il calendario",
    "contatti" to "i contatti",
    "posizione" to "la posizione",
    "chiamate" to "le chiamate",
    "notifiche" to "le notifiche di PampAI",
    "accesso_notifiche" to "l'accesso alle notifiche",
    "non_disturbare" to "«Non disturbare»",
    "impostazioni_sistema" to "la modifica delle impostazioni di sistema",
    "assistente" to "l'assistente predefinito",
  )

  /** `assistente` si apre dalla pagina di PampAI (il ruolo dell'assistente), le altre in Android. */
  const val ASSISTANT = "assistente"

  fun intent(context: Context, permission: String): Intent? {
    val pkg = context.packageName
    val intent = when (permission) {
      "microfono", "calendario", "contatti", "posizione", "chiamate" ->
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
      "notifiche" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
      "accesso_notifiche" -> SpecialAccess.NOTIFICATIONS.intent(context)
      "non_disturbare" -> SpecialAccess.DND.intent(context)
      "impostazioni_sistema" -> SpecialAccess.WRITE_SETTINGS.intent(context)
      else -> return null
    }
    return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
}

/** F12.pampai.20b · Le porte vere dell'app. Le parti pesanti dell'assistenza arrivano pigre (niente cicli di Hilt). */
@Singleton
class AppSettingPorts @Inject constructor(
  @ApplicationContext private val context: Context,
  private val keys: AiKeyStore,
  private val catalogs: ModelCatalogStore,
  private val memory: dagger.Lazy<MemoryRepository>,
  private val hosting: dagger.Lazy<PampaiAssistHosting>,
  private val revocations: dagger.Lazy<AssistRevocationCoordinator>,
  private val history: dagger.Lazy<AssistHistoryStore>,
  private val registry: dagger.Lazy<RegistryHolder>,
  private val spendCap: dagger.Lazy<SpendCapCoordinator>,
) : SettingPorts {

  override suspend fun verifiedProviders(): Set<ProviderId> =
    keys.states.first().filterValues { it.verified }.keys

  override suspend fun catalogue(provider: ProviderId): ModelCatalogue? =
    catalogs.catalogues.value[provider] ?: runCatching { catalogs.load(provider) }.getOrNull()

  override suspend fun chosenModels(): Set<String> = runCatching { savedModelChoices(context) }.getOrDefault(emptyList())
    .mapTo(LinkedHashSet()) { it.key }

  override suspend fun chatChoice(conversationId: Long): String = readChatChoice(context, conversationId)

  override suspend fun setChatChoice(conversationId: Long, raw: String) = writeChatChoice(context, conversationId, raw)

  override suspend fun memoryAutoSave(): Boolean? = runCatching {
    val repo = memory.get()
    repo.ensureOpen()
    repo.observeAutoSave().first()
  }.getOrNull()

  override suspend fun setMemoryAutoSave(on: Boolean): Boolean = runCatching { memory.get().setAutoSave(on) }.getOrDefault(false)

  override suspend fun forgetAllMemories(): Boolean = runCatching { memory.get().forgetAll() >= 0 }.getOrDefault(false)

  override fun knownApps(): Map<String, String> = runCatching {
    hosting.get().host.presentApps(context).associateWith { pkg -> ProfileFieldLabels.appLabel(context, pkg) ?: pkg }
  }.getOrDefault(emptyMap())

  override fun appConsent(packageName: String): AiAssistConsentState? =
    runCatching { hosting.get().host.consents.appConsent(packageName) }.getOrNull()

  /** R39: conta l'esito, non solo l'assenza di errori. Con la scelta non salvata Aria non deve dire «fatto». */
  override fun setAppConsent(packageName: String, state: AiAssistConsentState): Boolean {
    val outcome = runCatching { hosting.get().host.setAppConsent(packageName, state) }.getOrNull()
    if (state != AiAssistConsentState.Allowed) runCatching { history.get().discardTimings(packageName) }
    return outcome == AiAssistChoiceOutcome.Applied
  }

  override suspend fun forgetApp(packageName: String): Boolean = runCatching { revocations.get().forgetApp(packageName) }.isSuccess

  override suspend fun clearAssistHistory(packageName: String?): Boolean = runCatching {
    if (packageName == null) history.get().clear() else revocations.get().clearAppHistory(packageName)
  }.isSuccess

  override fun notificationsAllowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

  override fun trustableTools(): Set<String> = registry.get().catalog.value.registry.tools
    .filter { it.needsConfirmation && PampaiConfirmationGate.canTrust(it.name) }
    .mapTo(LinkedHashSet()) { it.name }

  override fun openSettingsPage(page: String, surface: Surface) {
    SettingsPageRequests.emit(SettingsPageRequest(page, surface))
  }

  override fun openSystemPage(permission: String, surface: Surface): Boolean {
    val intent = SystemSettingsPages.intent(context, permission) ?: return false
    if (surface == Surface.SESSION && SettingsPageRequests.emit(SettingsPageRequest(SettingsPageRequests.SYSTEM_PREFIX + permission, surface))) {
      return true
    }
    return runCatching { context.startActivity(intent) }.isSuccess
  }

  override suspend fun setSpendCap(limit: Int?): Boolean = runCatching {
    spendCap.get().setDailyRequestCap(limit)
  }.isSuccess
}

/** F12.pampai.20b · Le porte vere per Hilt. */
@Module
@InstallIn(SingletonComponent::class)
abstract class SettingPortsModule {
  @Binds
  abstract fun bindSettingPorts(ports: AppSettingPorts): SettingPorts
}
