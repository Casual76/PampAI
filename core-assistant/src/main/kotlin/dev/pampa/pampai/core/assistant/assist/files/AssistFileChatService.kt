package dev.pampa.pampai.core.assistant.assist.files

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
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
 * - **Una sola decisione del modello per domanda** (L5): la forma della chat contro **quel** modello
 *   (`AiAssistFileChecks.formFor`), prima del modello; se non legge la chat cosi' com'e' la domanda non parte
 *   ([Outcome.Blocked], per `FluidAssistFileModelSwitch`). La stessa decisione va all'esecutore ([AssistFileChoice]):
 *   il tetto del testo e il servizio sono i suoi.
 * - **Il file torna a ogni domanda** finche' la copia c'e'; il termine (adesso + i giorni dell'ospite) si rinnova solo
 *   quando il file arriva davvero al modello (L8, lo fa l'esecutore), mai per un tentativo fermato dal tetto, da «Solo
 *   modelli gratuiti» o senza servizi. A copia scaduta, o sparita dal disco, la riga lo dice subito (L9) e la chat
 *   continua come testo, senza allegato.
 * - **Strumenti spenti di serie** (`AiAssistRequest.ToolsNone`); accesi solo in una chat fidata (`toolsEnabled`), e
 *   comunque solo le letture dell'app (`ToolsCallerOnly`, L10): niente web (`cerca_web`, `leggi_pagina`) finche' non
 *   c'e' la conferma per i dati che escono (.4d), come promette `FluidAssistToolsNotice`. In una chat **non fidata**
 *   restano spenti e la domanda gira col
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

    /**
     * L6: la risposta e' arrivata (la spesa c'e' stata) ma il turno non si e' salvato: non e' un successo, e la domanda
     * non riparte da sola. [answer] e' quello che e' arrivato.
     */
    data class PersistenceFailed(val answer: String) : Outcome
  }

  /** Il modello di adesso legge la chat? Null se si' (o per chat di testo, o se nessun servizio e' verificato). */
  suspend fun check(chatId: String): AiAssistError? {
    val chat = store.chat(chatId) ?: return AiAssistError(AiAssistError.ChatNotFound)
    if (chat.text) return null
    val file = chat.toRecord().file?.takeUnless { gone(it, clock()) } ?: return null
    val caps = choose(chatId)?.capabilities ?: return null
    return AiAssistFileChecks.formFor(file, caps)
  }

  /** Variante con decisione [choice] gia' presa (evita scelte ripetute in `refresh`). */
  suspend fun check(chatId: String, choice: PampaiAssistFileModels.Choice?): AiAssistError? {
    val chat = store.chat(chatId) ?: return AiAssistError(AiAssistError.ChatNotFound)
    if (chat.text) return null
    val file = chat.toRecord().file?.takeUnless { gone(it, clock()) } ?: return null
    val caps = choice?.capabilities ?: return null
    return AiAssistFileChecks.formFor(file, caps)
  }

  /** L9: la copia e' scaduta, o non c'e' piu' sul disco. */
  private fun gone(file: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatFile, now: Long): Boolean =
    file.untilMillis <= now || !java.io.File(file.path).isFile

  /** C'e' una domanda in corso nella chat (dall'app o da PampAI)? */
  fun busy(chatId: String): Boolean = host().chatQueue.busy(chatId)

  /**
   * La domanda [question] scritta in PampAI nella chat [chatId]: aspetta il suo turno nella fila, decide una volta il
   * modello e lo controlla, chiama l'esecutore con quella decisione (che rinnova il termine della copia se il file arriva
   * al modello). [onText] riceve la risposta man mano (intera, non i pezzi).
   */
  suspend fun ask(chatId: String, question: String, onQueued: () -> Unit = {}, onText: (String) -> Unit = {}): Outcome {
    val text = question.trim()
    if (text.isEmpty()) return Outcome.Failed(AiAssistError.Failed)
    return host().chatQueue.withChat(chatId, onQueued = onQueued) {
      // F12.pampai.19: finche' PampAI legge la storia, chiama il modello e salva il turno locale, un reimport sostitutivo
      // sullo stesso filo non puo' rimpiazzare la storia sotto i piedi di Aria (i retry gia' coperti restano `AlreadyImported`).
      store.beginLocalAsk(chatId)
      try {
        val chat = store.chat(chatId)?.takeIf { it.ready } ?: return@withChat Outcome.NotFound
        if (chat.text) {
          return@withChat askTextChat(chat, text, onText)
        }
        val now = clock()
        var current = chat.toRecord().file
        if (current != null && gone(current, now)) {
          // L9: la riga lo dice subito (la copia, se c'e' ancora, va via): la chat continua come testo.
          runCatching { store.markFileExpired(chatId, now) }
          current = null
        }
        // L5: una sola decisione per la domanda.
        val choice = try {
          choose(chatId)
        } catch (e: CancellationException) {
          throw e
        } catch (ignored: Throwable) {
          null
        }
        choice ?: return@withChat Outcome.Failed(AiAssistError.NotReady)
        if (current != null) AiAssistFileChecks.formFor(current, choice.capabilities)?.let { return@withChat Outcome.Blocked(it) }
        // Il termine nuovo della copia va con la domanda; si scrive solo se il file arriva al modello (L8).
        val file = current?.copy(untilMillis = now + host().fileKeepDays * DAY_MILLIS)
        val caller = callerOf(chat.owner)
        val task = AiAssistTask.answer(text)
        val untrusted = chat.untrusted
        val prompt = if (untrusted) AiAssistWriting.promptFile(task, file?.name ?: chat.fileName) else null
        // L10: accesi in una chat fidata, solo le letture dell'app; il web aspetta la conferma per i dati che escono.
        val tools = if (chat.toolsEnabled && !untrusted) AiAssistRequest.ToolsCallerOnly else AiAssistRequest.ToolsNone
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
            textChars = if (file?.form == AiAssistFileForm.Text) choice.capabilities.text.chars else null,
            intro = file?.let { AiAssistTexts.fileIntro(it.name, it.pages, LANGUAGE) },
            origin = AiAssistChatTurn.OriginPampai,
          ),
          prompt = prompt,
          untrusted = untrusted,
        )
        val sink = CollectingSink(onText)
        try {
          withTimeout(TIMEOUT_MILLIS) {
            // L5: l'esecutore usa questa decisione, non ne prende un'altra.
            val decided = AssistFileChoice(choice)
            if (untrusted) {
              // Il segno della domanda non fidata, come lo mette l'ospite per le domande dell'app (promessa 3).
              val mark = FluidUntrusted(caller.packageName, caller.toolsAuthority, prompt?.fence ?: AiAssistWriting.newFence(), tools = false)
              withContext(decided + mark) { executor().execute(call, sink) }
            } else {
              withContext(decided) { executor().execute(call, sink) }
            }
          }
          Outcome.Done(sink.text)
        } catch (e: TimeoutCancellationException) {
          Outcome.Failed(AiAssistError.Timeout)
        } catch (e: CancellationException) {
          throw e
        } catch (e: AssistFilePersistenceException) {
          Outcome.PersistenceFailed(sink.text)
        } catch (e: AiAssistException) {
          Outcome.Failed(e.error.code)
        } catch (e: Throwable) {
          Outcome.Failed(AiAssistError.Failed)
        }
      } finally {
        store.endLocalAsk(chatId)
      }
    }
  }

  /**
   * F12.pampai.4c · «Continua in PampAI» per una **chat di testo** (`chat.text == true`, protocollo 5): nessuna chiamata
   * a `PampaiAssistFileModels`, `formFor`, `fileKeepDays` o `AssistFileChoice`. Strumenti spenti di serie; solo se fidata
   * e accesi `ToolsCallerOnly`. In una chat non fidata usa `AiAssistWriting.promptV3` + `FluidUntrusted(..., tools = false)`.
   */
  private suspend fun askTextChat(
    chat: dev.pampa.pampai.core.assistant.db.AssistChatEntity,
    text: String,
    onText: (String) -> Unit,
  ): Outcome {
    val caller = callerOf(chat.owner)
    val task = AiAssistTask.answer(text)
    val untrusted = chat.untrusted
    val prompt = if (untrusted) AiAssistWriting.promptV3(task, page = null, untrusted = true) else null
    val tools = if (chat.toolsEnabled && !untrusted) AiAssistRequest.ToolsCallerOnly else AiAssistRequest.ToolsNone
    val call = AiAssistCall(
      requestId = UUID.randomUUID().toString(),
      caller = caller,
      task = task,
      page = null,
      tools = tools,
      language = LANGUAGE,
      timeoutMillis = TIMEOUT_MILLIS,
      chat = AiAssistChatTurn(
        chatId = chat.chatId,
        newChat = false,
        file = null,
        textChars = null,
        intro = null,
        origin = AiAssistChatTurn.OriginPampai,
      ),
      history = AiAssistRequest.HistoryFull,
      prompt = prompt,
      untrusted = untrusted,
    )
    val sink = CollectingSink(onText)
    return try {
      withTimeout(TIMEOUT_MILLIS) {
        if (untrusted) {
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
    } catch (e: AssistFilePersistenceException) {
      Outcome.PersistenceFailed(sink.text)
    } catch (e: AiAssistException) {
      Outcome.Failed(e.error.code)
    } catch (e: Throwable) {
      Outcome.Failed(AiAssistError.Failed)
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
