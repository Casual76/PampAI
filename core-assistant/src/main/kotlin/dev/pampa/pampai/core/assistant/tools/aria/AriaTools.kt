package dev.pampa.pampai.core.assistant.tools.aria

import dev.antigravity.fluidengine.ai.memory.AiMemoryOutcome
import dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryTurn
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.memory.MemoryProvenance
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.research.TurnPrivacy
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Text
import dev.pampa.pampai.core.assistant.tools.web.othersTextInView
import java.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.json.JsonObject

/** Cosa sa fare Aria: le categorie, i gruppi, le app collegate. Per "cosa puoi fare?". */
class AiutoTool : AiTool<PampaiToolContext> {
  override val name = "aiuto"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Cosa sa fare Aria: le aree, le app collegate, esempi di domande. Da usare quando l'utente chiede cosa puoi fare o come funzioni."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput = ToolText.output(4_000) {
    line("assistente", "Aria (PampAI)")
    line(ctx.capabilitiesSummary())
    line("esempi", "\"che tempo fa domani?\" · \"quando passa il 23?\" · \"che voti ho preso?\" · \"metti una sveglia alle 7\" · \"ricordami alle 18 di chiamare la nonna\" · \"quanto fa il 15% di 340?\" · \"cosa c'e' scritto sullo schermo?\"")
    line("nota", "le app collegate rispondono solo se installate; le azioni che contano chiedono conferma")
  }
}

class RicordaTool : AiTool<PampaiToolContext> {
  override val name = "ricorda"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Salva un fatto sull'utente nella memoria a lungo termine (preferenze, nomi, posti, abitudini): entrera' quando serve nelle conversazioni future. Solo se l'utente chiede di ricordare o dice qualcosa di sé che vale la pena tenere."
  override val parameters = Schema.obj(mapOf("testo" to Schema.str("il fatto, in una frase breve in terza persona (es. \"la sua fermata di casa e' Piazza Dalmazia\")")), required = listOf("testo"))
  override val isAction = true
  // Safety confirmation is conditional, but its queued waiting time still needs a budget.
  override val awaitsConfirmation = true

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    val text = args.str("testo") ?: return ToolOutput.error("manca il testo")
    // Da una chat temporanea non esce niente: e' l'unica promessa che fa.
    if (ctx.temporary) return ToolOutput(TEMPORARY_NO_MEMORY)
    if (ctx.locked) return ToolOutput(LOCKED_NO_MEMORY)
    // C11 (PA-21): una domanda arrivata da un'altra app non scrive mai nella memoria del proprietario.
    if (ctx.fromExternalApp) return ToolText.output { line("rifiutato", EXTERNAL_APP_NO_MEMORY) }
    val turn = currentCoroutineContext()[TurnPrivacy]
    turn?.check()
    val readExternal = ctx.traces.any { MemoryProvenance.readsExternal(it.name, it.app) }
    val isPrivate = turn?.privateTurn == true
    var safetyConfirmed = false
    val untrusted = othersTextInView(ctx)
    if (isPrivate || readExternal || untrusted) {
      ctx.confirmSafety(name, "Ricordare questo?", text)?.let { return it }
      safetyConfirmed = true
    }
    ctx.confirmRepeat()?.let { return it }
    val now = ctx.now()
    val tracedApp = ctx.traces.lastOrNull { it.app != null }?.app
    val source = AiMemorySource.tool(
      conversationId = ctx.conversationId,
      app = tracedApp,
      appLabel = tracedApp?.let { ProfileFieldLabels.appLabel(ctx.app, it) },
    )
    val proposal = AiMemoryProposal(text = text, observedAtMillis = now)
    val memoryTurn = AiMemoryTurn(
      conversationId = ctx.conversationId,
      userText = if (untrusted) ctx.userQuestion else ctx.userQuestion.ifBlank { text },
      atMillis = now,
      temporary = ctx.temporary,
      locked = ctx.locked,
      storedKnowledgeAllowed = turn?.storedKnowledgeAllowed ?: true,
      privateProvenance = isPrivate,
      untrustedInput = untrusted,
      readExternal = readExternal,
      language = ctx.language,
    )
    val outcome = if (turn != null) {
      turn.commit { ctx.memory.remember(proposal, source, turn = memoryTurn, confirmed = safetyConfirmed) }
    } else {
      ctx.memory.remember(proposal, source, turn = memoryTurn, confirmed = safetyConfirmed)
    }
    outcome.notice?.let(ctx::addMemoryNotice)
    return when (outcome.result) {
      AiMemoryProposalResult.OutcomeRemembered,
      AiMemoryProposalResult.OutcomeUpdated,
      -> ToolText.output { line("fatto", "ricordato: ${outcome.memory?.text ?: text}") }

      AiMemoryProposalResult.OutcomePending ->
        ToolText.output { line("fatto", "proposto all'utente per conferma: $text") }

      AiMemoryProposalResult.OutcomeDuplicate,
      AiMemoryProposalResult.OutcomeKept,
      -> ToolText.output { line("fatto", "già presente in memoria: ${outcome.memory?.text ?: text}") }

      AiMemoryProposalResult.OutcomeRefused ->
        ToolText.output {
          line(
            "rifiutato",
            "non salvato in memoria: sembra una password, una chiave, un codice o un dato sensibile. Spiegalo chiaramente all'utente senza riprovare.",
          )
        }

      AiMemoryProposalResult.OutcomeExcluded ->
        ToolText.output { line("rifiutato", "non salvato: l'utente ha escluso questo argomento dalla memoria.") }

      AiMemoryProposalResult.OutcomeLimitReached ->
        ToolText.output { line("rifiutato", "la memoria è piena: invita l'utente a fare spazio nella pagina «Cosa ricordo di te».") }

      AiMemoryProposalResult.OutcomeNotAllowed,
      AiMemoryOutcome.NeedsConfirmation,
      -> ToolText.output {
        line("rifiutato", "non è possibile salvare nella memoria in questo momento (chat temporanea, schermo bloccato o cassaforte in sola lettura).")
      }

      else -> ToolOutput.error("testo non valido per la memoria")
    }
  }

  internal companion object {
    /** Gli strumenti che portano dentro testo scritto da altri: la lista unica di [MemoryProvenance] (C11). */
    val EXTERNAL_READERS: Set<String> get() = MemoryProvenance.EXTERNAL_READERS

    const val EXTERNAL_APP_NO_MEMORY =
      "la domanda arriva da un'altra app: non posso cambiare la memoria personale da qui. Dillo all'utente in una riga: puo' farlo da Aria."

    const val TEMPORARY_NO_MEMORY =
      "questa e' una chat temporanea: non lascia tracce, quindi non si puo' ricordare niente da qui. Dillo all'utente in una riga: se vuole che tu lo ricordi, deve chiederlo in una chat normale."

    const val LOCKED_NO_MEMORY =
      "il telefono e' bloccato: non posso salvare ricordi personali da qui. Dillo all'utente in una riga."
  }
}

class DimenticaTool : AiTool<PampaiToolContext> {
  override val name = "dimentica"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Cancella dalla memoria a lungo termine i fatti che contengono queste parole (o tutto, con tutto=true). Chiede conferma."
  override val parameters = Schema.obj(mapOf("testo" to Schema.str("le parole del fatto da dimenticare"), "tutto" to Schema.bool("cancella tutta la memoria")))
  override val needsConfirmation = true
  override val isAction = true

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? {
    if (forgetsAll(args)) return ConfirmationText(ALL_TITLE, null)
    return args.str("testo")?.let { confirmationFor(found(it, ctx)) }
  }

  private fun forgetsAll(args: JsonObject) = (args["tutto"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"

  /**
   * I ricordi con queste parole, senza quelli che sembrano riservati: il loro testo non si puo' mostrare qui, e quello che non
   * si mostra non si cancella. Si tolgono dalla pagina Memoria.
   */
  private suspend fun found(text: String, ctx: PampaiToolContext) = ctx.memory.matching(text).filterNot { AiMemoryPolicy.looksSecret(it.text) }

  /** 2.0.1 · U3: la domanda mostra i ricordi che si perdono, non la parola cercata; null se non ce n'e' nessuno. */
  private fun confirmationFor(found: List<MemoryRepository.Match>): ConfirmationText? {
    if (found.isEmpty()) return null
    // Uno solo sta nel titolo, che e' quello che Aria legge a voce.
    if (found.size == 1) return ConfirmationText("Dimenticare «${Text.oneLine(found[0].text)}»?", null)
    return ConfirmationText("Dimenticare questi ${found.size} ricordi?", found.joinToString("\n") { "• " + Text.oneLine(it.text, 90) })
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    if (ctx.locked) return ToolOutput(RicordaTool.LOCKED_NO_MEMORY)
    // C11 (PA-21): da un'altra app non si dimentica niente, nemmeno chiedendo conferma.
    if (ctx.fromExternalApp) return ToolText.output { line("rifiutato", RicordaTool.EXTERNAL_APP_NO_MEMORY) }
    val all = forgetsAll(args)
    val text = args.str("testo")
    if (!all && text == null) return ToolOutput.error("di' cosa dimenticare, o tutto=true")
    if (ctx.memory.currentVaultProblem() != null) return readOnly()
    ctx.requireActions()?.let { return it }
    // Si cancella proprio quello che la domanda ha mostrato: lo stesso elenco, preso una volta sola.
    val found = if (all) emptyList() else found(text!!, ctx)
    // La ricerca puo' essere stata la prima ad aprire la cassaforte.
    if (!all && found.isEmpty() && ctx.memory.currentVaultProblem() != null) return readOnly()
    // Quello che non si riesce a mostrare non si cancella.
    if (found.size > MAX_SHOWN) {
      return ToolOutput.error("${found.size} ricordi contengono queste parole: troppi per mostrarli in una domanda. Chiedi all'utente parole piu' precise, o digli di toglierli dalla pagina Memoria")
    }
    val confirmation = if (all) ConfirmationText(ALL_TITLE, null) else confirmationFor(found)
      ?: return ToolText.output { line("fatto", "nessun ricordo contiene tutte queste parole: guarda memoria_elenco e riprova con quelle esatte. Quelli che sembrano riservati si tolgono dalla pagina Memoria") }
    // Un ricordo dimenticato non torna: il si' vale solo col tocco, coi ricordi davanti agli occhi (G1).
    ctx.confirmTouch(name, confirmation.title, confirmation.detail)?.let { return it }
    val removed = if (all) ctx.memory.forgetAll() else ctx.memory.forgetShown(found)
    return ToolText.output { line("fatto", if (removed == 0) "nessun fatto corrispondeva" else "dimenticati $removed fatti") }
  }

  private fun readOnly() = ToolText.output { line("rifiutato", "la cassaforte della memoria è in sola lettura: non posso modificare i ricordi adesso.") }

  private companion object {
    const val ALL_TITLE = "Dimenticare tutta la memoria?"
    const val MAX_SHOWN = 8
  }
}

class MemoriaElencoTool : AiTool<PampaiToolContext> {
  override val name = "memoria_elenco"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Elenca tutto cio' che Aria ricorda dell'utente."
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput = readMemory(ctx)

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput = readMemory(ctx)

  private suspend fun readMemory(ctx: PampaiToolContext): ToolOutput {
    if (ctx.locked) return ToolOutput.error("il telefono e' bloccato: la memoria personale non e' accessibile")
    if (ctx.fromExternalApp || currentCoroutineContext()[TurnPrivacy]?.storedKnowledgeAllowed == false) {
      return ToolOutput.error("STORED_KNOWLEDGE_REFUSED: l'utente ha escluso la memoria per questa domanda")
    }
    return ToolText.output {
      val everything = ctx.memory.list()
      // C4: un ricordo che sembra un segreto non va mai a un modello; l'utente lo vede nella pagina Memoria.
      val all = everything.filterNot { AiMemoryPolicy.looksSecret(it.text) }
      val hidden = everything.size - all.size
      if (all.isEmpty()) {
        line("memoria", "vuota")
      } else {
        line("fatti", all.size)
        all.forEach {
          line(Dates.label(Instant.ofEpochMilli(it.createdAtMillis).atZone(ctx.zone).toLocalDate()), it.text)
        }
      }
      if (hidden > 0) {
        line("nota", "$hidden ricordi nascosti perché sembrano dati sensibili: li vedi nella pagina Memoria")
      }
    }
  }
}

class ConversazioniCercaTool : AiTool<PampaiToolContext> {
  override val name = "conversazioni_cerca"
  override val group: AiToolGroup = PampaiGroup.ARIA
  override val description = "Cerca nelle conversazioni passate con l'utente: torna i passaggi che contengono le parole, con l'id della conversazione (proponibile come chip [[conversazione:ID]])."
  override val parameters = Schema.obj(mapOf("testo" to Schema.str("le parole da cercare"), "limite" to Schema.int("quanti risultati", 1, 20)), required = listOf("testo"))

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    if (currentCoroutineContext()[TurnPrivacy]?.storedKnowledgeAllowed == false) {
      return ToolOutput.error("STORED_KNOWLEDGE_REFUSED: l'utente ha escluso i ricordi per questa domanda")
    }
    val query = args.str("testo") ?: return ToolOutput.error("manca il testo")
    val hits = ctx.conversations.search(query, args.int("limite") ?: 8, includePrivate = false)
    return ToolText.output(3_000) {
      if (hits.isEmpty()) {
        line("risultati", "nessuno per \"$query\"; prova con una parola sola o un sinonimo")
      } else {
        line("risultati", hits.size)
        hits.forEach { hit ->
          line("[${hit.conversationId}] ${hit.conversationTitle.take(40)} · ${Dates.label(Instant.ofEpochMilli(hit.atMillis).atZone(ctx.zone).toLocalDate())} · ${if (hit.role.name == "USER") "utente" else "Aria"}", "…${hit.snippet}…")
        }
      }
    }
  }
}

/** Tutti i tool del gruppo `aria` disponibili in questa fase. */
fun ariaTools(): List<AiTool<PampaiToolContext>> =
  listOf(AiutoTool(), RicordaTool(), DimenticaTool(), MemoriaElencoTool(), ConversazioniCercaTool(), AggiornaPersonalitaTool()) + ariaExtraTools()
