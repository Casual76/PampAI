package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Un cambio esplicito nelle impostazioni invalida anche A → B → A senza lavori intermedi. */
class TranscribeModelApprovals @Inject constructor(private val database: dagger.Lazy<PampaiDatabase>) {
  suspend fun clearService(provider: ProviderId) = withContext(Dispatchers.IO) {
    database.get().modelApprovals().clearService(provider.id)
  }
}
