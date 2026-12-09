package dev.pampa.pampai.core.assistant.assist.imports

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportSave
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportTurn
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRedaction
import dev.pampa.pampai.core.assistant.assist.files.AssistChatStore
import dev.pampa.pampai.core.assistant.assist.texts.AssistChatTitle
import dev.pampa.pampai.core.assistant.db.ASSIST_SOURCE_IMPORT
import dev.pampa.pampai.core.assistant.db.AssistChatEntity
import dev.pampa.pampai.core.assistant.db.AssistChatTurnEntity
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadDao
import dev.pampa.pampai.core.assistant.db.AssistImportedThreadEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * F12.pampai.19 · L'archivio durevole delle conversazioni importate dalle altre app (`assist_import`, P-04): ClasseViva
 * Expressive (e ogni app con `AiAssistPolicy.ScopeImport`) migra qui i suoi fili, che compaiono in «Dalle app» come chat
 * di testo (`assist_chats` con `sourceKind = assist_import`, `text = true`, strumenti spenti) e si continuano con Aria.
 *
 * - **Chi** lo dice il sistema: [saveComplete] riceve il pacchetto verificato dall'engine (`Binder.getCallingUid()`, il
 *   cancello del provider, `ScopeImport`, non bloccata), mai un campo del JSON. La chiave e' `(callerPackage, externalId)`.
 * - **Tutto o niente**: confronto e scrittura di chat, turni e filo stanno in una transazione sotto il lucchetto delle
 *   scritture del registro ([AssistChatStore.runImportWrite]); due richieste in parallelo sullo stesso filo vanno una dopo
 *   l'altra. [AiAssistImportSave.Imported] solo dopo il commit; se la scrittura non riesce, se i dati non sono pronti
 *   (PA-22) o durante una revoca o una cancellazione delle chat dell'app, lancia: l'engine risponde `save_failed` e l'app
 *   tiene la sua copia.
 * - **Idempotenza e conflitti come l'archivio dell'engine** (`InMemoryAiAssistChatImporter`), sulla fotografia integrale
 *   del filo salvata in `assist_imported_threads.turnsJson`: una versione gia' contenuta e' [AiAssistImportSave.AlreadyImported],
 *   una piu' nuova compatibile sostituisce i turni (stesso `chatId`, stessi strumenti e modello), il resto e'
 *   [AiAssistImportSave.Conflict]. In piu' i turni scritti in PampAI (`OriginPampai`) non si perdono mai: una sostituzione
 *   che li toglierebbe e' un conflitto.
 * - **I turni** si accoppiano domanda+risposta in `assist_chat_turns` senza togliere doppioni ([pairImportTurns]); gli
 *   esiti «riusciti» dell'app diventano `done` ([normalizeImportOutcome]) e quelli grezzi restano in `turnsJson`.
 * - **PA-22**: il costruttore prende solo il registro, che apre il database solo dopo l'avvio dei dati.
 * - **SEC-35**: niente log; mai `externalId`, `chatId`, titoli o testi in un messaggio d'eccezione.
 */
@Singleton
class PampaiAssistChatImporter internal constructor(
  private val store: AssistChatStore,
  private val clock: () -> Long = System::currentTimeMillis,
) : AiAssistChatImporter {

  @Inject constructor(store: AssistChatStore) : this(store, System::currentTimeMillis)

  /**
   * Un filo intero e verificato dall'engine (SHA-256 su tutti i blocchi), di [callerPackage] verificato dal sistema.
   * Lancia se non si puo' salvare adesso: il filo resta senza conferma.
   */
  override fun saveComplete(callerPackage: String, thread: AiAssistImportThread): AiAssistImportSave {
    require(callerPackage.isNotBlank()) { "chiamante assente" }
    require(thread.externalId.isNotBlank()) { "filo senza id" }
    require(thread.turns.isNotEmpty()) { "filo senza turni" }
    val incomingJson = encodeTurns(thread.turns)
    val touched = java.util.concurrent.atomic.AtomicReference<String?>(null)
    val saved = store.runImportWrite(callerPackage) { db -> save(db, callerPackage, thread, incomingJson) { touched.set(it) } }
    // F12.pampai.6a: il filo confermato (dopo la transazione) entra nell'indice di ricerca di «Dalle app».
    touched.get()?.let(store::indexImported)
    return saved
  }

  private suspend fun save(
    db: PampaiDatabase,
    owner: String,
    thread: AiAssistImportThread,
    incomingJson: String,
    onWritten: (String) -> Unit,
  ): AiAssistImportSave {
    val chats = db.assistChats()
    val imported = db.assistImportedThreads()
    val existing = imported.getMeta(owner, thread.externalId)
    val existingChat = existing?.let { chats.get(it.chatId) }
    if (existing == null || existingChat == null) {
      // Un filo nuovo (o una riga rimasta senza la sua chat: si rifa' pulita).
      val chatId = UUID.randomUUID().toString()
      val paired = pairImportTurns(chatId, thread.turns)
      chats.upsert(newChat(chatId, owner, thread, paired))
      paired.forEach { chats.insertTurn(it) }
      imported.upsert(row(owner, chatId, thread, incomingJson))
      onWritten(chatId)
      return AiAssistImportSave.Imported
    }

    if (existing.createdAtMillis < 0L || existing.updatedAtMillis < existing.createdAtMillis || existing.hasNul || existing.turnsBytes <= 0) {
      throw IllegalStateException("fotografia del filo illeggibile")
    }
    val turnsJson = readTurnsJson(imported, owner, thread.externalId, existing.turnsChars, existing.turnsBytes)
    val existingTurns = decodeTurns(turnsJson)
    val stored = AiAssistImportThread(existing.externalId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, existingTurns)
    val hasLocalPampaiTurns = chats.hasTurnWithOrigin(existing.chatId, AiAssistChatTurn.OriginPampai)
    return when {
      canReplace(stored, thread) && !hasLocalPampaiTurns -> {
        // Sol #4: mentre PampAI sta rispondendo sulla storia attuale, lascia la sostituzione senza conferma.
        check(!store.hasActiveLocalAsk(existing.chatId)) { "domanda locale in corso" }
        val paired = pairImportTurns(existing.chatId, thread.turns)
        chats.deleteTurns(existing.chatId)
        paired.forEach { chats.insertTurn(it) }
        // Stessa chat: `chatId`, strumenti, modello scelto, segno non fidato e origine restano.
        chats.upsert(existingChat.updatedFrom(thread, paired))
        imported.upsert(row(owner, existing.chatId, thread, incomingJson))
        onWritten(existing.chatId)
        AiAssistImportSave.Imported
      }
      alreadyCovered(stored, thread) -> AiAssistImportSave.AlreadyImported
      else -> AiAssistImportSave.Conflict
    }
  }

  private fun newChat(chatId: String, owner: String, thread: AiAssistImportThread, paired: List<AssistChatTurnEntity>): AssistChatEntity {
    val last = paired.last()
    return AssistChatEntity(
      chatId = chatId,
      owner = owner,
      ready = true,
      createdAtMillis = thread.createdAtMillis,
      text = true,
      untrusted = false,
      sourceKind = ASSIST_SOURCE_IMPORT,
      title = chatTitle(thread),
      // Strumenti spenti di serie, come in tutte le chat arrivate dalle altre app.
      toolsEnabled = false,
      // N4: conta solo i turni che contengono una domanda dell'utente (non le risposte orfane).
      questions = paired.count { it.question.isNotBlank() },
      // N5: limita un orologio futuro dell'app sorgente (la fotografia in `assist_imported_threads` resta verbatim).
      lastAtMillis = minOf(thread.updatedAtMillis, clock()),
      lastQuestion = AiAssistRedaction.scrub(last.question),
      lastAnswer = AiAssistRedaction.scrub(last.answer),
      lastOutcome = last.outcome,
      lastRequestId = last.requestId,
    )
  }

  private fun AssistChatEntity.updatedFrom(thread: AiAssistImportThread, paired: List<AssistChatTurnEntity>): AssistChatEntity {
    val last = paired.last()
    return copy(
      title = chatTitle(thread),
      questions = paired.count { it.question.isNotBlank() },
      lastAtMillis = minOf(thread.updatedAtMillis, clock()),
      lastQuestion = AiAssistRedaction.scrub(last.question),
      lastAnswer = AiAssistRedaction.scrub(last.answer),
      lastOutcome = last.outcome,
      lastRequestId = last.requestId,
    )
  }

  private fun row(owner: String, chatId: String, thread: AiAssistImportThread, turnsJson: String) = AssistImportedThreadEntity(
    owner = owner,
    externalId = thread.externalId,
    chatId = chatId,
    title = thread.title,
    createdAtMillis = thread.createdAtMillis,
    updatedAtMillis = thread.updatedAtMillis,
    turnsJson = turnsJson,
  )

  override fun toString(): String = "PampaiAssistChatImporter"

  internal companion object {
    private const val ROLE_USER = "user"
    private const val ROLE_ASSISTANT = "assistant"
    private val Done = setOf("done", "ok", "completed", "success")

    /**
     * F12.pampai.19 (B1 / Sol #2): 200.000 punti di codice per fetta `substr` (al piu' 800 KiB UTF-8 anche con soli
     * caratteri a 4 byte / emoji), ben sotto il tetto di 2 MiB della `CursorWindow` Android.
     */
    internal const val TURNS_SLICE_CODE_POINTS = 200_000
    private const val MAX_TURNS = 4096
    private const val MAX_TEXT_CHARS = 16 * 1024
    private const val MAX_ID_CHARS = 256
    private const val MAX_OUTCOME_CHARS = 64

    /**
     * Ricompone `turnsJson` a fette SQLite `substr` (indici 1-based in punti di codice Unicode) nella stessa transazione.
     * Verifica sia i punti di codice (`length(turnsJson)`) sia la lunghezza reale in byte UTF-8
     * (`length(CAST(turnsJson AS BLOB))`) e l'assenza di `U+0000` (G2-03).
     */
    internal suspend fun readTurnsJson(
      dao: AssistImportedThreadDao,
      owner: String,
      externalId: String,
      totalCodePoints: Int,
      expectedBytes: Int? = null,
      sliceCodePoints: Int = TURNS_SLICE_CODE_POINTS,
    ): String {
      if (totalCodePoints <= 0) throw IllegalStateException("fotografia del filo illeggibile")
      val sb = StringBuilder(totalCodePoints)
      var offset = 1
      while (offset <= totalCodePoints) {
        val part = dao.turnsSlice(owner, externalId, offset, sliceCodePoints)
          ?: throw IllegalStateException("fotografia del filo illeggibile")
        if (part.isEmpty()) break
        sb.append(part)
        val cp = part.codePointCount(0, part.length)
        if (cp <= 0) break
        offset += cp
      }
      val out = sb.toString()
      if (out.codePointCount(0, out.length) != totalCodePoints || '\u0000' in out) {
        throw IllegalStateException("fotografia del filo illeggibile")
      }
      if (expectedBytes != null && out.encodeToByteArray().size != expectedBytes) {
        throw IllegalStateException("fotografia del filo illeggibile")
      }
      return out
    }

    /**
     * Il titolo della chat in «Dalle app»: quello del filo, se c'e'; se no la prima domanda dell'utente (ripulita come le
     * altre chat di testo); se nessun turno dell'utente ha testo, null (la pagina mostra «Chat importata»). La riga di
     * `assist_imported_threads` tiene sempre il titolo del filo verbatim.
     */
    fun chatTitle(thread: AiAssistImportThread): String? =
      thread.title.takeIf { it.isNotBlank() }
        ?: thread.turns.firstOrNull { it.role == AiAssistImportRole.User && it.text.isNotBlank() }
          ?.let { AssistChatTitle.derive(AiAssistRedaction.scrub(it.text)) }

    /**
     * Gli esiti dell'app che vogliono dire «riuscito» (`null`, vuoto, `done`, `ok`, `completed`, `success`) diventano
     * `done` (quello che leggono la storia per il modello e la pagina della chat); gli altri restano, in minuscolo.
     */
    fun normalizeImportOutcome(raw: String?): String {
      val clean = raw?.trim().orEmpty()
      if (clean.isEmpty() || clean.lowercase(Locale.ROOT) in Done) return AiAssistHistoryEntry.OutcomeDone
      return clean.lowercase(Locale.ROOT)
    }

    /**
     * I turni del filo in `assist_chat_turns`, nell'ordine e **senza togliere doppioni**: un `User` seguito da un
     * `Assistant` fanno un turno; un `User` senza risposta (l'ultimo, o seguito da un altro `User`) un turno con la sola
     * domanda; un `Assistant` senza domanda (il primo, o dopo un altro `Assistant`) un turno con la sola risposta.
     */
    fun pairImportTurns(chatId: String, turns: List<AiAssistImportTurn>): List<AssistChatTurnEntity> {
      val out = ArrayList<AssistChatTurnEntity>(turns.size)
      var index = 0
      while (index < turns.size) {
        val turn = turns[index]
        val next = turns.getOrNull(index + 1)
        if (turn.role == AiAssistImportRole.User && next?.role == AiAssistImportRole.Assistant) {
          out += turnEntity(
            chatId, out.size + 1,
            question = turn.text,
            answer = next.text,
            atMillis = maxOf(turn.timestampMillis, next.timestampMillis),
            outcome = normalizeImportOutcome(next.outcome ?: turn.outcome),
            requestId = next.requestId ?: turn.requestId,
          )
          index += 2
        } else if (turn.role == AiAssistImportRole.User) {
          out += turnEntity(chatId, out.size + 1, turn.text, "", turn.timestampMillis, normalizeImportOutcome(turn.outcome), turn.requestId)
          index++
        } else {
          out += turnEntity(chatId, out.size + 1, "", turn.text, turn.timestampMillis, normalizeImportOutcome(turn.outcome), turn.requestId)
          index++
        }
      }
      return out
    }

    private fun turnEntity(
      chatId: String,
      seq: Int,
      question: String,
      answer: String,
      atMillis: Long,
      outcome: String,
      requestId: String?,
    ) = AssistChatTurnEntity(
      chatId = chatId,
      seq = seq,
      createdAtMillis = atMillis,
      origin = AiAssistChatTurn.OriginApp,
      question = question,
      answer = answer,
      outcome = outcome,
      untrusted = false,
      fence = null,
      requestId = requestId,
    )

    /** Come `InMemoryAiAssistChatImporter.canReplace`: una versione piu' nuova che non perde turni. */
    fun canReplace(existing: AiAssistImportThread, incoming: AiAssistImportThread): Boolean {
      if (incoming.createdAtMillis != existing.createdAtMillis || incoming.turns.size < existing.turns.size) return false
      return incoming.updatedAtMillis > existing.updatedAtMillis ||
        (incoming.updatedAtMillis == existing.updatedAtMillis && incoming.turns.size > existing.turns.size &&
          incoming.title == existing.title && incoming.turns.startsWith(existing.turns))
    }

    /** Come l'archivio dell'engine: tutto quello che arriva e' gia' conservato (anche una versione vecchia, prefisso). */
    fun alreadyCovered(existing: AiAssistImportThread, incoming: AiAssistImportThread): Boolean =
      existing.createdAtMillis == incoming.createdAtMillis && existing.title == incoming.title &&
        existing.updatedAtMillis >= incoming.updatedAtMillis && existing.turns.startsWith(incoming.turns)

    private fun List<AiAssistImportTurn>.startsWith(prefix: List<AiAssistImportTurn>): Boolean =
      size >= prefix.size && subList(0, prefix.size) == prefix

    /** La fotografia integrale dei turni: ruolo, testo, ora, `requestId` e `outcome` grezzi (assenti se null). */
    fun encodeTurns(turns: List<AiAssistImportTurn>): String = buildJsonArray {
      turns.forEach { turn ->
        add(
          buildJsonObject {
            put("role", if (turn.role == AiAssistImportRole.User) ROLE_USER else ROLE_ASSISTANT)
            put("text", turn.text)
            put("timestampMillis", turn.timestampMillis)
            turn.requestId?.let { put("requestId", it) }
            turn.outcome?.let { put("outcome", it) }
          },
        )
      }
    }.toString()

    /**
     * Il contrario di [encodeTurns]; un JSON illeggibile o fuori dal dominio P-04 (array vuoto, oltre 4096 turni,
     * timestamp negativo, testo vuoto/NUL/oltre 16K, etichette con caratteri di controllo) lancia (mai perdita silenziosa).
     */
    fun decodeTurns(json: String): List<AiAssistImportTurn> {
      val array = try {
        Json.parseToJsonElement(json) as? JsonArray
      } catch (e: Exception) {
        null
      } ?: throw IllegalStateException("fotografia del filo illeggibile")
      if (array.isEmpty() || array.size > MAX_TURNS) {
        throw IllegalStateException("fotografia del filo illeggibile")
      }
      return array.map { element ->
        val obj = element as? JsonObject ?: throw IllegalStateException("turno illeggibile")
        val role = when (obj.string("role")) {
          ROLE_USER -> AiAssistImportRole.User
          ROLE_ASSISTANT -> AiAssistImportRole.Assistant
          else -> throw IllegalStateException("ruolo illeggibile")
        }
        val text = obj.string("text") ?: throw IllegalStateException("testo illeggibile")
        val at = (obj["timestampMillis"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
          ?: throw IllegalStateException("ora illeggibile")
        val requestId = obj.string("requestId")
        val outcome = obj.string("outcome")
        if (!validStoredTurn(text, at, requestId, outcome)) {
          throw IllegalStateException("turno non valido")
        }
        AiAssistImportTurn(role, text, at, requestId, outcome)
      }
    }

    private fun validStoredTurn(text: String, timestampMillis: Long, requestId: String?, outcome: String?): Boolean =
      timestampMillis >= 0L &&
        text.length in 1..MAX_TEXT_CHARS &&
        text.isNotBlank() &&
        '\u0000' !in text &&
        text.validUnicode() &&
        (requestId == null || validLabel(requestId, MAX_ID_CHARS)) &&
        (outcome == null || validLabel(outcome, MAX_OUTCOME_CHARS))

    private fun validLabel(text: String, max: Int): Boolean =
      text.length in 1..max && text.isNotBlank() && text.none { it.isISOControl() } && text.validUnicode()

    private fun String.validUnicode(): Boolean =
      runCatching { encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess

    private fun JsonObject.string(key: String): String? {
      val value = this[key] ?: return null
      if (value is JsonNull) return null
      val primitive = value as? JsonPrimitive ?: throw IllegalStateException("campo illeggibile")
      if (!primitive.isString) throw IllegalStateException("campo illeggibile")
      return primitive.content
    }
  }
}
