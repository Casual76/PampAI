package dev.pampa.pampai.assist

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.lifecycleScope
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.assist.transcribe.ChoiceAddress
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.launch

/** La firma protegge l'ingresso. Il link è specifico della pausa e non contiene mai una risposta. */
class TranscribeChoiceActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val address = intent?.data?.let(ChoiceAddress::parse)
    val choices = (applicationContext as? AssistHostSource)?.transcribeChoices()
    if (intent?.action != Intent.ACTION_VIEW || address == null || choices == null ||
      !AiAssistPolicy(devBuild = BuildConfig.TEST_VARIANT).allows(address.owner, AiAssistPolicy.ScopeTranscribe) ||
      callingPackage?.let { it != address.owner && it != packageName } == true) {
      finish()
      return
    }
    window.decorView.filterTouchesWhenObscured = true
    lifecycleScope.launch {
      val sheet = runCatching { choices.sheet(address) }.getOrNull()
      if (sheet == null || isFinishing || isDestroyed) {
        finish()
        return@launch
      }
      setContent { PampaiTheme(settings = EngineSettings()) { Decision(choices, sheet) } }
    }
  }

  @Composable
  private fun Decision(choices: TranscribeChoices, sheet: TranscribeChoices.Sheet) {
    var rememberModel by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    FluidAlert(
      onDismissRequest = { if (!saving) finish() },
      title = sheet.title,
      message = if (failed) "Non è stato possibile salvare la scelta. Riapri la richiesta." else sheet.message,
      actions = if (failed) listOf(FluidAlertAction("Chiudi", { finish() })) else sheet.options.map { option ->
        FluidAlertAction(option.label, {
          if (!saving) {
            saving = true
            val answer = if (rememberModel && option.id == TranscribeChoices.CONFIRM) TranscribeChoices.REMEMBER else option.id
            lifecycleScope.launch {
              if (runCatching { choices.answer(sheet, answer) }.getOrDefault(false)) finish()
              else { failed = true; saving = false }
            }
          }
        }, enabled = !saving)
      },
      inHost = false,
    ) {
      // FluidAlert usa una finestra di dialogo propria. Proteggere anche la radice di quella finestra.
      val view = LocalView.current
      SideEffect { view.rootView.filterTouchesWhenObscured = true }
      if (!failed) sheet.rememberWarning?.let { warning ->
        FluidCheckbox(rememberModel, { rememberModel = it }, label = "Non chiedere più",
          description = warning, enabled = !saving)
      }
    }
  }
}
