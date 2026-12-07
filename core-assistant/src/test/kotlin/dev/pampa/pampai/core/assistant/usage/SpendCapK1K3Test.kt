package dev.pampa.pampai.core.assistant.usage

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.durable.Admission
import dev.pampa.pampai.core.assistant.durable.AreaConfiguration
import dev.pampa.pampai.core.assistant.durable.AreaModel
import dev.pampa.pampai.core.assistant.durable.AttemptReservation
import dev.pampa.pampai.core.assistant.durable.BudgetAttempt
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.BudgetLedger
import dev.pampa.pampai.core.assistant.durable.DurableFoundation
import dev.pampa.pampai.core.assistant.durable.ObservedSettlement
import dev.pampa.pampai.core.assistant.durable.ResearchStep
import dev.pampa.pampai.core.assistant.durable.SourceGrant
import dev.pampa.pampai.core.assistant.durable.SourceProofValidator
import dev.pampa.pampai.core.assistant.research.AreaReadPlan
import dev.pampa.pampai.core.assistant.research.AreaScheduleStatus
import dev.pampa.pampai.core.assistant.research.ResearchClock
import dev.pampa.pampai.core.assistant.research.ResearchRead
import dev.pampa.pampai.core.assistant.research.ResearchRunner
import dev.pampa.pampai.core.assistant.research.ResearchScheduleStore
import dev.pampa.pampai.core.assistant.research.ResearchScheduler
import dev.pampa.pampai.core.assistant.research.ResearchSetup
import dev.pampa.pampai.core.assistant.research.ResearchWorkQueue
import dev.pampa.pampai.core.assistant.research.SchedulePolicy
import dev.pampa.pampai.core.assistant.research.SourceSelection
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.core.assistant.runtime.ModelPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptBounds
import dev.pampa.pampai.core.assistant.runtime.RuntimeAttemptPolicy
import dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator
import dev.pampa.pampai.core.assistant.runtime.TinyHttpServer
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Prove giro 1 correzioni K1, K2, K3 su `SpendCapCoordinator`, `BudgetLedger`,
 * `DurableFoundation` e `ResearchScheduler`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpendCapK1K3Test {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var server: TinyHttpServer
  private lateinit var settings: PampaiSettingsStore
  private val calls = AtomicInteger()

  @Before fun setup() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    server = TinyHttpServer()
    settings = PampaiSettingsStore(context)
    calls.set(0)
    runBlocking { settings.setSpendCapDailyRequests(null) }
  }

  @After fun tearDown() {
    runBlocking { runCatching { settings.setSpendCapDailyRequests(null) } }
    server.close()
    db.close()
  }

  private fun provider() = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "chiave-di-prova") {
    override val id = ProviderId.GROQ
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non usato")
  }

  private val jsonOk =
    "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"},\"finish_reason\":\"stop\"}]," +
      "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}"

  private val jsonNoUsage =
    "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}"

  private fun handleOk(body: String = jsonOk) {
    server.handle("/chat/completions") { _, r ->
      calls.incrementAndGet()
      r.reply(200, body)
    }
  }

  private suspend fun setupResearchArea(
    foundation: DurableFoundation,
    setup: ResearchSetup,
    area: String,
    now: Long,
  ): ResearchRead {
    val read = ResearchRead(
      SourceSelection("synthetic.music", "synthetic.music.tools", "fluidify", "account-A", area = area),
      "history_records",
      buildJsonObject { put("account", "account-A"); put("from", "0"); put("until", "1000") },
    )
    foundation.putGrant(
      SourceGrant(
        read.grantId, "synthetic.music", "synthetic.music.tools", "account-A", null, area, null,
        enabled = true, generationProof = "proof", proofExpiresAt = now + 600_000L,
      ),
    )
    setup.savePlan(AreaReadPlan(area, reads = listOf(read), provider = "GROQ", model = "llama-fixture", profilingConsent = true))
    setup.configure(
      AreaConfiguration(
        area, enabled = true, setupComplete = true, cadenceMillis = 3_600_000L,
        requestCap = 10, tokenCap = 10_000, moneyCap = null,
        windowStart = now - 60_000L, windowEnd = now + 7 * 86_400_000L,
      ),
      listOf(AreaModel(area, "GROQ", "llama-fixture")),
    )
    return read
  }

  // ── K1 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun dailyCapDoesNotUnlockBackgroundResearch() = runBlocking {
    val now = System.currentTimeMillis()
    val allowProofs = SourceProofValidator { _, _ -> true }
    val ledger = BudgetLedger(db, proofs = allowProofs)
    val budgets = RuntimeBudgetCoordinator(ledger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    val foundation = DurableFoundation(db, allowProofs)
    val setup = ResearchSetup(context, foundation, budgets)
    val area = "k1-area-${UUID.randomUUID()}"
    val read = setupResearchArea(foundation, setup, area, now)
    // Configura SOLO tetto background e AI-06 (nessun profile-global!).
    setup.configureCap(BudgetCap("profile-background", true, now - 60_000L, now + 86_400_000L, 100, 100_000, null))
    spendCap.setDailyRequestCap(20)

    val clock = object : ResearchClock { override fun wall() = now; override fun tick() = 0L }
    val queue = object : ResearchWorkQueue {
      override suspend fun periodic(policy: SchedulePolicy) {}
      override suspend fun enqueue(policy: SchedulePolicy, row: AreaScheduleStatus) = "w-${row.slot}"
      override suspend fun cancel(area: String) {}
    }
    val scheduler = ResearchScheduler(setup, foundation, mockk<ResearchRunner>(relaxed = true), budgets, ResearchScheduleStore(context), queue, clock)

    assertEquals("NO_BUDGET_WINDOW", foundation.backgroundBudgetReason(area, now))
    assertEquals("NO_BUDGET_WINDOW", scheduler.policy(area).reason)

    val modelPolicy = ModelPolicy(ExactModel(ProviderId.GROQ, "llama-fixture"))
    val jobId = foundation.createJob(
      "bg-job-k1", null, area, "RESEARCH", "BACKGROUND", "test", modelPolicy,
      listOf(read.grantId), listOf(ResearchStep("bg-job-k1", 0, read.grantId, "q")), 10, now,
    ).id
    val lease = requireNotNull(foundation.claim(jobId, "owner", now, 60_000L))
    val admission = ledger.reserve(
      AttemptReservation(
        "att-bg-1", "exec-1", jobId, area, "GROQ", "llama-fixture", "synthesis",
        "GROQ/configured-account", background = true, inputTokenBound = 100, outputTokenBound = 40,
        jobFence = lease.fence, jobOwner = lease.owner,
      ),
      now,
    )
    assertFalse("AI-06 non deve mai sbloccare il background senza profile-global", admission.admitted)
    assertEquals("NO_GLOBAL_WINDOW", admission.reason)
  }

  @Test
  fun dailyCapDoesNotBypassProfileWindow() = runBlocking {
    handleOk()
    val now = System.currentTimeMillis()
    val ledger = BudgetLedger(db)
    val budgets = RuntimeBudgetCoordinator(ledger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    budgets.configureBounds(RuntimeAttemptPolicy { RuntimeAttemptBounds(100, 40) })
    spendCap.setDailyRequestCap(20)

    // 1. Prima di una finestra profile-global futura: la chat resta bloccata (NO_GLOBAL_WINDOW).
    budgets.configure(BudgetCap("profile-global", false, now + 60_000L, now + 120_000L, 10, 10_000, null))
    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("prima")), maxOutputTokens = 40))
      }
      fail("AI-06 non deve bypassare una finestra globale futura di Profilo")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("NO_GLOBAL_WINDOW", e.reason)
    }

    // 2. Durante la finestra profile-global: entrambi i tetti si applicano.
    budgets.configure(BudgetCap("profile-global", false, now - 60_000L, now + 60_000L, 10, 10_000, null))
    spendCap.setDailyRequestCap(1)
    budgets.foreground(null) {
      provider().complete(ChatRequest("modello-esatto", listOf(Message.User("durante 1")), maxOutputTokens = 40))
    }
    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("durante 2")), maxOutputTokens = 40))
      }
      fail("AI-06 resta vincolo additivo durante la finestra globale")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("CAP_EXCEEDED", e.reason)
    }

    // 3. Dopo la scadenza della finestra profile-global: la chat resta bloccata (NO_GLOBAL_WINDOW).
    spendCap.setDailyRequestCap(20)
    budgets.configure(BudgetCap("profile-global", false, now - 120_000L, now - 60_000L, 10, 10_000, null))
    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("dopo")), maxOutputTokens = 40))
      }
      fail("AI-06 non deve riaprire la chat dopo la scadenza di profile-global")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("NO_GLOBAL_WINDOW", e.reason)
    }
    assertEquals(1, calls.get())
  }

  @Test
  fun dailyCapExhaustedSchedulesRetryAtMidnight() = runBlocking {
    val now = System.currentTimeMillis()
    val ledger = BudgetLedger(db)
    val budgets = RuntimeBudgetCoordinator(ledger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    val foundation = DurableFoundation(db, SourceProofValidator { _, _ -> true })
    val setup = ResearchSetup(context, foundation, budgets)
    val area = "k1-sched-${UUID.randomUUID()}"
    setupResearchArea(foundation, setup, area, now)

    setup.configureCap(BudgetCap("profile-global", false, now - 60_000L, now + 5 * 86_400_000L, 100, 100_000, null))
    setup.configureCap(BudgetCap("profile-background", true, now - 60_000L, now + 5 * 86_400_000L, 100, 100_000, null))
    spendCap.setDailyRequestCap(1)
    val (_, dailyEnd) = spendCap.dayWindow(now)

    // Consuma l'unico slot giornaliero con un tentativo SETTLED.
    db.durable().reserve(
      BudgetAttempt(
        "used-today", "exec-1", null, "interactive", "GROQ", "llama-fixture", "chat",
        "GROQ/configured-account", false, now, 100, null, chargedRequests = 1, chargedTokens = 20, chargedMoney = null, state = "SETTLED",
      ),
    )

    val clock = object : ResearchClock { override fun wall() = now; override fun tick() = 0L }
    val queue = object : ResearchWorkQueue {
      override suspend fun periodic(policy: SchedulePolicy) {}
      override suspend fun enqueue(policy: SchedulePolicy, row: AreaScheduleStatus) = "w-${row.slot}"
      override suspend fun cancel(area: String) {}
    }
    val store = ResearchScheduleStore(context)
    val scheduler = ResearchScheduler(setup, foundation, mockk<ResearchRunner>(relaxed = true), budgets, store, queue, clock)
    scheduler.reconcile()
    scheduler.execute(area, store.get(area)!!.generation)

    val status = store.get(area)!!
    assertEquals("CAP_EXCEEDED", status.reason)
    assertEquals("deve riprovare alla fine della finestra giornaliera", dailyEnd, status.nextEligibleAt)

    // Anche con una riga UNCAPPED_UNKNOWN precedente, un tetto a sole richieste non deve mai sollevare UNKNOWN_PRIOR_TOKENS.
    val area2 = "k1-reqonly-${UUID.randomUUID()}"
    setupResearchArea(foundation, setup, area2, now)
    setup.configureCap(BudgetCap("profile-global", false, now - 60_000L, now + 5 * 86_400_000L, 100, Long.MAX_VALUE, null))
    setup.configureCap(BudgetCap("profile-background", true, now - 60_000L, now + 5 * 86_400_000L, 100, Long.MAX_VALUE, null))
    spendCap.setDailyRequestCap(5)
    db.durable().reserve(
      BudgetAttempt(
        "unknown-prior", "exec-u", null, "interactive", "GROQ", "llama-fixture", "chat",
        "GROQ/configured-account", false, now, 0, null, chargedRequests = 1, chargedTokens = 0, chargedMoney = null, state = "UNCAPPED_UNKNOWN",
      ),
    )
    assertNull("tetto a sole richieste non applica UNKNOWN_PRIOR_TOKENS", foundation.backgroundBudgetReason(area2, now))
  }

  // ── K2 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun dailyCapPlusTokenCapStillRequiresBounds() = runBlocking {
    handleOk()
    val now = System.currentTimeMillis()
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    spendCap.setDailyRequestCap(20)
    // Tetto globale a token finiti SENZA boundsPolicy validata: deve fallire chiuso (UNBOUNDED_INPUT).
    budgets.configure(BudgetCap("profile-global", false, now - 60_000L, now + 60_000L, 100, 300_000, null))

    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("con strumenti")), maxOutputTokens = 40))
      }
      fail("senza bounds validati un tetto a token finiti deve negare UNBOUNDED_INPUT anche con AI-06 acceso")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("UNBOUNDED_INPUT", e.reason)
    }
    assertEquals(0, calls.get())
  }

  @Test
  fun dailyCapOnlyAdmitsNullMaxOutputTokens() = runBlocking {
    handleOk()
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() })
    spendCap.setDailyRequestCap(2)

    repeat(2) { i ->
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("domanda $i")), maxOutputTokens = null))
      }
    }
    assertEquals(2, calls.get())

    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("terza")), maxOutputTokens = null))
      }
      fail("la terza chiamata deve fermarsi con CAP_EXCEEDED")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("CAP_EXCEEDED", e.reason)
    }
    assertEquals(2, calls.get())
  }

  @Test
  fun dailyCapNoUsageStaysUncappedUnknown() = runBlocking {
    handleOk(body = jsonNoUsage)
    val now = System.currentTimeMillis()
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    spendCap.setDailyRequestCap(10)

    budgets.foreground(null) {
      provider().complete(ChatRequest("modello-esatto", listOf(Message.User("senza usage")), maxOutputTokens = 40))
    }
    val row = db.durable().attempts(0, Long.MAX_VALUE).single()
    assertEquals("UNCAPPED_UNKNOWN", row.state)
    assertEquals(0L, row.reservedTokens)
    assertEquals(0L, row.chargedTokens)

    // Togli AI-06 e configura un tetto a token finito sulla stessa finestra: la riga precedente e' sconosciuta.
    spendCap.setDailyRequestCap(null)
    budgets.configureBounds(RuntimeAttemptPolicy { RuntimeAttemptBounds(100, 40) })
    budgets.configure(BudgetCap("profile-global", false, now - 60_000L, now + 60_000L, 100, 50_000, null))
    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("dopo")), maxOutputTokens = 40))
      }
      fail("un tentativo senza usage non deve mai risultare coperto da 128k finti")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("UNKNOWN_PRIOR_TOKENS", e.reason)
    }
  }

  // ── K3 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun concurrentCapChangeNeverResurrectsOldLimit() = runBlocking {
    handleOk()
    val today = System.currentTimeMillis()
    val yesterday = today - 86_400_000L
    val currentTime = AtomicLong(yesterday)

    val enteredSecondConfigure = CompletableDeferred<Unit>()
    val releaseSecondConfigure = CompletableDeferred<Unit>()
    var blockOnCapRequests: Long? = null

    val barrierLedger = object : BudgetLedger(db) {
      override suspend fun configure(cap: BudgetCap) {
        if (blockOnCapRequests == cap.requests) {
          blockOnCapRequests = null
          enteredSecondConfigure.complete(Unit)
          releaseSecondConfigure.await()
        }
        super.configure(cap)
      }
    }
    val budgets = RuntimeBudgetCoordinator(barrierLedger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { currentTime.get() })

    // 1. Imposta 50 ieri, poi oggi gareggia 50 -> 5 contro una chiamata concorrente (rinnovo mezzanotte).
    spendCap.setDailyRequestCap(50)
    currentTime.set(today)
    blockOnCapRequests = 5L
    val changeJob = async(Dispatchers.IO) { spendCap.setDailyRequestCap(5) }
    withTimeout(5_000L) { enteredSecondConfigure.await() }

    val reserveJob = async(Dispatchers.IO) {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("gara 50->5")), maxOutputTokens = 40))
      }
    }
    delay(80)
    releaseSecondConfigure.complete(Unit)
    changeJob.await()
    reserveJob.await()

    assertEquals(5, settings.current().spendCapDailyRequests)
    val capAfter5 = db.durable().caps().firstOrNull { it.id == SpendCapCoordinator.SPEND_CAP_ID }
    assertNotNull(capAfter5)
    assertEquals("il vecchio limite 50 non deve risorgere dopo il rinnovo", 5L, capAfter5!!.requests)

    // 2. Ripete gara 50 -> null a cavallo del cambio giorno.
    val enteredRemove = CompletableDeferred<Unit>()
    val releaseRemove = CompletableDeferred<Unit>()
    var blockRemove = false
    val removeLedger = object : BudgetLedger(db) {
      override suspend fun removeCap(id: String) {
        if (blockRemove && id == SpendCapCoordinator.SPEND_CAP_ID) {
          blockRemove = false
          enteredRemove.complete(Unit)
          releaseRemove.await()
        }
        super.removeCap(id)
      }
    }
    val budgets2 = RuntimeBudgetCoordinator(removeLedger, db)
    currentTime.set(yesterday)
    val spendCap2 = SpendCapCoordinator(settings, budgets2, { db.durable() }, clock = { currentTime.get() })
    spendCap2.setDailyRequestCap(50)
    currentTime.set(today)
    blockRemove = true
    val removeJob = async(Dispatchers.IO) { spendCap2.setDailyRequestCap(null) }
    withTimeout(5_000L) { enteredRemove.await() }

    val reserveJob2 = async(Dispatchers.IO) {
      budgets2.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("gara 50->null")), maxOutputTokens = 40))
      }
    }
    delay(80)
    releaseRemove.complete(Unit)
    removeJob.await()
    reserveJob2.await()

    assertNull(settings.current().spendCapDailyRequests)
    assertNull(
      "un tetto rimosso non deve mai risorgere",
      db.durable().caps().firstOrNull { it.id == SpendCapCoordinator.SPEND_CAP_ID },
    )
  }

  @Test
  fun clockMovedBackwardRenewsWindow() = runBlocking {
    handleOk()
    val now = System.currentTimeMillis()
    val futureTwoDays = now + 2 * 86_400_000L
    val currentTime = AtomicLong(futureTwoDays)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { currentTime.get() })
    spendCap.setDailyRequestCap(5)

    // L'orologio torna indietro di 2 giorni (now < activeWindowStart): la finestra deve rinnovarsi, mai NO_GLOBAL_WINDOW.
    currentTime.set(now)
    budgets.foreground(null) {
      provider().complete(ChatRequest("modello-esatto", listOf(Message.User("clock indietro")), maxOutputTokens = 40))
    }
    assertEquals(1, calls.get())
    val cap = db.durable().caps().first { it.id == SpendCapCoordinator.SPEND_CAP_ID }
    assertTrue("la finestra rinnovata deve coprire il nuovo istante indietro", now in cap.start until cap.end)
  }

  @Test
  fun roomErrorOnSetCapKeepsPreviousAndThrows() = runBlocking {
    var failNext = false
    val flakyLedger = object : BudgetLedger(db) {
      override suspend fun configure(cap: BudgetCap) {
        if (failNext) throw SQLiteException("disk full")
        super.configure(cap)
      }
    }
    val budgets = RuntimeBudgetCoordinator(flakyLedger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() })
    spendCap.setDailyRequestCap(20)
    assertEquals(20, settings.current().spendCapDailyRequests)

    failNext = true
    try {
      spendCap.setDailyRequestCap(5)
      fail("l'errore Room deve propagarsi")
    } catch (_: SQLiteException) {
      // atteso
    }
    assertEquals("DataStore deve conservare il valore precedente su errore Room", 20, settings.current().spendCapDailyRequests)
    assertEquals(SpendCapStatus.Ok(0, 20, 0), spendCap.currentStatus())
  }

  @Test
  fun observeStatusResetsLiveAtMidnight() = runBlocking {
    val zone = ZoneId.systemDefault()
    val todayEnd = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
      .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val currentTime = AtomicLong(todayEnd - 60L)
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { currentTime.get() })
    spendCap.setDailyRequestCap(2)

    // 2 tentativi consumati negli ultimi millisecondi della giornata.
    repeat(2) { i ->
      db.durable().reserve(
        BudgetAttempt(
          "m-$i", "exec-$i", null, "interactive", "GROQ", "m", "chat", "GROQ/configured-account",
          false, todayEnd - 50L + i, 0, null, chargedRequests = 1, chargedTokens = 0, chargedMoney = null, state = "UNCAPPED_OBSERVED",
        ),
      )
    }

    val seen = mutableListOf<SpendCapStatus>()
    val gotBlocked = CompletableDeferred<Unit>()
    val gotReset = CompletableDeferred<Unit>()
    val collector = launch(Dispatchers.IO) {
      spendCap.observeStatus().collect { st ->
        seen += st
        if (st is SpendCapStatus.Blocked100) gotBlocked.complete(Unit)
        if (gotBlocked.isCompleted && st is SpendCapStatus.Ok && st.used == 0) gotReset.complete(Unit)
      }
    }
    try {
      withTimeout(3_000L) { gotBlocked.await() }
      // Attraversa la mezzanotte mantenendo aperto observeStatus().
      currentTime.set(todayEnd + 50L)
      withTimeout(3_000L) { gotReset.await() }
      assertTrue(seen.any { it is SpendCapStatus.Blocked100 && it.used == 2 && it.cap == 2 })
      assertTrue(seen.last() == SpendCapStatus.Ok(0, 2, 0))
    } finally {
      collector.cancel()
    }
  }

  @Test
  fun attemptStatesCountedCorrectlyByCap() = runBlocking {
    val now = System.currentTimeMillis()
    val ledger = BudgetLedger(db)
    val budgets = RuntimeBudgetCoordinator(ledger, db)
    val spendCap = SpendCapCoordinator(settings, budgets, { db.durable() }, clock = { now })
    spendCap.setDailyRequestCap(5)
    // Configura un cap a token per esercitare anche gli stati UNCERTAIN e ERROR_OBSERVED del ledger.
    ledger.configure(BudgetCap("profile-global", false, now - 60_000L, now + 60_000L, 10, 10_000, null))

    fun req(id: String) = AttemptReservation(id, "exec", null, "interactive", "GROQ", "m", "chat", "GROQ/configured-account", false, 20, 30)

    assertTrue(ledger.reserve(req("a-not-dispatched"), now).admitted)
    val sNotDispatched = ledger.settle("a-not-dispatched", ObservedSettlement("k1", "NOT_DISPATCHED", 0L, 0L))
    assertEquals("NOT_DISPATCHED", sNotDispatched.state)
    assertEquals(0L, sNotDispatched.chargedRequests)

    assertTrue(ledger.reserve(req("a-uncertain"), now + 1).admitted)
    val sUncertain = ledger.settle("a-uncertain", ObservedSettlement("k2", "MAY_HAVE_DISPATCHED", null, null, "cancelled"))
    assertEquals("UNCERTAIN", sUncertain.state)
    assertEquals(1L, sUncertain.chargedRequests)

    assertTrue(ledger.reserve(req("a-error-observed"), now + 2).admitted)
    val sError = ledger.settle("a-error-observed", ObservedSettlement("k3", "RESPONSE_RECEIVED", 12L, null, "HTTP500"))
    assertEquals("ERROR_OBSERVED", sError.state)
    assertEquals(1L, sError.chargedRequests)

    // Totale: 0 + 1 + 1 = 2 su 5 (40%).
    assertEquals(SpendCapStatus.Ok(2, 5, 40), spendCap.currentStatus())
    assertEquals(SpendCapStatus.Ok(2, 5, 40), spendCap.observeStatus().first())
  }

  @Test
  fun midnightBarrierNeverExceedsSingleSlot() = runBlocking {
    handleOk()
    val zone = ZoneId.of("UTC")
    val midnight = LocalDate.of(2026, 12, 8).atStartOfDay(zone).toInstant().toEpochMilli()
    val currentTime = AtomicLong(midnight - 50L)

    val firstReserveEntered = CompletableDeferred<Unit>()
    val releaseFirstReserve = CompletableDeferred<Unit>()
    val reserveCount = AtomicInteger()
    val barrierLedger = object : BudgetLedger(db) {
      override suspend fun reserve(request: AttemptReservation, now: Long): Admission {
        if (reserveCount.incrementAndGet() == 1) {
          firstReserveEntered.complete(Unit)
          releaseFirstReserve.await()
        }
        return super.reserve(request, now)
      }
    }
    val budgets = RuntimeBudgetCoordinator(barrierLedger, db)
    val spendCap = SpendCapCoordinator(
      settings = settings,
      budgets = budgets,
      durableDao = { db.durable() },
      zoneProvider = { zone },
      clock = { currentTime.get() },
    )
    spendCap.setDailyRequestCap(1)

    // A entra alle 23:59:59.950 (finestra di ieri) e si ferma sulla barriera dentro reserve (sotto syncLock).
    val reqA = async(Dispatchers.IO) {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("prima mezzanotte")), maxOutputTokens = 40))
      }
    }
    withTimeout(5_000L) { firstReserveEntered.await() }

    // Scatta la mezzanotte: B e C arrivano sul nuovo giorno con un solo slot disponibile (cap = 1).
    currentTime.set(midnight + 50L)
    val reqB = async(Dispatchers.IO) {
      runCatching {
        budgets.foreground(null) {
          provider().complete(ChatRequest("modello-esatto", listOf(Message.User("nuovo giorno 1")), maxOutputTokens = 40))
        }
      }
    }
    val reqC = async(Dispatchers.IO) {
      runCatching {
        budgets.foreground(null) {
          provider().complete(ChatRequest("modello-esatto", listOf(Message.User("nuovo giorno 2")), maxOutputTokens = 40))
        }
      }
    }
    delay(60)
    releaseFirstReserve.complete(Unit)
    reqA.await()
    val resultsNewDay = listOf(reqB.await(), reqC.await())

    // Esattamente 1 richiesta ammessa ieri + 1 nel nuovo giorno (totale 2 chiamate HTTP), la seconda del nuovo giorno negata.
    assertEquals(1, resultsNewDay.count { it.isSuccess })
    assertEquals(1, resultsNewDay.count { it.exceptionOrNull() is ProviderAdmissionDenied })
    val denied = resultsNewDay.firstNotNullOf { it.exceptionOrNull() as? ProviderAdmissionDenied }
    assertEquals("CAP_EXCEEDED", denied.reason)
    assertEquals(2, calls.get())

    // Difesa in profondita': una riserva diretta nel ledger con now stale rispetto al cap giornaliero non bypassa mai il tetto.
    val staleAdmission = BudgetLedger(db).reserve(
      AttemptReservation("stale-1", "exec-stale", null, "interactive", "GROQ", "modello-esatto", "chat", "GROQ/configured-account", false, null, null, allowUncappedForeground = true),
      midnight - 10L,
    )
    assertFalse("un now fuori dalla finestra giornaliera non deve mai diventare UNCAPPED_NO_GUARANTEE", staleAdmission.admitted)
    assertEquals("USER_CAP_WINDOW_STALE", staleAdmission.reason)
  }

  @Test
  fun failedRemovalKeepsCapAndHonorsRollback() = runBlocking {
    handleOk()
    val now = System.currentTimeMillis()
    val dsEntered = CompletableDeferred<Unit>()
    val dsRelease = CompletableDeferred<Unit>()
    var failDsWrite = false
    var failRoomConfigure = false
    var suspendDsOnce = false

    val flakyLedger = object : BudgetLedger(db) {
      override suspend fun configure(cap: BudgetCap) {
        if (failRoomConfigure && cap.id == SpendCapCoordinator.SPEND_CAP_ID) {
          throw SQLiteException("room restore failed")
        }
        super.configure(cap)
      }
    }
    val budgets = RuntimeBudgetCoordinator(flakyLedger, db)
    val spendCap = SpendCapCoordinator(
      settings = settings,
      budgets = budgets,
      durableDao = { db.durable() },
      clock = { now },
      writePersistedCap = { next ->
        if (suspendDsOnce && next == null) {
          suspendDsOnce = false
          dsEntered.complete(Unit)
          dsRelease.await()
        }
        if (failDsWrite && next == null) throw IOException("datastore down")
        settings.setSpendCapDailyRequests(next)
      },
    )
    spendCap.setDailyRequestCap(1)
    // Consuma l'unico slot (1/1).
    budgets.foreground(null) {
      provider().complete(ChatRequest("modello-esatto", listOf(Message.User("slot 1")), maxOutputTokens = 40))
    }
    assertEquals(1, calls.get())

    // 1. Rimozione con DataStore sospeso e poi fallito: richiesta concorrente NON passa mai senza tetto.
    suspendDsOnce = true
    failDsWrite = true
    val removeJob = async(Dispatchers.IO) { runCatching { spendCap.setDailyRequestCap(null) } }
    withTimeout(5_000L) { dsEntered.await() }

    val concurrentReq = async(Dispatchers.IO) {
      runCatching {
        budgets.foreground(null) {
          provider().complete(ChatRequest("modello-esatto", listOf(Message.User("gara rimozione")), maxOutputTokens = 40))
        }
      }
    }
    delay(60)
    dsRelease.complete(Unit)

    val removeErr = removeJob.await().exceptionOrNull()
    assertTrue("errore DataStore deve propagarsi", removeErr is IOException)
    val reqErr = concurrentReq.await().exceptionOrNull() as? ProviderAdmissionDenied
    assertNotNull("la richiesta concorrente deve restare bloccata dal tetto", reqErr)
    assertEquals("CAP_EXCEEDED", reqErr!!.reason)
    assertEquals("zero chiamate HTTP extra su rimozione fallita", 1, calls.get())
    assertNotNull("la riga Room deve restare presente", db.durable().caps().firstOrNull { it.id == SpendCapCoordinator.SPEND_CAP_ID })

    // 2. Doppio fallimento su rimozione: Room removeCap riesce, DataStore fallisce E anche il rollback Room fallisce!
    //    Deve sollevare SpendCapSyncFailure, restare fail-closed in-process E ripristinare il tetto 1/1 al riavvio!
    failDsWrite = true
    failRoomConfigure = true
    try {
      spendCap.setDailyRequestCap(null)
      fail("il doppio fallimento deve sollevare SpendCapSyncFailure")
    } catch (e: SpendCapSyncFailure) {
      assertTrue(e.primaryError is IOException)
      assertTrue(e.rollbackError is SQLiteException)
      assertTrue(e.cause is IOException)
    }
    // Fail-closed nel processo corrente anche con Room ancora non scrivibile:
    try {
      budgets.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("dopo doppio errore")), maxOutputTokens = 40))
      }
      fail("dopo doppio errore il processo corrente deve restare fail-closed")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("CAP_EXCEEDED", e.reason)
    }
    assertEquals(1, calls.get())

    // Simula un RIAVVIO del processo quando il database torna scrivibile: DataStore ha ancora 1 sul disco,
    // quindi syncFromSettings ripristina la riga Room e blocca le nuove richieste nello stesso giorno!
    failDsWrite = false
    failRoomConfigure = false
    val budgetsRestart = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCapRestart = SpendCapCoordinator(settings, budgetsRestart, { db.durable() }, clock = { now })
    spendCapRestart.syncFromSettings()
    assertEquals("DataStore deve conservare 1 sul disco", 1, settings.current().spendCapDailyRequests)
    assertEquals(1L, db.durable().caps().firstOrNull { it.id == SpendCapCoordinator.SPEND_CAP_ID }?.requests)
    try {
      budgetsRestart.foreground(null) {
        provider().complete(ChatRequest("modello-esatto", listOf(Message.User("dopo riavvio")), maxOutputTokens = 40))
      }
      fail("al riavvio dopo rimozione fallita il tetto 1/1 deve restare attivo nello stesso giorno")
    } catch (e: ProviderAdmissionDenied) {
      assertEquals("CAP_EXCEEDED", e.reason)
    }
    assertEquals("zero chiamate HTTP extra anche dopo riavvio", 1, calls.get())

    // 3. Cancellazione del chiamante durante il commit Room: NonCancellable completa la coppia senza split.
    val commitEntered = CompletableDeferred<Unit>()
    val commitRelease = CompletableDeferred<Unit>()
    val cancelLedger = object : BudgetLedger(db) {
      override suspend fun configure(cap: BudgetCap) {
        super.configure(cap)
        if (cap.requests == 7L) {
          commitEntered.complete(Unit)
          commitRelease.await()
        }
      }
    }
    val budgetsCancel = RuntimeBudgetCoordinator(cancelLedger, db)
    val spendCapCancel = SpendCapCoordinator(settings, budgetsCancel, { db.durable() }, clock = { now })
    val cancelJob = launch(Dispatchers.IO) { spendCapCancel.setDailyRequestCap(7) }
    withTimeout(5_000L) { commitEntered.await() }
    cancelJob.cancel()
    delay(40)
    commitRelease.complete(Unit)
    cancelJob.join()
    assertEquals("DataStore e Room devono restare allineati dopo cancellazione post-commit", 7, settings.current().spendCapDailyRequests)
    assertEquals(7L, db.durable().caps().firstOrNull { it.id == SpendCapCoordinator.SPEND_CAP_ID }?.requests)
  }

  @Test
  fun timezoneChangeResetsObserveStatusLive() = runBlocking {
    val zone = AtomicReference(ZoneId.of("UTC"))
    // 23:30 UTC del 7 dicembre -> passando a UTC+1 diventano gia' le 00:30 dell'8 dicembre!
    val fixedNow = LocalDate.of(2026, 12, 7).atTime(23, 30).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
    val budgets = RuntimeBudgetCoordinator(BudgetLedger(db), db)
    val spendCap = SpendCapCoordinator(
      settings = settings,
      budgets = budgets,
      durableDao = { db.durable() },
      zoneProvider = { zone.get() },
      clock = { fixedNow },
      // Simula il timer di 30 minuti ancora in attesa: NON scatta mai da solo.
      rolloverDelay = { awaitCancellation() },
      appContext = context,
    )
    spendCap.setDailyRequestCap(1)
    // Tentativo delle 21:30 UTC (22:30 UTC+1): appartiene al 7 dicembre in entrambi i fusi,
    // quindi al passaggio a UTC+1 (00:30 dell'8 dicembre) deve sparire subito dai conteggi di oggi.
    db.durable().reserve(
      BudgetAttempt(
        "tz-1", "exec-tz", null, "interactive", "GROQ", "m", "chat", "GROQ/configured-account",
        false, fixedNow - 2 * 3_600_000L, 0, null, chargedRequests = 1, chargedTokens = 0, chargedMoney = null, state = "UNCAPPED_OBSERVED",
      ),
    )

    val gotBlocked = CompletableDeferred<Unit>()
    val gotReset = CompletableDeferred<Unit>()
    val collector = launch(Dispatchers.IO) {
      spendCap.observeStatus().collect { st ->
        if (st is SpendCapStatus.Blocked100) gotBlocked.complete(Unit)
        if (gotBlocked.isCompleted && st is SpendCapStatus.Ok && st.used == 0) gotReset.complete(Unit)
      }
    }
    try {
      withTimeout(3_000L) { gotBlocked.await() }
      zone.set(ZoneId.of("UTC+1"))
      context.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      withTimeout(3_000L) { gotReset.await() }
    } finally {
      collector.cancel()
    }
  }
}
