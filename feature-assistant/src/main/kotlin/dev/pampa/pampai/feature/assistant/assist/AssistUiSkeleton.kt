package dev.pampa.pampai.feature.assistant.assist

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry

internal const val FROM_APPS_DIAGNOSTICS_TAG = "from-apps-diagnostics"
internal const val USAGE_SPEND_CAP_WARNING_TAG = "usage-spend-cap-warning"
internal const val USAGE_SPEND_CAP_BLOCKED_TAG = "usage-spend-cap-blocked"

data class AssistAppItem(
  val packageName: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val installed: Boolean = false,
  val appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val fileConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val supportsPage: Boolean = false,
  val supportsFile: Boolean = false,
  val fileHostReady: Boolean = false,
  val memoryProposalAllowed: Boolean = true,
  val historyCount: Int = 0,
)

data class FromAppsGroup(
  val app: String,
  val label: String,
  val icon: ImageBitmap? = null,
  val entries: List<AiAssistHistoryEntry>,
)

object SafePageAddress {
  fun validate(address: String?, targetPackage: String): Uri? = null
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
) {
  // Scheletro per prove rosse F12.pampai.4a2
}

@Composable
internal fun FromAppsScreen(
  groups: List<FromAppsGroup>,
  diagnostics: List<String>,
  onBack: () -> Unit,
  onOpenApps: () -> Unit,
  onOpenPage: (app: String, appName: String, uri: Uri) -> Unit,
  onDeleteEntry: (String) -> Unit,
  onDeleteApp: (String) -> Unit,
  onClearAll: () -> Unit,
  initialApp: String? = null,
) {
  // Scheletro per prove rosse F12.pampai.4a2
}
