package dev.pampa.pampai.feature.assistant.assist

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.4b/4c · `OPEN_ASSIST_CHAT`: la chat che l'Activity di passaggio chiede di aprire c'e' ed e' pronta?
 * (L'Activity ha gia' controllato che sia dell'app che chiede.) Accetta sia chat con file (v4) sia chat di testo (v5).
 */
@HiltViewModel
class AssistChatLinkViewModel @Inject constructor(private val store: AssistChatStore) : ViewModel() {
  suspend fun ready(chatId: String): Boolean = try {
    withContext(Dispatchers.IO) { store.chat(chatId)?.ready == true }
  } catch (e: CancellationException) {
    throw e
  } catch (ignored: Exception) {
    false
  }
}
