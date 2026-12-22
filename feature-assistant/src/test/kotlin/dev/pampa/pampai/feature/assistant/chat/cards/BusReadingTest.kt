package dev.pampa.pampai.feature.assistant.chat.cards

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.receipts.ClockReceipts
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.today.TodayTile
import dev.pampa.pampai.feature.assistant.chat.AnswerEvidence
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.chat.RECEIPT_ROW_TAG
import dev.pampa.pampai.feature.assistant.chat.TodayStrip
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Un autobus letto prima non si presenta come «Adesso, in tempo reale»; un timer si dice una volta sola. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class BusReadingTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val zone = ZoneId.systemDefault()
  private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
  private val read = at("2026-12-21T07:42:00")
  @Volatile private var now = read
  private val clock = CardClock { now }

  private val busCard = ToolCard("bus", "departures", 1, Json.parseToJsonElement(
    """{"stopName":"Fermata di prova","departures":[{"line":"23","destination":"Capolinea A","minutes":0,"source":"live","delayMinutes":3},{"line":"14","destination":"Capolinea B","minutes":6,"source":"live","delayMinutes":-2}]}""",
  ).jsonObject)

  private fun receipt(readAt: Long, freshness: ToolFreshness? = null) = ToolReceipt("op-bus", "bus_prossimi_passaggi", "esito",
    ToolResultDetails(ToolOutcome.COMPLETED, sources = listOf(ToolSourceRef("app")), freshness = freshness, card = busCard), updatedAtMillis = readAt)

  private fun show(content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalCardClock provides clock, LocalAnswerSourceOpener provides FakeSourceOpener()) {
          SessionModalRoot(1L) { Column(Modifier.padding(16.dp)) { content() } }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size

  private fun pass(time: Duration) {
    shadowOf(Looper.getMainLooper()).idle()
    rule.mainClock.advanceTimeBy(time.toMillis())
    rule.waitForIdle()
  }

  private fun assertOld(label: String) {
    assertEquals(1, count(label))
    listOf("Adesso", "In tempo reale", "6 min", "In orario").forEach { assertEquals("«$it» su orari vecchi", 0, count(it)) }
    assertEquals("al posto dei minuti, l'ora del passaggio", 1, count("07:48"))
  }

  @Test fun freshReadingSaysNowAndWhen() {
    show { AnswerEvidence(listOf(receipt(read)), AnswerSourceSet()) }
    listOf("Letto alle 07:42", "Adesso", "6 min", "3 min di ritardo", "2 min di anticipo").forEach { assertEquals(it, 1, count(it)) }
    assertEquals(2, count("In tempo reale"))
  }

  @Test fun yesterdaysBusIsNotNow() {
    now = read + 26 * 3_600_000L
    show { AnswerEvidence(listOf(receipt(read)), AnswerSourceSet()) }
    assertOld("Letto ieri alle 07:42")
  }

  /** La schermata resta aperta: la scheda invecchia da sola. */
  @Test fun cardAgesWhileOnScreen() {
    show { AnswerEvidence(listOf(receipt(read)), AnswerSourceSet()) }
    assertEquals(1, count("Adesso"))
    now = read + 3 * 60_000L
    pass(Duration.ofSeconds(11))
    assertOld("Letto alle 07:42")
  }

  /** Tre schede fresche, un orologio solo; diventate vecchie, non sveglia piu' niente. */
  @Test fun oneClockForAllAndStillWhenAllAreOld() {
    var kinds by mutableStateOf(3)
    show { repeat(kinds) { i -> AnswerEvidence(listOf(receipt(read - (2 - i) * 30_000L)), AnswerSourceSet()) } }
    assertEquals(3, count("Adesso"))
    val asleep = clock.beatsSoFar
    pass(Duration.ofSeconds(10))
    assertEquals("un battito ogni dieci secondi, non uno per scheda", 1, clock.beatsSoFar - asleep)
    // La prima, che faceva battere l'orologio, invecchia: le altre due vanno avanti.
    now = read + 65_000L
    pass(Duration.ofSeconds(11))
    assertEquals("la prima era stata letta un minuto prima", 2, count("Adesso"))
    now = read + 10 * 60_000L
    pass(Duration.ofSeconds(11))
    assertEquals(0, count("Adesso"))
    val stopped = clock.beatsSoFar
    pass(Duration.ofMinutes(5))
    assertEquals("tutte vecchie: fermo", stopped, clock.beatsSoFar)
    kinds = 1
    rule.waitForIdle()
    pass(Duration.ofMinutes(1))
    assertEquals(stopped, clock.beatsSoFar)
  }

  /** «Oggi» crede all'ora di lettura detta dall'app, non a quella in cui l'ha chiesta. */
  @Test fun todayStripUsesTheSourcesOwnTime() {
    val tile = TodayTile("trasporti", SmartCard.BusDepartures("Fermata di prova", listOf(
      SmartCard.BusDepartures.Departure("23", "Capolinea A", 0, source = "live"),
      SmartCard.BusDepartures.Departure("14", "Capolinea B", 6, source = "live"))), null, "Trasporti", "Quando passa?", null, readAtMillis = read)
    now = read + 5 * 60_000L
    show { TodayStrip(TodaySnapshot(listOf(tile), now), {}) }
    assertOld("Letto alle 07:42")
  }

  /** L'app torna davanti dopo un po': gli orari vecchi non si vedono come nuovi nemmeno per un attimo. */
  @Test fun cardAgesWhenComingBack() {
    show { AnswerEvidence(listOf(receipt(read)), AnswerSourceSet()) }
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    now = read + 20 * 60_000L
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    pass(Duration.ZERO)
    assertOld("Letto alle 07:42")
  }

  /** Una scheda di cui non si sa l'ora non finge di essere fresca. */
  @Test fun unknownTimeIsNeverFresh() {
    show { AnswerEvidence(listOf(receipt(0L)), AnswerSourceSet()) }
    assertEquals(1, count(BUS_READ_UNKNOWN))
    listOf("Adesso", "In tempo reale", "6 min", "Letto").forEach { assertEquals(it, 0, count(it)) }
  }

  @Test fun todayStripAgesToo() {
    val tile = TodayTile("trasporti", SmartCard.BusDepartures("Fermata di prova", listOf(
      SmartCard.BusDepartures.Departure("23", "Capolinea A", 0, source = "live"),
      SmartCard.BusDepartures.Departure("14", "Capolinea B", 6, source = "live"))), null, "Trasporti", "Quando passa?", null)
    show { TodayStrip(TodaySnapshot(listOf(tile), read), {}) }
    assertEquals(1, count("Adesso"))
    now = read + 5 * 60_000L
    pass(Duration.ofSeconds(11))
    assertOld("Letto alle 07:42")
  }

  @Test fun wordsAndLimits() {
    assertEquals(BusReading(true, "Letto alle 07:42"), busReading(read, read + 119_000, zone))
    assertEquals(BusReading(false, "Letto alle 07:42"), busReading(read, read + 120_000, zone))
    assertEquals("Letto il 21 dic alle 07:42", busReading(read, at("2026-12-29T09:00:00"), zone).label)
    assertEquals("Letto il 21 dic 2026 alle 07:42", busReading(read, at("2027-01-05T09:00:00"), zone).label)
    // L'orologio tirato indietro: non si sa piu' quanto e' vecchia, quindi non e' fresca.
    assertEquals(false, busReading(read, read - 10 * 60_000L, zone).fresh)
    assertNull(busEta(5, null, fresh = false))
    // Vince l'ora detta dall'app, se e' prima di quella in cui la risposta e' stata salvata.
    assertEquals(read - 60_000L, busReadAt(receipt(read, ToolFreshness(observedAtMillis = read - 60_000L))))
    assertEquals(read, busReadAt(receipt(read)))
    assertNull(busReadAt(receipt(0L)))
  }

  @Test fun timerIsSaidOnce() {
    val out = ClockReceipts.timer(600, "Pasta")
    val timer = ToolReceipt("op-timer", "timer_crea", out.text, requireNotNull(out.result), now, isWrite = true)
    show { AnswerEvidence(listOf(timer), AnswerSourceSet()) }
    assertEquals(1, count("Pasta"))
    assertEquals(0, count("600"))
    assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(RECEIPT_ROW_TAG)).fetchSemanticsNodes().size)
  }

  /** Se l'esito e' dubbio la riga resta: lo dice solo lei. E la durata e' in parole, non in secondi. */
  @Test fun doubtfulTimerKeepsItsRow() {
    val out = ClockReceipts.timer(600, "Pasta")
    val details = requireNotNull(out.result).copy(outcome = ToolOutcome.UNCERTAIN, error = ToolError("prova", "Non so se è partito."))
    val timer = ToolReceipt("op-timer", "timer_crea", out.text, details, now, isWrite = true)
    show { AnswerEvidence(listOf(timer), AnswerSourceSet()) }
    assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasTestTag(RECEIPT_ROW_TAG)).fetchSemanticsNodes().isNotEmpty())
    assertEquals(1, count("Durata richiesta: 10 min."))
    assertEquals(0, count("600"))
  }
}
