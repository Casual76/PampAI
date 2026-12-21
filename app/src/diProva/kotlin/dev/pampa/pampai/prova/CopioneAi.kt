package dev.pampa.pampai.prova

import android.content.Context
import android.content.SharedPreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.StringKey
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ImageEditProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.debug.ProvaPlace
import dev.pampa.pampai.core.assistant.debug.ProvaPlaceSource
import dev.pampa.pampai.core.assistant.debug.ProvaReadReceipt
import dev.pampa.pampai.core.assistant.debug.ProviderDecorator
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Il copione acceso, nelle preferenze dell'app: resta dopo un riavvio del processo (l'emulatore puo' chiudere l'app fra il
 * broadcast e la prova), e si spegne solo con `copione spento`.
 */
class CopioneState(private val prefs: SharedPreferences) {
  var copione: Copione?
    get() = Copione.of(prefs.getString(KEY, null))
    // F12.pampai.6b1: ogni cambio di copione azzera il contatore delle chiamate.
    set(value) = save {
      if (value == null) remove(KEY) else putString(KEY, value.wire)
      remove(CALLS)
    }

  /** Quante domande vere il copione ha gia' servito dall'accensione (i copioni del limite cambiano alla seconda). */
  val calls: Int get() = prefs.getInt(CALLS, 0)

  /** Conta una domanda vera e ne restituisce il numero (1, 2, …). Una sola alla volta, anche fra due client. */
  @Synchronized
  fun nextCall(): Int {
    val next = calls + 1
    save { putInt(CALLS, next) }
    return next
  }

  /** La chiave finta l'ha messa il copione: allo spegnimento si toglie (solo lei). */
  var fakeKeyOurs: Boolean
    get() = prefs.getBoolean(FAKE_KEY_OURS, false)
    set(value) = save { putBoolean(FAKE_KEY_OURS, value) }

  /** Il servizio su cui il copione ha salvato la chiave finta (null se non l'ha messa lui). */
  var fakeKeyProvider: ProviderId?
    get() = prefs.getString(FAKE_KEY_PROVIDER, null)?.let(ProviderId::fromId)
      ?: if (fakeKeyOurs) CopioneReceiver.FAKE_PROVIDER else null
    set(value) = save {
      if (value == null) {
        remove(FAKE_KEY_PROVIDER)
        putBoolean(FAKE_KEY_OURS, false)
      } else {
        putString(FAKE_KEY_PROVIDER, value.id)
        putBoolean(FAKE_KEY_OURS, true)
      }
    }

  private fun save(change: SharedPreferences.Editor.() -> Unit) {
    check(prefs.edit().apply(change).commit()) { "stato del copione non salvato" }
  }

  companion object {
    const val PREFS = "pampai_copione"
    private const val KEY = "copione"
    private const val FAKE_KEY_OURS = "chiave_finta"
    private const val FAKE_KEY_PROVIDER = "chiave_finta_provider"
    private const val CALLS = "chiamate"
  }
}

/**
 * Il servizio IA finto (PA-18) come [ProviderDecorator]: con un copione acceso ogni client che `ProviderFactory` costruisce
 * diventa un [ScriptedProvider] (niente rete); spento, il client resta quello vero, identico. I client si costruiscono a
 * ogni domanda: un copione acceso vale dalla domanda dopo. Sta sotto all'iniettore di guasti ([order]).
 */
@Singleton
class CopioneAi internal constructor(
  val state: CopioneState,
  private val pause: suspend (Long) -> Unit,
  private val catalogue: suspend (ProviderId) -> ModelCatalogue?,
) : ProviderDecorator {

  internal constructor(
    state: CopioneState,
    catalogue: suspend (ProviderId) -> ModelCatalogue?,
  ) : this(state, { kotlinx.coroutines.delay(it) }, catalogue)

  @Inject constructor(@ApplicationContext context: Context, catalogs: ModelCatalogStore) :
    this(CopioneState(context.getSharedPreferences(CopioneState.PREFS, Context.MODE_PRIVATE)), { catalogs.load(it) })

  override val order: Int = -100

  override fun decorate(provider: ChatProvider): ChatProvider =
    state.copione?.let { copione ->
      if (provider is ImageEditProvider) {
        ScriptedImageProvider(
          real = provider,
          copione = copione,
          nextCall = state::nextCall,
          pause = pause,
          savedCatalogue = { catalogue(provider.id) },
        )
      } else {
        ScriptedProvider(
          real = provider,
          copione = copione,
          nextCall = state::nextCall,
          pause = pause,
          savedCatalogue = { catalogue(provider.id) },
        )
      }
    } ?: provider
}

/**
 * F12.pampai.7a · Il luogo fisso delle prove per `posizione` (al posto del GPS, senza permesso), solo coi copioni `luogo` e
 * `fonti`: la cartolina della mappa sotto la risposta si collauda sul telefono vero con MapLibre, senza rete per il modello.
 */
@Singleton
class CopionePlaceSource @Inject constructor(private val ai: CopioneAi) : ProvaPlaceSource {
  override fun place(): ProvaPlace? = when (ai.state.copione) {
    Copione.LUOGO, Copione.FONTI -> PLACE
    else -> null
  }

  companion object {
    /** Un luogo pubblico, non una persona: Piazza della Signoria a Firenze. */
    val PLACE = ProvaPlace(43.7696, 11.2558, "Piazza della Signoria, Firenze", "Piazza della Signoria, 50122 Firenze FI, Italia")
  }
}

/** La UI nasconde le letture di solo testo. Il titolo accompagna la lettura reale, anche a elenco vuoto. */
class CopioneAppsReceipt @Inject constructor(private val ai: CopioneAi) : ProvaReadReceipt {
  override fun details(): ToolResultDetails? = if (ai.state.copione == Copione.STRUMENTO) {
    ToolResultDetails(ToolOutcome.COMPLETED, data = buildJsonObject { put("title", "App collegate") })
  } else null
}

/** Solo nelle build di prova (`app/src/diProva`): il servizio finto fra i `ProviderDecorator` di `AssistantModule`. */
@Module
@InstallIn(SingletonComponent::class)
interface CopioneModule {
  @Binds
  @IntoSet
  fun decorator(ai: CopioneAi): ProviderDecorator

  /** F12.pampai.7a · Il luogo fisso dei copioni `luogo` e `fonti` (`RegistryHolder` lo guarda solo in una build di prova). */
  @Binds
  @IntoSet
  fun place(source: CopionePlaceSource): ProvaPlaceSource

  @Binds
  @IntoMap
  @StringKey(ScriptedProvider.EXTERNAL_READ_TOOL)
  fun appsReceipt(source: CopioneAppsReceipt): ProvaReadReceipt
}

/** Il ricevitore non e' iniettato da Hilt: prende da qui il copione, le chiavi e le impostazioni. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface CopioneEntryPoint {
  fun copione(): CopioneAi
  fun keyStore(): AiKeyStore
  fun settings(): AiSettingsStore

  /** Solo per il copione `controllo`. */
  fun copioneRuntime(): dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
}
