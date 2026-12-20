package dev.pampa.pampai.core.assistant

import dev.antigravity.fluidengine.ai.provider.Message

/**
 * Tutto quello che un messaggio porta al servizio, per le prove. Dalla R39 il `toString` di [Message.Assistant] tace il testo,
 * gli argomenti e le parti grezze (SEC-35): una prova di riservatezza che lo leggeva restava verde anche con una fuga.
 */
internal fun Message.wireText(): String = when (this) {
  is Message.System -> "System($text)"
  is Message.User -> "User($parts)"
  is Message.Assistant -> "Assistant($text, ${toolCalls.map { "${it.name} ${it.arguments}" }}, $raw)"
  is Message.ToolResult -> "ToolResult($name, $content)"
}

internal fun Iterable<Message>.wireText(): String = joinToString("\n") { it.wireText() }
