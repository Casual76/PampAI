package dev.pampa.pampai.feature.assistant.assist

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.ExactModelControl
import dev.pampa.pampai.feature.assistant.session.PampaiSessionOverlay
import dev.pampa.pampai.feature.assistant.session.SessionActions
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionRig
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le schermate della chat dei file, dell'errore e degli allegati nel pop-up e del foglio dei modelli senza chiavi: chiaro e
 * scuro, telefono stretto, telefono, telefono girato e tablet, testo normale e al 200 %. Solo con `-Pscreenshots`; i PNG in `SCREENSHOT_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h892dp-xhdpi")
class ReviewScreenshots {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
  private var dark by mutableStateOf(false)
  private var scale by mutableStateOf(1f)
  private var round by mutableIntStateOf(0)

  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun fileChat320() = fileChat("320")
  @Test fun fileChat412() = fileChat("412")
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun fileChatTablet() = fileChat("tablet")
  @Test @Config(qualifiers = "it-rIT-w640dp-h360dp-land-xhdpi") fun fileChatLandscape() = fileChat("orizzontale")

  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun popup320() = popup("320")
  @Test fun popup412() = popup("412")
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun popupTablet() = popup("tablet")
  @Test @Config(qualifiers = "it-rIT-w640dp-h360dp-land-xhdpi") fun popupLandscape() = popup("orizzontale")

  @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-xhdpi") fun picker320() = picker("320")
  @Test fun picker412() = picker("412")
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun pickerTablet() = picker("tablet")

  private val answer = "Il documento parla di tre cose: le spese di prova, le scadenze e chi se ne occupa. " +
    "Le **spese** sono divise per mese e il totale resta sotto il tetto deciso a gennaio."
  private val base = AssistFileChatUi(
    chatId = "chat-di-prova", app = "dev.pampa.prova", appLabel = "Pampa Archive", fileName = "relazione-di-prova.pdf",
    facts = FluidAssistFileFacts(name = "relazione-di-prova.pdf", sizeBytes = 48_000L, original = true, pdf = true, cost = "free"),
    turns = (1..12).map { AssistFileChatTurnUi(it, it == 1, "Domanda di prova numero $it: che cosa dice il documento?", answer, "done", it * 1_000L) },
  )
  private val scenes = listOf(
    "fondo" to base,
    "arriva" to base.copy(busy = true, asking = "E le scadenze più vicine?", streaming = answer),
    "in-coda" to base.copy(busy = true, queued = true, asking = "E le scadenze più vicine?"),
    "errore" to base.copy(error = "Aria ci ha messo troppo: riprova."),
    "fermata" to base.copy(turns = base.turns.dropLast(1) + base.turns.last().copy(answer = "Le prime parole della risposta", outcome = "cancelled")),
  )

  private fun fileChat(size: String) {
    var scene by mutableStateOf(base)
    show { AssistFileChatScreen(state = scene, onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {}) }
    variants { variant ->
      scenes.forEach { (name, state) ->
        scene = state
        round++
        shoot("chat-file-$name-$size-$variant")
      }
      scene = base.copy(untrusted = true)
      round++
      shoot("chat-file-non-fidata-$size-$variant")
      rule.onNodeWithContentDescription("Chat non fidata").performClick()
      shoot("chat-file-cima-$size-$variant")
    }
  }

  private fun popup(size: String) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val rig = SessionRig(scope)
      rig.controller.onShow(startVoice = false)
      rule.mainClock.autoAdvance = false
      show { SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {})) } }
      val question = "Che tempo fa domani a Firenze?"
      val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo.jpg", testPhoto())
      val broken = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "schermo-ritaglio-rovinato.jpg", ByteArray(0))
      val document = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "relazione-molto-lunga-di-prova-2026.pdf", ByteArray(8))
      val attachments = rig.controller.attachments as MutableStateFlow
      val saved = MutableStateFlow(emptyList<Message>())
      every { rig.conversations.observeMessages(any()) } returns saved
      rig.conversation.value = 1L
      variants { variant ->
        listOf(
          "rete" to AssistantState.Failed(question, FailureKind.NETWORK, null, null, null),
          "senza-chiavi" to AssistantState.Failed(question, FailureKind.NO_KEYS, null, null, null),
          "limite" to AssistantState.Failed(question, FailureKind.RATE_LIMITED, null, 3_600, null, ProviderId.GROQ),
          "voce-senza-chiavi" to AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null),
          "fermata" to AssistantState.Cancelled(question, "Domani a Firenze"),
        ).forEach { (name, state) ->
          rig.state.value = state
          shoot("popup-$name-$size-$variant")
        }
        saved.value = listOf(ChatVmFixture.question(1, question), ChatVmFixture.answer(2, 1, text = answer + "\n\n" + answer))
        rig.state.value = AssistantState.Failed(null, FailureKind.NO_KEYS, null, null, null)
        shoot("popup-voce-dopo-risposta-$size-$variant")
        rig.state.value = AssistantState.Idle
        rig.controller.notice.value = "Ritaglio troppo piccolo."
        shoot("popup-nota-$size-$variant")
        rig.controller.dismissNotice()
        saved.value = emptyList()
        attachments.value = listOf(photo, broken, document)
        // La miniatura si legge su un altro filo: si aspetta che arrivi.
        repeat(5) { rule.waitForIdle(); Thread.sleep(40) }
        shoot("popup-allegati-$size-$variant")
        attachments.value = emptyList()
      }
    } finally {
      scope.cancel()
    }
  }

  private fun testPhoto(): ByteArray {
    val bitmap = Bitmap.createBitmap(1_200, 900, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).apply {
      drawColor(0xFF7FB3D5.toInt())
      drawCircle(850f, 260f, 120f, Paint().apply { color = 0xFFF7DC6F.toInt() })
      drawRect(0f, 600f, 1_200f, 900f, Paint().apply { color = 0xFF229954.toInt() })
    }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
  }

  private fun picker(size: String) {
    val selection = mockk<ModelSelection>(relaxed = true)
    every { selection.state } returns MutableStateFlow(ModelPickerState())
    every { selection.activeAttempt } returns MutableStateFlow(null)
    every { selection.imageChoiceNeeded } returns MutableStateFlow(false)
    show {
      SessionModalRoot(1L) {
        ExactModelControl(selection, 1L, onOpenKeys = {}, settings = AiSettings(), launcher = { open ->
          TextButton(onClick = open, modifier = Modifier.testTag("apri-foglio")) { Text("apri") }
        })
      }
    }
    variants { variant ->
      round++
      rule.waitForIdle()
      rule.onNodeWithTag("apri-foglio").performClick()
      shoot("modelli-senza-chiavi-$size-$variant")
    }
  }

  private fun show(content: @Composable () -> Unit) {
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { key(round, dark, scale) { content() } }
        }
      }
    }
  }

  private fun variants(block: (String) -> Unit) {
    for (isDark in listOf(false, true)) for (font in listOf(1f, 2f)) {
      dark = isDark
      scale = font
      block((if (isDark) "scuro" else "chiaro") + if (font == 1f) "" else "-200")
    }
  }

  private fun shoot(name: String) {
    repeat(6) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(250) }
    rule.waitForIdle()
    rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath)
  }
}
