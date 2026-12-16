package dev.pampa.pampai.feature.assistant.usage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.theme.BrandMark
import dev.pampa.pampai.feature.assistant.theme.ModelMark
import dev.pampa.pampai.feature.assistant.theme.brand
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.FluidPromptValidation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidMiniChart
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import dev.pampa.pampai.core.assistant.usage.CostTable
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.feature.assistant.assist.USAGE_ERROR_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_BLOCKED_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_WARNING_TAG
import java.util.Locale

private fun tokens(n: Int): String = if (n >= 1_000_000) String.format(Locale.getDefault(), "%.1fM", n / 1_000_000.0) else if (n >= 1000) String.format(Locale.getDefault(), "%.1fk", n / 1000.0) else n.toString()
private fun cost(usd: Double): String = if (usd <= 0.0) "0 $" else String.format(Locale.getDefault(), "%.4f $", usd)

/** Il free tier di Gemini: circa mille richieste al giorno sui modelli flash, senza header di limite. La soglia dell'avviso. */
private const val GEMINI_FREE_DAILY = 1_000
private val DAILY_CAP_PRESETS = listOf(20, 50, 100, 200)
internal const val MAX_DAILY_REQUEST_CAP = 100_000

internal sealed interface DailyCapInputResult {
  data object Remove : DailyCapInputResult
  data class Set(val limit: Int) : DailyCapInputResult
  data class Error(val message: String) : DailyCapInputResult
}

/** Validazione rigorosa del dialogo «Altro…» (K5): solo "0" rimuove il tetto, solo 1..100000 lo imposta. */
internal fun parseDailyCapInput(raw: String): DailyCapInputResult {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) {
    return DailyCapInputResult.Error("Scrivi 0 per togliere il tetto oppure un numero da 1 a $MAX_DAILY_REQUEST_CAP.")
  }
  if (trimmed == "0") return DailyCapInputResult.Remove
  if (!trimmed.all { it in '0'..'9' }) {
    return DailyCapInputResult.Error("Inserisci solo cifre: 0 per nessun tetto oppure un numero da 1 a $MAX_DAILY_REQUEST_CAP.")
  }
  val value = trimmed.toIntOrNull()
  if (value == null || value !in 1..MAX_DAILY_REQUEST_CAP) {
    return DailyCapInputResult.Error("Il tetto deve essere tra 1 e $MAX_DAILY_REQUEST_CAP (oppure 0 per toglierlo).")
  }
  return DailyCapInputResult.Set(value)
}

/**
 * Il tracker dei consumi: periodo, totali con grafico, tetto giornaliero (AI-06: 80% avviso, 100% blocco duro),
 * ripartizione «Per app», servizi e modelli, avvisi sui limiti, azzeramento.
 */
@Composable
fun UsageRoute(onBack: () -> Unit, viewModel: UsageViewModel = hiltViewModel()) {
  var ledger by rememberSaveable { mutableStateOf(false) }
  if (ledger) {
    TranscriptionLedgerRoute(onBack = { ledger = false })
    return
  }
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshTimeWindow()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  val loaded by viewModel.summary.collectAsStateWithLifecycle()
  val total by viewModel.transcriptionTotal.collectAsStateWithLifecycle()
  val summary = loaded ?: UsageSummary()
  val ready = loaded != null
  val period by viewModel.period.collectAsStateWithLifecycle()
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()
  UsageScreen(
    summary = summary,
    ready = ready,
    period = period,
    onPeriod = viewModel::setPeriod,
    onSetDailyCap = viewModel::setDailyCap,
    onClear = viewModel::clear,
    onBack = onBack,
    actionError = actionError,
    onDismissError = viewModel::clearActionError,
    onOpenTranscription = { ledger = true },
    transcriptionTotal = total,
  )
}

@Composable
internal fun UsageScreen(
  summary: UsageSummary,
  ready: Boolean,
  period: UsagePeriod,
  onPeriod: (UsagePeriod) -> Unit,
  onSetDailyCap: (Int?) -> Unit,
  onClear: () -> Unit,
  onBack: () -> Unit,
  actionError: String? = null,
  onDismissError: () -> Unit = {},
  onOpenTranscription: () -> Unit = {},
  transcriptionTotal: TranscriptionSpend? = null,
) {
  var confirmClear by remember { mutableStateOf(false) }
  var editCapDialog by remember { mutableStateOf(false) }

  val activeCap: Int? = when (val cap = summary.spendCap) {
    SpendCapStatus.None -> null
    is SpendCapStatus.Ok -> cap.cap
    is SpendCapStatus.Warning80 -> cap.cap
    is SpendCapStatus.Blocked100 -> cap.cap
  }

  FluidScreen(
    title = "Consumi",
    subtitle = "Richieste, token e costo stimato per servizio e per app.",
    onBack = onBack,
    itemSpacing = 12.dp,
    ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
  ) {
    if (actionError != null) {
      item(key = "usage-action-error") {
        FluidInlineMessage(
          title = "Operazione non completata",
          message = actionError,
          tone = FluidTone.Danger,
          onDismiss = onDismissError,
          glass = true,
          modifier = Modifier.testTag(USAGE_ERROR_TAG),
        )
      }
    }

    item(key = "long-transcription") {
      FluidListGroup(glass = true) {
        val amount = transcriptionTotal?.let { "Totale complessivo · ${it.summary()}. " }.orEmpty()
        FluidListRow("Trascrizione lunga", "${amount}Spese e tetti per app e cartella. Fuori dal tetto giornaliero delle richieste.",
          onClick = onOpenTranscription)
      }
    }

    item(key = "period-chips") {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UsagePeriod.entries.forEach { p -> FluidChip(label = p.label, selected = period == p, onClick = { onPeriod(p) }) }
      }
    }

    when (val cap = summary.spendCap) {
      is SpendCapStatus.Warning80 -> item(key = "cap-warning-80") {
        FluidInlineMessage(
          title = "Vicino al tetto giornaliero",
          message = "Usati ${cap.used} tentativi su ${cap.cap} oggi (${cap.percent}%). Al 100% PampAI fermerà chat e domande dalle app prima di inviare richieste in rete.",
          tone = FluidTone.Warning,
          action = "Modifica tetto",
          onClick = { editCapDialog = true },
          glass = true,
          modifier = Modifier.testTag(USAGE_SPEND_CAP_WARNING_TAG),
        )
      }

      is SpendCapStatus.Blocked100 -> item(key = "cap-blocked-100") {
        FluidInlineMessage(
          title = "Tetto giornaliero raggiunto",
          message = "Raggiunti ${cap.used} tentativi su ${cap.cap} oggi (100%). Chat e domande dalle app sono ferme fino a domani o finché non alzi o togli il tetto.",
          tone = FluidTone.Danger,
          action = "Alza o togli il tetto",
          onClick = { editCapDialog = true },
          glass = true,
          modifier = Modifier.testTag(USAGE_SPEND_CAP_BLOCKED_TAG),
        )
      }

      else -> Unit
    }

    item(key = "totals-card") {
      FluidCard(glass = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
          Stat("Richieste", if (ready) summary.requests.toString() else "\u2014", Modifier.weight(1f))
          Stat("Token", if (ready) tokens(summary.tokens) else "\u2014", Modifier.weight(1f))
          Stat("Speso", if (ready) cost(summary.paidUsd) else "\u2014", Modifier.weight(1f))
        }
        if (ready && summary.costUsd > summary.paidUsd) {
          Spacer(Modifier.height(6.dp))
          Text(
            "Con le stime a listino il totale sarebbe ${cost(summary.costUsd)}. Il costo effettivo dipende dalla chiave.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.height(12.dp))
        FluidMiniChart(points = summary.series.ifEmpty { listOf(0f, 0f) }, color = MaterialTheme.colorScheme.primary, modifier = Modifier.height(72.dp))
        Spacer(Modifier.height(4.dp))
        Text(summary.seriesLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    item(key = "cap-header") {
      FluidSectionHeader(
        title = "Tetto giornaliero",
        detail = when (val cap = summary.spendCap) {
          SpendCapStatus.None -> "Nessun limite configurato"
          is SpendCapStatus.Ok -> "${cap.used} / ${cap.cap} tentativi oggi (${cap.percent}%)"
          is SpendCapStatus.Warning80 -> "${cap.used} / ${cap.cap} tentativi oggi (${cap.percent}%)"
          is SpendCapStatus.Blocked100 -> "${cap.used} / ${cap.cap} tentativi oggi (100% · bloccato)"
        },
      )
    }
    item(key = "cap-card") {
      FluidCard(glass = true) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            "Vale per la chat di PampAI e per tutte le domande delle altre app (anche in sottofondo). Avvisa all'80% e blocca al 100% prima della rete.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            "Il tetto conta ogni singolo tentativo verso i servizi IA (inclusi passaggi con strumenti o riprove).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FluidChip(label = "Nessuno", selected = activeCap == null, onClick = { onSetDailyCap(null) })
            DAILY_CAP_PRESETS.forEach { preset ->
              FluidChip(label = "$preset/giorno", selected = activeCap == preset, onClick = { onSetDailyCap(preset) })
            }
            FluidChip(label = "Altro…", selected = activeCap != null && activeCap !in DAILY_CAP_PRESETS, onClick = { editCapDialog = true })
          }
        }
      }
    }

    if (summary.apps.isNotEmpty()) {
      item(key = "per-app-header") {
        FluidSectionHeader(
          title = "Per app",
          detail = if (summary.apps.size == 1) "1 origine" else "${summary.apps.size} origini",
        )
      }
      item(key = "per-app-group") {
        FluidListGroup(glass = true) {
          summary.apps.forEachIndexed { index, app ->
            FluidListRow(
              title = app.label,
              subtitle = "${app.requests} richieste · ${tokens(app.tokens)} token",
              meta = when {
                app.billedUsd > 0.0 -> cost(app.billedUsd)
                app.costUsd > 0.0 -> "a listino ${cost(app.costUsd)}"
                else -> "0 $"
              },
            )
            if (index < summary.apps.lastIndex) FluidListDivider()
          }
        }
      }
    }

    if (summary.rateLimited > 0) {
      item(key = "rate-limited") {
        FluidInlineMessage(
          title = "Limiti raggiunti",
          message = "${summary.rateLimited} richieste rifiutate per limite (429) nel periodo: Aria passa al servizio dopo, ma conviene distanziare le domande o aggiungere una chiave.",
          tone = FluidTone.Warning,
        )
      }
    }
    if (summary.geminiToday >= GEMINI_FREE_DAILY * 8 / 10) {
      item(key = "gemini-warning") {
        FluidInlineMessage(
          title = "Gemini vicino al tetto giornaliero",
          message = "${summary.geminiToday} richieste oggi: il piano gratuito ne concede circa $GEMINI_FREE_DAILY al giorno.",
          tone = FluidTone.Warning,
        )
      }
    }
    if (summary.providers.isEmpty() && summary.apps.isEmpty()) {
      item(key = "empty-period") {
        FluidInlineMessage(
          title = "Niente nel periodo",
          message = "Le richieste compaiono qui man mano che le fai.",
          tone = FluidTone.Info,
        )
      }
    }
    summary.providers.forEach { provider ->
      item(key = "provider-h-${provider.provider.id}") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          BrandMark(provider.provider.brand)
          FluidSectionHeader(
            title = provider.provider.label,
            detail = listOfNotNull(
              "${provider.requests} richieste",
              "${tokens(provider.tokens)} token",
              when {
                provider.billed -> cost(provider.costUsd)
                provider.models.any { it.kind == "CORRECT" } -> "Vedi importi per modello"
                else -> "A listino ${cost(provider.costUsd)}"
              },
              provider.rateLimited.takeIf { it > 0 }?.let { "$it × 429" },
              provider.remainingRequests?.let { "restano $it richieste" + (provider.remainingTokens?.let { t -> ", ${tokens(t)} token" } ?: "") },
            ).joinToString(" · "),
          )
        }
      }
      item(key = "provider-g-${provider.provider.id}") {
        FluidListGroup(glass = true) {
          provider.models.forEachIndexed { index, model ->
            FluidListRow(
              title = model.model,
              leadingTile = false,
              leading = { ModelMark(ExactModel(provider.provider, model.model)) },
              subtitle = listOfNotNull(
                usageKindLabel(model.kind),
                "${model.requests} richieste",
                "${tokens(model.tokens)} token",
                model.audioSeconds.takeIf { it > 0 }?.let { "${it.toInt()} s audio" },
                model.errors.takeIf { it > 0 }?.let { "$it errori" },
              ).joinToString(" · "),
              meta = when {
                model.kind == "CORRECT" && model.costUsd == 0.0 -> "Nessun addebito comunicato"
                provider.billed || model.kind == "CORRECT" -> cost(model.costUsd)
                else -> "a listino ${cost(model.costUsd)}"
              },
            )
            if (index < provider.models.lastIndex) FluidListDivider()
          }
        }
      }
    }
    item(key = "footer-card") {
      FluidCard {
        Text(
          "«Speso» include OpenRouter e gli importi comunicati per le correzioni. Le stime a listino (${CostTable.UPDATED}) " +
            "sono indicative. Per le correzioni, le app vedono solo il totale comunicato dai servizi e ancora nel tracker (90 giorni).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        FluidButton(text = "Azzera il tracker", onClick = { confirmClear = true }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small)
      }
    }
  }

  if (confirmClear) {
    FluidAlert(
      onDismissRequest = { confirmClear = false },
      title = "Azzerare i consumi?",
      message = "Cancella lo storico delle richieste e azzera il totale delle correzioni visibile alle app. Le spese della trascrizione lunga e i dati sui servizi restano invariati.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmClear = false }),
        FluidAlertAction("Azzera", { onClear(); confirmClear = false }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }

  if (editCapDialog) {
    FluidPromptAlert(
      title = "Tetto giornaliero di richieste",
      message = "Scrivi un numero da 1 a $MAX_DAILY_REQUEST_CAP (es. 50), oppure 0 per togliere il tetto.",
      onDismissRequest = { editCapDialog = false },
      validate = { raw ->
        when (val parsed = parseDailyCapInput(raw)) {
          DailyCapInputResult.Remove, is DailyCapInputResult.Set -> FluidPromptValidation.Valid
          is DailyCapInputResult.Error -> FluidPromptValidation.Invalid(parsed.message)
        }
      },
      onConfirm = { raw ->
        when (val parsed = parseDailyCapInput(raw)) {
          DailyCapInputResult.Remove -> {
            onSetDailyCap(null)
            editCapDialog = false
          }
          is DailyCapInputResult.Set -> {
            onSetDailyCap(parsed.limit)
            editCapDialog = false
          }
          is DailyCapInputResult.Error -> Unit
        }
      },
      initialValue = activeCap?.toString() ?: "",
      placeholder = "Richieste al giorno (0 = nessun tetto)",
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
  }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
  Column(modifier) {
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

private fun usageKindLabel(kind: String): String = when (kind.uppercase()) {
  "ROUTER" -> "dietro le quinte"
  "CHAT" -> "chat"
  "DEEP" -> "approfondito"
  "STT" -> "voce"
  "CORRECT" -> "correzione delle trascrizioni"
  "TTS" -> "sintesi vocale"
  "SEARCH" -> "ricerca"
  else -> kind.lowercase()
}
