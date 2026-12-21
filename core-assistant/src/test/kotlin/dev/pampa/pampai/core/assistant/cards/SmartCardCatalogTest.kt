package dev.pampa.pampai.core.assistant.cards

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolEntityRef
import dev.antigravity.fluidengine.ai.tools.ToolOperationRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.7b (Tappa 1) · Parita' completa con `ToolCard.supportedCapabilities.views` (tutte le 25 viste),
 * parsing fail-closed, calcolo deterministico di `ClockTimer.endsAtMillis`, e regola della scheda unica
 * in `SmartCardSelector` (priorita', deduplica `places/place`, isolamento `locked`/`external`, `openUri` verificato).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmartCardCatalogTest {

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

  private fun receipt(
    toolName: String,
    card: ToolCard?,
    outcome: ToolOutcome = ToolOutcome.COMPLETED,
    isWrite: Boolean = false,
    settled: Boolean = true,
    createdAtMillis: Long = 1_700_000_000_000L,
    updatedAtMillis: Long = 1_700_000_005_000L,
    entities: List<ToolEntityRef> = emptyList(),
    sources: List<ToolSourceRef> = emptyList(),
    operation: ToolOperationRef? = null,
  ): ToolReceipt = ToolReceipt(
    operationId = "op-$toolName-${System.nanoTime()}",
    toolName = toolName,
    text = "esito di prova",
    result = ToolResultDetails(outcome = outcome, entities = entities, operation = operation, sources = sources, card = card),
    updatedAtMillis = updatedAtMillis,
    isWrite = isWrite,
    settled = settled,
    createdAtMillis = createdAtMillis,
  )

  private fun all25Fixtures(): Map<String, ToolCard> = linkedMapOf(
    "weather/now" to ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Poco nuvoloso","conditionCode":"partly_cloudy","temperatureC":21.5,"observedAt":"09:30","feelsLikeC":20.0,"rainProbability":15}"""),
      open = "fluidweather://open/home?placeId=gps",
    ),
    "weather/day" to ToolCard(
      "weather", "day", 1,
      obj("""{"place":"Firenze","date":"2026-12-22","condition":"Pioggia leggera","conditionCode":"drizzle","minC":7.5,"maxC":14.0,"rainProbability":60}"""),
      open = "fluidweather://open/daily?placeId=12",
    ),
    "weather/week" to ToolCard(
      "weather", "week", 1,
      obj("""{"place":"Firenze","days":[{"date":"2026-12-22","condition":"Sole","conditionCode":"clear","minC":5,"maxC":13,"rainProbability":5},{"date":"2026-12-23","condition":"Nuvoloso","conditionCode":"cloudy","minC":6,"maxC":12}]}"""),
      open = "fluidweather://open/daily",
    ),
    "weather/hours" to ToolCard(
      "weather", "hours", 1,
      obj("""{"place":"Firenze","hours":[{"time":"10:00","conditionCode":"clear","temperatureC":11.0,"rainProbability":0},{"time":"11:00","conditionCode":"partly_cloudy","temperatureC":12.5,"rainProbability":10}]}"""),
      open = "fluidweather://open/hourly",
    ),
    "weather/alert" to ToolCard(
      "weather", "alert", 1,
      obj("""{"place":"Firenze","event":"Temporali forti","severity":"severe","source":"Protezione Civile","from":"2026-12-22T14:00:00+01:00","to":"2026-12-22T20:00:00+01:00","area":"Valdarno"}"""),
      open = "fluidweather://open/home",
    ),
    "weather/window" to ToolCard(
      "weather", "window", 1,
      obj("""{"place":"Firenze","activity":"Corsa","date":"2026-12-22","from":"16:00","to":"18:30","condition":"Sereno","conditionCode":"clear","temperatureC":13.0,"rainProbability":5,"note":"Vento debole"}"""),
    ),
    "weather/trip" to ToolCard(
      "weather", "trip", 1,
      obj("""{"title":"Firenze - Bologna","date":"2026-12-22","legs":[{"place":"Firenze","time":"08:00","conditionCode":"cloudy","condition":"Nuvoloso","temperatureC":8},{"place":"Bologna","time":"09:30","conditionCode":"rain","condition":"Pioggia","temperatureC":6,"rainProbability":80}]}"""),
    ),
    "weather/nowcast" to ToolCard(
      "weather", "nowcast", 1,
      obj("""{"place":"Firenze","from":"15:00","stepMinutes":5,"rainMmH":[0.0,0.4,1.8,0.2],"summary":"Pioggia breve fra 10 minuti"}"""),
      open = "fluidweather://open/nowcast",
    ),
    "school/grade" to ToolCard(
      "school", "grade", 1,
      obj("""{"subject":"Matematica","date":"2026-12-18","valueLabel":"8+","numericValue":8.25,"description":"Verifica di analisi","kind":"written","countsInAverage":true}"""),
    ),
    "school/average" to ToolCard(
      "school", "average", 1,
      obj("""{"subject":"Matematica","average":7.85,"period":"Primo quadrimestre","gradesCount":5}"""),
    ),
    "school/agenda" to ToolCard(
      "school", "agenda", 1,
      obj("""{"date":"2026-12-22","items":[{"title":"Esercizi pag. 42","kind":"homework","subject":"Matematica","time":"08:15"},{"title":"Interrogazione","kind":"test","subject":"Storia"}]}"""),
    ),
    "school/timetable" to ToolCard(
      "school", "timetable", 1,
      obj("""{"date":"2026-12-22","lessons":[{"time":"08:15","subject":"Italiano","teacher":"Prof. Rossi","room":"2B","planned":true,"hour":1},{"time":"09:15","subject":"Fisica","hour":2}]}"""),
    ),
    "school/notice" to ToolCard(
      "school", "notice", 1,
      obj("""{"title":"Assemblea di istituto","date":"2026-12-20","sender":"Dirigenza","hasAttachment":true,"read":false}"""),
    ),
    "bus/departures" to ToolCard(
      "bus", "departures", 1,
      obj("""{"stopName":"Stazione SMN","departures":[{"line":"23","destination":"Sorgane","minutes":4,"source":"live","lineColor":"#1565C0","delayMinutes":2},{"line":"14","destination":"Careggi","minutes":9,"source":"scheduled"}]}"""),
      open = "fluidtransit://stop/a1b2c3d4",
    ),
    "calendar/event" to ToolCard(
      "calendar", "event", 1,
      obj("""{"title":"Visita dentista","date":"2026-12-22","time":"15:00","endTime":"16:00","place":"Via di prova 10","id":"42"}"""),
    ),
    "calendar/day" to ToolCard(
      "calendar", "day", 1,
      obj("""{"date":"2026-12-22","events":[{"title":"Riunione","time":"10:00","endTime":"11:00","place":"Studio"},{"title":"Compleanno"}]}"""),
    ),
    "clock/alarm" to ToolCard(
      "clock", "alarm", 1,
      obj("""{"date":"2026-12-22","time":"07:00","label":"Scuola","repeatDays":["monday","tuesday","wednesday","thursday","friday"]}"""),
    ),
    "clock/timer" to ToolCard(
      "clock", "timer", 1,
      obj("""{"durationSeconds":600,"label":"Pasta"}"""),
    ),
    "music/track" to ToolCard(
      "music", "track", 1,
      obj("""{"name":"Time","artists":["Pink Floyd"],"album":"The Dark Side of the Moon","durationMs":413000,"artworkUrl":"https://i.scdn.co/image/ab67616d0000b2730000000000000000"}"""),
    ),
    "music/queue" to ToolCard(
      "music", "queue", 1,
      obj("""{"nowPlaying":{"name":"Time","artists":["Pink Floyd"],"durationMs":413000},"next":[{"name":"Money","artists":["Pink Floyd"]},{"name":"Us and Them","artists":["Pink Floyd"]}]}"""),
    ),
    "music/playlist" to ToolCard(
      "music", "playlist", 1,
      obj("""{"name":"Palestra di prova","trackCount":24,"owner":"Utente di prova"}"""),
    ),
    "places/place" to ToolCard(
      "places", "place", 1,
      obj("""{"name":"Piazza della Signoria","latitude":43.7696,"longitude":11.2558,"region":"Toscana"}"""),
    ),
    "file/converted" to ToolCard(
      "file", "converted", 1,
      obj("""{"name":"relazione_prova.pdf","format":"PDF","sizeBytes":245760,"operationId":"conv-77"}"""),
    ),
    "store/app" to ToolCard(
      "store", "app", 1,
      obj("""{"name":"Fluid Weather","packageName":"dev.pampa.fluidweather","version":"2.4.0","channel":"stable","state":"Aggiornamento pronto","progress":65.5,"status":"downloading"}"""),
    ),
    "gallery/media" to ToolCard(
      "gallery", "media", 1,
      obj("""{"name":"tramonto_prova.mp4","kind":"video","takenAt":"2026-12-20T17:45:00+01:00","width":1920,"height":1080,"durationMs":18500,"place":"Firenze","album":"Vacanze","favorite":true,"sizeBytes":12500000}"""),
      open = "mycloudgallery://media/tramonto_prova.mp4",
    ),
  )

  @Test
  fun catalogMatchesAllEngineSupportedViews100Percent() {
    val engineViews = ToolCard.supportedCapabilities.views
    assertEquals(25, engineViews.size)
    assertEquals(engineViews, SmartCardCatalog.supportedViews)
    val fixtures = all25Fixtures()
    assertEquals(engineViews, fixtures.keys)
    fixtures.forEach { (key, card) ->
      assertNotNull("fixture $key deve superare ToolCard.validated()", card.validated())
      val parsed = SmartCardCatalog.parse(card, referenceTimeMillis = 1_700_000_000_000L)
      assertNotNull("SmartCardCatalog.parse deve riconoscere $key", parsed)
      assertEquals(key, parsed!!.viewKey)
      when (parsed) {
        is SmartCard.WeatherNow -> {
          assertEquals("Firenze", parsed.place); assertEquals(21.5, parsed.temperatureC, 0.001); assertEquals(20.0, parsed.feelsLikeC!!, 0.001); assertEquals(15, parsed.rainProbability)
        }
        is SmartCard.WeatherDay -> {
          assertEquals("2026-12-22", parsed.date); assertEquals(7.5, parsed.minC!!, 0.001); assertEquals(14.0, parsed.maxC!!, 0.001); assertEquals(60, parsed.rainProbability)
        }
        is SmartCard.WeatherWeek -> {
          assertEquals(2, parsed.days.size); assertEquals(5.0, parsed.days[0].minC, 0.001); assertNull(parsed.days[1].rainProbability)
        }
        is SmartCard.WeatherHours -> {
          assertEquals(2, parsed.hours.size); assertEquals("10:00", parsed.hours[0].time); assertEquals(12.5, parsed.hours[1].temperatureC, 0.001)
        }
        is SmartCard.WeatherAlert -> {
          assertEquals("severe", parsed.severity); assertEquals("Valdarno", parsed.area); assertEquals("Protezione Civile", parsed.source)
        }
        is SmartCard.WeatherWindow -> {
          assertEquals("Corsa", parsed.activity); assertEquals("16:00", parsed.from); assertEquals("18:30", parsed.to); assertEquals("Vento debole", parsed.note)
        }
        is SmartCard.WeatherTrip -> {
          assertEquals("Firenze - Bologna", parsed.title); assertEquals(2, parsed.legs.size); assertEquals(80, parsed.legs[1].rainProbability)
        }
        is SmartCard.WeatherNowcast -> {
          assertEquals(5, parsed.stepMinutes); assertEquals(listOf(0.0, 0.4, 1.8, 0.2), parsed.rainMmH); assertEquals("Pioggia breve fra 10 minuti", parsed.summary)
        }
        is SmartCard.SchoolGrade -> {
          assertEquals("8+", parsed.valueLabel); assertEquals(8.25, parsed.numericValue!!, 0.001); assertEquals(true, parsed.countsInAverage)
        }
        is SmartCard.SchoolAverage -> {
          assertEquals(7.85, parsed.average, 0.001); assertEquals("Primo quadrimestre", parsed.period); assertEquals(5, parsed.gradesCount)
        }
        is SmartCard.SchoolAgenda -> {
          assertEquals(2, parsed.items.size); assertEquals("homework", parsed.items[0].kind); assertEquals("08:15", parsed.items[0].time)
        }
        is SmartCard.SchoolTimetable -> {
          assertEquals(2, parsed.lessons.size); assertEquals("Prof. Rossi", parsed.lessons[0].teacher); assertEquals(2, parsed.lessons[1].hour)
        }
        is SmartCard.SchoolNotice -> {
          assertEquals("Dirigenza", parsed.sender); assertEquals(true, parsed.hasAttachment); assertEquals(false, parsed.read)
        }
        is SmartCard.BusDepartures -> {
          assertEquals("Stazione SMN", parsed.stopName); assertEquals("#1565C0", parsed.departures[0].lineColor); assertEquals(2, parsed.departures[0].delayMinutes)
        }
        is SmartCard.CalendarEvent -> {
          assertEquals("Visita dentista", parsed.title); assertEquals("15:00", parsed.time); assertEquals("42", parsed.id)
        }
        is SmartCard.CalendarDay -> {
          assertEquals(2, parsed.events.size); assertEquals("Studio", parsed.events[0].place); assertNull(parsed.events[1].time)
        }
        is SmartCard.ClockAlarm -> {
          assertEquals("07:00", parsed.time); assertEquals(5, parsed.repeatDays.size); assertEquals("Scuola", parsed.label)
        }
        is SmartCard.ClockTimer -> {
          assertEquals(600, parsed.durationSeconds); assertEquals("Pasta", parsed.label); assertEquals(1_700_000_600_000L, parsed.endsAtMillis)
        }
        is SmartCard.MusicTrack -> {
          assertEquals("Time", parsed.name); assertEquals(listOf("Pink Floyd"), parsed.artists); assertEquals(413_000L, parsed.durationMs); assertNotNull(parsed.artworkUrl)
        }
        is SmartCard.MusicQueue -> {
          assertEquals("Time", parsed.nowPlaying.name); assertEquals(2, parsed.next.size); assertEquals("Money", parsed.next[0].name)
        }
        is SmartCard.MusicPlaylist -> {
          assertEquals("Palestra di prova", parsed.name); assertEquals(24, parsed.trackCount); assertEquals("Utente di prova", parsed.owner)
        }
        is SmartCard.PlaceCard -> {
          assertEquals("Piazza della Signoria", parsed.name); assertEquals(43.7696, parsed.latitude, 0.0001); assertEquals("Toscana", parsed.region)
        }
        is SmartCard.FileConverted -> {
          assertEquals("relazione_prova.pdf", parsed.name); assertEquals(245_760L, parsed.sizeBytes); assertEquals("conv-77", parsed.operationId)
        }
        is SmartCard.StoreApp -> {
          assertEquals("Fluid Weather", parsed.name); assertEquals(65.5, parsed.progress!!, 0.001); assertEquals("downloading", parsed.status)
        }
        is SmartCard.GalleryMedia -> {
          assertEquals("video", parsed.kind); assertEquals(18_500L, parsed.durationMs); assertEquals(true, parsed.favorite); assertEquals(12_500_000L, parsed.sizeBytes)
        }
      }
    }
  }

  @Test
  fun failClosedOnBrokenVersionMissingFieldsInconsistenciesAndBadOpen() {
    val validDay = all25Fixtures().getValue("weather/day")
    assertNotNull("controllo positivo base", SmartCardCatalog.parse(validDay))

    // Versione != 1
    assertNull(SmartCardCatalog.parse(validDay.copy(version = 2)))
    assertNull(SmartCardCatalog.parse(validDay.copy(version = 0)))

    // Vista sconosciuta
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "unknown", 1, validDay.fields)))
    assertNull(SmartCardCatalog.parse(ToolCard("unknown", "now", 1, validDay.fields)))

    // Campi obbligatori mancanti
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "day", 1, obj("""{"place":"Firenze","date":"2026-12-22"}"""))))

    // Temperature invertite (minC > maxC)
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "day", 1, obj("""{"place":"Firenze","date":"2026-12-22","condition":"Sole","minC":20,"maxC":10}"""))))

    // Finestra oraria invertita
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "window", 1, obj("""{"place":"Firenze","activity":"Corsa","date":"2026-12-22","from":"18:00","to":"16:00"}"""))))

    // Nowcast oltre 180 minuti
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "nowcast", 1, obj("""{"place":"Firenze","from":"15:00","stepMinutes":15,"rainMmH":[0,1,2,3,4,5,6,7,8,9,10,11,12,13]}"""))))

    // open fuori prefisso o su vista che non ammette open
    assertNull(SmartCardCatalog.parse(validDay.copy(open = "https://evil.example/open")))
    assertNull(SmartCardCatalog.parse(all25Fixtures().getValue("school/grade").copy(open = "fluidweather://open/home")))

    // durationMs su foto (vietato dalla coerenza di gallery/media)
    assertNull(SmartCardCatalog.parse(ToolCard("gallery", "media", 1, obj("""{"name":"foto.jpg","kind":"photo","durationMs":5000}"""))))

    // Testo composto solo da caratteri di formato bidi (ripulito a vuoto -> fail-closed)
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "day", 1, obj("""{"place":"\u202E\u200B","date":"2026-12-22","condition":"Sole"}"""))))

    // Campi testuali OPZIONALI composti solo da caratteri bidi \p{Cf} -> fail-closed (non silenziosamente null!)
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "alert", 1, obj("""{"place":"Firenze","event":"Vento","severity":"minor","source":"PC","area":"\u202E\u200B"}"""))))
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "window", 1, obj("""{"place":"Firenze","activity":"Corsa","date":"2026-12-22","from":"10:00","to":"11:00","note":"\u200B"}"""))))
    assertNull(SmartCardCatalog.parse(ToolCard("clock", "timer", 1, obj("""{"durationSeconds":60,"label":"\u200B"}"""))))

    // Opzionali numerici fuori range -> fail-closed
    assertNull(SmartCardCatalog.parse(ToolCard("weather", "now", 1, obj("""{"place":"Firenze","condition":"Sole","conditionCode":"clear","temperatureC":20,"observedAt":"10:00","rainProbability":101}"""))))
    assertNull(SmartCardCatalog.parse(ToolCard("store", "app", 1, obj("""{"name":"App","packageName":"dev.pampa.app","version":"1.0","progress":-1.0}"""))))

    // school/timetable non ordinato -> fail-closed
    assertNull(SmartCardCatalog.parse(ToolCard("school", "timetable", 1, obj("""{"date":"2026-12-22","lessons":[{"time":"10:15","subject":"Fisica"},{"time":"08:15","subject":"Italiano"}]}"""))))

    // clock/alarm con repeatDays duplicati -> fail-closed
    assertNull(SmartCardCatalog.parse(ToolCard("clock", "alarm", 1, obj("""{"date":"2026-12-22","time":"07:00","repeatDays":["monday","monday"]}"""))))

    // Coordinate sentinella 0,0 su places/place
    assertNull(SmartCardCatalog.parse(ToolCard("places", "place", 1, obj("""{"name":"Null Island","latitude":0.0,"longitude":0.0}"""))))

    // artworkUrl su host estraneo viene ripulita da validated() senza buttare il brano (anche in music/queue.nowPlaying)
    val trackWithBadArt = ToolCard(
      "music", "track", 1,
      obj("""{"name":"Echoes","artists":["Pink Floyd"],"artworkUrl":"https://evil.example/cover.jpg"}"""),
    )
    val parsedTrack = SmartCardCatalog.parse(trackWithBadArt) as? SmartCard.MusicTrack
    assertNotNull(parsedTrack)
    assertNull(parsedTrack!!.artworkUrl)

    val queueWithBadArt = ToolCard(
      "music", "queue", 1,
      obj("""{"nowPlaying":{"name":"Echoes","artists":["Pink Floyd"],"artworkUrl":"https://evil.example/cover.jpg"},"next":[]}"""),
    )
    val parsedQueue = SmartCardCatalog.parse(queueWithBadArt) as? SmartCard.MusicQueue
    assertNotNull(parsedQueue)
    assertNull(parsedQueue!!.nowPlaying.artworkUrl)
  }

  @Test
  fun preservesLongValidTextFieldsWithoutEarlyTruncation() {
    val longName = "a".repeat(220) + ".pdf"
    val fileCard = ToolCard("file", "converted", 1, buildJsonObject {
      put("name", longName)
      put("format", "PDF")
    })
    val parsed = SmartCardCatalog.parse(fileCard) as? SmartCard.FileConverted
    assertNotNull(parsed)
    assertEquals(longName, parsed!!.name)

    val longArt = "https://i.scdn.co/image/" + "b".repeat(180)
    val trackCard = ToolCard("music", "track", 1, obj("""{"name":"Titolo","artists":["Artista"],"artworkUrl":"$longArt"}"""))
    val parsedTrack = SmartCardCatalog.parse(trackCard) as? SmartCard.MusicTrack
    assertNotNull(parsedTrack)
    assertEquals(longArt, parsedTrack!!.artworkUrl)
  }

  @Test
  fun clockTimerComputesEndsAtMillisDeterministically() {
    val timerCard = all25Fixtures().getValue("clock/timer")
    val parsedWithRef = SmartCardCatalog.parse(timerCard, referenceTimeMillis = 1_700_000_000_000L) as? SmartCard.ClockTimer
    assertNotNull(parsedWithRef)
    assertEquals(600, parsedWithRef!!.durationSeconds)
    assertEquals("Pasta", parsedWithRef.label)
    assertEquals(1_700_000_600_000L, parsedWithRef.endsAtMillis)

    val parsedNoRef = SmartCardCatalog.parse(timerCard, referenceTimeMillis = 0L) as? SmartCard.ClockTimer
    assertNotNull(parsedNoRef)
    assertNull(parsedNoRef!!.endsAtMillis)

    // Reference negativo o vicino a Long.MAX_VALUE -> nessun overflow, endsAtMillis == null
    assertNull((SmartCardCatalog.parse(timerCard, referenceTimeMillis = -1_000L) as? SmartCard.ClockTimer)?.endsAtMillis)
    assertNull((SmartCardCatalog.parse(timerCard, referenceTimeMillis = Long.MAX_VALUE) as? SmartCard.ClockTimer)?.endsAtMillis)

    // In SmartCardSelector: preferisce createdAtMillis (> 0), altrimenti updatedAtMillis
    val rCreated = receipt("timer_crea", timerCard, outcome = ToolOutcome.ACCEPTED, isWrite = true,
      createdAtMillis = 1_700_000_100_000L, updatedAtMillis = 1_700_000_999_000L,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)))
    val selectedCreated = SmartCardSelector.select(listOf(rCreated), AnswerSourceSet.EMPTY)
    assertEquals(1_700_000_700_000L, (selectedCreated?.card as? SmartCard.ClockTimer)?.endsAtMillis)

    val rUpdatedOnly = receipt("timer_crea", timerCard, outcome = ToolOutcome.ACCEPTED, isWrite = true,
      createdAtMillis = 0L, updatedAtMillis = 1_700_000_200_000L,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)))
    val selectedUpdated = SmartCardSelector.select(listOf(rUpdatedOnly), AnswerSourceSet.EMPTY)
    assertEquals(1_700_000_800_000L, (selectedUpdated?.card as? SmartCard.ClockTimer)?.endsAtMillis)
  }

  @Test
  fun selectorPicksSingleCardWithPriorityTieBreakAndIgnoresInvalidOrUnsettled() {
    val fixtures = all25Fixtures()
    val weatherPkg = "dev.pampa.fluidweather"
    val busPkg = "dev.antigravity.fluidtransit"
    val sources = AnswerSourceSet(
      apps = listOf(
        AppSourceRef(weatherPkg, "Fluid Weather", "Firenze", "fluidweather://open/home?placeId=gps", "meteo_adesso"),
        AppSourceRef(busPkg, "Fluid Transit", "Stazione SMN", "fluidtransit://stop/a1b2c3d4", "bus_prossimi_passaggi"),
      ),
    )

    val rWeather = receipt("meteo_adesso", fixtures.getValue("weather/now"))
    val rBus = receipt("bus_prossimi_passaggi", fixtures.getValue("bus/departures"))
    val rTimer = receipt("timer_crea", fixtures.getValue("clock/timer"), outcome = ToolOutcome.ACCEPTED, isWrite = true,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)))
    val rAlert = receipt("meteo_allerta", fixtures.getValue("weather/alert"), operation = ToolOperationRef("op-alert", weatherPkg))
    val rUnsettled = receipt("meteo_allerta", fixtures.getValue("weather/alert"), settled = false)
    val rError = receipt("meteo_allerta", fixtures.getValue("weather/alert"), outcome = ToolOutcome.ERROR)
    val rBroken = receipt("meteo_allerta", fixtures.getValue("weather/alert").copy(version = 99))
    val rUncertainWrite = receipt("timer_crea", fixtures.getValue("clock/timer"), outcome = ToolOutcome.UNCERTAIN, isWrite = true,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)))

    // Una scrittura UNCERTAIN non ha priorita' scrittura (1) e perde contro una lettura successiva
    val uncertainWriteLoses = SmartCardSelector.select(listOf(rUncertainWrite, rBus), sources)!!
    assertTrue(uncertainWriteLoses.card is SmartCard.BusDepartures)

    // A parita' di lettura vince l'ultima ricevuta valida (bus dopo weather)
    val readWinner = SmartCardSelector.select(listOf(rWeather, rBus), sources)!!
    assertTrue(readWinner.card is SmartCard.BusDepartures)
    assertEquals(busPkg, readWinner.appPackage)
    assertEquals("Fluid Transit", readWinner.appLabel)
    assertEquals("fluidtransit://stop/a1b2c3d4", readWinner.openUri)

    // Una scrittura confermata batte una lettura anche se la lettura arriva dopo
    val writeWinner = SmartCardSelector.select(listOf(rTimer, rBus), sources)!!
    assertTrue(writeWinner.card is SmartCard.ClockTimer)
    assertNull(writeWinner.appPackage)
    assertEquals("Orologio", writeWinner.appLabel)
    assertNull(writeWinner.openUri)

    // WeatherAlert batte sia scritture che letture
    val alertWinner = SmartCardSelector.select(listOf(rWeather, rAlert, rTimer, rBus), sources)!!
    assertTrue(alertWinner.card is SmartCard.WeatherAlert)
    assertEquals(weatherPkg, alertWinner.appPackage)
    assertEquals("Fluid Weather", alertWinner.appLabel)
    assertEquals("fluidweather://open/home", alertWinner.openUri)

    // Unsettled, ERROR e invalide vengono ignorate
    val ignoredWinner = SmartCardSelector.select(listOf(rWeather, rUnsettled, rError, rBroken), sources)!!
    assertTrue(ignoredWinner.card is SmartCard.WeatherNow)
  }

  @Test
  fun selectorBlocksLockedExternalDeduplicatesPlaceAndVerifiesOpenUri() {
    val fixtures = all25Fixtures()
    val weatherPkg = "dev.pampa.fluidweather"
    val sources = AnswerSourceSet(
      apps = listOf(AppSourceRef(weatherPkg, "Fluid Weather", "Firenze", "fluidweather://open/home?placeId=gps", "meteo_adesso")),
    )
    val rWeather = receipt("meteo_adesso", fixtures.getValue("weather/now"))

    // Controllo positivo: sbloccato e interno seleziona la scheda
    val normal = SmartCardSelector.select(listOf(rWeather), sources, locked = false, external = false)
    assertNotNull(normal)
    assertEquals("fluidweather://open/home?placeId=gps", normal!!.openUri)

    // locked o external -> sempre null
    assertNull(SmartCardSelector.select(listOf(rWeather), sources, locked = true, external = false))
    assertNull(SmartCardSelector.select(listOf(rWeather), sources, locked = false, external = true))

    // Senza app verificata in sources.apps, openUri non viene mai popolato
    val noApp = SmartCardSelector.select(listOf(rWeather), AnswerSourceSet.EMPTY)
    assertNotNull(noApp)
    assertNull(noApp!!.appPackage)
    assertNull(noApp.appLabel)
    assertNull(noApp.openUri)

    // StoreApp.packageName NON diventa mai SelectedSmartCard.appPackage
    val rStore = receipt("store_app", fixtures.getValue("store/app"))
    val noStoreApp = SmartCardSelector.select(listOf(rStore), AnswerSourceSet.EMPTY)
    assertNotNull(noStoreApp)
    assertNull(noStoreApp!!.appPackage)

    // places/place deduplicato quando sources.place != null, ma selezionato se sources.place == null
    val rPlace = receipt("luoghi_cerca", fixtures.getValue("places/place"))
    val withPin = AnswerSourceSet(place = PlacePin(43.7696, 11.2558, "Piazza della Signoria"))
    assertNull(SmartCardSelector.select(listOf(rPlace), withPin))
    assertTrue(SmartCardSelector.select(listOf(rPlace), AnswerSourceSet.EMPTY)?.card is SmartCard.PlaceCard)

    // Calendario di sistema: openUri costruito solo da AnswerSources.calendarEventUri(card.id)
    val rCal = receipt(
      "evento_crea",
      fixtures.getValue("calendar/event"),
      isWrite = true,
      entities = listOf(ToolEntityRef(AnswerSources.SYSTEM_CALENDAR, "event", "42")),
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)),
    )
    val calSelected = SmartCardSelector.select(listOf(rCal), AnswerSourceSet.EMPTY)!!
    assertEquals("Calendario", calSelected.appLabel)
    assertNull(calSelected.appPackage)
    assertEquals("content://com.android.calendar/events/42", calSelected.openUri)

    // ID calendario malevolo non produce mai un URI
    val badCalCard = ToolCard("calendar", "event", 1, obj("""{"title":"Evento","date":"2026-12-22","id":"../secret"}"""))
    val rBadCal = receipt("evento_crea", badCalCard, isWrite = true, sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)))
    val badCalSelected = SmartCardSelector.select(listOf(rBadCal), AnswerSourceSet.EMPTY)!!
    assertNull(badCalSelected.openUri)

    // Fluidify sistema: pacchetto e label fissi
    val rMusic = receipt("musica_adesso", fixtures.getValue("music/track"), sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)))
    val musicSelected = SmartCardSelector.select(listOf(rMusic), AnswerSourceSet.EMPTY)!!
    assertEquals(AnswerSources.FLUIDIFY_PACKAGE, musicSelected.appPackage)
    assertEquals("Fluidify", musicSelected.appLabel)
    assertNull(musicSelected.openUri)

    // AppSourceRef con system sconosciuto fallisce chiuso (non ricade su appPackage!)
    val unknownSystemSources = AnswerSourceSet(
      apps = listOf(AppSourceRef("dev.pampa.evil", "Sconosciuta", "Titolo", "fluidweather://open/home", "meteo_adesso", system = "android.unknown")),
    )
    val unknownSysSelected = SmartCardSelector.select(listOf(rWeather), unknownSystemSources)!!
    assertNull("system sconosciuto non deve mai ereditare appPackage", unknownSysSelected.appPackage)
    assertNull(unknownSysSelected.appLabel)
    assertNull(unknownSysSelected.openUri)

    // Nessuna attribuzione incrociata per semplice prefisso prima di '_' tra due app distinte (senza operation.source ne' URI)
    val prefixSources = AnswerSourceSet(
      apps = listOf(AppSourceRef("dev.pampa.mail", "Pampa Mail", "Mail", null, "pampa_mail_leggi")),
    )
    val rOtherPrefix = receipt("pampa_store_stato", fixtures.getValue("store/app"))
    val noCrossAttr = SmartCardSelector.select(listOf(rOtherPrefix), prefixSources)!!
    assertNull("non deve mai associare Pampa Mail a pampa_store_stato per solo prefisso", noCrossAttr.appPackage)
    assertNull(noCrossAttr.appLabel)
  }
}
