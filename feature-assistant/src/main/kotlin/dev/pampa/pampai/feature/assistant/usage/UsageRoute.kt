package dev.pampa.pampai.feature.assistant.usage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.chat.modelName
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
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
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
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSpend
import dev.pampa.pampai.core.assistant.usage.CostTable
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.feature.assistant.assist.USAGE_ERROR_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_BLOCKED_TAG
import dev.pampa.pampai.feature.assistant.assist.USAGE_SPEND_CAP_WARNING_TAG
import java.util.Locale

private fun tokens(n: Int): String = if (n >= 1_000_000) String.format(Locale.getDefault(), "%.1fM", n / 1_000_000.0) else if (n >= 1000) String.format(Locale.getDefault(), "%.1fk", n / 1000.0) else n.toString()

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
  val load by viewModel.load.collectAsStateWithLifecycle()
  val cap by viewModel.cap.collectAsStateWithLifecycle()
  val total by viewModel.transcriptionTotal.collectAsStateWithLifecycle()
  val period by viewModel.period.collectAsStateWithLifecycle()
  // I numeri di un altro periodo non si mostrano mai sotto quello scelto.
  val current = load.takeIf { it.period == period }
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()
  UsageScreen(
    summary = (current?.summary ?: UsageSummary(period = period)).copy(spendCap = cap.status ?: SpendCapStatus.None),
    ready = current?.summary != null,
    period = period,
    onPeriod = viewModel::setPeriod,
    onSetDailyCap = viewModel::setDailyCap,
    onClear = viewModel::clear,
    onBack = onBack,
    actionError = actionError,
    onDismissError = viewModel::clearActionError,
    onOpenTranscription = { ledger = true },
    transcriptionTotal = total,
    failed = current?.failed == true,
    capReady = cap.status != null,
    capFailed = cap.failed,
    onRetry = { viewModel.retry() },
  )
}

/** Finche' il database non ha risposto: mai «Niente nel periodo», che direbbe una cosa non vera. */
internal const val USAGE_LOADING = "Carico i consumi…"
internal const val USAGE_CAP_LOADING = "Carico il tetto…"
internal const val USAGE_FAILED = "Non sono riuscita a leggere i consumi."
internal const val USAGE_CAP_FAILED = "Non sono riuscita a leggere il tetto."

/** Una lettura non riuscita: la frase e «Riprova», a capo se non stanno insieme. */
@Composable
private fun ReadFailed(message: String, onRetry: () -> Unit) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    FluidButton(text = "Riprova", onClick = onRetry, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small)
  }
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
  /** La lettura dei consumi non e' riuscita: si dice, con «Riprova». */
  failed: Boolean = false,
  /** Il tetto si legge a parte: puo' esserci prima dei consumi, o non riuscire da solo. */
  capReady: Boolean = ready,
  capFailed: Boolean = false,
  onRetry: () -> Unit = {},
) {
  val resources = LocalResources.current
  fun requests(count: Int) = resources.getQuantityString(R.plurals.usage_requests, count, count)
  fun tokenCount(count: Int) = resources.getString(R.string.usage_tokens, tokens(count))
  fun progress(used: Int, cap: Int, percent: Int) = resources.getString(R.string.usage_cap_progress, used, cap, percent)
  fun blocked(used: Int, cap: Int) = resources.getString(R.string.usage_cap_blocked, used, cap)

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
    subtitle = "Richieste, token e costi, per servizio e app.",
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
        val detail = transcriptionTotal?.let { stringResource(R.string.ledger_summary, resources.spendSummary(it, total = true)) }
          ?: stringResource(R.string.ledger_link)
        FluidListRow(stringResource(R.string.ledger_title), detail,
          onClick = onOpenTranscription)
      }
    }

    item(key = "period-chips") {
      // Col testo grande i periodi vanno a capo: nella riga che scorreva «30 giorni» restava tagliato.
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        UsagePeriod.entries.forEach { p -> FluidChip(label = p.label, selected = period == p, onClick = { onPeriod(p) }) }
      }
    }

    when (val cap = summary.spendCap) {
      is SpendCapStatus.Warning80 -> item(key = "cap-warning-80") {
        FluidInlineMessage(
          title = "Vicino al tetto giornaliero",
          message = stringResource(R.string.usage_cap_warning, progress(cap.used, cap.cap, cap.percent)),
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
          message = stringResource(R.string.usage_cap_stop, blocked(cap.used, cap.cap)),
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
      val largeText = LocalDensity.current.fontScale >= 1.5f
      val requestLabel = pluralStringResource(R.plurals.usage_request_label, summary.requests)
      val requestValue = if (ready) summary.requests.toString() else "\u2014"
      val tokenValue = if (ready) tokens(summary.tokens) else "\u2014"
      val spentValue = if (ready) resources.spentStatLabel(summary) else "\u2014"
      FluidCard(glass = true) {
        if (largeText) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Stat(requestLabel, requestValue, Modifier.fillMaxWidth())
            Stat("Token", tokenValue, Modifier.fillMaxWidth())
            Stat("Speso", spentValue, Modifier.fillMaxWidth().testTag("usage-stat-spent"))
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            Stat(requestLabel, requestValue, Modifier.weight(1f))
            Stat("Token", tokenValue, Modifier.weight(1f))
            Stat("Speso", spentValue, Modifier.weight(1f).testTag("usage-stat-spent"))
          }
        }
        val totalsNote = if (ready) resources.usageTotalsNote(summary) else null
        if (totalsNote != null) {
          Spacer(Modifier.height(6.dp))
          Text(
            totalsNote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.height(12.dp))
        if (ready) {
          FluidMiniChart(points = summary.series.ifEmpty { listOf(0f, 0f) }, color = MaterialTheme.colorScheme.primary, modifier = Modifier.height(72.dp))
        } else {
          // Lo stesso posto del grafico, senza una linea piatta che sembrerebbe «zero consumi».
          Box(Modifier.fillMaxWidth().heightIn(min = 72.dp), contentAlignment = Alignment.CenterStart) {
            if (failed) ReadFailed(USAGE_FAILED, onRetry)
            else Text(USAGE_LOADING, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        if (ready) Spacer(Modifier.height(4.dp))
        if (ready) Text(summary.seriesLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    item(key = "cap-header") {
      FluidSectionHeader(
        title = "Tetto giornaliero",
        detail = if (capFailed) null else if (!capReady) USAGE_CAP_LOADING else when (val cap = summary.spendCap) {
          SpendCapStatus.None -> "Nessun limite configurato"
          is SpendCapStatus.Ok -> progress(cap.used, cap.cap, cap.percent)
          is SpendCapStatus.Warning80 -> progress(cap.used, cap.cap, cap.percent)
          is SpendCapStatus.Blocked100 -> blocked(cap.used, cap.cap)
        },
      )
    }
    item(key = "cap-card") {
      FluidCard(glass = true) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (capFailed) ReadFailed(USAGE_CAP_FAILED, onRetry)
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
            FluidChip(label = "Nessuno", selected = capReady && activeCap == null, onClick = { onSetDailyCap(null) })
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
            val appAmounts = app.amounts
            FluidListRow(
              title = app.label,
              subtitle = if (appAmounts != null) {
                "${requests(app.requests)} · ${tokenCount(app.tokens)}\n${resources.formatUsageAmounts(appAmounts)}"
              } else {
                "${requests(app.requests)} · ${tokenCount(app.tokens)}"
              },
              meta = if (appAmounts != null) {
                null
              } else if (app.billedUsd <= 0.0 && app.costUsd > 0.0) {
                resources.listPrice(app.costUsd)
              } else {
                resources.cost(app.billedUsd)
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
          message = stringResource(R.string.usage_refused_advice,
            pluralStringResource(R.plurals.usage_refused, summary.rateLimited, summary.rateLimited)),
          tone = FluidTone.Warning,
        )
      }
    }
    if (summary.geminiToday >= GEMINI_FREE_DAILY * 8 / 10) {
      item(key = "gemini-warning") {
        FluidInlineMessage(
          title = "Gemini vicino al tetto giornaliero",
          message = stringResource(R.string.usage_gemini_today, requests(summary.geminiToday), GEMINI_FREE_DAILY),
          tone = FluidTone.Warning,
        )
      }
    }
    if (ready && summary.providers.isEmpty() && summary.apps.isEmpty()) {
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
              requests(provider.requests),
              tokenCount(provider.tokens),
              provider.amounts?.let {
                resources.formatUsageAmounts(it, listPriceWhenOnlyEstimated = provider.models.none { m -> m.kind == RicevuteFoto.CONSUMO })
              } ?: when {
                provider.billed -> resources.cost(provider.costUsd)
                provider.models.any { it.kind == "CORRECT" } -> "Vedi importi per modello"
                else -> resources.listPrice(provider.costUsd)
              },
              provider.rateLimited.takeIf { it > 0 }?.let { "$it × 429" },
              provider.remainingRequests?.let {
                resources.getQuantityString(R.plurals.usage_remaining, it, it) +
                  provider.remainingTokens?.let { t -> ", ${tokenCount(t)}" }.orEmpty()
              },
            ).joinToString(" · "),
          )
        }
      }
      item(key = "provider-g-${provider.provider.id}") {
        FluidListGroup(glass = true) {
          provider.models.forEachIndexed { index, model ->
            val identity = ExactModel(provider.provider, model.model)
            val modelAmounts = model.amounts
            val baseSubtitle = listOfNotNull(
              usageKindLabel(model.kind),
              requests(model.requests),
              tokenCount(model.tokens),
              model.audioSeconds.takeIf { it > 0 }?.let { "${it.toInt()} s audio" },
              model.errors.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.usage_errors, it, it) },
            ).joinToString(" · ")
            FluidListRow(
              title = modelName(identity, emptyMap()),
              leadingTile = false,
              leading = { ModelMark(identity) },
              subtitle = if (modelAmounts != null) {
                "$baseSubtitle\n${resources.formatUsageAmounts(modelAmounts, listPriceWhenOnlyEstimated = model.kind != RicevuteFoto.CONSUMO)}"
              } else {
                baseSubtitle
              },
              meta = if (modelAmounts != null) {
                null
              } else {
                when {
                  model.kind == "CORRECT" && model.costUsd == 0.0 -> "Nessun addebito comunicato"
                  provider.billed || model.kind == "CORRECT" -> resources.cost(model.costUsd)
                  else -> resources.listPrice(model.costUsd)
                }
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
          "«Speso» include solo gli importi dichiarati dai servizi (OpenRouter, correzioni e modifiche foto dichiarate). " +
            "Le stime a listino (${CostTable.UPDATED}), i costi non noti e gli addebiti da verificare restano separati. " +
            "Per le correzioni, le app vedono solo il totale comunicato dai servizi e ancora nel tracker (90 giorni).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        FluidButton(
          text = "Azzera il tracker",
          onClick = { confirmClear = true },
          style = FluidButtonStyle.Plain,
          size = FluidButtonSize.Small,
          grip = FluidPressGrip.YieldsToScroll,
        )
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
  "IMAGE_EDIT" -> "modifica foto"
  else -> kind.lowercase()
}
