package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.sqlite.SQLiteException
import android.os.Bundle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistTranscribeJobs
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.AssistAppHistoryCount
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.AssistHistoryEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.research.ResearchSources
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Prove giro 1 su veri `AssistAppsViewModel` e `FromAppsViewModel` (K6, K7, K9).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistViewModelsTest {

  class BgGate : AiAssistHostProvider() {
    override fun host(): AiAssistHost = current!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(AiAssistPolicy.MailPackage)
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String = "Pampa Mail"

    companion object {
      @Volatile var current: AiAssistHost? = null
    }
  }

  private companion object {
    const val WEATHER = "dev.pampa.fluidweather"
  }

  private open class InMemoryHistoryDao : AssistHistoryDao {
    protected val rows = MutableStateFlow<List<AssistHistoryEntity>>(emptyList())
    var observeAllCalls: Int = 0
      private set
    var observeAppCountsCalls: Int = 0
      private set

    override suspend fun upsert(entity: AssistHistoryEntity) {
      rows.update { list -> (list.filterNot { it.requestId == entity.requestId } + entity).sortedByDescending { it.atMillis } }
    }

    override suspend fun listAll(): List<AssistHistoryEntity> = rows.value

    override suspend fun listByApp(app: String): List<AssistHistoryEntity> = rows.value.filter { it.app == app }

    override suspend fun get(requestId: String): AssistHistoryEntity? = rows.value.firstOrNull { it.requestId == requestId }

    // F12.pampai.6a: le letture dell'indice di ricerca.
    override suspend fun requestIds(): List<String> = rows.value.map { it.requestId }

    override suspend fun count(): Int = rows.value.size

    override suspend fun latestAppName(app: String): String? = rows.value.filter { it.app == app }.maxByOrNull { it.atMillis }?.appName

    override fun observeAll(): Flow<List<AssistHistoryEntity>> {
      observeAllCalls++
      return rows
    }

    override fun observeAppCounts(): Flow<List<AssistAppHistoryCount>> {
      observeAppCountsCalls++
      return rows.map { list ->
        list.groupBy { it.app }.map { (app, entries) ->
          AssistAppHistoryCount(app = app, count = entries.size, appName = entries.maxOfOrNull { it.appName })
        }
      }
    }

    override suspend fun deleteById(requestId: String) {
      rows.update { list -> list.filterNot { it.requestId == requestId } }
    }

    override suspend fun deleteByApp(app: String) {
      rows.update { list -> list.filterNot { it.app == app } }
    }

    override suspend fun deleteAll() {
      rows.value = emptyList()
    }
  }

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val variant = PampaiVariant(testBuild = true)

  @Before fun setup() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE).edit().clear().commit()
  }

  @After fun tearDown() {
    BgGate.current = null
    Dispatchers.resetMain()
  }

  private fun buildHost(history: AssistHistoryStore): AiAssistHost = PampaiAssistHosting.build(
    context = context,
    executor = { _, _ -> },
    history = history,
    ready = { ReadyState(true) },
    devBuild = true,
  )

  private fun buildRevocations(
    host: AiAssistHost,
    history: AssistHistoryStore,
    memory: MemoryRepository,
  ): AssistRevocationCoordinator {
    val hosting = mockk<PampaiAssistHosting> { every { this@mockk.host } returns host }
    val sources = mockk<ResearchSources>(relaxed = true)
    return AssistRevocationCoordinator(hosting, history, memory, sources, mockk<dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository>(relaxed = true))
  }

  // ── K6 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun viewModelsExposeActionErrorWithoutCrash() = runBlocking {
    val mailPkg = AiAssistPolicy.MailPackage
    val failingDao = object : InMemoryHistoryDao() {
      override suspend fun deleteByApp(app: String) {
        throw SQLiteException("disk full")
      }
      override suspend fun deleteById(requestId: String) {
        throw SQLiteException("disk full")
      }
    }
    val history = AssistHistoryStore(dagger.Lazy { failingDao })
    val host = buildHost(history)
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    val revocations = buildRevocations(host, history, memory)

    val store = ViewModelStore()
    try {
      val appsVm = AssistAppsViewModel(context, { host }, history, memory, revocations, variant)
      val fromVm = FromAppsViewModel(context, { host }, history, revocations)
      store.put("apps", appsVm)
      store.put("from", fromVm)

      // 1. AssistAppsViewModel.forgetApp con DAO che lancia SQLiteException: mai crash, ricordi rimossi e actionError visibile!
      appsVm.forgetApp(mailPkg)
      val appsErr = withTimeout(3_000L) { appsVm.actionError.filterNotNull().first() }
      assertNotNull(appsErr)
      coVerify(atLeast = 1) { memory.forgetFromApp(mailPkg) }
      coVerify(atLeast = 1) { memory.setAppBlocked(mailPkg, false) }

      // 2. FromAppsViewModel.deleteEntry con DAO che lancia SQLiteException: mai crash e actionError visibile!
      fromVm.deleteEntry("req-1")
      val fromErr = withTimeout(3_000L) { fromVm.actionError.filterNotNull().first() }
      assertNotNull(fromErr)
    } finally {
      store.clear()
    }
  }

  /** Senza la revisione della trascrizione: un sì aspetta gli archivi. [beforeNeed] scatta una volta, a scelta iniziata. */
  private class UnsavedStore(private val real: AiAssistConsentStore = InMemoryAiAssistConsentStore()) : AiAssistConsentStore by real {
    @Volatile var beforeNeed: (() -> Unit)? = null

    override fun supportsNeed(need: String): Boolean {
      beforeNeed?.let { hook -> beforeNeed = null; hook() }
      return real.supportsNeed(need)
    }
  }

  /**
   * R39 · Il sì non salvato si dice con parole comprensibili, e il permesso mostrato resta quello vero. L'ospite e' quello
   * vero: MockK non distingue i due `setAppConsent` della R39, che nella JVM hanno lo stesso nome e gli stessi parametri.
   */
  @Test
  fun unsavedConsentIsExplained() = runBlocking {
    val mailPkg = AiAssistPolicy.MailPackage
    val history = AssistHistoryStore(dagger.Lazy { InMemoryHistoryDao() })
    val consents = UnsavedStore()
    val host = AiAssistHost(
      { _, _ -> }, consents,
      results = AiAssistResultRegistry("${context.packageName}.ai.result", context.cacheDir.resolve("esiti-vm"), uidOf = { 71 }),
      parts = listOf(
        AiAssistTranscriptionHost(InMemoryAiAssistTranscribeJobs(), mockk(relaxed = true), mockk(relaxed = true),
          mockk(relaxed = true), clock = System::currentTimeMillis).deferUntil { false },
      ),
    )
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    val store = ViewModelStore()
    try {
      val vm = AssistAppsViewModel(context, { host }, history, memory, buildRevocations(host, history, memory), variant)
      store.put("apps-r39", vm)
      vm.choose(mailPkg, AssistPermission.APP, AiAssistConsentState.Allowed)
      assertEquals("PampAI sta ancora aprendo i suoi archivi. Il permesso non è cambiato. Riprova tra poco.",
        withTimeout(3_000L) { vm.actionError.filterNotNull().first() })
      assertEquals(AiAssistConsentState.NotAsked, consents.appConsent(mailPkg))
      vm.clearActionError()
      consents.beforeNeed = { host.setAppConsent(mailPkg, AiAssistConsentState.Denied) }
      vm.choose(mailPkg, AssistPermission.CORRECT, AiAssistConsentState.Allowed)
      assertEquals("Il permesso è cambiato nel frattempo. Controllalo e riprova.",
        withTimeout(3_000L) { vm.actionError.filterNotNull().first() })
      assertEquals(AiAssistConsentState.NotAsked, consents.needConsent(mailPkg, AiAssistError.NeedsCorrect))
    } finally {
      store.clear()
    }
  }

  // ── K7 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun unblockAppReturnsToNotAskedBlocksBackground() = runBlocking {
    val mailPkg = AiAssistPolicy.MailPackage
    val history = AssistHistoryStore(dagger.Lazy { InMemoryHistoryDao() })
    val host = buildHost(history)
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    val revocations = buildRevocations(host, history, memory)

    val store = ViewModelStore()
    try {
      val vm = AssistAppsViewModel(context, { host }, history, memory, revocations, variant)
      store.put("apps-k7", vm)

      vm.choose(mailPkg, AssistPermission.APP, AiAssistConsentState.Denied)
      withTimeout(3_000) {
        while (host.consents.appConsent(mailPkg) != AiAssistConsentState.Denied) kotlinx.coroutines.delay(5)
      }
      assertEquals(AiAssistConsentState.Denied, host.consents.appConsent(mailPkg))

      // «Chiedi» dopo «Nega» deve riportare a NotAsked, MAI ad Allowed.
      vm.choose(mailPkg, AssistPermission.APP, AiAssistConsentState.NotAsked)
      withTimeout(3_000) {
        while (host.consents.appConsent(mailPkg) != AiAssistConsentState.NotAsked) kotlinx.coroutines.delay(5)
      }
      assertEquals(AiAssistConsentState.NotAsked, host.consents.appConsent(mailPkg))

      // Una domanda Background dopo lo sblocco deve restare rifiutata (consent_required).
      BgGate.current = host
      val info = ProviderInfo().apply {
        authority = "${context.packageName}.ai.assist.k7"
        name = BgGate::class.java.name
        packageName = context.packageName
        exported = true
      }
      val provider = Robolectric.buildContentProvider(BgGate::class.java).create(info).get()
      val json = """{"protocol":3,"task":{"kind":"answer","text":"riepilogo"},"tools":"none","lang":"it","origin":"background","timeoutMillis":15000}"""
      val out = provider.call("assist_ask", null, Bundle().apply { putString("json", json) })
      val parsed = Json.parseToJsonElement(out.getString("json")!!).jsonObject
      assertEquals(AiAssistError.ConsentRequired, parsed["error"]?.jsonPrimitive?.content)
    } finally {
      store.clear()
    }
  }

  /** Uscita 2.0.0 · L'elenco dell'engine nomina anche app che non ci sono: compaiono solo le installate e quelle con una scelta. */
  @Test
  fun appsNeverInstalledAreNotListed() = runBlocking {
    val history = AssistHistoryStore(dagger.Lazy { InMemoryHistoryDao() })
    val host = buildHost(history)
    val memory = mockk<MemoryRepository>(relaxed = true)
    val blocked = MutableStateFlow<Set<String>>(emptySet())
    every { memory.observeBlockedApps() } returns blocked
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    shadowOf(context.packageManager).installPackage(
      PackageInfo().apply {
        packageName = WEATHER
        applicationInfo = ApplicationInfo().apply { packageName = WEATHER }
      },
    )
    val store = ViewModelStore()
    try {
      val vm = AssistAppsViewModel(context, { host }, history, memory, buildRevocations(host, history, memory), variant)
      store.put("apps-uscita", vm)
      val listed = withTimeout(3_000L) { vm.apps.first { it.isNotEmpty() } }
      assertEquals(listOf(WEATHER to true), listed.map { it.packageName to it.installed })

      // Una scelta gia' fatta non si nasconde, anche se l'app non c'e' (piu').
      blocked.value = setOf(AiAssistPolicy.MailPackage)
      val withChoice = withTimeout(3_000L) { vm.apps.first { it.size == 2 } }
      assertFalse(withChoice.first { it.packageName == AiAssistPolicy.MailPackage }.installed)
    } finally {
      store.clear()
    }
  }

  // ── K9 ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun assistAppsReactsToExternalPrefsAndVaultError() = runBlocking {
    val mailPkg = AiAssistPolicy.MailPackage
    val dao = InMemoryHistoryDao()
    val rawHistory = AssistHistoryStore(dagger.Lazy { dao })
    rawHistory.record(
      AiAssistHistoryEntry(
        requestId = "k9-1", app = mailPkg, appName = "Pampa Mail", atMillis = 1_000L,
        kind = "answer", style = null, question = "Domanda", inputChars = 7, pageTitle = null,
        answer = "Risposta", receipts = emptyList(), outcome = AiAssistHistoryEntry.OutcomeDone,
      ),
    )
    rawHistory.flush()

    val host = buildHost(rawHistory)
    val vaultProblemFlow = MutableStateFlow<MemoryVaultProblem?>(null)
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns vaultProblemFlow
    val revocations = buildRevocations(host, rawHistory, memory)

    val store = ViewModelStore()
    try {
      val vm = AssistAppsViewModel(context, { host }, rawHistory, memory, revocations, variant)
      store.put("apps-k9", vm)

      val initial = withTimeout(3_000L) {
        vm.apps.first { list -> list.any { it.packageName == mailPkg && it.historyCount == 1 } }
      }
      val mailBefore = initial.first { it.packageName == mailPkg }
      assertEquals(AiAssistConsentState.NotAsked, mailBefore.appConsent)
      assertTrue(mailBefore.memoryAvailable)

      // 1. Cambio esterno su SharedPreferences (come farebbe AssistGateActivity): StateFlow si aggiorna subito!
      context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
        .edit()
        .putString("app:$mailPkg", "allowed")
        .commit()

      val afterConsent = withTimeout(3_000L) {
        vm.apps.first { list -> list.any { it.packageName == mailPkg && it.appConsent == AiAssistConsentState.Allowed } }
      }
      assertEquals(AiAssistConsentState.Allowed, afterConsent.first { it.packageName == mailPkg }.appConsent)

      // 2. Cassaforte Unreadable -> memoryAvailable = false e toggle memoria disabilitato!
      vaultProblemFlow.value = MemoryVaultProblem("Cassaforte illeggibile", "IOException")
      val afterVaultErr = withTimeout(3_000L) {
        vm.apps.first { list -> list.any { it.packageName == mailPkg && !it.memoryAvailable } }
      }
      val mailUnreadable = afterVaultErr.first { it.packageName == mailPkg }
      assertFalse(mailUnreadable.memoryAvailable)
      assertFalse(mailUnreadable.memoryProposalAllowed)

      // 3. AssistAppsViewModel usa la query aggregata observeAppCounts() e non carica mai tutti i testi con observeAll().
      assertEquals(0, dao.observeAllCalls)
      assertTrue(dao.observeAppCountsCalls >= 1)
    } finally {
      store.clear()
    }
  }
}
