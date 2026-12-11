package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.memory.PersistedMemoryNotice
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.coEvery
import io.mockk.coVerify
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b1 (§ 5.2, § 9.3.5) · Il consiglio del modello: dopo 5 risposte, una volta, mai mentre Aria scrive, mai sotto
 * una risposta con la card della memoria; `tipShown` salvato; «No, grazie» e «Scegli» lo tolgono per sempre.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ModelTipTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

  @After fun reset() = Dispatchers.resetMain()

  private fun fixture(answers: Int, choice: AiModelStyleChoice = AiModelStyleChoice()): ChatVmFixture {
    val settings = MutableStateFlow(AiSettings(modelStyle = choice))
    return ChatVmFixture(context, aiSettings = settings) { repo -> coEvery { repo.answeredCount() } returns answers }
  }

  @Test
  fun showsAfterFiveAnswersOnce() {
    assertFalse(fixture(answers = 4).vm.modelTip.value)
    assertFalse(fixture(answers = 9, choice = AiModelStyleChoice(chosenAtMillis = 1L)).vm.modelTip.value)
    assertFalse(fixture(answers = 9, choice = AiModelStyleChoice(tipShown = true)).vm.modelTip.value)
    val f = fixture(answers = 5)
    assertTrue(f.vm.modelTip.value)
    f.vm.onModelTipShown(11L)
    coVerify { f.aiSettingsStore.setModelStyle(match { it.tipShown }) }
    // Segnato come mostrato, resta per questa visita; «No, grazie» (o «Scegli») lo toglie per sempre.
    f.aiSettings.value = AiSettings(modelStyle = AiModelStyleChoice(tipShown = true))
    assertTrue(f.vm.modelTip.value)
    f.vm.closeModelTip()
    assertFalse(f.vm.modelTip.value)
  }

  /** Giro 1 (Opus 5) · Il consiglio resta per la visita della chat dove e' comparso: aprendone un'altra non c'e'. */
  @Test
  fun tipStaysOnlyInItsChat() {
    val f = fixture(answers = 5)
    assertTrue(f.vm.modelTip.value)
    f.vm.onModelTipShown(11L)
    f.aiSettings.value = AiSettings(modelStyle = AiModelStyleChoice(tipShown = true))
    assertTrue("resta nella chat A", f.vm.modelTip.value)
    f.vm.open(2L)
    assertFalse("nella chat B non c'e'", f.vm.modelTip.value)
  }

  /** Giro 1 (Opus 5) · Mai nelle chat temporanee. */
  @Test
  fun neverInTemporaryChat() {
    val f = ChatVmFixture(context, temporary = true, aiSettings = MutableStateFlow(AiSettings(modelStyle = AiModelStyleChoice()))) { repo ->
      coEvery { repo.answeredCount() } returns 9
    }
    assertFalse(f.vm.modelTip.value)
  }

  @Test
  fun neverWhileWritingNorUnderMemoryCard() {
    val answers = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, "Risposta finita"))
    assertEquals(11L, modelTipMessageId(answers, null))
    val working = AssistantState.Working("Domanda", 1, 6, "thinking", 0, ProviderId.GROQ, ModelTier.CHAT)
    assertNull("mai mentre Aria scrive", modelTipMessageId(answers, working))
    val streaming = answers + ChatVmFixture.question(12) + ChatVmFixture.answer(13, 12, "", status = MessageStatus.STREAMING)
    assertNull(modelTipMessageId(streaming, null))
    val remembered = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, "Risposta").copy(
      memoryNotices = listOf(PersistedMemoryNotice("n1", AiMemoryNotice.KindRemembered, text = "Ricordo di prova", atMillis = 1L)),
    ))
    assertNull("una card per risposta: aspetta la prossima", modelTipMessageId(remembered, null))
  }

  /**
   * Correzioni dopo il collaudo sul Tab S9 (riga 5) · Il consiglio sta sotto **una** risposta: arrivata una risposta nuova
   * resta dov'era, non la segue.
   */
  @Test
  fun tipStaysUnderItsAnswerNotTheNext() {
    val f = fixture(answers = 5)
    val first = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, "Prima risposta"))
    val target = modelTipTarget(f.vm.modelTip.value, f.vm.modelTipAnchor.value, first, null)
    assertEquals(11L, target)
    f.vm.onModelTipShown(target!!)
    val second = first + ChatVmFixture.question(12) + ChatVmFixture.answer(13, 12, "Seconda risposta")
    assertEquals("resta sotto la prima", 11L, modelTipTarget(f.vm.modelTip.value, f.vm.modelTipAnchor.value, second, null))
    val third = second + ChatVmFixture.question(14) + ChatVmFixture.answer(15, 14, "Terza risposta")
    assertEquals("anche alla terza", 11L, modelTipTarget(f.vm.modelTip.value, f.vm.modelTipAnchor.value, third, null))
  }

  /** Riga 5 · Un ViewModel nuovo sullo stesso archivio (un riavvio a freddo) non lo mostra piu'. */
  @Test
  fun tipGoneAfterRestartOnSameStore() {
    // Giro 2 (N5): la corsa vera. Un altro scrittore della scelta (`FreeOnlyStartupStep`, che scrive `freeOnly` con
    // `ModelStyleEdits.update`) legge la scelta e resta fermo prima di riscriverla; intanto la chat segna il consiglio come
    // mostrato. Senza il lucchetto la copia letta prima cancellava `tipShown`, e dopo il riavvio il consiglio tornava.
    val store = MutableStateFlow(AiSettings(modelStyle = AiModelStyleChoice()))
    val before = ChatVmFixture(context, aiSettings = store) { repo -> coEvery { repo.answeredCount() } returns 7 }
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    var gateNext = true
    coEvery { before.aiSettingsStore.current() } coAnswers {
      val snapshot = store.value
      if (gateNext) {
        gateNext = false
        gate.await()
      }
      snapshot
    }
    val other = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined).launch {
      dev.pampa.pampai.core.assistant.settings.ModelStyleEdits.update(before.aiSettingsStore) { it.copy(freeOnly = false) }
    }
    assertTrue(before.vm.modelTip.value)
    before.vm.onModelTipShown(11L)
    gate.complete(Unit)
    kotlinx.coroutines.runBlocking { other.join() }
    assertTrue("segnato nell'archivio, anche con l'altro scrittore in mezzo", store.value.modelStyle.tipShown)
    assertFalse("e la scrittura dell'altro c'e'", store.value.modelStyle.freeOnly)
    val after = ChatVmFixture(context, aiSettings = store) { repo -> coEvery { repo.answeredCount() } returns 9 }
    val messages = listOf(ChatVmFixture.question(10), ChatVmFixture.answer(11, 10, "Risposta"), ChatVmFixture.question(12), ChatVmFixture.answer(13, 12, "Altra"))
    assertFalse(after.vm.modelTip.value)
    assertNull(modelTipTarget(after.vm.modelTip.value, after.vm.modelTipAnchor.value, messages, null))
  }

  @Test
  fun oldStyleCopyKeepsTipAndNewChoice() {
    val f = fixture(answers = 5)
    val old = f.aiSettings.value.modelStyle
    f.vm.onModelTipShown(11L)
    assertTrue(f.aiSettings.value.modelStyle.tipShown)
    val next = old.copy(freeOnly = false)
    assertFalse(next.chosen)
    kotlinx.coroutines.runBlocking { f.vm.applyModelStyle(next).join() }
    assertEquals(next.copy(tipShown = true), f.aiSettings.value.modelStyle)
    f.vm.open(2L)
    assertFalse(f.vm.modelTip.value)
  }

  @Test
  fun cardButtonsChooseAndDismiss() {
    var chose = 0
    var dismissed = 0
    var shown = 0
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        Column {
          AssistantMessage(ChatVmFixture.answer(11, 10, "Risposta finita"), null, null, null, AnswerActions(),
            tip = { ModelTip(ChatUiState(), onShown = { shown++ }, onChoose = { chose++ }, onDismiss = { dismissed++ }) })
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithTag(MODEL_TIP_TAG).assertExists()
    assertEquals(1, shown)
    rule.onNodeWithText(AriaModelStrings.tipDismiss).performClick()
    rule.onNodeWithText(AriaModelStrings.tipChoose).performClick()
    assertEquals(1, dismissed)
    assertEquals(1, chose)
  }

  @Test
  fun guideAppliesStyleWithSettingsPath() {
    val settings = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsViewModel.kt").readText()
    assertTrue("le impostazioni passano dalla strada comune", "applyModelStyleNow(" in settings)
    val vm = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt").readText()
    assertTrue("la chat pure", "applyModelStyleNow(" in vm)
    val tip = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ModelTip.kt").readText()
    assertTrue("la scelta guidata in un foglio", "inSheet = true" in tip && "FluidGlassModalPresentation.Sheet" in tip)
    val root = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt").readText()
    assertTrue("«Scegli a mano» apre i modelli", "onOpenModels = { navController.openSettingsSection(\"modelli\") }" in root)
  }
}
