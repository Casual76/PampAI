package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.RemoteCatalog
import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistToolRules
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.pampa.pampai.core.assistant.bridge.ProvaWrites
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import java.util.Collections
import java.util.IdentityHashMap

/**
 * F12.pampai.4a1 · La tabella degli strumenti delle domande delle altre app (§ C del brief). Vale **due volte**: quando
 * si costruisce il catalogo della domanda ([AssistCatalog.registry]) e subito prima di ogni chiamata
 * ([AssistToolGuard.prepare], in `prepareToolExecution`).
 *
 * | domanda                        | strumenti                                                                       |
 * |--------------------------------|---------------------------------------------------------------------------------|
 * | `tools = none`                 | nessuno                                                                         |
 * | non fidata (qualunque `tools`) | solo le **letture** dell'app che chiede                                         |
 * | `caller_only`                  | solo le letture dell'app che chiede                                             |
 * | `caller` (di serie)            | le letture dell'app che chiede e delle altre app collegate, e il web ([WebTools]) |
 *
 * F12.pampai.4d (P-02): in una domanda **fidata, in primo piano e senza chat** l'esecutore puo' ammettere in piu' le sole
 * **scritture confermate dell'app che chiede** ([isConfirmedCallerWrite]), che partono solo dopo il sì della persona
 * ([AssistConfirmationBroker]). AI-52: per Pampa Mail ([isMailCaller]) mai il web.
 *
 * Mai, in nessun'altra riga: scritture e azioni (neanche confermate), lavori lunghi, gli strumenti del telefono (contatti,
 * calendario, SMS, notifiche, sveglie, schermo, dispositivo), la memoria e il profilo di Aria (PA-21: chi chiede da
 * un'altra app non legge la persona), e le **fonti personali protette** di un'altra app (ClasseViva, Fluidify:
 * [SourceBridgePolicy.protectedSource], C3): un'app legge i propri dati, mai i voti o la libreria di un'altra. Nel dubbio:
 * no (C8): un involucro che non finisce, un gruppo che il catalogo non ha, una catena di gruppi ciclica o con un antenato
 * d'azione sono scritture.
 */
object AssistToolTable {

  /** Gli strumenti locali che una domanda fidata con `caller` puo' usare: il web pubblico e i conti, niente del telefono. */
  val WebTools: Set<String> = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta")

  /** Quanti involucri si attraversano al piu' (come l'orchestratore dell'engine); oltre, lo strumento non e' una lettura. */
  private const val MAX_DEPTH = 8

  /** Le build di sviluppo di Pampa Mail (come `AiAssistPolicy.DEV_SUFFIXES`). */
  private val MAIL_DEV_SUFFIXES = listOf(".debug", ".dev")

  /** Lo strumento vero sotto gli involucri (la traccia, la guardia dell'engine); [tool] se la catena non finisce. */
  fun base(tool: AiTool<*>): AiTool<*> = chain(tool)?.last() ?: tool

  /**
   * [tool] legge e basta: la catena degli involucri finisce entro [MAX_DEPTH] senza cicli; lui e ogni involucro non sono
   * azioni, non chiedono conferme, non sono lavori lunghi; il nome non e' una scrittura nota di una fonte
   * ([SourceBridgePolicy]); per uno strumento remoto, il suo gruppo c'e' nel catalogo e ne' lui ne' un suo antenato e' un
   * gruppo d'azione (la stessa regola fail-closed di [ProvaWrites.groupWrites]).
   */
  fun isRead(tool: AiTool<*>): Boolean {
    val chain = chain(tool) ?: return false
    if (chain.any { it.isAction || it.needsConfirmation || it.longRunning || it.awaitsConfirmation }) return false
    val base = chain.last()
    if (SourceBridgePolicy.actionFor(base.name, false)) return false
    if (base is RemoteTool<*> && ProvaWrites.groupWrites(base.catalog, base.info.group)) return false
    return true
  }

  /**
   * [tool] puo' girare per questa domanda? F12.pampai.4d: con [allowConfirmedWrites] (una domanda fidata, in primo piano,
   * senza chat: lo decide l'esecutore) anche le **scritture confermate dell'app che chiede** ([isConfirmedCallerWrite]).
   */
  fun admits(rules: AiAssistToolRules, tool: AiTool<*>, allowConfirmedWrites: Boolean = false): Boolean {
    if (rules.tools == AiAssistRequest.ToolsNone || !rules.allowsTools) return false
    if (!isRead(tool)) return allowConfirmedWrites && isConfirmedCallerWrite(rules, tool)
    val base = base(tool)
    if (ownedByCaller(rules, base)) return true
    // Fuori dall'app che chiede: solo una domanda fidata con `caller`.
    if (rules.untrusted || rules.tools != AiAssistRequest.ToolsCaller) return false
    return when (base) {
      // C3: le fonti personali protette di un'altra app restano fuori (PA-21, il confine dei `SourceGrant`).
      is RemoteTool<*> -> rules.allowsOtherApps && !SourceBridgePolicy.protectedSource(base.catalog)
      // AI-52: Pampa Mail non apre mai contenuti remoti, neanche in una domanda fidata con `caller`.
      else -> rules.allowsNetwork && base.name in WebTools && !isMailCaller(rules.caller.packageName)
    }
  }

  /**
   * F12.pampai.4d (P-02) · [tool] e' una **scrittura confermata dell'app che chiede**: la domanda e' fidata e concede
   * azioni e conferme; la catena degli involucri finisce senza cicli entro [MAX_DEPTH]; lo strumento vero e' uno strumento
   * remoto dell'app che chiede (autorita' e pacchetto dati dal sistema), non una fonte protetta (C3); lui e ogni
   * involucro chiedono la conferma e nessuno e' un lavoro lungo; il suo gruppo c'e' nel catalogo con una catena di padri
   * senza cicli (un gruppo d'azione va bene: e' una scrittura, e si conferma). Mai: scritture senza conferma, lavori
   * lunghi, strumenti di altre app, del telefono o della memoria di PampAI, e niente in una domanda non fidata.
   */
  fun isConfirmedCallerWrite(rules: AiAssistToolRules, tool: AiTool<*>): Boolean {
    if (rules.untrusted || !rules.allowsActions || !rules.allowsConfirmations) return false
    if (rules.tools == AiAssistRequest.ToolsNone || !rules.allowsTools) return false
    val chain = chain(tool) ?: return false
    val base = chain.last() as? RemoteTool<*> ?: return false
    if (!ownedByCaller(rules, base)) return false
    if (SourceBridgePolicy.protectedSource(base.catalog)) return false
    if (!base.needsConfirmation || !base.info.needsConfirmation) return false
    if (!chain.all { it.needsConfirmation }) return false
    if (chain.any { it.longRunning } || base.info.longRunning) return false
    if (base.catalog.tools.none { it.name == base.info.name && it.needsConfirmation && !it.longRunning }) return false
    return validGroupChain(base.catalog, base.info.group)
  }

  /**
   * AI-52 · Una domanda di Pampa Mail ([AiAssistPolicy.MailPackage] o le sue build di sviluppo `.debug`/`.dev`, che
   * l'ospite accetta solo in una PampAI di sviluppo): niente web, niente contenuti remoti.
   */
  fun isMailCaller(packageName: String): Boolean =
    packageName == AiAssistPolicy.MailPackage || MAIL_DEV_SUFFIXES.any { packageName == AiAssistPolicy.MailPackage + it }

  /** Il gruppo [groupId] c'e' in [catalog], con una catena di padri che finisce senza cicli (C8). */
  private fun validGroupChain(catalog: RemoteCatalog, groupId: String): Boolean {
    if (groupId.isBlank()) return false
    val byId = catalog.groups.associateBy { it.id }
    val visited = HashSet<String>()
    var current: String? = groupId
    while (current != null) {
      if (!visited.add(current)) return false
      val group = byId[current] ?: return false
      current = group.parent?.takeIf { it.isNotBlank() }
    }
    return true
  }

  /** Uno strumento remoto dell'app che chiede: l'autorita' e il pacchetto che il sistema ha dato per chi chiama. */
  private fun ownedByCaller(rules: AiAssistToolRules, base: AiTool<*>): Boolean {
    val remote = base as? RemoteTool<*> ?: return false
    val authority = rules.caller.toolsAuthority ?: return false
    return remote.catalog.authority == authority && remote.catalog.packageName == rules.caller.packageName
  }

  /** La catena degli involucri fino allo strumento vero; null se ha un ciclo o non finisce entro [MAX_DEPTH] (C8). */
  private fun chain(tool: AiTool<*>): List<AiTool<*>>? {
    val out = ArrayList<AiTool<*>>(2)
    val seen = Collections.newSetFromMap(IdentityHashMap<AiTool<*>, Boolean>())
    var current: AiTool<*> = tool
    while (true) {
      if (!seen.add(current)) return null
      out += current
      if (current !is AiToolWrapper) return out
      if (out.size > MAX_DEPTH) return null
      current = current.wrapped
    }
  }
}
