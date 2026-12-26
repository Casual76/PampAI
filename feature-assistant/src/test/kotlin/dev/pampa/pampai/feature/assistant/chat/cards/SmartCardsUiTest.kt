package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolEntityRef
import dev.antigravity.fluidengine.ai.tools.ToolOperationRef
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.map.FluidSketchMapEngine
import dev.antigravity.fluidengine.map.LocalFluidMapEngine
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.cards.MusicTrackRef
import dev.pampa.pampai.core.assistant.cards.SelectedSmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.feature.assistant.chat.ANSWER_MAP_TAG
import dev.pampa.pampai.feature.assistant.chat.ANSWER_SOURCES_PILL_TAG
import dev.pampa.pampai.feature.assistant.chat.ANSWER_SOURCE_APP_TAG
import dev.pampa.pampai.feature.assistant.chat.AnswerEvidence
import dev.pampa.pampai.feature.assistant.chat.AnswerSourceOpener
import dev.pampa.pampai.feature.assistant.chat.AnswerSourceTexts
import dev.pampa.pampai.feature.assistant.chat.AnswerSourcesFixture
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.chat.RECEIPTS_TAG
import dev.pampa.pampai.feature.assistant.chat.RECEIPT_ROW_TAG
import dev.pampa.pampai.feature.assistant.session.Exchange
import dev.pampa.pampai.feature.assistant.session.SessionCard
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7b (Tappa 2) · Prove UI complete per tutte le 25 viste [SmartCard] (24 visibili + `places/place`
 * diretta e deduplicata), integrazione in [AnswerEvidence] e [SessionCard], regola della scheda unica con piu' app,
 * deduplica letture vs persistenza scritture, fail-closed su schede malformate, blocco su `locked = true`,
 * modalita' compatta, apertura verificata via [LocalAnswerSourceOpener] con live region, scala testo 200%,
 * movimento ridotto e accessibilita' TalkBack.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class SmartCardsUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val opener = FakeSourceOpener()

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

  private fun receipt(
    toolName: String,
    card: ToolCard? = null,
    isWrite: Boolean = false,
    outcome: ToolOutcome = ToolOutcome.COMPLETED,
    settled: Boolean = true,
    entities: List<ToolEntityRef> = emptyList(),
    sources: List<ToolSourceRef> = emptyList(),
    data: JsonObject? = null,
    createdAtMillis: Long = 1_700_000_000_000L,
  ): ToolReceipt = ToolReceipt(
    operationId = "op-$toolName-${System.nanoTime()}",
    toolName = toolName,
    text = "esito di prova",
    result = ToolResultDetails(
      outcome = outcome,
      data = data,
      entities = entities,
      sources = sources,
      card = card,
    ),
    updatedAtMillis = createdAtMillis,
    isWrite = isWrite,
    settled = settled,
    createdAtMillis = createdAtMillis,
  )

  private fun selected(
    card: SmartCard,
    toolName: String = "${card.domain}_${card.view}",
    appPackage: String? = null,
    appLabel: String? = null,
    openUri: String? = null,
    isWrite: Boolean = false,
    sources: List<ToolSourceRef> = emptyList(),
    entities: List<ToolEntityRef> = emptyList(),
  ): SelectedSmartCard = SelectedSmartCard(
    card = card,
    // I passaggi dell'autobus valgono solo se letti adesso (le regole dell'ora stanno in `BusReadingTest`).
    receipt = receipt(toolName, isWrite = isWrite, sources = sources, entities = entities,
      createdAtMillis = if (card is SmartCard.BusDepartures) System.currentTimeMillis() else 1_700_000_000_000L),
    appPackage = appPackage,
    appLabel = appLabel,
    openUri = openUri,
  )

  private fun host(
    openerOverride: AnswerSourceOpener = opener,
    fontScale: Float = 1f,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
  ) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          val baseDensity = LocalDensity.current
          CompositionLocalProvider(
            LocalFluidMapEngine provides FluidSketchMapEngine(),
            LocalAnswerSourceOpener provides openerOverride,
            LocalDensity provides if (fontScale == 1f) baseDensity else Density(baseDensity.density, fontScale),
            LocalFluidMotionPolicy provides if (reducedMotion) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current,
          ) {
            Column(
              Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            ) {
              content()
            }
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun allTexts(): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: SemanticsNode) {
      node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
      node.children.forEach(::walk)
    }
    walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return out
  }

  private fun count(tag: String): Int =
    rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

  private fun assertHasText(expected: String) {
    val texts = allTexts()
    assertTrue("atteso «$expected» nei testi resi: $texts", texts.any { expected in it })
  }

  @Test
  fun compactWeatherReadsEachHourWithItsOwnConditionAndTemperature() {
    fun hours(first: String, second: String) = selected(
      SmartCard.WeatherHours("Torino", listOf(
        SmartCard.WeatherHours.Hour("10:00", first, 15.0),
        SmartCard.WeatherHours.Hour("11:00", second, 15.0),
      )),
      appPackage = "dev.pampa.fluidweather", appLabel = "Fluid Weather",
    )
    val current = mutableStateOf(hours("clear", "thunderstorm"))
    host { SmartCardView(current.value, compact = true) }
    fun checkHour(time: String, condition: String) {
      val label = "$time, $condition, 15°"
      val node = rule.onNodeWithContentDescription(label).fetchSemanticsNode()
      assertEquals(listOf(label), node.config.getOrNull(SemanticsProperties.ContentDescription))
      assertTrue(node.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty())
    }
    checkHour("10:00", "Sereno")
    checkHour("11:00", "Temporale")
    rule.runOnIdle { current.value = hours("thunderstorm", "clear") }
    checkHour("10:00", "Temporale")
    checkHour("11:00", "Sereno")
    rule.onNodeWithContentDescription("11:00, Temporale, 15°").assertDoesNotExist()
    rule.onNodeWithTag(SMART_CARD_TAG).performClick()
    rule.waitUntil(5_000) { opener.apps.size == 1 }
  }

  @Test
  fun weatherAllEightViewsRenderCompleteAndCompact() {
    val current = mutableStateOf(
      selected(
        SmartCard.WeatherNow("Firenze", "Poco nuvoloso", "partly_cloudy", 21.5, "09:30", feelsLikeC = 20.0, rainProbability = 15),
        appPackage = "dev.pampa.fluidweather",
        appLabel = "Fluid Weather",
        openUri = "fluidweather://open/home?placeId=gps",
      ),
    )
    val compact = mutableStateOf(false)
    host { SmartCardView(current.value, compact = compact.value) }

    // 1. weather/now
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Fluid Weather")
    assertHasText("Firenze")
    assertHasText("Poco nuvoloso")
    assertHasText("21,5°")
    assertHasText("09:30")
    assertHasText("20°")
    assertHasText("15%")

    // 2. weather/day
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherDay("Bologna", "2026-12-22", "Pioggia leggera", "drizzle", minC = 7.5, maxC = 14.0, rainProbability = 60),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Bologna")
    assertHasText("Pioggia leggera")
    assertHasText("7,5°")
    assertHasText("14°")
    assertHasText("60%")

    // 3. weather/week
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherWeek(
          "Milano",
          listOf(
            SmartCard.WeatherWeek.Day("2026-12-22", "Sole", "clear", 5.0, 13.0, 5),
            SmartCard.WeatherWeek.Day("2026-12-23", "Nuvoloso", "cloudy", 6.0, 12.0, null),
            SmartCard.WeatherWeek.Day("2026-12-24", "Pioggia", "rain", 4.0, 9.0, 80),
            SmartCard.WeatherWeek.Day("2026-12-25", "Neve", "snow", -1.0, 3.0, 90),
          ),
        ),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Milano")
    assertHasText("Sole")
    assertHasText("Neve")
    assertHasText("13°")

    // 4. weather/hours (full + compact)
    val hoursCard = SmartCard.WeatherHours(
      "Torino",
      listOf(
        SmartCard.WeatherHours.Hour("10:00", "clear", 11.0, 0),
        SmartCard.WeatherHours.Hour("11:00", "partly_cloudy", 12.5, 10),
        SmartCard.WeatherHours.Hour("12:00", "rain", 13.0, 55),
      ),
    )
    rule.runOnUiThread { current.value = selected(hoursCard, appLabel = "Fluid Weather") }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(hoursCard), useUnmergedTree = true).assertExists()
    assertHasText("Torino")
    assertHasText("Andamento orario a Torino")
    assertHasText("55%")

    rule.runOnUiThread { compact.value = true }
    rule.waitForIdle()
    assertHasText("10:00")
    assertHasText("11:00")
    rule.runOnUiThread { compact.value = false }
    rule.waitForIdle()

    // 5. weather/alert (tutte le severita' in italiano)
    val severities = listOf(
      "minor" to "Lieve",
      "moderate" to "Moderata",
      "severe" to "Grave",
      "extreme" to "Estrema",
    )
    severities.forEach { (raw, italian) ->
      rule.runOnUiThread {
        current.value = selected(
          SmartCard.WeatherAlert(
            place = "Firenze",
            event = "Temporali forti",
            severity = raw,
            source = "Protezione Civile",
            from = "2026-12-22T14:00:00+01:00",
            to = "2026-12-22T20:00:00+01:00",
            area = "Valdarno",
          ),
          appLabel = "Fluid Weather",
        )
      }
      rule.waitForIdle()
      assertHasText(italian)
      assertHasText("Temporali forti")
      assertHasText("Protezione Civile")
      assertHasText("Valdarno")
      assertHasText("14:00")
      assertHasText("20:00")
    }

    // 6. weather/window
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherWindow(
          place = "Firenze",
          activity = "Corsa",
          date = "2026-12-22",
          from = "16:00",
          to = "18:30",
          condition = "Sereno",
          conditionCode = "clear",
          temperatureC = 13.0,
          rainProbability = 5,
          note = "Vento debole",
        ),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Corsa")
    assertHasText("16:00")
    assertHasText("18:30")
    assertHasText("Sereno")
    assertHasText("Vento debole")

    // 7. weather/trip
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherTrip(
          title = "Firenze - Bologna",
          date = "2026-12-22",
          legs = listOf(
            SmartCard.WeatherTrip.Leg("Firenze", "08:00", "cloudy", "Nuvoloso", 8.0, 10),
            SmartCard.WeatherTrip.Leg("Bologna", "09:30", "rain", "Pioggia", 6.0, 80),
          ),
        ),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Firenze - Bologna")
    assertHasText("08:00")
    assertHasText("09:30")
    assertHasText("80%")

    // 8. weather/nowcast (180 campioni bucketizzati + caso zero pioggia)
    val heavyNowcast = List(180) { i -> if (i == 60) 12.4 else (i % 5) * 0.2 }
    val bucketsFull = bucketNowcast("15:00", 1, heavyNowcast, maxBuckets = 12)
    val bucketsCompact = bucketNowcast("15:00", 1, heavyNowcast, maxBuckets = 6)
    assertEquals(12, bucketsFull.size)
    assertEquals(6, bucketsCompact.size)
    assertEquals("il picco massimo deve sopravvivere alla bucketizzazione", 12.4, bucketsFull.maxOf { it.rainMmH }, 0.001)

    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherNowcast("Firenze", "15:00", 1, heavyNowcast, summary = "Rovescio breve fra un'ora"),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Rovescio breve fra un'ora")
    assertHasText("12,4")

    rule.runOnUiThread {
      current.value = selected(
        SmartCard.WeatherNowcast("Firenze", "15:00", 5, listOf(0.0, 0.0, 0.0, 0.0)),
        appLabel = "Fluid Weather",
      )
    }
    rule.waitForIdle()
    assertHasText("Nessuna pioggia prevista")
  }

  @Test
  fun schoolAllFiveViewsRenderItalianLabelsAndCompact() {
    val current = mutableStateOf(
      selected(
        SmartCard.SchoolGrade(
          subject = "Matematica",
          date = "2026-12-18",
          valueLabel = "8+",
          numericValue = 8.25,
          description = "Verifica di analisi",
          kind = "written",
          countsInAverage = false,
        ),
        appLabel = "ClasseViva",
      ),
    )
    host { SmartCardView(current.value) }

    // 9. school/grade
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Matematica")
    assertHasText("8+")
    assertHasText("Scritto")
    assertHasText("Non fa media")
    assertHasText("Verifica di analisi")

    listOf("oral" to "Orale", "practical" to "Pratico", "other" to "Altro").forEach { (kind, label) ->
      rule.runOnUiThread {
        current.value = selected(
          SmartCard.SchoolGrade("Fisica", "2026-12-19", "7", 7.0, kind = kind, countsInAverage = true),
          appLabel = "ClasseViva",
        )
      }
      rule.waitForIdle()
      assertHasText(label)
    }

    // 10. school/average
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.SchoolAverage("Matematica", 7.85, period = "Primo quadrimestre", gradesCount = 5),
        appLabel = "ClasseViva",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertTrue("materia presente (maiuscola in FluidMetricTile)", allTexts().any { it.contains("Matematica", ignoreCase = true) })
    assertHasText("7,85")
    assertHasText("Primo quadrimestre")
    assertHasText("5 voti")

    // 11. school/agenda
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.SchoolAgenda(
          date = "2026-12-22",
          items = listOf(
            SmartCard.SchoolAgenda.Item("Esercizi pag. 42", "homework", "Matematica", "08:15"),
            SmartCard.SchoolAgenda.Item("Interrogazione", "test", "Storia"),
            SmartCard.SchoolAgenda.Item("Uscita museo", "event"),
            SmartCard.SchoolAgenda.Item("Avviso aula", "other"),
          ),
        ),
        appLabel = "ClasseViva",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Esercizi pag. 42")
    assertHasText("Compito")
    assertHasText("Verifica")
    assertHasText("Evento")
    assertHasText("Altro")

    // 12. school/timetable
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.SchoolTimetable(
          date = "2026-12-22",
          lessons = listOf(
            SmartCard.SchoolTimetable.Lesson("08:15", "Italiano", teacher = "Prof. Rossi", room = "2B", planned = true, hour = 1),
            SmartCard.SchoolTimetable.Lesson("09:15", "Fisica", hour = 2),
          ),
        ),
        appLabel = "ClasseViva",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("08:15")
    assertHasText("Italiano")
    assertHasText("Prof. Rossi")
    assertHasText("2B")
    assertHasText("Fisica")

    // 13. school/notice (Da leggere + Allegato, poi Letta)
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.SchoolNotice("Assemblea di istituto", "2026-12-20", sender = "Dirigenza", hasAttachment = true, read = false),
        appLabel = "ClasseViva",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Assemblea di istituto")
    assertHasText("Dirigenza")
    assertHasText("Allegato")
    assertHasText("Da leggere")

    rule.runOnUiThread {
      current.value = selected(
        SmartCard.SchoolNotice("Circolare firmata", "2026-12-20", read = true),
        appLabel = "ClasseViva",
      )
    }
    rule.waitForIdle()
    assertHasText("Letta")
  }

  @Test
  fun deviceAndMediaAllElevenViewsRenderCorrectly() {
    val current = mutableStateOf(
      selected(
        SmartCard.BusDepartures(
          stopName = "Stazione SMN",
          departures = listOf(
            SmartCard.BusDepartures.Departure("23", "Sorgane", 0, source = "live", lineColor = "#1565C0", delayMinutes = 2),
            SmartCard.BusDepartures.Departure("14", "Careggi", 9, source = "scheduled", lineColor = "#FFEB3B", delayMinutes = -3),
          ),
        ),
        appPackage = "dev.antigravity.fluidtransit",
        appLabel = "Fluid Transit",
        openUri = "fluidtransit://stop/a1b2c3d4",
      ),
    )
    host { SmartCardView(current.value) }

    // 14. bus/departures
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Stazione SMN")
    assertHasText("23")
    assertHasText("Sorgane")
    assertHasText("Adesso")
    assertHasText("In tempo reale")
    assertHasText("ritardo")
    assertHasText("14")
    assertHasText("9 min")
    assertHasText("anticipo")

    // 15. calendar/event
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.CalendarEvent("Visita dentista", "2026-12-22", time = "15:00", endTime = "16:00", place = "Via di prova 10", id = "42"),
        appLabel = "Calendario",
        openUri = "content://com.android.calendar/events/42",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Visita dentista")
    assertHasText("15:00")
    assertHasText("16:00")
    assertHasText("Via di prova 10")

    // 16. calendar/day (con impegni + giorno vuoto)
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.CalendarDay(
          date = "2026-12-22",
          events = listOf(
            SmartCard.CalendarDay.Event("Riunione", "10:00", "11:00", "Studio"),
            SmartCard.CalendarDay.Event("Compleanno"),
          ),
        ),
        appLabel = "Calendario",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Riunione")
    assertHasText("10:00")
    assertHasText("Studio")
    assertHasText("Compleanno")

    rule.runOnUiThread {
      current.value = selected(SmartCard.CalendarDay("2026-12-23", emptyList()), appLabel = "Calendario")
    }
    rule.waitForIdle()
    assertHasText("Nessun impegno")

    // 17. clock/alarm
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.ClockAlarm("2026-12-22", "07:00", label = "Scuola", repeatDays = listOf("monday", "wednesday", "sunday")),
        appLabel = "Orologio",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("07:00")
    assertHasText("Scuola")
    assertHasText("Lun")
    assertHasText("Mer")
    assertHasText("Dom")

    // 18. clock/timer (deterministico, nessun loop infinito!)
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.ClockTimer(durationSeconds = 600, label = "Pasta", endsAtMillis = System.currentTimeMillis() + 600_000L),
        appLabel = "Orologio",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("10 min")
    assertHasText("Pasta")
    assertHasText("Fine")

    // Verifica deterministica di formatTimerEndBadge con orologio/fuso fissi (stesso giorno, mezzanotte, Capodanno, anno precedente)
    val rome = java.time.ZoneId.of("Europe/Rome")
    fun millis(year: Int, month: Int, day: Int, hour: Int, min: Int): Long =
      java.time.LocalDateTime.of(year, month, day, hour, min).atZone(rome).toInstant().toEpochMilli()

    val sameDayFuture = formatTimerEndBadge(millis(2026, 12, 21, 10, 10), includeSeconds = false, nowMillis = millis(2026, 12, 21, 10, 0), zone = rome)
    assertEquals("Fine alle 10:10" to false, sameDayFuture)

    val sameDayExpired = formatTimerEndBadge(millis(2026, 12, 21, 9, 50), includeSeconds = false, nowMillis = millis(2026, 12, 21, 10, 0), zone = rome)
    assertEquals("Scaduto alle 09:50" to true, sameDayExpired)

    val acrossMidnight = formatTimerEndBadge(millis(2026, 12, 22, 0, 5), includeSeconds = false, nowMillis = millis(2026, 12, 21, 23, 55), zone = rome)
    assertEquals("Fine il 22 dic, 00:05" to false, acrossMidnight)

    val acrossNewYear = formatTimerEndBadge(millis(2027, 1, 1, 0, 5), includeSeconds = false, nowMillis = millis(2026, 12, 31, 23, 55), zone = rome)
    assertEquals("Fine il 1 gen, 00:05" to false, acrossNewYear)

    val over180DaysPrevYear = formatTimerEndBadge(millis(2025, 12, 21, 14, 30), includeSeconds = false, nowMillis = millis(2026, 12, 21, 10, 0), zone = rome)
    assertEquals("Scaduto il 21 dic 2025, 14:30" to true, over180DaysPrevYear)

    // 19. music/track
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.MusicTrack(
          name = "Time",
          artists = listOf("Pink Floyd"),
          album = "The Dark Side of the Moon",
          durationMs = 413_000L,
          artworkUrl = "https://i.scdn.co/image/ab67616d0000b2730000000000000000",
        ),
        appPackage = AnswerSources.FLUIDIFY_PACKAGE,
        appLabel = "Fluidify",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Time")
    assertHasText("Pink Floyd")
    assertHasText("The Dark Side of the Moon")
    assertHasText("6:53")

    // 20. music/queue
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.MusicQueue(
          nowPlaying = SmartCard.MusicTrack("Time", listOf("Pink Floyd"), durationMs = 413_000L),
          next = listOf(
            MusicTrackRef("Money", listOf("Pink Floyd")),
            MusicTrackRef("Us and Them", listOf("Pink Floyd")),
          ),
        ),
        appPackage = AnswerSources.FLUIDIFY_PACKAGE,
        appLabel = "Fluidify",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("In riproduzione")
    assertHasText("In coda")
    assertHasText("Money")
    assertHasText("Us and Them")

    // 21. music/playlist
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.MusicPlaylist("Palestra di prova", 24, owner = "Utente di prova"),
        appPackage = AnswerSources.FLUIDIFY_PACKAGE,
        appLabel = "Fluidify",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Palestra di prova")
    assertHasText("24 brani")
    assertHasText("Utente di prova")

    // 22. file/converted
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.FileConverted("relazione_prova.pdf", "PDF", sizeBytes = 245_760L, operationId = "conv-77"),
        appPackage = "dev.pampa.fileconverter",
        appLabel = "File Converter",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("relazione_prova.pdf")
    assertHasText("PDF")
    assertHasText("KB")
    assertHasText("conv-77")

    // 23. store/app
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.StoreApp(
          name = "Fluid Weather",
          packageName = "dev.pampa.fluidweather",
          version = "2.4.0",
          channel = "beta",
          state = "Aggiornamento pronto",
          progress = 65.5,
          status = "downloading",
        ),
        appPackage = "dev.pampa.store",
        appLabel = "Pampa Store",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("Fluid Weather")
    assertHasText("2.4.0")
    assertHasText("Beta")
    assertHasText("Download in corso")
    assertHasText("Aggiornamento pronto")
    assertHasText("66%")

    // 24. gallery/media
    rule.runOnUiThread {
      current.value = selected(
        SmartCard.GalleryMedia(
          name = "tramonto_prova.mp4",
          kind = "video",
          takenAt = "2026-12-20T17:45:00+01:00",
          width = 1920,
          height = 1080,
          durationMs = 18_500L,
          place = "Firenze",
          album = "Vacanze",
          favorite = true,
          sizeBytes = 12_500_000L,
        ),
        appPackage = "dev.pampa.mycloudgallery",
        appLabel = "MyCloud Gallery",
        openUri = "mycloudgallery://media/tramonto_prova.mp4",
      )
    }
    rule.waitForIdle()
    rule.onNodeWithTag(smartCardViewTag(current.value.card), useUnmergedTree = true).assertExists()
    assertHasText("tramonto_prova.mp4")
    assertHasText("Video")
    assertHasText("1920×1080")
    assertHasText("0:18")
    assertHasText("Firenze")
    assertHasText("Vacanze")
    assertHasText("Preferito")
    assertHasText("MB")
  }

  @Test
  fun placeCardRendersWithoutRawCoordinatesAndDeduplicatesWhenMapIsPresent() {
    val placeToolCard = ToolCard(
      "places", "place", 1,
      obj("""{"name":"Piazza della Signoria","latitude":43.7696,"longitude":11.2558,"region":"Toscana"}"""),
    )
    val placeReceipt = receipt("luoghi_cerca", placeToolCard)
    val withMap = mutableStateOf(false)

    host {
      val sources = if (withMap.value) {
        AnswerSourceSet(place = PlacePin(43.7696, 11.2558, "Piazza della Signoria", "Firenze"))
      } else {
        AnswerSourceSet.EMPTY
      }
      AnswerEvidence(listOf(placeReceipt), sources)
    }

    // Senza sources.place -> PlaceCard resa, mai coordinate grezze in testo o TalkBack!
    assertEquals(1, count(SMART_CARD_TAG))
    assertEquals(0, count(ANSWER_MAP_TAG))
    assertHasText("Piazza della Signoria")
    assertHasText("Toscana")
    val texts = allTexts()
    assertFalse("mai coordinate grezze in testo o TalkBack: $texts", texts.any { "43.76" in it || "43,76" in it || "11.25" in it || "11,25" in it })

    // Con sources.place != null -> cartolina mappa presente, PlaceCard deduplicata
    rule.runOnUiThread { withMap.value = true }
    rule.waitForIdle()
    assertEquals(1, count(ANSWER_MAP_TAG))
    assertEquals(0, count(SMART_CARD_TAG))
  }

  @Test
  fun multiAppAnswerShowsSingleCardAndKeepsOtherAppPillsAndSourcesOrder() {
    val weatherCard = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":22.0,"observedAt":"10:00"}"""),
      open = "fluidweather://open/home?placeId=gps",
    )
    val busCard = ToolCard(
      "bus", "departures", 1,
      obj("""{"stopName":"Stazione SMN","departures":[{"line":"23","destination":"Sorgane","minutes":4,"source":"live","lineColor":"#1565C0"}]}"""),
      open = "fluidtransit://stop/a1b2c3d4",
    )
    val rWeather = receipt("meteo_adesso", weatherCard)
    val rBus = receipt("bus_prossimi_passaggi", busCard)
    val sources = AnswerSourceSet(
      web = listOf(WebSource("https://www.wikipedia.org/wiki/Firenze", "Firenze - Wikipedia", "wikipedia.org", null, "gemini")),
      apps = listOf(
        AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", "fluidweather://open/home?placeId=gps", "meteo_adesso"),
        AppSourceRef("dev.antigravity.fluidtransit", "Fluid Transit", "Stazione SMN", "fluidtransit://stop/a1b2c3d4", "bus_prossimi_passaggi"),
      ),
      place = AnswerSourcesFixture.place,
    )

    host { AnswerEvidence(listOf(rWeather, rBus), sources) }

    // 1 sola scheda (vince l'ultima lettura: bus)
    assertEquals("deve apparire esattamente 1 scheda intelligente", 1, count(SMART_CARD_TAG))
    rule.onNodeWithTag("smart-card-bus-departures", useUnmergedTree = true).assertExists()

    // L'app della scheda (Fluid Transit) e' coperta; resta la pillola dell'altra app (Fluid Weather) e «Fonti · 3»
    assertEquals("resta solo la pillola dell'altra app", 1, count(ANSWER_SOURCE_APP_TAG))
    rule.onNodeWithText("Fluid Weather", useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).assertExists()
    rule.onNodeWithText(AnswerSourceTexts.pill(3), useUnmergedTree = true).assertExists()

    // Ordine verticale: mappa -> scheda -> fonti
    val mapTop = rule.onNodeWithTag(ANSWER_MAP_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    val cardTop = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    val sourcesTop = rule.onNodeWithTag(ANSWER_SOURCES_PILL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    assertTrue("mappa ($mapTop) < scheda ($cardTop)", mapTop < cardTop)
    assertTrue("scheda ($cardTop) < fonti ($sourcesTop)", cardTop < sourcesTop)
  }

  @Test
  fun writeReceiptRemainsVisibleWhileReadReceiptIsDeduplicated() {
    val timerCard = ToolCard("clock", "timer", 1, obj("""{"durationSeconds":300,"label":"Te'"}"""))
    val writeTimer = receipt(
      toolName = "timer_crea",
      card = timerCard,
      isWrite = true,
      // Un esito dubbio: lo dice solo la ricevuta (un timer accettato lo dice gia' la scheda, `BusReadingTest`).
      outcome = ToolOutcome.UNCERTAIN,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)),
      data = obj("""{"requestedDurationSeconds":300}"""),
    )
    val musicCard = ToolCard(
      "music", "track", 1,
      obj("""{"name":"Time","artists":["Pink Floyd"]}"""),
    )
    val readMusic = receipt(
      toolName = "musica_adesso",
      card = musicCard,
      isWrite = false,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
      data = obj("""{"title":"Time"}"""),
    )
    val showWrite = mutableStateOf(true)
    host {
      AnswerEvidence(
        receipts = if (showWrite.value) listOf(writeTimer) else listOf(readMusic),
        sources = AnswerSourceSet.EMPTY,
      )
    }

    // Scrittura coperta da scheda: lascia visibile anche la ricevuta in ToolResultCards
    assertEquals(1, count(SMART_CARD_TAG))
    assertEquals("la ricevuta di scrittura resta visibile", 1, count(RECEIPT_ROW_TAG))
    rule.onNodeWithTag(RECEIPTS_TAG, useUnmergedTree = true).assertExists()

    // Lettura coperta da scheda: nasconde il duplicato in ToolResultCards
    rule.runOnUiThread { showWrite.value = false }
    rule.waitForIdle()
    assertEquals(1, count(SMART_CARD_TAG))
    assertEquals("la ricevuta di lettura coperta dalla scheda non si duplica", 0, count(RECEIPT_ROW_TAG))
  }

  @Test
  fun malformedCardAndLockedStateHideSmartCard() {
    val brokenVersion = ToolCard("weather", "now", 99, obj("""{"place":"Firenze","condition":"Sole","conditionCode":"clear","temperatureC":20,"observedAt":"10:00"}"""))
    val brokenFields = ToolCard("weather", "day", 1, obj("""{"place":"Firenze","date":"2026-12-22","condition":"Sole","minC":30,"maxC":10}"""))
    val validCard = ToolCard("weather", "now", 1, obj("""{"place":"Firenze","condition":"Sole","conditionCode":"clear","temperatureC":20,"observedAt":"10:00"}"""))

    val receiptsState = mutableStateOf(listOf(receipt("meteo_v99", brokenVersion), receipt("meteo_rot", brokenFields)))
    val lockedState = mutableStateOf(false)
    val sources = AnswerSourceSet(
      web = listOf(AnswerSourcesFixture.wiki),
      apps = listOf(AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", null, "meteo_ok")),
    )

    host { AnswerEvidence(receiptsState.value, sources, locked = lockedState.value) }

    // Schede malformate -> 0 schede (fail-closed)
    assertEquals(0, count(SMART_CARD_TAG))

    // Scheda valida ma locked = true -> nascosta
    rule.runOnUiThread {
      receiptsState.value = listOf(receipt("meteo_ok", validCard))
      lockedState.value = true
    }
    rule.waitForIdle()
    assertEquals(0, count(SMART_CARD_TAG))
    rule.onNodeWithText(AnswerSourceTexts.pill(1), useUnmergedTree = true).assertExists()

    // Sbloccata -> compare
    rule.runOnUiThread { lockedState.value = false }
    rule.waitForIdle()
    assertEquals(1, count(SMART_CARD_TAG))
  }

  @Test
  fun compactModeInSessionCardRendersCleanlyWithoutOverflow() {
    val weatherCard = ToolCard(
      "weather", "week", 1,
      obj("""{"place":"Firenze","days":[{"date":"2026-12-22","condition":"Sole","conditionCode":"clear","minC":5,"maxC":13},{"date":"2026-12-23","condition":"Nuvoloso","conditionCode":"cloudy","minC":6,"maxC":12},{"date":"2026-12-24","condition":"Pioggia","conditionCode":"rain","minC":4,"maxC":9},{"date":"2026-12-25","condition":"Neve","conditionCode":"snow","minC":-1,"maxC":3}]}"""),
    )
    val answer = ChatVmFixture.answer(21, 20, "Ecco le previsioni della settimana.")
      .copy(receipts = listOf(receipt("meteo_settimana", weatherCard)))
    val exchange = Exchange("m20", "Che tempo fa questa settimana?", assistant = answer, run = AnswerSourcesFixture.run(21, AnswerSourceSet.EMPTY))

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(
            LocalFluidMapEngine provides FluidSketchMapEngine(),
            LocalAnswerSourceOpener provides opener,
          ) {
            SessionCard(
              exchange = exchange, live = null, pending = null, orb = false, maxHeight = 900.dp,
              backdrop = rememberGlassBackdrop(), onResolve = { _, _ -> }, onChip = {}, onExpand = {},
            )
          }
        }
      }
    }
    rule.waitForIdle()

    val rootBounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val cardBounds = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("la scheda compatta sta dentro i limiti del pop-up: $cardBounds vs $rootBounds", cardBounds.right <= rootBounds.right + 1f)
    assertHasText("Firenze")
    assertHasText("+1")
  }

  @Test
  fun sessionCardLockedHidesSmartCard() {
    val weatherCard = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":20,"observedAt":"10:00"}"""),
      open = "fluidweather://open/home",
    )
    val answer = ChatVmFixture.answer(22, 21, "Ecco il meteo.")
      .copy(receipts = listOf(receipt("meteo_adesso", weatherCard)))
    val sources = AnswerSourceSet(
      apps = listOf(AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", "fluidweather://open/home", "meteo_adesso")),
    )
    val exchange = Exchange("m21", "Che tempo fa?", assistant = answer, run = AnswerSourcesFixture.run(22, sources))

    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(
            LocalFluidMapEngine provides FluidSketchMapEngine(),
            LocalAnswerSourceOpener provides opener,
          ) {
            SessionCard(
              exchange = exchange, live = null, pending = null, orb = false, maxHeight = 900.dp,
              backdrop = rememberGlassBackdrop(), onResolve = { _, _ -> }, onChip = {}, onExpand = {},
              locked = true,
            )
          }
        }
      }
    }
    rule.waitForIdle()
    assertEquals("SessionCard con locked = true non deve mostrare SmartCardView", 0, count(SMART_CARD_TAG))
  }

  @Test
  fun verifiedTapOpeningUsesOpenerShowsLiveRegionNoticeAndTalkBackActions() {
    var shouldThrow = false
    val gate = CompletableDeferred<Unit>()
    var useGate = false
    val customOpener = object : AnswerSourceOpener {
      val openedApps = mutableListOf<AppSourceRef>()
      override suspend fun receipt(receipt: ToolReceipt): String = "Ricevuta"
      override suspend fun app(source: AppSourceRef): String {
        openedApps += source
        if (useGate) gate.await()
        if (shouldThrow) error("errore finto")
        return "App sorgente aperta"
      }
      override suspend fun web(source: WebSource): String = "Web"
      override suspend fun place(place: PlacePin): String = "Mappa"
    }

    val card = selected(
      SmartCard.WeatherNow("Firenze", "Sereno", "clear", 20.0, "10:00"),
      toolName = "meteo_adesso",
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "fluidweather://open/home?placeId=gps",
    )

    host(openerOverride = customOpener) { SmartCardView(card) }

    // TalkBack sull'albero UNITO: i dettagli dei figli restano leggibili (nessuna contentDescription che li oscura)
    val mergedNode = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode()
    assertTrue(
      "contentDescription esterna non deve oscurare i dettagli fusi della card",
      mergedNode.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty(),
    )
    val mergedText = mergedNode.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    assertTrue("testo fuso completo per TalkBack: $mergedText", "Fluid Weather" in mergedText && "Firenze" in mergedText && "Sereno" in mergedText && "20°" in mergedText)
    val actions = mergedNode.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
    assertTrue("CustomAccessibilityAction di apertura presente: $actions", actions.any { "Apri" in it.label })

    // Tocco verificato -> opener.app con pacchetto e openUri verificati + live region Polite
    rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).performClick()
    rule.waitUntil(5_000) { customOpener.openedApps.isNotEmpty() }
    assertEquals("dev.pampa.fluidweather", customOpener.openedApps.single().appPackage)
    assertEquals("fluidweather://open/home?placeId=gps", customOpener.openedApps.single().uri)

    val noticeNode = rule.onNodeWithTag(SMART_CARD_NOTICE_TAG, useUnmergedTree = true).fetchSemanticsNode()
    assertEquals(LiveRegionMode.Polite, noticeNode.config.getOrNull(SemanticsProperties.LiveRegion))
    rule.onNodeWithText("App sorgente aperta", useUnmergedTree = true).assertExists()

    // Nuovo tocco azzera prima notice (cosi' un nuovo avviso o errore identico viene riannunciato)
    shouldThrow = true
    useGate = true
    actions.first { "Apri" in it.label }.action()
    rule.waitUntil(5_000) { customOpener.openedApps.size == 2 }
    assertEquals("notice precedente azzerato durante Apertura…", 0, count(SMART_CARD_NOTICE_TAG))
    gate.complete(Unit)
    rule.waitUntil(5_000) { count(SMART_CARD_NOTICE_TAG) == 1 }
    rule.onNodeWithText("Fonte non disponibile", useUnmergedTree = true).assertExists()

    // Difesa in profondita': URI malevolo o non verificato viene scartato, e una scheda senza app/sistema non e' apribile
    val evil = selected(
      SmartCard.WeatherNow("Firenze", "Sereno", "clear", 20.0, "10:00"),
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "https://evil.example/phish",
    )
    val evilTarget = smartCardOpenTarget(evil) as? SmartCardOpenTarget.App
    assertNotNull(evilTarget)
    assertEquals("URI non verificato mai inoltrato", null, evilTarget!!.source.uri)

    // CalendarDay NON e' mai apribile, neppure quando la ricevuta ha entities reali da EventiCalendarioTool!
    val realCalendarDay = selected(
      SmartCard.CalendarDay("2026-12-22", listOf(SmartCard.CalendarDay.Event("Riunione", "10:00", "11:00"))),
      toolName = "eventi_calendario",
      appLabel = "Calendario",
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)),
      entities = listOf(
        ToolEntityRef(AnswerSources.SYSTEM_CALENDAR, "event", "42"),
        ToolEntityRef(AnswerSources.SYSTEM_CALENDAR, "event", "43"),
      ),
    )
    assertEquals("CalendarDay con entita' reali non deve aprire un evento arbitrario ne' scrivere Room", null, smartCardOpenTarget(realCalendarDay))

    // CalendarEvent senza openUri verificato (es. id assente/invalido) non e' apribile via Receipt fallback
    val calEventNoUri = selected(
      SmartCard.CalendarEvent("Visita", "2026-12-22", id = null),
      toolName = "evento_crea",
      appLabel = "Calendario",
      openUri = null,
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)),
      entities = listOf(ToolEntityRef(AnswerSources.SYSTEM_CALENDAR, "event", "-1")),
    )
    assertEquals("CalendarEvent senza openUri verificato non deve fare fallback su Receipt", null, smartCardOpenTarget(calEventNoUri))

    // Precedenza app del ponte verificata rispetto a sources grezze android.clock / fluidify
    val bridgeOverClock = selected(
      SmartCard.ClockTimer(60),
      toolName = "custom_timer",
      appPackage = "dev.pampa.customapp",
      appLabel = "Custom App",
      openUri = "customapp://open/1",
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)),
    )
    val bridgeClockTarget = smartCardOpenTarget(bridgeOverClock) as? SmartCardOpenTarget.App
    assertEquals("dev.pampa.customapp", bridgeClockTarget?.source?.appPackage)
    assertEquals("customapp://open/1", bridgeClockTarget?.source?.uri)
    assertEquals(null, bridgeClockTarget?.source?.system)

    val bridgeOverFluidify = selected(
      SmartCard.MusicTrack("Brano", listOf("Artista")),
      toolName = "custom_music",
      appPackage = "dev.pampa.custommusic",
      appLabel = "Custom Music",
      openUri = "custommusic://track/1",
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
    )
    val bridgeMusicTarget = smartCardOpenTarget(bridgeOverFluidify) as? SmartCardOpenTarget.App
    assertEquals("dev.pampa.custommusic", bridgeMusicTarget?.source?.appPackage)
    assertEquals("custommusic://track/1", bridgeMusicTarget?.source?.uri)
    assertEquals(null, bridgeMusicTarget?.source?.system)

    val clockTarget = smartCardOpenTarget(
      selected(SmartCard.ClockTimer(60), appLabel = "Orologio", sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK))),
    ) as? SmartCardOpenTarget.App
    assertEquals(AnswerSources.SYSTEM_CLOCK, clockTarget?.source?.system)

    val calTarget = smartCardOpenTarget(
      selected(
        SmartCard.CalendarEvent("Visita", "2026-12-22", id = "42"),
        appLabel = "Calendario",
        openUri = "content://com.android.calendar/events/42",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CALENDAR)),
      ),
    ) as? SmartCardOpenTarget.App
    assertEquals(AnswerSources.SYSTEM_CALENDAR, calTarget?.source?.system)
    assertEquals("content://com.android.calendar/events/42", calTarget?.source?.uri)
  }

  @Test
  fun mergedTalkBackPreservesDetailsAvoidsDoubleStopOnFileAndSeparatesCharts() {
    val opened = mutableListOf<AppSourceRef>()
    val trackingOpener = object : AnswerSourceOpener {
      override suspend fun receipt(receipt: ToolReceipt): String = "Ricevuta"
      override suspend fun app(source: AppSourceRef): String { opened += source; return "Aperta" }
      override suspend fun web(source: WebSource): String = "Web"
      override suspend fun place(place: PlacePin): String = "Mappa"
    }

    val busCard = selected(
      SmartCard.BusDepartures(
        "Stazione SMN",
        listOf(SmartCard.BusDepartures.Departure("23", "Sorgane", 4, source = "live", lineColor = "#1565C0", delayMinutes = 2)),
      ),
      appPackage = "dev.antigravity.fluidtransit",
      appLabel = "Fluid Transit",
      openUri = "fluidtransit://stop/a1",
    )
    val fileCard = selected(
      SmartCard.FileConverted("contratto.pdf", "pdf", sizeBytes = 2_097_152L, operationId = "op-9"),
      appPackage = "dev.pampa.convert",
      appLabel = "Pampa Convert",
      openUri = "pampaconvert://file/op-9",
    )
    val favGalleryCard = selected(
      SmartCard.GalleryMedia("tramonto.jpg", "photo", width = 4000, height = 3000, place = "Chianti", favorite = true),
      appPackage = "dev.pampa.gallery",
      appLabel = "MyCloud Gallery",
      openUri = "mycloudgallery://item/1",
    )
    val hotHours = selected(
      SmartCard.WeatherHours(
        "Firenze",
        listOf(
          SmartCard.WeatherHours.Hour("12:00", "clear", 26.0, 0),
          SmartCard.WeatherHours.Hour("14:00", "clear", 30.0, 0),
          SmartCard.WeatherHours.Hour("16:00", "clear", 33.0, 10),
          SmartCard.WeatherHours.Hour("18:00", "clear", 29.0, 0),
        ),
      ),
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "fluidweather://open/hours",
    )
    val calDay = selected(
      SmartCard.CalendarDay("2026-12-22", listOf(SmartCard.CalendarDay.Event("Visita", "09:00", "10:00"))),
      appLabel = "Calendario",
    )

    val current = mutableStateOf(busCard)
    val compactState = mutableStateOf(false)
    host(openerOverride = trackingOpener) { SmartCardView(current.value, compact = compactState.value) }

    // 1. BusDepartures cliccabile: albero UNITO conserva linea, destinazione, minuti, "In tempo reale" e ritardo senza ContentDescription che li oscura
    val busMerged = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode()
    assertTrue("BusDepartures non deve avere ContentDescription che oscura il testo fuso", busMerged.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty())
    val busText = busMerged.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    assertTrue("TalkBack legge tutti i dettagli bus: $busText", "23" in busText && "Sorgane" in busText && "4 min" in busText && "In tempo reale" in busText && "2 min di ritardo" in busText)

    // 2. GalleryMedia preferito cliccabile: il cuore non avvelena ContentDescription e TalkBack legge nome, Preferito e luogo
    rule.runOnUiThread { current.value = favGalleryCard; compactState.value = false }
    rule.waitForIdle()
    val galMerged = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode()
    assertTrue("GalleryMedia preferito non deve avere ContentDescription che oscura i metadati", galMerged.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty())
    val galText = galMerged.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    assertTrue("TalkBack legge tutti i metadati media: $galText", "tramonto.jpg" in galText && "Preferito" in galText && "Chianti" in galText)

    // 3. FileConverted cliccabile (esteso e compatto): UNA SOLA fermata cliccabile (nessun doppio stop)
    rule.runOnUiThread { current.value = fileCard; compactState.value = false }
    rule.waitForIdle()
    assertEquals("FileConverted esteso ha una sola fermata cliccabile", 1, rule.onAllNodes(hasClickAction(), useUnmergedTree = false).fetchSemanticsNodes().size)
    val fileText = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
    assertTrue("FileConverted fuso espone nome e formato: $fileText", "contratto.pdf" in fileText && "PDF" in fileText)
    val expectedSize = formatByteSize(2_097_152L)
    assertEquals(
      "FileConverted non deve ripetere la dimensione due volte per TalkBack ($expectedSize): $fileText",
      1,
      fileText.split(expectedSize).size - 1,
    )

    rule.runOnUiThread { compactState.value = true }
    rule.waitForIdle()
    assertEquals("FileConverted compatto ha una sola fermata cliccabile", 1, rule.onAllNodes(hasClickAction(), useUnmergedTree = false).fetchSemanticsNodes().size)

    // 4. WeatherHours cliccabile: intestazione cliccabile separata dal grafico + asse Y senza 0° forzato (26°–33°)
    rule.runOnUiThread { current.value = hotHours; compactState.value = false }
    rule.waitForIdle()
    val cardMerged = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode()
    assertTrue("su card con grafico il contenitore esterno non ingloba il click", cardMerged.config.getOrNull(SemanticsActions.OnClick) == null)
    rule.onNodeWithTag(SMART_CARD_HEADER_TAG, useUnmergedTree = false).performClick()
    rule.waitUntil(5_000) { opened.size == 1 }
    assertEquals("fluidweather://open/hours", opened.single().uri)
    val unmergedTexts = allTexts()
    assertFalse("con fill = false e startAtZero = false, 26°–33° non deve forzare 0° sull'asse Y: $unmergedTexts", "0°" in unmergedTexts)

    // 5. CalendarDay non cliccabile: nessuna contentDescription ridondante sul contenitore esterno
    rule.runOnUiThread { current.value = calDay; compactState.value = false }
    rule.waitForIdle()
    val calMerged = rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = false).fetchSemanticsNode()
    assertTrue(
      "card non cliccabile non deve creare una fermata contentDescription ridondante",
      calMerged.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty(),
    )
  }

  @Test
  fun sameToolMultipleDistinctUrisKeepFontiPillAndLightRainTimerCompactDetails() {
    val firenzeCard = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":18,"observedAt":"10:00"}"""),
      open = "fluidweather://open/home?placeId=1",
    )
    val romaCard = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Roma","condition":"Nuvoloso","conditionCode":"cloudy","temperatureC":21,"observedAt":"10:00"}"""),
      open = "fluidweather://open/home?placeId=2",
    )
    val rFirenze = receipt("meteo_adesso", firenzeCard)
    val rRoma = receipt("meteo_adesso", romaCard)
    val sources = AnswerSourceSet(
      apps = listOf(
        AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", "fluidweather://open/home?placeId=1", "meteo_adesso"),
        AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Roma", "fluidweather://open/home?placeId=2", "meteo_adesso"),
      ),
    )

    val now = System.currentTimeMillis()
    val drizzle = selected(SmartCard.WeatherNowcast("Firenze", "15:00", 5, listOf(0.0, 0.03, 0.02), "Pioviggine"), appLabel = "Fluid Weather")
    val zeroFloat = selected(SmartCard.WeatherNowcast("Firenze", "15:00", 5, listOf(0.0, 1e-50, 0.0)), appLabel = "Fluid Weather")
    val expiredTimer = selected(SmartCard.ClockTimer(600, label = "Pasta", endsAtMillis = now - 3_600_000L), appLabel = "Orologio")
    val activeTimer = selected(SmartCard.ClockTimer(600, label = "Forno", endsAtMillis = now + 3_600_000L), appLabel = "Orologio")
    val compactCards = listOf(
      selected(
        SmartCard.WeatherHours(
          "Firenze",
          (8..13).map { h -> SmartCard.WeatherHours.Hour("%02d:00".format(h), "clear", 10.0 + h, 10) },
        ),
        appLabel = "Fluid Weather",
      ),
      selected(SmartCard.SchoolAverage("Fisica", 8.1, period = "Secondo quadrimestre", gradesCount = 6), appLabel = "ClasseViva"),
      selected(
        SmartCard.WeatherTrip(
          legs = listOf(
            SmartCard.WeatherTrip.Leg("Firenze", "08:00", "clear", temperatureC = 14.0),
            SmartCard.WeatherTrip.Leg("Prato", "08:30", "cloudy", temperatureC = 13.0),
            SmartCard.WeatherTrip.Leg("Bologna", "09:30", "rain", temperatureC = 11.0),
            SmartCard.WeatherTrip.Leg("Modena", "10:15", "rain", temperatureC = 10.0),
          ),
          title = "Emilia",
        ),
        appLabel = "Fluid Weather",
      ),
      selected(
        SmartCard.BusDepartures(
          "SMN",
          (1..4).map { i -> SmartCard.BusDepartures.Departure("$i", "Dest $i", i * 3, source = "live") },
        ),
        appLabel = "Fluid Transit",
      ),
      selected(
        SmartCard.SchoolAgenda("2026-12-22", (1..4).map { i -> SmartCard.SchoolAgenda.Item("Compito $i", "homework") }),
        appLabel = "ClasseViva",
      ),
      selected(
        SmartCard.SchoolTimetable("2026-12-22", (1..5).map { i -> SmartCard.SchoolTimetable.Lesson("0${7 + i}:00", "Materia $i") }),
        appLabel = "ClasseViva",
      ),
      selected(
        SmartCard.CalendarDay("2026-12-22", (1..4).map { i -> SmartCard.CalendarDay.Event("Evento $i", "0${8 + i}:00") }),
        appLabel = "Calendario",
      ),
      selected(
        SmartCard.MusicQueue(
          SmartCard.MusicTrack("Ora", listOf("Artista")),
          (1..4).map { i -> MusicTrackRef("Coda $i", listOf("Artista")) },
        ),
        appLabel = "Fluidify",
      ),
    )

    val phase = mutableStateOf(0)
    host {
      when (phase.value) {
        0 -> AnswerEvidence(listOf(rFirenze, rRoma), sources)
        1 -> SmartCardView(drizzle)
        2 -> SmartCardView(zeroFloat)
        3 -> SmartCardView(expiredTimer)
        4 -> SmartCardView(activeTimer)
        else -> compactCards.forEach { SmartCardView(it, compact = true) }
      }
    }

    // 1. Due letture dello stesso strumento del ponte con URI distinti: 1 scheda (Roma) + Fonti · 2 raggiungibile, zero pillole app duplicate!
    assertEquals(1, count(SMART_CARD_TAG))
    assertHasText("Roma")
    assertEquals("nessuna pillola app duplicata per Fluid Weather", 0, count(ANSWER_SOURCE_APP_TAG))
    assertEquals("pillola Fonti · 2 deve restare visibile per raggiungere il secondo deep link", 1, count(ANSWER_SOURCES_PILL_TAG))
    assertHasText(AnswerSourceTexts.pill(2))

    // 2. Nowcast con pioggia lieve (< 0,05 mm/h) non mostra "0,0 mm/h"
    rule.runOnUiThread { phase.value = 1 }
    rule.waitForIdle()
    assertHasText("Picco < 0,1 mm/h")
    assertFalse("mai Picco 0,0 mm/h", allTexts().any { "0,0 mm/h" in it })

    // 3. Double minuscolo che arrotonda a 0f e' coerente col grafico ("Nessuna pioggia prevista", niente Picco)
    rule.runOnUiThread { phase.value = 2 }
    rule.waitForIdle()
    assertFalse("se Float e' 0f non deve mostrare badge Picco", allTexts().any { it.startsWith("Picco") })
    assertHasText("Nessuna pioggia prevista")

    // 4. ClockTimer scaduto vs futuro
    rule.runOnUiThread { phase.value = 3 }
    rule.waitForIdle()
    assertTrue("timer scaduto deve dire Scaduto: ${allTexts()}", allTexts().any { "Scaduto" in it })
    assertFalse("timer scaduto non deve dire Fine alle", allTexts().any { "Fine alle" in it })

    rule.runOnUiThread { phase.value = 4 }
    rule.waitForIdle()
    assertTrue("timer futuro deve dire Fine: ${allTexts()}", allTexts().any { "Fine" in it })

    // 5. Compact = true su WeatherHours (+N altre ore) e sulle viste non ancora coperte in compatto
    rule.runOnUiThread { phase.value = 5 }
    rule.waitForIdle()
    assertEquals(compactCards.size, count(SMART_CARD_TAG))
    assertHasText("+2 altre ore")
    assertHasText("+2 tappe intermedie")
    assertHasText("+1 altro passaggio")
  }

  @Test
  fun doubleTapGuardPreventsConcurrentOpenAndSameAppAlertDeduplicatesPill() {
    val gate = CompletableDeferred<Unit>()
    val gatedOpener = object : AnswerSourceOpener {
      val calls = mutableListOf<AppSourceRef>()
      override suspend fun receipt(receipt: ToolReceipt): String = "Ricevuta"
      override suspend fun app(source: AppSourceRef): String {
        calls += source
        gate.await()
        return "App aperta"
      }
      override suspend fun web(source: WebSource): String = "Web"
      override suspend fun place(place: PlacePin): String = "Mappa"
    }

    val weatherNow = ToolCard(
      "weather", "now", 1,
      obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":20,"observedAt":"10:00"}"""),
      open = "fluidweather://open/home",
    )
    val weatherAlert = ToolCard(
      "weather", "alert", 1,
      obj("""{"place":"Firenze","event":"Vento forte","severity":"severe","source":"Protezione Civile"}"""),
      open = "fluidweather://open/home",
    )
    val rNow = receipt("meteo_adesso", weatherNow)
    val rAlert = ToolReceipt(
      operationId = "op-alert-1",
      toolName = "meteo_allerta",
      text = "allerta",
      result = ToolResultDetails(
        outcome = ToolOutcome.COMPLETED,
        operation = ToolOperationRef("op-alert-1", "dev.pampa.fluidweather"),
        card = weatherAlert,
      ),
      updatedAtMillis = 1_700_000_000_000L,
    )
    val sources = AnswerSourceSet(
      apps = listOf(
        AppSourceRef("dev.pampa.fluidweather", "Fluid Weather", "Firenze", "fluidweather://open/home", "meteo_adesso"),
      ),
    )

    host(openerOverride = gatedOpener) { AnswerEvidence(listOf(rNow, rAlert), sources) }

    // WeatherAlert vince e copre la pillola duplicata della stessa app/URI
    assertEquals(1, count(SMART_CARD_TAG))
    rule.onNodeWithTag("smart-card-weather-alert", useUnmergedTree = true).assertExists()
    assertEquals("nessuna pillola duplicata per Fluid Weather", 0, count(ANSWER_SOURCE_APP_TAG))

    // Doppio tocco ravvicinato durante apertura in corso -> una sola chiamata a opener.app
    rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(SMART_CARD_TAG, useUnmergedTree = true).performClick()
    rule.waitUntil(5_000) { gatedOpener.calls.size == 1 }
    rule.onNodeWithText("Apertura…", useUnmergedTree = true).assertExists()
    assertEquals("guardia anti-doppio tocco", 1, gatedOpener.calls.size)

    gate.complete(Unit)
    rule.waitUntil(5_000) {
      rule.onAllNodes(hasTestTag(SMART_CARD_NOTICE_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithText("App aperta", useUnmergedTree = true).assertExists()
  }

  /** Finestra piu' alta: la scheda dell'autobus ha una riga in piu' («Letto alle…») e l'ultima finiva sotto il bordo. */
  @Test
  @Config(qualifiers = "w400dp-h2000dp-xxhdpi")
  fun largeFontScale200AndReducedMotionComposeCleanlyWithoutOverlap() {
    val cards = listOf(
      selected(
        SmartCard.WeatherNow("Firenze Centro Storico", "Temporale con raffiche", "thunderstorm", 18.5, "14:20", feelsLikeC = 16.0, rainProbability = 90),
        appLabel = "Fluid Weather",
      ),
      selected(
        SmartCard.WeatherNowcast("Firenze", "15:00", 1, List(180) { i -> if (i % 10 == 0) 6.5 else 0.3 }, "Pioggia a tratti"),
        appLabel = "Fluid Weather",
      ),
      selected(
        SmartCard.BusDepartures(
          "Stazione Santa Maria Novella",
          listOf(SmartCard.BusDepartures.Departure("C2", "Piazza Beccaria", 0, source = "live", lineColor = "#D32F2F", delayMinutes = 4)),
        ),
        appLabel = "Fluid Transit",
      ),
      selected(
        SmartCard.ClockTimer(3665, label = "Forno arrosto", endsAtMillis = 1_700_003_665_000L),
        appLabel = "Orologio",
        sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_CLOCK)),
      ),
      selected(
        SmartCard.StoreApp("Fluid Weather", "dev.pampa.fluidweather", "2.4.0", channel = "stable", status = "downloading", progress = 42.0),
        appLabel = "Pampa Store",
      ),
    )

    host(fontScale = 2.0f, reducedMotion = true) {
      cards.forEach { SmartCardView(it) }
    }

    val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
    val renderedCards = rule.onAllNodes(hasTestTag(SMART_CARD_TAG), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(cards.size, renderedCards.size)
    renderedCards.forEach { node ->
      assertNotNull(node.boundsInRoot)
      assertTrue("scheda non esce a destra al 200%: ${node.boundsInRoot} vs $root", node.boundsInRoot.right <= root.right + 1f)
      assertTrue("scheda con altezza positiva: ${node.boundsInRoot}", node.boundsInRoot.height > 0f)
    }
    // Verifica che le schede non si sovrappongano verticalmente
    renderedCards.zipWithNext().forEach { (topCard, bottomCard) ->
      assertTrue("nessuna sovrapposizione verticale: ${topCard.boundsInRoot} vs ${bottomCard.boundsInRoot}", topCard.boundsInRoot.bottom <= bottomCard.boundsInRoot.top + 1f)
    }
  }
}
