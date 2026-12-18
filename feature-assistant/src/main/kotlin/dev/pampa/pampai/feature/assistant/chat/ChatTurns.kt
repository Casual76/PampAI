package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.aiui.chat.FluidChatScrollKeys
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageRole
import dev.pampa.pampai.core.assistant.runtime.PageId

/**
 * F12.pampai.6b3 (tappa 7, § 2.2, C2) · Un turno della lista (`fluidChatTurn`): la domanda e la sua
 * risposta in un solo item, con chiave stabile legata al padre della domanda ([turnKey]) cosi' le
 * versioni della domanda («Modifica e rinvia») e della risposta («Rigenera», varianti) si scambiano
 * dentro `MessageSlot` senza muovere l'item.
 */
internal data class ChatTurn(
  val question: Message?,
  val answer: Message?,
  val key: String,
)

/**
 * F12.pampai.6d · Quale lista mostra la chat. L'engine fa ereditare a una chat appena nata la lista della pagina nuova solo se
 * prima dell'id si è vista la bolla viva. Una domanda in attesa può uscire dalla coda e finire in Room fra due fotogrammi: la
 * lista si rifaceva, e fino al fondo spariva tutta la pagina, campo compreso. Qui decide la pagina del runtime.
 */
internal class ChatPageKeys(private val keys: FluidChatScrollKeys) {
  private var fresh: PageId? = null
  private var last: Long? = null

  fun keyFor(state: ChatUiState): String {
    val id = state.conversation?.id
    if (id == null) state.page?.takeIf { (it.key ?: 0L) < 0L }?.let { fresh = it }
    else if (last == null) fresh?.let { keys.keyFor(null, liveShown = state.page?.isSame(it) == true) }
    last = id
    return keys.keyFor(id, liveShown = state.live != null)
  }
}

/** Chiave stabile di un turno nella lista: dal padre della domanda (`0` per il primo turno). */
internal fun turnKey(parentId: Long?): String = "turn-${parentId ?: 0L}"

/**
 * Raggruppa il cammino mostrato in turni (domanda + risposta). Una domanda senza risposta fa un
 * turno con `answer = null`; una risposta orfana (senza domanda davanti) fa un turno da sola.
 */
internal fun chatTurns(messages: List<Message>): List<ChatTurn> {
  if (messages.isEmpty()) return emptyList()
  val result = ArrayList<ChatTurn>((messages.size + 1) / 2)
  var i = 0
  while (i < messages.size) {
    val current = messages[i]
    if (current.role == MessageRole.USER) {
      val next = messages.getOrNull(i + 1)
      if (next != null && next.role == MessageRole.ASSISTANT && (next.parentId == null || next.parentId == current.id)) {
        result += ChatTurn(question = current, answer = next, key = turnKey(current.parentId))
        i += 2
      } else {
        result += ChatTurn(question = current, answer = null, key = turnKey(current.parentId))
        i += 1
      }
    } else {
      result += ChatTurn(question = null, answer = current, key = "turn-a-${current.parentId ?: current.id}")
      i += 1
    }
  }
  return result
}

/**
 * La chiave del turno della risposta (o domanda) da rigenerare: `turnKey(domanda.parentId)`,
 * cercando la domanda (`message.parentId`) in [messages].
 */
internal fun regenerateTurnKey(messages: List<Message>, message: Message): String {
  val question = if (message.role == MessageRole.USER) message
  else message.parentId?.let { pid -> messages.firstOrNull { it.id == pid } }
  return turnKey(question?.parentId)
}

/** Numero del turno (1-based) per il registro `ChatFollow`, senza mai scrivere testo dei messaggi. */
internal fun turnLogNumber(turns: List<ChatTurn>, key: String): Int {
  val existing = turns.indexOfFirst { it.key == key }
  return if (existing >= 0) existing + 1 else turns.size + 1
}
