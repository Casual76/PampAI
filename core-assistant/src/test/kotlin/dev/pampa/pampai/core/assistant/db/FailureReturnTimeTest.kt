package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.chat.AriaFailureCase
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Correzioni dopo il collaudo sul Tab S9 (riga 3) · L'istante in cui tornano le domande gratuite si salva col run, nel JSON
 * di `groupsJson` (nessun cambio dello schema di Room): la frase del limite del giorno dice lo stesso tempo da viva e
 * salvata. Una riga vecchia, senza il campo, si legge come prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FailureReturnTimeTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
  }

  @After
  fun tearDown() {
    db.close()
    File(context.filesDir, "attachments").deleteRecursively()
  }

  private suspend fun failedTurn(): Pair<Long, Long> {
    val c = repo.createConversation("prova", 1_000L)
    val turn = repo.startTurn(c, Anchor.Continue, "Quante pale ha un mulino?", AskMode.TEXT, emptyList(), 2_000L)
    repo.fail(turn.assistantId, FailureKind.RATE_LIMITED, null)
    return c to turn.assistantId
  }

  @Test
  fun returnInstantSurvivesSaveAndReload() = runBlocking {
    val (c, answer) = failedTurn()
    val at = 1_700_000_433_000L
    val detail = FailureDetail(ProviderId.GROQ, null, 429, "requests per day (RPD). Please try again in 7m12.5s.", retryAtMillis = at)
    repo.addFailedRun(c, answer, 2_000L, 3_000L, "failed", "limite", failure = detail)
    val stored = repo.runFor(c, answer)!!.failure!!
    assertEquals(at, stored.retryAtMillis)
    // Da salvata la frase dice lo stesso tempo che diceva da viva, contato dall'istante.
    val failure = AriaFailures.classify(FailureKind.RATE_LIMITED, stored)
    assertEquals(AriaFailureCase.LIMIT_DAY, failure.case)
    val text = AriaFailures.text(failure, inChat = true, nowMillis = at - 433_000L)
    assertEquals("Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 minuti. Puoi aspettare, o aggiungere la chiave di un altro servizio.", text)
  }

  @Test
  fun oldFailureJsonWithoutInstantReads() = runBlocking {
    val (c, answer) = failedTurn()
    // Una riga salvata prima della correzione: il fallimento senza `retryAtMillis`.
    val old = """{"groups":[],"failure":{"provider":"groq","reason":null,"httpCode":429,"message":"requests per day (RPD)"}}"""
    db.runs().insert(
      RunEntity(
        conversationId = c, messageId = answer, startedAtMillis = 2_000L, finishedAtMillis = 3_000L, steps = 0, provider = "groq",
        routerModel = null, chatModel = null, deepModel = null, tierReached = null, groupsJson = old, promptTokens = null,
        completionTokens = null, costUsd = null, waitedSeconds = 0, toolTracesJson = null, outcome = "failed", error = "limite",
      ),
    )
    val stored = repo.runFor(c, answer)!!.failure!!
    assertEquals(429, stored.httpCode)
    assertNull(stored.retryAtMillis)
    val failure = AriaFailures.classify(FailureKind.RATE_LIMITED, stored)
    assertEquals(
      "Hai finito le domande gratuite di oggi con Groq. Tornano più tardi, di solito domani. Puoi aspettare, o aggiungere la chiave di un altro servizio.",
      AriaFailures.text(failure, inChat = true, nowMillis = 5_000L),
    )
  }
}
