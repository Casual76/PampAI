package dev.pampa.pampai.feature.assistant.assist

import androidx.compose.runtime.Composable

/** F12.pampai.4b · Scheletro della pagina della chat dei file. */
@Composable
internal fun AssistFileChatScreen(
  state: AssistFileChatUi,
  onBack: () -> Unit,
  onSend: (String) -> Unit,
  onToolsChange: (Boolean) -> Unit,
  onDelete: () -> Unit,
  onChangePages: () -> Unit = {},
  onDismissError: () -> Unit = {},
) {
}

internal const val ASSIST_CHAT_LIST_TAG = "assist-chat-list"
internal const val ASSIST_CHAT_DISCLOSURE_TAG = "assist-chat-disclosure"
internal const val ASSIST_CHAT_PAGES_TAG = "assist-chat-pages"
internal const val ASSIST_CHAT_TOOLS_TAG = "assist-chat-tools"
internal const val ASSIST_CHAT_TOOLS_LOCKED_TAG = "assist-chat-tools-locked"
internal const val ASSIST_CHAT_SWITCH_TAG = "assist-chat-switch"
internal const val ASSIST_CHAT_EXPIRED_TAG = "assist-chat-expired"
internal const val ASSIST_CHAT_QUEUED_TAG = "assist-chat-queued"
internal const val ASSIST_CHAT_INPUT_TAG = "assist-chat-input"
internal const val ASSIST_CHAT_SEND_TAG = "assist-chat-send"
internal const val ASSIST_CHAT_DELETE_TAG = "assist-chat-delete"
