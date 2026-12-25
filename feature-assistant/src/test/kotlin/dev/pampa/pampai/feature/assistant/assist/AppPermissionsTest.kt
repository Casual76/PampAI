package dev.pampa.pampai.feature.assistant.assist

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.Allowed
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.Denied
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState.NotAsked
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.AssistHistoryDao
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * «App che usano PampAI» ha una scelta sola per permesso. I permessi gia' dati non cambiano: la pagina legge il registro vero
 * (le `SharedPreferences` dell'app) e scrive solo quando si tocca un tasto. L'ospite e' quello vero e le azioni della pagina
 * si raccolgono a mano: MockK confonde `setAppConsent`, `setBlocked` e `setNeedConsent`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h4000dp-xhdpi")
class AppPermissionsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context get() = ApplicationProvider.getApplicationContext<Context>()
  private val prefs get() = context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
  private val owner = ViewModelStore()
  private lateinit var host: AiAssistHost
  private lateinit var vm: AssistAppsViewModel

  @After fun tearDown() {
    owner.clear()
    prefs.edit().clear().commit()
  }

  /** Il registro vero, che si puo' tenere fermo a meta' di una scrittura o far fallire. Mai fermo il thread della pagina. */
  private class SlowStore(private val real: AiAssistConsentStore) : AiAssistConsentStore by real {
    @Volatile var gate: CountDownLatch? = null
    @Volatile var failOn: AiAssistConsentState? = null

    fun hold() { if (Looper.myLooper() != Looper.getMainLooper()) gate?.await(20, TimeUnit.SECONDS) }
    private fun writing(next: AiAssistConsentState) {
      hold()
      if (next == failOn) throw IllegalStateException("disco di prova pieno")
    }
    override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { writing(consent); real.setAppConsent(packageName, consent) }
    override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { writing(consent); real.setPageConsent(packageName, consent) }
    override fun setFileConsent(packageName: String, consent: AiAssistConsentState) { writing(consent); real.setFileConsent(packageName, consent) }
    override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) { writing(consent); real.setNeedConsent(packageName, need, consent) }
  }
  private lateinit var slow: SlowStore
  private val writes = AssistPermissionWrites()
  private val restoration = StateRestorationTester(rule)

  private fun open(vararg stored: Pair<String, String?>, pkg: String = PKG, held: Boolean = false, running: String? = null) {
    prefs.edit().clear().apply { stored.forEach { (key, value) -> if (value != null) putString(key, value) } }.commit()
    // Senza una scelta salvata la pagina mostra solo le app installate.
    shadowOf(context.packageManager).installPackage(PackageInfo().apply {
      packageName = pkg
      applicationInfo = ApplicationInfo().apply { packageName = pkg }
    })
    val dao = mockk<AssistHistoryDao>(relaxed = true)
    every { dao.observeAppCounts() } returns flowOf(emptyList())
    val history = AssistHistoryStore(dagger.Lazy { dao })
    slow = SlowStore(SharedPreferencesAiAssistConsentStore(context, PampaiAssistHosting.CONSENTS))
    host = if (held) AiAssistHost(executor = { _, _ -> }, consents = slow, policy = AiAssistPolicy(devBuild = true),
        parts = listOf(mockk<AiAssistCorrectHost>(relaxed = true)))
      else PampaiAssistHosting.build(context = context, executor = { _, _ -> }, history = history, ready = { ReadyState(true) }, devBuild = true)
    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.observeBlockedApps() } returns MutableStateFlow(emptySet())
    every { memory.observeVaultProblem() } returns MutableStateFlow(null)
    // Niente trascrizioni ne' foto in corso: la revoca non ha altro da pulire.
    val hosting = mockk<PampaiAssistHosting> {
      every { this@mockk.host } returns this@AppPermissionsTest.host
      every { transcriptionParts } returns null
      every { photos } returns null
    }
    val real = AssistRevocationCoordinator(hosting, history, memory, mockk(relaxed = true), mockk(relaxed = true))
    val revocations = if (running == null) real else spyk(real) {
      coEvery { warning(any()) } coAnswers { withContext(Dispatchers.IO) { slow.hold() }; running }
      coEvery { photoWarning(any()) } coAnswers { withContext(Dispatchers.IO) { slow.hold() }; running }
    }
    vm = AssistAppsViewModel(context, { host }, history, memory, revocations, PampaiVariant(testBuild = false), writes = writes, io = Dispatchers.Main)
    owner.put("app", vm)
    restoration.setContent {
      PampaiTheme(EngineSettings()) { SessionModalRoot(1L) { AssistAppsRoute(onBack = {}, initialExpanded = pkg, viewModel = vm) } }
    }
    waitFor { shown("assist-app", pkg) != null }
  }

  private fun settle() = repeat(2) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }
  private fun waitFor(condition: () -> Boolean) = rule.waitUntil(10_000) { settle(); condition() }

  private fun isSelected(tag: String): Boolean? = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().singleOrNull()
    ?.config?.getOrNull(SemanticsProperties.Selected)

  /** Il tasto acceso di una scelta, o null se la scelta non c'e' o non ne ha acceso esattamente uno. */
  private fun shown(choice: String, pkg: String = PKG): AiAssistConsentState? =
    mapOf("allow" to Allowed, "ask" to NotAsked, "deny" to Denied).filterKeys { isSelected("$choice-$it-$pkg") == true }.values.singleOrNull()

  /** Come il registro legge ogni valore salvato: un valore che non conosce vale «da chiedere», mai un sì. */
  private val meanings = linkedMapOf(null to NotAsked, "not_asked" to NotAsked, "allowed" to Allowed, "denied" to Denied, "boh" to NotAsked)

  /** Tutte le combinazioni di app × pagina, file e correzione: il tasto giusto si accende e il registro resta identico. */
  @Test fun everySavedCombinationShowsItsButtonAndChangesNothing() {
    open()
    for ((app, appMeans) in meanings) for ((need, needMeans) in meanings) {
      val stored = mapOf("app:$PKG" to app, "page:$PKG" to need, "file:$PKG" to need, "need:correct:$PKG" to need).filterValues { it != null }
      prefs.edit().clear().apply { stored.forEach { (key, value) -> putString(key, value) } }.commit()
      vm.refresh()
      waitFor { shown("assist-app") == appMeans && shown("assist-app-page") == needMeans }
      val where = "app=$app, resto=$need"
      assertEquals(where, needMeans, shown("assist-app-file"))
      assertEquals("$where: il registro non cambia", stored, prefs.all)
      // Che cosa puo' fare davvero l'app, letto dall'ospite: la pagina non lo tocca.
      assertEquals(where, appMeans, host.consents.appConsent(PKG))
      assertEquals(where, needMeans, host.consents.pageConsent(PKG))
    }
  }

  /** Ogni passaggio scrive quello che scrivevano i due interruttori: acceso, spento, bloccata. Il resto non si muove. */
  @Test fun everyTapWritesWhatTheOldSwitchesWrote() {
    open()
    val ids = mapOf("allow" to "allowed", "ask" to "not_asked", "deny" to "denied")
    for (from in ids.values) for ((button, expected) in ids) {
      prefs.edit().clear().putString("app:$PKG", from).putString("page:$PKG", "allowed").putString("file:$PKG", "denied").commit()
      vm.refresh()
      waitFor { shown("assist-app") == meanings[from] }
      rule.onNodeWithTag("assist-app-$button-$PKG").performScrollTo().performClick()
      waitFor { prefs.getString("app:$PKG", null) == expected && shown("assist-app") == meanings[expected] }
      assertEquals("$from → $expected: la pagina resta com'era", "allowed", prefs.getString("page:$PKG", null))
      assertEquals("denied", prefs.getString("file:$PKG", null))
      assertEquals(null, vm.actionError.value)
    }
  }

  // ---- Tocchi veloci: vince sempre l'ultimo

  private val stored = mapOf("allow" to "allowed", "ask" to "not_asked", "deny" to "denied")

  /** Che cosa resta nel registro: [expected] fermo da un po' e niente ancora da scrivere, o quello che c'e' dopo 3 secondi. */
  private fun finallyStored(key: String, expected: String): String? {
    val end = System.nanoTime() + 3_000_000_000
    var since = System.nanoTime()
    while (System.nanoTime() < end) {
      settle()
      val still = prefs.getString(key, null) == expected && AssistPermission.entries.all { writes.asked(key.substringAfterLast(':'), it) == null }
      if (!still) since = System.nanoTime() else if (System.nanoTime() - since > 60_000_000) break
      Thread.sleep(2)
    }
    return prefs.getString(key, null)
  }

  /** Tutte le coppie e le terne di tocchi, da ogni partenza, mentre il registro sta ancora scrivendo il primo. */
  private fun lastTapWins(tag: String, key: String, pkg: String = PKG) {
    open(pkg = pkg, held = true)
    val buttons = stored.keys.toList()
    val pairs = buttons.flatMap { a -> buttons.map { b -> listOf(a, b) } }
    val taps = pairs + pairs.flatMap { pair -> buttons.map { pair + it } }
    for (from in stored.values) for (sequence in taps) {
      val where = "$tag da $from: $sequence"
      prefs.edit().clear().putString("app:$pkg", "allowed").putString("$key$pkg", from).commit()
      vm.refresh()
      waitFor { shown(tag, pkg) == meanings[from] }
      slow.gate = CountDownLatch(1)
      sequence.forEach { rule.onNodeWithTag("$tag-$it-$pkg").performClick() }
      slow.gate?.countDown()
      val last = stored.getValue(sequence.last())
      assertEquals(where, last, finallyStored("$key$pkg", last))
      runCatching { rule.waitUntil(3_000) { settle(); shown(tag, pkg) == meanings[last] } }
      assertEquals("$where: si vede quello che c'e'", meanings[last], shown(tag, pkg))
      assertEquals(where, null, vm.actionError.value)
    }
  }

  @Test fun lastTapWinsForTheApp() = lastTapWins("assist-app", "app:")
  @Test fun lastTapWinsForThePage() = lastTapWins("assist-app-page", "page:")
  @Test fun lastTapWinsForTheFiles() = lastTapWins("assist-app-file", "file:")
  @Test fun lastTapWinsForTheCorrections() = lastTapWins("assist-app-correct", "need:correct:")
  @Test fun lastTapWinsForThePhotos() = lastTapWins("assist-app-image-edit", "need:image_edit:", GALLERY)

  /** Il caso segnalato, anche girando il telefono o uscendo dalla pagina fra un tocco e la scrittura. */
  private fun denyAfterAllow(between: () -> Unit) {
    open("app:$PKG" to "denied", held = true)
    slow.gate = CountDownLatch(1)
    rule.onNodeWithTag("assist-app-allow-$PKG").performClick()
    rule.onNodeWithTag("assist-app-deny-$PKG").performClick()
    between()
    slow.gate?.countDown()
    assertEquals("la persona ha toccato «Nega» per ultimo", "denied", finallyStored("app:$PKG", "denied"))
  }
  @Test fun denyWinsAfterRotation() = denyAfterAllow { restoration.emulateSavedInstanceStateRestore(); settle() }
  @Test fun denyWinsAfterLeaving() = denyAfterAllow { rule.runOnUiThread { owner.clear() } }

  /** «Nega» non si scrive: si vede il permesso che c'e' ancora, con l'errore, e si puo' ritoccare. */
  @Test fun failedWriteShowsTheTruth() {
    open("app:$PKG" to "allowed", held = true)
    slow.failOn = Denied
    slow.gate = CountDownLatch(1)
    rule.onNodeWithTag("assist-app-ask-$PKG").performClick()
    rule.onNodeWithTag("assist-app-deny-$PKG").performClick()
    slow.gate?.countDown()
    waitFor { vm.actionError.value != null }
    settle()
    assertEquals(meanings[prefs.getString("app:$PKG", null)], shown("assist-app"))
    slow.failOn = null
    rule.onNodeWithTag("assist-app-deny-$PKG").performClick()
    waitFor { prefs.getString("app:$PKG", null) == "denied" && shown("assist-app") == Denied }
  }

  /** La domanda «Togliere il permesso?» e i tocchi: «Annulla» lascia com'era, e il tocco dopo vale; «Togli» toglie. */
  @Test fun openQuestionFollowsTheLastTap() {
    open("app:$PKG" to "allowed", held = true, running = "La revoca annulla 1 trascrizione in corso.")
    rule.onNodeWithTag("assist-app-deny-$PKG").performClick()
    waitFor { vm.permissionConfirm.value != null }
    assertEquals("prima del sì non cambia niente", "allowed", prefs.getString("app:$PKG", null))
    rule.onNodeWithText("Annulla").performClick()
    settle()
    assertEquals("allowed", prefs.getString("app:$PKG", null))
    rule.onNodeWithTag("assist-app-deny-$PKG").performClick()
    waitFor { vm.permissionConfirm.value != null }
    // Il telefono si gira: la domanda c'e' ancora.
    restoration.emulateSavedInstanceStateRestore()
    settle()
    rule.onNodeWithText("Togli permesso").performClick()
    waitFor { prefs.getString("app:$PKG", null) == "denied" && shown("assist-app") == Denied }
    assertEquals(null, vm.permissionConfirm.value)
  }

  /** Due «Nega» veloci su permessi diversi, tutti e due con del lavoro in corso: due domande, nessuna persa. */
  @Test fun twoQuestionsAreAskedOneAfterTheOther() {
    open("app:$GALLERY" to "allowed", "need:image_edit:$GALLERY" to "allowed", pkg = GALLERY, held = true, running = "La revoca annulla il lavoro in corso.")
    slow.gate = CountDownLatch(1)
    rule.onNodeWithTag("assist-app-deny-$GALLERY").performClick()
    rule.onNodeWithTag("assist-app-image-edit-deny-$GALLERY").performClick()
    slow.gate?.countDown()
    waitFor { vm.permissionConfirm.value != null }
    repeat(3) { Thread.sleep(20); settle() }
    assertEquals(AssistPermission.APP, vm.permissionConfirm.value?.permission)
    rule.runOnUiThread { vm.confirmPermission() }
    waitFor { prefs.getString("app:$GALLERY", null) == "denied" }
    assertEquals(AssistPermission.IMAGE_EDIT, vm.permissionConfirm.value?.permission)
    assertEquals("allowed", prefs.getString("need:image_edit:$GALLERY", null))
    rule.runOnUiThread { vm.confirmPermission() }
    waitFor { prefs.getString("need:image_edit:$GALLERY", null) == "denied" && vm.permissionConfirm.value == null }
  }

  /** Il permesso cambia da un'altra parte (il foglio del consenso, Aria) con la pagina aperta: si vede subito. */
  @Test fun outsideChangeShowsWhileOpen() {
    open("app:$PKG" to "allowed")
    prefs.edit().putString("app:$PKG", "denied").putString("page:$PKG", "allowed").commit()
    waitFor { shown("assist-app") == Denied && shown("assist-app-page") == Allowed }
    // E il prossimo tocco parte da li', non da quello che si vedeva prima.
    rule.onNodeWithTag("assist-app-allow-$PKG").performClick()
    waitFor { prefs.getString("app:$PKG", null) == "allowed" }
  }

  // ---- Quale azione parte, tasto per tasto

  private val calls = mutableListOf<String>()
  private fun screen(state: () -> AiAssistConsentState) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          AssistAppsScreen(
            apps = listOf(AssistAppItem(PKG, "App di prova", installed = true, appConsent = state())), onBack = {},
            onChoose = { _, permission, next -> calls += "$permission:$next" }, onSetMemoryProposalAllowed = { _, _ -> },
            onClearHistory = {}, onForgetMemories = {}, onForgetApp = {}, initialExpanded = PKG,
          )
        }
      }
    }
    settle()
  }

  @Test fun everyTapIsPassedOn() {
    var state by mutableStateOf(Allowed)
    screen { state }
    fun tap(from: AiAssistConsentState, button: String): List<String> {
      calls.clear()
      state = from
      settle()
      rule.onNodeWithTag("assist-app-$button-$PKG").performClick()
      settle()
      return calls.toList()
    }
    // Passano tutti, anche quello sul tasto acceso: se e' da ignorare lo decide chi sa qual e' l'ultima scelta.
    for (from in listOf(Allowed, NotAsked, Denied)) {
      assertEquals(listOf("APP:Allowed"), tap(from, "allow"))
      assertEquals(listOf("APP:NotAsked"), tap(from, "ask"))
      assertEquals(listOf("APP:Denied"), tap(from, "deny"))
    }
  }

  @Test fun oneChoiceOnlyAndEveryButtonExplained() {
    screen { NotAsked }
    rule.onNodeWithText("Può chiedere").assertDoesNotExist()
    rule.onNodeWithText("Blocca app").assertDoesNotExist()
    listOf("allow", "ask", "deny").forEach { button ->
      val described = rule.onNodeWithTag("assist-app-$button-$PKG").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
      assertTrue("$button si spiega: $described", described.orEmpty().joinToString().length > 20)
    }
  }

  @Test fun appsNotInstalledStayAtTheBottom() {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          AssistAppsScreen(
            apps = listOf(AssistAppItem("app.assente", "App assente", installed = false, appConsent = Allowed, historyCount = 3),
              AssistAppItem("app.presente", "App presente", installed = true)),
            onBack = {}, onChoose = { _, _, _ -> },
            onSetMemoryProposalAllowed = { _, _ -> }, onClearHistory = {}, onForgetMemories = {}, onForgetApp = {},
          )
        }
      }
    }
    settle()
    fun top(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    rule.onNodeWithText("Non installate", ignoreCase = true, useUnmergedTree = true).assertIsDisplayed()
    assertTrue(top("App presente") < top("App assente"))
  }

  private companion object {
    /** Pampa Notes: puo' mandare pagina, file e correzioni. */
    const val PKG = "dev.pampa.pampanotes"

    /** MyCloud Gallery: puo' chiedere di modificare le foto. */
    const val GALLERY = "dev.pampa.mycloudgallery"
  }
}
