package dev.pampa.pampai.feature.assistant.chat

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6c · I movimenti del campo: la domanda che passa dal campo alla bolla con un movimento solo (C10), con la molla
 * `FluidMotion.standard()` e subito al suo posto con «Riduci movimento»; la consegna animata di una foto (P-07,
 * `FluidDeliveryThumbnailEffect`) che finisce in tutti e due i modi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FieldMotionTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun riseClaimsOnlyFirstNewQuestion() {
    val rise = FieldRise()
    assertFalse("senza invio niente sale", rise.claim(5L))
    rise.arm(setOf(1L, 3L))
    assertFalse("una domanda gia' vista non sale", rise.claim(3L))
    assertTrue("la prima nuova sale", rise.claim(5L))
    assertFalse("una volta sola", rise.claim(7L))
    // In coda: sale la bolla in coda arrivata dopo quelle che c'erano, non la riga salvata.
    rise.arm(setOf(1L), queued = 2)
    assertFalse(rise.claim(9L))
    assertFalse(rise.claimQueued(1))
    assertTrue(rise.claimQueued(2))
    // La chat nuova: la domanda viva sale, la sua riga salvata dopo no.
    rise.arm(emptySet())
    assertTrue(rise.claimLive())
    assertFalse(rise.claim(1L))
    // Una chat nuova che aspetta un posto: sale la bolla in coda, e alla partenza quella viva non risale.
    rise.arm(emptySet())
    assertTrue(rise.claimQueued(0))
    assertFalse(rise.claimLive())
  }

  @Test fun riseUsesStandardSpringOrSnap() {
    assertEquals(FluidMotion.standard<Float>(), fieldRiseSpec(reduced = false))
    assertTrue(fieldRiseSpec(reduced = false) is SpringSpec<*>)
    assertTrue(fieldRiseSpec(reduced = true) is SnapSpec<*>)
  }

  private fun remaining(): Float = rule.onNodeWithTag("bolla", useUnmergedTree = true).fetchSemanticsNode().config[FieldRiseRemaining]

  private fun mountRise(reduced: Boolean) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current) {
          Box(Modifier.fieldRise(rising = true).testTag("bolla").size(80.dp))
        }
      }
    }
  }

  @Test fun riseMovesFromFieldToBubble() {
    mountRise(reduced = false)
    rule.mainClock.advanceTimeByFrame()
    val start = remaining()
    assertTrue("parte dal campo: $start", start > 0.5f)
    rule.mainClock.advanceTimeBy(80)
    val middle = remaining()
    assertTrue("a meta' strada: $middle", middle in 0f..start)
    rule.mainClock.advanceTimeBy(1_500)
    assertEquals("arrivata", 0f, remaining(), 0.01f)
  }

  /** La chat nuova prende il suo id a metà salita: la riga salvata continua la stessa salita, senza salti. */
  @Test fun savedBubbleContinuesLiveRise() {
    val rise = FieldRise()
    rise.arm(emptySet())
    val saved = androidx.compose.runtime.mutableStateOf(false)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        if (saved.value) Box(Modifier.fieldRise(androidx.compose.runtime.remember { rise.savedFlight(1L) }).testTag("bolla").size(80.dp))
        else Box(Modifier.fieldRise(androidx.compose.runtime.remember { rise.liveFlight() }).testTag("bolla").size(80.dp))
      }
    }
    val seen = mutableListOf<Float>()
    repeat(40) { frame ->
      if (frame == 6) saved.value = true
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeByFrame()
      seen += remaining()
    }
    assertTrue("a metà strada quando cambia: $seen", seen[6] in 0.1f..0.95f)
    assertTrue("sempre verso il suo posto: $seen", seen.zipWithNext().all { (a, b) -> b <= a && a - b < 0.25f })
    assertEquals(0f, seen.last(), 0.01f)
    assertEquals("nessun'altra la riprende", null, rise.savedFlight(2L))
  }

  @Test fun riseSnapsWithReducedMotion() {
    mountRise(reduced = true)
    rule.mainClock.advanceTimeByFrame()
    assertEquals("subito al suo posto", 0f, remaining(), 0.001f)
  }

  private fun delivery(reduced: Boolean): Pair<FieldDelivery, () -> Boolean> {
    val file = File(rule.activity.cacheDir, "consegna-${System.nanoTime()}.png").apply { writeBytes(ByteArray(32) { 3 }) }
    val delivery = FieldDelivery(Uri.fromFile(file), image = true)
    var finished = false
    rule.setContent {
      PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current) {
          DeliveryTile(delivery) { finished = true }
        }
      }
    }
    rule.waitForIdle()
    return delivery to { finished }
  }

  @Test fun deliveryEffectEndsWithMotion() {
    val (delivery, finished) = delivery(reduced = false)
    rule.onNodeWithTag(DELIVERY_TAG, useUnmergedTree = true).assertExists()
    rule.runOnUiThread { delivery.state.updateProgress(0.5f) }
    rule.mainClock.advanceTimeBy(300)
    rule.runOnUiThread { delivery.state.finish(true) }
    rule.mainClock.advanceTimeBy(3_000)
    rule.waitForIdle()
    assertTrue("la consegna esce e lo dice", finished())
  }

  @Test fun deliveryEffectEndsReducedMotion() {
    val (delivery, finished) = delivery(reduced = true)
    rule.onNodeWithTag(DELIVERY_TAG, useUnmergedTree = true).assertExists()
    rule.runOnUiThread { delivery.state.finish(true) }
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    assertTrue("anche col movimento ridotto finisce", finished())
  }
}
