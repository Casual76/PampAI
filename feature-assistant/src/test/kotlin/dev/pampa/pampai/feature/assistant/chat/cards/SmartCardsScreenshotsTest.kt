package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolSourceRef
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAmbientSurface
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.pampa.pampai.core.assistant.cards.MusicTrackRef
import dev.pampa.pampai.core.assistant.cards.SelectedSmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.feature.assistant.chat.FakeSourceOpener
import dev.pampa.pampai.feature.assistant.chat.LocalAnswerSourceOpener
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.7b (Tappa 2) · Catture Roborazzi delle schede intelligenti con dati estremi nei 4 modi
 * (Liquid/Classic × Chiaro/Scuro). Esclusa dalle run normali da `feature-assistant/build.gradle`
 * (`*Screenshots*` escluso senza `-Pscreenshots`); i PNG finiscono in `SCREENSHOT_DIR` o `build/screenshots`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2050dp-xxhdpi")
class SmartCardsScreenshotsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }

  private fun selected(
    card: SmartCard,
    appPackage: String? = null,
    appLabel: String? = null,
    openUri: String? = null,
    sources: List<ToolSourceRef> = emptyList(),
  ) = SelectedSmartCard(
    card = card,
    receipt = ToolReceipt(
      operationId = "shot-${card.domain}-${card.view}",
      toolName = "${card.domain}_${card.view}",
      text = "esito",
      result = ToolResultDetails(ToolOutcome.COMPLETED, sources = sources),
      updatedAtMillis = 1_700_000_000_000L,
    ),
    appPackage = appPackage,
    appLabel = appLabel,
    openUri = openUri,
  )

  private val sampleCards: List<SelectedSmartCard> = listOf(
    selected(
      SmartCard.WeatherAlert(
        place = "San Casciano in Val di Pesa",
        event = "Temporali forti e grandinate diffuse",
        severity = "extreme",
        source = "Protezione Civile Toscana",
        from = "2026-12-22T14:00:00+01:00",
        to = "2026-12-22T22:00:00+01:00",
        area = "Valdarno inferiore e colline fiorentine",
      ),
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "fluidweather://open/home",
    ),
    selected(
      SmartCard.WeatherHours(
        place = "Firenze",
        hours = List(12) { h ->
          SmartCard.WeatherHours.Hour(
            time = String.format(Locale.ROOT, "%02d:00", 8 + h),
            conditionCode = if (h % 3 == 0) "rain" else "partly_cloudy",
            temperatureC = 9.0 + h * 1.1,
            rainProbability = if (h % 3 == 0) 70 else 15,
          )
        },
      ),
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "fluidweather://open/hourly",
    ),
    selected(
      SmartCard.WeatherNowcast(
        place = "Firenze",
        from = "15:00",
        stepMinutes = 1,
        rainMmH = List(180) { i -> if (i in 30..75) 8.5 else if (i in 76..110) 2.2 else 0.0 },
        summary = "Rovescio intenso fra 30 minuti, poi schiarite",
      ),
      appPackage = "dev.pampa.fluidweather",
      appLabel = "Fluid Weather",
      openUri = "fluidweather://open/nowcast",
    ),
    selected(
      SmartCard.BusDepartures(
        stopName = "Stazione Santa Maria Novella",
        departures = listOf(
          SmartCard.BusDepartures.Departure("23", "Sorgane", 0, source = "live", lineColor = "#1565C0", delayMinutes = 3),
          SmartCard.BusDepartures.Departure("C1", "Parterre", 6, source = "estimated", lineColor = "#FFEB3B", delayMinutes = -1),
          SmartCard.BusDepartures.Departure("14", "Careggi Ospedale", 14, source = "scheduled", lineColor = "#2E7D32"),
        ),
      ),
      appPackage = "dev.antigravity.fluidtransit",
      appLabel = "Fluid Transit",
      openUri = "fluidtransit://stop/a1b2c3d4",
    ),
    selected(
      SmartCard.SchoolGrade(
        subject = "Matematica e Fisica",
        date = "2026-12-18",
        valueLabel = "8½",
        numericValue = 8.5,
        description = "Verifica scritta di analisi matematica sugli integrali",
        kind = "written",
        countsInAverage = false,
      ),
      appLabel = "ClasseViva",
    ),
    selected(
      SmartCard.MusicQueue(
        nowPlaying = SmartCard.MusicTrack("Shine On You Crazy Diamond", listOf("Pink Floyd"), album = "Wish You Were Here", durationMs = 812_000L),
        next = listOf(MusicTrackRef("Welcome to the Machine", listOf("Pink Floyd"))),
      ),
      appPackage = AnswerSources.FLUIDIFY_PACKAGE,
      appLabel = "Fluidify",
      sources = listOf(ToolSourceRef(AnswerSources.SYSTEM_FLUIDIFY)),
    ),
    selected(
      SmartCard.StoreApp(
        name = "Fluid Weather",
        packageName = "dev.pampa.fluidweather",
        version = "2.4.0-beta.3",
        channel = "beta",
        state = "Scaricamento pacchetto firmato",
        progress = 68.0,
        status = "downloading",
      ),
      appPackage = "dev.pampa.store",
      appLabel = "Pampa Store",
    ),
  )

  private fun shoot(name: String, mode: ThemeMode, glassModel: FluidGlassModel) {
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides glassModel,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalAnswerSourceOpener provides FakeSourceOpener(),
        ) {
          FluidAmbientSurface(FluidAmbient(FluidHeroTone.Primary)) {
            Column(
              Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              sampleCards.forEach { SmartCardView(it) }
            }
          }
        }
      }
    }
    rule.waitForIdle()
    rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath)
  }

  @Test fun smartCardsLiquidLight() = shoot("smart-cards-liquid-light", ThemeMode.LIGHT, FluidGlassModel.Liquid)
  @Test fun smartCardsLiquidDark() = shoot("smart-cards-liquid-dark", ThemeMode.DARK, FluidGlassModel.Liquid)
  @Test fun smartCardsClassicLight() = shoot("smart-cards-classic-light", ThemeMode.LIGHT, FluidGlassModel.Classic)
  @Test fun smartCardsClassicDark() = shoot("smart-cards-classic-dark", ThemeMode.DARK, FluidGlassModel.Classic)
}
