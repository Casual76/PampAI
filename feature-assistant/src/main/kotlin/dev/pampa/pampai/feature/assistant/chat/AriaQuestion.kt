package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleCollapse
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleColors
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings

/**
 * F12.pampai.6b3 (§ 1, C11, P-63, P-83) · Parametri comuni della domanda nei quattro punti
 * (`UserBubble`, `LiveBubble`, `QueuedBubble`, «Dalle app»): grigio neutro opaco (`glass = false`),
 * raccordo da 6 dp con codina sporgente speculare in RTL (`tail = true`), compattazione di serie
 * oltre 6 righe o 400 caratteri, stringhe di Aria. Centralizzati qui perche' i quattro punti non
 * divergano mai.
 */
internal object AriaQuestion {
  val Shape: Shape = FluidBubbleDefaults.TailShape
  val Collapse: FluidBubbleCollapse = FluidBubbleCollapse()
  const val Tail: Boolean = true
  const val Glass: Boolean = false
  val Strings: FluidChatStrings = AriaChatStrings

  @Composable
  fun colors(): FluidBubbleColors = FluidBubbleDefaults.neutralColors()

  /** Chiave salvabile per lo stato compatta/aperta di una domanda salvata, univoca per conversazione (E-8). */
  fun messageKey(conversationId: Long, messageId: Long): String = "$conversationId:$messageId"

  /** Chiave salvabile per la domanda viva della chat nuova, univoca per conversazione (E-8). */
  fun liveKey(conversationId: Long?): String = "${conversationId ?: 0L}:live"

  /** Chiave salvabile per una domanda in coda alla posizione [index], univoca per conversazione (E-8). */
  fun queuedKey(conversationId: Long?, index: Int): String = "${conversationId ?: 0L}:coda-$index"

  /** Chiave salvabile per una domanda di «Dalle app», univoca per chat e turno (E-8). */
  fun assistKey(chatId: String, seq: Int): String = "assist:$chatId:$seq"
}
