package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop

/**
 * Il fondale della chat: fondo, velatura e aurora, registrato per primo e opaco. F12.pampai.6b1 (§ 1.3): la chat e' una
 * `FluidScreen`, che registra da se' il corpo (la lista) nel suo `bodyBackdrop` e lo combina col canvas ereditato
 * (`LocalFluidCanvasBackdrop`); la pila canvas + corpo arriva all'`overlay` e, alla radice, da `chrome.activeBackdrop`.
 * Qui resta solo il [canvas]: un corpo e una pila tenuti da PampAI sarebbero vuoti, e chi li rifrangesse vedrebbe solo il
 * fondale, senza i messaggi.
 */
@Stable
class ChatBackdrops(val canvas: GlassBackdropState)

@Composable
fun rememberChatBackdrops(): ChatBackdrops {
  val canvas = rememberGlassBackdrop()
  return remember(canvas) { ChatBackdrops(canvas) }
}
