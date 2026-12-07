package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.pampa.pampai.core.assistant.db.UsageEventDao

/** F12.pampai.4a1 · I consumi delle domande delle app, solo numeri (scheletro). */
class AssistUsage(private val dao: UsageEventDao) {
  fun sink(): AiUsageSink = TODO("F12.pampai.4a1")
}
