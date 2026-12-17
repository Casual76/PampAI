package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Come si ascolta: parziali di sistema + Whisper alla fine, solo Whisper, solo sistema. */
enum class SttMode { DUAL, WHISPER, SYSTEM }

/** Chi legge le risposte ad alta voce. */
enum class TtsEngine { SYSTEM, GEMINI, GROQ_EN }

/**
 * F12.pampai.2a (PA-12) · L'ultima scelta dell'utente sul ragionamento: un livello fisso ([EXPLICIT]), quello dello stile
 * ([STYLE]) o «Automatico» ([AUTO], l'euristica di PampAI). Null per chi non ha mai scelto dopo la 2a: vale quello che era
 * salvato prima (`thinkingAuto` spento = un livello esplicito), poi lo stile se c'e', poi l'euristica.
 */
enum class ThinkingChoice { EXPLICIT, STYLE, AUTO }

/**
 * F12.pampai.6b1 (DC-1b) · «Vibrazione mentre scrive»: tre stati salvati, due visibili. [Auto] (di serie, chiave assente)
 * segue «Riduci animazioni» del telefono: acceso quello, il tick per carattere si spegne. [On] e [Off] sono la scelta
 * dell'utente dalla riga delle impostazioni. Gli altri momenti (fine, errore, attesa…) suonano sempre.
 */
enum class TypingHaptics {
  Auto, On, Off;

  /** Il tick per carattere suona: con [On], o con [Auto] e «Riduci animazioni» spento; mai con [Off]. */
  fun allowsTicks(reducedMotion: Boolean): Boolean = this == On || (this == Auto && !reducedMotion)
}

/** F12.pampai.6d · La risposta a «Vuoi che ti avvisi quando ho finito?»: il tasto «No» o il rifiuto nel dialogo di Android. */
enum class AlertsAnswer { No, Denied }

/**
 * F12.pampai.27a · Il modello scelto **a mano** per modificare le foto delle altre app: servizio, ID esatto e revisione.
 * La [revision] cresce a ogni cambio, anche se poi si torna alla scelta di prima: una modifica gia' accettata si ferma.
 */
data class PhotoEditChoice(val provider: ProviderId, val model: String, val revision: Long)

/**
 * Le impostazioni di PampAI che non stanno nell'engine (quelle dell'assistente — chiavi, ordine
 * dei provider, modelli — sono di `AiSettingsStore`, e restano li').
 */
data class PampaiSettings(
  val onboardingDone: Boolean = false,
  val sttMode: SttMode = SttMode.DUAL,
  /** All'invocazione la barra parte come campo di testo invece che come visualizzatore. */
  val startInText: Boolean = false,
  val ttsEngine: TtsEngine = TtsEngine.SYSTEM,
  val ttsVoice: String? = null,
  /** I tool con conferma che l'utente ha deciso di fidarsi: non chiedono piu'. */
  val trustedActions: Set<String> = emptySet(),
  /**
   * Gli esempi della prima chat sono gia' stati visti.
   *
   * Servono una volta, per far capire cosa si puo' chiedere; dalla seconda in poi sono un muro di
   * testo davanti a una pagina vuota, e al loro posto resta il saluto.
   */
  val suggestionsSeen: Boolean = false,
  /**
   * Il ragionamento lo decide Aria domanda per domanda: alto quando la domanda e' profonda o
   * l'utente lo chiede, basso su una domanda secca da strumento, medio nel mezzo. Spento, vale
   * il livello fisso di `AiSettings.thinking`.
   */
  val thinkingAuto: Boolean = true,
  /** F12.pampai.2a (PA-12) · Chi decide il ragionamento, secondo l'ultima scelta dell'utente ([ThinkingChoice]). */
  val thinkingChoice: ThinkingChoice? = null,
  /**
   * Riserva automatica: se il servizio scelto e' al limite o non risponde, Aria passa al
   * successivo nell'ordine invece di far aspettare o fallire la domanda. Accesa di default: su un
   * piano gratuito il limite al minuto arriva presto, e "riprova fra 40 secondi" e' la risposta
   * peggiore che un assistente possa dare. Chi vuole un solo servizio la spegne; con "rigenera
   * con..." e' comunque spenta per quella domanda, perche' la scelta e' esplicita.
   */
  val failoverEnabled: Boolean = true,
  /**
   * I comandi rapidi ("timer di 10 minuti", "accendi la torcia", "che ore sono") si eseguono
   * subito, senza chiedere al modello: istantanei, gratuiti, funzionano anche offline.
   */
  val quickCommands: Boolean = true,
  /** Tetto giornaliero opzionale di richieste (AI-06): null = nessun tetto extra configurato. */
  val spendCapDailyRequests: Int? = null,
  /** F12.pampai.6b1 (DC-1b) · «Vibrazione mentre scrive»; chiave assente = [TypingHaptics.Auto]. */
  val typingHaptics: TypingHaptics = TypingHaptics.Auto,
  /**
   * F12.pampai.6b3 (§ 3.7, DC-2) · «Suggerimenti dopo la risposta»: quando c'e' un passo utile, Aria propone due o tre domande
   * per continuare. **Di serie acceso**: chiave assente = acceso. Non e' `suggestionsSeen` (gli esempi della prima chat).
   */
  val followUps: Boolean = true,
  /**
   * F12.pampai.6c (C7) · Il suggerimento della prima volta su «Cosa vuoi fare» nel «+» del campo e' gia' stato mostrato.
   * Una volta sola: chiave assente = non ancora visto.
   */
  val composerActionsHintSeen: Boolean = false,
  /**
   * F12.pampai.20b · Cosa mostra «Oggi» (per la `.7b`): gia' salvato, leggibile e annullabile dalla chat. Chiave assente =
   * [DEFAULT_TODAY_SECTIONS] (meteo e trasporti).
   */
  val todaySections: Set<String> = DEFAULT_TODAY_SECTIONS,
  /**
   * F12.pampai.20b · «Ricerca sul web del servizio»: la ricerca passa dal servizio che risponde (se il flag remoto
   * `web_search` e' acceso). Spenta, si va dritti al motore pubblico. Chiave assente = accesa.
   */
  val webSearchViaProvider: Boolean = true,
  /**
   * F12.pampai.20b · Le notifiche delle risposte di Aria arrivate con l'app in secondo piano
   * (`AssistantNotifications.showResult`). Chiave assente = accese.
   */
  val replyNotifications: Boolean = true,
  /** F12.pampai.6d · Chiave assente = nessuna risposta. Con una risposta la riga in chat non torna più. */
  val alertsAnswer: AlertsAnswer? = null,
  /** F12.pampai.6d · Quante volte la riga si è vista. Ignorarla non è un no, ma torna una volta sola. */
  val alertsOffers: Int = 0,
  /** F12.pampai.27a · Null = mai scelto: PampAI non ne sceglie uno da sola. */
  val photoEdit: PhotoEditChoice? = null,
)

/** F12.pampai.20b · Le sezioni di «Oggi» di serie. */
val DEFAULT_TODAY_SECTIONS: Set<String> = setOf("meteo", "trasporti")

/** F12.pampai.20b · Le sezioni che «Oggi» sa mostrare, nell'ordine in cui le mostra. */
val TODAY_SECTIONS: List<String> = listOf("meteo", "trasporti", "calendario", "scuola")

private val Context.pampaiStore: DataStore<Preferences> by preferencesDataStore(name = "pampai")

class PampaiSettingsStore(private val context: Context) {

  val settings: Flow<PampaiSettings> = context.pampaiStore.data.map { it.toSettings() }

  suspend fun current(): PampaiSettings = settings.first()

  suspend fun setOnboardingDone(done: Boolean) = edit { it[Keys.OnboardingDone] = done }
  suspend fun setSttMode(mode: SttMode) = edit { it[Keys.SttMode] = mode.name }
  suspend fun setStartInText(enabled: Boolean) = edit { it[Keys.StartInText] = enabled }
  suspend fun setTtsEngine(engine: TtsEngine) = edit { it[Keys.TtsEngine] = engine.name }
  suspend fun setTtsVoice(voice: String?) = edit { if (voice == null) it.remove(Keys.TtsVoice) else it[Keys.TtsVoice] = voice }
  suspend fun setSuggestionsSeen() = edit { it[Keys.SuggestionsSeen] = true }
  /**
   * PA-12: «Automatico» acceso passa all'euristica di PampAI (anche sopra lo stile); spento, vale il livello fisso salvato,
   * come scelta esplicita dell'utente.
   */
  suspend fun setThinkingAuto(auto: Boolean) = edit {
    it[Keys.ThinkingAuto] = auto
    it[Keys.ThinkingChoice] = (if (auto) ThinkingChoice.AUTO else ThinkingChoice.EXPLICIT).name
  }

  /** PA-12: l'utente ha scelto un livello fisso: resta finche' non sceglie uno stile o passa ad «Automatico». */
  suspend fun markThinkingExplicit() = edit {
    it[Keys.ThinkingAuto] = false
    it[Keys.ThinkingChoice] = ThinkingChoice.EXPLICIT.name
  }

  /** PA-12: l'utente ha scelto uno stile: il ragionamento torna allo stile, e un livello esplicito di prima cade. */
  suspend fun useStyleThinking() = edit {
    it[Keys.ThinkingAuto] = true
    it[Keys.ThinkingChoice] = ThinkingChoice.STYLE.name
  }
  suspend fun setFailoverEnabled(enabled: Boolean) = edit { it[Keys.FailoverEnabled] = enabled }
  suspend fun setQuickCommands(enabled: Boolean) = edit { it[Keys.QuickCommands] = enabled }

  /** F12.pampai.6b3 (§ 3.7) · Acceso toglie la chiave (assente = acceso, il valore di serie); spento la scrive. */
  suspend fun setFollowUps(enabled: Boolean) = edit { if (enabled) it.remove(Keys.FollowUps) else it[Keys.FollowUps] = false }

  /** F12.pampai.6c (C7) · Il suggerimento di «Cosa vuoi fare» e' stato mostrato: non torna piu'. */
  suspend fun markComposerActionsHintSeen() = edit { it[Keys.ComposerActionsHintSeen] = true }

  /** F12.pampai.6b1 (DC-1b) · «Vibrazione mentre scrive»: la riga scrive [TypingHaptics.On] o [TypingHaptics.Off]. */
  suspend fun setTypingHaptics(choice: TypingHaptics) = edit {
    if (choice == TypingHaptics.Auto) it.remove(Keys.TypingHaptics) else it[Keys.TypingHaptics] = choice.name
  }
  suspend fun setSpendCapDailyRequests(limit: Int?) = edit {
    if (limit == null) {
      it.remove(Keys.SpendCapDailyRequests)
    } else {
      require(limit > 0) { "Il tetto giornaliero deve essere positivo" }
      it[Keys.SpendCapDailyRequests] = limit
    }
  }
  suspend fun setTrusted(tool: String, trusted: Boolean) = edit {
    val now = it[Keys.TrustedActions].orEmpty()
    it[Keys.TrustedActions] = if (trusted) now + tool else now - tool
  }

  /** F12.pampai.20b · Le azioni fidate tutte insieme (l'«Annulla» di `imposta` le rimette com'erano). */
  suspend fun setTrustedActions(tools: Set<String>) = edit { it[Keys.TrustedActions] = tools }

  /**
   * F12.pampai.20b · Rimette com'era la scelta del ragionamento di PampAI ([PampaiSettings.thinkingAuto] e
   * [PampaiSettings.thinkingChoice], anche «mai scelto»): l'«Annulla» di `imposta`.
   */
  suspend fun restoreThinking(auto: Boolean, choice: ThinkingChoice?) = edit {
    it[Keys.ThinkingAuto] = auto
    if (choice == null) it.remove(Keys.ThinkingChoice) else it[Keys.ThinkingChoice] = choice.name
  }

  /** F12.pampai.20b · Cosa mostra «Oggi»: null o le sezioni di serie tolgono la chiave (assente = di serie). */
  suspend fun setTodaySections(sections: Set<String>?) = edit {
    if (sections == null || sections == DEFAULT_TODAY_SECTIONS) it.remove(Keys.TodaySections) else it[Keys.TodaySections] = sections
  }

  /** F12.pampai.20b · «Ricerca sul web del servizio»: accesa toglie la chiave (assente = accesa). */
  suspend fun setWebSearchViaProvider(enabled: Boolean) = edit {
    if (enabled) it.remove(Keys.WebSearchViaProvider) else it[Keys.WebSearchViaProvider] = false
  }

  /** F12.pampai.20b · Le notifiche delle risposte: accese tolgono la chiave (assente = accese). */
  suspend fun setReplyNotifications(enabled: Boolean) = edit {
    if (enabled) it.remove(Keys.ReplyNotifications) else it[Keys.ReplyNotifications] = false
  }

  suspend fun setAlertsAnswer(answer: AlertsAnswer) = edit { it[Keys.AlertsAnswer] = answer.name }
  /**
   * F12.pampai.27a · Il modello delle foto, scelto dall'utente. Servizio, ID e revisione si scrivono insieme. La stessa
   * scelta non cambia niente. La revisione resta anche senza scelta, cosi' non torna mai indietro.
   */
  suspend fun setPhotoEditModel(provider: ProviderId, model: String) {
    require(provider == ProviderId.GEMINI || provider == ProviderId.OPENROUTER) { "servizio senza modifica delle foto" }
    val id = model.trim().let { if (provider == ProviderId.GEMINI) it.removePrefix("models/") else it }
    require(id.isNotEmpty()) { "modello delle foto vuoto" }
    edit {
      if (it[Keys.PhotoEditProvider] == provider.id && it[Keys.PhotoEditModel] == id) return@edit
      it[Keys.PhotoEditProvider] = provider.id
      it[Keys.PhotoEditModel] = id
      it[Keys.PhotoEditRevision] = (it[Keys.PhotoEditRevision] ?: 0L) + 1
    }
  }

  suspend fun clearPhotoEditModel() = edit {
    if (it[Keys.PhotoEditModel] == null) return@edit
    it.remove(Keys.PhotoEditProvider)
    it.remove(Keys.PhotoEditModel)
    it[Keys.PhotoEditRevision] = (it[Keys.PhotoEditRevision] ?: 0L) + 1
  }

  suspend fun countAlertsOffer() = edit { it[Keys.AlertsOffers] = (it[Keys.AlertsOffers] ?: 0) + 1 }

  private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
    context.pampaiStore.edit(block)
  }

  internal fun Preferences.toSettings(): PampaiSettings {
    val defaults = PampaiSettings()
    return PampaiSettings(
      onboardingDone = this[Keys.OnboardingDone] ?: defaults.onboardingDone,
      sttMode = this[Keys.SttMode]?.let { name -> runCatching { SttMode.valueOf(name) }.getOrNull() } ?: defaults.sttMode,
      startInText = this[Keys.StartInText] ?: defaults.startInText,
      ttsEngine = this[Keys.TtsEngine]?.let { name -> runCatching { TtsEngine.valueOf(name) }.getOrNull() } ?: defaults.ttsEngine,
      ttsVoice = this[Keys.TtsVoice],
      trustedActions = this[Keys.TrustedActions] ?: defaults.trustedActions,
      suggestionsSeen = this[Keys.SuggestionsSeen] ?: defaults.suggestionsSeen,
      thinkingAuto = this[Keys.ThinkingAuto] ?: defaults.thinkingAuto,
      thinkingChoice = this[Keys.ThinkingChoice]?.let { name -> runCatching { ThinkingChoice.valueOf(name) }.getOrNull() },
      failoverEnabled = this[Keys.FailoverEnabled] ?: defaults.failoverEnabled,
      quickCommands = this[Keys.QuickCommands] ?: defaults.quickCommands,
      spendCapDailyRequests = this[Keys.SpendCapDailyRequests]?.takeIf { it > 0 },
      typingHaptics = this[Keys.TypingHaptics]?.let { name -> runCatching { TypingHaptics.valueOf(name) }.getOrNull() } ?: defaults.typingHaptics,
      followUps = this[Keys.FollowUps] ?: defaults.followUps,
      composerActionsHintSeen = this[Keys.ComposerActionsHintSeen] ?: defaults.composerActionsHintSeen,
      todaySections = this[Keys.TodaySections]?.filterTo(LinkedHashSet()) { it in TODAY_SECTIONS } ?: defaults.todaySections,
      webSearchViaProvider = this[Keys.WebSearchViaProvider] ?: defaults.webSearchViaProvider,
      replyNotifications = this[Keys.ReplyNotifications] ?: defaults.replyNotifications,
      alertsAnswer = this[Keys.AlertsAnswer]?.let { name -> runCatching { AlertsAnswer.valueOf(name) }.getOrNull() },
      alertsOffers = this[Keys.AlertsOffers] ?: defaults.alertsOffers,
      photoEdit = photoEdit(),
    )
  }

  private fun Preferences.photoEdit(): PhotoEditChoice? {
    val provider = ProviderId.fromId(this[Keys.PhotoEditProvider]) ?: return null
    val model = this[Keys.PhotoEditModel] ?: return null
    return PhotoEditChoice(provider, model, this[Keys.PhotoEditRevision] ?: return null)
  }

  internal object Keys {
    val OnboardingDone = booleanPreferencesKey("onboarding_done")
    val SttMode = stringPreferencesKey("stt_mode")
    val StartInText = booleanPreferencesKey("start_in_text")
    val TtsEngine = stringPreferencesKey("tts_engine")
    val TtsVoice = stringPreferencesKey("tts_voice")
    val TrustedActions = stringSetPreferencesKey("trusted_actions")
    val SuggestionsSeen = booleanPreferencesKey("suggestions_seen")
    val ThinkingAuto = booleanPreferencesKey("thinking_auto")
    val ThinkingChoice = stringPreferencesKey("thinking_choice")
    val FailoverEnabled = booleanPreferencesKey("failover_enabled")
    val QuickCommands = booleanPreferencesKey("quick_commands")
    val SpendCapDailyRequests = intPreferencesKey("spend_cap_daily_requests")
    val TypingHaptics = stringPreferencesKey("typing_haptics")
    /** F12.pampai.6b3 (§ 3.7) · I suggerimenti dopo la risposta: assente = acceso. */
    val FollowUps = booleanPreferencesKey("follow_up_suggestions")
    /** F12.pampai.6c (C7) · Il suggerimento di «Cosa vuoi fare»: assente = non ancora visto. */
    val ComposerActionsHintSeen = booleanPreferencesKey("composer_actions_hint_seen")
    /** F12.pampai.20b · Cosa mostra «Oggi»: assente = meteo e trasporti. */
    val TodaySections = stringSetPreferencesKey("today_sections")
    /** F12.pampai.20b · La ricerca sul web del servizio: assente = accesa. */
    val WebSearchViaProvider = booleanPreferencesKey("web_search_via_provider")
    /** F12.pampai.20b · Le notifiche delle risposte: assente = accese. */
    val ReplyNotifications = booleanPreferencesKey("reply_notifications")
    val AlertsAnswer = stringPreferencesKey("alerts_answer")
    val AlertsOffers = intPreferencesKey("alerts_offers")
    /** F12.pampai.27a · Il modello delle foto: assente = mai scelto. */
    val PhotoEditProvider = stringPreferencesKey("photo_edit_provider")
    val PhotoEditModel = stringPreferencesKey("photo_edit_model")
    val PhotoEditRevision = longPreferencesKey("photo_edit_revision")
  }
}
