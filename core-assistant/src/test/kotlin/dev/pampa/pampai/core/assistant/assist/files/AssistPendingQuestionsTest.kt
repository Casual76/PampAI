package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Le domande in sospeso delle chat «Dalle app»: restano se l'app si chiude, se ne vanno con la chat, si riprendono una volta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistPendingQuestionsTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()

  @After fun close() = db.close()

  @Test
  fun questionsSurviveTheProcessAndLeaveWithTheChat() = runBlocking {
    val questions = AssistPendingQuestions(context)
    val mine = questions.add("chatA", "Domanda «di prova»\nsu due righe")
    questions.started("chatA", mine.id, after = 4)
    questions.add("chatB", "Un'altra")
    val reborn = AssistPendingQuestions(context)
    val back = reborn.of("chatA").single()
    assertEquals("Domanda «di prova»\nsu due righe" to 4, back.text to back.after)
    assertFalse("mai il testo nei registri", "prova" in back.toString())

    AssistChatStore({ db }, questions = reborn).deleteChatRow("chatA")
    assertTrue(AssistPendingQuestions(context).of("chatA").isEmpty())
    assertEquals("Un'altra", AssistPendingQuestions(context).of("chatB").single().text)
  }

  /** «Svuota tutto»: se ne va anche il testo di chat che non ci sono piu', dalla memoria e dal disco. */
  @Test
  fun emptyingEverythingLeavesNoText() = runBlocking {
    val questions = AssistPendingQuestions(context)
    questions.add("chat-che-non-c-e-piu", "Testo scritto dalla persona")
    val store = AssistChatStore({ db }, questions = questions)
    AssistChatRepository(store, io.mockk.mockk(relaxed = true), { error("nessuna chat da togliere") }).deleteAllChats()
    assertTrue(questions.of("chat-che-non-c-e-piu").isEmpty())
    assertTrue(context.getSharedPreferences("domande-dalle-app", Context.MODE_PRIVATE).all.isEmpty())
  }

  @Test
  fun aQuestionIsTakenOnce() {
    val questions = AssistPendingQuestions(null)
    val mine = questions.add("chatA", "Prova")
    assertTrue(questions.remove("chatA", mine.id))
    assertFalse(questions.remove("chatA", mine.id))
  }
}
