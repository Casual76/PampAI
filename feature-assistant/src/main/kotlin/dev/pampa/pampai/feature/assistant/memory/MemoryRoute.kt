package dev.pampa.pampai.feature.assistant.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
    appLabel = viewModel::appLabel,
  )
}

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
) {
  val strings = FluidMemoryStrings.of(fluidLanguage())
  if (vaultProblem == null) {
    FluidMemoryPage(
      memories = memories,
      actions = actions,
      onBack = onBack,
      strings = strings,
      blockedApps = blockedApps,
      secretLike = { AiMemoryPolicy.looksSecret(it.text) },
      pending = pending,
      autoSave = autoSave,
      exclusions = exclusions,
      appLabel = appLabel,
    )
  } else {
    Column(Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp)
          .testTag(MEMORY_VAULT_PROBLEM_TAG),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FluidInlineMessage(
          title = "Memoria in sola lettura",
          message = vaultProblem.message,
          tone = FluidTone.Warning,
          glass = true,
        )
        FluidButton(
          text = "Riprova ad aprire",
          onClick = onRetryOpen,
          style = FluidButtonStyle.Tinted,
          size = FluidButtonSize.Small,
        )
      }
      FluidMemoryPage(
        memories = memories,
        actions = actions,
        onBack = onBack,
        modifier = Modifier.weight(1f),
        strings = strings,
        blockedApps = blockedApps,
        secretLike = { AiMemoryPolicy.looksSecret(it.text) },
        pending = emptyList(),
        autoSave = null,
        exclusions = emptyList(),
        appLabel = appLabel,
      )
    }
  }
}
