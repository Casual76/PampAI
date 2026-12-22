package dev.pampa.pampai.feature.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.aiui.chat.FluidAssistSwitchReason
import dev.pampa.pampai.core.assistant.assist.texts.AssistChatTitle
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity

/** F12.pampai.4b · Una chat dei file in «Dalle app»: il nome del file, le domande, la copia, il segno non fidato. */
data class FromAppsFileChat(
  val chatId: String,
  val app: String,
  val fileName: String,
  val questions: Int,
  val lastAtMillis: Long?,
  val fileActive: Boolean,
  val fileExpired: Boolean,
  val untrusted: Boolean,
  val isText: Boolean = false,
  /** F12.pampai.19: una conversazione importata da un'altra app (`assist_import`): e' anche una chat di testo. */
  val isImported: Boolean = false,
) {
  /** SEC-35: mai `chatId`, nome file o titolo nei log. */
  override fun toString(): String =
    "FromAppsFileChat(questions=$questions, fileActive=$fileActive, fileExpired=$fileExpired, isText=$isText, isImported=$isImported, untrusted=$untrusted)"
}

/** F12.pampai.4b · Un turno della chat dei file, come lo mostra PampAI: dall'app («Da <app>») o scritto in PampAI. */
data class AssistFileChatTurnUi(
  val seq: Int,
  val fromApp: Boolean,
  val question: String,
  val answer: String,
  val outcome: String,
  val atMillis: Long,
) {
  /** SEC-35: mai domanda, risposta o esito grezzo nei log. */
  override fun toString(): String = "AssistFileChatTurnUi(seq=$seq, fromApp=$fromApp, done=${outcome == "done"})"
}

/** F12.pampai.4b · Lo stato della pagina della chat dei file. */
data class AssistFileChatUi(
  val chatId: String,
  val app: String,
  val appLabel: String,
  val fileName: String,
  val facts: FluidAssistFileFacts? = null,
  val pages: IntRange? = null,
  val pageCount: Int? = null,
  val fileExpired: Boolean = false,
  val untrusted: Boolean = false,
  val toolsOn: Boolean = false,
  val turns: List<AssistFileChatTurnUi> = emptyList(),
  val switchReason: FluidAssistSwitchReason? = null,
  val pageLimit: Int? = null,
  val busy: Boolean = false,
  val queued: Boolean = false,
  val streaming: String? = null,
  val error: String? = null,
  val missing: Boolean = false,
  /** L11: un avviso che non e' un errore (le pagine scelte dall'app): `FluidTone.Info`, mai «Domanda non riuscita». */
  val notice: String? = null,
  /** L11: il nome del modello di adesso, per «chiedi da <app>» in `FluidAssistFileModelSwitch`. */
  val modelName: String? = null,
  /** L11: i giorni della copia dell'ospite. */
  val keepDays: Int = 30,
  /** La domanda scritta qui a cui Aria sta rispondendo: si vede subito, sopra la risposta che arriva. */
  val asking: String? = null,
  /** L11: una domanda che non e' partita, o fermata prima di partire: torna nel campo, senza cancellare quello che c'e'. */
  val returned: String? = null,
  /** Cresce a ogni ritorno: due volte la stessa domanda sono due ritorni. */
  val returnedCount: Int = 0,
  /** La risposta e' gia' nella chat e la richiesta si sta chiudendo: il tasto e' ancora «Ferma», ma non c'e' un turno in corso. */
  val closing: Boolean = false,
  /** Falso finche' la chat non e' stata letta: la pagina si apre in fondo solo quando sa dov'e' il fondo. */
  val loaded: Boolean = true,
  val isText: Boolean = false,
  /** F12.pampai.19: una conversazione importata da un'altra app (`assist_import`): e' anche una chat di testo. */
  val isImported: Boolean = false,
) {
  /** SEC-35: mai `chatId`, titolo, turni, streaming o testo utente nei log. */
  override fun toString(): String =
    "AssistFileChatUi(turns=${turns.size}, isText=$isText, isImported=$isImported, untrusted=$untrusted, toolsOn=$toolsOn, busy=$busy, missing=$missing)"
}

/**
 * L11: la copia c'e' ancora: c'e' il percorso e (con l'ora, [now]) il termine non e' passato. Scaduti i giorni la UI lo
 * dice subito, anche prima che la pulizia giri (il servizio non manda piu' il file).
 */
private fun AssistChatEntity.copyActive(now: Long?): Boolean {
  val until = fileUntilMillis
  return filePath != null && (now == null || until == null || now < until)
}

/** L11: la copia c'era ed e' andata via (tolta, o scaduta per l'ora [now]). */
private fun AssistChatEntity.copyExpired(now: Long?): Boolean =
  !copyActive(now) && (fileRemovedAtMillis != null || filePath != null)

/**
 * Le chat pronte di «Dalle app» (sia chat dei file del protocollo 4 sia chat di testo del protocollo 5; le chat in
 * attesa no), le piu' recenti prima. Con [now] la copia scaduta per l'ora e' gia' scaduta.
 */
internal fun fileChatSummaries(chats: List<AssistChatEntity>, now: Long? = null): List<FromAppsFileChat> =
  chats.filter { it.ready }
    .sortedWith(compareByDescending<AssistChatEntity> { it.lastAtMillis ?: it.createdAtMillis }.thenByDescending { it.chatId })
    .map { chat ->
      if (chat.text) {
        FromAppsFileChat(
          chatId = chat.chatId,
          app = chat.owner,
          fileName = chat.textTitle(),
          questions = chat.questions,
          lastAtMillis = chat.lastAtMillis ?: chat.createdAtMillis,
          fileActive = false,
          fileExpired = false,
          untrusted = chat.untrusted,
          isText = true,
          isImported = chat.isImported(),
        )
      } else {
        FromAppsFileChat(
          chatId = chat.chatId,
          app = chat.owner,
          fileName = chat.fileName?.takeIf { it.isNotBlank() } ?: DEFAULT_FILE_NAME,
          questions = chat.questions,
          lastAtMillis = chat.lastAtMillis ?: chat.createdAtMillis,
          fileActive = chat.copyActive(now),
          fileExpired = chat.copyExpired(now),
          untrusted = chat.untrusted,
          isText = false,
        )
      }
    }

/**
 * Lo stato della pagina dalla riga di `assist_chats` e dai suoi turni: per una chat dei file «Cosa vede Aria»
 * ([FluidAssistFileFacts]) solo finche' la copia c'e'; per una chat di testo (`text == true`) nessun dato di file e il
 * titolo derivato dalla prima domanda. Gli strumenti si vedono accesi solo in una chat fidata.
 */
internal fun assistFileChatUi(
  chat: AssistChatEntity,
  turns: List<AssistChatTurnEntity>,
  appLabel: String,
  keepDays: Int = 30,
  cost: String? = null,
  now: Long? = null,
): AssistFileChatUi {
  val mappedTurns = turns.sortedBy { it.seq }.map { t ->
    AssistFileChatTurnUi(
      seq = t.seq,
      fromApp = t.origin != AiAssistChatTurn.OriginPampai,
      question = t.question,
      answer = t.answer,
      outcome = t.outcome,
      atMillis = t.createdAtMillis,
    )
  }
  if (chat.text) {
    return AssistFileChatUi(
      chatId = chat.chatId,
      app = chat.owner,
      appLabel = appLabel,
      fileName = chat.textTitle(),
      facts = null,
      pages = null,
      pageCount = null,
      fileExpired = false,
      untrusted = chat.untrusted,
      toolsOn = chat.toolsEnabled && !chat.untrusted,
      keepDays = keepDays,
      turns = mappedTurns,
      isText = true,
      isImported = chat.isImported(),
    )
  }
  val active = chat.copyActive(now)
  val type = chat.fileType ?: chat.fileMime.orEmpty()
  val original = chat.fileForm == AiAssistFileForm.Original
  val from = chat.filePageFrom
  val to = chat.filePageTo
  val pages = if (from != null && to != null) from..to else null
  val name = chat.fileName?.takeIf { it.isNotBlank() } ?: DEFAULT_FILE_NAME
  val facts = if (!active) null else FluidAssistFileFacts(
    name = name,
    sizeBytes = chat.fileBytes,
    original = original,
    photo = original && AiAssistFileTypes.isPhoto(type),
    pdf = AiAssistFileTypes.isPdf(type),
    pages = pages,
    pageCount = chat.filePageOf,
    textChars = chat.fileChars,
    cost = cost,
    keepDays = keepDays,
  )
  return AssistFileChatUi(
    chatId = chat.chatId,
    app = chat.owner,
    appLabel = appLabel,
    fileName = name,
    facts = facts,
    pages = if (active) pages else null,
    pageCount = chat.filePageOf,
    fileExpired = chat.copyExpired(now),
    untrusted = chat.untrusted,
    toolsOn = chat.toolsEnabled && !chat.untrusted,
    keepDays = keepDays,
    turns = mappedTurns,
    isText = false,
  )
}

/**
 * F12.pampai.4c: titolo visibile di una chat di testo (dal titolo salvato, dall'ultima domanda o ripiego fisso).
 * F12.pampai.19: il ripiego di una conversazione importata e' «Chat importata».
 */
private fun AssistChatEntity.textTitle(): String =
  title?.takeIf { it.isNotBlank() }
    ?: AssistChatTitle.derive(lastQuestion)
    ?: if (isImported()) DEFAULT_IMPORTED_TITLE else DEFAULT_TEXT_TITLE

/** F12.pampai.19: la chat viene da `assist_import` (una conversazione importata da un'altra app). */
private fun AssistChatEntity.isImported(): Boolean = sourceKind == ASSIST_SOURCE_IMPORT

/** L11: la pillola delle pagine solo per un PDF tagliato (non per tutte le pagine del file). */
internal fun AssistFileChatUi.partialPages(): Boolean {
  val p = pages ?: return false
  val of = pageCount ?: return false
  return facts?.pdf == true && !(p.first == 1 && p.last == of)
}

/** Il motivo di `FluidAssistFileModelSwitch` per un errore di `AiAssistFileChecks.formFor`, con le pagine. */
internal fun switchOf(error: AiAssistError?): Pair<FluidAssistSwitchReason, Int?>? = when (error?.code) {
  AiAssistError.FileNeedsText -> FluidAssistSwitchReason.NeedsText to null
  AiAssistError.FileNoReader -> FluidAssistSwitchReason.NoReader to null
  AiAssistError.FilePages -> FluidAssistSwitchReason.Pages to error?.pages
  else -> null
}

private const val DEFAULT_FILE_NAME = "File"
private const val DEFAULT_TEXT_TITLE = "Chat di testo"
private const val DEFAULT_IMPORTED_TITLE = "Chat importata"
