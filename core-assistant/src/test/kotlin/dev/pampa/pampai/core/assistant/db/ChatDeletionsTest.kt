package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.pampa.pampai.core.assistant.runtime.closeCancelledTurn
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Nessuna riga scritta dalla persona se ne va da sola (quarta revisione del 22/12/2026). Qui c'e' l'elenco, col motivo, di tutto
 * cio' che toglie righe da `messages` e `conversations`: una cancellazione nuova fa cadere la prova finche' non e' in elenco.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatDeletionsTest {
  @Test fun review5InventedDeleteFailsTheRealInventory() {
    everyStatementIsInTheList()
    val file = File.createTempFile("extra-dao", ".kt", context.cacheDir)
    try {
      file.writeText("""interface ExtraDao {
        @Query("DELETE FROM messages WHERE id = :id")
        suspend fun removeInvented(id: Long)
      }""")
      (sources as MutableList<File>).add(file)
      val thrown = runCatching { everyStatementIsInTheList() }.exceptionOrNull()
      assertTrue("$thrown", thrown is AssertionError && "ExtraDao.removeInvented" in thrown.message.orEmpty())
    } finally { file.delete() }
  }
  private val context: Context = ApplicationProvider.getApplicationContext()

  private val sources: List<File> = listOf("core-assistant", "feature-assistant", "app")
    .flatMap { module -> File("../$module/src/main").walk().filter { it.extension == "kt" }.toList() }

  /** Le istruzioni SQL, per DAO e funzione. */
  private val statements = mapOf(
    "ConversationDao.delete" to "una chat, da chi e' qui sotto",
    "ConversationDao.deleteAll" to "«Elimina tutto»",
    "MessageDao.deleteByIds" to "risposte vuote, mai domande",
    "MessageDao.deleteByConversation" to "i messaggi della chat che si elimina",
    "MessageDao.deleteAll" to "«Elimina tutto»",
  )

  /** Chi le chiama, nel solo file che parla con quei DAO. */
  private val repositoryCallers = mapOf(
    "discardVersion → deleteByIds" to "la risposta vuota di «Rigenera» fermata prima della prima parola",
    "dropEmptyFailedSiblings → deleteByIds" to "i tentativi falliti e vuoti della stessa risposta, quando uno riesce",
    "delete → deleteByConversation" to "la chat che si elimina",
    "delete → delete" to "la chat che si elimina",
    "deleteAll → deleteAll" to "«Elimina tutto»",
  )

  /** Chi elimina chat intere: `file: funzione → funzione del repository`. */
  private val chatCallers = mapOf(
    "ConversationsRepository.kt: delete → delete" to "la stessa, senza controlli da fare",
    "ConversationsRepository.kt: deleteAll → delete" to "le chat presenti alla conferma di Aria",
    "ConversationsRepository.kt: failStale → delete" to "le bozze senza nessun messaggio, all'avvio",
    "ConversationsRepository.kt: copyBranch → delete" to "la copia non riuscita; l'originale resta",
    "ConversationsRepository.kt: deleteTemporary → delete" to "le chat temporanee, che la persona ha voluto cosi'",
    "AssistantRuntime.kt: <init> → failStale" to "all'avvio",
    "AssistantRuntime.kt: <init> → deleteTemporary" to "all'avvio",
    "AssistantEngine.kt: dropTemporary → deleteTemporary" to "uscendo da una chat temporanea",
    "AssistantEngine.kt: pruneFailedAttempts → dropEmptyFailedSiblings" to "«Rigenera» riuscita",
    "AssistantEngine.kt: deleteConversation → delete" to "chiesto ad Aria, con la conferma",
    "AssistantEngine.kt: deleteAll → deleteAll" to "chiesto ad Aria, con la conferma",
    "SettingChangeExecutor.kt: deleteConversation → delete" to "chiesto ad Aria, con la conferma",
    "SettingChangeExecutor.kt: deleteAll → deleteAll" to "chiesto ad Aria, con la conferma",
    "TurnCancellation.kt: closeCancelledTurn → discardVersion" to "un turno fermato",
    "HistoryViewModel.kt: delete → delete" to "«Elimina» nel cassetto, con la conferma",
    "HistoryViewModel.kt: deleteAll → deleteAll" to "«Elimina tutto» nel cassetto, con la conferma",
  )

  private val function = Regex("\\bfun\\s+(?:<[^>]*>\\s*)?(?:[\\w.<>]+\\.)?(\\w+)\\s*\\(")

  /** La funzione in cui sta [at]: sulla stessa riga, o la prima risalendo con meno rientro. */
  private fun enclosing(text: String, at: Int): String {
    val lines = text.substring(0, at).split('\n')
    function.find(lines.last())?.let { return it.groupValues[1] }
    val own = lines.last().takeWhile { it == ' ' }.length
    return lines.dropLast(1).asReversed().filter { line -> line.isNotBlank() && line.takeWhile { it == ' ' }.length < own }
      .firstNotNullOfOrNull { line -> function.find(line)?.groupValues?.get(1) ?: "<init>".takeIf { line.trim() == "init {" } } ?: "?"
  }

  private fun clean(file: File): String = file.readText().replace("\r\n", "\n")

  @Test fun everyStatementIsInTheList() {
    assertTrue("sorgenti: ${sources.size}", sources.size > 300)
    val statement = Regex("DELETE\\s+FROM\\s+[`\"]?(?:messages|conversations)\\b", RegexOption.IGNORE_CASE)
    val found = sources.flatMap { file ->
      val text = clean(file)
      statement.findAll(text).map { match ->
        val dao = Regex("interface (\\w+)").findAll(text.substring(0, match.range.first)).lastOrNull()?.groupValues?.get(1) ?: file.name
        "$dao.${function.find(text, match.range.last)?.groupValues?.get(1)}"
      }
    }
    assertEquals(statements.keys.sorted(), found.sorted())
    // Le altre strade per togliere righe: non ce ne sono.
    val others = Regex("@Delete\\b|clearAllTables\\(|REPLACE\\s+INTO\\s+[`\"]?(?:messages|conversations)\\b|DROP\\s+TABLE[^\"\\n]*\\b(?:messages|conversations)\\b", RegexOption.IGNORE_CASE)
    assertEquals(emptyList<String>(), sources.flatMap { file -> others.findAll(clean(file)).map { "${file.name}: ${it.value}" } })
    val daos = clean(sources.single { it.name == "PampaiDatabase.kt" })
    listOf("ConversationDao", "MessageDao").forEach { dao ->
      val body = daos.substringAfter("interface $dao {").substringBefore("\n}\n")
      assertTrue("$dao: una scrittura che sostituisce e' anche una cancellazione", "OnConflictStrategy.REPLACE" !in body && "@Upsert" !in body)
    }
  }

  @Test fun everyCallerIsInTheList() {
    val dao = Regex("\\b(?:messageDao|conversationDao|messages\\(\\)|conversations\\(\\))\\s*\\.(delete\\w*)\\(")
    val direct = sources.flatMap { file -> clean(file).let { text -> dao.findAll(text).map { "${file.name}: ${enclosing(text, it.range.first)} → ${it.groupValues[1]}" } } }
    assertEquals(repositoryCallers.keys.map { "ConversationsRepository.kt: $it" }.sorted(), direct.distinct().sorted())

    val outside = Regex("\\bconversations\\.(delete|deleteAll|deleteTemporary|failStale|discardVersion|dropEmptyFailedSiblings)\\(")
    val inside = Regex("(?<![\\w.])(?<!fun )(delete)\\(")
    val calls = sources.flatMap { file ->
      val text = clean(file)
      (if (file.name == "ConversationsRepository.kt") inside else outside).findAll(text).map { "${file.name}: ${enclosing(text, it.range.first)} → ${it.groupValues[1]}" }
    }
    assertEquals(chatCallers.keys.sorted(), calls.distinct().sorted())
  }

  /** Lo stesso sul database vero, con un guardiano: togliere una domanda fa fallire l'operazione. Nessuna strada automatica ci prova. */
  @Test fun noAutomaticPathRemovesAQuestion() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    try {
      val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      db.openHelper.writableDatabase.execSQL("CREATE TRIGGER guardiano BEFORE DELETE ON messages WHEN OLD.role = 'USER' BEGIN SELECT RAISE(ABORT, 'una domanda della persona'); END")
      var now = 1_000L
      suspend fun turn(chat: Long, question: String, anchor: Anchor = Anchor.Continue) = repo.startTurn(chat, anchor, question, AskMode.TEXT, emptyList(), ++now)
      suspend fun close(turn: Turn) = closeCancelledTurn(repo, turn, null, now, now, emptyList(), emptyList())
      val chat = repo.createConversation("prova", now)
      val first = turn(chat, "prima").also { repo.complete(it.assistantId, "Fatto", emptyList()) }
      // Fermate prima di una parola: una domanda nuova, una modificata due volte, una risposta rigenerata.
      assertTrue(close(turn(chat, "nuova")))
      val edited = turn(chat, "modificata", Anchor.Edit(first.questionId))
      assertTrue(close(edited))
      assertTrue(close(turn(chat, "modificata ancora", Anchor.Edit(edited.questionId))))
      val asked = turn(chat, "da rigenerare").also { repo.complete(it.assistantId, "Fatto", emptyList()) }
      assertTrue("solo la risposta vuota se ne va", !close(turn(chat, "", Anchor.Regenerate(asked.assistantId))))
      // Fallite, poi riuscite rigenerando.
      val failed = turn(chat, "fallita").also { repo.fail(it.assistantId, FailureKind.NETWORK, null) }
      val retried = turn(chat, "", Anchor.Regenerate(failed.assistantId)).also { repo.complete(it.assistantId, "Fatto", emptyList()) }
      assertEquals(listOf(failed.assistantId), repo.dropEmptyFailedSiblings(chat, retried.assistantId))
      // Interrotta dalla chiusura dell'app, poi l'avvio.
      turn(chat, "in corso")
      repo.failStale()
      repo.deleteTemporary()
      val questions = db.messages().listByConversation(chat).filter { it.role == MessageRole.USER.name }.map { it.text }
      assertEquals(listOf("prima", "nuova", "modificata", "modificata ancora", "da rigenerare", "fallita", "in corso"), questions)
      assertEquals(chat, repo.observeConversations().first().single().id)
    } finally { db.close() }
  }
}
