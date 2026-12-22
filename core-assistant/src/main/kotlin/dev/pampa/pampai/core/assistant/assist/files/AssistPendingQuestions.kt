package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Le domande tolte dal campo di una chat «Dalle app» e non ancora arrivate da nessuna parte: ne' nella chat, ne' di nuovo nel
 * campo. Stanno su disco finche' non si sa come sono finite, cosi' tornare indietro o la chiusura dell'app non le perde. Chi le
 * riprende le toglie con [remove], che risponde vero una volta sola: nessuna torna due volte.
 *
 * Testo della persona: mai nei log. Se ne va con la sua chat ([forget], da `AssistChatStore`).
 */
@Singleton
class AssistPendingQuestions(private val prefs: SharedPreferences?) {
  @Inject constructor(@ApplicationContext context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

  /** [after]: l'ultimo turno che c'era quando e' partita (il suo, salvato, viene dopo). Null: non e' ancora partita. */
  class Question(val id: String, val text: String, val after: Int? = null) {
    override fun toString(): String = "Question($id)"
  }

  private val memory = HashMap<String, List<Question>>()
  private val running = ConcurrentHashMap<String, Job>()

  @Synchronized fun of(chatId: String): List<Question> = memory.getOrPut(chatId) { read(chatId) }

  @Synchronized fun add(chatId: String, text: String): Question = Question(UUID.randomUUID().toString(), text).also { write(chatId, of(chatId) + it) }

  /** La domanda [id] sta partendo: quello che la chat ha dopo [after] e' suo. */
  @Synchronized fun started(chatId: String, id: String, after: Int) =
    write(chatId, of(chatId).map { if (it.id == id) Question(id, it.text, after) else it })

  /** Vero se [id] c'era ancora. */
  @Synchronized fun remove(chatId: String, id: String): Boolean {
    val before = of(chatId)
    val left = before.filterNot { it.id == id }
    if (left.size != before.size) write(chatId, left)
    return left.size != before.size
  }

  @Synchronized fun forget(chatId: String) = write(chatId, emptyList())

  /** Tutto, anche il testo di chat che non ci sono piu': la persona ha svuotato «Dalle app», o ricomincia da capo. */
  @Synchronized fun forgetAll() {
    memory.clear()
    prefs?.edit()?.clear()?.apply()
  }

  /** La richiesta in corso per [chatId]. Chi riapre la chat aspetta che si chiuda davvero prima di decidere ([answering]). */
  fun answering(chatId: String, job: Job) {
    running[chatId] = job
    job.invokeOnCompletion { running.remove(chatId, job) }
  }

  fun answering(chatId: String): Job? = running[chatId]

  private fun read(chatId: String): List<Question> = runCatching {
    Json.parseToJsonElement(prefs?.getString(chatId, null) ?: return emptyList()).jsonArray.map { it.jsonObject }.map { row ->
      Question(row.getValue("id").jsonPrimitive.content, row.getValue("text").jsonPrimitive.content, row["after"]?.jsonPrimitive?.int)
    }
  }.getOrDefault(emptyList())

  @Synchronized private fun write(chatId: String, questions: List<Question>) {
    memory[chatId] = questions
    val editor = prefs?.edit() ?: return
    if (questions.isEmpty()) editor.remove(chatId) else editor.putString(chatId, buildJsonArray {
      questions.forEach { q -> add(buildJsonObject { put("id", q.id); put("text", q.text); q.after?.let { put("after", it) } }) }
    }.toString())
    editor.apply()
  }

  private companion object {
    const val FILE = "domande-dalle-app"
  }
}
