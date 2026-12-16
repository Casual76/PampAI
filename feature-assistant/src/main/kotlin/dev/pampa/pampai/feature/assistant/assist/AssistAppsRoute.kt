package dev.pampa.pampai.feature.assistant.assist

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.transcribe.ModelApproval
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import dev.antigravity.fluidengine.ui.theme.FluidToneTileSize
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.usage.spendSummary

private enum class AppActionKind { BLOCK, REVOKE, CLEAR_HISTORY, FORGET_MEMORIES, FORGET_APP }

private data class PendingAppAction(val app: AssistAppItem, val kind: AppActionKind, val warning: String? = null)

/**
 * Pagina «App che usano PampAI» (F12.pampai.4a2 § B, K6/K7/K9/K11), costruita con i componenti Fluid Engine 4.0.
 */
@Composable
fun AssistAppsRoute(
  onBack: () -> Unit,
  initialExpanded: String? = null,
  viewModel: AssistAppsViewModel = hiltViewModel(),
) {
  val apps by viewModel.apps.collectAsStateWithLifecycle()
  val actionError by viewModel.actionError.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  AssistAppsScreen(
    apps = apps,
    onBack = onBack,
    onSetAppConsent = viewModel::setAppConsent,
    onSetBlocked = viewModel::setBlocked,
    onSetPageConsent = viewModel::setPageConsent,
    onSetFileConsent = viewModel::setFileConsent,
    onSetMemoryProposalAllowed = viewModel::setMemoryProposalAllowed,
    onClearHistory = viewModel::clearHistory,
    onForgetMemories = viewModel::forgetMemories,
    onForgetApp = viewModel::forgetApp,
    initialExpanded = initialExpanded,
    actionError = actionError,
    onDismissError = viewModel::clearActionError,
    warning = viewModel::revocationWarning,
    onRevokeApproval = viewModel::revokeApproval,
    onCorrection = viewModel::setCorrection,
  )
}

@Composable
internal fun AssistAppsScreen(
  apps: List<AssistAppItem>,
  onBack: () -> Unit,
  onSetAppConsent: (String, AiAssistConsentState) -> Unit,
  onSetBlocked: (String, Boolean) -> Unit,
  onSetPageConsent: (String, AiAssistConsentState) -> Unit,
  onSetFileConsent: (String, AiAssistConsentState) -> Unit,
  onSetMemoryProposalAllowed: (String, Boolean) -> Unit,
  onClearHistory: (String) -> Unit,
  onForgetMemories: (String) -> Unit,
  onForgetApp: (String) -> Unit,
  initialExpanded: String? = null,
  actionError: String? = null,
  onDismissError: () -> Unit = {},
  onRevokeApproval: (ModelApproval) -> Unit = {},
  onCorrection: (String, AiAssistConsentState) -> Unit = { _, _ -> },
  warning: suspend (String) -> String? = { null },
) {
  var expandedPackage by rememberSaveable(initialExpanded) {
    mutableStateOf(initialExpanded ?: apps.singleOrNull()?.packageName)
  }
  var pendingAction by remember { mutableStateOf<PendingAppAction?>(null) }

  val scope = rememberCoroutineScope()
  fun beforeRevoke(app: AssistAppItem, kind: AppActionKind) {
    scope.launch {
      val detail = warning(app.packageName)
      if (detail != null || kind == AppActionKind.FORGET_APP) pendingAction = PendingAppAction(app, kind, detail)
      else if (kind == AppActionKind.BLOCK) onSetBlocked(app.packageName, true)
      else onSetAppConsent(app.packageName, AiAssistConsentState.NotAsked)
    }
  }

  FluidScreen(
    title = "App che usano PampAI",
    subtitle = "Decidi quali app possono chiedere ad Aria, cosa possono inviare e cosa dimenticare.",
    onBack = onBack,
    itemSpacing = 12.dp,
    ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
    modifier = Modifier.testTag("assist-app-list"),
  ) {
    if (actionError != null) {
      item(key = "assist-apps-action-error") {
        FluidInlineMessage(
          title = "Operazione non completata",
          message = actionError,
          tone = FluidTone.Danger,
          onDismiss = onDismissError,
          glass = true,
          modifier = Modifier.testTag(ASSIST_APPS_ERROR_TAG),
        )
      }
    }

    item(key = "d9-note") {
      FluidInlineMessage(
        title = "I tuoi ricordi restano privati",
        message = "Quando risponde a un'altra app, Aria non legge mai i tuoi ricordi personali né i dati del telefono: l'app può solo proporre nuovi ricordi da confermare.",
        tone = FluidTone.Info,
        glass = true,
      )
    }

    if (apps.isEmpty()) {
      item(key = "empty") {
        FluidInlineMessage(
          title = "Nessuna app configurata",
          message = "Le app Pampa compatibili compaiono qui appena presenti o autorizzate.",
          tone = FluidTone.Info,
        )
      }
    }

    apps.forEach { app ->
      val expanded = expandedPackage == app.packageName
      item(key = "app-card-${app.packageName}") {
        FluidListGroup(glass = true) {
          FluidListRow(
            title = app.label,
            subtitle = appSummaryLine(app),
            meta = if (!app.installed) stringResource(R.string.assist_app_absent) else null,
            leading = { AppIconGlyph(app.icon, app.label, FluidToneTileSize) },
            leadingTile = app.icon == null,
            tone = when (app.appConsent) {
              AiAssistConsentState.Allowed -> FluidTone.Primary
              AiAssistConsentState.Denied -> FluidTone.Danger
              AiAssistConsentState.NotAsked -> FluidTone.Neutral
            },
            onClick = { expandedPackage = if (expanded) null else app.packageName },
          )

          if (expanded) {
            FluidListDivider()
            FluidToggleRow(
              title = "Può chiedere",
              subtitle = when (app.appConsent) {
                AiAssistConsentState.Allowed -> "Aria risponde alle domande di quest'app senza chiedere di nuovo."
                AiAssistConsentState.NotAsked -> "Chiederà conferma alla prima domanda."
                AiAssistConsentState.Denied -> "App bloccata: sbloccala o accendi questo interruttore per consentire."
              },
              checked = app.appConsent == AiAssistConsentState.Allowed,
              onCheckedChange = { allow ->
                if (allow) onSetAppConsent(app.packageName, AiAssistConsentState.Allowed) else beforeRevoke(app, AppActionKind.REVOKE)
              },
              modifier = Modifier.testTag("assist-app-ask-${app.packageName}"),
            )

            FluidListDivider()
            FluidToggleRow(
              title = "Blocca app",
              subtitle = if (app.appConsent == AiAssistConsentState.Denied) {
                stringResource(R.string.assist_app_blocked)
              } else {
                "Impedisce subito all'app di usare Aria e ferma eventuali domande in corso."
              },
              checked = app.appConsent == AiAssistConsentState.Denied,
              onCheckedChange = { blocked -> if (blocked) beforeRevoke(app, AppActionKind.BLOCK) else onSetBlocked(app.packageName, false) },
              tone = FluidTone.Danger,
              modifier = Modifier.testTag("assist-app-block-${app.packageName}"),
            )

            app.correction?.let { current ->
              FluidListDivider()
              FluidToggleRow(
                title = "Correzione delle trascrizioni",
                subtitle = "${consentLabel(current)}. ${app.label} può mandare ad Aria il testo da correggere, " +
                  "con il titolo, gli appunti e il Vocabolario. Si attiva in ${app.label} e conta nel tetto giornaliero delle richieste.",
                checked = current == AiAssistConsentState.Allowed,
                onCheckedChange = { allow ->
                  onCorrection(app.packageName, if (allow) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
                },
              )
              ConsentChoiceChips(current) { onCorrection(app.packageName, it) }
            }
            app.approvals.forEach { approval ->
              FluidListDivider()
              FluidToggleRow(
                title = "Prezzo sconosciuto senza chiedere · ${TranscribeChoices.serviceName(approval.service)} · ${approval.model}",
                subtitle = stringResource(R.string.assist_approval_detail, LocalResources.current.spendSummary(approval.monthly)),
                checked = true,
                onCheckedChange = { if (!it) onRevokeApproval(approval) },
              )
            }

            if (app.supportsPage) {
              FluidListDivider()
              FluidToggleRow(
                title = "Può mandare la pagina",
                subtitle = "Stato attuale: ${consentLabel(app.pageConsent)}. Toglierlo ferma subito le domande in corso che includono una pagina.",
                checked = app.pageConsent == AiAssistConsentState.Allowed,
                onCheckedChange = { allow ->
                  onSetPageConsent(app.packageName, if (allow) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
                },
                modifier = Modifier.testTag("assist-app-page-${app.packageName}"),
              )
              ConsentChoiceChips(
                current = app.pageConsent,
                onSelect = { onSetPageConsent(app.packageName, it) },
              )
            }

            if (app.supportsFile) {
              FluidListDivider()
              val fileSupportNote = if (app.fileHostReady) {
                "Stato attuale: ${consentLabel(app.fileConsent)}."
              } else {
                "Stato attuale: ${consentLabel(app.fileConsent)}. L'invio file sarà attivo appena PampAI supporterà i file."
              }
              FluidToggleRow(
                title = "Può mandare i file",
                subtitle = fileSupportNote,
                checked = app.fileConsent == AiAssistConsentState.Allowed,
                onCheckedChange = { allow ->
                  onSetFileConsent(app.packageName, if (allow) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
                },
                modifier = Modifier.testTag("assist-app-file-${app.packageName}"),
              )
              ConsentChoiceChips(
                current = app.fileConsent,
                onSelect = { onSetFileConsent(app.packageName, it) },
              )
            }

            FluidListDivider()
            FluidToggleRow(
              title = "Può proporre ricordi",
              subtitle = if (app.memoryAvailable) {
                "Permette solo di proporre nuovi ricordi in «Cosa ricordo di te». Non consente mai di leggere i tuoi ricordi personali."
              } else {
                "Memoria temporaneamente non disponibile."
              },
              checked = app.memoryAvailable && app.memoryProposalAllowed,
              enabled = app.memoryAvailable,
              onCheckedChange = { allowed -> onSetMemoryProposalAllowed(app.packageName, allowed) },
              modifier = Modifier.testTag("assist-app-memory-${app.packageName}"),
            )

            FluidListDivider()
            Row(
              modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FluidButton(
                text = "Togli la cronologia",
                onClick = { pendingAction = PendingAppAction(app, AppActionKind.CLEAR_HISTORY) },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Small,
              )
              FluidButton(
                text = "Togli i ricordi di quest'app",
                onClick = { pendingAction = PendingAppAction(app, AppActionKind.FORGET_MEMORIES) },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Small,
              )
              FluidButton(
                text = "Dimentica l'app",
                onClick = { beforeRevoke(app, AppActionKind.FORGET_APP) },
                style = FluidButtonStyle.Destructive,
                size = FluidButtonSize.Small,
              )
            }
          }
        }
      }
    }
  }

  pendingAction?.let { pending ->
    when (pending.kind) {
      AppActionKind.BLOCK, AppActionKind.REVOKE -> FluidAlert(
        onDismissRequest = { pendingAction = null },
        title = "Togliere il permesso a ${pending.app.label}?",
        message = pending.warning,
        actions = listOf(
          FluidAlertAction("Annulla", { pendingAction = null }),
          FluidAlertAction("Togli permesso", {
            if (pending.kind == AppActionKind.BLOCK) onSetBlocked(pending.app.packageName, true)
            else onSetAppConsent(pending.app.packageName, AiAssistConsentState.NotAsked)
            pendingAction = null
          }, FluidAlertAction.Emphasis.Destructive),
        ),
      )
      AppActionKind.CLEAR_HISTORY -> FluidAlert(
        onDismissRequest = { pendingAction = null },
        title = "Togliere la cronologia di ${pending.app.label}?",
        message = "Cancella le voci in «Dalle app» di quest'app e le sue chat dei file, con le copie dei file. " +
          "Consensi, domande in corso, ricordi e chat normali di PampAI restano intatti.",
        actions = listOf(
          FluidAlertAction("Annulla", { pendingAction = null }),
          FluidAlertAction("Togli cronologia", {
            onClearHistory(pending.app.packageName)
            pendingAction = null
          }, FluidAlertAction.Emphasis.Destructive),
        ),
      )

      AppActionKind.FORGET_MEMORIES -> FluidAlert(
        onDismissRequest = { pendingAction = null },
        title = "Togliere i ricordi di ${pending.app.label}?",
        message = "Cancella solo i ricordi originati da quest'app. Consensi, cronologia «Dalle app» e chat di PampAI restano intatti.",
        actions = listOf(
          FluidAlertAction("Annulla", { pendingAction = null }),
          FluidAlertAction("Togli ricordi", {
            onForgetMemories(pending.app.packageName)
            pendingAction = null
          }, FluidAlertAction.Emphasis.Destructive),
        ),
      )

      AppActionKind.FORGET_APP -> FluidAlert(
        onDismissRequest = { pendingAction = null },
        title = "Dimenticare ${pending.app.label}?",
        message = pending.warning?.plus("\n\n").orEmpty() + "Revoca tutti i consensi, ferma eventuali domande in corso, cancella le voci in «Dalle app», le chat dei file " +
          "con le loro copie e i ricordi proposti da quest'app. Le tue chat normali in PampAI non vengono toccate.",
        actions = listOf(
          FluidAlertAction("Annulla", { pendingAction = null }),
          FluidAlertAction("Dimentica", {
            onForgetApp(pending.app.packageName)
            pendingAction = null
          }, FluidAlertAction.Emphasis.Destructive),
        ),
      )
    }
  }
}

@Composable
private fun ConsentChoiceChips(
  current: AiAssistConsentState,
  onSelect: (AiAssistConsentState) -> Unit,
) {
  Row(
    modifier = Modifier
      .horizontalScroll(rememberScrollState())
      .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    FluidChip(label = "Consenti", selected = current == AiAssistConsentState.Allowed, onClick = { onSelect(AiAssistConsentState.Allowed) })
    FluidChip(label = "Chiedi", selected = current == AiAssistConsentState.NotAsked, onClick = { onSelect(AiAssistConsentState.NotAsked) })
    FluidChip(label = "Nega", selected = current == AiAssistConsentState.Denied, onClick = { onSelect(AiAssistConsentState.Denied) })
  }
}

@Composable
internal fun AppIconGlyph(icon: ImageBitmap?, contentDescription: String, size: Dp = 34.dp) {
  if (icon != null) {
    Image(
      bitmap = icon,
      contentDescription = contentDescription,
      modifier = Modifier
        .size(size)
        .clip(ContinuousCornerShape(FluidRadius.Control)),
    )
  } else {
    Icon(
      imageVector = Icons.Rounded.Apps,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(20.dp),
    )
  }
}

private fun consentLabel(state: AiAssistConsentState): String = when (state) {
  AiAssistConsentState.Allowed -> "Consenti"
  AiAssistConsentState.NotAsked -> "Chiedi"
  AiAssistConsentState.Denied -> "Nega"
}

@Composable
private fun appSummaryLine(app: AssistAppItem): String = listOfNotNull(
  when (app.appConsent) {
    AiAssistConsentState.Allowed -> stringResource(R.string.assist_app_allowed)
    AiAssistConsentState.Denied -> stringResource(R.string.assist_app_denied)
    AiAssistConsentState.NotAsked -> stringResource(R.string.assist_app_ask)
  },
  app.historyCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.assist_app_entries, it, it) },
  when {
    !app.memoryAvailable -> stringResource(R.string.assist_app_no_memory)
    !app.memoryProposalAllowed -> stringResource(R.string.assist_app_memory_blocked)
    else -> null
  },
).joinToString(" · ")
