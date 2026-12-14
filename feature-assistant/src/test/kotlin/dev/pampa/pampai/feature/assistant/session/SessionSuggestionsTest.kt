package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.bridge.RemoteAvailability
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.screen.AssistWindow
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.8a · Le bolle dei suggerimenti sopra il campo del pop-up: poche e utili, dallo schermo e dalle app Pampa
 * collegate e pronte, con l'app a cui servono; **mai** sul telefono bloccato; un tocco chiede subito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class SessionSuggestionsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val weather = SessionRig.app("dev.pampa.weather", "Fluid Weather", "meteo")
  private val school = SessionRig.app("dev.antigravity.classevivaexpressive", "ClasseViva Expressive", "cv")
  private val bus = SessionRig.app("dev.pampa.bus", "Bus", "trasporti")
  private val notes = SessionRig.app("dev.pampa.quaderno", "Quaderno", "quaderno")
  private val music = SessionRig.app("dev.pampa.fluidify", "Fluidify", "fluidify")
  private val notReady = SessionRig.app("dev.pampa.mail", "Posta", "mail", RemoteAvailability.NOT_READY)
  private val noPermission = SessionRig.app("dev.pampa.archive", "Archivio", "archive", RemoteAvailability.NO_PERMISSION)

  private fun screen(packageName: String? = "dev.pampa.weather", screenshot: Boolean = true) = ScreenContextStore.Snapshot(
    shownAtMillis = 1L,
    screenshot = if (screenshot) Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888) else null,
    windows = listOf(AssistWindow(packageName, null, listOf("Domani pioggia"))),
  )

  @Test fun screenAndReadyAppsGiveContextualBubbles() {
    val out = SessionSuggestions.build(screen(), listOf(music, notReady, weather, school, noPermission, bus, notes), locked = false)
    assertEquals(SessionSuggestions.MaxCount, out.size)
    // Prima lo schermo: l'app in primo piano e collegata, poi «Riassumi lo schermo» con la sua icona.
    assertEquals("screen-app:dev.pampa.weather", out[0].id)
    assertEquals("dev.pampa.weather", out[0].packageName)
    assertEquals("screen", out[1].id)
    assertEquals("dev.pampa.weather", out[1].packageName)
    // Poi le app pronte, in ordine stabile, ognuna con il suo pacchetto (l'icona vera).
    assertTrue(out.drop(2).all { it.packageName != null && it.id.startsWith("app:") })
    val packages = out.mapNotNull { it.packageName }.toSet()
    assertTrue("nessuna app non pronta", "dev.pampa.mail" !in packages && "dev.pampa.archive" !in packages)
  }

  @Test fun onlyReadyAppsOneBubblePerDomain() {
    val twin = SessionRig.app("dev.pampa.weather.prova", "Fluid Weather prova", "meteo")
    val out = SessionSuggestions.build(ScreenContextStore.Snapshot(), listOf(notReady, noPermission, weather, twin, school), locked = false)
    assertEquals(listOf("Compiti per domani", "Che tempo fa?", "Metti un timer"), out.map { it.label })
    assertEquals(listOf("dev.antigravity.classevivaexpressive", "dev.pampa.weather", null), out.map { it.packageName })
    assertEquals("Che compiti ho per domani?", out[0].prompt)
  }

  @Test fun unknownDomainAsksTheApp() {
    val other = SessionRig.app("dev.pampa.cucina", "Ricette", "cucina")
    val out = SessionSuggestions.build(ScreenContextStore.Snapshot(), listOf(other), locked = false)
    assertEquals("Chiedi a Ricette", out.first().label)
    assertEquals("dev.pampa.cucina", out.first().packageName)
  }

  @Test fun nothingKnownGivesAtMostTwoSystemBubbles() {
    val out = SessionSuggestions.build(ScreenContextStore.Snapshot(), emptyList(), locked = false)
    assertEquals(listOf("Metti un timer", "Che tempo fa?"), out.map { it.label })
    assertTrue(out.all { it.packageName == null })
  }

  @Test fun lockedPhoneGivesNoBubblesAtAll() {
    val apps = listOf(weather, school, bus, notes, music)
    assertTrue(SessionSuggestions.build(screen(), apps, locked = true).isEmpty())
    assertTrue(SessionSuggestions.build(ScreenContextStore.Snapshot(), emptyList(), locked = true).isEmpty())
    // Anche quando e' il sistema a dire dopo che lo schermo bloccato e' davanti.
    assertTrue(SessionSuggestions.build(screen().copy(lockscreen = true), apps, locked = false).isEmpty())
  }

  @Test fun tapOnBubbleAsksTheModelRightAway() {
    val asked = mutableListOf<String>()
    val suggestions = SessionSuggestions.build(ScreenContextStore.Snapshot(), listOf(weather), locked = false)
    rule.setContent { PampaiTheme(EngineSettings()) { SessionSuggestionsRow(suggestions, onAsk = { asked += it }) } }
    rule.onNodeWithTag(SessionSuggestionTags.bubble("app:dev.pampa.weather")).performClick()
    rule.waitForIdle()
    assertEquals(listOf("Che tempo fa oggi?"), asked)
    // Ogni bolla e' un pulsante alto almeno 48 dp, col nome detto da TalkBack.
    val bubbles = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).fetchSemanticsNodes()
    assertEquals(suggestions.size, bubbles.size)
    val density = rule.density
    bubbles.forEach { node -> assertTrue(node.size.height >= with(density) { 48.dp.roundToPx() }) }
  }

  @Test fun domainAliasesDeduplicateToOneBubble() {
    val meteo = SessionRig.app("dev.pampa.meteo", "Meteo IT", "meteo")
    val weatherEn = SessionRig.app("dev.pampa.weather", "Weather EN", "weather")
    val out = SessionSuggestions.build(ScreenContextStore.Snapshot(), listOf(meteo, weatherEn), locked = false)
    val weatherBubbles = out.filter { it.label == "Che tempo fa?" }
    assertEquals("N-4: alias dello stesso dominio producono una sola bolla", 1, weatherBubbles.size)
  }
}
