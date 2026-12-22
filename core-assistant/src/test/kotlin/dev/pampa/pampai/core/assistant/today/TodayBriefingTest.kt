package dev.pampa.pampai.core.assistant.today

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dagger.Lazy
import dev.antigravity.fluidengine.ai.bridge.BridgeCalls
import dev.antigravity.fluidengine.ai.bridge.BridgeNegotiation
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteGroupInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemotePart
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.bridge.RemoteToolHost
import dev.antigravity.fluidengine.ai.bridge.RemoteToolInfo
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolCoverage
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.bridge.SourceFixture
import dev.pampa.pampai.core.assistant.bridge.prepareHost
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.ResearchReadPolicy
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.ResearchTransport
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.settings.DEFAULT_TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.device.CalendarEvent
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.UUID

/**
 * F12.pampai.7b (Tappa 1) · Motore «Oggi» senza modello (zero gettoni): default meteo+trasporti,
 * opt-in calendario (permesso) e scuola (TurnPrivacy reale: consentito, escluso, revocato),
 * locked/temporary zero chiamate, cache 5 min e invalidazione, isolamento timeout/errori, blocco assoluto `isAction`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TodayBriefingTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val zone: ZoneId = ZoneId.of("Europe/Rome")
  private val baseMillis: Long = LocalDateTime.of(2026, 12, 21, 9, 0).atZone(zone).toInstant().toEpochMilli()

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

  private val weatherCard = ToolCard(
    "weather", "now", 1,
    obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":12.0,"observedAt":"09:00","rainProbability":5}"""),
    open = "fluidweather://open/home?placeId=gps",
  )

  private val busCard = ToolCard(
    "bus", "departures", 1,
    obj("""{"stopName":"Stazione SMN","departures":[{"line":"23","destination":"Sorgane","minutes":4,"source":"live"}]}"""),
    open = "fluidtransit://stop/a1b2c3d4",
  )

  private val schoolCard = ToolCard(
    "school", "agenda", 1,
    obj("""{"date":"2026-12-22","items":[{"title":"Esercizi algebra","kind":"homework","subject":"Matematica"}]}"""),
  )

  private val host = object : RemoteToolHost<PampaiToolContext> {
    override suspend fun confirm(ctx: PampaiToolContext, toolName: String, text: ConfirmationText): ToolOutput? =
      ToolOutput.error("sola lettura")
    override fun language(ctx: PampaiToolContext): String = ctx.language
    override fun actionsEnabled(ctx: PampaiToolContext): Boolean = ctx.actionsEnabled
  }

  private class RecordingBridge(
    private val handler: suspend (String, JsonObject) -> RemoteResult,
  ) : BridgeCalls {
    val calls = mutableListOf<Pair<String, JsonObject>>()
    override suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>? = null
    override suspend fun status(authority: String, jobId: String): RemoteResult = error("no jobs")
    override suspend fun cancel(authority: String, jobId: String) = Unit
    override fun readPart(part: RemotePart): ByteArray? = null
    override suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult {
      calls += name to args
      return handler(name, args)
    }
  }

  private fun remoteSet(
    pkg: String,
    domain: String,
    label: String,
    toolName: String,
    schema: JsonObject = Schema.obj(emptyMap()),
    action: Boolean = false,
    needsConfirmation: Boolean = false,
    longRunning: Boolean = false,
    groupAction: Boolean = false,
    bridge: BridgeCalls,
  ): RemoteToolSet<PampaiToolContext> {
    val catalog = RemoteCatalog(
      protocol = 2,
      authority = "$pkg.ai.tools",
      packageName = pkg,
      appId = pkg,
      domain = domain,
      appLabel = label,
      appVersion = "1.0",
      hint = null,
      vocabulary = emptyList(),
      categories = emptyList(),
      groups = listOf(RemoteGroupInfo("g", "g", "g", null, null, true, groupAction)),
      tools = listOf(RemoteToolInfo(toolName, "g", toolName, schema, needsConfirmation, longRunning, action)),
    )
    return RemoteToolSet.of(bridge, catalog, host)
  }

  private fun settingsStore(sections: () -> Set<String>): PampaiSettingsStore = mockk {
    coEvery { current() } answers { PampaiSettings(todaySections = sections()) }
  }

  private fun unusedForeground(): Lazy<ResearchForeground> = Lazy { error("ResearchForeground non doveva essere inizializzato") }

  private class SchoolPrivacyFixture(private val context: Context, private val agendaCard: ToolCard) : AutoCloseable {
    val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val clock = object : ResearchClock {
      var at = System.currentTimeMillis()
      var elapsed = 1_000L
      override fun wall() = at
      override fun tick() = elapsed
    }
    val transportCalls = mutableListOf<Pair<String, JsonObject>>()
    val caps = mutableMapOf<String, Long>()
    val leases = mutableMapOf<String, JsonObject>()
    val pkg = "dev.antigravity.classevivaexpressive"
    val authority = "$pkg.ai.tools"
    var activeStudent = "studente-prova"

    val transport = object : ResearchTransport {
      override suspend fun hosts() = listOf(RemoteHost(pkg, authority, "cv"))
      override suspend fun typed(host: RemoteHost) = true
      override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done {
        transportCalls += tool to args
        fun proof(lease: String): JsonObject {
          val cap = args["capability"]!!.jsonPrimitive.content
          return buildJsonObject {
            put("contract", "aria.source-proof")
            put("version", 1)
            put("domain", "cv")
            put("authority", authority)
            put("incarnation", "proc-1")
            put("authorization", "auth-1")
            put("capability", cap)
            put("lease", lease)
            put("account", "account-prova")
            put("student", activeStudent)
            put("scope", leases[lease]!!)
            put("checkedAtMillis", clock.wall())
            put("expiresAtMillis", caps[cap]!!)
            put("valid", true)
          }
        }
        return when (tool) {
          "source_capabilities" -> {
            val cap = UUID.randomUUID().toString()
            caps[cap] = clock.wall() + 60_000L
            RemoteResult.Done("ok", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, data = buildJsonObject {
              put("contract", "aria.source-proof")
              put("version", 1)
              put("domain", "cv")
              put("authority", authority)
              put("incarnation", "proc-1")
              put("authorization", "auth-1")
              put("capability", cap)
              put("ttlMillis", 60_000)
              put("account", "account-prova")
              put("student", activeStudent)
              put("readTools", JsonArray(listOf(JsonPrimitive("registro_dati"))))
            }))
          }
          "source_lease" -> {
            val lease = UUID.randomUUID().toString()
            leases[lease] = ResearchReadPolicy.scope(args["tool"]!!.jsonPrimitive.content, args["arguments"]!!.jsonObject)
            RemoteResult.Done("ok", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, data = proof(lease)))
          }
          "source_validate" -> {
            RemoteResult.Done("ok", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, data = proof(args["lease"]!!.jsonPrimitive.content)))
          }
          "source_read" -> {
            val data = buildJsonObject {
              put("account", "account-prova")
              put("student", "studente-prova")
              put("year", "2026-2027")
              put("section", "agenda")
              put("records", buildJsonArray { add(buildJsonObject { put("id", "hw-1"); put("title", "Esercizi algebra") }) })
              put("sourceProof", proof(args["lease"]!!.jsonPrimitive.content))
            }
            RemoteResult.Done(
              "compiti",
              false,
              emptyList(),
              ToolResultDetails(
                ToolOutcome.COMPLETED,
                data = data,
                coverage = ToolCoverage(true),
                freshness = ToolFreshness(clock.wall()),
                card = agendaCard,
              ),
            )
          }
          else -> error("unexpected tool $tool")
        }
      }
    }

    val cache = VerifiedSourceReceiptCache(clock)
    val foundation = DurableFoundation(db, cache)
    val budget = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = cache), db)
    val setup = ResearchSetup(context, foundation, budget)
    val connections = ResearchConnections(context, foundation)
    val sources = ResearchSources(transport, foundation, cache, clock, connections)
    val profile = ResearchProfile(foundation, sources, clock, setup)
    val model = object : ResearchModel {
      override suspend fun generate(
        policy: dev.pampa.pampai.core.assistant.runtime.ModelPolicy,
        objective: String,
        evidence: List<dev.pampa.pampai.core.assistant.durable.ResearchEvidence>,
        guard: suspend () -> Unit,
      ): String = error("modello non ammesso in Oggi")
    }
    val runner = ResearchRunner(foundation, sources, budget, model, setup, clock, profile)
    val foreground = ResearchForeground(runner, setup, profile, connections)

    val agendaRead = ResearchRead(
      SourceSelection(pkg, authority, "cv", "account-prova", "studente-prova", "2026-2027", "agenda"),
      "registro_dati",
      buildJsonObject {
        put("account", "account-prova")
        put("studente", "studente-prova")
        put("anno", "2026-2027")
        put("sezione", "agenda")
      },
    )

    fun mountedCvSet(host: RemoteToolHost<PampaiToolContext>): RemoteToolSet<PampaiToolContext> {
      val catalog = RemoteCatalog(
        protocol = 2,
        authority = authority,
        packageName = pkg,
        appId = pkg,
        domain = "cv",
        appLabel = "ClasseViva",
        appVersion = "1.0",
        hint = null,
        vocabulary = emptyList(),
        categories = emptyList(),
        groups = listOf(RemoteGroupInfo("agenda", "agenda", "agenda", null, null, true, false)),
        tools = listOf(
          RemoteToolInfo("registro_dati", "agenda", "registro dati", Schema.obj(emptyMap()), false, false, false),
          RemoteToolInfo("compiti", "agenda", "compiti", Schema.obj(mapOf("da" to Schema.str("da"), "a" to Schema.str("a"))), false, false, false),
        ),
      )
      val agreement = BridgeNegotiation(2, setOf(BridgeProtocol.CAP_TYPED_RESULTS, BridgeProtocol.CAP_OPERATION_ID))
      return prepareHost(pkg, "ClasseViva", RemoteAvailability.INSTALLED_OK, catalog, agreement, SourceFixture(), host, PampaiVariant.Release).mounted!!
    }

    override fun close() = db.close()
  }

  @Test
  fun defaultSectionsLoadOnlyWeatherAndBusNeverCalendarOrSchool() = runBlocking {
    val weatherBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    val busBridge = RecordingBridge { _, args ->
      assertEquals(3, args["quanti"]?.jsonPrimitive?.content?.toInt())
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    var calendarCalls = 0
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi",
        schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))), bridge = busBridge),
    ))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { DEFAULT_TODAY_SECTIONS },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> calendarCalls++; emptyList() },
      hasCalendarPermission = { true },
    )

    val snapshot = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo", "trasporti"), snapshot.tiles.map { it.section })
    assertTrue(snapshot.tiles[0].card is SmartCard.WeatherNow)
    assertEquals("fluidweather://open/home?placeId=gps", snapshot.tiles[0].openUri)
    assertEquals("Com'è il meteo oggi?", snapshot.tiles[0].openPrompt)
    assertTrue(snapshot.tiles[1].card is SmartCard.BusDepartures)
    assertEquals("fluidtransit://stop/a1b2c3d4", snapshot.tiles[1].openUri)
    assertEquals("Quando passa il prossimo autobus?", snapshot.tiles[1].openPrompt)
    assertEquals(1, weatherBridge.calls.size)
    assertEquals(1, busBridge.calls.size)
    assertEquals(0, calendarCalls)
  }

  /** L'app dei bus puo' rispondere con dati che aveva gia': vale la sua ora, mai dopo adesso; se non la dice, nessuna. */
  @Test
  fun tileKeepsTheSourcesReadingTime() = runBlocking {
    suspend fun readAt(freshness: ToolFreshness?): Long? {
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi",
        schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))),
        bridge = RecordingBridge { _, _ ->
          RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard, freshness = freshness))
        })))
      val briefing = TodayBriefing(context, settingsStore { DEFAULT_TODAY_SECTIONS }, registry, unusedForeground(), { baseMillis }, { zone },
        { _, _, _ -> emptyList() }, { true })
      return briefing.load(locked = false, temporary = false).tiles.single { it.section == "trasporti" }.readAtMillis
    }
    assertEquals(baseMillis - 240_000L, readAt(ToolFreshness(observedAtMillis = baseMillis - 240_000L)))
    assertEquals(baseMillis, readAt(ToolFreshness(observedAtMillis = baseMillis + 60_000L)))
    assertEquals(null, readAt(null))
  }

  @Test
  fun calendarOptInRespectsPermissionAndSkipsEmptyDay() = runBlocking {
    var hasPerm = false
    var calendarCalls = 0
    val eventStart = ZonedDateTime.of(2026, 12, 21, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
    val eventEnd = ZonedDateTime.of(2026, 12, 21, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
    var events = listOf(CalendarEvent(1L, "Dentista", eventStart, eventEnd, allDay = false, location = "Studio", calendar = "Personale"))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { setOf("calendario") },
      registryHolder = RegistryHolder(PampaiVariant.Release),
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> calendarCalls++; events },
      hasCalendarPermission = { hasPerm },
    )

    // Senza permesso -> 0 chiamate, 0 tessere
    assertTrue(briefing.load(locked = false, temporary = false).isEmpty)
    assertEquals(0, calendarCalls)

    // Con permesso -> carica CalendarDay
    hasPerm = true
    val loaded = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("calendario"), loaded.tiles.map { it.section })
    assertEquals(1, calendarCalls)
    val day = loaded.tiles.single().card as SmartCard.CalendarDay
    assertEquals("2026-12-21", day.date)
    assertEquals("Dentista", day.events.single().title)
    assertEquals("Che impegni ho oggi?", loaded.tiles.single().openPrompt)

    // Giorno vuoto -> nessuna tessera
    events = emptyList()
    val empty = briefing.load(locked = false, temporary = false, force = true)
    assertTrue(empty.isEmpty)
  }

  @Test
  fun schoolUsesRealTurnPrivacyForAllowedExcludedAndRevokedCases() = runBlocking {
    SchoolPrivacyFixture(context, schoolCard).use { f ->
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(f.mountedCvSet(host)))
      val briefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("scuola") },
        registryHolder = registry,
        researchForeground = Lazy { f.foreground },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )

      // 1. Senza consenso -> nessuna chiamata source_read, nessuna tessera
      assertTrue(briefing.load(locked = false, temporary = false).isEmpty)
      assertEquals(0, f.transportCalls.count { it.first == "source_read" })

      // 2. Consenso concesso -> passa da TurnPrivacy reale e torna SmartCard.SchoolAgenda
      f.sources.connect(f.agendaRead)
      val allowed = briefing.load(locked = false, temporary = false, force = true)
      assertEquals(listOf("scuola"), allowed.tiles.map { it.section })
      val agenda = allowed.tiles.single().card as SmartCard.SchoolAgenda
      assertEquals("2026-12-22", agenda.date)
      assertEquals("Esercizi algebra", agenda.items.single().title)
      assertEquals("Che compiti ho per domani?", allowed.tiles.single().openPrompt)
      assertEquals(1, f.transportCalls.count { it.first == "source_read" })

      // 3. Area cv.agenda esclusa -> invalida anche la cache calda e non fa source_read!
      val readsBeforeForget = f.transportCalls.count { it.first == "source_read" }
      f.foundation.forget("cv.agenda")
      val excluded = briefing.load(locked = false, temporary = false, force = false)
      assertTrue("esclusione cv.agenda deve nascondere scuola anche da cache", excluded.isEmpty)
      assertEquals(readsBeforeForget, f.transportCalls.count { it.first == "source_read" })
    }

    // 4. Revoca del grant -> nessuna lettura e nessuna tessera
    SchoolPrivacyFixture(context, schoolCard).use { f ->
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(f.mountedCvSet(host)))
      f.sources.connect(f.agendaRead)
      val briefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("scuola") },
        registryHolder = registry,
        researchForeground = Lazy { f.foreground },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      assertEquals(1, briefing.load(locked = false, temporary = false).tiles.size)
      val readsBeforeRevoke = f.transportCalls.count { it.first == "source_read" }
      f.sources.revoke(f.agendaRead.grantId)
      assertTrue(briefing.load(locked = false, temporary = false, force = false).isEmpty)
      assertEquals(readsBeforeRevoke, f.transportCalls.count { it.first == "source_read" })
    }
  }

  @Test
  fun lockedAndTemporaryReturnEmptyWithZeroToolCalls() = runBlocking {
    val weatherBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    var calendarCalls = 0
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge)))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { setOf("meteo", "calendario") },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> calendarCalls++; emptyList() },
      hasCalendarPermission = { true },
    )

    // Locked e temporary -> zero chiamate
    assertEquals(TodaySnapshot.EMPTY, briefing.load(locked = true, temporary = false))
    assertEquals(TodaySnapshot.EMPTY, briefing.load(locked = false, temporary = true))
    assertEquals(TodaySnapshot.EMPTY, briefing.load(locked = true, temporary = true))
    assertEquals(0, weatherBridge.calls.size)
    assertEquals(0, calendarCalls)

    // Controllo positivo: sbloccato e non temporaneo carica regolarmente e scalda la cache
    val normal = briefing.load(locked = false, temporary = false)
    assertEquals(1, normal.tiles.size)
    assertEquals(1, weatherBridge.calls.size)

    // Anche a cache calda, locked e temporary non devono mai restituire tessere ne' chiamare strumenti
    assertEquals(TodaySnapshot.EMPTY, briefing.load(locked = true, temporary = false))
    assertEquals(TodaySnapshot.EMPTY, briefing.load(locked = false, temporary = true))
    assertEquals(1, weatherBridge.calls.size)
    assertEquals(1, calendarCalls)
  }

  @Test
  fun cacheHoldsForFiveMinutesAndInvalidatesOnSectionsAppsDayAndTtl() = runBlocking {
    var now = baseMillis
    var sections = setOf("meteo")
    val weatherBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    val busBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    val registry = RegistryHolder(PampaiVariant.Release)
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { sections },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { now },
      zone = { zone },
      calendarReader = { _, _, _ -> emptyList() },
      hasCalendarPermission = { false },
    )

    // Prima lettura senza app montate -> non avvelena la cache
    assertTrue(briefing.load(locked = false, temporary = false).isEmpty)

    // Monta meteo -> legge subito
    val weatherSet = remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge)
    registry.setRemote(listOf(weatherSet))
    assertEquals(1, briefing.load(locked = false, temporary = false).tiles.size)
    assertEquals(1, weatherBridge.calls.size)

    // Entro 5 minuti -> hit cache (0 nuove chiamate)
    now += 299_000L
    assertEquals(1, briefing.load(locked = false, temporary = false).tiles.size)
    assertEquals(1, weatherBridge.calls.size)

    // Dopo 5 minuti -> TTL scaduto -> rilegge
    now += 1_000L
    assertEquals(1, briefing.load(locked = false, temporary = false).tiles.size)
    assertEquals(2, weatherBridge.calls.size)

    // Cambio sezioni -> invalida cache
    sections = setOf("meteo", "trasporti")
    assertEquals(1, briefing.load(locked = false, temporary = false).tiles.size)
    assertEquals(3, weatherBridge.calls.size)

    // Si collega anche bus (cambio connectedPackages) -> invalida cache e carica entrambe
    val busSet = remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi",
      schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))), bridge = busBridge)
    registry.setRemote(listOf(weatherSet, busSet))
    val both = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo", "trasporti"), both.tiles.map { it.section })
    assertEquals(4, weatherBridge.calls.size)
    assertEquals(1, busBridge.calls.size)

    // Cambio giorno (mezzanotte passata, anche con delta < 5 min) -> invalida cache
    now = LocalDateTime.of(2026, 12, 21, 23, 59).atZone(zone).toInstant().toEpochMilli()
    briefing.load(locked = false, temporary = false)
    val callsBeforeMidnight = weatherBridge.calls.size
    now += 120_000L // 00:01 del giorno dopo (< 5 min!)
    briefing.load(locked = false, temporary = false)
    assertEquals(callsBeforeMidnight + 1, weatherBridge.calls.size)
  }

  @Test
  fun timeoutAndErrorsAreIsolatedAndDoNotPoisonCache() = runBlocking {
    var failWeather = true
    val weatherBridge = RecordingBridge { _, _ ->
      if (failWeather) {
        delay(TodayBriefing.SOURCE_TIMEOUT_MILLIS + 1_000L)
      }
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    val busBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi",
        schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))), bridge = busBridge),
    ))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { DEFAULT_TODAY_SECTIONS },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> emptyList() },
      hasCalendarPermission = { false },
    )

    // Meteo in timeout non blocca trasporti
    val partial = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("trasporti"), partial.tiles.map { it.section })

    // Il fallimento transitorio non ha avvelenato la cache: al giro dopo meteo risponde
    failWeather = false
    val recovered = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo", "trasporti"), recovered.tiles.map { it.section })
  }

  @Test
  fun actionAndConfirmationToolsAreStrictlyBlocked() = runBlocking {
    val weatherBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    val busActionBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", action = false, needsConfirmation = false, bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi", action = true, needsConfirmation = false, bridge = busActionBridge),
    ))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { DEFAULT_TODAY_SECTIONS },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> emptyList() },
      hasCalendarPermission = { false },
    )

    val snapshot = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo"), snapshot.tiles.map { it.section })
    assertEquals(1, weatherBridge.calls.size)
    assertEquals("uno strumento isAction = true non deve mai essere chiamato", 0, busActionBridge.calls.size)

    // Anche uno strumento needsConfirmation = true (con isAction = false) non deve mai essere chiamato
    val busConfirmBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", action = false, needsConfirmation = false, bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi", action = false, needsConfirmation = true, bridge = busConfirmBridge),
    ))
    val snapshot2 = briefing.load(locked = false, temporary = false, force = true)
    assertEquals(listOf("meteo"), snapshot2.tiles.map { it.section })
    assertEquals("uno strumento needsConfirmation = true non deve mai essere chiamato", 0, busConfirmBridge.calls.size)

    // Anche longRunning = true o un gruppo con action = true non devono mai partire
    val busLongBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi", longRunning = true, bridge = busLongBridge),
    ))
    assertEquals(listOf("meteo"), briefing.load(locked = false, temporary = false, force = true).tiles.map { it.section })
    assertEquals("longRunning = true non deve mai essere chiamato", 0, busLongBridge.calls.size)

    val busGroupActionBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
    }
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi", groupAction = true, bridge = busGroupActionBridge),
    ))
    assertEquals(listOf("meteo"), briefing.load(locked = false, temporary = false, force = true).tiles.map { it.section })
    assertEquals("gruppo con action = true non deve mai essere chiamato", 0, busGroupActionBridge.calls.size)
  }

  @Test
  fun remoteResultErrorAndUncertainOutcomeDoNotPoisonCacheAndRejectCard() = runBlocking {
    var mode = "error"
    val weatherBridge = RecordingBridge { _, _ ->
      RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
    }
    val busBridge = RecordingBridge { _, _ ->
      when (mode) {
        "error" -> RemoteResult.Error("app bus non raggiungibile")
        "uncertain_with_card" -> RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.UNCERTAIN, card = busCard))
        else -> RemoteResult.Done("bus", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = busCard))
      }
    }
    val registry = RegistryHolder(PampaiVariant.Release)
    registry.setRemote(listOf(
      remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
      remoteSet("dev.antigravity.fluidtransit", "bus", "Fluid Transit", "prossimi_passaggi",
        schema = Schema.obj(mapOf("quanti" to Schema.int("quanti"))), bridge = busBridge),
    ))
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { DEFAULT_TODAY_SECTIONS },
      registryHolder = registry,
      researchForeground = unusedForeground(),
      clock = { baseMillis },
      zone = { zone },
      calendarReader = { _, _, _ -> emptyList() },
      hasCalendarPermission = { false },
    )

    // 1. RemoteResult.Error (produce ToolOutcome.UNCERTAIN in RemoteTool.run) non deve avvelenare la cache
    val first = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo"), first.tiles.map { it.section })

    // 2. Anche un UNCERTAIN che porta una card deve essere scartato e trattato come fallimento (niente cache)
    mode = "uncertain_with_card"
    val second = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo"), second.tiles.map { it.section })
    assertEquals("RemoteResult.Error non doveva mettere in cache lo snapshot incompleto", 2, busBridge.calls.size)

    // 3. Quando bus torna COMPLETED, compare subito senza aspettare il TTL di 5 minuti
    mode = "ok"
    val third = briefing.load(locked = false, temporary = false)
    assertEquals(listOf("meteo", "trasporti"), third.tiles.map { it.section })
    assertEquals(3, busBridge.calls.size)
  }

  @Test
  fun schoolPropagatesCancellationHandlesAmbiguityIsolatesSiblingAndInvalidatesCacheOnGrant() = runBlocking {
    // 1. Cancellazione coroutine durante fg.select deve propagarsi (mai inghiottita)
    SchoolPrivacyFixture(context, schoolCard).use { f ->
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(f.mountedCvSet(host)))
      val enteredSelect = CompletableDeferred<Unit>()
      val fgMock = mockk<ResearchForeground>()
      f.sources.connect(f.agendaRead)
      val realTurn = f.foreground.captureTurn("che compiti ho per domani?", query = null, includeProfile = false)
      coEvery { fgMock.policyEpoch() } returns 1L
      coEvery { fgMock.captureTurn(any(), any(), any()) } returns realTurn
      coEvery { fgMock.select(any(), any()) } coAnswers {
        enteredSelect.complete(Unit)
        delay(60_000L)
        null
      }
      val briefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("scuola") },
        registryHolder = registry,
        researchForeground = Lazy { fgMock },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      var cancelled = false
      val job = launch {
        try {
          briefing.load(locked = false, temporary = false)
        } catch (_: CancellationException) {
          cancelled = true
        }
      }
      enteredSelect.await()
      job.cancel()
      job.join()
      assertTrue("CancellationException in fg.select deve propagarsi", cancelled)
    }

    // 2. Ambito ClasseViva ambiguo (2 studenti) -> nessuna tessera e 0 source_read
    SchoolPrivacyFixture(context, schoolCard).use { f ->
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(f.mountedCvSet(host)))
      f.sources.connect(f.agendaRead)
      f.activeStudent = "studente-2"
      val secondStudentRead = ResearchRead(
        SourceSelection(f.pkg, f.authority, "cv", "account-prova", "studente-2", "2026-2027", "agenda"),
        "registro_dati",
        buildJsonObject {
          put("account", "account-prova")
          put("studente", "studente-2")
          put("anno", "2026-2027")
          put("sezione", "agenda")
        },
      )
      f.sources.connect(secondStudentRead)
      val briefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("scuola") },
        registryHolder = registry,
        researchForeground = Lazy { f.foreground },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      assertTrue("ambito ambiguo non deve esporre tessere scuola", briefing.load(locked = false, temporary = false).isEmpty)
      assertEquals(0, f.transportCalls.count { it.first == "source_read" })
    }

    // 3. TurnPrivacyInvalidated su scuola in parallelo a meteo isola il fallimento senza cancellare meteo,
    //    e concedere ClasseViva su cache calda (meteo gia' in cache) la invalida subito tramite policyEpoch!
    SchoolPrivacyFixture(context, schoolCard).use { f ->
      val weatherBridge = RecordingBridge { _, _ ->
        RemoteResult.Done("meteo", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = weatherCard))
      }
      val registry = RegistryHolder(PampaiVariant.Release)
      registry.setRemote(listOf(
        remoteSet("dev.pampa.fluidweather", "meteo", "Fluid Weather", "adesso", bridge = weatherBridge),
        f.mountedCvSet(host),
      ))
      val briefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("meteo", "scuola") },
        registryHolder = registry,
        researchForeground = Lazy { f.foreground },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      // Prima senza consenso ClasseViva -> solo meteo (in cache)
      val beforeGrant = briefing.load(locked = false, temporary = false)
      assertEquals(listOf("meteo"), beforeGrant.tiles.map { it.section })
      // Concediamo il consenso entro 5 minuti (stessi connectedPackages, force = false): policyEpoch cambia -> invalida cache!
      f.sources.connect(f.agendaRead)
      val afterGrant = briefing.load(locked = false, temporary = false, force = false)
      assertEquals(listOf("meteo", "scuola"), afterGrant.tiles.map { it.section })

      // TurnPrivacyInvalidated in parallelo a meteo non cancella meteo
      val fgInvalid = mockk<ResearchForeground>()
      coEvery { fgInvalid.policyEpoch() } returns 99L
      coEvery { fgInvalid.captureTurn(any(), any(), any()) } throws TurnPrivacyInvalidated()
      val briefingIsolated = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("meteo", "scuola") },
        registryHolder = registry,
        researchForeground = Lazy { fgInvalid },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      val isolated = briefingIsolated.load(locked = false, temporary = false)
      assertEquals(listOf("meteo"), isolated.tiles.map { it.section })

      // 4. Un set cv non avvolto da SourceBridgeCalls (che non attiva TurnPrivacy.read -> privateTurn = false)
      //    non deve mai produrre ne' mettere in cache una tessera scuola!
      val rawCvBridge = RecordingBridge { _, _ ->
        RemoteResult.Done("compiti", false, emptyList(), ToolResultDetails(ToolOutcome.COMPLETED, card = schoolCard))
      }
      val rawRegistry = RegistryHolder(PampaiVariant.Release)
      rawRegistry.setRemote(listOf(
        remoteSet(f.pkg, "cv", "ClasseViva", "registro_dati", bridge = rawCvBridge),
      ))
      val rawBriefing = TodayBriefing(
        context = context,
        pampaiSettings = settingsStore { setOf("scuola") },
        registryHolder = rawRegistry,
        researchForeground = Lazy { f.foreground },
        clock = { baseMillis },
        zone = { zone },
        calendarReader = { _, _, _ -> emptyList() },
        hasCalendarPermission = { false },
      )
      assertTrue("senza passaggio reale in TurnPrivacy.read (privateTurn=false) la tessera scuola va scartata",
        rawBriefing.load(locked = false, temporary = false).isEmpty)
    }
  }

  @Test
  fun calendarAllDayUtcWorksInNegativeTimezoneAfter19Local() = runBlocking {
    val nyZone = ZoneId.of("America/New_York") // UTC-5 a dicembre
    // 2026-12-21 20:30 ora locale NY = 2026-12-22 01:30 UTC (oltre la fine UTC del 2026-12-21!)
    val nyEvening = LocalDateTime.of(2026, 12, 21, 20, 30).atZone(nyZone).toInstant().toEpochMilli()
    val allDayStartUtc = LocalDate.of(2026, 12, 21).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val allDayEndUtc = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val allDayEvent = CalendarEvent(7L, "Solstizio d'inverno", allDayStartUtc, allDayEndUtc, allDay = true, location = null, calendar = "Personale")
    var capturedFrom = Long.MAX_VALUE
    var capturedTo = Long.MIN_VALUE
    val briefing = TodayBriefing(
      context = context,
      pampaiSettings = settingsStore { setOf("calendario") },
      registryHolder = RegistryHolder(PampaiVariant.Release),
      researchForeground = unusedForeground(),
      clock = { nyEvening },
      zone = { nyZone },
      calendarReader = { _, from, to ->
        capturedFrom = from
        capturedTo = to
        // Simula il filtro temporale reale di CalendarContract.Instances: [from, to] interseca [begin, end)
        listOf(allDayEvent).filter { it.begin <= to && it.end > from }
      },
      hasCalendarPermission = { true },
    )

    val snapshot = briefing.load(locked = false, temporary = false)
    assertTrue("queryFrom deve includere l'inizio UTC di oggi", capturedFrom <= allDayStartUtc)
    assertTrue("queryTo deve coprire la fine locale", capturedTo >= nyEvening)
    assertEquals(listOf("calendario"), snapshot.tiles.map { it.section })
    val day = snapshot.tiles.single().card as SmartCard.CalendarDay
    assertEquals("2026-12-21", day.date)
    assertEquals("Solstizio d'inverno", day.events.single().title)
    assertNull(day.events.single().time)
  }
}
