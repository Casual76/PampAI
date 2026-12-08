package dev.pampa.pampai.assist

import android.app.Application
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistChatStore
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.testing.ScriptedAiAssistExecutor
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller
import java.util.concurrent.CopyOnWriteArrayList

/**
 * L'applicazione delle prove dell'ospite: niente Hilt, un ospite dell'engine con un esecutore a copione (i pezzi di prova
 * P-01 di `engine-ai-bridge`) e una cassetta dei ricordi che ricorda le chiamate.
 */
class AssistTestApp : Application(), AssistHostSource {
  val executor = ScriptedAiAssistExecutor { _, sink -> sink.text("Risposta a copione.") }
  /** Le chat «Dalle app» dell'ospite di prova (per l'Activity di passaggio: di chi e' una chat). */
  val chats = InMemoryAiAssistChatStore()
  val host: AiAssistHost by lazy { AiAssistHost(executor, InMemoryAiAssistConsentStore(), texts = AiAssistTextChats(chats)) }
  val memoryCalls = CopyOnWriteArrayList<Triple<String, String, AiMemoryCaller>>()

  /** F12.pampai.19: l'archivio delle conversazioni importate di prova (quello vero e' provato in `:core-assistant`). */
  val importer = InMemoryAiAssistChatImporter()
  @Volatile var importEnabled = true

  override fun assistChatImporter(): AiAssistChatImporter? = if (importEnabled) importer else null

  override fun assistHost(): AiAssistHost = host

  override suspend fun assistMemory(method: String, json: String, caller: AiMemoryCaller): String {
    memoryCalls += Triple(method, json, caller)
    return """{"outcome":"saved"}"""
  }
}

/**
 * I nomi del filo dell'assistenza (protocollo 3), come li scrive un'app: `AiAssistProtocol` dell'engine e' `internal`,
 * quindi le prove usano le stringhe del contratto pubblico (quelle che un'app vera manda).
 */
internal object Wire {
  const val METHOD_NEGOTIATE = "negotiate"
  const val METHOD_SCOPE = "assist_scope"
  const val METHOD_ASK = "assist_ask"
  const val METHOD_POLL = "assist_poll"
  const val METHOD_IMPORT = "assist_import"
  const val KEY_JSON = "json"
  const val TYPE_STATUS = "status"
  const val TYPE_TEXT = "text"
  const val TYPE_DONE = "done"
  const val CAP_UNTRUSTED = "assist_untrusted"
  /** La versione del contratto delle domande non fidate (`AiAssistExecutor.untrustedContract`, F8.123b). */
  const val UNTRUSTED_CONTRACT = 1
}
