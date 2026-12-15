package dev.pampa.pampai.core.assistant.assist.transcribe

import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import java.io.FileNotFoundException
import dev.pampa.pampai.core.assistant.startup.usable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * F12.pampai.5a · Il provider dei risultati (P-31a): da qui le app leggono la trascrizione finita (il JSON coi tempi delle
 * parole), solo in lettura, solo col permesso dato all'uid della voce. Non esportato, `grantUriPermissions`: lo
 * controlla `AiAssistResults.requireDeclared`. Il registro e' lo stesso che riceve l'ospite ([TranscribeParts.registry]).
 */
class PampaiResultProvider : AiAssistResultProvider() {
  override fun registry(): AiAssistResultRegistry {
    val app = context?.applicationContext ?: throw FileNotFoundException(AiAssistError.ResultGone)
    val deps = EntryPointAccessors.fromApplication(app, TranscribeWorkerEntryPoint::class.java)
    return runBlocking(Dispatchers.IO) {
      if (deps.dataStartup().ensureStarted().usable) deps.hosting().transcriptionParts?.registry else null
    }
      ?: throw FileNotFoundException(AiAssistError.ResultGone)
  }
}
