package dev.pampa.pampai.core.assistant.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.WebSource
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.7a · Le fonti di una risposta (pagine web, app, luogo) si salvano col run, nel JSON di `groupsJson`: nessun
 * cambio dello schema di Room (v15). Riaprendo la chat si rivedono uguali; una riga vecchia, senza i campi, si legge come
 * prima; una voce salvata male si scarta da sola, le altre restano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnswerSourcesPersistenceTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var repo: ConversationsRepository

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(),
      Json { ignoreUnknownKeys = true; encodeDefaults = true }, db)
  }

  @After
  fun tearDown() {
    db.close()
    File(context.filesDir, "attachments").deleteRecursively()
  }

  private fun log() = AiRequestLog(2_000L, "Parlami di Firenze", AskMode.TEXT, ProviderId.GEMINI, "chat-finto", emptyList(),
    emptyList(), false, emptyList(), 1, null, 1, "ok", null, null, 0)

  private suspend fun answered(): Pair<Long, Long> {
    val c = repo.createConversation("prova", 1_000L)
    val turn = repo.startTurn(c, Anchor.Continue, "Parlami di Firenze", AskMode.TEXT, emptyList(), 2_000L)
    repo.complete(turn.assistantId, "Firenze e' in Toscana.", emptyList())
    return c to turn.assistantId
  }

  private val sources = AnswerSourceSet(
    web = listOf(
      WebSource("https://www.wikipedia.org/wiki/Firenze", "Firenze - Wikipedia", "wikipedia.org", "La voce di prova.", "gemini"),
      WebSource("https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova", "ansa.it", "ansa.it", null, "gemini",
        isGroundingRedirect = true),
    ),
    apps = listOf(
      AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", "fluidweather://citta/firenze", "meteo_leggi"),
      AppSourceRef(appLabel = "Calendario", uri = "content://com.android.calendar/events/42", toolName = "evento_leggi",
        system = AnswerSources.SYSTEM_CALENDAR),
    ),
    place = PlacePin(43.7696, 11.2558, "Piazza della Signoria", "Firenze"),
  )

  @Test
  fun sourcesSurviveSaveAndReload() = runBlocking {
    val (c, answer) = answered()
    repo.addRun(c, answer, log(), 3_000L, "ok", null, emptyList(), null, null, sources = sources)
    val stored = repo.runFor(c, answer)!!.sources
    assertEquals(sources.web, stored.web)
    assertEquals(sources.apps, stored.apps)
    assertEquals(sources.place, stored.place)
    assertTrue(stored.googleGrounded)
  }

  @Test
  fun runWithoutSourcesReadsEmpty() = runBlocking {
    val (c, answer) = answered()
    repo.addRun(c, answer, log(), 3_000L, "ok", null, emptyList(), null, null)
    assertEquals(AnswerSourceSet.EMPTY, repo.runFor(c, answer)!!.sources)
  }

  @Test
  fun oldRowWithoutSourcesStillReads() = runBlocking {
    val (c, answer) = answered()
    insertRaw(c, answer, """{"groups":["web"],"models":[]}""")
    val run = repo.runFor(c, answer)!!
    assertEquals(listOf("web"), run.groups)
    assertEquals(AnswerSourceSet.EMPTY, run.sources)
  }

  @Test
  fun badStoredEntriesAreDropped() = runBlocking {
    val (c, answer) = answered()
    val stored = """{"groups":[],
      "webSources":[
        {"url":"javascript:alert(1)","title":"x","domain":"x","provider":"groq"},
        {"url":"https://openfreemap.org/","title":"OpenFreeMap","domain":"openfreemap.org","provider":"groq"},
        {"rotto":true}
      ],
      "appSources":[{"appPackage":"dev.pampa.fluidweather","appLabel":"Fluid Weather","uri":"intent://x#Intent;end","toolName":"meteo_leggi"}],
      "place":{"lat":123.0,"lon":11.0,"title":"Fuori dal mondo"}}"""
    insertRaw(c, answer, stored)
    val run = repo.runFor(c, answer)!!
    assertEquals(listOf("https://openfreemap.org/"), run.sources.web.map { it.url })
    assertTrue("l'indirizzo falso dell'app non resta", run.sources.apps.none { it.uri?.startsWith("intent") == true })
    assertEquals(null, run.sources.place)
  }

  private suspend fun insertRaw(c: Long, answer: Long, groupsJson: String) {
    db.runs().insert(
      RunEntity(
        conversationId = c, messageId = answer, startedAtMillis = 2_000L, finishedAtMillis = 3_000L, steps = 1, provider = "gemini",
        routerModel = null, chatModel = null, deepModel = null, tierReached = null, groupsJson = groupsJson, promptTokens = null,
        completionTokens = null, costUsd = null, waitedSeconds = 0, toolTracesJson = null, outcome = "ok", error = null,
      ),
    )
  }
}
