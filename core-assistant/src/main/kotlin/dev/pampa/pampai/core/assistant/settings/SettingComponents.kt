package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.provider.OpenRouterDataPolicy
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import kotlinx.coroutines.CancellationException

/**
 * F12.pampai.20b · I «componenti» delle impostazioni che `imposta` riscrive: ognuno si legge e si scrive come testo, cosi'
 * un cambio salva lo stato esatto di prima e di dopo ([SettingChangeRecord.beforePayload] / `afterPayload`) e l'«Annulla»
 * vede se nel frattempo qualcuno l'ha cambiato di nuovo. Mai un segreto: niente chiavi, niente testi dell'utente.
 *
 * Gli id: `followUps`, `haptics` (`acceso|forza`), `typingHaptics`, `speakReplies`, `ttsEngine`, `ttsVoice`, `sttMode`,
 * `startInText`, `chat.‹id›` (la scelta del modello di una chat), `chatModel.‹PROVIDER›`, `chatOrder`, `failover`, `thinking`
 * (`auto|scelta|livello`), `quickCommands`, `todaySections`, `webSearch`, `memoryAutoSave`, `replyNotifications`, `theme`
 * (`MODO|amoled`), `actions`, `trusted`, `orDataPolicy`, `freeOnly`, `spendCap`, `consent.‹pacchetto›`.
 */
class SettingComponents(
  private val pampai: PampaiSettingsStore,
  private val ai: AiSettingsStore,
  private val engine: EngineSettingsStore,
  private val ports: SettingPorts,
) {

  suspend fun read(id: String): String {
    prefixed(id)?.let { return it }
    return when (id) {
      "haptics", "theme" -> readEngine(id)
      "speakReplies", "chatOrder", "actions", "orDataPolicy", "freeOnly" -> readAi(id)
      "memoryAutoSave" -> ports.memoryAutoSave()?.toString().orEmpty()
      "thinking" -> {
        val p = pampai.current()
        "${p.thinkingAuto}|${p.thinkingChoice?.name.orEmpty()}|${ai.current().thinking.name}"
      }
      else -> readPampai(id)
    }
  }

  private suspend fun prefixed(id: String): String? = when {
    id.startsWith(CHAT) -> ports.chatChoice(id.removePrefix(CHAT).toLong())
    id.startsWith(CHAT_MODEL) -> ai.current().chatModels[ProviderId.valueOf(id.removePrefix(CHAT_MODEL))].orEmpty()
    id.startsWith(CONSENT) -> ports.appConsent(id.removePrefix(CONSENT))?.name.orEmpty()
    else -> null
  }

  private suspend fun readPampai(id: String): String {
    val p = pampai.current()
    return when (id) {
      "followUps" -> p.followUps.toString()
      "typingHaptics" -> p.typingHaptics.name
      "ttsEngine" -> p.ttsEngine.name
      "ttsVoice" -> p.ttsVoice.orEmpty()
      "sttMode" -> p.sttMode.name
      "startInText" -> p.startInText.toString()
      "failover" -> p.failoverEnabled.toString()
      "quickCommands" -> p.quickCommands.toString()
      "todaySections" -> joinToday(p.todaySections)
      "webSearch" -> p.webSearchViaProvider.toString()
      "replyNotifications" -> p.replyNotifications.toString()
      "trusted" -> p.trustedActions.sorted().joinToString(",")
      "spendCap" -> p.spendCapDailyRequests?.toString().orEmpty()
      else -> error("componente sconosciuto")
    }
  }

  private suspend fun readAi(id: String): String {
    val a = ai.current()
    return when (id) {
      "speakReplies" -> a.speakReplies.toString()
      "chatOrder" -> a.chatOrder.joinToString(",") { it.name }
      "actions" -> a.actionsEnabled.toString()
      "orDataPolicy" -> a.openRouterDataPolicy.name
      else -> a.modelStyle.freeOnly.toString()
    }
  }

  private suspend fun readEngine(id: String): String {
    val e = engine.current()
    return if (id == "haptics") "${e.hapticsEnabled}|${e.hapticsStrength}" else "${e.themeMode.name}|${e.amoledEnabled}"
  }

  /** Scrive [value] in [id]; falso se non si e' potuto (la cassaforte della memoria in sola lettura, un errore). */
  suspend fun write(id: String, value: String): Boolean = try {
    writeOrFail(id, value)
  } catch (e: CancellationException) {
    throw e
  } catch (_: Throwable) {
    false
  }

  private suspend fun writeOrFail(id: String, value: String): Boolean {
    when {
      id.startsWith(CHAT) -> ports.setChatChoice(id.removePrefix(CHAT).toLong(), value)
      id.startsWith(CHAT_MODEL) -> ai.setChatModel(ProviderId.valueOf(id.removePrefix(CHAT_MODEL)), value.ifEmpty { null })
      id.startsWith(CONSENT) -> return ports.setAppConsent(
        id.removePrefix(CONSENT),
        value.takeIf { it.isNotEmpty() }?.let(AiAssistConsentState::valueOf) ?: AiAssistConsentState.NotAsked,
      )
      id == "memoryAutoSave" -> return ports.setMemoryAutoSave(value.toBooleanStrict())
      id == "haptics" || id == "theme" -> writeEngine(id, value)
      id == "speakReplies" || id == "chatOrder" || id == "actions" || id == "orDataPolicy" || id == "freeOnly" -> writeAi(id, value)
      else -> writePampai(id, value)
    }
    return true
  }

  private suspend fun writePampai(id: String, value: String) {
    when (id) {
      "followUps" -> pampai.setFollowUps(value.toBooleanStrict())
      "typingHaptics" -> pampai.setTypingHaptics(TypingHaptics.valueOf(value))
      "ttsEngine" -> pampai.setTtsEngine(TtsEngine.valueOf(value))
      "ttsVoice" -> pampai.setTtsVoice(value.ifEmpty { null })
      "sttMode" -> pampai.setSttMode(SttMode.valueOf(value))
      "startInText" -> pampai.setStartInText(value.toBooleanStrict())
      "failover" -> pampai.setFailoverEnabled(value.toBooleanStrict())
      "quickCommands" -> pampai.setQuickCommands(value.toBooleanStrict())
      "todaySections" -> pampai.setTodaySections(splitToday(value))
      "webSearch" -> pampai.setWebSearchViaProvider(value.toBooleanStrict())
      "replyNotifications" -> pampai.setReplyNotifications(value.toBooleanStrict())
      "trusted" -> pampai.setTrustedActions(value.split(',').filter { it.isNotBlank() }.toSet())
      "spendCap" -> pampai.setSpendCapDailyRequests(value.toIntOrNull())
      "thinking" -> writeThinking(value)
      else -> error("componente sconosciuto")
    }
  }

  private suspend fun writeThinking(value: String) {
    val (auto, choice, level) = value.split('|').let { Triple(it[0], it[1], it[2]) }
    ai.setThinking(ThinkingLevel.valueOf(level))
    pampai.restoreThinking(auto.toBooleanStrict(), choice.takeIf { it.isNotEmpty() }?.let(ThinkingChoice::valueOf))
  }

  private suspend fun writeAi(id: String, value: String) {
    when (id) {
      "speakReplies" -> ai.setSpeakReplies(value.toBooleanStrict())
      "chatOrder" -> ai.setChatOrder(value.split(',').map(ProviderId::valueOf))
      "actions" -> ai.setActionsEnabled(value.toBooleanStrict())
      "orDataPolicy" -> ai.setOpenRouterDataPolicy(OpenRouterDataPolicy.valueOf(value))
      else -> ModelStyleEdits.update(ai) { it.copy(freeOnly = value.toBooleanStrict()) }
    }
  }

  private suspend fun writeEngine(id: String, value: String) {
    val (first, second) = value.split('|').let { it[0] to it[1] }
    if (id == "haptics") {
      engine.update { it.copy(hapticsEnabled = first.toBooleanStrict(), hapticsStrength = second.toFloat()) }
    } else {
      engine.update { it.copy(themeMode = ThemeMode.valueOf(first), amoledEnabled = second.toBooleanStrict()) }
    }
  }

  companion object {
    const val CHAT = "chat."
    const val CHAT_MODEL = "chatModel."
    const val CONSENT = "consent."

    fun joinToday(sections: Set<String>): String = TODAY_SECTIONS.filter { it in sections }.joinToString(",")

    fun splitToday(value: String): Set<String> = value.split(',').filterTo(LinkedHashSet()) { it in TODAY_SECTIONS }
  }
}
