package dev.pampa.pampai.feature.assistant

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatScreen
import dev.pampa.pampai.feature.assistant.assist.AssistFileChatUi
import dev.pampa.pampai.feature.assistant.chat.ChatRoute
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.FoundPassage
import dev.pampa.pampai.feature.assistant.chat.SearchDestination
import dev.pampa.pampai.feature.assistant.chat.quoteShared
import dev.pampa.pampai.feature.assistant.chat.rememberChatBackdrops
import dev.pampa.pampai.feature.assistant.chat.simulateKeyboard
import dev.pampa.pampai.feature.assistant.session.PampaiSessionOverlay
import dev.pampa.pampai.feature.assistant.session.SessionActions
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.session.SessionRig
import dev.pampa.pampai.feature.assistant.session.SessionWindowGeometry
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il testo di un'altra app sopra il campo coi suoi tasti, il campo alto, l'arrivo da un risultato della ricerca, il campo della
 * chat dei file e quello del pop-up: chiaro e scuro, telefono stretto, telefono e tablet, testo normale e al 200 %. Solo con `-Pscreenshots`; i PNG in
 * `SCREENSHOT_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h892dp-xhdpi")
class FunzioniScreenshots {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
  private var dark by mutableStateOf(false)
  private var scale by mutableStateOf(1f)
  private var page by mutableStateOf<ChatVmFixture?>(null)

  private val selected = "La riunione di prova è stata spostata a giovedì alle 15 perché la sala grande non era libera. Chi non può venire lo " +
    "dica entro domani, così si trova un'altra data che va bene a tutti. Il nuovo indirizzo arriva per posta."
  private val long = (1..14).joinToString("\n") { "Riga $it di una domanda lunga scritta con calma" }

  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun chat360() = chat("360", 280)
  @Test fun chat412() = chat("412", 300)
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun chatTablet() = chat("tablet", 420)
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun chatLandscape() = chat("orizzontale", 200, fonts = listOf(1f))

  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun found360() = found("360")
  @Test fun found412() = found("412")
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun foundTablet() = found("tablet")

  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun popup360() = popup("360", 280)
  @Test fun popup412() = popup("412", 300)
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun popupTablet() = popup("tablet", 420)

  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun file360() = fileChat("360", 280)
  @Test fun file412() = fileChat("412", 300)
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun fileTablet() = fileChat("tablet", 420)

  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun incoming360() = incoming("360", 280)
  @Test fun incoming412() = incoming("412", 300)
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun incomingTablet() = incoming("tablet", 420)

  /** La scelta quando nel campo c'era già qualcosa, dopo «Aggiungi qui», e un testo con caratteri nascosti. */
  private fun incoming(size: String, keyboard: Int) {
    show()
    variants { variant ->
      page = fixture(1L, talk(3))
      tick(20)
      rule.onNode(hasSetTextAction()).performTextReplacement("Una domanda che stavo scrivendo")
      page!!.vm.receiveShare(selected, emptyList())
      shoot("foglio-$size-$variant")
      page!!.vm.addIncoming()
      shoot("aggiunto-$size-$variant")
      rule.runOnUiThread { rule.activity.simulateKeyboard(keyboard) }
      shoot("aggiunto-tastiera-$size-$variant")
      rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
      page = fixture(null).also { it.vm.quoteShared(selected.replace("giovedì", "gio\u200Bvedì")) }
      shoot("testo-ripulito-$size-$variant")
    }
  }

  private fun fixture(id: Long?, messages: List<Message> = emptyList(), ai: Boolean = true) = ChatVmFixture(
    context, conversationId = id, pampai = PampaiSettings(composerActionsHintSeen = true),
    aiSettings = MutableStateFlow(AiSettings(enabled = ai)), verifiedForLayout = true,
  ).also { f ->
    f.messages.value = messages
    every { f.runtime.selectConversation(any()) } answers { f.showConversation(firstArg()) }
  }

  private fun chat(size: String, keyboard: Int, fonts: List<Float> = listOf(1f, 2f)) {
    show()
    variants(fonts) { variant ->
      page = fixture(null).also { it.vm.quoteShared(selected) }
      shoot("testo-condiviso-$size-$variant")
      rule.runOnUiThread { rule.activity.simulateKeyboard(keyboard) }
      shoot("testo-condiviso-tastiera-$size-$variant")
      rule.onNode(hasSetTextAction()).performTextReplacement("A che ora comincia?")
      shoot("testo-condiviso-domanda-$size-$variant")
      page!!.vm.quoteShared("$selected ".repeat(120))
      rule.onNode(hasSetTextAction()).performTextReplacement("")
      rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
      shoot("testo-accorciato-$size-$variant")
      page = fixture(null, ai = false).also { it.vm.quoteShared(selected) }
      shoot("testo-aria-spenta-$size-$variant")

      page = fixture(1L, talk(6))
      rule.runOnUiThread { rule.activity.simulateKeyboard(keyboard) }
      tick(20)
      rule.onNode(hasSetTextAction()).performTextReplacement(long)
      shoot("campo-alto-tastiera-$size-$variant")
      rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
      shoot("campo-alto-$size-$variant")
    }
  }

  private fun found(size: String) {
    show()
    val body = (1..30).joinToString("\n\n") {
      if (it == 19) "Per il risotto di prova servono lo **zafferano** e un litro di brodo: si aggiunge alla fine, a fuoco spento."
      else "Paragrafo $it della ricetta inventata, abbastanza lungo da andare a capo sulla colonna di lettura della chat."
    }
    val question = (1..16).joinToString("\n") { if (it == 13) "e soprattutto il cardamomo verde" else "Riga $it della lista incollata" }
    val messages = talk(4) + ChatVmFixture.question(300, question).copy(parentId = 107L) + ChatVmFixture.answer(301, 300, body) +
      ChatVmFixture.question(302, "Grazie").copy(parentId = 301L) + ChatVmFixture.answer(303, 302, "Prego. ".repeat(60))
    variants { variant ->
      listOf(
        "risposta-lunga" to passage(301L, "servono lo **zafferano** e un litro di brodo", "zafferano"),
        "domanda-lunga" to passage(300L, "e soprattutto il cardamomo verde", "cardamomo"),
        "risposta" to passage(103L, "Risposta di prova 1, con un po' di testo", "prova"),
      ).forEach { (name, passage) ->
        page = fixture(null, messages)
        tick(30)
        page!!.vm.open(SearchDestination(1L, passage))
        tick(45)
        capture("trovato-$name-$size-$variant")
      }
    }
  }

  private fun fileChat(size: String, keyboard: Int) {
    rule.mainClock.autoAdvance = false
    val state = AssistFileChatUi(chatId = "prova", app = "dev.pampa.prova", appLabel = "Pampa Prova", fileName = "prova.pdf")
    rule.setContent {
      Theme { SessionModalRoot(1L) { AssistFileChatScreen(state = state, onBack = {}, onSend = {}, onToolsChange = {}, onDelete = {}) } }
    }
    variants { variant ->
      tick(20)
      rule.onNode(hasSetTextAction()).performTextReplacement(long)
      rule.runOnUiThread { rule.activity.simulateKeyboard(keyboard) }
      shoot("file-campo-alto-tastiera-$size-$variant")
      rule.runOnUiThread { rule.activity.simulateKeyboard(0) }
      shoot("file-campo-alto-$size-$variant")
    }
  }

  private fun popup(size: String, keyboard: Int) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val rig = SessionRig(scope)
      rig.controller.onShow(startVoice = false)
      val metrics = rule.activity.resources.displayMetrics
      fun window(ime: Int) = SessionWindowGeometry(0, 0, metrics.widthPixels, metrics.heightPixels, metrics.widthPixels, metrics.heightPixels,
        imeBottom = (ime * metrics.density).toInt())
      var ime by mutableStateOf(keyboard)
      rule.mainClock.autoAdvance = false
      rule.setContent {
        Theme { SessionModalRoot(rig.controller.shownStamp) { PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {}), testWindow = window(ime)) } }
      }
      variants { variant ->
        ime = keyboard
        rig.controller.draft.value = long
        shoot("popup-campo-alto-tastiera-$size-$variant")
        ime = 0
        shoot("popup-campo-alto-$size-$variant")
      }
    } finally {
      scope.cancel()
    }
  }

  private fun passage(id: Long, snippet: String, word: String) = FoundPassage(id, snippet, snippet.indexOf(word).let { it until it + word.length })

  private fun talk(turns: Int): List<Message> = (0 until turns).flatMap { i ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda di prova $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, "Risposta di prova $i, con un po' di testo per riempire la pagina e vedere come va a capo."),
    )
  }

  @Composable
  private fun Theme(content: @Composable () -> Unit) {
    PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { key(dark, scale) { content() } }
      }
    }
  }

  private fun show() {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      Theme {
        page?.let { f ->
          key(f) {
            SessionModalRoot(1L) {
              ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
            }
          }
        }
      }
    }
  }

  private fun variants(fonts: List<Float> = listOf(1f, 2f), block: (String) -> Unit) {
    for (isDark in listOf(false, true)) for (font in fonts) {
      dark = isDark
      scale = font
      block((if (isDark) "scuro" else "chiaro") + if (font == 1f) "" else "-200")
    }
  }

  private fun tick(count: Int) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun shoot(name: String) {
    tick(70)
    capture(name)
  }

  private fun capture(name: String) = rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath)
}
