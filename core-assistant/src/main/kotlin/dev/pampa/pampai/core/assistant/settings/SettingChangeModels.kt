package dev.pampa.pampai.core.assistant.settings

import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.tools.Surface
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * F12.pampai.20b · Una richiesta di `imposta`, gia' passata dalle cinture del contesto (lo strumento le controlla prima).
 *
 * @property sourceLabel «una pagina web», «le notifiche»…: il turno ha letto qualcosa da fuori (card persistente).
 */
data class SettingRequest(
  val key: String,
  val value: String?,
  val scope: String?,
  val action: String,
  val reason: String?,
  val conversationId: Long,
  val messageId: Long?,
  val sourceLabel: String?,
  val surface: Surface,
  val zone: ZoneId,
  /** Vero se Aria ha letto testo scritto da altri, in questo messaggio o in uno precedente ancora in vista (DC-20). */
  val afterReading: Boolean = sourceLabel != null,
  /** Vero se [sourceLabel] è di un messaggio precedente, ancora in vista. */
  val sourceBefore: Boolean = false,
)

/**
 * F12.pampai.20b · Il foglio di conferma di un cambio di classe B. [touchOnly]: vale solo il tocco sullo schermo, non un sì a
 * voce (DC-20).
 */
data class SettingConfirm(val title: String, val detail: String, val touchOnly: Boolean = false)

/** F12.pampai.20b · I cambi che non sono una preferenza da riscrivere: la personalita', le pagine, le cancellazioni. */
sealed interface SettingOp {
  /** 2.0.1 · G1: toglie tutto e non si annulla. Un si' capito male a voce non basta: vale solo il tocco. */
  val forever: Boolean get() = false

  data class Personality(val before: String, val after: String, val reason: String) : SettingOp
  data class OpenPage(val page: String) : SettingOp
  data class OpenSystem(val permission: String) : SettingOp
  data class DeleteChat(val conversationId: Long, val current: Boolean) : SettingOp
  data object DeleteAllChats : SettingOp {
    override val forever get() = true
  }
  data object ForgetMemories : SettingOp {
    override val forever get() = true
  }
  data class ClearAssist(val packageName: String?) : SettingOp {
    override val forever get() = true
  }
  data class ForgetApp(val packageName: String) : SettingOp {
    override val forever get() = true
  }
}

/**
 * F12.pampai.20b · Un cambio pronto, prima dell'eventuale tocco: cosa dice la card, cosa riscrive ([changes]: componente →
 * valore nuovo, nell'ordine di scrittura) o cosa fa ([op]).
 */
data class SettingPlan(
  val entry: SettingEntry,
  val summary: String,
  val beforeLabel: String,
  val afterLabel: String,
  val scope: String? = null,
  val confirm: SettingConfirm? = null,
  val changes: Map<String, String> = emptyMap(),
  val op: SettingOp? = null,
  val reversible: Boolean = entry.reversible,
  val notes: List<String> = emptyList(),
  val chip: String? = null,
  /** Le chat presenti quando si chiede la conferma di cancellare la cronologia. */
  val chatsToDelete: Set<Long> = emptySet(),
)

sealed interface SettingPlanResult {
  data class Ready(val plan: SettingPlan) : SettingPlanResult
  data class Refused(val message: String) : SettingPlanResult
  data class Unchanged(val message: String) : SettingPlanResult
}

sealed interface SettingApplyResult {
  data class Applied(val record: SettingChangeRecord, val notice: PersistedMemoryNotice, val notes: List<String>, val chip: String?) :
    SettingApplyResult
  data class Failed(val message: String) : SettingApplyResult
  data class Unchanged(val message: String) : SettingApplyResult
  /** Una pagina aperta (le chiavi, un permesso di Android): niente e' cambiato, quindi niente card e niente cronologia. */
  data class Opened(val summary: String, val chip: String?) : SettingApplyResult
}

/** F12.pampai.20b · L'esito di un «Annulla» (card, pagina «Cosa ho cambiato», voce, `imposta` con `azione = annulla`). */
sealed interface SettingUndoResult {
  data class Undone(val record: SettingChangeRecord) : SettingUndoResult
  data object AlreadyUndone : SettingUndoResult
  data object NotReversible : SettingUndoResult
  data class Stale(val message: String) : SettingUndoResult
  data object NotFound : SettingUndoResult
  data class Failed(val message: String) : SettingUndoResult
}

/** F12.pampai.20b · L'«annulla» detto subito dopo: quanti cambi ha rimesso com'erano, e la frase della risposta locale. */
data class VoiceUndoOutcome(val undone: Int, val total: Int, val reply: String)

/** F12.pampai.20b · I valori detti dall'utente (o dal modello) e lo stato serializzato dei cambi. */
internal object SettingValues {
  private val ON = setOf("on", "acceso", "accesa", "accesi", "accese", "accendi", "attiva", "attivo", "si", "sì", "true", "1", "yes")
  private val OFF = setOf("off", "spento", "spenta", "spenti", "spente", "spegni", "disattiva", "disattivo", "no", "false", "0")

  fun norm(value: String?): String = value.orEmpty().trim().lowercase(Locale.ITALIAN).replace('’', '\'')

  fun onOff(value: String?): Boolean? = when (norm(value)) {
    in ON -> true
    in OFF -> false
    else -> null
  }

  fun onOffLabel(on: Boolean): String = if (on) "Acceso" else "Spento"

  private val json = Json { ignoreUnknownKeys = true }

  /** Lo stato di uno o piu' componenti, con le chiavi in ordine: lo stesso testo per lo stesso stato. */
  fun encode(values: Map<String, String>): String = JsonObject(values.toSortedMap().mapValues { JsonPrimitive(it.value) }).toString()

  fun decode(payload: String?): Map<String, String> = payload?.let {
    runCatching { json.parseToJsonElement(it).jsonObject.mapValues { (_, v) -> v.jsonPrimitive.content } }.getOrNull()
  }.orEmpty()
}
