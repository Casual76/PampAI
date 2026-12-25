package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.runtime.unsentLoss
import dev.pampa.pampai.core.assistant.settings.SettingPlanResult.Ready
import dev.pampa.pampai.core.assistant.settings.SettingPlanResult.Refused
import dev.pampa.pampai.core.assistant.settings.SettingValues.norm
import dev.pampa.pampai.core.assistant.settings.SettingValues.onOff
import dev.pampa.pampai.core.assistant.settings.SettingValues.onOffLabel
import dev.pampa.pampai.core.assistant.voice.GeminiTts

/**
 * F12.pampai.20b · Da una richiesta di `imposta` al cambio pronto ([SettingPlan]): il valore capito, la classe (subito o con
 * un tocco, A3/DC-8/DC-20, PA-06), le frasi della card e del foglio di conferma. Non scrive niente: lo fa
 * [SettingChangeExecutor] dopo l'eventuale tocco.
 */
class SettingChangePlanner(
  private val components: SettingComponents,
  private val pampai: PampaiSettingsStore,
  private val ai: AiSettingsStore,
  private val engine: EngineSettingsStore,
  private val conversations: ConversationsRepository,
  private val ports: SettingPorts,
  /** Quante domande in coda o non inviate se ne vanno con la cronologia. */
  private val unsent: () -> Int = { 0 },
) {

  suspend fun plan(request: SettingRequest): SettingPlanResult {
    val entry = PampaiSettingCatalog.find(request.key) ?: return Refused("«${request.key}» non è un'impostazione che conosco.")
    if (listOfNotNull(request.value, request.reason).any(AiMemoryPolicy::looksSecret)) {
      return Refused(if (entry.key == "chiavi") SECRET_KEY else SECRET)
    }
    val ready = when (entry.section) {
      "cancellazioni" -> planDeletion(entry, request)
      "permessi" -> planPermission(entry, request)
      else -> planPreference(entry, request)
    }
    return (ready as? Ready)?.let { unchangedOrReady(it.plan) } ?: ready
  }

  private suspend fun planPreference(entry: SettingEntry, request: SettingRequest): SettingPlanResult = when (entry.key) {
    in BOOLEANS -> planBoolean(entry, request)
    "come_risponde" -> planPersonality(entry, request)
    "aptica" -> planHaptics(entry, request)
    "servizio" -> planService(entry, request)
    "modello" -> planModel(entry, request)
    "ordine_servizi" -> planOrder(entry, request)
    "ragionamento" -> planThinking(entry, request)
    "oggi" -> planToday(entry, request)
    "tema" -> planTheme(entry, request)
    "azioni_fidate" -> planTrusted(entry, request)
    "solo_gratuiti" -> planFreeOnly(entry, request)
    "tetto_spesa" -> planSpendCap(entry, request)
    "chiavi" -> Ready(
      SettingPlan(
        entry, summary = "Ho aperto «Chiavi e privacy»", beforeLabel = "—", afterLabel = "Pagina aperta",
        confirm = SettingConfirm("Aprire «Chiavi e privacy»?", "Aria non vede mai le chiavi: potrai aggiungerla, cambiarla o toglierla direttamente lì."),
        op = SettingOp.OpenPage("chiavi"), chip = "[[impostazioni:chiavi]]",
      ),
    )
    else -> planChoice(entry, request)
  }

  /** Niente da fare se ogni componente ha gia' il valore nuovo. */
  private suspend fun unchangedOrReady(plan: SettingPlan): SettingPlanResult {
    if (plan.changes.isEmpty() || plan.op != null) return Ready(plan)
    val same = plan.changes.all { (id, value) -> components.read(id) == value }
    return if (same) SettingPlanResult.Unchanged("«${plan.entry.title}» è già così: ${plan.afterLabel}.") else Ready(plan)
  }

  // ── Classe A ──────────────────────────────────────────────────────────────────────────────────────────────────────

  private suspend fun planBoolean(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val component = BOOLEANS.getValue(entry.key)
    val on = onOff(request.value) ?: return Refused("per «${entry.title}» dimmi on oppure off.")
    if (entry.key == "ricorda_da_solo" && ports.memoryAutoSave() == null) {
      return Refused("la cassaforte della memoria non è pronta o è in sola lettura: «Ricorda da solo» non si cambia adesso.")
    }
    val before = components.read(component).toBooleanStrictOrNull() ?: !on
    val notes = if (entry.key == "notifiche_risposte" && on && !ports.notificationsAllowed()) {
      listOf("le notifiche di PampAI sono spente in Android: l'utente le abilita da [[impostazioni:permessi]]")
    } else {
      emptyList()
    }
    val noun = NOUNS[entry.key] ?: "«${entry.title}»"
    return Ready(
      SettingPlan(
        entry, summary = "Ho ${if (on) "acceso" else "spento"} $noun", beforeLabel = onOffLabel(before), afterLabel = onOffLabel(on),
        changes = mapOf(component to on.toString()), notes = notes,
        confirm = ACTIONS_ON.takeIf { entry.key == "azioni" && on && request.afterReading },
      ),
    )
  }

  private suspend fun planPersonality(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val value = request.value?.trim().orEmpty()
    if (value.isEmpty()) return Refused("dimmi come vuoi che ti risponda, in breve.")
    val remove = norm(value).startsWith("togli:")
    val text = if (remove) value.substringAfter(':').trim() else value
    if (text.isEmpty()) return Refused("dimmi quale riga togliere.")
    val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() } ?: "me l'hai chiesto tu"
    val op = if (remove) SettingOp.Personality(text, "", reason) else SettingOp.Personality("", text, reason)
    val summary = if (remove) "Ho tolto da come ti rispondo: «$text»" else "Ho cambiato come ti rispondo: «$text»"
    return Ready(
      SettingPlan(entry, summary = summary, beforeLabel = if (remove) text else "—", afterLabel = if (remove) "—" else text, op = op),
    )
  }

  private suspend fun planHaptics(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val e = engine.current()
    val v = norm(request.value)
    val strength = STRENGTHS[v] ?: v.replace(',', '.').toFloatOrNull()?.takeIf { it in 0.5f..2.0f }
    val enabled = onOff(v) ?: if (strength != null) true else return Refused("per l'aptica dimmi on, off, leggera, normale, forte o un numero da 0.5 a 2.0.")
    val next = "$enabled|${strength ?: e.hapticsStrength}"
    val after = hapticsLabel(enabled, strength ?: e.hapticsStrength)
    return Ready(
      SettingPlan(
        entry, summary = if (enabled) "Ho messo l'aptica: $after" else "Ho spento l'aptica",
        beforeLabel = hapticsLabel(e.hapticsEnabled, e.hapticsStrength), afterLabel = after, changes = mapOf("haptics" to next),
      ),
    )
  }

  /** Le voci a scelta fra pochi valori: vibrazione mentre scrive, motore e voce di lettura, riconoscimento, politica dei dati. */
  private suspend fun planChoice(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val (component, options) = CHOICES[entry.key] ?: return Refused("«${entry.title}» non si cambia così.")
    val wanted = norm(request.value)
    val picked = options.entries.firstOrNull { (word, _) -> word == wanted }?.value
      ?: (if (entry.key == "voce_lettura") GeminiTts.VOICES.firstOrNull { it.equals(wanted, ignoreCase = true) } else null)
      ?: return Refused("per «${entry.title}» i valori sono: ${entry.allowedValues}.")
    val current = components.read(component)
    return Ready(
      SettingPlan(
        entry, summary = "Ho cambiato «${entry.title}» in ${choiceLabel(entry.key, picked)}",
        beforeLabel = choiceLabel(entry.key, current), afterLabel = choiceLabel(entry.key, picked), changes = mapOf(component to picked),
      ),
    )
  }

  private suspend fun planService(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val provider = provider(request.value) ?: return Refused("per il servizio dimmi groq, gemini oppure openrouter.")
    if (provider !in ports.verifiedProviders()) {
      return Refused("${provider.label} non ha una chiave verificata: l'utente la aggiunge da [[impostazioni:chiavi]].")
    }
    val settings = ai.current()
    if (scopeOf(request) == SCOPE_DEFAULT) {
      val order = listOf(provider) + settings.chatOrder.filter { it != provider }
      return Ready(
        SettingPlan(
          entry, summary = "Ho messo ${provider.label} come servizio di serie", scope = SCOPE_DEFAULT,
          beforeLabel = settings.chatOrder.firstOrNull()?.label ?: "—", afterLabel = provider.label,
          changes = mapOf("chatOrder" to order.joinToString(",") { it.name }),
        ),
      )
    }
    val model = settings.chatModel(provider) ?: return Refused("${provider.label} non ha un modello di serie: scegline uno con «modello».")
    if (!chatScopeAllowed(request)) return Refused(NO_CHAT)
    val catalogue = ports.catalogue(provider)
    if (provider == ProviderId.OPENROUTER && settings.modelStyle.freeOnly && !AiFreeOnly.isFree(model, catalogue)) {
      return Refused("il modello di serie di OpenRouter è a pagamento e «Solo modelli gratuiti» è acceso: scegli un modello con «modello».")
    }
    return Ready(chatChoicePlan(entry, request, ExactModel(provider, model), "Ho messo ${provider.label} per questa chat"))
  }

  private suspend fun chatChoicePlan(entry: SettingEntry, request: SettingRequest, identity: ExactModel, summary: String): SettingPlan {
    val component = SettingComponents.CHAT + request.conversationId
    val current = components.read(component)
    val effort = current.split('\t').getOrNull(1)?.takeIf { it.isNotEmpty() } ?: "AUTO"
    return SettingPlan(
      entry, summary = summary, scope = SCOPE_CHAT, beforeLabel = chatLabel(current), afterLabel = "${identity.provider.label} · ${identity.model}",
      changes = mapOf(component to listOf(identity.key, effort, "").joinToString("\t")),
    )
  }

  private suspend fun planModel(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val query = request.value?.trim().orEmpty()
    if (query.isEmpty()) return Refused("dimmi quale modello: l'id o il nome del catalogo.")
    val match = when (val found = findModel(query)) {
      is ModelSearch.Found -> found
      is ModelSearch.Problem -> return Refused(found.message)
    }
    val settings = ai.current()
    val freeOnly = settings.modelStyle.freeOnly
    val identity = ExactModel(match.provider, match.id)
    val paid = match.provider == ProviderId.OPENROUTER && !AiFreeOnly.isFree(match.id, ports.catalogue(match.provider))
    val known = identity.key in ports.chosenModels() || settings.chatModels[match.provider] == match.id
    val needsTap = paid && (freeOnly || !known)
    val chatScope = scopeOf(request) == SCOPE_CHAT
    if (chatScope && !chatScopeAllowed(request)) return Refused(NO_CHAT)
    val base = if (chatScope) {
      chatChoicePlan(entry, request, identity, "Ho messo il modello ${match.name} per questa chat")
    } else {
      // N-3: se il modello di serie effettivo (anche di default non scritto esplicitamente) coincide gia', e' un no-op.
      if (settings.chatModel(match.provider) == match.id && (!needsTap || !freeOnly)) {
        return SettingPlanResult.Unchanged("«${entry.title}» è già così: ${match.id}.")
      }
      SettingPlan(
        entry, summary = "Ho messo ${match.name} come modello di serie di ${match.provider.label}", scope = SCOPE_DEFAULT,
        beforeLabel = settings.chatModel(match.provider) ?: "—", afterLabel = match.id,
        changes = mapOf(SettingComponents.CHAT_MODEL + match.provider.name to match.id),
      )
    }
    if (!needsTap) return Ready(base)
    val changes = if (freeOnly) linkedMapOf("freeOnly" to "false") + base.changes else base.changes
    val detail = "OpenRouter lo fa pagare a ogni richiesta." + if (freeOnly) " Spegnerò anche «Solo modelli gratuiti»." else ""
    return Ready(base.copy(confirm = SettingConfirm("Usare il modello a pagamento ${match.name}?", detail), changes = changes))
  }

  private sealed interface ModelSearch {
    data class Found(val provider: ProviderId, val id: String, val name: String) : ModelSearch
    data class Problem(val message: String) : ModelSearch
  }

  private suspend fun findModel(query: String): ModelSearch {
    val providers = ports.verifiedProviders()
    if (providers.isEmpty()) return ModelSearch.Problem("nessun servizio ha una chiave verificata: [[impostazioni:chiavi]].")
    val all = providers.flatMap { p -> ports.catalogue(p)?.chat.orEmpty().map { p to it } }
    if (ProviderId.OPENROUTER in providers && query.equals(AiDefaults.OPENROUTER_FREE_ROUTER, ignoreCase = true) &&
      all.none { it.second.id == AiDefaults.OPENROUTER_FREE_ROUTER }
    ) {
      return ModelSearch.Found(ProviderId.OPENROUTER, AiDefaults.OPENROUTER_FREE_ROUTER, AiDefaults.OPENROUTER_FREE_ROUTER)
    }
    val q = query.lowercase()
    val steps: List<(ModelInfo) -> Boolean> = listOf(
      { it.id.lowercase() == q },
      { it.displayName.lowercase() == q },
      { it.id.lowercase().contains(q) || it.displayName.lowercase().contains(q) },
    )
    for (step in steps) {
      val hits = all.filter { step(it.second) }
      if (hits.size == 1) return hits.single().let { (p, m) -> ModelSearch.Found(p, m.id, m.displayName.ifBlank { m.id }) }
      if (hits.size > 1) {
        return ModelSearch.Problem("«$query» è ambiguo: ${hits.take(4).joinToString(", ") { it.second.id }}. Dimmi l'id esatto.")
      }
    }
    return ModelSearch.Problem("non trovo «$query» nei cataloghi dei servizi verificati.")
  }

  private suspend fun planOrder(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val words = norm(request.value).split(',', ' ', '>', '→', ';').filter { it.isNotBlank() && it != "-" }
    val wanted = words.map { provider(it) ?: return Refused("«$it» non è un servizio: groq, gemini, openrouter.") }.distinct()
    if (wanted.isEmpty()) return Refused("dimmi l'ordine, es. gemini,groq,openrouter.")
    val current = ai.current().chatOrder
    val order = wanted + current.filter { it !in wanted && it != ProviderId.MISTRAL }
    return Ready(
      SettingPlan(
        entry, summary = "Ho messo i servizi in quest'ordine: ${order.joinToString(" → ") { it.label }}",
        beforeLabel = current.joinToString(" → ") { it.label }, afterLabel = order.joinToString(" → ") { it.label },
        changes = mapOf("chatOrder" to order.joinToString(",") { it.name }),
      ),
    )
  }

  private suspend fun planThinking(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val current = components.read("thinking")
    val level = current.substringAfterLast('|')
    val next = when (norm(request.value)) {
      "auto", "automatico" -> "true|${ThinkingChoice.AUTO.name}|$level"
      "basso" -> "false|${ThinkingChoice.EXPLICIT.name}|LOW"
      "medio" -> "false|${ThinkingChoice.EXPLICIT.name}|MEDIUM"
      "alto" -> "false|${ThinkingChoice.EXPLICIT.name}|HIGH"
      else -> return Refused("per il ragionamento dimmi auto, basso, medio o alto.")
    }
    // N-3: con scelta iniziale implicita (`true||LEVEL`) «auto» e' gia' il modo effettivo: niente falsa modifica.
    val before = thinkingLabel(current)
    val after = thinkingLabel(next)
    if (before == after && current.startsWith("true|") && next.startsWith("true|")) {
      return SettingPlanResult.Unchanged("«${entry.title}» è già così: $after.")
    }
    return Ready(
      SettingPlan(
        entry, summary = "Ho messo il ragionamento su ${after.lowercase()}", beforeLabel = before,
        afterLabel = after, changes = mapOf("thinking" to next),
      ),
    )
  }

  private suspend fun planToday(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val current = pampai.current().todaySections
    val words = norm(request.value).split(',', ' ', ';').filter { it.isNotBlank() && it != "e" }.distinct()
    val named = words.filter { it in TODAY_SECTIONS }.toSet()
    val next = when {
      request.action == "ripristina" || words == listOf("predefinito") -> DEFAULT_TODAY_SECTIONS
      words == listOf("nessuno") || words == listOf("niente") -> emptySet()
      request.action == "togli" && (words == listOf("tutto") || words == listOf("tutte")) -> emptySet()
      words == listOf("tutto") || words == listOf("tutte") -> TODAY_SECTIONS.toSet()
      named.isEmpty() || named.size != words.size -> return Refused("per «Oggi» le sezioni sono: meteo, trasporti, calendario, scuola.")
      request.action == "aggiungi" -> current + named
      request.action == "togli" -> current - named
      else -> named
    }
    val label = todayLabel(next)
    return Ready(
      SettingPlan(
        entry, summary = "Ho cambiato cosa mostra «Oggi»: $label", beforeLabel = todayLabel(current), afterLabel = label,
        changes = mapOf("todaySections" to SettingComponents.joinToday(next)),
      ),
    )
  }

  private suspend fun planTheme(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val e = engine.current()
    val wanted = if (request.action == "ripristina") "sistema" else norm(request.value)
    val next = when (wanted) {
      "sistema" -> "SYSTEM|${e.amoledEnabled}"
      "chiaro" -> "LIGHT|${e.amoledEnabled}"
      "scuro" -> "DARK|false"
      "nero", "amoled" -> "AMOLED|true"
      else -> return Refused("per il tema dimmi sistema, chiaro, scuro o nero.")
    }
    val label = themeLabel(next)
    return Ready(
      SettingPlan(
        entry, summary = "Ho messo il tema ${label.lowercase()}", beforeLabel = themeLabel("${e.themeMode.name}|${e.amoledEnabled}"),
        afterLabel = label, changes = mapOf("theme" to next),
      ),
    )
  }

  private suspend fun planTrusted(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val current = pampai.current().trustedActions
    val tool = request.value?.trim().orEmpty()
    val clear = norm(tool) in setOf("nessuna", "nessuno", "tutte", "niente")
    val next: Set<String> = when {
      request.action == "ripristina" -> emptySet()
      clear && request.action in setOf("togli", "imposta") -> emptySet()
      tool.isEmpty() || clear -> return Refused("dimmi il nome dello strumento da aggiungere o togliere.")
      !PampaiConfirmationGate.canTrust(tool) -> return Refused("«$tool» chiede sempre conferma: non si può mettere fra le azioni fidate.")
      request.action == "togli" -> current - tool
      tool !in ports.trustableTools() -> return Refused("«$tool» non è uno strumento con conferma che si può fidare.")
      request.action == "imposta" -> setOf(tool)
      else -> current + tool
    }
    val summary = when {
      next.isEmpty() -> "Ho svuotato le azioni fidate"
      request.action == "togli" -> "Ho tolto «$tool» dalle azioni fidate"
      request.action == "imposta" && current.isNotEmpty() -> "Ho impostato «$tool» come azione fidata"
      else -> "Ho aggiunto «$tool» alle azioni fidate"
    }
    return Ready(
      SettingPlan(
        entry, summary = summary, beforeLabel = trustedLabel(current), afterLabel = trustedLabel(next),
        changes = mapOf("trusted" to next.sorted().joinToString(",")),
        // DC-20: togliere un'azione fidata non chiede niente; aggiungerne una, dopo una lettura, sì.
        confirm = SettingConfirm("Aggiungere «$tool» alle azioni fidate?", "Aria non chiederà più conferma per questa azione.", touchOnly = true)
          .takeIf { request.afterReading && (next - current).isNotEmpty() },
      ),
    )
  }

  // ── Classe B · soldi ──────────────────────────────────────────────────────────────────────────────────────────────

  private suspend fun planFreeOnly(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val on = onOff(request.value) ?: return Refused("per «Solo modelli gratuiti» dimmi on oppure off.")
    val plan = SettingPlan(
      entry, summary = "Ho ${if (on) "acceso" else "spento"} «Solo modelli gratuiti»",
      beforeLabel = onOffLabel(ai.current().modelStyle.freeOnly), afterLabel = onOffLabel(on), changes = mapOf("freeOnly" to on.toString()),
    )
    return Ready(if (on) plan else plan.copy(confirm = SettingConfirm("Spegnere «Solo modelli gratuiti»?", "OpenRouter potrà usare anche modelli a pagamento.")))
  }

  private suspend fun planSpendCap(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val v = norm(request.value)
    val cap = when {
      v in setOf("nessuno", "off", "togli", "niente", "spento") -> null
      else -> SPEND_CAP_REGEX.matchEntire(v)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..100_000 }
        ?: return Refused("per il tetto dimmi un numero intero da 1 a 100000, oppure nessuno.")
    }
    val before = pampai.current().spendCapDailyRequests
    val label = cap?.let { "$it richieste al giorno" } ?: "Nessun tetto"
    val title = if (cap == null) "Togliere il tetto giornaliero di richieste?" else "Impostare il tetto giornaliero a $cap richieste?"
    return Ready(
      SettingPlan(
        entry, summary = if (cap == null) "Ho tolto il tetto giornaliero di richieste" else "Ho messo il tetto giornaliero a $cap richieste",
        beforeLabel = before?.let { "$it richieste al giorno" } ?: "Nessun tetto", afterLabel = label,
        confirm = SettingConfirm(title, "Prima: ${before?.let { "$it richieste al giorno" } ?: "nessun tetto"}."),
        changes = mapOf("spendCap" to cap?.toString().orEmpty()),
      ),
    )
  }

  // ── Classe B · cancellazioni e permessi ───────────────────────────────────────────────────────────────────────────

  private suspend fun planDeletion(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val irreversible = "Non si potrà annullare."
    return when (entry.key) {
      "cancella_chat" -> {
        val id = norm(request.value).takeIf { it.isNotEmpty() && it != "corrente" && it != "questa" }
          ?.let { it.toLongOrNull() ?: return Refused("per cancellare una chat dimmi «corrente» o il suo numero.") }
          ?: request.conversationId
        val chat = conversations.conversation(id) ?: return Refused("non trovo questa chat.")
        val current = id == request.conversationId
        val title = if (current) "Cancellare questa chat?" else "Cancellare la chat «${chat.title}»?"
        Ready(
          SettingPlan(
            entry, summary = if (current) "Ho cancellato questa chat" else "Ho cancellato la chat «${chat.title}»", beforeLabel = chat.title,
            afterLabel = "Cancellata", confirm = SettingConfirm(title, irreversible), op = SettingOp.DeleteChat(id, current),
          ),
        )
      }
      "cancella_cronologia" -> Ready(
        SettingPlan(
          entry, summary = "Ho cancellato tutta la cronologia delle chat", beforeLabel = "Tutte le chat", afterLabel = "Cancellate",
          confirm = SettingConfirm("Cancellare tutta la cronologia delle chat?", unsentLoss(unsent()) + irreversible, forever = true), op = SettingOp.DeleteAllChats,
        ),
      )
      "cancella_ricordi" -> Ready(
        SettingPlan(
          entry, summary = "Ho cancellato tutti i ricordi", beforeLabel = "Tutti i ricordi", afterLabel = "Cancellati",
          confirm = SettingConfirm("Cancellare tutti i ricordi?", irreversible, forever = true), op = SettingOp.ForgetMemories,
        ),
      )
      else -> planClearAssist(entry, request, irreversible)
    }
  }

  private fun planClearAssist(entry: SettingEntry, request: SettingRequest, irreversible: String): SettingPlanResult {
    val v = norm(request.value)
    val pkg = if (v.isEmpty() || v == "tutto" || v == "tutte") null else app(request.value) ?: return Refused("non trovo l'app «${request.value}».")
    val label = pkg?.let { ports.knownApps()[it] ?: it }
    val title = if (label == null) "Cancellare la cronologia di «Dalle app»?" else "Cancellare la cronologia di «Dalle app» per $label?"
    return Ready(
      SettingPlan(
        entry, summary = if (label == null) "Ho cancellato la cronologia di «Dalle app»" else "Ho cancellato «Dalle app» per $label",
        beforeLabel = label ?: "Tutte le app", afterLabel = "Cancellata", confirm = SettingConfirm(title, irreversible, forever = true),
        op = SettingOp.ClearAssist(pkg),
      ),
    )
  }

  private fun planPermission(entry: SettingEntry, request: SettingRequest): SettingPlanResult =
    if (entry.key == "permesso_android") planAndroidPermission(entry, request) else planConsent(entry, request)

  private fun planAndroidPermission(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val permission = norm(request.value).replace(' ', '_')
    val label = SystemSettingsPages.LABELS[permission] ?: return Refused("per i permessi i valori sono: ${entry.allowedValues}.")
    val assistant = permission == SystemSettingsPages.ASSISTANT
    return Ready(
      SettingPlan(
        entry, summary = "Ho aperto le impostazioni di Android per $label", beforeLabel = "—", afterLabel = "Pagina aperta",
        confirm = SettingConfirm("Aprire le impostazioni di Android per $label?", "Il permesso lo dai o lo togli tu, lì."),
        op = if (assistant) SettingOp.OpenPage(SystemSettingsPages.ASSISTANT) else SettingOp.OpenSystem(permission),
        chip = if (assistant) "[[impostazioni:assistente]]" else "[[impostazioni:permessi]]",
      ),
    )
  }

  private fun planConsent(entry: SettingEntry, request: SettingRequest): SettingPlanResult {
    val raw = request.value.orEmpty()
    val name = raw.substringBeforeLast(':').trim()
    val verb = norm(raw.substringAfterLast(':', ""))
    if (name.isEmpty() || verb.isEmpty()) return Refused("dimmi «‹app›:consenti», «‹app›:blocca», «‹app›:chiedi» o «‹app›:dimentica».")
    val pkg = app(name) ?: return Refused("non trovo l'app «$name» fra quelle che usano PampAI.")
    val label = ports.knownApps()[pkg] ?: name
    val before = ports.appConsent(pkg) ?: AiAssistConsentState.NotAsked
    if (verb == "dimentica") {
      return Ready(
        SettingPlan(
          entry, summary = "Ho dimenticato $label", beforeLabel = consentLabel(before), afterLabel = "Dimenticata", reversible = false,
          confirm = SettingConfirm("Dimenticare $label?", "Tolgo i suoi permessi, la sua cronologia e i suoi ricordi. Non si potrà annullare."),
          op = SettingOp.ForgetApp(pkg),
        ),
      )
    }
    val state = when (verb) {
      "consenti", "permetti", "allowed" -> AiAssistConsentState.Allowed
      "blocca", "nega", "denied" -> AiAssistConsentState.Denied
      "chiedi", "sblocca", "notasked" -> AiAssistConsentState.NotAsked
      else -> return Refused("per il consenso i verbi sono consenti, blocca, chiedi, dimentica.")
    }
    val title = when (state) {
      AiAssistConsentState.Allowed -> "Consentire a $label di usare PampAI?"
      AiAssistConsentState.Denied -> "Bloccare $label su PampAI?"
      AiAssistConsentState.NotAsked -> "Far chiedere di nuovo a $label?"
    }
    return Ready(
      SettingPlan(
        entry, summary = "Ho cambiato il consenso di $label: ${consentLabel(state).lowercase()}", beforeLabel = consentLabel(before),
        afterLabel = consentLabel(state), confirm = SettingConfirm(title, "Prima: ${consentLabel(before).lowercase()}."),
        changes = mapOf(SettingComponents.CONSENT + pkg to state.name), chip = "[[impostazioni:consensi]]",
      ),
    )
  }

  // ── Aiuti ─────────────────────────────────────────────────────────────────────────────────────────────────────────

  private fun app(name: String?): String? {
    val wanted = name?.trim().orEmpty()
    if (wanted.isEmpty()) return null
    val apps = ports.knownApps()
    return apps.keys.firstOrNull { it.equals(wanted, ignoreCase = true) }
      ?: apps.entries.firstOrNull { it.value.equals(wanted, ignoreCase = true) }?.key
  }

  private fun chatScopeAllowed(request: SettingRequest): Boolean = request.conversationId > 0

  private fun scopeOf(request: SettingRequest): String = if (norm(request.scope) == SCOPE_DEFAULT) SCOPE_DEFAULT else SCOPE_CHAT

  companion object {
    const val SCOPE_CHAT = "chat"
    const val SCOPE_DEFAULT = "predefinito"
    const val NO_CHAT = "questa chat non ha ancora un numero: usa l'ambito «predefinito»."
    const val SECRET = "sembra una password, una chiave o un dato sensibile: non lo uso e non lo salvo."
    const val SECRET_KEY =
      "non salvo mai una chiave scritta in chat (e non la ripeto): l'utente la aggiunge da sé in [[impostazioni:chiavi]]."

    /** C-4: solo un intero positivo (con eventuale unita' semplice), mai segni negativi, decimali o piu' numeri. */
    private val SPEND_CAP_REGEX = Regex("^(\\d+)(?:\\s+(?:richiest[ae]|al\\s+giorno|giornalier[aei]?))*$")

    /** Le voci on/off: la chiave del catalogo → il componente. */
    val BOOLEANS: Map<String, String> = mapOf(
      "suggerimenti" to "followUps", "lettura_risposte" to "speakReplies", "parti_in_testo" to "startInText",
      "riserva_automatica" to "failover", "comandi_rapidi" to "quickCommands", "ricerca_web_servizio" to "webSearch",
      "ricorda_da_solo" to "memoryAutoSave", "notifiche_risposte" to "replyNotifications", "azioni" to "actions",
    )

    private val NOUNS: Map<String, String> = mapOf(
      "suggerimenti" to "i suggerimenti", "lettura_risposte" to "la lettura ad alta voce", "parti_in_testo" to "l'apertura con la tastiera",
      "riserva_automatica" to "la riserva automatica", "comandi_rapidi" to "i comandi rapidi",
      "ricerca_web_servizio" to "la ricerca web del servizio", "ricorda_da_solo" to "«Ricorda da solo»",
      "notifiche_risposte" to "le notifiche delle risposte", "azioni" to "le azioni",
    )

    /** DC-20 · Riaccendere le azioni dopo che Aria ha letto testo di altri, adesso o in un messaggio ancora in vista. */
    private val ACTIONS_ON = SettingConfirm("Accendere le azioni?", "Aria potrà agire sul telefono e nelle app.", touchOnly = true)

    private val STRENGTHS: Map<String, Float> = mapOf("leggera" to 0.6f, "normale" to 1.0f, "forte" to 1.5f)

    /** Le voci a scelta: chiave → (componente, parola → valore salvato). */
    private val CHOICES: Map<String, Pair<String, Map<String, String>>> = mapOf(
      "vibrazione_mentre_scrive" to ("typingHaptics" to mapOf("auto" to "Auto", "on" to "On", "acceso" to "On", "off" to "Off", "spento" to "Off")),
      "motore_voce" to ("ttsEngine" to mapOf("sistema" to "SYSTEM", "gemini" to "GEMINI", "groq" to "GROQ_EN")),
      "voce_lettura" to ("ttsVoice" to mapOf("predefinita" to "", "sistema" to "")),
      "riconoscimento_vocale" to ("sttMode" to mapOf("doppio" to "DUAL", "whisper" to "WHISPER", "sistema" to "SYSTEM")),
      "politica_dati_openrouter" to (
        "orDataPolicy" to mapOf("account" to "ACCOUNT", "nega" to "DENY", "deny" to "DENY", "escludi" to "DENY", "privata" to "DENY")
        ),
    )

    fun provider(word: String?): ProviderId? = when (norm(word)) {
      "groq" -> ProviderId.GROQ
      "gemini", "google" -> ProviderId.GEMINI
      "openrouter", "open router" -> ProviderId.OPENROUTER
      else -> null
    }

    fun choiceLabel(key: String, value: String): String = when (key) {
      "vibrazione_mentre_scrive" -> when (value) { "On" -> "Accesa"; "Off" -> "Spenta"; else -> "Automatica" }
      "motore_voce" -> when (value) { "GEMINI" -> "Gemini"; "GROQ_EN" -> "Groq (inglese)"; else -> "Di sistema" }
      "voce_lettura" -> value.ifEmpty { "Predefinita" }
      "riconoscimento_vocale" -> when (value) { "WHISPER" -> "Solo Whisper"; "SYSTEM" -> "Solo sistema"; else -> "Doppio" }
      "politica_dati_openrouter" -> if (value == "DENY") "Nega l'addestramento" else "Quella dell'account"
      else -> value
    }

    fun hapticsLabel(enabled: Boolean, strength: Float): String {
      if (!enabled) return "Spenta"
      val word = STRENGTHS.entries.firstOrNull { it.value == strength }?.key ?: "forza $strength"
      return "Accesa, $word"
    }

    fun chatLabel(raw: String): String {
      val identity = ExactModel.parse(raw.substringBefore('\t').takeIf { it.isNotEmpty() }) ?: return "Quello di serie"
      return "${identity.provider.label} · ${identity.model}"
    }

    fun thinkingLabel(value: String): String {
      val parts = value.split('|')
      if (parts.getOrNull(0) == "true") return if (parts.getOrNull(1) == ThinkingChoice.STYLE.name) "Dallo stile" else "Automatico"
      return when (parts.getOrNull(2)) { "LOW" -> "Basso"; "HIGH" -> "Alto"; else -> "Medio" }
    }

    fun todayLabel(sections: Set<String>): String = TODAY_SECTIONS.filter { it in sections }.joinToString(", ").ifEmpty { "niente" }

    fun themeLabel(value: String): String = when (value.substringBefore('|')) {
      "LIGHT" -> "Chiaro"
      "DARK" -> if (value.endsWith("|true")) "Nero" else "Scuro"
      "AMOLED" -> "Nero"
      else -> "Sistema"
    }

    fun trustedLabel(tools: Set<String>): String = tools.sorted().joinToString(", ").ifEmpty { "Nessuna" }

    fun consentLabel(state: AiAssistConsentState): String = when (state) {
      AiAssistConsentState.Allowed -> "Consentita"
      AiAssistConsentState.Denied -> "Bloccata"
      AiAssistConsentState.NotAsked -> "Chiede"
    }
  }
}
