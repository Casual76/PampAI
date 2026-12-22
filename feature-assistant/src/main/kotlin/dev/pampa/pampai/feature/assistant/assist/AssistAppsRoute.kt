package dev.pampa.pampai.feature.assistant.assist

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.FluidPromptValidation
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.assist.foto.PhotoModelApproval
import dev.pampa.pampai.core.assistant.assist.transcribe.ModelApproval
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import dev.antigravity.fluidengine.ui.theme.FluidToneTileSize
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.settings.PhotoNotificationsBanner
import dev.pampa.pampai.feature.assistant.settings.rememberPhotoNotificationsState
import dev.pampa.pampai.feature.assistant.usage.spendSummary

internal const val MAX_PHOTO_EDIT_PER_DAY = 10_000

internal fun parsePhotoPerDayInput(raw: String): Int? {
  val trimmed = raw.trim()
  if (trimmed.isEmpty() || !trimmed.all { it in '0'..'9' }) return null
  val value = trimmed.toIntOrNull() ?: return null
  return value.takeIf { it in 1..MAX_PHOTO_EDIT_PER_DAY }
}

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
    onSetImageEditConsent = viewModel::setImageEditConsent,
    onSetImageEditPerDay = viewModel::setImageEditPerDay,
    onRevokePhotoApproval = viewModel::revokePhotoApproval,
    photoWarning = viewModel::photoRevocationWarning,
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
  onSetImageEditConsent: (String, AiAssistConsentState) -> Unit = { _, _ -> },
  onSetImageEditPerDay: (String, Int) -> Unit = { _, _ -> },
  onRevokePhotoApproval: (PhotoModelApproval) -> Unit = {},
  photoWarning: suspend (String) -> String? = { null },
) {
  var expandedPackage by rememberSaveable(initialExpanded) {
    mutableStateOf(initialExpanded ?: apps.singleOrNull()?.packageName)
  }
  var pendingAction by remember { mutableStateOf<PendingAppAction?>(null) }
  var pendingPhotoRevoke by remember { mutableStateOf<Triple<AssistAppItem, AiAssistConsentState, String>?>(null) }
  var pendingPhotoCapApp by remember { mutableStateOf<AssistAppItem?>(null) }
  val notifications = rememberPhotoNotificationsState()

  val scope = rememberCoroutineScope()
  fun beforeRevoke(app: AssistAppItem, kind: AppActionKind) {
    scope.launch {
      val detail = warning(app.packageName)
      if (detail != null || kind == AppActionKind.FORGET_APP) pendingAction = PendingAppAction(app, kind, detail)
      else if (kind == AppActionKind.BLOCK) onSetBlocked(app.packageName, true)
      else onSetAppConsent(app.packageName, AiAssistConsentState.NotAsked)
    }
  }
  fun requestImageEditConsent(app: AssistAppItem, next: AiAssistConsentState) {
    if (next == app.imageEdit) return
    if (next == AiAssistConsentState.Allowed) {
      onSetImageEditConsent(app.packageName, next)
      return
    }
    scope.launch {
      val detail = photoWarning(app.packageName)
      if (detail != null) {
        pendingPhotoRevoke = Triple(app, next, detail)
      } else {
        onSetImageEditConsent(app.packageName, next)
      }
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

    // Quelle non installate stanno in fondo, a parte: le scelte restano, ma adesso non chiedono niente.
    val (present, absent) = apps.partition { it.installed }
    (present + absent).forEachIndexed { index, app ->
      if (index == present.size) {
        item(key = "absent-title") { FluidSectionHeader("Non installate", detail = "Le tue scelte restano, se un giorno le installi.") }
      }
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
            AppPermissionRows(app) { next ->
              when {
                next == app.appConsent -> Unit
                next == AiAssistConsentState.Allowed -> onSetAppConsent(app.packageName, next)
                next == AiAssistConsentState.Denied -> beforeRevoke(app, AppActionKind.BLOCK)
                // Togliere il blocco non ferma niente (non c'e' niente in corso); ritirare un sì invece avvisa.
                app.appConsent == AiAssistConsentState.Denied -> onSetBlocked(app.packageName, false)
                else -> beforeRevoke(app, AppActionKind.REVOKE)
              }
            }

            if (app.hasOtherPermissions && app.appConsent != AiAssistConsentState.Allowed) {
              FluidListDivider()
              Text(
                if (app.appConsent == AiAssistConsentState.Denied) OTHERS_WHILE_DENIED else OTHERS_WHILE_ASKING,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("assist-app-others-note-${app.packageName}"),
              )
            }

            app.correction?.let { current ->
              FluidListDivider()
              PermissionChoice(
                title = "Correzione delle trascrizioni",
                detail = "${app.label} può mandare ad Aria il testo da correggere, con il titolo, gli appunti e il Vocabolario. " +
                  "Si attiva in ${app.label} e conta nel tetto giornaliero delle richieste.",
                words = PermissionWords("Il testo parte senza chiedere.", ASK_NEXT_TIME, "Il testo non parte mai."),
                current = current,
                tag = "assist-app-correct",
                packageName = app.packageName,
              ) { onCorrection(app.packageName, it) }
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

            app.imageEdit?.let { current ->
              FluidListDivider()
              PermissionChoice(
                title = "Modifica delle foto",
                detail = if (app.isKeyboard) {
                  "${app.label} può chiedere ad Aria di modificare una foto con il modello scelto nelle impostazioni."
                } else {
                  "${app.label} può chiedere ad Aria di modificare una foto; per ogni modifica a pagamento PampAI chiederà il tuo sì."
                },
                words = PermissionWords("L'app può farlo senza chiederti il permesso.", ASK_NEXT_TIME, "L'app non può farlo mai."),
                current = current,
                tag = "assist-app-image-edit",
                packageName = app.packageName,
              ) { requestImageEditConsent(app, it) }
              if (!notifications.enabled) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                  PhotoNotificationsBanner(notifications, glass = false)
                }
              }
              FluidListDivider()
              FluidListRow(
                title = "Fino a ${app.imageEditPerDay} modifiche in 24 ore",
                subtitle = "Tocca per cambiare il limite giornaliero di modifiche foto per ${app.label}.",
                onClick = { pendingPhotoCapApp = app },
                modifier = Modifier.testTag("assist-app-photo-cap-${app.packageName}"),
              )
              app.photoApprovals.forEach { approval ->
                FluidListDivider()
                FluidListRow(
                  title = "${approval.serviceLabel} · ${approval.model}",
                  subtitle = "Prezzo sconosciuto autorizzato senza chiedere per le modifiche foto.",
                  disclosure = false,
                  modifier = Modifier.testTag("assist-app-photo-h4-${approval.service}-${approval.model}"),
                )
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                ) {
                  FluidButton(
                    text = "Chiedi di nuovo",
                    onClick = { onRevokePhotoApproval(approval) },
                    style = FluidButtonStyle.Tinted,
                    size = FluidButtonSize.Small,
                    grip = FluidPressGrip.YieldsToScroll,
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .semantics {
                        contentDescription = "Chiedi di nuovo per ${approval.serviceLabel} ${approval.model}"
                      }
                      .testTag("assist-app-photo-h4-revoke-${approval.model}"),
                  )
                }
              }
            }

            if (app.supportsPage) {
              FluidListDivider()
              PermissionChoice(
                title = "Mandare la pagina",
                detail = "La pagina che hai davanti, insieme alla domanda.",
                words = PermissionWords("La pagina parte senza chiedere.", ASK_NEXT_TIME, "La pagina non parte mai, e si fermano le domande in corso che ne hanno una."),
                current = app.pageConsent,
                tag = "assist-app-page",
                packageName = app.packageName,
              ) { onSetPageConsent(app.packageName, it) }
            }

            if (app.supportsFile) {
              FluidListDivider()
              PermissionChoice(
                title = "Mandare i file",
                detail = if (app.fileHostReady) "I file che scegli, insieme alla domanda." else "L'invio dei file sarà attivo appena PampAI supporterà i file.",
                words = PermissionWords("I file partono senza chiedere.", ASK_NEXT_TIME, "I file non partono mai."),
                current = app.fileConsent,
                tag = "assist-app-file",
                packageName = app.packageName,
              ) { onSetFileConsent(app.packageName, it) }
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
                grip = FluidPressGrip.YieldsToScroll,
              )
              FluidButton(
                text = "Togli i ricordi di quest'app",
                onClick = { pendingAction = PendingAppAction(app, AppActionKind.FORGET_MEMORIES) },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Small,
                grip = FluidPressGrip.YieldsToScroll,
              )
              FluidButton(
                text = "Dimentica l'app",
                onClick = { beforeRevoke(app, AppActionKind.FORGET_APP) },
                style = FluidButtonStyle.Destructive,
                size = FluidButtonSize.Small,
                grip = FluidPressGrip.YieldsToScroll,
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

  pendingPhotoRevoke?.let { (app, next, detail) ->
    FluidAlert(
      onDismissRequest = { pendingPhotoRevoke = null },
      title = "Togliere il permesso foto a ${app.label}?",
      message = detail,
      actions = listOf(
        FluidAlertAction("Annulla", { pendingPhotoRevoke = null }),
        FluidAlertAction("Togli permesso", {
          onSetImageEditConsent(app.packageName, next)
          pendingPhotoRevoke = null
        }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }

  pendingPhotoCapApp?.let { app ->
    FluidPromptAlert(
      title = "Modifiche foto in 24 ore",
      message = "Scrivi quante modifiche foto può chiedere ${app.label} in 24 ore (da 1 a $MAX_PHOTO_EDIT_PER_DAY).",
      onDismissRequest = { pendingPhotoCapApp = null },
      validate = { raw ->
        if (parsePhotoPerDayInput(raw) != null) {
          FluidPromptValidation.Valid
        } else {
          FluidPromptValidation.Invalid("Scrivi un numero intero da 1 a $MAX_PHOTO_EDIT_PER_DAY.")
        }
      },
      onConfirm = { raw ->
        val parsed = parsePhotoPerDayInput(raw) ?: return@FluidPromptAlert
        onSetImageEditPerDay(app.packageName, parsed)
        pendingPhotoCapApp = null
      },
      initialValue = app.imageEditPerDay.toString(),
      placeholder = "Numero di modifiche (es. 30)",
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
  }
}

/** Che cosa succede con ognuno dei tre tasti. */
private class PermissionWords(private val allow: String, private val ask: String, private val deny: String) {
  fun of(state: AiAssistConsentState): String = when (state) {
    AiAssistConsentState.Allowed -> allow
    AiAssistConsentState.NotAsked -> ask
    AiAssistConsentState.Denied -> deny
  }
}

private const val ASK_NEXT_TIME = "La prossima volta PampAI ti chiede prima."
private const val OTHERS_WHILE_DENIED = "Con «Nega» sono fermi anche i permessi qui sotto. Restano come li hai scelti, se poi cambi idea."
private const val OTHERS_WHILE_ASKING = "I permessi qui sotto valgono dopo il tuo sì a quest'app."

/** Nell'ordine in cui si leggono: dal più aperto al più chiuso. */
private val PermissionOrder = listOf(AiAssistConsentState.Allowed, AiAssistConsentState.NotAsked, AiAssistConsentState.Denied)

private fun permissionTag(tag: String, state: AiAssistConsentState, packageName: String): String = when (state) {
  AiAssistConsentState.Allowed -> "$tag-allow-$packageName"
  AiAssistConsentState.NotAsked -> "$tag-ask-$packageName"
  AiAssistConsentState.Denied -> "$tag-deny-$packageName"
}

private val AssistAppItem.hasOtherPermissions: Boolean
  get() = correction != null || imageEdit != null || supportsPage || supportsFile

/**
 * Il permesso dell'app: una scelta sola fra tre, ognuna con la sua riga. Il registro ha un valore solo per app
 * ([AiAssistConsentState]), quindi ogni valore salvato ha il suo tasto; un valore che non si riconosce si legge «da chiedere».
 */
@Composable
private fun AppPermissionRows(app: AssistAppItem, onSelect: (AiAssistConsentState) -> Unit) {
  val words = PermissionWords(
    "Aria risponde a quest'app senza chiederti niente.",
    "Alla prossima domanda di quest'app, PampAI ti chiede prima.",
    "Le domande di quest'app vengono rifiutate e quelle in corso si fermano.",
  )
  Column(Modifier.selectableGroup()) {
    PermissionOrder.forEachIndexed { index, state ->
      if (index > 0) FluidListDivider()
      FluidChoiceRow(
        title = consentLabel(state),
        subtitle = words.of(state),
        selected = app.appConsent == state,
        onSelect = { onSelect(state) },
        modifier = Modifier.testTag(permissionTag("assist-app", state, app.packageName)),
      )
    }
  }
}

/** Un permesso in più dell'app (la pagina, i file…): che cos'e', i tre tasti e la riga di quello scelto. */
@Composable
private fun PermissionChoice(
  title: String,
  detail: String,
  words: PermissionWords,
  current: AiAssistConsentState,
  tag: String,
  packageName: String,
  onSelect: (AiAssistConsentState) -> Unit,
) {
  Column {
    FluidListRow(title = title, subtitle = detail, disclosure = false, modifier = Modifier.testTag("$tag-$packageName"))
    Column(
      modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FlowRow(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PermissionOrder.forEach { state ->
          FluidChip(
            label = consentLabel(state),
            selected = current == state,
            onClick = { if (current != state) onSelect(state) },
            // Con TalkBack ogni tasto dice anche di quale permesso e' e che cosa succede.
            modifier = Modifier.testTag(permissionTag(tag, state, packageName))
              .semantics { contentDescription = "$title: ${consentLabel(state)}. ${words.of(state)}" },
          )
        }
      }
      Text(words.of(current), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
