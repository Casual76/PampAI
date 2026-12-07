package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolCoverage
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.db.ConversationEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.AreaConfiguration
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.research.AreaResearchPlan
import dev.pampa.pampai.core.assistant.research.ForegroundResearch
import dev.pampa.pampai.core.assistant.research.ProfileQuery
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchIntent
import dev.pampa.pampai.core.assistant.research.ResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.ResearchReadPolicy
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.research.ResearchTransport
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.research.TrancheResult
import dev.pampa.pampai.core.assistant.research.VerifiedSourceReceiptCache
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Il fatto (inventato) che la sintesi di prova deduce dagli ascolti. */
internal const val RESEARCH_FACT = "Ascolta spesso musica strumentale fittizia"

/**
 * Una ricerca vera ([ResearchRunner] su [DurableFoundation] e Room in memoria) con una fonte finta e una sintesi
 * scritta a mano, che pubblica nella memoria unica: per le prove C2, C3 e C12 di F12.pampai.3. Dati inventati.
 */
internal class ResearchHarness(val context: Context, val db: PampaiDatabase, autoSave: Boolean, val store: AiMemoryStore = AiMemoryStore.inMemory()) {
  val clock = object : ResearchClock {
    override fun wall(): Long = 100_000L
    override fun tick(): Long = 100_000L
  }
  val pkg = "dev.pampa.fluidify.prova"
  val authority = "dev.pampa.fluidify.prova.tools"
  val cache = VerifiedSourceReceiptCache(clock)
  val foundation = DurableFoundation(db, cache)
  val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = autoSave)) }, Dispatchers.IO)
  val memory = MemoryRepository(vault, db.memories(), db.durable())
  val connections = ResearchConnections(context, foundation)
  val sources = ResearchSources(FakeTransport(clock, pkg, authority), foundation, cache, clock, connections, memory)
  val budget = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = cache), db)
  val setup = ResearchSetup(context, foundation, budget)
  val profile = ResearchProfile(foundation, sources, clock, setup, memory)
  val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "llama-3.1-8b-instant"))
  val read = ResearchRead(
    SourceSelection(pkg, authority, "fluidify", "utente-prova", null, null, "history_records"), "history_records",
    buildJsonObject { put("account", "utente-prova"); put("from", "1000"); put("until", "2000") },
    false,
  )
  val grantId: String get() = read.grantId
  val runner: ResearchRunner = ResearchRunner(foundation, sources, budget, model(), setup, clock, profile, memory)

  /** Il campo del fatto dedotto, una volta che la ricerca e' passata. */
  var learnedField: String = ""
    private set

  suspend fun book(): AiMemoryBook = (memory.ensureOpen() as MemoryVaultState.Ready).book

  /** Collega la fonte, salva il piano e fa girare la ricerca finche' finisce o si ferma. */
  suspend fun run(): TrancheResult {
    sources.connect(read)
    profile.savePlan(
      AreaResearchPlan(
        AreaConfiguration("history_records", enabled = true, setupComplete = true, windowStart = 0L, windowEnd = 1_000_000L),
        policy,
        listOf(read),
      ),
    )
    val cid = db.conversations().insert(ConversationEntity(title = "musica", createdAtMillis = 1L, updatedAtMillis = 1L))
    val jobId = runner.admitForeground(ForegroundResearch(cid, "Analizza i miei ascolti", ResearchIntent.RESEARCH, policy, listOf(read)))
    var last: TrancheResult? = null
    repeat(10) {
      val res = runner.resumeForeground(jobId, cid)
      last = res
      if (res !is TrancheResult.Progress) return res
    }
    return last!!
  }

  /** Cio' che la ricerca restituisce oggi per il campo del fatto (vuoto se non c'e'). */
  suspend fun retrieved(): List<String> =
    if (learnedField.isEmpty()) emptyList() else profile.retrieve(ProfileQuery(listOf(learnedField))).map { it.item.value }

  /**
   * Il blocco che il motore mette nel prompt: i ricordi della memoria unica piu' il profilo mirato della ricerca
   * (`AssistantEngine`: `memorySnapshot.text` + `turnPrivacy.promptBlock`, che e' `ResearchProfile.render(retrieve)`).
   */
  suspend fun promptBlock(question: String): String {
    val items = if (learnedField.isEmpty()) emptyList() else profile.retrieve(ProfileQuery(listOf(learnedField)))
    return listOf(memory.prompt(question).text, profile.render(items)).filter { it.isNotBlank() }.joinToString("\n")
  }

  private fun model() = object : ResearchModel {
    override suspend fun generate(policy: ModelPolicy, objective: String, evidence: List<ResearchEvidence>, guard: suspend () -> Unit): String {
      guard()
      val ev = evidence.single()
      learnedField = ev.field
      return buildJsonObject {
        put("answer", "Ascolta spesso Brano Inventato Alfa [${ev.id}].")
        put("evidenceIds", buildJsonArray { add(JsonPrimitive(ev.id)) })
        put("profile", buildJsonArray {
          add(buildJsonObject {
            put("field", ev.field)
            put("kind", "INFERENCE")
            put("value", RESEARCH_FACT)
            put("valueType", "TEXT")
            put("periodKey", ev.periodKey)
            put("evidenceIds", buildJsonArray { add(JsonPrimitive(ev.id)) })
          })
        })
      }.toString()
    }
  }

  private class FakeTransport(private val clock: ResearchClock, pkg: String, private val authority: String) : ResearchTransport {
    private val host = RemoteHost(pkg, authority, "fluidify")
    private val leases = mutableMapOf<String, JsonObject>()
    override suspend fun hosts() = listOf(host)
    override suspend fun typed(host: RemoteHost) = true
    override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done {
      val now = clock.wall()
      fun proof(lease: String): JsonObject = buildJsonObject {
        put("contract", "aria.source-proof"); put("version", 1); put("authority", authority); put("domain", "fluidify")
        put("account", "utente-prova"); put("incarnation", "inc-1"); put("authorization", "auth-1"); put("capability", "cap-1")
        put("lease", lease); put("valid", true); put("checkedAtMillis", now); put("expiresAtMillis", now + 30_000L)
        put("scope", leases[lease] ?: ResearchReadPolicy.scope("history_records", buildJsonObject {
          put("account", "utente-prova"); put("from", "1000"); put("until", "2000")
        }))
      }
      val data = when (tool) {
        "source_capabilities" -> buildJsonObject {
          put("contract", "aria.source-proof"); put("version", 1); put("authority", authority); put("domain", "fluidify")
          put("account", "utente-prova"); put("incarnation", "inc-1"); put("authorization", "auth-1"); put("ttlMillis", 30_000L)
          put("capability", "cap-1"); put("readTools", buildJsonArray { add(JsonPrimitive("history_records")) })
        }
        "source_lease" -> {
          val leaseId = "lease-1"
          leases[leaseId] = ResearchReadPolicy.scope(args["tool"]!!.jsonPrimitive.content, args["arguments"]!!.jsonObject)
          proof(leaseId)
        }
        "source_validate" -> proof(args["lease"]!!.jsonPrimitive.content)
        "source_read" -> buildJsonObject {
          put("sourceProof", proof(args["lease"]!!.jsonPrimitive.content))
          put("items", buildJsonArray { add(buildJsonObject { put("id", "track-1"); put("text", "Brano Inventato Alfa") }) })
        }
        else -> error("unexpected tool $tool")
      }
      return RemoteResult.Done(
        "ok", false, emptyList(),
        ToolResultDetails(ToolOutcome.COMPLETED, data = data, coverage = ToolCoverage(false), freshness = ToolFreshness(observedAtMillis = now - 100L, syncedAtMillis = now)),
      )
    }
  }
}
