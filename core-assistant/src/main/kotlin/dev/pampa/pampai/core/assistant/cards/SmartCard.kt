package dev.pampa.pampai.core.assistant.cards

/**
 * F12.pampai.7b · Un brano sintetico nella lista «In coda» di [SmartCard.MusicQueue].
 */
data class MusicTrackRef(
  val name: String,
  val artists: List<String>,
)

/**
 * F12.pampai.7b · Modello tipizzato di tutte le 25 viste [dev.antigravity.fluidengine.ai.tools.ToolCard] v1
 * supportate dall'engine. Nessuna dipendenza UI/Compose: vive in `:core-assistant`.
 */
sealed interface SmartCard {
  val domain: String
  val view: String
  val viewKey: String get() = "$domain/$view"

  // ── Meteo (`weather`) ──────────────────────────────────────────────────────

  data class WeatherNow(
    val place: String,
    val condition: String,
    val conditionCode: String,
    val temperatureC: Double,
    val observedAt: String,
    val feelsLikeC: Double? = null,
    val rainProbability: Int? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "now"
  }

  data class WeatherDay(
    val place: String,
    val date: String,
    val condition: String,
    val conditionCode: String? = null,
    val minC: Double? = null,
    val maxC: Double? = null,
    val rainProbability: Int? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "day"
  }

  data class WeatherWeek(
    val place: String,
    val days: List<Day>,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "week"

    data class Day(
      val date: String,
      val condition: String,
      val conditionCode: String,
      val minC: Double,
      val maxC: Double,
      val rainProbability: Int? = null,
    )
  }

  data class WeatherHours(
    val place: String,
    val hours: List<Hour>,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "hours"

    data class Hour(
      val time: String,
      val conditionCode: String,
      val temperatureC: Double,
      val rainProbability: Int? = null,
    )
  }

  data class WeatherAlert(
    val place: String,
    val event: String,
    val severity: String,
    val source: String,
    val from: String? = null,
    val to: String? = null,
    val area: String? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "alert"
  }

  data class WeatherWindow(
    val place: String,
    val activity: String,
    val date: String,
    val from: String,
    val to: String,
    val endDate: String? = null,
    val condition: String? = null,
    val conditionCode: String? = null,
    val temperatureC: Double? = null,
    val rainProbability: Int? = null,
    val note: String? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "window"
  }

  data class WeatherTrip(
    val legs: List<Leg>,
    val title: String? = null,
    val date: String? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "trip"

    data class Leg(
      val place: String,
      val time: String,
      val conditionCode: String,
      val condition: String? = null,
      val temperatureC: Double? = null,
      val rainProbability: Int? = null,
    )
  }

  data class WeatherNowcast(
    val place: String,
    val from: String,
    val stepMinutes: Int,
    val rainMmH: List<Double>,
    val summary: String? = null,
  ) : SmartCard {
    override val domain: String get() = "weather"
    override val view: String get() = "nowcast"
  }

  // ── Scuola (`school`) ──────────────────────────────────────────────────────

  data class SchoolGrade(
    val subject: String,
    val date: String,
    val valueLabel: String,
    val numericValue: Double? = null,
    val description: String? = null,
    val kind: String? = null,
    val countsInAverage: Boolean? = null,
  ) : SmartCard {
    override val domain: String get() = "school"
    override val view: String get() = "grade"
  }

  data class SchoolAverage(
    val subject: String,
    val average: Double,
    val period: String? = null,
    val gradesCount: Int? = null,
  ) : SmartCard {
    override val domain: String get() = "school"
    override val view: String get() = "average"
  }

  data class SchoolAgenda(
    val date: String,
    val items: List<Item>,
  ) : SmartCard {
    override val domain: String get() = "school"
    override val view: String get() = "agenda"

    data class Item(
      val title: String,
      val kind: String,
      val subject: String? = null,
      val time: String? = null,
    )
  }

  data class SchoolTimetable(
    val date: String,
    val lessons: List<Lesson>,
  ) : SmartCard {
    override val domain: String get() = "school"
    override val view: String get() = "timetable"

    data class Lesson(
      val time: String,
      val subject: String,
      val teacher: String? = null,
      val room: String? = null,
      val planned: Boolean? = null,
      val hour: Int? = null,
    )
  }

  data class SchoolNotice(
    val title: String,
    val date: String,
    val sender: String? = null,
    val hasAttachment: Boolean? = null,
    val read: Boolean? = null,
  ) : SmartCard {
    override val domain: String get() = "school"
    override val view: String get() = "notice"
  }

  // ── Trasporti (`bus`) ──────────────────────────────────────────────────────

  data class BusDepartures(
    val stopName: String,
    val departures: List<Departure>,
  ) : SmartCard {
    override val domain: String get() = "bus"
    override val view: String get() = "departures"

    data class Departure(
      val line: String,
      val destination: String,
      val minutes: Int,
      val source: String? = null,
      val lineColor: String? = null,
      val delayMinutes: Int? = null,
    )
  }

  // ── Calendario (`calendar`) ────────────────────────────────────────────────

  data class CalendarEvent(
    val title: String,
    val date: String,
    val time: String? = null,
    val endTime: String? = null,
    val endDate: String? = null,
    val place: String? = null,
    val id: String? = null,
  ) : SmartCard {
    override val domain: String get() = "calendar"
    override val view: String get() = "event"
  }

  data class CalendarDay(
    val date: String,
    val events: List<Event>,
  ) : SmartCard {
    override val domain: String get() = "calendar"
    override val view: String get() = "day"

    data class Event(
      val title: String,
      val time: String? = null,
      val endTime: String? = null,
      val place: String? = null,
    )
  }

  // ── Orologio (`clock`) ─────────────────────────────────────────────────────

  data class ClockAlarm(
    val date: String,
    val time: String,
    val label: String? = null,
    val repeatDays: List<String> = emptyList(),
  ) : SmartCard {
    override val domain: String get() = "clock"
    override val view: String get() = "alarm"
  }

  data class ClockTimer(
    val durationSeconds: Int,
    val label: String? = null,
    val endsAtMillis: Long? = null,
  ) : SmartCard {
    override val domain: String get() = "clock"
    override val view: String get() = "timer"
  }

  // ── Musica (`music`) ───────────────────────────────────────────────────────

  data class MusicTrack(
    val name: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
  ) : SmartCard {
    override val domain: String get() = "music"
    override val view: String get() = "track"
  }

  data class MusicQueue(
    val nowPlaying: MusicTrack,
    val next: List<MusicTrackRef>,
  ) : SmartCard {
    override val domain: String get() = "music"
    override val view: String get() = "queue"
  }

  data class MusicPlaylist(
    val name: String,
    val trackCount: Int,
    val owner: String? = null,
  ) : SmartCard {
    override val domain: String get() = "music"
    override val view: String get() = "playlist"
  }

  // ── Luoghi (`places`) ──────────────────────────────────────────────────────

  data class PlaceCard(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val region: String? = null,
  ) : SmartCard {
    override val domain: String get() = "places"
    override val view: String get() = "place"
  }

  // ── File, Store, Galleria (`file`, `store`, `gallery`) ─────────────────────

  data class FileConverted(
    val name: String,
    val format: String,
    val sizeBytes: Long? = null,
    val operationId: String? = null,
  ) : SmartCard {
    override val domain: String get() = "file"
    override val view: String get() = "converted"
  }

  data class StoreApp(
    val name: String,
    val packageName: String,
    val version: String,
    val channel: String? = null,
    val state: String? = null,
    val progress: Double? = null,
    val status: String? = null,
  ) : SmartCard {
    override val domain: String get() = "store"
    override val view: String get() = "app"
  }

  data class GalleryMedia(
    val name: String,
    val kind: String,
    val takenAt: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val place: String? = null,
    val album: String? = null,
    val favorite: Boolean? = null,
    val sizeBytes: Long? = null,
  ) : SmartCard {
    override val domain: String get() = "gallery"
    override val view: String get() = "media"
  }
}
