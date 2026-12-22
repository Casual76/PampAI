package dev.pampa.pampai.assist

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.assist.transcribe.ChoiceAddress
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import kotlinx.coroutines.launch

/**
 * La firma protegge l'ingresso. Il link è specifico della pausa e non contiene mai una risposta. Indietro chiude senza
 * rispondere; un tocco fuori non fa niente ([Finestra]).
 */
class TranscribeChoiceActivity : FinestraActivity() {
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
    lifecycleScope.launch {
      val sheet = runCatching { choices.sheet(address) }.getOrNull()
      if (sheet == null || isFinishing || isDestroyed) finish() else ask(choices, sheet)
    }
  }

  private fun ask(choices: TranscribeChoices, sheet: TranscribeChoices.Sheet) {
    var rememberModel by mutableStateOf(false)
    // Due scelte stanno col «no» a sinistra, come nelle altre conferme ([AssistGateActivity]).
    val options = if (sheet.options.size == 2 && sheet.options.last().id == TranscribeChoices.CANCEL) sheet.options.reversed() else sheet.options
    mostra(
      Finestra(
        titolo = sheet.title,
        messaggio = sheet.message,
        tasti = options.map { option ->
          Finestra.Tasto(option.label) {
            save(choices, sheet, if (rememberModel && option.id == TranscribeChoices.CONFIRM) TranscribeChoices.REMEMBER else option.id)
          }
        },
        avviso = sheet.rememberWarning?.let { warning ->
          @Composable { attivo: Boolean -> FluidCheckbox(rememberModel, { rememberModel = it }, label = "Non chiedere più", description = warning, enabled = attivo) }
        },
      ) { finish() },
    )
  }

  private fun save(choices: TranscribeChoices, sheet: TranscribeChoices.Sheet, answer: String) {
    lifecycleScope.launch {
      if (runCatching { choices.answer(sheet, answer) }.getOrDefault(false)) return@launch finish()
      mostra(
        Finestra(
          titolo = sheet.title,
          messaggio = "Non è stato possibile salvare la scelta. Riapri la richiesta.",
          tasti = listOf(Finestra.Tasto("Chiudi") { finish() }),
        ) { finish() },
      )
    }
  }
}
