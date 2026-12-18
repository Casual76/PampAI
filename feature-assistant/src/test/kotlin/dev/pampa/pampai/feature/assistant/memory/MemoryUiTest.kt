package dev.pampa.pampai.feature.assistant.memory

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemoryOutcome
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPageTags
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.durable.ProfileExclusion
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import dev.pampa.pampai.core.assistant.memory.MemoryVaultProblem
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.remote.RemoteStatus
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.runtime.AssistantEngine
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.LiveTrack
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import kotlinx.coroutines.flow.MutableSharedFlow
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
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    rule.onAllNodesWithText("Cosa ricordo di te").onFirst().assertIsDisplayed()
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
    rule.onAllNodesWithText("Vuoi che lo ricordi?").onFirst().assertIsDisplayed()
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
    var now = 1_000_000L
    val book = AiMemoryBook.open(AiMemoryStore.inMemory(), AiMemoryConfig(autoSave = false), clock = { now })
    try {
      val repo = mockk<MemoryRepository>(relaxed = true)
      every { repo.currentVaultProblem() } returns null
      every { repo.observeVaultProblem() } returns MutableStateFlow(null)
      every { repo.observeMemories() } returns book.memories
      every { repo.observePending() } returns book.pending
      every { repo.observeExclusions() } returns book.exclusions
      every { repo.observeBlockedApps() } returns book.blockedApps
      every { repo.observeAutoSave() } returns book.autoSave
      coEvery { repo.remember(any(), any(), any(), any(), any()) } coAnswers {
        book.remember(firstArg(), secondArg(), thirdArg(), arg(3), arg(4))
      }
      coEvery { repo.answer(any(), any(), any()) } coAnswers {
        book.answer(firstArg(), secondArg(), thirdArg())
      }
      val vm = MemoryViewModel(repo)

      // 1. Domanda scaduta -> OutcomeNotFound reale dal book -> feedback chiaro.
      val ask = book.remember(AiMemoryProposal("Preferisce l'acqua frizzante"), AiMemorySource.chat(1L), confirmed = false).notice!!
      now += 20L * 86_400_000L
      val expiredMsg = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.feedback.first() } }
      vm.answer(ask.id, accept = true).join()
      assertEquals(MemoryFeedback.EXPIRED, expiredMsg.await())

      // 2. Segreto rifiutato -> OutcomeRefused reale dal book -> feedback chiaro.
      val refusedMsg = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.feedback.first() } }
      vm.add("Il mio codice PIN di prova è 123456").join()
      assertEquals(MemoryFeedback.SECRET_REFUSED, refusedMsg.await())
    } finally {
      book.close()
    }
  }

  @Test
  fun chatVmHandlesNotFoundAndRefusedOnCard() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val persisted = mutableMapOf(
      "ask-exp" to PersistedMemoryNotice("ask-exp", AiMemoryNotice.KindAsk, text = "Proposta scaduta", atMillis = 1_000L),
      "ask-sec" to PersistedMemoryNotice("ask-sec", AiMemoryNotice.KindAsk, text = "Proposta segreto", atMillis = 1_000L),
    )
    val conversations = mockk<ConversationsRepository>(relaxed = true)
    coEvery { conversations.updateMemoryNotice(10L, any(), any()) } coAnswers {
      val id = secondArg<String>()
      val transform = thirdArg<(PersistedMemoryNotice) -> PersistedMemoryNotice>()
      persisted[id]?.let { persisted[id] = transform(it) }
    }

    val memory = mockk<MemoryRepository>(relaxed = true)
    every { memory.currentVaultProblem() } returns null
    every { memory.observeNotices() } returns MutableStateFlow(emptyList())
    coEvery { memory.answer("ask-exp", true, false) } returns AiMemoryOutcome(AiMemoryProposalResult.OutcomeNotFound)
    coEvery { memory.answer("ask-sec", true, false) } returns AiMemoryOutcome(AiMemoryProposalResult.OutcomeRefused)

    val modelSelection = mockk<ModelSelection>(relaxed = true)
    every { modelSelection.state } returns MutableStateFlow(ModelPickerState())
    val runtime = mockk<AssistantRuntime>(relaxed = true)
    every { runtime.activeConversationId } returns MutableStateFlow(null)
    every { runtime.state } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
    every { runtime.liveTrack } returns MutableStateFlow(LiveTrack(null, null, LiveOwner(Surface.APP, null)))
    every { runtime.pendingConfirmation } returns MutableStateFlow(null)
    every { runtime.voiceEvents } returns MutableSharedFlow()
    every { runtime.speaking } returns MutableStateFlow(false)
    every { runtime.voiceSigns } returns MutableStateFlow(0L)
    every { runtime.modelSelection } returns modelSelection
    val engine = mockk<AssistantEngine>(relaxed = true)
    every { engine.turnContextsByChat } returns MutableStateFlow(emptyMap())
    val settingsStore = mockk<AiSettingsStore>(relaxed = true)
    every { settingsStore.settings } returns MutableStateFlow(AiSettings())
    val keyStore = mockk<AiKeyStore>(relaxed = true)
    every { keyStore.states } returns MutableStateFlow(emptyMap())
    val catalogs = mockk<ModelCatalogStore>(relaxed = true)
    every { catalogs.catalogues } returns MutableStateFlow(emptyMap())
    val pampaiSettings = mockk<PampaiSettingsStore>(relaxed = true)
    every { pampaiSettings.settings } returns MutableStateFlow(PampaiSettings())
    val remote = mockk<RemoteSwitches>(relaxed = true)
    every { remote.status } returns MutableStateFlow(RemoteStatus())

    val vm = ChatViewModel(
      context = context,
      conversations = conversations,
      memory = memory,
      runtime = runtime,
      engine = engine,
      reader = mockk(relaxed = true),
      settingsStore = settingsStore,
      keyStore = keyStore,
      catalogs = catalogs,
      pampaiSettings = pampaiSettings,
      registryHolder = RegistryHolder(),
      remote = remote,
    )

    val msg1 = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.notices.first() } }
    vm.answerMemoryNotice(10L, "ask-exp", accept = true).join()
    assertEquals(MemoryFeedback.EXPIRED, msg1.await())

    val msg2 = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3_000L) { vm.notices.first() } }
    vm.answerMemoryNotice(10L, "ask-sec", accept = true).join()
    assertEquals(MemoryFeedback.SECRET_REFUSED, msg2.await())

    assertTrue(persisted.getValue("ask-exp").stale)
    assertFalse(persisted.getValue("ask-exp").toNotice().asking)
    assertEquals(MemoryFeedback.EXPIRED, persisted.getValue("ask-exp").statusNote)
    assertTrue(persisted.getValue("ask-sec").stale)
    assertFalse(persisted.getValue("ask-sec").toNotice().asking)
    assertEquals(MemoryFeedback.SECRET_REFUSED, persisted.getValue("ask-sec").statusNote)
  }
}
