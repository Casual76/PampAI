package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** F12.pampai.4a1 · Se PampAI puo' rispondere alle app (scheletro). */
@Singleton
class AssistReadiness internal constructor(
  private val data: StateFlow<DataStartupState>,
  private val enabled: StateFlow<Boolean?>,
) {
  @Inject constructor(dataStartup: DataStartup, settings: AiSettingsStore, keys: AiKeyStore) : this(
    dataStartup.state,
    combine(settings.settings, keys.anyVerified) { s, anyKey -> s.enabled && anyKey }
      .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, null),
  )

  fun state(): ReadyState = TODO("F12.pampai.4a1")
}
