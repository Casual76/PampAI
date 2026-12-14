package dev.pampa.pampai.feature.assistant.chat

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlin.math.roundToInt

/**
 * F6b1, giro 2 · Il campo della chat sopra una pagina registrata, con l'host dei pannelli alla radice. F12.pampai.6c: il
 * campo e' quello dell'engine (`fluidAssistantField`) dentro una `FluidScreen` vera, col pannello del «+» attorno
 * ([ChatField]), come in ChatRoute. [barHeight] riceve l'altezza della barra in alto di `FluidScreen`.
 */
@Composable
internal fun ComposerTestHost(
  state: ChatUiState,
  draft: ComposerState,
  actions: ComposerActions = remember { ComposerActions() },
  keyboard: SoftwareKeyboardController? = null,
  barHeight: (Dp) -> Unit = {},
  model: ComposerModel = ComposerModel(),
  mediaSources: suspend (android.content.Context) -> List<dev.antigravity.fluidengine.media.FluidMediaSource> = { emptyList() },
  metrics: ChatFieldMetrics = remember { ChatFieldMetrics() },
  reduced: Boolean = false,
) {
  PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
    val host = rememberFluidGlassModalHostState()
    val backdrop = rememberGlassBackdrop()
    barHeight(FluidScreenDefaults.topBarHeight())
    CompositionLocalProvider(
      LocalFluidGlassModalHostState provides host,
      LocalSoftwareKeyboardController provides (keyboard ?: LocalSoftwareKeyboardController.current),
      dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy provides
        if (reduced) dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy(durationScale = 0f)
        else dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy.current,
    ) {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().fluidGlassModalObscured()) {
          ChatField(state, draft, model, actions = actions, mediaSources = mediaSources, metrics = metrics) { field ->
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surfaceContainerLowest))
              FluidScreen(title = "Chat di prova", onBack = {}, search = field, overlay = { metrics.readVeil() }) {
                item { Text("A che ora parti?", style = MaterialTheme.typography.bodyLarge) }
              }
            }
          }
        }
        FluidGlassModalHost(host, backdrop)
      }
    }
  }
}

/**
 * F6b1, giro 3, punti 1 e 2 · Il campo dentro una `FluidScreen` vera con la sua barra in alto e il suo velo. [veil] riceve il
 * fondo del velo ([FluidScreenDefaults.topOverlayInset]) letto nell'overlay, cioe' nella stessa composizione dell'engine.
 */
@Composable
internal fun ComposerOnScreenTestHost(
  state: ChatUiState,
  draft: ComposerState,
  keyboard: SoftwareKeyboardController? = null,
  veil: (Dp) -> Unit = {},
  metrics: ChatFieldMetrics = remember { ChatFieldMetrics() },
) {
  PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
    val host = rememberFluidGlassModalHostState()
    val backdrop = rememberGlassBackdrop()
    CompositionLocalProvider(
      LocalFluidGlassModalHostState provides host,
      LocalSoftwareKeyboardController provides (keyboard ?: LocalSoftwareKeyboardController.current),
    ) {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().fluidGlassModalObscured()) {
          ChatField(state, draft, mediaSources = { emptyList() }, metrics = metrics) { field ->
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surfaceContainerLowest))
              FluidScreen(
                title = "Chat di prova",
                onBack = {},
                search = field,
                overlay = { veil(FluidScreenDefaults.topOverlayInset()); metrics.readVeil() },
              ) {
                items(30) { Text("Riga $it della chat di prova", style = MaterialTheme.typography.bodyLarge) }
              }
            }
          }
        }
        FluidGlassModalHost(host, backdrop)
      }
    }
  }
}

/** Una chat con una domanda e il contesto misurato (l'anello si vede); [id] nullo e' una chat nuova non ancora salvata. */
internal fun composerChat(id: Long?) = ChatUiState(
  conversation = id?.let { ChatVmFixture.conversation(it) },
  messages = listOf(ChatVmFixture.question(1L, conversationId = id ?: 0L)),
  settings = AiSettings(enabled = true),
  keys = mapOf(ProviderId.GEMINI to KeyState(true, 1L)),
  context = ContextEstimate(32_000, 128_000, measured = true),
)

/**
 * La tastiera simulata: gli inset dell'IME alti [heightDp] (zero = chiusa) mandati alla finestra e alla vista di Compose,
 * come fa il sistema (la ricetta di `R36InkEditorInsetsTest` dell'engine).
 */
internal fun ComponentActivity.simulateKeyboard(heightDp: Int) {
  val px = (heightDp * resources.displayMetrics.density).roundToInt()
  val insets = WindowInsetsCompat.Builder()
    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
    .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
    .build()
  val decor = window.decorView
  ViewCompat.dispatchApplyWindowInsets(decor, insets)
  findComposeView(decor)?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
}

private fun findComposeView(view: View): ComposeView? {
  if (view is ComposeView) return view
  if (view is ViewGroup) for (i in 0 until view.childCount) findComposeView(view.getChildAt(i))?.let { return it }
  return null
}

/**
 * Un controllo della tastiera finto: `hide()` la fa scendere al passo dopo del looper, come il sistema. Con [lowers] falso
 * la tastiera non scende (giro 3, punto 5: la strada dei 600 ms); la fa scendere la prova, se vuole, con `simulateKeyboard(0)`.
 */
internal class FakeKeyboard(private val activity: () -> ComponentActivity) : SoftwareKeyboardController {
  var hides = 0
    private set
  var lowers = true

  override fun show() = Unit

  override fun hide() {
    hides++
    if (lowers) Handler(Looper.getMainLooper()).post { activity().simulateKeyboard(0) }
  }
}

/** F12.pampai.6c · Le parole del campo a riposo: le tre richieste del campo di Aria. */
internal val FieldPrompts = listOf(
  AriaChatStrings.composerPlaceholder, AriaChatStrings.composerBusyPlaceholder, AriaChatStrings.composerEditing,
)

/** Il nome per TalkBack del microfono del campo dell'engine (`FluidSearchTrailing.voice`, `FluidSearchLabels.dictate`). */
internal const val FIELD_MIC_LABEL = "Dettatura"

/**
 * F12.pampai.6c · Il campo dell'engine a riposo: un tasto (si apre col tocco) che dice la richiesta o la bozza ([texts], piu'
 * le richieste del campo).
 */
internal fun fieldAtRest(vararg texts: String): androidx.compose.ui.test.SemanticsMatcher =
  androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.SemanticsMatcher("il campo a riposo") { node ->
    val shown = node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text }
    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Button &&
      shown.any { it in FieldPrompts || it in texts }
  }

/**
 * F12.pampai.6c · L'editor del campo: a riposo il campo dell'engine e' un tasto, e l'editor nasce solo aperto. Se e' chiuso,
 * un tocco sul campo (che mostra la richiesta o [draft]) lo apre.
 */
internal fun androidx.compose.ui.test.junit4.ComposeTestRule.openField(draft: String? = null): androidx.compose.ui.test.SemanticsNodeInteraction {
  val editor = androidx.compose.ui.test.hasSetTextAction()
  if (onAllNodes(editor, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) {
    val texts = listOfNotNull(draft).toTypedArray()
    val rest = onAllNodes(fieldAtRest(*texts)).fetchSemanticsNodes()
    if (rest.isNotEmpty()) {
      onAllNodes(fieldAtRest(*texts)).onFirst().performClick()
    } else {
      // Il campo mostra una bozza qualunque: si tocca il testo, subito a destra del «+».
      val plus = onNode(androidx.compose.ui.test.hasTestTag(PLUS_TAG), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      val step = 24f * density.density
      onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performTouchInput {
        click(androidx.compose.ui.geometry.Offset(plus.right + step, plus.center.y))
      }
    }
    // Il campo si apre col suo movimento (e il fuoco arriva al fotogramma dopo): anche con l'orologio fermo.
    mainClock.advanceTimeBy(400)
    waitForIdle()
  }
  return onNode(editor, useUnmergedTree = true)
}

/**
 * F12.pampai.6c · Il vetro del campo, circa: il «+», l'editor o il campo a riposo, l'anello e il tasto finale (Invia,
 * microfono o Stop), allargati di [FIELD_EDGE] come in [ChatFieldMetrics].
 */
internal fun androidx.compose.ui.test.junit4.ComposeTestRule.fieldBounds(): androidx.compose.ui.geometry.Rect {
  val matchers = listOf(
    androidx.compose.ui.test.hasTestTag(PLUS_TAG),
    androidx.compose.ui.test.hasSetTextAction(),
    androidx.compose.ui.test.hasTestTag(ContextRingTag),
  )
  val parts = matchers.flatMap { onAllNodes(it, useUnmergedTree = true).fetchSemanticsNodes() }.map { it.boundsInRoot } +
    onAllNodes(fieldAtRest()).fetchSemanticsNodes().map { it.boundsInRoot }
  require(parts.isNotEmpty()) { "il campo non c'e'" }
  val edge = FIELD_EDGE.value * density.density
  return androidx.compose.ui.geometry.Rect(
    parts.minOf { it.left } - edge, parts.minOf { it.top } - edge, parts.maxOf { it.right } + edge, parts.maxOf { it.bottom } + edge,
  )
}

/**
 * F12.pampai.6c · La finestra del cancello del campo dell'engine dopo un invio (lo scambio di faccia del tasto, 345 ms su
 * `System.nanoTime`): un tocco o lo stesso testo dentro la finestra non ripartono. Le prove la aspettano sull'orologio vero.
 */
internal const val FIELD_GATE_MS = 400L
