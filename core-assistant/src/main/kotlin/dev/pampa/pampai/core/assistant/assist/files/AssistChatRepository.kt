package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatQueue
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import android.util.Log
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
 *
 * L7 (K6): le eliminazioni girano su IO, mai sul filo di chi chiama, e su uno scope dell'applicazione ([AssistDurable]):
 * finiscono anche se la pagina che le ha chieste si chiude. L2: «Togli la cronologia», «Dimentica l'app» e «Svuota tutto»
 * alzano prima la generazione della guardia del registro, cosi' una chat con un file ancora in arrivo non riappare.
 * L9: una copia che non va via e che non si riesce nemmeno a segnare finisce nel log (solo il tipo dell'errore, SEC-35);
 * la ritrova la pulizia delle copie senza chat.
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
  suspend fun deleteChat(chatId: String): Boolean = AssistDurable.run { removeChat(chatId) }

  /** Toglie tutte le chat di [packageName] con le copie e i turni. Restituisce quante. */
  suspend fun deleteAppChats(packageName: String): Int = AssistDurable.run {
    // F12.pampai.19: finche' le chat dell'app vanno via nessun suo filo si importa (e si conferma) in mezzo.
    store.beginOwnerClear(packageName)
    try {
      store.advanceOwnerGeneration(packageName)
      var removed = 0
      for (chat in store.chatsOf(packageName)) {
        if (removeChat(chat.chatId)) removed++
      }
      removed
    } finally {
      store.endOwnerClear(packageName)
    }
  }

  /** Toglie tutte le chat dei file di tutte le app («Svuota tutto» di «Dalle app»). Restituisce quante. */
  suspend fun deleteAllChats(): Int = AssistDurable.run {
    // F12.pampai.19: anche i fili importati, e nessun import confermato mentre si svuota.
    store.beginAllClear()
    try {
      store.advanceAllGeneration()
      var removed = 0
      for (chat in store.chats()) {
        if (removeChat(chat.chatId)) removed++
      }
      store.forgetPendingQuestions()
      removed
    } finally {
      store.endAllClear()
    }
  }

  /** L2: «Dimentica l'app» comincia (per `AssistRevocationCoordinator`). */
  fun beginOwnerRevoke(packageName: String) = store.beginOwnerRevoke(packageName)

  /** L2: «Dimentica l'app» e' finita; una chat nuova dell'app nasce solo col si' di nuovo ([isAllowed]). */
  fun endOwnerRevoke(packageName: String, isAllowed: () -> Boolean) = store.endOwnerRevoke(packageName, isAllowed)

  /** F12.pampai.19: alza la guardia di cancellazione per [packageName] prima della fase `assist_history` («Togli la cronologia»). */
  fun beginOwnerClear(packageName: String) = store.beginOwnerClear(packageName)

  /** Fine di [beginOwnerClear] (in un `finally`). */
  fun endOwnerClear(packageName: String) = store.endOwnerClear(packageName)

  /** F12.pampai.19: alza la guardia globale prima della fase `assist_history` («Svuota tutto»). */
  fun beginAllClear() = store.beginAllClear()

  /** Fine di [beginAllClear] (in un `finally`). */
  fun endAllClear() = store.endAllClear()

  private suspend fun removeChat(chatId: String): Boolean = queue().withChat(chatId) {
    val chat = store.chat(chatId) ?: return@withChat false
    chat.filePath?.let { path ->
      // Se la copia non va via resta segnata (P-15): la pulizia la riprova. La chat si toglie comunque.
      try {
        storage.delete(path)
      } catch (e: CancellationException) {
        throw e
      } catch (e: CopyNotQueuedException) {
        // Ne' tolta ne' segnata: la ritrova la pulizia delle copie senza chat. Solo il tipo (SEC-35).
        note("copia non tolta e non segnata (${e.cause?.let { it::class.java.simpleName } ?: "?"})")
      } catch (e: java.io.IOException) {
        // gia' in assist_pending_deletes
      } catch (e: Exception) {
        note("copia non tolta (${e::class.java.simpleName})")
      }
    }
    store.deleteChatRow(chatId)
    true
  }

  private fun note(line: String) {
    runCatching { Log.w(TAG, line) }
  }

  /** Il termine nuovo della copia di [chatId]: [nowMillis] + [keepDays] giorni. Falso se la copia non c'e' piu'. */
  suspend fun renewFileExpiry(chatId: String, nowMillis: Long, keepDays: Int = this.keepDays()): Boolean =
    store.renewFileExpiry(chatId, nowMillis + keepDays * DAY_MILLIS)

  fun observeChats(): Flow<List<AssistChatEntity>> = store.observeChats()

  private companion object {
    const val DAY_MILLIS = 86_400_000L
    const val TAG = "AssistChats"
  }
}
