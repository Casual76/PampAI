package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** F12.pampai.4a1 · Il contesto degli strumenti di una domanda di un'altra app (scheletro). */
class AssistToolContexts @Inject constructor(
  @ApplicationContext private val context: Context,
  private val gate: PampaiConfirmationGate,
  private val memory: MemoryRepository,
  private val conversations: ConversationsRepository,
  private val settings: PampaiSettingsStore,
  private val http: AiHttp,
  private val permissions: PermissionGate,
  private val reminders: ReminderRepository,
  private val fluidify: FluidifyClient,
  private val usage: UsageRepository,
  private val aiSettings: AiSettingsStore,
  private val variant: PampaiVariant,
) {
  fun create(call: AiAssistCall, provider: ReadyProvider?, summary: String, connected: Set<String>): PampaiToolContext = TODO("F12.pampai.4a1")
}
