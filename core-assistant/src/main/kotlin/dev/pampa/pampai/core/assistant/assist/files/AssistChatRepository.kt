package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatQueue
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/**
 * F12.pampai.4b · Le operazioni di PampAI sulle chat dei file, sopra il registro ([AssistChatStore]) e lo spazio delle
 * copie:
 * - [deleteChat] (elimina dalla pagina, e ogni revoca): aspetta che la chat sia libera nella sua fila
 *   (`host.chatQueue.withChat`, una domanda in corso finisce prima), toglie **subito** la copia (se la cancellazione non
 *   riesce resta in `assist_pending_deletes` e si riprova, ma la chat va via lo stesso) e la riga coi suoi turni;
 * - [deleteAppChats] tutte le chat di un'app e le loro copie, per «Togli la cronologia» e «Dimentica l'app»
 *   (`AssistRevocationCoordinator.onForgetChats`). **Mai** le conversazioni normali di PampAI;
 * - [renewFileExpiry] il termine della copia, `adesso + keepDays`, quando una domanda di PampAI da' il file al modello.
 */
@Singleton
class AssistChatRepository internal constructor(
  private val store: AssistChatStore,
  private val storage: AiAssistFileStorage,
  private val queue: () -> AiAssistChatQueue,
  private val keepDays: () -> Int = { AiAssistFileCapabilities.DefaultKeepDays },
) {
  @Inject constructor(store: AssistChatStore, storage: PampaiAssistFileStorage, hosting: dagger.Lazy<PampaiAssistHosting>) :
    this(store, storage, { hosting.get().host.chatQueue }, { hosting.get().host.fileKeepDays })

  /** Toglie la chat, la sua copia e i suoi turni. Falso se non c'era. */
  suspend fun deleteChat(chatId: String): Boolean = queue().withChat(chatId) {
    val chat = store.chat(chatId) ?: return@withChat false
    chat.filePath?.let { path ->
      // Se la copia non va via resta segnata (P-15): la pulizia la riprova. La chat si toglie comunque.
      try {
        storage.delete(path)
      } catch (e: CancellationException) {
        throw e
      } catch (ignored: Exception) {
        // gia' in assist_pending_deletes
      }
    }
    store.deleteChatRow(chatId)
    true
  }

  /** Toglie tutte le chat di [packageName] con le copie e i turni. Restituisce quante. */
  suspend fun deleteAppChats(packageName: String): Int {
    var removed = 0
    for (chat in store.chatsOf(packageName)) {
      if (deleteChat(chat.chatId)) removed++
    }
    return removed
  }

  /** Toglie tutte le chat dei file di tutte le app («Svuota tutto» di «Dalle app»). Restituisce quante. */
  suspend fun deleteAllChats(): Int {
    var removed = 0
    for (chat in store.chats()) {
      if (deleteChat(chat.chatId)) removed++
    }
    return removed
  }

  /** Il termine nuovo della copia di [chatId]: [nowMillis] + [keepDays] giorni. Falso se la copia non c'e' piu'. */
  suspend fun renewFileExpiry(chatId: String, nowMillis: Long, keepDays: Int = this.keepDays()): Boolean =
    store.renewFileExpiry(chatId, nowMillis + keepDays * DAY_MILLIS)

  fun observeChats(): Flow<List<AssistChatEntity>> = store.observeChats()

  private companion object {
    const val DAY_MILLIS = 86_400_000L
  }
}
