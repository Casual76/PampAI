package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.RemoteHost
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryEvidence
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolCoverage
import dev.antigravity.fluidengine.ai.tools.ToolFreshness
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.research.ResearchReadPolicy
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.AreaConfiguration
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ResearchEvidence
import dev.pampa.pampai.core.assistant.research.AreaResearchPlan
import dev.pampa.pampai.core.assistant.research.ForegroundResearch
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchConnections
import dev.pampa.pampai.core.assistant.research.ResearchIntent
import dev.pampa.pampai.core.assistant.research.ResearchModel
import dev.pampa.pampai.core.assistant.research.ResearchProfile
import dev.pampa.pampai.core.assistant.research.ResearchRead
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResearchMemoryIntegrationTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private var lastMemory: MemoryRepository? = null

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  private class FakeTransport(private val clock: ResearchClock, private val pkg: String, private val authority: String) : ResearchTransport {
    private val host = RemoteHost(pkg, authority, "fluidify")
    private val leases = mutableMapOf<String, JsonObject>()
    override suspend fun hosts() = listOf(host)
    override suspend fun typed(host: RemoteHost) = true
    override suspend fun call(host: RemoteHost, tool: String, args: JsonObject): RemoteResult.Done {
      val now = clock.wall()
      fun proof(lease: String): JsonObject = buildJsonObject {
        put("contract", "aria.source-proof")
        put("version", 1)
        put("authority", authority)
        put("domain", "fluidify")
        put("account", "utente-prova")
        put("incarnation", "inc-1")
        put("authorization", "auth-1")
        put("capability", "cap-1")
        put("lease", lease)
        put("valid", true)
        put("checkedAtMillis", now)
        put("expiresAtMillis", now + 30_000L)
        put("scope", leases[lease] ?: ResearchReadPolicy.scope("history_records", buildJsonObject {
          put("account", "utente-prova"); put("from", "1000"); put("until", "2000")
        }))
      }
      val data = when (tool) {
        "source_capabilities" -> buildJsonObject {
          put("contract", "aria.source-proof")
          put("version", 1)
          put("authority", authority)
          put("domain", "fluidify")
          put("account", "utente-prova")
          put("incarnation", "inc-1")
          put("authorization", "auth-1")
          put("ttlMillis", 30_000L)
          put("capability", "cap-1")
          put("readTools", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("history_records")) })
        }
        "source_lease" -> {
          val leaseId = "lease-1"
          val t = args["tool"]!!.jsonPrimitive.content
          val a = args["arguments"]!!.jsonObject
          leases[leaseId] = ResearchReadPolicy.scope(t, a)
          proof(leaseId)
        }
        "source_validate" -> proof(args["lease"]!!.jsonPrimitive.content)
        "source_read" -> buildJsonObject {
          put("sourceProof", proof(args["lease"]!!.jsonPrimitive.content))
          put("items", buildJsonArray {
            add(buildJsonObject {
              put("id", "track-1")
              put("text", "Brano Inventato Alfa")
            })
          })
        }
        else -> error("unexpected tool $tool")
      }
      return RemoteResult.Done(
        "ok",
        false,
        emptyList(),
        ToolResultDetails(
          ToolOutcome.COMPLETED,
          data = data,
          coverage = ToolCoverage(false),
          freshness = ToolFreshness(observedAtMillis = now - 100L, syncedAtMillis = now),
        ),
      )
    }
  }

  private suspend fun runResearchWith(autoSave: Boolean, preExclude: Boolean = false): Triple<MemoryRepository, ResearchSources, String> {
    val clock = object : ResearchClock {
      private var t = 100_000L
      override fun wall(): Long = t
      override fun tick(): Long = t
    }
    val pkg = "dev.pampa.fluidify.prova"
    val authority = "dev.pampa.fluidify.prova.tools"
    val cache = VerifiedSourceReceiptCache(clock)
    val foundation = DurableFoundation(db, cache)
    val store = AiMemoryStore.inMemory()
    val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = autoSave)) }, Dispatchers.IO)
    val memory = MemoryRepository(vault, db.memories(), db.durable())
    lastMemory = memory
    if (preExclude) {
      memory.exclude(AiMemoryExclusion(key = "fluidify.history_records"))
    }
    val connections = ResearchConnections(context, foundation)
    val transport = FakeTransport(clock, pkg, authority)
    val sources = ResearchSources(transport, foundation, cache, clock, connections, memory)
    val budget = RuntimeBudgetCoordinator(BudgetLedger(db, proofs = cache), db)
    val setup = ResearchSetup(context, foundation, budget)
    val profile = ResearchProfile(foundation, sources, clock, setup, memory)
    val policy = ModelPolicy(ExactModel(ProviderId.GROQ, "llama-3.1-8b-instant"))
    val selection = SourceSelection(pkg, authority, "fluidify", "utente-prova", null, null, "history_records")
    val read = ResearchRead(
      selection, "history_records",
      buildJsonObject { put("account", "utente-prova"); put("from", "1000"); put("until", "2000") },
      false,
    )
    sources.connect(read)
    profile.savePlan(
      AreaResearchPlan(
        AreaConfiguration("history_records", enabled = true, setupComplete = true, windowStart = 0L, windowEnd = 1_000_000L),
        policy,
        listOf(read),
      ),
    )

    val model = object : ResearchModel {
      override suspend fun generate(policy: ModelPolicy, objective: String, evidence: List<ResearchEvidence>, guard: suspend () -> Unit): String {
        guard()
        val ev = evidence.single()
        return buildJsonObject {
          put("answer", "Ascolta spesso Brano Inventato Alfa [${ev.id}].")
          put("evidenceIds", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(ev.id)) })
          put("profile", buildJsonArray {
            add(buildJsonObject {
              put("field", ev.field)
              put("kind", "INFERENCE")
              put("value", "Ascolta spesso musica strumentale fittizia")
              put("valueType", "TEXT")
              put("periodKey", ev.periodKey)
              put("evidenceIds", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(ev.id)) })
            })
          })
        }.toString()
      }
    }
    val runner = ResearchRunner(foundation, sources, budget, model, setup, clock, profile, memory)
    val cid = db.conversations().insert(
      dev.pampa.pampai.core.assistant.db.ConversationEntity(title = "musica", createdAtMillis = 1L, updatedAtMillis = 1L),
    )
    val jobId = runner.admitForeground(ForegroundResearch(cid, "Analizza i miei ascolti", ResearchIntent.RESEARCH, policy, listOf(read)))
    // Tranche 1: acquisizione evidenze. Tranche 2: sintesi + pubblicazione in AiMemoryBook. Tranche 3: completamento.
    repeat(10) {
      when (val res = runner.resumeForeground(jobId, cid)) {
        is TrancheResult.Completed -> return Triple(memory, sources, read.grantId)
        is TrancheResult.Suspended -> error("Ricerca sospesa inaspettatamente: ${res.code}")
        is TrancheResult.Progress -> Unit
      }
    }
    error("Ricerca non completata entro 10 tranche")
  }

  @Test
  fun researchFollowsAutoSaveOffAndOn() = runBlocking {
    // 1. autoSave = false (di serie): va in pending («Da confermare») e non entra ancora in memories.
    val (memOff, _, grantIdOff) = runResearchWith(autoSave = false)
    val bookOff = (memOff.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue("Con autoSave=false la ricerca non salva da sola", bookOff.memories.value.isEmpty())
    assertEquals(1, bookOff.pending.value.size)
    val ask = bookOff.pending.value.single()
    assertEquals(AiMemorySource.KindResearch, ask.source.kind)
    assertTrue(ask.text.contains("strumentale fittizia"))

    // L'utente conferma -> entra in memories con prove, limiti, origin e derivedBy.
    val confirmed = memOff.answer(ask.id, accept = true)
    assertEquals(AiMemoryProposalResult.OutcomeRemembered, confirmed.result)
    val saved = bookOff.memories.value.single()
    assertEquals(AiMemory.OriginInference, saved.origin)
    assertEquals("GROQ/llama-3.1-8b-instant", saved.derivedBy)
    assertTrue(!saved.limitations.isNullOrBlank())
    assertEquals(grantIdOff, saved.evidence.single().grant)

    // 2. autoSave = true: entra subito con avviso e Annulla.
    db.close()
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val (memOn, _, _) = runResearchWith(autoSave = true)
    val bookOn = (memOn.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue(bookOn.pending.value.isEmpty())
    assertEquals(1, bookOn.memories.value.size)
    val notice = bookOn.notices.value.single()
    assertTrue(notice.canUndo)
    assertTrue(memOn.undo(notice.id))
    assertTrue(bookOn.memories.value.isEmpty())
  }

  @Test
  fun researchRespectsBookExclusions() = runBlocking {
    // F12.pampai.3 (C12): l'esclusione fatta dalla memoria vale anche per la ricerca (aria_exclusions), quindi la
    // lettura dell'argomento escluso viene rifiutata prima di partire; in ogni caso niente entra nel book.
    val refused = runCatching { runResearchWith(autoSave = true, preExclude = true) }.exceptionOrNull()
    assertTrue("La ricerca sull'argomento escluso e' rifiutata: $refused", refused is dev.pampa.pampai.core.assistant.research.ResearchUnavailable && refused.code == "EXCLUDED")
    val memory = lastMemory!!
    val book = (memory.ensureOpen() as MemoryVaultState.Ready).book
    assertTrue("Argomento escluso non entra in memories", book.memories.value.isEmpty())
    assertTrue("Argomento escluso non entra in pending", book.pending.value.isEmpty())
  }

  @Test
  fun revocationsAppBlockGrantAndExclude() = runBlocking {
    val (memory, sources, grantId) = runResearchWith(autoSave = true)
    val book = (memory.ensureOpen() as MemoryVaultState.Ready).book
    val pkgFluidify = "dev.pampa.fluidify.prova"
    val pkgCv = "dev.antigravity.classevivaexpressive"

    // Aggiunge anche un ricordo dell'utente e uno da ClasseViva.
    val manual = memory.remember(
      AiMemoryProposal("Preferisce il caffè amaro", key = "cibo.caffe"),
      AiMemorySource.Manual,
      confirmed = true,
    ).memory!!
    val cvMem = memory.remember(
      AiMemoryProposal("È in 4Z", key = "scuola.classe", evidence = listOf(AiMemoryEvidence("ev-cv", "g-cv", pkgCv))),
      AiMemorySource.app(pkgCv, "ClasseViva"),
      confirmed = true,
    ).memory!!

    // 1. Revoca la fonte (`ResearchSources.revoke` -> `forgetFromGrant`): toglie il fatto dedotto da quel grant.
    assertTrue(book.memories.value.any { it.evidence.any { e -> e.grant == grantId } })
    sources.revoke(grantId)
    assertTrue("Revoca fonte toglie i fatti dedotti dal grant", book.memories.value.none { it.evidence.any { e -> e.grant == grantId } })
    assertTrue("I fatti detti dall'utente restano", book.memories.value.any { it.id == manual.id })

    // 2. Togli i ricordi di quest'app (`forgetFromApp`) + Dimentica l'app (`setAppBlocked`).
    assertEquals(1, memory.forgetFromApp(pkgCv))
    assertTrue(book.memories.value.none { it.id == cvMem.id })
    assertTrue(memory.setAppBlocked(pkgCv, true))
    assertTrue(pkgCv in book.blockedApps.value)
    assertEquals(
      AiMemoryProposalResult.OutcomeNotAllowed,
      memory.remember(AiMemoryProposal("Nuovo dato scuola", key = "scuola.orario"), AiMemorySource.app(pkgCv, "ClasseViva")).result,
    )

    // 3. Dimentica e non imparare piu' (`forgetAndExclude`).
    assertTrue(memory.forgetAndExclude(manual.id))
    assertTrue(book.memories.value.none { it.id == manual.id })
    assertTrue(book.exclusions.value.any { it.key == "cibo.caffe" })
    assertEquals(
      AiMemoryProposalResult.OutcomeExcluded,
      memory.remember(AiMemoryProposal("Beve caffè dolce", key = "cibo.caffe"), AiMemorySource.research(pkgFluidify, "Fluidify")).result,
    )
    // Impara di nuovo (`includeExclusion`).
    assertTrue(memory.includeExclusion(AiMemoryExclusion(key = "cibo.caffe")))
    assertTrue(book.exclusions.value.none { it.key == "cibo.caffe" })
  }
}
