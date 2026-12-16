package dev.pampa.pampai.feature.assistant.usage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import dev.pampa.pampai.feature.assistant.R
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
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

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
    FluidListRow(editor.label, LocalResources.current.spendSummary(spend))
    FluidListDivider()
    // Un tetto è un valore scelto dalla persona. Mostralo con la stessa precisione del campo di modifica.
    val cap = editor.current?.let { stringResource(R.string.usage_dollars, decimal(it)) }
    FluidListRow(stringResource(R.string.ledger_cap, editor.label), cap ?: stringResource(R.string.ledger_no_cap), onClick = edit)
    if (spend.unknown && editor.current != null) {
      FluidListDivider()
      FluidListRow("Spesa da verificare",
        "Il servizio non ha comunicato tutti gli importi. PampAI non può calcolare quanto resta. Con questo tetto puoi usare solo modelli gratuiti.")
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
  val context = LocalContext.current
  var edit by remember { mutableStateOf<CapEditor?>(null) }
  val date = remember { DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.ITALIAN).withZone(ZoneId.systemDefault()) }
  FluidScreen(
    title = stringResource(R.string.ledger_title),
    subtitle = stringResource(R.string.ledger_subtitle),
    onBack = onBack, itemSpacing = 12.dp, ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
  ) {
    if (error != null) item {
      FluidInlineMessage(title = "Registro non aggiornato", message = error, tone = FluidTone.Danger, glass = true)
    }
    if (accounts.isNullOrEmpty() && error == null) item {
      FluidListGroup(glass = true) {
        if (accounts == null) FluidListRow("Lettura del registro…", "Recupero le spese e i tetti delle app.")
        else FluidListRow(stringResource(R.string.ledger_empty), stringResource(R.string.ledger_empty_detail))
      }
    }
    accounts.orEmpty().forEach { app ->
      item {
        val target = CapEditor(app.pkg, null, app.label, app.cap)
        AccountRows(target, app.spend) { edit = target }
      }
      if (app.folders.isEmpty()) item {
        FluidListGroup(glass = true) {
          FluidListRow(stringResource(R.string.ledger_empty), stringResource(R.string.ledger_empty_app, app.label))
        }
      }
      val pending = app.folders.flatMap { it.jobs }.firstOrNull { it.reason == "uncertain_spend" }
      app.folders.forEach { folder ->
        if (folder.key != null) item {
          val target = CapEditor(app.pkg, folder.key, folder.label, folder.cap)
          AccountRows(target, folder.spend) { edit = target }
        } else item {
          FluidSectionHeader(stringResource(R.string.ledger_no_folder), detail = LocalResources.current.spendSummary(folder.spend))
        }
        items(folder.jobs.size) { index ->
          val job = folder.jobs[index]
          val whenStarted = date.format(Instant.ofEpochMilli(job.start))
          val target = if (job.reason == "charge_unresolved") pending else job
          val choice = target?.choice
          val detail = when (job.reason) {
            "charge_unresolved" -> {
              val other = pending?.let { date.format(Instant.ofEpochMilli(it.start)) }
              val why = if (pending?.freePiece == true) "un pezzo senza risposta" else "un addebito incerto"
              val where = if (choice == null) "Apri ${app.label}." else "Scegli se saltare il pezzo o riprovare."
              "In attesa di una scelta per $why su un altro lavoro di ${app.label}${other?.let { " ($it)" }.orEmpty()}. $where"
            }
            "uncertain_spend" -> {
              val why = if (job.freePiece) "Il servizio gratuito non ha restituito il testo."
                else "Il servizio potrebbe aver addebitato il pezzo. Riprovando potresti pagare due volte."
              val where = if (choice == null) "Apri ${app.label} e scegli" else "Scegli"
              "$why $where se saltare il pezzo o riprovare."
            }
            "price_confirm" -> "Conferma la spesa per proseguire."
            "key_billing" -> "Indica se la chiave ha la fatturazione attiva."
            "words_quota" -> if (choice == null) "Scegli in ${app.label} come continuare con i tempi delle parole."
              else "Scegli come continuare con i tempi delle parole."
            "budget" -> "Tetto raggiunto. Controlla i limiti dell’app, della cartella e del lavoro."
            else -> null
          }
          FluidListGroup(glass = true) {
            FluidListRow(listOfNotNull(whenStarted, job.duration?.let(::duration)).joinToString(" · "), LocalResources.current.spendSummary(job.spend))
            if (detail != null) {
              FluidListDivider()
              if (choice == null) FluidListRow("In pausa", detail)
              else FluidListRow("Apri la conferma", detail, onClick = { context.startActivity(choice.intent(context)) })
            }
          }
        }
      }
    }
  }
  edit?.let { target ->
    FluidPromptAlert(
      title = stringResource(R.string.ledger_cap, target.label),
      message = "Indica l’importo complessivo in dollari. Scrivi 0 per togliere il tetto.",
      initialValue = target.current?.let(::decimal).orEmpty(),
      placeholder = stringResource(R.string.ledger_amount_hint),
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
