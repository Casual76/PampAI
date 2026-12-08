package dev.pampa.pampai.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryCaller

/**
 * F12.pampai.4a1 · L'ospite dell'assistenza di PampAI (protocollo 3 di `engine-ai-bridge`; dal 4b il protocollo 4 coi
 * file e le chat di Archive; dal 4c il protocollo 5 con la tastiera: chat di testo, scrittura e dettatura,
 * `ASSIST_HOST = 5`): le altre app Pampa chiedono
 * ad Aria da qui. Sta **nel processo principale** (niente `android:process`: Room e DataStore di PampAI non reggono due
 * processi) ed e' esportato **senza permesso**: il cancello (la firma, il pacchetto dal sistema, la tabella delle app)
 * lo fa `AiAssistHostProvider.trustedCaller` prima di ogni metodo.
 *
 * Non tiene niente: l'ospite e' uno per processo e sta nell'applicazione ([AssistHostSource]); la memoria dalle altre
 * app (`AiMemoryProtocol`) va alla cassetta dei ricordi di F12.pampai.3. F12.pampai.19: le conversazioni importate
 * (`assist_import`, P-04) vanno all'archivio dell'applicazione ([AssistHostSource.assistChatImporter]); `ASSIST_HOST`
 * resta `5`, l'import e' una capacita' negoziata.
 */
open class PampaiAssistHost : AiAssistHostProvider() {

  private val source: AssistHostSource
    get() = context!!.applicationContext as AssistHostSource

  override fun host(): AiAssistHost {
    source.clearAssistThreadAdmission()
    return source.assistHost()
  }

  override suspend fun memory(method: String, json: String, caller: AiAssistCaller): String? =
    source.assistMemory(method, json, AiMemoryCaller(caller.packageName, caller.label))

  /** F12.pampai.19: l'archivio delle conversazioni importate, lo stesso per tutte le chiamate (dall'applicazione). */
  override fun chatImporter(): AiAssistChatImporter? = source.assistChatImporter()
}
