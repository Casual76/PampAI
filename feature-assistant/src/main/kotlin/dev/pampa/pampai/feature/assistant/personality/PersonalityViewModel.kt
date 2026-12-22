package dev.pampa.pampai.feature.assistant.personality

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pampa.pampai.core.assistant.personality.PersonalitySnapshot
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.personality.PersonalityWriteResult
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * F12.pampai.20a · La pagina «La personalità di Aria»: la base in sola lettura, `soul.md` da scrivere (DC-8), «Scarica
 * `soul.md`», «Torna all'originale» e la cronologia con «Torna a questa versione». Tutto passa da [PersonalityStore], su
 * IO; le frasi di esito arrivano in [messages].
 */
@HiltViewModel
class PersonalityViewModel @Inject constructor(
  @ApplicationContext private val context: Context,
  private val store: PersonalityStore,
) : ViewModel() {

  /** Per le prove: un'ora fissa. */
  internal var clock: () -> Long = System::currentTimeMillis

  val state: StateFlow<PersonalitySnapshot> = store.state

  private val feedback = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  /** Le frasi di esito («Salvata», «Troppo lunga»…), una alla volta. */
  val messages: SharedFlow<String> = feedback.asSharedFlow()

  /** Quello che la persona ha chiesto si scrive fino in fondo anche se intanto esce: [viewModelScope] finisce con la pagina. */
  private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  /** Il testo che si sta scrivendo in cassaforte, o null. Vive qui e non nella pagina: dopo un'app ricreata non resta acceso. */
  val saving: StateFlow<String?> get() = savingText
  private val savingText = MutableStateFlow<String?>(null)

  /** L'ultimo ritorno riuscito a un testo di prima; ogni volta un oggetto nuovo. */
  val restored: StateFlow<PersonalityRestored?> get() = lastRestored
  private val lastRestored = MutableStateFlow<PersonalityRestored?>(null)

  init {
    viewModelScope.launch { store.ensureLoaded() }
  }

  /** «Salva»: il testo scritto, nelle tre sezioni. */
  fun save(text: String) = writes.launch {
    savingText.value = text
    try {
      report(store.applyUserEdit(text, clock()), saved = PersonalityTexts.SAVED)
    } finally {
      // Un secondo «Salva» puo' aver gia' preso il posto: si spegne solo il proprio.
      savingText.compareAndSet(text, null)
    }
  }

  /** «Torna all'originale», dopo la conferma. */
  fun restoreDefault() = writes.launch {
    reportRestored(store.restoreDefault(clock()), saved = PersonalityTexts.RESTORED_DEFAULT)
  }

  /** «Torna a questa versione», dopo la conferma. */
  fun restoreVersion(versionId: String) = writes.launch {
    reportRestored(store.restoreVersion(versionId, clock()), saved = PersonalityTexts.RESTORED_VERSION)
  }

  private fun reportRestored(result: PersonalityWriteResult, saved: String) {
    when (result) {
      is PersonalityWriteResult.Saved -> lastRestored.value = PersonalityRestored(result.soul)
      is PersonalityWriteResult.Unchanged -> lastRestored.value = PersonalityRestored(result.soul)
      is PersonalityWriteResult.Refused -> Unit
    }
    report(result, saved)
  }

  /** Riprova a leggere una cassaforte che non si leggeva. */
  fun retry() = viewModelScope.launch { store.retry() }

  /**
   * «Scarica `soul.md`»: il file in `cacheDir/fluid-share/personalita/`, la cartella che il `FileProvider` di condivisione
   * dell'engine espone gia' (niente provider nuovo, niente permessi). Null se non si riesce a scriverlo.
   */
  suspend fun exportFile(): File? = withContext(Dispatchers.IO) {
    runCatching {
      val dir = File(File(context.cacheDir, SHARE_FOLDER), "personalita").apply { mkdirs() }
      File(dir, "soul.md").apply { writeText(store.exportSoulMarkdown(), Charsets.UTF_8) }
    }.getOrNull()
  }

  private fun report(result: PersonalityWriteResult, saved: String) {
    feedback.tryEmit(
      when (result) {
        is PersonalityWriteResult.Saved -> saved
        is PersonalityWriteResult.Unchanged -> PersonalityTexts.UNCHANGED
        is PersonalityWriteResult.Refused -> result.message
      },
    )
  }

  private companion object {
    /** La cartella delle uscite dell'engine (`FluidShareFiles`), come `ChatShareFiles`. */
    const val SHARE_FOLDER = "fluid-share"
  }
}

/** Un ritorno riuscito a un testo di prima, col testo che c'e' adesso. Non e' una `data class`: due ritorni uguali sono due. */
class PersonalityRestored(val text: String)
