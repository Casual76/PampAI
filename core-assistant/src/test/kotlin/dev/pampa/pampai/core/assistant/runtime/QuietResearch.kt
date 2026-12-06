package dev.pampa.pampai.core.assistant.runtime

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchForeground
import dev.pampa.pampai.core.assistant.research.ResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.ResearchTransport
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import kotlinx.serialization.json.JsonObject

/**
 * Il conto dei consumi e il `ResearchForeground` veri, senza fonti e senza ricerche, montati come in `ContextRingTest`, per le
 * prove che fanno girare `AssistantEngine.execute`.
 *
 * Non un `mockk(relaxed = true)` per la ricerca: col finto `select` torna un compito di ricerca finto invece di null, ogni
 * domanda prende la strada della ricerca (risposta vuota, il servizio mai chiamato) e `guarded` sostituisce il servizio con
 * uno finto. Le prove della chat sembravano rosse o verdi per il motivo sbagliato.
 */
internal class QuietResearch(context: Context, db: PampaiDatabase) {
  private val clock = object : ResearchClock {
    override fun wall() = System.currentTimeMillis()
    override fun tick() = System.nanoTime() / 1_000_000
  }
  private val cache = VerifiedSourceReceiptCache(clock)
  private val foundation = DurableFoundation(db, cache)
  val budgets = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = cache), db)
  val foreground: ResearchForeground

  init {
    val setup = ResearchSetup(context, foundation, budgets)
    val connections = ResearchConnections(context, foundation)
    val sources = ResearchSources(NoResearchSources, foundation, cache, clock, connections)
    val profile = ResearchProfile(foundation, sources, clock, setup)
    val model = object : ResearchModel {
      override suspend fun generate(policy: ModelPolicy, objective: String, evidence: List<ResearchEvidence>, guard: suspend () -> Unit): String =
        error("nessuna ricerca in queste prove")
    }
    val runner = ResearchRunner(foundation, sources, budgets, model, setup, clock, profile)
    foreground = ResearchForeground(runner, setup, profile, connections)
  }
}

/** Nessuna app collegata: le fonti non rispondono mai. */
private object NoResearchSources : ResearchTransport {
  override suspend fun hosts(): List<RemoteHost> = emptyList()
  override suspend fun typed(host: RemoteHost) = false
  override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done = error("nessuna fonte in queste prove")
}
