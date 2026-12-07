package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.research.ResearchSources
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4a2 · Tabella delle revoche (4 operazioni distinte, ognuna con il proprio perimetro esatto):
 * 1. [forgetApp] («Dimentica l'app»): revoca consensi + ferma subito le domande in corso (`host.forget`),
 *    cancella `assist_history` con guardia contro riapparizione tardiva della sessione appena uccisa,
 *    chiama l'hook chat/file per `.4b`/`.4c`, cancella i ricordi proposti dall'app e resetta il blocco memoria.
 *    Non tocca **mai** le chat normali di PampAI.
 * 2. [clearAppHistory] («Togli la cronologia»): cancella solo `assist_history` + hook chat/file;
 *    lascia intatti consensi, domande in corso, ricordi proposti e chat normali.
 * 3. [forgetAppMemories] («Togli i ricordi di quest'app»): cancella solo i ricordi originati dall'app;
 *    lascia intatti consensi, cronologia «Dalle app» e chat normali.
 * 4. [revokeSourceGrant] («Revoca la fonte»): revoca il `SourceGrant` della ricerca e cancella i ricordi
 *    legati a quel grant; lascia intatti consensi Assist e cronologia «Dalle app».
 */
@Singleton
class AssistRevocationCoordinator internal constructor(
  private val host: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revokeGrant: suspend (String) -> Unit,
  private val onForgetChats: suspend (String) -> Unit = {},
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    researchSources: ResearchSources,
  ) : this(
    host = { hosting.host },
    historyStore = historyStore,
    memoryRepository = memoryRepository,
    revokeGrant = { id ->
      researchSources.revoke(id)
      memoryRepository.forgetFromGrant(id)
    },
  )

  /** «Dimentica l'app»: revoca consensi, ferma domande in corso, svuota cronologia/chat/file/ricordi dell'app, resetta blocco memoria. */
  suspend fun forgetApp(packageName: String) {
    val assistHost = host()
    historyStore.beginForget(packageName)
    try {
      assistHost.forget(packageName)
    } finally {
      historyStore.endForget(packageName, clock()) {
        assistHost.consents.appConsent(packageName) == AiAssistConsentState.Allowed
      }
    }
    historyStore.deleteApp(packageName)
    onForgetChats(packageName)
    memoryRepository.forgetFromApp(packageName)
    memoryRepository.setAppBlocked(packageName, false)
  }

  /** «Togli la cronologia»: solo `assist_history` dell'app + hook chat/file; consensi, domande in corso e ricordi intatti. */
  suspend fun clearAppHistory(packageName: String) {
    historyStore.deleteApp(packageName)
    onForgetChats(packageName)
  }

  /** «Togli i ricordi di quest'app»: solo i ricordi originati da [packageName]; consensi e cronologia intatti. */
  suspend fun forgetAppMemories(packageName: String) {
    memoryRepository.forgetFromApp(packageName)
  }

  /** «Revoca la fonte»: revoca il `SourceGrant` e rimuove i ricordi legati a quel grant; consensi Assist e cronologia intatti. */
  suspend fun revokeSourceGrant(grantId: String) {
    revokeGrant(grantId)
  }
}
