package dev.pampa.pampai.feature.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** I permessi che la persona sceglie, app per app, in «App che usano PampAI». */
enum class AssistPermission { APP, PAGE, FILE, CORRECT, IMAGE_EDIT }

/**
 * L'ordine dei tocchi in «App che usano PampAI». **Vince sempre l'ultimo**: un tocco si confronta con l'ultima scelta chiesta
 * ([asked]) e non con quella che si vede, che puo' essere ancora vecchia; quello che riguarda una stessa app va in fila
 * ([inTurn]); un tocco superato prima di essere scritto non si scrive piu' ([isLast]).
 *
 * Dura quanto l'app: chi tocca «Nega» ed esce subito ha comunque negato. Tutto sul thread principale.
 */
@Singleton
class AssistPermissionWrites @Inject constructor() {
  internal class Ask(val packageName: String, val permission: AssistPermission, val state: AiAssistConsentState)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val turns = HashMap<String, Mutex>()
  private val last = HashMap<Pair<String, AssistPermission>, Ask>()

  /** L'ultima scelta chiesta e non ancora finita, o null: allora vale il registro. */
  internal fun asked(packageName: String, permission: AssistPermission): AiAssistConsentState? = last[packageName to permission]?.state

  internal fun ask(packageName: String, permission: AssistPermission, state: AiAssistConsentState): Ask =
    Ask(packageName, permission, state).also { last[packageName to permission] = it }

  internal fun isLast(ask: Ask): Boolean = last[ask.packageName to ask.permission] === ask

  /** Scritta, non riuscita o lasciata perdere: da qui vale il registro, se intanto non e' arrivato un altro tocco. */
  internal fun done(ask: Ask) {
    if (isLast(ask)) last.remove(ask.packageName to ask.permission)
  }

  /** [block] quando le cose chieste prima per [packageName] sono finite. La fila e' nell'ordine delle chiamate. */
  internal fun inTurn(packageName: String, block: suspend () -> Unit): Job {
    val turn = turns.getOrPut(packageName) { Mutex() }
    return scope.launch { turn.withLock { block() } }
  }
}
