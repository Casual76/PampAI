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
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.runtime.ContextEstimate
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlin.math.roundToInt

/**
 * F6b1, giro 2 · Il composer della chat sopra una pagina registrata, con l'host dei pannelli alla radice e il campo sopra la
 * tastiera (`imePadding`), come in ChatRoute. [barHeight] riceve l'altezza della barra in alto di `FluidScreen`.
 *
 * F12.pampai.6c («ibrido pulito») · Come in ChatRoute, il pannello del «+» ([ChatPlusHost]) avvolge la pagina e il composer:
 * [model], [mediaSources] (le sorgenti delle altre app, nessuna di serie) e [reduced] («Riduci movimento») per le sue prove.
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
  reduced: Boolean = false,
) {
  PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
    val host = rememberFluidGlassModalHostState()
    val backdrop = rememberGlassBackdrop()
    barHeight(FluidScreenDefaults.topBarHeight())
    CompositionLocalProvider(
      LocalFluidGlassModalHostState provides host,
      LocalSoftwareKeyboardController provides (keyboard ?: LocalSoftwareKeyboardController.current),
      LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current,
    ) {
      val plus = rememberChatPlus(actions)
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().fluidGlassModalObscured()) {
          ChatPlusHost(plus, state, model, actions, mediaSources = mediaSources) {
            Box(Modifier.fillMaxSize()) {
              Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(24.dp)) {
                Spacer(Modifier.height(64.dp))
                Text("A che ora parti?", style = MaterialTheme.typography.bodyLarge)
              }
              Box(Modifier.align(Alignment.BottomCenter).imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Composer(backdrop, state, draft, model = model, actions = actions, plus = plus)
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
 * F6b1, giro 3, punti 1 e 2 (verifica 3, rilievi 1 e 2) · Il composer dentro una `FluidScreen` vera, nell'`overlay` come in
 * ChatRoute: con la sua barra in alto e il suo velo, che l'overlay ha sopra di se'. [veil] riceve il fondo del velo
 * ([FluidScreenDefaults.topOverlayInset]) letto nell'overlay, cioe' nella stessa composizione che lo usa l'engine.
 */
@Composable
internal fun ComposerOnScreenTestHost(
  state: ChatUiState,
  draft: ComposerState,
  keyboard: SoftwareKeyboardController? = null,
  veil: (Dp) -> Unit = {},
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
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surfaceContainerLowest))
          FluidScreen(
            title = "Chat di prova",
            onBack = {},
            overlay = { stack ->
              veil(FluidScreenDefaults.topOverlayInset())
              Box(Modifier.align(Alignment.BottomCenter).imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Composer(stack, state, draft)
              }
            },
          ) {
            items(30) { Text("Riga $it della chat di prova", style = MaterialTheme.typography.bodyLarge) }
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
