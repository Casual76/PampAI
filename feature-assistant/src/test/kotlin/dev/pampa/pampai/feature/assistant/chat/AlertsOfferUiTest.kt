package dev.pampa.pampai.feature.assistant.chat

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.os.Looper
import android.provider.Settings
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** F12.pampai.6d · «Vuoi che ti avvisi quando ho finito?» sulla pagina vera della chat. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class AlertsOfferUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val app: Application get() = ApplicationProvider.getApplicationContext()
  private val permission = Manifest.permission.POST_NOTIFICATIONS

  /** Il dialogo di Android finto: [reply] dice cosa succede mentre è aperto, e torna il sì o il no. */
  private var asked = 0
  private var reply: () -> Boolean = { false }
  private var openDialog = 0
  private var answerNow = true
  private val registry: ActivityResultRegistry = object : ActivityResultRegistry() {
    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
      asked++
      openDialog = requestCode
      if (answerNow) answerDialog()
    }
  }

  private fun answerDialog() {
    registry.dispatchResult(openDialog, mapOf(permission to reply()))
  }

  /** Android «ricorda» un rifiuto e può ancora mostrare il dialogo. */
  private fun remembersRefusal(value: Boolean) = shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, value)

  private fun tick(count: Int = 1) = repeat(count) {
    Snapshot.sendApplyNotifications()
    rule.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun history(turns: Int, long: Boolean = false): List<Message> = (0 until turns).flatMap { i ->
    val q = 100L + i * 2
    val text = if (long) (1..12).joinToString("\n\n") { "Paragrafo $it della risposta $i, abbastanza lungo da andare a capo nella colonna." } else "Risposta $i."
    listOf(ChatVmFixture.question(q, "Domanda $i").copy(parentId = if (i == 0) null else q - 1), ChatVmFixture.answer(q + 1, q, text))
  }

  private fun fixture(messages: List<Message> = history(1), id: Long? = 1L, settings: PampaiSettings = PampaiSettings()) =
    ChatVmFixture(app, conversationId = id, pampai = settings, verifiedForLayout = true).also { it.messages.value = messages }

  private fun mount(f: ChatVmFixture, fontScale: Float = 1f, setContent: (@Composable () -> Unit) -> Unit = { rule.setContent(it) }) {
    rule.mainClock.autoAdvance = false
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
    setContent {
      CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides owner,
        LocalDensity provides Density(LocalDensity.current.density, fontScale),
      ) {
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
          SessionModalRoot(1L) {
            ChatRoute(0.dp, rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
          }
        }
      }
    }
    tick(40)
  }

  /** Home, di serie con una risposta in corso, e ritorno. Chi decide che è un'uscita è `MainActivity` (`LeavingAppTest`). */
  private fun leaveAndReturn(f: ChatVmFixture, frames: Int = 60, answering: Boolean = true, away: () -> Unit = {}) {
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    runBlocking { f.alerts.left(answering) }
    away()
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    tick(frames)
  }

  private fun shows(f: ChatVmFixture) = f.pampaiSettings.value.alertsOffers

  /** Trascina la pagina: in su per scendere verso il fondo. */
  private fun drag(distance: Float) {
    val slop = ViewConfiguration.get(rule.activity).scaledTouchSlop.toFloat() * if (distance < 0) -1 else 1
    rule.onNodeWithTag(CHAT_PAGE_TAG, useUnmergedTree = true).performTouchInput {
      down(Offset(center.x, height * if (distance > 0) 0.3f else 0.7f))
      repeat(6) { moveBy(Offset(0f, (distance + slop) / 6)); advanceEventTime(20) }
      up()
    }
    tick(60)
  }

  private fun rows() = rule.onAllNodesWithTag(ALERTS_ROW_TAG, useUnmergedTree = true).fetchSemanticsNodes().size
  private fun rowBounds() = rule.onNodeWithTag(ALERTS_ROW_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun fieldBounds() = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun tap(label: String) {
    rule.onNodeWithText(label).performClick()
    tick(20)
  }

  private fun picture(name: String) {
    System.getenv("SCREENSHOT_DIR")?.let { rule.onRoot().captureRoboImage(File(it, name).absolutePath) }
  }

  @Test fun rowAfterReturnWithFinishedReply() {
    val f = fixture()
    mount(f)
    assertEquals(0, rows())
    leaveAndReturn(f)
    rule.onNodeWithText("Vuoi che ti avvisi quando ho finito?").assertIsDisplayed()
    rule.onNodeWithText("Sì, avvisami").assertIsDisplayed()
    rule.onNodeWithText("No").assertIsDisplayed()
    assertTrue("sopra il campo", rowBounds().bottom <= fieldBounds().top)
    assertEquals(1, f.pampaiSettings.value.alertsOffers)
    picture("avvisi-telefono.png")
  }

  @Test fun rowWhileStillAnswering() {
    val f = fixture(listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, "Sto", status = MessageStatus.STREAMING)))
    f.runtimeState.value = AssistantState.Answering("Domanda di prova", "Sto scrivendo.", ProviderId.GROQ)
    mount(f)
    leaveAndReturn(f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
  }

  @Test fun rowUnderFirstLiveQuestion() {
    val f = fixture(emptyList(), id = null)
    f.runtimeState.value = AssistantState.Answering("Prima domanda", "Sto scrivendo.", ProviderId.GROQ)
    mount(f)
    leaveAndReturn(f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
  }

  @Test fun emptyPageShowsItAboveRecents() {
    val chats = (1L..5L).map { ChatVmFixture.conversation(it).copy(title = "Prova $it", updatedAtMillis = it) }
    val f = ChatVmFixture(app, conversationId = null, verifiedForLayout = true) { repo ->
      every { repo.observeConversations() } returns MutableStateFlow(chats)
    }
    mount(f)
    leaveAndReturn(f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
    val recent = rule.onNodeWithText("Prova 5").fetchSemanticsNode().boundsInRoot
    assertTrue(rowBounds().bottom <= recent.top)
    picture("avvisi-pagina-nuova.png")
  }

  @Test fun allowedOrSwitchedOffShowsNothing() {
    val f = fixture(settings = PampaiSettings(replyNotifications = false))
    mount(f)
    leaveAndReturn(f)
    assertEquals("«Notifiche delle risposte» spenta", 0, rows())
    f.pampaiSettings.value = PampaiSettings()
    shadowOf(app).grantPermissions(permission)
    leaveAndReturn(f)
    assertEquals("permesso già dato", 0, rows())
  }

  @Test fun lockedScreenHidesItUntilUnlock() {
    val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
    val f = fixture()
    mount(f)
    try {
      leaveAndReturn(f) { keyguard.setKeyguardLocked(true) }
      assertEquals(0, rows())
      assertEquals("non vista, non contata", 0, f.pampaiSettings.value.alertsOffers)
    } finally { keyguard.setKeyguardLocked(false) }
    rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    tick(10)
    assertEquals(1, rows())
  }

  @Test fun noIsTheLastWord() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    tap(ALERTS_NO)
    assertEquals(0, rows())
    assertEquals(AlertsAnswer.No, f.pampaiSettings.value.alertsAnswer)
    leaveAndReturn(f)
    assertEquals(0, rows())
    assertEquals("nessun dialogo", 0, asked)
  }

  @Test fun yesAsksAndroidAndRowGoes() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { shadowOf(app).grantPermissions(permission); true }
    tap(ALERTS_YES)
    // Chiuso il dialogo, l'Activity torna davanti.
    rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    tick(5)
    assertEquals(1, asked)
    assertEquals(0, rows())
    assertNull(f.pampaiSettings.value.alertsAnswer)
    verify(atLeast = 1) { f.runtime.alertsTurnedOn() }
  }

  @Test fun androidRefusalIsNeverAskedAgain() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { remembersRefusal(true); false }
    tap(ALERTS_YES)
    assertEquals(0, rows())
    assertEquals(AlertsAnswer.Denied, f.pampaiSettings.value.alertsAnswer)
    assertNull("le impostazioni non si aprono da sole", shadowOf(app).nextStartedActivity)
    leaveAndReturn(f)
    assertEquals(0, rows())
    assertEquals(1, asked)
  }

  /** Il secondo rifiuto: Android lo ricordava già, e da qui non mostra più il dialogo. */
  @Test fun secondRefusalIsRefusalToo() {
    remembersRefusal(true)
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { remembersRefusal(false); false }
    tap(ALERTS_YES)
    assertEquals(AlertsAnswer.Denied, f.pampaiSettings.value.alertsAnswer)
    assertNull(shadowOf(app).nextStartedActivity)
  }

  /** R2 · Già negate per sempre altrove: Android risponde no senza mostrare niente, presto o tardi. «Sì» apre qualcosa. */
  @Test fun silentRefusalAlwaysOpensSettings() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    listOf(700L, 3_000L, 0L).forEach { delay ->
      reply = { ShadowSystemClock.advanceBy(Duration.ofMillis(delay)); false }
      tap(ALERTS_YES)
      val opened = shadowOf(app).nextStartedActivity
      assertEquals("dopo $delay ms", Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened?.action)
      assertEquals(app.packageName, opened.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }
    assertNull("nessun rifiuto salvato", f.pampaiSettings.value.alertsAnswer)
    assertEquals(1, rows())
  }

  /** R3 · Un dialogo chiuso con Indietro non è un no, nemmeno se Android ricorda un rifiuto di prima. */
  @Test fun closedDialogIsNeverNo() {
    remembersRefusal(true)
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); false }
    tap(ALERTS_YES)
    assertNull(f.pampaiSettings.value.alertsAnswer)
    assertEquals(1, rows())
    assertNull("il dialogo si è visto: niente impostazioni", shadowOf(app).nextStartedActivity)
  }

  /** Lo schermo ruota con il dialogo aperto e la pagina si ricrea: il rifiuto si riconosce ancora. */
  @Test fun rotationUnderDialogKeepsRefusal() {
    remembersRefusal(true)
    answerNow = false
    val f = fixture()
    val tester = StateRestorationTester(rule)
    var pages = 0
    mount(f, setContent = { page -> tester.setContent { remember { pages++ }; page() } })
    leaveAndReturn(f)
    tap(ALERTS_YES)
    // Con l'orologio fermo la pagina non si ricrea.
    rule.mainClock.autoAdvance = true
    tester.emulateSavedInstanceStateRestore()
    rule.mainClock.autoAdvance = false
    tick(20)
    assertEquals("la pagina è un'altra", 2, pages)
    reply = { remembersRefusal(false); false }
    answerDialog()
    tick(20)
    assertEquals(AlertsAnswer.Denied, f.pampaiSettings.value.alertsAnswer)
  }

  /** Le impostazioni aperte da «Sì» sono un foglio di PampAI: andarci non è un'uscita, e non consuma la seconda volta. */
  @Test fun settingsTripIsNotLeaving() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    tap(ALERTS_YES)
    val opened = shadowOf(rule.activity).nextStartedActivityForResult
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.intent.action)
    assertTrue(opened.requestCode >= 0)
  }

  /** La chat si chiude appena dopo il tocco: la scelta si salva lo stesso. */
  @Test fun noSurvivesClosingChat() {
    val f = fixture()
    val written = CompletableDeferred<Unit>()
    var saved = false
    coEvery { f.pampaiStore.setAlertsAnswer(any()) } coAnswers { written.await(); saved = true }
    mount(f)
    f.vm.answerAlerts(AlertsAnswer.No)
    f.vm.viewModelScope.cancel()
    written.complete(Unit)
    tick(5)
    assertTrue(saved)
  }

  @Test @Config(sdk = [31]) fun beforeAndroid13GoesToSettings() {
    val f = fixture()
    mount(f)
    shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
    leaveAndReturn(f)
    tap(ALERTS_YES)
    assertEquals(0, asked)
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity.action)
    leaveAndReturn(f) { shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true) }
    assertEquals("accese in Android: la riga sparisce", 0, rows())
  }

  /** Ignorarla non è un no: finisce alla prossima uscita, e torna una volta sola se Aria stava rispondendo. */
  @Test fun ignoredRowComesBackOnce() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    assertEquals(1, rows())
    repeat(3) {
      leaveAndReturn(f, answering = false)
      assertEquals("uscita senza risposte in corso", 0, rows())
    }
    leaveAndReturn(f)
    assertEquals("un'altra volta", 1, rows())
    assertEquals(2, shows(f))
    leaveAndReturn(f)
    assertEquals("poi basta", 0, rows())
    assertNull(f.pampaiSettings.value.alertsAnswer)
  }

  /** In ogni chat il primo turno ha lo stesso nome: aperta una chat lunga, la riga sta in fondo e non sotto il primo. */
  @Test fun otherChatShowsItAtTheBottom() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    f.messages.value = history(4, long = true).map { it.copy(conversationId = 2L) }
    f.showConversation(2L)
    tick(80)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
    assertEquals("la stessa volta", 1, shows(f))
  }

  /** R1 · Un ritorno di 80 ms non consuma una delle due volte. */
  @Test fun briefReturnDoesNotCount() {
    val f = fixture()
    mount(f)
    repeat(3) { leaveAndReturn(f, frames = 5) }
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    tick(60)
    assertEquals(0, shows(f))
    leaveAndReturn(f)
    assertEquals(1, rows())
    assertEquals(1, shows(f))
  }

  /** R1 · Nella chat nuova con la domanda in coda la riga non ha un posto: aspetta la risposta, e si conta lì. */
  @Test fun queuedQuestionDoesNotCount() {
    val f = fixture(emptyList(), id = null)
    val request = AssistantRequest(null, "Quarta domanda", AskMode.TEXT, surface = Surface.APP)
    f.track.value = f.track.value.copy(queued = listOf(QueuedRequest(request, 7L)))
    mount(f)
    leaveAndReturn(f)
    assertEquals(0, rows())
    assertEquals(0, shows(f))
    f.track.value = f.track.value.copy(queued = emptyList())
    f.runtimeState.value = AssistantState.Answering("Quarta domanda", "Sto scrivendo.", ProviderId.GROQ)
    tick(60)
    assertEquals(1, rows())
    assertEquals(1, shows(f))
  }

  /** Una notifica o una scorciatoia cambiano chat subito dopo il ritorno: la riga va in quella che si apre. */
  @Test fun chatOpenedOnReturnGetsTheRow() {
    val f = fixture()
    mount(f)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    runBlocking { f.alerts.left(answering = true) }
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    tick(3)
    f.showConversation(2L)
    tick(60)
    assertEquals(1, rows())
    assertEquals(1, f.pampaiSettings.value.alertsOffers)
  }

  private var seen = 0

  /** Solo la riga, con la sua posizione e il ciclo di vita dati a mano. */
  private fun mountCard(owner: LifecycleOwner? = null, up: () -> Dp = { 0.dp }) {
    rule.mainClock.autoAdvance = false
    rule.setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides (owner ?: LocalLifecycleOwner.current)) {
        PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
          Box(Modifier.offset(y = -up())) { AlertsOfferCard({}, {}, fieldTop = { 1_000f }, onSeen = { seen++ }) }
        }
      }
    }
    tick(60)
  }

  /** PampAI si vede ma non è davanti (un dialogo sopra, due finestre): la riga non si conta. */
  @Test fun pageBehindDoesNotCount() {
    val owner = object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }
    owner.lifecycle.currentState = Lifecycle.State.STARTED
    mountCard(owner)
    assertEquals(0, seen)
    owner.lifecycle.currentState = Lifecycle.State.RESUMED
    tick(60)
    assertEquals(1, seen)
  }

  /** Pagina iniziale scorsa in basso: la riga è salita oltre il bordo alto. */
  @Test fun rowAboveThePageDoesNotCount() {
    var up by mutableStateOf(300.dp)
    mountCard { up }
    assertEquals(0, seen)
    up = 0.dp
    tick(60)
    assertEquals(1, seen)
  }

  @Test fun rowIsUnderTheLastTurn() {
    val turns = chatTurns(history(2))
    val saved = ChatUiState(conversation = ChatVmFixture.conversation(1))
    assertNull(alertsPlace(null, saved, turns))
    assertEquals(turns.last().key, alertsPlace(AlertsOffer.Row(), saved, turns))
    assertNull("messaggi ancora da leggere", alertsPlace(AlertsOffer.Row(), saved, emptyList()))
    assertEquals(ALERTS_EMPTY_PAGE, alertsPlace(AlertsOffer.Row(), ChatUiState(), emptyList()))
  }

  /** R1 · Chi legge più su non vede spostarsi niente, e la volta si conta solo quando arriva in fondo. */
  @Test fun readTextDoesNotMove() {
    val f = fixture(history(4, long = true))
    mount(f)
    drag(900f)
    val anchor = "Paragrafo 8 della risposta 3"
    fun top() = rule.onNodeWithText(anchor, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    val before = top()
    leaveAndReturn(f)
    assertEquals(before, top(), 1f)
    assertEquals("non si è vista", 0, shows(f))
    drag(-1_500f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
    assertEquals(1, shows(f))
  }

  /** R1 · Sotto il campo la riga è nella finestra ma non si legge. */
  @Test fun rowBehindFieldDoesNotCount() {
    val f = fixture(history(3, long = true))
    mount(f)
    drag(260f)
    leaveAndReturn(f)
    assertTrue("riga da ${rowBounds().top}, campo da ${fieldBounds().top}", rowBounds().center.y > fieldBounds().top)
    assertEquals(0, shows(f))
  }

  @Test fun bottomReaderSeesRowAboveField() {
    val f = fixture(history(3, long = true))
    mount(f)
    leaveAndReturn(f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
    assertTrue("riga fino a ${rowBounds().bottom}, campo da ${fieldBounds().top}", rowBounds().bottom <= fieldBounds().top)
  }

  @Test fun largeTextKeepsButtonsWhole() {
    val f = fixture()
    mount(f, fontScale = 2f)
    leaveAndReturn(f)
    listOf(ALERTS_QUESTION, ALERTS_YES, ALERTS_NO).forEach { label ->
      val node = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
      assertTrue("$label si vede tutto", node.boundsInRoot.height >= node.size.height - 1f && node.boundsInRoot.width >= node.size.width - 1f)
    }
    picture("avvisi-testo-200.png")
  }

  @Test @Config(qualifiers = "it-rIT-w1024dp-h768dp-xhdpi") fun tabletKeepsReadingColumn() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    rule.onNodeWithText(ALERTS_QUESTION).assertIsDisplayed()
    val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
    assertTrue("nella colonna di lettura", rowBounds().width < screen * 0.8f)
    picture("avvisi-tablet.png")
  }

  @Test fun talkBackReadsQuestionAndButtons() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    assertEquals(LiveRegionMode.Polite, rule.onNodeWithText(ALERTS_QUESTION).fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
    listOf(ALERTS_YES, ALERTS_NO).forEach { label ->
      val node = rule.onNodeWithText(label).fetchSemanticsNode()
      assertEquals(Role.Button, node.config[SemanticsProperties.Role])
      assertTrue("$label alto 48 dp", node.size.height / rule.density.density >= 47.9f)
    }
  }

  /** Il pop-up non monta la pagina della chat e non conosce la richiesta. */
  @Test fun popupNeverAsks() {
    val session = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/session").walk().filter { it.extension == "kt" }.toList()
    assertTrue(session.isNotEmpty())
    assertFalse(session.any { file -> file.readText().let { "AlertsOffer" in it || "ChatRoute(" in it || "rememberAlertsRequest" in it } })
  }
}
