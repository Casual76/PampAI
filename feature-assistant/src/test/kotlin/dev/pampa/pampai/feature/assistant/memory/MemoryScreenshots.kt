package dev.pampa.pampai.feature.assistant.memory

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class MemoryScreenshots {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }

  private val now = System.currentTimeMillis()
  private val memories = listOf(
    AiMemory("1", "La fermata di casa è Piazza Fittizia", source = AiMemorySource.Manual, createdAtMillis = now - 86_400_000L * 3, pinned = true),
    AiMemory("2", "Preferisce risposte concise", source = AiMemorySource.chat(1L), createdAtMillis = now - 86_400_000L * 10),
    AiMemory("3", "È in 4Z al liceo immaginario", source = AiMemorySource.app("dev.antigravity.classevivaexpressive", "ClasseViva"), createdAtMillis = now - 86_400_000L * 30),
  )

  private val noop = FluidMemoryActions(
    add = {},
    correct = { _, _ -> },
    setPinned = { _, _ -> },
    forget = {},
    forgetAll = {},
    forgetFromApp = {},
    setAppBlocked = { _, _ -> },
  )

  private fun shoot(name: String, mode: ThemeMode) {
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        MemoryScreen(memories = memories, actions = noop, onBack = {})
      }
    }
    rule.waitForIdle()
    rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath)
  }

  @Test fun memoryLight() = shoot("memory-light", ThemeMode.LIGHT)
  @Test fun memoryDark() = shoot("memory-dark", ThemeMode.DARK)
}
