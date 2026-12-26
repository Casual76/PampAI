package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.map.FluidMapTags
import dev.antigravity.fluidengine.map.FluidSketchMapEngine
import dev.antigravity.fluidengine.map.LocalFluidMapEngine
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7a · La cartolina della mappa sotto la risposta: `FluidMapPostcard` dell'engine (nelle prove col disegno,
 * senza rete), 160 dp in chat e piu' bassa nel pop-up, apribile a un tocco; TalkBack legge il nome del luogo, mai le
 * coordinate; con coordinate non valide non c'e' (e non si rompe niente).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class AnswerMapPostcardTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val opener = FakeSourceOpener()

  private fun host(content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          CompositionLocalProvider(LocalFluidMapEngine provides FluidSketchMapEngine(), LocalAnswerSourceOpener provides opener) {
            content()
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun postcardHeight(): Float =
    rule.onNodeWithTag(FluidMapTags.Postcard, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height

  private fun px(dp: Dp): Float = with(rule.density) { dp.toPx() }

  /** 2.0.2 (engine E-333) · La cartella dell'engine e' davvero quella che `ChatLeftovers` svuota (li' il nome e' scritto a mano). */
  @Test
  fun drawnPostcardIsForgotten() {
    val app = rule.activity.applicationContext
    val folder = java.io.File(app.cacheDir, "fluid-map").apply { deleteRecursively() }
    fun drawn() = folder.listFiles { f -> f.name.endsWith(".img") }.orEmpty().size
    dev.antigravity.fluidengine.map.FluidMapSnapshots.clearMemory()
    installLiveCaches(app)
    assertFalse("gli indirizzi delle mappe nel registro", Class.forName("org.maplibre.android.http.HttpLogger").getField("logEnabled").getBoolean(null))
    try {
      host { AnswerMapPostcard(AnswerSourcesFixture.place) }
      rule.waitUntil(10_000) { drawn() > 0 }
      assertTrue(dev.pampa.pampai.core.assistant.chat.ChatLeftovers(app).clearAll())
      assertEquals(0, drawn())
    } finally {
      dev.pampa.pampai.core.assistant.chat.ChatLeftovers.live = null
    }
  }

  @Test
  fun postcardOpensThePlace() {
    host { AnswerMapPostcard(AnswerSourcesFixture.place) }
    assertEquals(px(AnswerMapHeight), postcardHeight(), 1f)
    val description = rule.onNodeWithTag(FluidMapTags.Postcard).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
    assertTrue("il nome del luogo: $description", "Piazza della Signoria" in description)
    assertFalse("mai le coordinate: $description", "43.7" in description || "43,7" in description)
    rule.onNodeWithText("Firenze", useUnmergedTree = true).assertExists()
    rule.onNodeWithTag(FluidMapTags.Postcard).performClick()
    rule.waitUntil(5_000) { opener.places.isNotEmpty() }
    assertEquals(listOf(AnswerSourcesFixture.place), opener.places.toList())
    rule.onNodeWithText("Mappa aperta", useUnmergedTree = true).assertExists()
  }

  @Test
  fun compactPostcardIsLower() {
    host { AnswerMapPostcard(AnswerSourcesFixture.place, height = AnswerMapCompactHeight) }
    assertEquals(px(AnswerMapCompactHeight), postcardHeight(), 1f)
    assertTrue(AnswerMapCompactHeight < AnswerMapHeight)
  }

  @Test
  fun invalidPlaceDrawsNothing() {
    host {
      AnswerMapPostcard(PlacePin(91.0, 11.2558, "Fuori scala"))
      AnswerMapPostcard(PlacePin(0.0, 0.0, "Sentinella"))
    }
    rule.onNodeWithTag(ANSWER_MAP_TAG, useUnmergedTree = true).assertDoesNotExist()
    rule.onNodeWithTag(FluidMapTags.Postcard, useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun lockedAnswerHasNoPostcard() {
    host { AnswerEvidence(emptyList(), AnswerSourcesFixture.all, locked = true) }
    rule.onNodeWithTag(FluidMapTags.Postcard, useUnmergedTree = true).assertDoesNotExist()
  }
}
