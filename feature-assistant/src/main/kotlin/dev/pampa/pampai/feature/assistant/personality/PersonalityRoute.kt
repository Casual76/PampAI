package dev.pampa.pampai.feature.assistant.personality

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareStaged
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.personality.PersonalityPolicy
import dev.pampa.pampai.core.assistant.personality.PersonalitySnapshot
import dev.pampa.pampai.core.assistant.personality.PersonalityVersion
import kotlinx.coroutines.launch

internal const val PERSONALITY_EDITOR_TAG = "personality-editor"
internal const val PERSONALITY_SAVE_TAG = "personality-save"
internal const val PERSONALITY_BASE_TAG = "personality-base"
internal const val PERSONALITY_READ_ONLY_TAG = "personality-read-only"
internal const val PERSONALITY_DOWNLOAD_TAG = "personality-download"
internal const val PERSONALITY_DEFAULT_TAG = "personality-default"
internal fun personalityVersionTag(id: String) = "personality-version-$id"
internal fun personalityRestoreTag(id: String) = "personality-restore-$id"

/**
 * F12.pampai.20a · «La personalità di Aria», sotto «Aria e tu». Gli esiti delle azioni arrivano come notifica di vetro
 * (come «Cosa ricordo di te»); «Scarica `soul.md`» apre il selettore di Android col file Markdown.
 */
@Composable
fun PersonalityRoute(onBack: () -> Unit, viewModel: PersonalityViewModel = hiltViewModel()) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val notifications = LocalFluidNotificationHostState.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  suspend fun showNotice(text: String) {
    val host = notifications
    if (host != null) {
      host.show(
        FluidNotification(
          id = "personality-${System.nanoTime()}",
          title = PersonalityTexts.TITLE,
          message = text,
          tone = FluidNotificationTone.Info,
          durationMillis = 4_500L,
          replaceGroup = "pampai-personality",
        ),
      )
    } else {
      android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    }
  }

  LaunchedEffect(viewModel) {
    viewModel.messages.collect { text -> showNotice(text) }
  }

  PersonalityScreen(
    state = state,
    onBack = onBack,
    onSave = viewModel::save,
    onRestoreDefault = viewModel::restoreDefault,
    onRestoreVersion = viewModel::restoreVersion,
    onRetry = viewModel::retry,
    saveFailed = viewModel.saveFailed.collectAsStateWithLifecycle().value,
    onDownload = {
      scope.launch {
        val file = viewModel.exportFile()
        if (file == null) {
          showNotice(PersonalityTexts.EXPORT_FAILED)
          return@launch
        }
        // C4: se l'oggetto ha ancora file locali da copiare o nessun Uri pronto, passa da `FluidShareFiles.stage`.
        val raw = FluidShareItem.file(context, file, mimeType = "text/markdown", title = "soul.md")
        val ready = if (raw.needsCopy || raw.uris.isEmpty()) {
          when (val staged = FluidShareFiles.stage(context, raw)) {
            is FluidShareStaged.Ready -> staged.item
            is FluidShareStaged.Failed -> null
          }
        } else {
          raw
        }
        if (ready == null || ready.uris.isEmpty()) {
          showNotice(PersonalityTexts.EXPORT_FAILED)
          return@launch
        }
        runCatching { context.startActivity(FluidShareIntents.chooser(context, ready, title = PersonalityTexts.CHOOSER)) }
          .onFailure { showNotice(PersonalityTexts.EXPORT_FAILED) }
      }
    },
  )
}

/** La pagina senza ViewModel, per le prove: [state] dalla cassaforte, le azioni passate da fuori. */
@Composable
internal fun PersonalityScreen(
  state: PersonalitySnapshot,
  onBack: () -> Unit,
  onSave: (String) -> Unit,
  onRestoreDefault: () -> Unit,
  onRestoreVersion: (String) -> Unit,
  onRetry: () -> Unit = {},
  onDownload: () -> Unit = {},
  /** Quante volte il salvataggio non e' riuscito: la bozza torna «da salvare». */
  saveFailed: Int = 0,
) {
  val readOnly = state.readOnlyProblem != null
  // N4: editor e salvataggio restano disabilitati finche' la cassaforte non ha finito di caricare; una bozza sporca non si azzera.
  val editable = state.loaded && !readOnly
  var draft by rememberSaveable { mutableStateOf(state.soulText) }
  var dirty by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(state.loaded, state.soulText) {
    if (!dirty || state.soulText == draft) {
      draft = state.soulText
      dirty = false
    }
  }
  var confirmDefault by rememberSaveable { mutableStateOf(false) }
  var confirmLeave by rememberSaveable { mutableStateOf(false) }
  // Il testo appena mandato a «Salva»: finche' la cassaforte non risponde non e' una bozza da perdere. Se il salvataggio non
  // riesce ([saveFailed]) torna a esserlo.
  var saving by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(saveFailed) { if (saveFailed > 0) saving = null }
  val unsaved = editable && draft != state.soulText && draft != saving
  // La freccia e il gesto Indietro passano dalla stessa domanda. Col gestore acceso il gesto non mostra nemmeno l'anteprima
  // della pagina sotto: la pagina resta ferma e compare la domanda.
  val leave = { if (unsaved) confirmLeave = true else onBack() }
  FluidBackHandler(enabled = unsaved) { confirmLeave = true }
  var restoring by rememberSaveable { mutableStateOf<String?>(null) }
  val tooLong = draft.length > PersonalityPolicy.MAX_SOUL_CHARS
  val changed = draft != state.soulText
  val currentId = state.history.firstOrNull()?.id

  FluidScreen(
    title = PersonalityTexts.TITLE,
    subtitle = PersonalityTexts.SUBTITLE,
    onBack = leave,
    ambient = FluidAmbient(tone = FluidHeroTone.Primary),
    itemSpacing = 12.dp,
  ) {
    if (readOnly) {
      item(key = "read-only") {
        FluidInlineMessage(
          title = PersonalityTexts.READ_ONLY_TITLE,
          message = PersonalityTexts.READ_ONLY_MESSAGE,
          tone = FluidTone.Warning,
          glass = true,
          action = PersonalityTexts.RETRY,
          onClick = onRetry,
          modifier = Modifier.testTag(PERSONALITY_READ_ONLY_TAG),
        )
      }
    }
    item(key = "base-title") { FluidSectionHeader(PersonalityTexts.BASE_TITLE, detail = PersonalityTexts.BASE_DETAIL) }
    item(key = "base") {
      FluidListGroup(glass = true, modifier = Modifier.testTag(PERSONALITY_BASE_TAG)) {
        Text(
          text = state.baseText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        )
      }
    }
    item(key = "soul-title") { FluidSectionHeader(PersonalityTexts.SOUL_TITLE, detail = PersonalityTexts.SOUL_DETAIL) }
    item(key = "soul") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidTextField(
          value = draft,
          onValueChange = {
            draft = it
            dirty = it != state.soulText
          },
          singleLine = false,
          minLines = 8,
          enabled = editable,
          isError = tooLong,
          supportingText = PersonalityTexts.counter(draft.length),
          label = PersonalityTexts.SOUL_TITLE,
          modifier = Modifier.fillMaxWidth().testTag(PERSONALITY_EDITOR_TAG),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
          FluidButton(
            text = PersonalityTexts.SAVE,
            onClick = {
              dirty = false
              saving = draft
              onSave(draft)
            },
            enabled = editable && changed && !tooLong,
            modifier = Modifier.testTag(PERSONALITY_SAVE_TAG),
          )
        }
      }
    }
    item(key = "actions") {
      FluidListGroup(glass = true) {
        FluidListRow(
          title = PersonalityTexts.DOWNLOAD,
          subtitle = PersonalityTexts.DOWNLOAD_DETAIL,
          onClick = onDownload,
          modifier = Modifier.testTag(PERSONALITY_DOWNLOAD_TAG),
        )
        FluidListDivider()
        FluidListRow(
          title = PersonalityTexts.RESTORE_DEFAULT,
          subtitle = PersonalityTexts.RESTORE_DEFAULT_DETAIL,
          onClick = if (editable && !state.isDefault) ({ confirmDefault = true }) else null,
          disclosure = false,
          modifier = Modifier.testTag(PERSONALITY_DEFAULT_TAG),
        )
      }
    }
    if (state.history.isNotEmpty()) {
      item(key = "history-title") {
        FluidSectionHeader(PersonalityTexts.HISTORY_TITLE, detail = PersonalityTexts.historyDetail(state.history.size, state.mergedVersions))
      }
      state.history.forEach { version ->
        item(key = "version-${version.id}") { VersionRow(version, current = version.id == currentId, enabled = editable) { restoring = version.id } }
      }
    }
  }

  if (confirmLeave) {
    FluidAlert(
      onDismissRequest = { confirmLeave = false },
      title = PersonalityTexts.LEAVE_TITLE,
      message = PersonalityTexts.LEAVE_MESSAGE,
      actions = listOf(
        FluidAlertAction(PersonalityTexts.LEAVE_STAY, { confirmLeave = false }),
        FluidAlertAction(PersonalityTexts.LEAVE_CONFIRM, { confirmLeave = false; onBack() }, FluidAlertAction.Emphasis.Destructive),
      ),
    )
  }
  if (confirmDefault) {
    FluidAlert(
      onDismissRequest = { confirmDefault = false },
      title = "${PersonalityTexts.RESTORE_DEFAULT}?",
      message = "Aria torna al testo di partenza. Quello di adesso resta nella cronologia: puoi tornarci quando vuoi.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDefault = false }),
        FluidAlertAction(PersonalityTexts.RESTORE_DEFAULT, { confirmDefault = false; dirty = false; onRestoreDefault() }, FluidAlertAction.Emphasis.Preferred),
      ),
    )
  }
  restoring?.let { id ->
    FluidAlert(
      onDismissRequest = { restoring = null },
      title = "${PersonalityTexts.RESTORE_VERSION}?",
      message = "La personalità torna com'era in quella versione. Anche questo resta nella cronologia.",
      actions = listOf(
        FluidAlertAction("Annulla", { restoring = null }),
        FluidAlertAction(PersonalityTexts.RESTORE_VERSION, { restoring = null; dirty = false; onRestoreVersion(id) }, FluidAlertAction.Emphasis.Preferred),
      ),
    )
  }
}

@Composable
private fun VersionRow(version: PersonalityVersion, current: Boolean, enabled: Boolean, onRestore: () -> Unit) {
  FluidListGroup(glass = true, modifier = Modifier.testTag(personalityVersionTag(version.id))) {
    FluidListRow(
      title = PersonalityTexts.versionTitle(version),
      subtitle = PersonalityTexts.versionSummary(version),
      meta = if (current) PersonalityTexts.CURRENT else null,
      disclosure = false,
    )
    if (!current && enabled) {
      Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) {
        FluidButton(
          text = PersonalityTexts.RESTORE_VERSION,
          onClick = onRestore,
          style = FluidButtonStyle.Tinted,
          size = FluidButtonSize.Medium,
          grip = FluidPressGrip.YieldsToScroll,
          modifier = Modifier.testTag(personalityRestoreTag(version.id)),
        )
      }
    }
  }
}
