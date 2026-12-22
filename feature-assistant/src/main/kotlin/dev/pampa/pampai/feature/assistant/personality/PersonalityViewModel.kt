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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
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
  private val writes: PersonalityWrites,
) : ViewModel() {

  /** Per le prove: un'ora fissa. */
  internal var clock: () -> Long = System::currentTimeMillis

  val state: StateFlow<PersonalitySnapshot> = store.state

  /** Le frasi di esito («Salvata», «Troppo lunga»…), una alla volta. */
  val messages: SharedFlow<String> get() = writes.messages

  /** Il testo che si sta scrivendo in cassaforte, o null. Non sta nella pagina: dopo un'app ricreata non resta acceso. */
  val saving: StateFlow<String?> get() = writes.saving

  /** L'ultimo ritorno riuscito a un testo di prima, col suo numero. */
  val restored: StateFlow<PersonalityRestored?> get() = lastRestored
  private val lastRestored = MutableStateFlow<PersonalityRestored?>(null)

  init {
    viewModelScope.launch { store.ensureLoaded() }
  }

  /** «Salva»: il testo scritto, nelle tre sezioni. */
  fun save(text: String) = writes.scope.launch {
    writes.saving(text) { report(store.applyUserEdit(text, clock()), saved = PersonalityTexts.SAVED) }
  }

  /** «Torna all'originale», dopo la conferma. */
  fun restoreDefault() = writes.scope.launch {
    reportRestored(store.restoreDefault(clock()), saved = PersonalityTexts.RESTORED_DEFAULT)
  }

  /** «Torna a questa versione», dopo la conferma. */
  fun restoreVersion(versionId: String) = writes.scope.launch {
    reportRestored(store.restoreVersion(versionId, clock()), saved = PersonalityTexts.RESTORED_VERSION)
  }

  private fun reportRestored(result: PersonalityWriteResult, saved: String) {
    val soul = when (result) {
      is PersonalityWriteResult.Saved -> result.soul
      is PersonalityWriteResult.Unchanged -> result.soul
      is PersonalityWriteResult.Refused -> null
    }
    if (soul != null) lastRestored.value = PersonalityRestored(soul, number = (lastRestored.value?.number ?: 0) + 1)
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
    writes.say(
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

/** Un ritorno riuscito a un testo di prima, col testo che c'e' adesso. [number] sale a ogni ritorno: due uguali sono due. */
data class PersonalityRestored(val text: String, val number: Int)
