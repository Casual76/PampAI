package dev.pampa.pampai.core.assistant.today

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.bridge.RemoteToolSet
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.bridge.ProvaWrites
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCardCatalog
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchUnavailable
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.research.TurnPrivacyInvalidated
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.settings.TODAY_SECTIONS
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.tools.MountedCatalog
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.device.CalendarAccess
import dev.pampa.pampai.core.assistant.tools.device.CalendarEvent
import dev.pampa.pampai.core.assistant.tools.device.buildCalendarDayCard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * F12.pampai.7b · Una tessera della striscia «Oggi» nella pagina vuota (caricata senza modello).
 */
data class TodayTile(
  val section: String,
  val card: SmartCard,
  val appPackage: String?,
  val appLabel: String,
  val openPrompt: String,
  val openUri: String?,
  /** Quando la fonte ha letto questi dati, se lo dice: un'app puo' rispondere con quelli che aveva gia'. */
  val readAtMillis: Long? = null,
)

/**
 * F12.pampai.7b · Istantanea delle tessere di «Oggi» e istante di lettura.
 */
data class TodaySnapshot(
  val tiles: List<TodayTile>,
  val loadedAtMillis: Long,
) {
  val isEmpty: Boolean get() = tiles.isEmpty()

  companion object {
    val EMPTY: TodaySnapshot = TodaySnapshot(emptyList(), 0L)
  }
}

/**
 * F12.pampai.7b · Motore «Oggi» senza modello (zero gettoni):
 * - legge `PampaiSettings.todaySections` (`meteo`, `trasporti`, `calendario`, `scuola`);
 * - nessuna dipendenza da `AiOrchestrator` o `ProviderFactory`; `ResearchForeground` dietro `dagger.Lazy` per
 *   preservare `DataStartupWiringTest`;
 * - `locked || temporary` torna subito [TodaySnapshot.EMPTY] con 0 chiamate;
 * - solo strumenti di sola lettura (`!isAction && !needsConfirmation && !longRunning`), timeout 2.500 ms per fonte,
 *   errori isolati fra fonti;
 * - cache in memoria di 5 minuti con `Mutex`, invalidata su cambio sezioni/app collegate/giorno/permesso/revoca scuola.
 */
@Singleton
class TodayBriefing internal constructor(
  private val context: Context,
  private val pampaiSettings: PampaiSettingsStore,
  private val registryHolder: RegistryHolder,
  private val researchForeground: dagger.Lazy<ResearchForeground>,
  private val clock: () -> Long,
  private val zone: () -> ZoneId,
  private val calendarReader: suspend (Context, Long, Long) -> List<CalendarEvent>,
  private val hasCalendarPermission: (Context) -> Boolean,
) {
  @Inject
  constructor(
    @ApplicationContext context: Context,
    pampaiSettings: PampaiSettingsStore,
    registryHolder: RegistryHolder,
    researchForeground: dagger.Lazy<ResearchForeground>,
  ) : this(
    context = context,
    pampaiSettings = pampaiSettings,
    registryHolder = registryHolder,
    researchForeground = researchForeground,
    clock = System::currentTimeMillis,
    zone = ZoneId::systemDefault,
    calendarReader = { app, from, to -> CalendarAccess.instances(app, from, to, query = null) },
    hasCalendarPermission = { app ->
      ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    },
  )

  private data class CacheKey(
    val sections: Set<String>,
    val connectedPackages: Set<String>,
    val todayIsoDate: String,
    val calendarPermissionGranted: Boolean,
    val schoolPolicyEpoch: Long?,
  )

  private data class CacheEntry(
    val key: CacheKey,
    val snapshot: TodaySnapshot,
    val schoolTurn: TurnPrivacy?,
  )

  private data class SourceOutcome(
    val section: String,
    val tile: TodayTile?,
    val failed: Boolean,
    val schoolTurn: TurnPrivacy? = null,
  )

  private val mutex = Mutex()
  @Volatile private var cached: CacheEntry? = null

  suspend fun load(locked: Boolean, temporary: Boolean, force: Boolean = false): TodaySnapshot {
    if (locked || temporary) return TodaySnapshot.EMPTY

    return mutex.withLock {
      val sections = pampaiSettings.current().todaySections
      if (sections.isEmpty()) return@withLock TodaySnapshot.EMPTY
      val now = clock()
      val currentZone = zone()
      val today = Instant.ofEpochMilli(now).atZone(currentZone).toLocalDate()
      val catalog = registryHolder.catalog.value
      val calendarAllowed = SECTION_CALENDAR in sections && hasCalendarPermission(context)
      val schoolPolicyEpoch = if (SECTION_SCHOOL in sections && catalog.rawSets.any { it.catalog.domain == "cv" }) {
        try {
          researchForeground.get().policyEpoch()
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          null
        }
      } else {
        null
      }
      val key = CacheKey(
        sections = sections.toSet(),
        connectedPackages = catalog.connectedPackages.toSet(),
        todayIsoDate = today.toString(),
        calendarPermissionGranted = calendarAllowed,
        schoolPolicyEpoch = schoolPolicyEpoch,
      )

      if (!force) {
        val hit = cached
        if (hit != null && hit.key == key && now - hit.snapshot.loadedAtMillis in 0L until CACHE_TTL_MILLIS) {
          val schoolValid = hit.schoolTurn?.let { isTurnStillValid(it) } ?: true
          if (schoolValid) return@withLock hit.snapshot
          cached = null
        }
      }

      val toolCtx = PampaiToolContext.readOnlyForToday(
        app = context,
        settings = pampaiSettings,
        zone = currentZone,
        now = { now },
        connectedPackages = { catalog.connectedPackages },
      )

      val orderedSections = TODAY_SECTIONS.filter { it in sections }
      val outcomes = coroutineScope {
        orderedSections.map { section ->
          async {
            when (section) {
              SECTION_WEATHER -> loadWeather(catalog, toolCtx, now)
              SECTION_BUS -> loadBus(catalog, toolCtx, now)
              SECTION_CALENDAR -> loadCalendar(calendarAllowed, now, today, currentZone)
              SECTION_SCHOOL -> loadSchool(catalog, toolCtx, now)
              else -> SourceOutcome(section, null, failed = false)
            }
          }
        }.awaitAll()
      }

      val tiles = outcomes.mapNotNull { it.tile }
      val anyFailed = outcomes.any { it.failed }
      val snapshot = TodaySnapshot(tiles, loadedAtMillis = now)
      val schoolTurn = outcomes.firstNotNullOfOrNull { it.schoolTurn }

      // Non avvelenare la cache su fallimenti transitori o prima che le app siano montate.
      if (!anyFailed && (tiles.isNotEmpty() || calendarAllowed)) {
        cached = CacheEntry(key, snapshot, schoolTurn)
      } else if (cached?.key == key) {
        cached = null
      }
      snapshot
    }
  }

  fun invalidate() {
    cached = null
  }

  private suspend fun loadWeather(
    catalog: MountedCatalog,
    toolCtx: PampaiToolContext,
    now: Long,
  ): SourceOutcome = loadRemoteTile(
    section = SECTION_WEATHER,
    catalog = catalog,
    domain = "meteo",
    rawToolName = "adesso",
    args = JsonObject(emptyMap()),
    toolCtx = toolCtx,
    now = now,
    openPrompt = PROMPT_WEATHER,
    accept = { it as? SmartCard.WeatherNow },
  )

  private suspend fun loadBus(
    catalog: MountedCatalog,
    toolCtx: PampaiToolContext,
    now: Long,
  ): SourceOutcome = loadRemoteTile(
    section = SECTION_BUS,
    catalog = catalog,
    domain = "bus",
    rawToolName = "prossimi_passaggi",
    args = buildJsonObject { put("quanti", 3) },
    toolCtx = toolCtx,
    now = now,
    openPrompt = PROMPT_BUS,
    accept = { it as? SmartCard.BusDepartures },
  )

  private suspend fun <T : SmartCard> loadRemoteTile(
    section: String,
    catalog: MountedCatalog,
    domain: String,
    rawToolName: String,
    args: JsonObject,
    toolCtx: PampaiToolContext,
    now: Long,
    openPrompt: String,
    accept: (SmartCard) -> T?,
  ): SourceOutcome {
    val set = catalog.rawSets.firstOrNull { it.catalog.domain == domain }
      ?: return SourceOutcome(section, null, failed = false)
    val tool = findReadOnlyTool(set, rawToolName)
      ?: return SourceOutcome(section, null, failed = false)
    return try {
      val output = withTimeoutOrNull(SOURCE_TIMEOUT_MILLIS) { tool.run(args, toolCtx) }
        ?: return SourceOutcome(section, null, failed = true)
      val result = output.result ?: return SourceOutcome(section, null, failed = true)
      if (result.outcome !in ACCEPTED_OUTCOMES || result.error != null) {
        return SourceOutcome(section, null, failed = true)
      }
      val rawCard = result.card?.validated() ?: return SourceOutcome(section, null, failed = false)
      val parsed = SmartCardCatalog.parse(rawCard, now)?.let(accept)
        ?: return SourceOutcome(section, null, failed = false)
      val tile = remoteTile(section, parsed, rawCard.open, set, openPrompt)
        // Mai dopo adesso: l'orologio dell'altra app puo' essere avanti.
        .copy(readAtMillis = result.freshness?.observedAtMillis?.takeIf { it > 0L }?.coerceAtMost(now))
      SourceOutcome(section, tile, failed = false)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      SourceOutcome(section, null, failed = true)
    }
  }

  private suspend fun loadCalendar(
    permissionGranted: Boolean,
    now: Long,
    today: LocalDate,
    currentZone: ZoneId,
  ): SourceOutcome {
    if (!permissionGranted) return SourceOutcome(SECTION_CALENDAR, null, failed = false)
    val localEnd = today.plusDays(1).atStartOfDay(currentZone).toInstant().toEpochMilli() - 1L
    val utcStart = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val utcEnd = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() - 1L
    val queryFrom = minOf(now, utcStart)
    val queryTo = maxOf(localEnd, utcEnd)
    return try {
      val rawEvents = withTimeoutOrNull(SOURCE_TIMEOUT_MILLIS) { calendarReader(context, queryFrom, queryTo) }
        ?: return SourceOutcome(SECTION_CALENDAR, null, failed = true)
      val upcoming = rawEvents.filter { event ->
        if (event.allDay) {
          val startDay = Instant.ofEpochMilli(event.begin).atZone(ZoneOffset.UTC).toLocalDate()
          val endDay = Instant.ofEpochMilli((event.end - 1L).coerceAtLeast(event.begin)).atZone(ZoneOffset.UTC).toLocalDate()
          today in startDay..endDay
        } else {
          event.end > now && Instant.ofEpochMilli(event.begin).atZone(currentZone).toLocalDate() <= today
        }
      }
      if (upcoming.isEmpty()) return SourceOutcome(SECTION_CALENDAR, null, failed = false)
      val rawCard = buildCalendarDayCard(today, upcoming, currentZone)
        ?: return SourceOutcome(SECTION_CALENDAR, null, failed = false)
      val parsed = SmartCardCatalog.parse(rawCard, now) as? SmartCard.CalendarDay
        ?: return SourceOutcome(SECTION_CALENDAR, null, failed = false)
      if (parsed.events.isEmpty()) return SourceOutcome(SECTION_CALENDAR, null, failed = false)
      SourceOutcome(
        section = SECTION_CALENDAR,
        tile = TodayTile(
          section = SECTION_CALENDAR,
          card = parsed,
          appPackage = null,
          appLabel = "Calendario",
          openPrompt = PROMPT_CALENDAR,
          openUri = null,
        ),
        failed = false,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      SourceOutcome(SECTION_CALENDAR, null, failed = true)
    }
  }

  private suspend fun loadSchool(
    catalog: MountedCatalog,
    toolCtx: PampaiToolContext,
    now: Long,
  ): SourceOutcome {
    val set = catalog.rawSets.firstOrNull { it.catalog.domain == "cv" }
      ?: return SourceOutcome(SECTION_SCHOOL, null, failed = false)
    val registroTool = findReadOnlyTool(set, "registro_dati")
      ?: return SourceOutcome(SECTION_SCHOOL, null, failed = false)

    return try {
      val fg = researchForeground.get()
      val turn = fg.captureTurn(SCHOOL_TURN_QUESTION, query = null, includeProfile = false)
      if (!turn.requiresPrivacyFence) return SourceOutcome(SECTION_SCHOOL, null, failed = false)

      withContext(turn) {
        val selected = try {
          fg.select(SCHOOL_TURN_QUESTION, null)
        } catch (_: ResearchUnavailable) {
          null
        }
        val authorizedRead = selected?.reads?.singleOrNull { r ->
          r.selection.packageName == set.catalog.packageName &&
            r.selection.authority == set.catalog.authority &&
            r.selection.domain == "cv" &&
            r.selection.area == "agenda" &&
            r.tool == "registro_dati"
        } ?: return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = false)

        val output = withTimeoutOrNull(SOURCE_TIMEOUT_MILLIS) { registroTool.run(authorizedRead.arguments, toolCtx) }
          ?: return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = true)
        if (!turn.privateTurn) return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = false)
        turn.check(refresh = false)
        val result = output.result ?: return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = true)
        if (result.outcome !in ACCEPTED_OUTCOMES || result.error != null) {
          val deniedByPolicy = result.outcome == ToolOutcome.ERROR && result.error?.code in PRIVACY_DENIAL_CODES
          return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = !deniedByPolicy)
        }
        val rawCard = result.card?.validated() ?: return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = false)
        val parsed = SmartCardCatalog.parse(rawCard, now) as? SmartCard.SchoolAgenda
          ?: return@withContext SourceOutcome(SECTION_SCHOOL, null, failed = false)
        val tile = remoteTile(SECTION_SCHOOL, parsed, rawCard.open, set, PROMPT_SCHOOL)
        SourceOutcome(SECTION_SCHOOL, tile, failed = false, schoolTurn = turn)
      }
    } catch (_: TurnPrivacyInvalidated) {
      // L'invalidazione di privacy e' una sottoclasse di CancellationException: si isola e fallisce chiuso.
      SourceOutcome(SECTION_SCHOOL, null, failed = false)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      SourceOutcome(SECTION_SCHOOL, null, failed = true)
    }
  }

  private suspend fun isTurnStillValid(turn: TurnPrivacy): Boolean = try {
    turn.check(refresh = false)
    true
  } catch (_: TurnPrivacyInvalidated) {
    false
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    false
  }

  private fun findReadOnlyTool(
    set: RemoteToolSet<PampaiToolContext>,
    rawName: String,
  ): RemoteTool<PampaiToolContext>? {
    val prefixed = "${set.catalog.domain}_$rawName"
    val tool = set.tools.firstOrNull {
      it.info.name == rawName || it.name == prefixed || it.name == rawName
    } ?: return null
    if (tool.isAction || tool.needsConfirmation || tool.longRunning) return null
    if (ProvaWrites.groupWrites(set.catalog, tool.info.group)) return null
    if (SourceBridgePolicy.actionFor("${set.catalog.domain}_${tool.info.name}", false)) return null
    return tool
  }

  private fun remoteTile(
    section: String,
    card: SmartCard,
    rawOpen: String?,
    set: RemoteToolSet<PampaiToolContext>,
    openPrompt: String,
  ): TodayTile {
    val pkg = set.catalog.packageName.takeIf(SafeSourceUri::isPackageName)
    val label = AnswerSources.clean(set.catalog.appLabel, AnswerSources.MAX_LABEL) ?: pkg ?: section
    val openUri = pkg?.let { SafeSourceUri.deepLink(rawOpen, it)?.toString() }
    return TodayTile(
      section = section,
      card = card,
      appPackage = pkg,
      appLabel = label,
      openPrompt = openPrompt,
      openUri = openUri,
    )
  }

  companion object {
    const val CACHE_TTL_MILLIS: Long = 300_000L
    const val SOURCE_TIMEOUT_MILLIS: Long = 2_500L

    private const val SECTION_WEATHER = "meteo"
    private const val SECTION_BUS = "trasporti"
    private const val SECTION_CALENDAR = "calendario"
    private const val SECTION_SCHOOL = "scuola"

    private const val PROMPT_WEATHER = "Com'è il meteo oggi?"
    private const val PROMPT_BUS = "Quando passa il prossimo autobus?"
    private const val PROMPT_CALENDAR = "Che impegni ho oggi?"
    private const val PROMPT_SCHOOL = "Che compiti ho per domani?"
    private const val SCHOOL_TURN_QUESTION = "che compiti ho per domani?"

    private val ACCEPTED_OUTCOMES = setOf(ToolOutcome.COMPLETED, ToolOutcome.PARTIAL)

    private val PRIVACY_DENIAL_CODES = setOf(
      "TURN_READ_CONTEXT_REQUIRED",
      "PERSONAL_SOURCE_INTENT_REQUIRED",
      "TURN_HAS_NO_PRIVATE_SCOPE",
      "SOURCE_SCOPE_REQUIRED_OR_AMBIGUOUS",
      "SOURCE_SCOPE_CHANGED_OR_EXCLUDED",
      "EXCLUDED",
      "SOURCE_REVOKED",
      "LOCAL_REVOKED",
      "AUTHORIZATION_CHANGED",
    )
  }
}
