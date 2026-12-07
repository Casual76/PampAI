package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileChecks
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import dev.pampa.pampai.core.assistant.assist.AssistExecutor
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * F12.pampai.4b · «Continua in PampAI»: le domande che la persona scrive in PampAI in una chat dei file di un'altra app
 * (`AiAssistChatTurn.OriginPampai`).
 *
 * - **Una alla volta con quelle dell'app**: ogni domanda passa dalla fila della chat dell'ospite (`host.chatQueue`);
 *   `onQueued` dice alla pagina «In coda…» quando davanti c'e' un'altra domanda.
 * - **Prima del modello**, la forma della chat contro il modello di adesso (`AiAssistFileChecks.formFor`): se il modello
 *   non legge la chat cosi' com'e' la domanda non parte ([Outcome.Blocked], per `FluidAssistFileModelSwitch`).
 * - **Il file torna a ogni domanda** finche' la copia c'e', e il termine si rinnova (adesso + i giorni dell'ospite); a
 *   copia scaduta la chat continua come testo, senza allegato.
 * - **Strumenti spenti di serie** (`AiAssistRequest.ToolsNone`); accesi solo in una chat fidata (`toolsEnabled`), e
 *   comunque solo letture (l'esecutore non fa azioni). In una chat **non fidata** restano spenti e la domanda gira col
 *   segno `FluidUntrusted` e il turno dell'engine per i dati esterni (`AiAssistWriting.promptFile`): niente azioni, rete,
 *   memoria o strumenti, il file solo nel suo blocco.
 * - **Niente ricordi**: l'esecutore delle chat dei file non chiama mai il dopo-turno. Il turno e il contatore della chat
 *   li salva l'esecutore.
 */
@Singleton
class AssistFileChatService internal constructor(
  private val host: () -> AiAssistHost,
  private val store: AssistChatStore,
  private val executor: () -> AiAssistExecutor,
  private val choose: suspend (chatId: String) -> PampaiAssistFileModels.Choice?,
  private val callerOf: (String) -> AiAssistCaller,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    store: AssistChatStore,
    executor: dagger.Lazy<AssistExecutor>,
    models: PampaiAssistFileModels,
    registry: RegistryHolder,
  ) : this(
    host = { hosting.host },
    store = store,
    executor = { executor.get() },
    choose = { chatId -> models.choose(chatId) },
    callerOf = { pkg ->
      // Gli strumenti dell'app (solo letture, solo se accesi in una chat fidata): l'autorita' dal catalogo montato.
      val authority = kotlin.runCatching { registry.catalog.value.assistSets.firstOrNull { it.catalog.packageName == pkg }?.catalog?.authority }.getOrNull()
      AiAssistCaller(pkg, hosting.host.policy.entryFor(pkg)?.name ?: pkg, authority)
    },
  )

  /** Com'e' andata una domanda scritta in PampAI. */
  sealed interface Outcome {
    data class Done(val answer: String) : Outcome

    /** Il modello di adesso non legge la chat cosi' com'e' (`file_needs_text`, `file_no_reader`, `file_pages`). */
    data class Blocked(val error: AiAssistError) : Outcome

    /** Il codice dell'errore (`limit_reached`, `not_ready`, `failed`…), mai un messaggio. */
    data class Failed(val code: String) : Outcome

    data object NotFound : Outcome

    /** L6: la risposta e' arrivata ma il turno non si e' salvato (scheletro). */
    data class PersistenceFailed(val answer: String) : Outcome
  }

  private suspend fun capabilities(@Suppress("UNUSED_PARAMETER") owner: String, chatId: String): AiAssistFileCapabilities? =
    choose(chatId)?.capabilities

  /** Il modello di adesso legge la chat? Null se si'; l'errore di `formFor` se no. A copia scaduta, sempre (testo). */
  suspend fun check(chatId: String): AiAssistError? {
    val chat = store.chat(chatId) ?: return AiAssistError(AiAssistError.ChatNotFound)
    val file = chat.toRecord().file?.takeUnless { it.untilMillis <= clock() } ?: return null
    return AiAssistFileChecks.formFor(file, capabilities(chat.owner, chatId))
  }

  /** C'e' una domanda in corso nella chat (dall'app o da PampAI)? */
  fun busy(chatId: String): Boolean = host().chatQueue.busy(chatId)

  /**
   * La domanda [question] scritta in PampAI nella chat [chatId]: aspetta il suo turno nella fila, controlla il modello,
   * rinnova il termine della copia e chiama l'esecutore. [onText] riceve la risposta man mano (intera, non i pezzi).
   */
  suspend fun ask(chatId: String, question: String, onQueued: () -> Unit = {}, onText: (String) -> Unit = {}): Outcome {
    val text = question.trim()
    if (text.isEmpty()) return Outcome.Failed(AiAssistError.Failed)
    return host().chatQueue.withChat(chatId, onQueued = onQueued) {
      val chat = store.chat(chatId)?.takeIf { it.ready && !it.text } ?: return@withChat Outcome.NotFound
      val now = clock()
      val current = chat.toRecord().file?.takeUnless { it.untilMillis <= now }
      val caps = capabilities(chat.owner, chatId)
      if (current != null) AiAssistFileChecks.formFor(current, caps)?.let { return@withChat Outcome.Blocked(it) }
      // Ogni domanda che da' il file al modello rinnova il termine della copia (anche da PampAI).
      val file = current?.copy(untilMillis = now + host().fileKeepDays * DAY_MILLIS)
      if (file != null) store.renewFileExpiry(chatId, file.untilMillis)
      val caller = callerOf(chat.owner)
      val task = AiAssistTask.answer(text)
      val untrusted = chat.untrusted
      val prompt = if (untrusted) AiAssistWriting.promptFile(task, file?.name ?: chat.fileName) else null
      val tools = if (chat.toolsEnabled && !untrusted) AiAssistRequest.ToolsCaller else AiAssistRequest.ToolsNone
      val call = AiAssistCall(
        requestId = UUID.randomUUID().toString(),
        caller = caller,
        task = task,
        page = null,
        tools = tools,
        language = LANGUAGE,
        timeoutMillis = TIMEOUT_MILLIS,
        chat = AiAssistChatTurn(
          chatId = chatId,
          newChat = false,
          file = file,
          textChars = if (file?.form == AiAssistFileForm.Text) caps?.text?.chars else null,
          intro = file?.let { AiAssistTexts.fileIntro(it.name, it.pages, LANGUAGE) },
          origin = AiAssistChatTurn.OriginPampai,
        ),
        prompt = prompt,
        untrusted = untrusted,
      )
      val sink = CollectingSink(onText)
      try {
        withTimeout(TIMEOUT_MILLIS) {
          if (untrusted) {
            // Il segno della domanda non fidata, come lo mette l'ospite per le domande dell'app (promessa 3).
            val mark = FluidUntrusted(caller.packageName, caller.toolsAuthority, prompt?.fence ?: AiAssistWriting.newFence(), tools = false)
            withContext(mark) { executor().execute(call, sink) }
          } else {
            executor().execute(call, sink)
          }
        }
        Outcome.Done(sink.text)
      } catch (e: TimeoutCancellationException) {
        Outcome.Failed(AiAssistError.Timeout)
      } catch (e: CancellationException) {
        throw e
      } catch (e: AiAssistException) {
        Outcome.Failed(e.error.code)
      } catch (e: Throwable) {
        Outcome.Failed(AiAssistError.Failed)
      }
    }
  }

  /** La risposta che arriva, tutta insieme per la pagina; gli stati e le ricevute non servono qui. */
  private class CollectingSink(private val onText: (String) -> Unit) : AiAssistSink {
    private val buffer = StringBuilder()
    val text: String get() = synchronized(buffer) { buffer.toString() }

    @Deprecated("le righe di stato sono fisse: thinking e tool")
    override fun status(line: String, app: String?) = Unit

    override fun text(delta: String) {
      val now = synchronized(buffer) { buffer.append(delta).toString() }
      runCatching { onText(now) }
    }

    override fun receipt(receipt: AiAssistReceipt) = Unit
  }

  private companion object {
    const val LANGUAGE = "it"
    const val TIMEOUT_MILLIS = 120_000L
    const val DAY_MILLIS = 86_400_000L
  }
}
