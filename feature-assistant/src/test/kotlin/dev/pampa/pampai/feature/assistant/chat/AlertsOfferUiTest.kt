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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.service.AlertsOffer
import dev.pampa.pampai.core.assistant.settings.AlertsAnswer
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.verify
import java.io.File
import java.time.Duration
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
  private val registry = object : ActivityResultRegistry() {
    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
      asked++
      dispatchResult(requestCode, mapOf(permission to reply()))
    }
  }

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

  private fun mount(f: ChatVmFixture, fontScale: Float = 1f) {
    rule.mainClock.autoAdvance = false
    val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
    rule.setContent {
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

  /** Home con una risposta in corso, e ritorno. Chi decide che è un'uscita è `MainActivity` (`LeavingAppTest`). */
  private fun leaveAndReturn(f: ChatVmFixture, away: () -> Unit = {}) {
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    runBlocking { f.alerts.left() }
    away()
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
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
    assertEquals(1, asked)
    assertEquals(0, rows())
    assertNull(f.pampaiSettings.value.alertsAnswer)
    verify(exactly = 1) { f.runtime.alertsTurnedOn() }
  }

  @Test fun androidRefusalIsNeverAskedAgain() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, true); false }
    tap(ALERTS_YES)
    assertEquals(0, rows())
    assertEquals(AlertsAnswer.Denied, f.pampaiSettings.value.alertsAnswer)
    assertNull("le impostazioni non si aprono da sole", shadowOf(app).nextStartedActivity)
    leaveAndReturn(f)
    assertEquals(0, rows())
    assertEquals(1, asked)
  }

  /** Le notifiche erano già state negate altrove: Android risponde no senza mostrare niente. */
  @Test fun silentRefusalOpensAndroidSettings() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    tap(ALERTS_YES)
    val opened = shadowOf(app).nextStartedActivity
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.action)
    assertEquals(app.packageName, opened.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    assertEquals(AlertsAnswer.Denied, f.pampaiSettings.value.alertsAnswer)
  }

  @Test fun dialogClosedWithoutChoiceKeepsRow() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    reply = { ShadowSystemClock.advanceBy(Duration.ofSeconds(2)); false }
    tap(ALERTS_YES)
    assertEquals(1, rows())
    assertNull(f.pampaiSettings.value.alertsAnswer)
    assertNull(shadowOf(app).nextStartedActivity)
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

  @Test fun ignoredRowReturnsInOneOtherChat() {
    val f = fixture()
    mount(f)
    leaveAndReturn(f)
    f.showConversation(2L)
    tick(10)
    assertEquals("solo nella sua chat", 0, rows())
    f.showConversation(1L)
    tick(10)
    assertEquals(0, rows())
    leaveAndReturn(f)
    assertEquals(1, rows())
    f.showConversation(2L)
    tick(10)
    leaveAndReturn(f)
    assertEquals(0, rows())
  }

  /** Una notifica o una scorciatoia cambiano chat subito dopo il ritorno: la riga va in quella che si apre. */
  @Test fun chatOpenedOnReturnGetsTheRow() {
    val f = fixture()
    mount(f)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    runBlocking { f.alerts.left() }
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    tick(3)
    f.showConversation(2L)
    tick(60)
    assertEquals(1, rows())
    assertEquals(1, f.pampaiSettings.value.alertsOffers)
  }

  @Test fun rowStaysUnderItsTurn() {
    val row = AlertsOffer.Row()
    val one = chatTurns(history(1))
    val two = chatTurns(history(2))
    val saved = ChatUiState(conversation = ChatVmFixture.conversation(1))
    assertNull(alertsPlace(null, saved, one))
    assertEquals(one.last().key, alertsPlace(row, saved, one))
    assertEquals("la risposta nuova non se la porta dietro", one.last().key, alertsPlace(row.copy(turn = one.last().key), saved, two))
    assertEquals("su un'altra versione va in fondo", two.last().key, alertsPlace(row.copy(turn = "turn-999"), saved, two))
    assertNull("messaggi ancora da leggere", alertsPlace(row, saved, emptyList()))
    assertEquals(ALERTS_EMPTY_PAGE, alertsPlace(row, ChatUiState(), emptyList()))
  }

  @Test fun readTextDoesNotMove() {
    val f = fixture(history(4, long = true))
    mount(f)
    val slop = ViewConfiguration.get(rule.activity).scaledTouchSlop.toFloat()
    rule.onNodeWithTag(CHAT_PAGE_TAG, useUnmergedTree = true).performTouchInput {
      down(Offset(center.x, height * 0.3f))
      repeat(6) { moveBy(Offset(0f, (900f + slop) / 6)); advanceEventTime(20) }
      up()
    }
    tick(60)
    val anchor = "Paragrafo 8 della risposta 3"
    fun top() = rule.onNodeWithText(anchor, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
    val before = top()
    leaveAndReturn(f)
    assertEquals("la riga c'è, in fondo", AlertsOffer.Row(f.track.value.page, f.vm.alertsRow.value?.turn), f.vm.alertsRow.value)
    assertEquals(before, top(), 1f)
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
