package dev.pampa.pampai.feature.assistant.assist

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4b · `OPEN_ASSIST_CHAT`: la chat che l'Activity di passaggio chiede di aprire c'e' ed e' pronta? (L'Activity
 * ha gia' controllato che sia dell'app che chiede.) Una chat di testo del protocollo 5 non si apre qui.
 */
@HiltViewModel
class AssistChatLinkViewModel @Inject constructor(private val store: AssistChatStore) : ViewModel() {
  suspend fun ready(chatId: String): Boolean = try {
    withContext(Dispatchers.IO) { store.chat(chatId)?.let { it.ready && !it.text } == true }
  } catch (e: CancellationException) {
    throw e
  } catch (ignored: Exception) {
    false
  }
}
