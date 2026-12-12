package dev.pampa.pampai.feature.assistant.memory

import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPage
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryStrings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.startup.MemoryMigrationStartupStep

internal const val MEMORY_VAULT_PROBLEM_TAG = "memory-vault-problem"

/**
 * Pagina «Cosa ricordo di te», montata su [FluidMemoryPage] di `engine-ai-ui` (in italiano).
 * Se la cassaforte e' illeggibile mostra un avviso chiaro in cima e resta in sola lettura da Room.
 */
@Composable
fun MemoryRoute(onBack: () -> Unit, viewModel: MemoryViewModel = hiltViewModel()) {
  val memories by viewModel.memories.collectAsStateWithLifecycle()
  val pending by viewModel.pending.collectAsStateWithLifecycle()
  val exclusions by viewModel.exclusions.collectAsStateWithLifecycle()
  val blockedApps by viewModel.blockedApps.collectAsStateWithLifecycle()
  val autoSave by viewModel.autoSave.collectAsStateWithLifecycle()
  val vaultProblem by viewModel.vaultProblem.collectAsStateWithLifecycle()
  val migrationBlocked by viewModel.migrationBlocked.collectAsStateWithLifecycle()
  val appLabels by viewModel.appLabels.collectAsStateWithLifecycle()
  val notifications = LocalFluidNotificationHostState.current
  val context = LocalContext.current

  LaunchedEffect(viewModel) {
    viewModel.feedback.collect { text ->
      val host = notifications
      if (host != null) {
        host.show(
          FluidNotification(
            id = "memory-feedback-${System.nanoTime()}",
            title = "Cosa ricordo di te",
            message = text,
            tone = FluidNotificationTone.Info,
            durationMillis = 4_500L,
            replaceGroup = "pampai-memory-feedback",
          ),
        )
      } else {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
      }
    }
  }

  val actions = remember(viewModel) {
    FluidMemoryActions(
      add = viewModel::add,
      correct = viewModel::correct,
      setPinned = viewModel::setPinned,
      forget = viewModel::forget,
      forgetAll = viewModel::forgetAll,
      forgetFromApp = viewModel::forgetFromApp,
      setAppBlocked = viewModel::setAppBlocked,
      answer = viewModel::answer,
      setAutoSave = viewModel::setAutoSave,
      forgetAndExclude = viewModel::forgetAndExclude,
      include = viewModel::include,
    )
  }

  MemoryScreen(
    memories = memories,
    pending = pending,
    exclusions = exclusions,
    blockedApps = blockedApps,
    autoSave = autoSave,
    vaultProblem = vaultProblem,
    actions = actions,
    onBack = onBack,
    onRetryOpen = viewModel::retryOpenVault,
    // C14: una tabella gia' pronta (letta fuori dal filo principale), mai il PackageManager durante la composizione.
    appLabel = { pkg -> appLabels[pkg] },
    migrationBlocked = migrationBlocked,
    onRetryMigration = viewModel::retryMigration,
  )
}

internal const val MEMORY_MIGRATION_BLOCKED_TAG = "memory-migration-blocked"

/** Il banner del passaggio fermo (F12.pampai.3, C5 / Opus P6): perche' i ricordi di prima non sono ancora qui. */
internal fun migrationBlockedMessage(reason: String): String = "I ricordi di prima non sono ancora passati: " + when (reason) {
  MemoryMigrationStartupStep.BLOCKED_RECOVERY_NOTICE ->
    "c'e' un avviso sul recupero dei dati da leggere. Finche' resta aperto, la memoria aspetta per non perdere niente."
  MemoryMigrationStartupStep.BLOCKED_EMPTY_WITH_BROKEN ->
    "l'archivio e' stato messo da parte dopo un problema. La memoria aspetta, cosi' i ricordi di prima non vanno persi."
  MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED ->
    "la scrittura nella memoria non e' riuscita. Riprovo al prossimo avvio, o adesso con «Riprova»."
  MemoryMigrationStartupStep.BLOCKED_VERIFY_FAILED ->
    "il controllo dopo il passaggio non e' tornato. Riprovo al prossimo avvio, o adesso con «Riprova»."
  else -> "il passaggio e' in attesa. Riprovo al prossimo avvio."
}

private fun migrationRetryable(reason: String): Boolean =
  reason == MemoryMigrationStartupStep.BLOCKED_WRITE_FAILED || reason == MemoryMigrationStartupStep.BLOCKED_VERIFY_FAILED

@Composable
internal fun MemoryScreen(
  memories: List<AiMemory>?,
  pending: List<AiMemoryNotice> = emptyList(),
  exclusions: List<AiMemoryExclusion> = emptyList(),
  blockedApps: Set<String> = emptySet(),
  autoSave: Boolean? = false,
  vaultProblem: MemoryVaultProblem? = null,
  actions: FluidMemoryActions,
  onBack: () -> Unit,
  onRetryOpen: () -> Unit = {},
  appLabel: (String) -> String? = { null },
  migrationBlocked: String? = null,
  onRetryMigration: () -> Unit = {},
) {
  val strings = FluidMemoryStrings.of(fluidLanguage())
  val readOnly = vaultProblem != null
  // C14 (Opus P9): la pagina tiene da se' la barra di stato (FluidScreen legge l'inset vero). I banner stanno sotto la
  // pagina, sopra la barra di navigazione: prima il banner in cima aggiungeva una seconda fascia di barra di stato.
  Column(Modifier.fillMaxSize()) {
    FluidMemoryPage(
      ambient = FluidAmbient(tone = FluidHeroTone.Primary),
      memories = memories,
      actions = actions,
      onBack = onBack,
      modifier = Modifier.weight(1f),
      strings = strings,
      blockedApps = blockedApps,
      secretLike = { AiMemoryPolicy.looksSecret(it.text) },
      // In sola lettura niente domande, interruttori o esclusioni da toccare: le azioni sarebbero rifiutate.
      pending = if (readOnly) emptyList() else pending,
      autoSave = if (readOnly) null else autoSave,
      exclusions = if (readOnly) emptyList() else exclusions,
      appLabel = appLabel,
    )
    if (vaultProblem != null) {
      MemoryBanner(
        tag = MEMORY_VAULT_PROBLEM_TAG,
        title = "Memoria in sola lettura",
        message = vaultProblem.message,
        action = "Riprova ad aprire",
        onAction = onRetryOpen,
      )
    } else if (migrationBlocked != null) {
      MemoryBanner(
        tag = MEMORY_MIGRATION_BLOCKED_TAG,
        title = "Passaggio in attesa",
        message = migrationBlockedMessage(migrationBlocked),
        action = if (migrationRetryable(migrationBlocked)) "Riprova" else null,
        onAction = onRetryMigration,
      )
    }
  }
}

@Composable
private fun MemoryBanner(tag: String, title: String, message: String, action: String?, onAction: () -> Unit) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .testTag(tag),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    FluidInlineMessage(title = title, message = message, tone = FluidTone.Warning, glass = true)
    if (action != null) {
      FluidButton(text = action, onClick = onAction, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small)
    }
  }
}
