package dev.pampa.pampai.feature.assistant.usage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.FluidPromptValidation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionAccount
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
internal class TranscriptionLedgerViewModel @Inject constructor(
  private val settings: TranscriptionSettings,
) : ViewModel() {
  val error = MutableStateFlow<String?>(null)
  val accounts = settings.accounts().catch {
    error.value = "Non riesco a leggere il registro. Riapri la pagina per riprovare."
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  fun setCap(pkg: String, key: String?, value: Long?) {
    viewModelScope.launch {
      error.value = null
      try {
        settings.setCap(pkg, key, value)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        error.value = "Non riesco ad aggiornare il tetto. Controlla l’importo e riprova."
      }
    }
  }
}

@Composable
internal fun TranscriptionLedgerRoute(onBack: () -> Unit, viewModel: TranscriptionLedgerViewModel = hiltViewModel()) {
  val accounts by viewModel.accounts.collectAsStateWithLifecycle()
  val error by viewModel.error.collectAsStateWithLifecycle()
  BackHandler(onBack = onBack)
  TranscriptionLedgerScreen(accounts, onBack, viewModel::setCap, error)
}

private val amount = Regex("""[0-9]{1,13}([.,][0-9]{1,6})?""")
internal fun parseTranscriptionCap(raw: String): Long? {
  val text = raw.trim()
  if (!amount.matches(text)) return null
  return runCatching { BigDecimal(text.replace(',', '.')).movePointRight(6).longValueExact() }.getOrNull()
}

private fun decimal(micros: Long) = BigDecimal.valueOf(micros, 6).stripTrailingZeros().toPlainString().replace('.', ',')
private fun money(micros: Long) = "${decimal(micros)} USD"

internal fun TranscriptionSpend.summary(): String = buildList {
  if (unknown) add("Spesa non nota")
  if (!unknown || spent > 0) {
    val label = when {
      unknown -> "Parte nota"
      estimated -> "Stima"
      else -> "Spesa"
    }
    add("$label ${money(spent)}")
  }
  if (uncertain > 0) add("di cui ${money(uncertain)} incerti")
  if (reserved > 0) add("${money(reserved)} prenotati")
}.joinToString(" · ")

private fun duration(millis: Long): String {
  val seconds = (millis + 999) / 1000
  return buildList {
    if (seconds >= 3600) add("${seconds / 3600} h")
    if (seconds / 60 % 60 > 0) add("${seconds / 60 % 60} min")
    if (seconds % 60 > 0 || seconds == 0L) add("${seconds % 60} s")
  }.joinToString(" ")
}

private data class CapEditor(val pkg: String, val key: String?, val label: String, val current: Long?)

@Composable
private fun AccountRows(editor: CapEditor, spend: TranscriptionSpend, edit: () -> Unit) {
  FluidListGroup(glass = true) {
    FluidListRow(editor.label, spend.summary())
    FluidListDivider()
    FluidListRow("Tetto per ${editor.label}", editor.current?.let(::money) ?: "Nessun tetto", onClick = edit)
    if (spend.unknown && editor.current != null) {
      FluidListDivider()
      FluidListRow("Spesa da verificare",
        "Il servizio non ha comunicato tutti gli importi. Finché c’è un tetto, se manca anche una stima puoi usare solo modelli gratuiti.")
    }
  }
}

@Composable
internal fun TranscriptionLedgerScreen(
  accounts: List<TranscriptionAccount>?,
  onBack: () -> Unit,
  onCap: (String, String?, Long?) -> Unit,
  error: String? = null,
) {
  var edit by remember { mutableStateOf<CapEditor?>(null) }
  val date = remember { DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.ITALIAN).withZone(ZoneId.systemDefault()) }
  FluidScreen(
    title = "Trascrizione lunga",
    subtitle = "I tetti valgono per la spesa complessiva, senza azzeramento giornaliero. Si applica il limite più basso tra app, cartella e lavoro.",
    onBack = onBack, itemSpacing = 12.dp, ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
  ) {
    if (error != null) item {
      FluidInlineMessage(title = "Registro non aggiornato", message = error, tone = FluidTone.Danger, glass = true)
    }
    if (accounts.isNullOrEmpty() && error == null) item {
      FluidListGroup(glass = true) {
        FluidListRow(if (accounts == null) "Lettura del registro…" else "Nessuna trascrizione", "")
      }
    }
    accounts.orEmpty().forEach { app ->
      item {
        val target = CapEditor(app.pkg, null, app.label, app.cap)
        AccountRows(target, app.spend) { edit = target }
      }
      if (app.folders.isEmpty()) item {
        FluidSectionHeader("Nessuna trascrizione", detail = "Le cartelle compaiono quando l’app le comunica con un lavoro.")
      }
      app.folders.forEach { folder ->
        if (folder.key != null) item {
          val target = CapEditor(app.pkg, folder.key, folder.label, folder.cap)
          AccountRows(target, folder.spend) { edit = target }
        } else item {
          FluidSectionHeader("Senza cartella", detail = folder.spend.summary())
        }
        items(folder.jobs.size) { index ->
          val job = folder.jobs[index]
          val whenStarted = date.format(Instant.ofEpochMilli(job.start))
          val detail = when (job.reason) {
            "charge_unresolved" -> "Fermo per un addebito incerto su un altro lavoro di ${app.label}. " +
              "Apri quel lavoro nell’app e scegli se saltare il pezzo o riprovare. Riprovando potresti pagare due volte."
            "uncertain_spend" -> "Il servizio potrebbe aver addebitato un pezzo senza rispondere. " +
              "Apri la richiesta di conferma e scegli se saltarlo o riprovare. Riprovando potresti pagare due volte."
            "budget" -> "Tetto raggiunto. Controlla i limiti dell’app, della cartella e del lavoro."
            else -> null
          }
          FluidListGroup(glass = true) {
            FluidListRow(listOfNotNull(whenStarted, job.duration?.let(::duration)).joinToString(" · "), job.spend.summary())
            if (detail != null) {
              FluidListDivider()
              FluidListRow("In pausa", detail)
            }
          }
        }
      }
    }
  }
  edit?.let { target ->
    FluidPromptAlert(
      title = "Tetto per ${target.label}",
      message = "Indica l’importo complessivo in dollari. Scrivi 0 per togliere il tetto.",
      initialValue = target.current?.let(::decimal).orEmpty(),
      placeholder = "Importo in USD",
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
      validate = { raw ->
        if (parseTranscriptionCap(raw) == null) FluidPromptValidation.Invalid("Scrivi un importo con al massimo sei decimali.")
        else FluidPromptValidation.Valid
      },
      onConfirm = { raw ->
        parseTranscriptionCap(raw)?.let { micros ->
          onCap(target.pkg, target.key, micros.takeIf { it > 0 })
          edit = null
        }
      },
      onDismissRequest = { edit = null },
    )
  }
}
