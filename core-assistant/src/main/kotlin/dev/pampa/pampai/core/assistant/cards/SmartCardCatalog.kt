package dev.pampa.pampai.core.assistant.cards

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * F12.pampai.7b · Catalogo di parsing fail-closed per tutte le 25 viste [ToolCard] v1 dell'engine.
 *
 * Ogni scheda passa prima da [ToolCard.validated], poi tutti i testi vengono ripuliti con [AnswerSources.clean]
 * rispettando le lunghezze massime di contratto, tutti i numeri verificati finiti e nei limiti, e qualunque campo
 * rotto o sconosciuto fallisce chiuso restituendo `null`.
 */
object SmartCardCatalog {

  private const val MAX_SIZE_BYTES = 9_007_199_254_740_991L
  private const val MAX_DURATION_MS = 86_400_000L
  private const val MAX_NOWCAST_SPAN_MINUTES = 180L

  private val CONDITION_CODES = setOf(
    "clear", "partly_cloudy", "cloudy", "fog", "drizzle", "rain", "heavy_rain",
    "snow", "sleet", "thunderstorm", "wind",
  )
  private val SEVERITIES = setOf("minor", "moderate", "severe", "extreme")
  private val GRADE_KINDS = setOf("written", "oral", "practical", "other")
  private val AGENDA_KINDS = setOf("homework", "test", "event", "other")
  private val BUS_SOURCES = setOf("live", "estimated", "scheduled")
  private val WEEKDAYS = setOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
  private val STORE_CHANNELS = setOf("stable", "beta")
  private val STORE_STATUSES = setOf("installed", "update_available", "downloading", "installing", "failed", "not_installed")
  private val GALLERY_KINDS = setOf("photo", "video")

  private val parsers: Map<Pair<String, String>, (JsonObject, Long) -> SmartCard?> = linkedMapOf(
    ("weather" to "day") to { f, _ -> parseWeatherDay(f) },
    ("weather" to "week") to { f, _ -> parseWeatherWeek(f) },
    ("weather" to "now") to { f, _ -> parseWeatherNow(f) },
    ("weather" to "hours") to { f, _ -> parseWeatherHours(f) },
    ("weather" to "alert") to { f, _ -> parseWeatherAlert(f) },
    ("weather" to "window") to { f, _ -> parseWeatherWindow(f) },
    ("weather" to "trip") to { f, _ -> parseWeatherTrip(f) },
    ("weather" to "nowcast") to { f, _ -> parseWeatherNowcast(f) },
    ("school" to "grade") to { f, _ -> parseSchoolGrade(f) },
    ("school" to "average") to { f, _ -> parseSchoolAverage(f) },
    ("school" to "agenda") to { f, _ -> parseSchoolAgenda(f) },
    ("school" to "timetable") to { f, _ -> parseSchoolTimetable(f) },
    ("school" to "notice") to { f, _ -> parseSchoolNotice(f) },
    ("bus" to "departures") to { f, _ -> parseBusDepartures(f) },
    ("calendar" to "event") to { f, _ -> parseCalendarEvent(f) },
    ("calendar" to "day") to { f, _ -> parseCalendarDay(f) },
    ("clock" to "alarm") to { f, _ -> parseClockAlarm(f) },
    ("clock" to "timer") to { f, ref -> parseClockTimer(f, ref) },
    ("music" to "track") to { f, _ -> parseMusicTrack(f) },
    ("music" to "queue") to { f, _ -> parseMusicQueue(f) },
    ("music" to "playlist") to { f, _ -> parseMusicPlaylist(f) },
    ("places" to "place") to { f, _ -> parsePlace(f) },
    ("file" to "converted") to { f, _ -> parseFileConverted(f) },
    ("store" to "app") to { f, _ -> parseStoreApp(f) },
    ("gallery" to "media") to { f, _ -> parseGalleryMedia(f) },
  )

  /** Tutte le viste `<domain>/<view>` supportate dal catalogo, derivate direttamente dalla tabella dei parser. */
  val supportedViews: Set<String> = parsers.keys.mapTo(LinkedHashSet(parsers.size)) { "${it.first}/${it.second}" }

  /**
   * Valida [card] tramite [ToolCard.validated] e la converte nel modello tipizzato [SmartCard].
   * [referenceTimeMillis] serve a calcolare in modo deterministico [SmartCard.ClockTimer.endsAtMillis].
   * Restituisce `null` su qualunque anomalia (fail-closed).
   */
  fun parse(card: ToolCard, referenceTimeMillis: Long = 0L): SmartCard? {
    val valid = card.validated() ?: return null
    val parser = parsers[valid.domain to valid.view] ?: return null
    return parser(valid.fields, referenceTimeMillis)
  }

  // ── Meteo ──────────────────────────────────────────────────────────────────

  private fun parseWeatherNow(f: JsonObject): SmartCard.WeatherNow? {
    val place = f.reqText("place", 120) ?: return null
    val condition = f.reqText("condition", 80) ?: return null
    val conditionCode = f.reqEnum("conditionCode", CONDITION_CODES) ?: return null
    val temperatureC = f.reqDouble("temperatureC", -100.0, 70.0) ?: return null
    val observedAt = f.reqText("observedAt", 5) ?: return null
    val feelsLikeC = if ("feelsLikeC" in f) f.reqDouble("feelsLikeC", -100.0, 70.0) ?: return null else null
    val rainProbability = if ("rainProbability" in f) f.reqInt("rainProbability", 0..100) ?: return null else null
    return SmartCard.WeatherNow(place, condition, conditionCode, temperatureC, observedAt, feelsLikeC, rainProbability)
  }

  private fun parseWeatherDay(f: JsonObject): SmartCard.WeatherDay? {
    val place = f.reqText("place", 120) ?: return null
    val date = f.reqText("date", 10) ?: return null
    val condition = f.reqText("condition", 80) ?: return null
    val conditionCode = if ("conditionCode" in f) f.reqEnum("conditionCode", CONDITION_CODES) ?: return null else null
    val minC = if ("minC" in f) f.reqDouble("minC", -100.0, 70.0) ?: return null else null
    val maxC = if ("maxC" in f) f.reqDouble("maxC", -100.0, 70.0) ?: return null else null
    if (minC != null && maxC != null && minC > maxC) return null
    val rainProbability = if ("rainProbability" in f) f.reqInt("rainProbability", 0..100) ?: return null else null
    return SmartCard.WeatherDay(place, date, condition, conditionCode, minC, maxC, rainProbability)
  }

  private fun parseWeatherWeek(f: JsonObject): SmartCard.WeatherWeek? {
    val place = f.reqText("place", 120) ?: return null
    val rawDays = f.reqArray("days", 2..10) ?: return null
    val days = ArrayList<SmartCard.WeatherWeek.Day>(rawDays.size)
    for (el in rawDays) {
      val d = el as? JsonObject ?: return null
      val date = d.reqText("date", 10) ?: return null
      val condition = d.reqText("condition", 80) ?: return null
      val conditionCode = d.reqEnum("conditionCode", CONDITION_CODES) ?: return null
      val minC = d.reqDouble("minC", -100.0, 70.0) ?: return null
      val maxC = d.reqDouble("maxC", -100.0, 70.0) ?: return null
      if (minC > maxC) return null
      val rainProbability = if ("rainProbability" in d) d.reqInt("rainProbability", 0..100) ?: return null else null
      days += SmartCard.WeatherWeek.Day(date, condition, conditionCode, minC, maxC, rainProbability)
    }
    return SmartCard.WeatherWeek(place, days)
  }

  private fun parseWeatherHours(f: JsonObject): SmartCard.WeatherHours? {
    val place = f.reqText("place", 120) ?: return null
    val rawHours = f.reqArray("hours", 2..24) ?: return null
    val hours = ArrayList<SmartCard.WeatherHours.Hour>(rawHours.size)
    for (el in rawHours) {
      val h = el as? JsonObject ?: return null
      val time = h.reqText("time", 5) ?: return null
      val conditionCode = h.reqEnum("conditionCode", CONDITION_CODES) ?: return null
      val temperatureC = h.reqDouble("temperatureC", -100.0, 70.0) ?: return null
      val rainProbability = if ("rainProbability" in h) h.reqInt("rainProbability", 0..100) ?: return null else null
      hours += SmartCard.WeatherHours.Hour(time, conditionCode, temperatureC, rainProbability)
    }
    return SmartCard.WeatherHours(place, hours)
  }

  private fun parseWeatherAlert(f: JsonObject): SmartCard.WeatherAlert? {
    val place = f.reqText("place", 120) ?: return null
    val event = f.reqText("event", 160) ?: return null
    val severity = f.reqEnum("severity", SEVERITIES) ?: return null
    val source = f.reqText("source", 120) ?: return null
    val from = f.optText("from", 35) { return null }
    val to = f.optText("to", 35) { return null }
    val area = f.optText("area", 160) { return null }
    return SmartCard.WeatherAlert(place, event, severity, source, from, to, area)
  }

  private fun parseWeatherWindow(f: JsonObject): SmartCard.WeatherWindow? {
    val place = f.reqText("place", 120) ?: return null
    val activity = f.reqText("activity", 80) ?: return null
    val date = f.reqText("date", 10) ?: return null
    val from = f.reqText("from", 5) ?: return null
    val to = f.reqText("to", 5) ?: return null
    val endDate = f.optText("endDate", 10) { return null }
    val effectiveEnd = endDate ?: date
    if (!(effectiveEnd > date || (effectiveEnd == date && from < to))) return null
    val condition = f.optText("condition", 80) { return null }
    val conditionCode = if ("conditionCode" in f) f.reqEnum("conditionCode", CONDITION_CODES) ?: return null else null
    val temperatureC = if ("temperatureC" in f) f.reqDouble("temperatureC", -100.0, 70.0) ?: return null else null
    val rainProbability = if ("rainProbability" in f) f.reqInt("rainProbability", 0..100) ?: return null else null
    val note = f.optText("note", 160) { return null }
    return SmartCard.WeatherWindow(place, activity, date, from, to, endDate, condition, conditionCode, temperatureC, rainProbability, note)
  }

  private fun parseWeatherTrip(f: JsonObject): SmartCard.WeatherTrip? {
    val rawLegs = f.reqArray("legs", 2..12) ?: return null
    val legs = ArrayList<SmartCard.WeatherTrip.Leg>(rawLegs.size)
    for (el in rawLegs) {
      val l = el as? JsonObject ?: return null
      val place = l.reqText("place", 120) ?: return null
      val time = l.reqText("time", 5) ?: return null
      val conditionCode = l.reqEnum("conditionCode", CONDITION_CODES) ?: return null
      val condition = l.optText("condition", 80) { return null }
      val temperatureC = if ("temperatureC" in l) l.reqDouble("temperatureC", -100.0, 70.0) ?: return null else null
      val rainProbability = if ("rainProbability" in l) l.reqInt("rainProbability", 0..100) ?: return null else null
      legs += SmartCard.WeatherTrip.Leg(place, time, conditionCode, condition, temperatureC, rainProbability)
    }
    val title = f.optText("title", 120) { return null }
    val date = f.optText("date", 10) { return null }
    return SmartCard.WeatherTrip(legs, title, date)
  }

  private fun parseWeatherNowcast(f: JsonObject): SmartCard.WeatherNowcast? {
    val place = f.reqText("place", 120) ?: return null
    val from = f.reqText("from", 5) ?: return null
    val stepMinutes = f.reqInt("stepMinutes", 1..15) ?: return null
    val rawRain = f.reqArray("rainMmH", 2..180) ?: return null
    if (stepMinutes.toLong() * (rawRain.size - 1) > MAX_NOWCAST_SPAN_MINUTES) return null
    val rainMmH = ArrayList<Double>(rawRain.size)
    for (el in rawRain) {
      val v = (el as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it in 0.0..500.0 } ?: return null
      rainMmH += v
    }
    val summary = f.optText("summary", 160) { return null }
    return SmartCard.WeatherNowcast(place, from, stepMinutes, rainMmH, summary)
  }

  // ── Scuola ─────────────────────────────────────────────────────────────────

  private fun parseSchoolGrade(f: JsonObject): SmartCard.SchoolGrade? {
    val subject = f.reqText("subject", 120) ?: return null
    val date = f.reqText("date", 10) ?: return null
    val valueLabel = f.reqText("valueLabel", 24) ?: return null
    val numericValue = if ("numericValue" in f) f.reqDouble("numericValue", 0.0, 10.0) ?: return null else null
    val description = f.optText("description", 240) { return null }
    val kind = if ("kind" in f) f.reqEnum("kind", GRADE_KINDS) ?: return null else null
    val countsInAverage = if ("countsInAverage" in f) f.reqBool("countsInAverage") ?: return null else null
    return SmartCard.SchoolGrade(subject, date, valueLabel, numericValue, description, kind, countsInAverage)
  }

  private fun parseSchoolAverage(f: JsonObject): SmartCard.SchoolAverage? {
    val subject = f.reqText("subject", 120) ?: return null
    val average = f.reqDouble("average", 0.0, 10.0) ?: return null
    val period = f.optText("period", 60) { return null }
    val gradesCount = if ("gradesCount" in f) f.reqInt("gradesCount", 0..20_000) ?: return null else null
    return SmartCard.SchoolAverage(subject, average, period, gradesCount)
  }

  private fun parseSchoolAgenda(f: JsonObject): SmartCard.SchoolAgenda? {
    val date = f.reqText("date", 10) ?: return null
    val rawItems = f.reqArray("items", 1..12) ?: return null
    val items = ArrayList<SmartCard.SchoolAgenda.Item>(rawItems.size)
    for (el in rawItems) {
      val item = el as? JsonObject ?: return null
      val title = item.reqText("title", 160) ?: return null
      val kind = item.reqEnum("kind", AGENDA_KINDS) ?: return null
      val subject = item.optText("subject", 120) { return null }
      val time = item.optText("time", 5) { return null }
      items += SmartCard.SchoolAgenda.Item(title, kind, subject, time)
    }
    return SmartCard.SchoolAgenda(date, items)
  }

  private fun parseSchoolTimetable(f: JsonObject): SmartCard.SchoolTimetable? {
    val date = f.reqText("date", 10) ?: return null
    val rawLessons = f.reqArray("lessons", 1..10) ?: return null
    val lessons = ArrayList<SmartCard.SchoolTimetable.Lesson>(rawLessons.size)
    var prevTime: String? = null
    for (el in rawLessons) {
      val l = el as? JsonObject ?: return null
      val time = l.reqText("time", 5) ?: return null
      if (prevTime != null && time < prevTime) return null
      prevTime = time
      val subject = l.reqText("subject", 120) ?: return null
      val teacher = l.optText("teacher", 120) { return null }
      val room = l.optText("room", 80) { return null }
      val planned = if ("planned" in l) l.reqBool("planned") ?: return null else null
      val hour = if ("hour" in l) l.reqInt("hour", 1..12) ?: return null else null
      lessons += SmartCard.SchoolTimetable.Lesson(time, subject, teacher, room, planned, hour)
    }
    return SmartCard.SchoolTimetable(date, lessons)
  }

  private fun parseSchoolNotice(f: JsonObject): SmartCard.SchoolNotice? {
    val title = f.reqText("title", 240) ?: return null
    val date = f.reqText("date", 10) ?: return null
    val sender = f.optText("sender", 120) { return null }
    val hasAttachment = if ("hasAttachment" in f) f.reqBool("hasAttachment") ?: return null else null
    val read = if ("read" in f) f.reqBool("read") ?: return null else null
    return SmartCard.SchoolNotice(title, date, sender, hasAttachment, read)
  }

  // ── Trasporti ──────────────────────────────────────────────────────────────

  private fun parseBusDepartures(f: JsonObject): SmartCard.BusDepartures? {
    val stopName = f.reqText("stopName", 120) ?: return null
    val rawDepartures = f.reqArray("departures", 1..8) ?: return null
    val departures = ArrayList<SmartCard.BusDepartures.Departure>(rawDepartures.size)
    for (el in rawDepartures) {
      val d = el as? JsonObject ?: return null
      val line = d.reqText("line", 24) ?: return null
      val destination = d.reqText("destination", 120) ?: return null
      val minutes = d.reqInt("minutes", 0..180) ?: return null
      val source = if ("source" in d) d.reqEnum("source", BUS_SOURCES) ?: return null else null
      val lineColor = d.optText("lineColor", 7) { return null }
      val delayMinutes = if ("delayMinutes" in d) d.reqInt("delayMinutes", -1_440..1_440) ?: return null else null
      departures += SmartCard.BusDepartures.Departure(line, destination, minutes, source, lineColor, delayMinutes)
    }
    return SmartCard.BusDepartures(stopName, departures)
  }

  // ── Calendario ─────────────────────────────────────────────────────────────

  private fun parseCalendarEvent(f: JsonObject): SmartCard.CalendarEvent? {
    val title = f.reqText("title", 160) ?: return null
    val date = f.reqText("date", 10) ?: return null
    val time = f.optText("time", 5) { return null }
    val endTime = f.optText("endTime", 5) { return null }
    val endDate = f.optText("endDate", 10) { return null }
    val place = f.optText("place", 160) { return null }
    val id = f.optText("id", 120) { return null }
    return SmartCard.CalendarEvent(title, date, time, endTime, endDate, place, id)
  }

  private fun parseCalendarDay(f: JsonObject): SmartCard.CalendarDay? {
    val date = f.reqText("date", 10) ?: return null
    val rawEvents = f.reqArray("events", 0..12) ?: return null
    val events = ArrayList<SmartCard.CalendarDay.Event>(rawEvents.size)
    for (el in rawEvents) {
      val e = el as? JsonObject ?: return null
      val title = e.reqText("title", 160) ?: return null
      val time = e.optText("time", 5) { return null }
      val endTime = e.optText("endTime", 5) { return null }
      val place = e.optText("place", 160) { return null }
      events += SmartCard.CalendarDay.Event(title, time, endTime, place)
    }
    return SmartCard.CalendarDay(date, events)
  }

  // ── Orologio ───────────────────────────────────────────────────────────────

  private fun parseClockAlarm(f: JsonObject): SmartCard.ClockAlarm? {
    val date = f.reqText("date", 10) ?: return null
    val time = f.reqText("time", 5) ?: return null
    val label = f.optText("label", 120) { return null }
    val repeatDays = if ("repeatDays" in f) {
      val rawDays = f.reqArray("repeatDays", 1..7) ?: return null
      val days = ArrayList<String>(rawDays.size)
      for (el in rawDays) {
        val day = (el as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in WEEKDAYS } ?: return null
        days += day
      }
      if (days.toSet().size != days.size) return null
      days
    } else {
      emptyList()
    }
    return SmartCard.ClockAlarm(date, time, label, repeatDays)
  }

  private fun parseClockTimer(f: JsonObject, referenceTimeMillis: Long): SmartCard.ClockTimer? {
    val durationSeconds = f.reqInt("durationSeconds", 1..86_400) ?: return null
    val label = f.optText("label", 120) { return null }
    val durationMillis = durationSeconds.toLong() * 1_000L
    val endsAtMillis = if (referenceTimeMillis > 0L && referenceTimeMillis <= Long.MAX_VALUE - durationMillis) {
      referenceTimeMillis + durationMillis
    } else {
      null
    }
    return SmartCard.ClockTimer(durationSeconds, label, endsAtMillis)
  }

  // ── Musica ─────────────────────────────────────────────────────────────────

  private fun parseMusicTrack(f: JsonObject): SmartCard.MusicTrack? {
    val name = f.reqText("name", 160) ?: return null
    val artists = parseArtists(f) ?: return null
    val album = f.optText("album", 160) { return null }
    val durationMs = if ("durationMs" in f) f.reqLong("durationMs", 1L..MAX_DURATION_MS) ?: return null else null
    val artworkUrl = if ("artworkUrl" in f) {
      (f["artworkUrl"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?.let { SafeSourceUri.web(it)?.toString() } ?: return null
    } else {
      null
    }
    return SmartCard.MusicTrack(name, artists, album, durationMs, artworkUrl)
  }

  private fun parseMusicQueue(f: JsonObject): SmartCard.MusicQueue? {
    val rawNow = f["nowPlaying"] as? JsonObject ?: return null
    val nowPlaying = parseMusicTrack(rawNow) ?: return null
    val rawNext = f.reqArray("next", 0..8) ?: return null
    val next = ArrayList<MusicTrackRef>(rawNext.size)
    for (el in rawNext) {
      val item = el as? JsonObject ?: return null
      val name = item.reqText("name", 160) ?: return null
      val artists = parseArtists(item) ?: return null
      next += MusicTrackRef(name, artists)
    }
    return SmartCard.MusicQueue(nowPlaying, next)
  }

  private fun parseMusicPlaylist(f: JsonObject): SmartCard.MusicPlaylist? {
    val name = f.reqText("name", 160) ?: return null
    val trackCount = f.reqInt("trackCount", 0..Int.MAX_VALUE) ?: return null
    val owner = f.optText("owner", 120) { return null }
    return SmartCard.MusicPlaylist(name, trackCount, owner)
  }

  private fun parseArtists(f: JsonObject): List<String>? {
    val raw = f.reqArray("artists", 1..8) ?: return null
    val out = ArrayList<String>(raw.size)
    for (el in raw) {
      val artist = (el as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { AnswerSources.clean(it, 120) } ?: return null
      out += artist
    }
    return out
  }

  // ── Luoghi, File, Store, Galleria ──────────────────────────────────────────

  private fun parsePlace(f: JsonObject): SmartCard.PlaceCard? {
    val name = f.reqText("name", 120) ?: return null
    val lat = f.reqDouble("latitude", -90.0, 90.0) ?: return null
    val lon = f.reqDouble("longitude", -180.0, 180.0) ?: return null
    if (!SafeSourceUri.validCoordinates(lat, lon)) return null
    val region = f.optText("region", 120) { return null }
    return SmartCard.PlaceCard(name, lat, lon, region)
  }

  private fun parseFileConverted(f: JsonObject): SmartCard.FileConverted? {
    val name = f.reqText("name", 255) ?: return null
    val format = f.reqText("format", 40) ?: return null
    val sizeBytes = if ("sizeBytes" in f) f.reqLong("sizeBytes", 0L..MAX_SIZE_BYTES) ?: return null else null
    val operationId = f.optText("operationId", 120) { return null }
    return SmartCard.FileConverted(name, format, sizeBytes, operationId)
  }

  private fun parseStoreApp(f: JsonObject): SmartCard.StoreApp? {
    val name = f.reqText("name", 120) ?: return null
    val packageName = f.reqText("packageName", 255)?.takeIf(SafeSourceUri::isPackageName) ?: return null
    val version = f.reqText("version", 64) ?: return null
    val channel = if ("channel" in f) f.reqEnum("channel", STORE_CHANNELS) ?: return null else null
    val state = f.optText("state", 120) { return null }
    val progress = if ("progress" in f) f.reqDouble("progress", 0.0, 100.0) ?: return null else null
    val status = if ("status" in f) f.reqEnum("status", STORE_STATUSES) ?: return null else null
    return SmartCard.StoreApp(name, packageName, version, channel, state, progress, status)
  }

  private fun parseGalleryMedia(f: JsonObject): SmartCard.GalleryMedia? {
    val name = f.reqText("name", 255) ?: return null
    val kind = f.reqEnum("kind", GALLERY_KINDS) ?: return null
    val takenAt = f.optText("takenAt", 35) { return null }
    val width = if ("width" in f) f.reqInt("width", 1..100_000) ?: return null else null
    val height = if ("height" in f) f.reqInt("height", 1..100_000) ?: return null else null
    val durationMs = if ("durationMs" in f) f.reqLong("durationMs", 1L..MAX_DURATION_MS) ?: return null else null
    if (durationMs != null && kind != "video") return null
    val place = f.optText("place", 120) { return null }
    val album = f.optText("album", 160) { return null }
    val favorite = if ("favorite" in f) f.reqBool("favorite") ?: return null else null
    val sizeBytes = if ("sizeBytes" in f) f.reqLong("sizeBytes", 0L..MAX_SIZE_BYTES) ?: return null else null
    return SmartCard.GalleryMedia(name, kind, takenAt, width, height, durationMs, place, album, favorite, sizeBytes)
  }

  // ── Estrazione sicura dei campi JSON ───────────────────────────────────────

  private fun JsonObject.reqText(key: String, max: Int): String? {
    val raw = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    return AnswerSources.clean(raw, max)
  }

  private inline fun JsonObject.optText(key: String, max: Int, onInvalid: () -> Nothing): String? {
    if (key !in this) return null
    return reqText(key, max) ?: onInvalid()
  }

  private fun JsonObject.reqEnum(key: String, allowed: Set<String>): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in allowed }

  private fun JsonObject.reqDouble(key: String, min: Double, max: Double): Double? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it in min..max }

  private fun JsonObject.reqLong(key: String, range: LongRange): Long? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it in range }

  private fun JsonObject.reqInt(key: String, range: IntRange): Int? =
    reqLong(key, range.first.toLong()..range.last.toLong())?.toInt()

  private fun JsonObject.reqBool(key: String): Boolean? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

  private fun JsonObject.reqArray(key: String, sizeRange: IntRange): JsonArray? =
    (get(key) as? JsonArray)?.takeIf { it.size in sizeRange }
}
