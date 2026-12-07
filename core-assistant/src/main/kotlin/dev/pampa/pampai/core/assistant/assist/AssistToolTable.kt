package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules
import dev.antigravity.fluidengine.ai.tools.AiTool

/** F12.pampai.4a1 · La tabella degli strumenti delle domande delle altre app (scheletro). */
object AssistToolTable {
  val WebTools: Set<String> = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta")

  fun isRead(tool: AiTool<*>): Boolean = TODO("F12.pampai.4a1")

  fun admits(rules: AiAssistToolRules, tool: AiTool<*>): Boolean = TODO("F12.pampai.4a1")
}
