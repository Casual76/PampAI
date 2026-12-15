package dev.pampa.pampai.feature.assistant.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.pampa.pampai.core.assistant.settings.SettingChangeExecutor
import dev.pampa.pampai.core.assistant.settings.SettingChangesSnapshot
import dev.pampa.pampai.core.assistant.settings.SettingUndoResult
import javax.inject.Inject
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * F12.pampai.20b · «Cosa ho cambiato», sotto «Aria e tu»: tutte le impostazioni cambiate da Aria (dalla chat o a voce), dal
 * piu' recente, con **Annulla** finche' si puo'. Lo stato viene dalla cassaforte cifrata dei cambi; l'«Annulla» passa
 * dall'esecutore, che aggiorna anche la card in chat. Le frasi di esito arrivano in [messages].
 */
@HiltViewModel
class SettingChangesViewModel @Inject constructor(private val executor: SettingChangeExecutor) : ViewModel() {

  val state: StateFlow<SettingChangesSnapshot> = executor.changes.state

  private val feedback = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  /** «Fatto: …», «Nel frattempo…»: una frase alla volta. */
  val messages: SharedFlow<String> = feedback.asSharedFlow()

  init {
    viewModelScope.launch { executor.changes.ensureLoaded() }
  }

  /** «Annulla» su una voce. */
  fun undo(changeId: String) = viewModelScope.launch {
    val title = state.value.changes.firstOrNull { it.id == changeId }?.title
    feedback.tryEmit(SettingChangesTexts.undoOutcome(executor.undo(changeId), title))
  }

  /** «Riprova» quando la cassaforte non si leggeva. */
  fun retry() = viewModelScope.launch { executor.changes.retry() }
}

/** F12.pampai.20b · Le parole della pagina «Cosa ho cambiato». */
internal object SettingChangesTexts {
  const val TITLE = "Cosa ho cambiato"
  const val SUBTITLE = "Le impostazioni cambiate da Aria dalla chat o a voce."
  const val EMPTY_TITLE = "Ancora nessun cambio"
  const val EMPTY_MESSAGE = "Quando chiedi ad Aria di cambiare un'impostazione, la ritrovi qui con Annulla."
  const val UNREADABLE_TITLE = "Cronologia non leggibile"
  const val RETRY = "Riprova"
  const val UNDO = "Annulla"
  const val UNDONE = "Annullato"
  const val STALE = "Superato"
  const val NOT_REVERSIBLE = "Non annullabile"

  fun source(label: String): String = "Dopo aver letto $label"

  fun beforeAfter(before: String, after: String): String? {
    val b = before.takeIf { it.isNotBlank() && it != "—" }
    val a = after.takeIf { it.isNotBlank() && it != "—" }
    return when {
      b != null && a != null -> "$b → $a"
      a != null -> a
      else -> null
    }
  }

  fun undoOutcome(result: SettingUndoResult, title: String?): String = when (result) {
    is SettingUndoResult.Undone -> title?.let { "Fatto: «$it» è tornato com'era." } ?: "Fatto: è tornato com'era."
    SettingUndoResult.AlreadyUndone -> "Questo cambio era già annullato."
    SettingUndoResult.NotReversible -> "Questo cambio non si può annullare."
    is SettingUndoResult.Stale -> result.message
    SettingUndoResult.NotFound -> "Non trovo più questo cambio."
    is SettingUndoResult.Failed -> result.message
  }
}
