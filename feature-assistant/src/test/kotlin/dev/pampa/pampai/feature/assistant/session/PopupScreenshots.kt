package dev.pampa.pampai.feature.assistant.session

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.simulateKeyboard
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 2.0.2 · Il pop-up come «Scrivi a Siri», fotografato e filmato **dal codice vero**, in mano ad Alessio prima dell'uscita: chiaro
 * e scuro, dritto e girato, testo al 200 %, tablet; con risposta, errore, voce e menu. Solo con `-Pscreenshots`; i PNG in
 * `SCREENSHOT_DIR`, le pagine dietro in `POPUP_PAGES` (senza, una pagina dipinta qui).
 *
 * I tasti sotto **non** sono la Fluid Keyboard: sono dipinti coi valori che il campo le chiede ([AriaKeyboardLook]), al loro
 * posto. La fusione vera si giudica sul telefono.
 *
 * Tre classi, perché possano girare insieme: chiaro, scuro e casi difficili, film.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h892dp-xhdpi")
abstract class PopupStage {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val out = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
  private val provider = ProviderId.defaultOrder.first()
  private val rig = SessionRig(scope, connected = listOf(
    SessionRig.app("dev.antigravity.classevivaexpressive", "ClasseViva", "classeviva"),
    SessionRig.app("dev.pampa.weather", "FluidWeather", "meteo"),
  ))
  private var dark by mutableStateOf(false)
  protected var fontScale by mutableFloatStateOf(1f)

  /** Dov'è la tastiera (dp dal basso) e quanto si vedono i tasti. */
  private var keyboard by mutableIntStateOf(0)
  protected var keyboardHeight = 300
  private var keys by mutableFloatStateOf(1f)
  private val saved = MutableStateFlow(emptyList<Message>())
  private var backdropPage: Bitmap? = null

  @After fun tearDown() = scope.cancel()

  /** Gli insets veri al posto della finestra finta: serve a chi (il menu dell'engine) guarda la tastiera per conto suo. */
  private var realInsets by mutableStateOf(false)

  protected fun menu(name: String, isDark: Boolean) {
    keyboard = keyboardHeight
    realInsets = true
    mount("ricetta", isDark)
    rule.runOnUiThread { rule.activity.simulateKeyboard(keyboardHeight) }
    tick(60)
    rule.onNodeWithTag(SessionOverlayTags.Menu).performClick()
    shoot("$name-4-menu")
  }

  /** Un documento accanto a una foto, e una domanda su più righe. */
  protected fun attachments() {
    keyboard = keyboardHeight
    mount("ricetta", isDark = false)
    rule.onNodeWithContentDescription("Allega lo schermo").performClick()
    (rig.controller.attachments as MutableStateFlow).value += PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "lista-della-spesa.pdf", ByteArray(4))
    rig.controller.draft.value = "Dimmi che cosa mi manca di quello che c'è nella lista, e quanto ci metto a farla per quattro persone invece che per due"
    shoot("chiaro-9-allegati")
  }

  private fun mount(page: String?, isDark: Boolean) {
    dark = isDark
    val metrics = rule.activity.resources.displayMetrics
    val file = page?.let { File(System.getenv("POPUP_PAGES") ?: "", "$it.png") }?.takeIf(File::exists)
    val bitmap = when {
      page == null -> null
      file != null -> Bitmap.createScaledBitmap(BitmapFactory.decodeFile(file.path), metrics.widthPixels, metrics.heightPixels, true)
      else -> painted(metrics.widthPixels, metrics.heightPixels)
    }
    backdropPage = bitmap ?: painted(metrics.widthPixels, metrics.heightPixels)
    icon("dev.antigravity.classevivaexpressive", 0xFF4E8BFF, 0xFF2A4FD8)
    icon("dev.pampa.weather", 0xFF5CC2FF, 0xFF2A86E8)
    every { rig.conversations.observeMessages(any()) } returns saved
    rig.controller.onShow(startVoice = false)
    rig.screen.beginShow(hasAssist = true, hasScreenshot = bitmap != null, source = "assist", lockscreen = false)
    if (bitmap != null) rig.screen.setScreenshot(bitmap)
    rig.controller.textMode.value = true
    rule.mainClock.autoAdvance = false
    rule.setContent {
      PampaiTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val density = LocalDensity.current
        Box(Modifier.fillMaxSize()) {
          // L'app sotto la finestra: senza screenshot si vede lei.
          Image(backdropPage!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
          CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            SessionModalRoot(rig.controller.shownStamp) {
              PampaiSessionOverlay(rig.controller, SessionActions({}, {}, {}, {}), testWindow = if (realInsets) null else SessionWindowGeometry(0, 0, metrics.widthPixels, metrics.heightPixels,
                metrics.widthPixels, metrics.heightPixels, imeBottom = (keyboard * metrics.density).toInt()))
            }
          }
          Keys()
        }
      }
    }
  }

  protected fun opening(name: String, page: String?, isDark: Boolean) {
    keyboard = keyboardHeight
    mount(page, isDark)
    shoot("$name-1-aperto")
    if (page != null) {
      rule.onNodeWithContentDescription("Allega lo schermo").performClick()
      rig.controller.draft.value = "Posso farla senza panna?"
      shoot("$name-2-foto")
    }
    keyboard = 0
    answered()
    shoot("$name-3-risposta")
  }

  protected fun scenes(name: String, page: String, isDark: Boolean) {
    opening(name, page, isDark)
    rig.state.value = AssistantState.Failed("Che tempo fa domani a Firenze?", FailureKind.RATE_LIMITED, null, 3_600, null, ProviderId.GROQ)
    saved.value = emptyList()
    shoot("$name-5-errore")
    rig.state.value = AssistantState.Working("Che tempo fa domani a Firenze?", 0, 1, "thinking", 0, provider)
    shoot("$name-6-pensa")
    rig.state.value = AssistantState.Listening(0L)
    rig.micLevel.value = MicLevel(level = 0.6f, speaking = true)
    rig.partial.value = "posso farla senza panna"
    shoot("$name-7-voce")
    rig.partial.value = null
    rig.state.value = AssistantState.Idle
    keyboard = keyboardHeight
    rig.controller.notice.value = "Ritaglio troppo piccolo."
    shoot("$name-8-nota")
  }

  private fun answered() {
    val photo = rig.controller.attachments.value.firstOrNull()?.let { File.createTempFile("foto", ".jpg").apply { deleteOnExit(); writeBytes(it.bytes) } }
    rig.conversation.value = 1L
    rig.controller.draft.value = ""
    (rig.controller.attachments as MutableStateFlow).value = emptyList()
    val question = ChatVmFixture.question(1, "Posso farla senza panna?")
    saved.value = listOf(
      if (photo == null) question else question.copy(attachments = listOf(dev.pampa.pampai.core.assistant.db.Attachment(1, 1, AttachmentKind.IMAGE, "image/jpeg", "schermo.jpg", photo.path, photo.length()))),
      ChatVmFixture.answer(2, 1, text = ANSWER),
    )
  }

  /**
   * Il film: apertura, foto che vola, scrittura, invio **col tasto vero**, tasti che si sciolgono, luce che corre, risposta, e
   * chiusura toccando la pagina. Trenta fotogrammi al secondo del codice vero; l'orologio lo muove la prova.
   */
  protected fun film() {
    mount("ricetta", isDark = false)
    val question = "Posso farla senza panna?"
    val frames = File(out, "film").apply { mkdirs() }
    var written = 0
    for (frame in 0 until FILM_FRAMES) {
      val ms = frame * 1_000 / 30
      keyboard = (keyboardHeight * ease((ms - 60) / 300f)).toInt()
      if (ms >= SEND_AT) {
        // I tasti si sciolgono nella luce mentre la tastiera scende.
        keys = 1f - ease((ms - SEND_AT - 40) / 200f)
        keyboard = (keyboardHeight * (1f - ease((ms - SEND_AT - 40) / 300f))).toInt()
      }
      if (frame == frameAt(ATTACH_AT)) rule.onNodeWithContentDescription("Allega lo schermo").performClick()
      val letters = ((ms - TYPE_AT) / 62).coerceIn(0, question.length)
      if (letters > written) { written = letters; rig.controller.draft.value = question.take(letters) }
      if (frame == frameAt(SEND_AT)) rule.onNodeWithTag("aria-final-action").performClick()
      // Aria comincia qualche fotogramma dopo l'invio, come succede davvero.
      if (frame == frameAt(SEND_AT) + 4) rig.state.value = AssistantState.Working(question, 0, 1, "thinking", 0, provider)
      if (ms in ANSWER_AT until CLOSE_AT) {
        val words = ANSWER.split(" ")
        val said = (ms - ANSWER_AT) / 70 + 1
        rig.state.value = if (said <= words.size) AssistantState.Answering(question, words.take(said).joinToString(" "), provider) else AssistantState.Done(
          question = question, answer = ANSWER, chips = emptyList(), provider = provider, mode = AskMode.TEXT, usage = null, toolsUsed = emptyList(), durationMillis = 0L,
        )
      }
      if (frame == frameAt(CLOSE_AT)) rule.onRoot().performTouchInput { down(center.copy(y = 80f)); up() }
      tick(2)
      rule.onRoot().captureRoboImage(File(frames, "%04d.png".format(frame)).absolutePath)
    }
  }

  private fun frameAt(ms: Int) = ms * 30 / 1_000

  private fun ease(t: Float) = CubicBezierEasing(0.2f, 0f, 0f, 1f).transform(t.coerceIn(0f, 1f))

  private fun tick(count: Int) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun shoot(name: String) {
    tick(110)
    // Le miniature e la pagina ammorbidita nascono fuori dal filo principale.
    Thread.sleep(150)
    tick(10)
    rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath)
  }

  /** I tasti in «modo Aria», coi valori di P-80: senza fondo, un filo sottile, la barra senza velo. */
  @Composable
  private fun BoxScope.Keys() {
    if (keyboard <= 0 || keys <= 0f) return
    val ink = Color(if (dark) AriaKeyboardLook.InkDark else AriaKeyboardLook.InkLight)
    val key = Color(if (dark) 0xB82A2C38 else 0xD9FFFFFF)
    val function = Color(if (dark) 0xB81C1E27 else 0x99B4BBD3)
    val edge = Color(if (dark) 0x33FFFFFF else 0x29141925)
    @Composable fun RowScope.Cap(label: String, weight: Float = 1f, fill: Color = key) = Box(
      Modifier.weight(weight).fillMaxHeight().background(fill, RoundedCornerShape(12.dp)).border(1.dp, edge, RoundedCornerShape(12.dp)), Alignment.Center,
    ) { Text(label, color = ink, fontSize = if (label.length > 1) 14.sp else 21.sp) }
    val full = keyboardHeight.dp
    Column(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(full).offset(y = (keyboardHeight - keyboard).dp).alpha(keys).padding(start = 5.dp, end = 5.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(Modifier.fillMaxWidth().weight(0.85f), verticalAlignment = Alignment.CenterVertically) {
        listOf("panna", "burro", "latte").forEach { Box(Modifier.weight(1f), Alignment.Center) { Text(it, color = ink, fontSize = 16.sp) } }
      }
      @Composable fun Line(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
        Row(modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(5.dp), content = content)
      Line { "qwertyuiop".forEach { Cap("$it") } }
      Line(Modifier.padding(horizontal = 18.dp)) { "asdfghjkl".forEach { Cap("$it") } }
      Line { Cap("⇧", 1.45f, function); "zxcvbnm".forEach { Cap("$it") }; Cap("⌫", 1.45f, function) }
      Line { Cap("?123", 1.45f, function); Cap(","); Cap("IT · EN", 5f); Cap("."); Cap("↵", 1.45f, function) }
    }
  }

  private fun icon(name: String, top: Long, bottom: Long) {
    val drawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top.toInt(), bottom.toInt())).apply { cornerRadius = 28f; setSize(96, 96) }
    shadowOf(rule.activity.packageManager).setApplicationIcon(name, drawable)
  }

  private fun painted(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
    val canvas = android.graphics.Canvas(this)
    canvas.drawColor(android.graphics.Color.rgb(255, 253, 246))
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(255, 185, 49) }
    canvas.drawRect(0f, 0f, width.toFloat(), height * 0.4f, paint)
    paint.color = android.graphics.Color.rgb(63, 59, 51)
    paint.textSize = width / 24f
    repeat(16) { canvas.drawText("Una pagina di prova, riga numero $it", width * 0.06f, height * (0.46f + it * 0.033f), paint) }
  }

  private companion object {
    const val ATTACH_AT = 1_800
    const val TYPE_AT = 2_900
    const val SEND_AT = 4_900
    const val ANSWER_AT = 6_300
    const val CLOSE_AT = 10_600
    const val FILM_FRAMES = 336
    const val ANSWER = "Sì, viene bene anche senza. Al posto della panna usa **due mestoli di acqua di cottura**: con il parmigiano, a fuoco spento, fa già la crema.\n\n" +
      "Per due persone: 60 g di parmigiano, un limone e una noce di burro."
  }
}

class PopupScreenshots : PopupStage() {
  @Test fun chiaro() = scenes("chiaro", "ricetta", isDark = false)
  @Test fun menuChiaro() = menu("chiaro", isDark = false)
  @Test fun allegati() = attachments()
  @Test fun sullaHome() = opening("home-chiaro", "home", isDark = false)
  @Test fun chiaroSuUnaChatScura() = opening("chat-chiaro", "chat", isDark = false)
}

class PopupHardScreenshots : PopupStage() {
  @Test fun scuro() = scenes("scuro", "ricetta", isDark = true)
  @Test fun menuScuro() = menu("scuro", isDark = true)
  @Test fun suUnaChatScura() = opening("chat-scuro", "chat", isDark = true)
  @Test @Config(qualifiers = "it-rIT-w360dp-h740dp-xhdpi") fun testoDoppio() { fontScale = 2f; keyboardHeight = 280; opening("360-200", "ricetta", isDark = false) }
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi") fun tablet() { keyboardHeight = 400; opening("tablet", "home", isDark = false) }
  @Test @Config(qualifiers = "it-rIT-w892dp-h412dp-land-xhdpi") fun girato() { keyboardHeight = 200; opening("girato", "ricetta-girata", isDark = false) }
  @Test fun senzaSchermo() = opening("senza-schermo", null, isDark = false)
}

class PopupFilmScreenshots : PopupStage() {
  @Test fun dallAperturaAllaChiusura() = film()
}
