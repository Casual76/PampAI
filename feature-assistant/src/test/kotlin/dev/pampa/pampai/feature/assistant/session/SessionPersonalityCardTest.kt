package dev.pampa.pampai.feature.assistant.session

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityApplyResult
import dev.pampa.pampai.core.assistant.personality.PersonalitySection
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.LiveOwner
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.screen.ScreenContextStore
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.feature.assistant.chat.ChatVmFixture
import dev.pampa.pampai.feature.assistant.chat.PERSONALITY_CARD_OPEN_TAG
import dev.pampa.pampai.feature.assistant.chat.PERSONALITY_CARD_UNDO_TAG
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.20a (B1, DC-9/10) · Nel pop-up di sistema (`Surface.SESSION` sbloccato) un cambio di `aggiorna_personalita`
 * mostra subito la card «Ho cambiato la mia personalità» con fonte, «Annulla» e «Personalità», e «Annulla» ripristina
 * `soul.md` e aggiorna Room tramite [SessionController.undoPersonalityNotice].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1600dp-xxhdpi")
class SessionPersonalityCardTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun sessionCardShowsAndUndoesPersonality() {
    val card = PersistedMemoryNotice(
      id = "personality-v1",
      kind = PersistedMemoryNotice.KIND_PERSONALITY_UPDATED,
      text = "Ti do del tu e sono più asciutta.",
      previousText = "Ti do del tu.",
      atMillis = 1L,
      personalityVersionId = "v1",
      personalitySection = "con_te",
      personalityReason = "me l'hai chiesto dal pop-up",
      personalitySource = "una pagina web",
    )
    val answer = ChatVmFixture.answer(21, 20, "Fatto.").copy(memoryNotices = listOf(card))
    val exchange = Exchange("m20", "Cambia tono", assistant = answer)
    val undone = mutableListOf<Pair<Long, String>>()
    var opened = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          SessionCard(
            exchange = exchange,
            live = null,
            pending = null,
            orb = false,
            maxHeight = 600.dp,
            backdrop = rememberGlassBackdrop(),
            onResolve = { _, _ -> },
            onChip = {},
            onExpand = {},
            onUndoPersonality = { msgId, id -> undone += msgId to id },
            onOpenPersonality = { opened++ },
          )
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Ho cambiato la mia personalità", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithText("Dopo aver letto una pagina web", useUnmergedTree = true).assertIsDisplayed()
    rule.onNodeWithTag(PERSONALITY_CARD_UNDO_TAG, useUnmergedTree = true).performClick()
    rule.onNodeWithTag(PERSONALITY_CARD_OPEN_TAG, useUnmergedTree = true).performClick()
    rule.runOnIdle {
      assertEquals(listOf(21L to "personality-v1"), undone)
      assertEquals(1, opened)
    }
  }

  @Test fun sessionControllerUndoRestoresSoul() {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    try {
      val conversations = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
      val (messageId, noticeId, before) = runBlocking(Dispatchers.IO) {
        val before = store.currentSoulForPrompt()
        val applied = store.applyAriaChange(
          PersonalitySection.CON_TE, "Ti do del tu.", "Ti do del tu e sono più asciutta.", "chiesto nel pop-up",
          "una pagina web", 1_000L, ZoneId.of("Europe/Rome"),
        ) as PersonalityApplyResult.Applied
        val cid = conversations.createConversation("sessione", 1_000L)
        val turn = conversations.startTurn(cid, Anchor.Continue, "Cambia tono", AskMode.TEXT, emptyList(), 1_000L)
        val card = PersistedMemoryNotice(
          id = "personality-${applied.versionId}",
          kind = PersistedMemoryNotice.KIND_PERSONALITY_UPDATED,
          text = applied.afterExcerpt,
          previousText = applied.beforeExcerpt,
          atMillis = 1_000L,
          personalityVersionId = applied.versionId,
          personalitySection = applied.section.argument,
          personalityReason = applied.reason,
          personalitySource = applied.sourceLabel,
        )
        conversations.appendMemoryNotices(turn.assistantId, listOf(card))
        Triple(turn.assistantId, card.id, before)
      }
      val runtime = mockk<AssistantRuntime>(relaxed = true)
      val selection = mockk<ModelSelection>(relaxed = true)
      every { runtime.sessionState } returns MutableStateFlow<AssistantState>(AssistantState.Idle)
      every { runtime.sessionAttempt } returns MutableStateFlow(null)
      every { runtime.liveOwner } returns MutableStateFlow(LiveOwner(Surface.SESSION, null))
      every { runtime.sessionConversationId } returns MutableStateFlow(null)
      every { runtime.voiceEvents } returns MutableSharedFlow()
      every { runtime.modelSelection } returns selection
      every { selection.state } returns MutableStateFlow(ModelPickerState())
      every { selection.loaded } returns MutableStateFlow(true)
      val controller = SessionController(runtime, conversations, ScreenContextStore(), scope, personality = store)
      controller.undoPersonalityNotice(messageId, noticeId)
      repeat(200) {
        shadowOf(Looper.getMainLooper()).idle()
        if (runBlocking(Dispatchers.IO) { conversations.message(messageId)!!.memoryNotices.single().undone }) return@repeat
        Thread.sleep(10)
      }
      val saved = runBlocking(Dispatchers.IO) { conversations.message(messageId)!!.memoryNotices.single() }
      assertTrue("la card nel pop-up diventa annullata", saved.undone)
      assertEquals(before, runBlocking(Dispatchers.IO) { store.currentSoulForPrompt() })
      assertFalse(store.state.value.soulText.contains("asciutta"))
    } finally {
      scope.cancel()
      db.close()
    }
  }
}
