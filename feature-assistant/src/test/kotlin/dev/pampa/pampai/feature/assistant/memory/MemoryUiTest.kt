package dev.pampa.pampai.feature.assistant.memory

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryOutcome
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPageTags
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.chat.ChatViewModel
import dev.pampa.pampai.feature.assistant.chat.MemoryNoticeCards
import dev.pampa.pampai.feature.assistant.profile.ProfilePage
import dev.pampa.pampai.feature.assistant.profile.ProfileScreen
import dev.pampa.pampai.feature.assistant.profile.ProfileState
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class MemoryUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val noop = FluidMemoryActions(
    add = {},
    correct = { _, _ -> },
    setPinned = { _, _ -> },
    forget = {},
    forgetAll = {},
    forgetFromApp = {},
    setAppBlocked = { _, _ -> },
    answer = { _, _ -> },
    setAutoSave = {},
    forgetAndExclude = {},
    include = {},
  )

  @Test
  fun mountsFluidMemoryPageInItalian() {
    val mem = AiMemory("m1", "Frequenta la 4Z al liceo immaginario", source = AiMemorySource.Manual, createdAtMillis = 1_000L)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        MemoryScreen(memories = listOf(mem), autoSave = false, actions = noop, onBack = {})
      }
    }
    rule.onNodeWithTag(FluidMemoryPageTags.Page).assertIsDisplayed()
    rule.onNodeWithText("Cosa ricordo di te").assertIsDisplayed()
    rule.onNodeWithText("Ricorda da solo").assertIsDisplayed()
    rule.onNodeWithText("Frequenta la 4Z al liceo immaginario").assertIsDisplayed()
  }

  @Test
  fun showsReadOnlyBannerWhenVaultUnreadable() {
    val mem = AiMemory("legacy-1", "Ricordo letto da Room", source = AiMemorySource.imported(null), createdAtMillis = 1_000L)
    var retried = false
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        MemoryScreen(
          memories = listOf(mem),
          vaultProblem = MemoryVaultProblem(MemoryVault.UNREADABLE_MESSAGE, "io"),
          actions = noop,
          onBack = {},
          onRetryOpen = { retried = true },
        )
      }
    }
    rule.onNodeWithTag(MEMORY_VAULT_PROBLEM_TAG).assertIsDisplayed()
    rule.onNodeWithText("Memoria in sola lettura").assertIsDisplayed()
    rule.onNodeWithText("Ricordo letto da Room").assertIsDisplayed()
    rule.onNodeWithText("Riprova ad aprire").performClick()
    assertTrue(retried)
  }

  @Test
  fun chatCardShowsAskAndExpiredFeedback() {
    var answered: Pair<String, Boolean>? = null
    var opened = false
    val ask = PersistedMemoryNotice(
      id = "n-ask",
      kind = AiMemoryNotice.KindAsk,
      text = "Preferisce viaggiare in treno",
      atMillis = 1_000L,
    )
    val expired = PersistedMemoryNotice(
      id = "n-exp",
      kind = AiMemoryNotice.KindAsk,
      text = "Vecchia proposta",
      atMillis = 1_000L,
      stale = true,
      statusNote = MemoryFeedback.EXPIRED,
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        MemoryNoticeCards(
          messageId = 1L,
          notices = listOf(ask, expired),
          onUndo = {},
          onAnswer = { id, ok -> answered = id to ok },
          onOpen = { opened = true },
        )
      }
    }
    rule.onNodeWithText("Vuoi che lo ricordi?").assertIsDisplayed()
    rule.onNodeWithText("Preferisce viaggiare in treno").assertIsDisplayed()
    rule.onNodeWithText(MemoryFeedback.EXPIRED).assertIsDisplayed()
    rule.onNodeWithText("Ricorda").performClick()
    assertEquals("n-ask" to true, answered)
    rule.onNodeWithText("Preferisce viaggiare in treno").performClick()
    assertTrue(opened)
  }

  @Test
  fun remindersRouteIsSeparateAndReachable() {
    val rem = ReminderEntity(id = 1L, text = "Ritirare il pacco fittizio", atMillis = System.currentTimeMillis() + 3_600_000L)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        val nav = rememberNavController()
        FluidNavHost(navController = nav, startDestination = Routes.Profile) {
          composable(Routes.Profile) {
            ProfileScreen(
              state = ProfileState(loading = false),
              onBack = {},
              onOpen = {},
              onMemory = { nav.navigate(Routes.Memory) },
              onDetail = {},
              onReminders = { nav.navigate(Routes.Reminders) },
            )
          }
          composable(Routes.Memory) {
            MemoryScreen(memories = emptyList(), actions = noop, onBack = { nav.popBackStack() })
          }
          composable(Routes.Reminders) {
            RemindersScreen(upcoming = listOf(rem), onBack = { nav.popBackStack() }, onRemoveReminder = {})
          }
        }
      }
    }
    rule.onNodeWithText("Promemoria").performClick()
    rule.onNodeWithTag(REMINDERS_PAGE_TAG).assertIsDisplayed()
    rule.onNodeWithText("Ritirare il pacco fittizio").assertIsDisplayed()
  }

  @Test
  fun profileShowsUnmappedBannerAndAction() {
    var openedPage: ProfilePage? = null
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        ProfileScreen(
          state = ProfileState(
            loading = false,
            exclusions = listOf(ProfileExclusion("u1", null, null, null, unmapped = true)),
          ),
          onBack = {},
          onOpen = { openedPage = it },
          onMemory = {},
          onDetail = {},
        )
      }
    }
    rule.onNodeWithText("Passaggio del profilo in attesa").assertIsDisplayed()
    rule.onNodeWithText("Chiarisci esclusioni").performClick()
    assertEquals(ProfilePage.EXCLUSIONS, openedPage)
  }

  @Test
  fun memoryVmEmitsNotFoundAndRefused() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      var now = 1_000_000L
      val store = AiMemoryStore.inMemory()
      val vault = MemoryVault({ AiMemoryBook.open(store, AiMemoryConfig(autoSave = false), clock = { now }) }, Dispatchers.IO)
      val repo = MemoryRepository(vault, db.memories(), db.durable())
      val vm = MemoryViewModel(repo)

      // 1. Domanda scaduta -> OutcomeNotFound -> feedback chiaro.
      val ask = repo.remember(AiMemoryProposal("Preferisce l'acqua frizzante"), AiMemorySource.chat(1L), confirmed = false).notice!!
      now += 20L * 86_400_000L
      val expiredMsg = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.feedback.first() } }
      vm.answer(ask.id, accept = true).join()
      assertEquals(MemoryFeedback.EXPIRED, expiredMsg.await())

      // 2. Segreto rifiutato -> OutcomeRefused -> feedback chiaro.
      val refusedMsg = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.feedback.first() } }
      vm.add("Il mio codice PIN di prova è 123456").join()
      assertEquals(MemoryFeedback.SECRET_REFUSED, refusedMsg.await())
    } finally {
      db.close()
    }
  }

  @Test
  fun chatVmHandlesNotFoundAndRefusedOnCard() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
      val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), json, db)
      val cid = conversations.createConversation("chat", 1_000L)
      val turn = conversations.startTurn(cid, Anchor.Continue, "prova", AskMode.TEXT, emptyList(), 1_001L)
      conversations.complete(turn.assistantId, "ok", emptyList())
      conversations.appendMemoryNotices(
        turn.assistantId,
        listOf(
          PersistedMemoryNotice("ask-exp", AiMemoryNotice.KindAsk, text = "Proposta scaduta", atMillis = 1_000L),
          PersistedMemoryNotice("ask-sec", AiMemoryNotice.KindAsk, text = "Proposta segreto", atMillis = 1_000L),
        ),
      )

      val memory = mockk<MemoryRepository>(relaxed = true)
      every { memory.currentVaultProblem() } returns null
      every { memory.observeNotices() } returns MutableStateFlow(emptyList())
      coEvery { memory.answer("ask-exp", true, false) } returns AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotFound)
      coEvery { memory.answer("ask-sec", true, false) } returns AiMemoryOutcome(AiMemoryProposalResult.OutcomeRefused)

      val vm = ChatViewModel(
        context = context,
        conversations = conversations,
        memory = memory,
        runtime = mockk(relaxed = true),
        engine = mockk(relaxed = true),
        reader = mockk(relaxed = true),
        settingsStore = mockk(relaxed = true),
        keyStore = mockk(relaxed = true),
        catalogs = mockk(relaxed = true),
        pampaiSettings = mockk(relaxed = true),
        registryHolder = mockk(relaxed = true),
        remote = mockk(relaxed = true),
      )

      val msg1 = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.notices.first() } }
      vm.answerMemoryNotice(turn.assistantId, "ask-exp", accept = true).join()
      assertEquals(MemoryFeedback.EXPIRED, msg1.await())

      val msg2 = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.notices.first() } }
      vm.answerMemoryNotice(turn.assistantId, "ask-sec", accept = true).join()
      assertEquals(MemoryFeedback.SECRET_REFUSED, msg2.await())

      val updated = conversations.message(turn.assistantId)!!.memoryNotices.associateBy { it.id }
      assertTrue(updated.getValue("ask-exp").stale)
      assertFalse(updated.getValue("ask-exp").toNotice().asking)
      assertEquals(MemoryFeedback.EXPIRED, updated.getValue("ask-exp").statusNote)
      assertTrue(updated.getValue("ask-sec").stale)
      assertFalse(updated.getValue("ask-sec").toNotice().asking)
      assertEquals(MemoryFeedback.SECRET_REFUSED, updated.getValue("ask-sec").statusNote)
    } finally {
      db.close()
    }
  }
}
