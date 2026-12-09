package dev.pampa.pampai.feature.assistant.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F12.pampai.6b1 (§ 1, § 9.1) · La chat su `FluidScreen`: la barra dichiarata, il titolo piccolo, il fondo al primo
 * fotogramma, il seguito di oggi dentro la schermata, la tastiera nella misura, la radice dei vetri.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatPageTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  // Niente `Dispatchers.setMain(Unconfined)` qui: il salto in fondo di FluidFollowBottom riprenderebbe dentro la misura della
  // lista (in Robolectric il filo principale vero lo fa al giro dopo, come sul telefono).

  /** Una conversazione vera: ogni domanda ha per padre la risposta prima (le chiavi dei posti sono il padre e il ruolo). */
  private fun conversation(count: Int): List<Message> = (0 until count).flatMap { i ->
    listOf(
      ChatVmFixture.question(100L + i * 2, "Domanda $i").copy(parentId = if (i == 0) null else 99L + i * 2),
      ChatVmFixture.answer(101L + i * 2, 100L + i * 2, "Risposta $i, abbastanza lunga da occupare una riga intera della pagina."),
    )
  }

  private fun show(f: ChatVmFixture) {
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun barHasMenuNewAndTemporaryEye() {
    val f = ChatVmFixture(context(), temporary = true)
    f.messages.value = conversation(1)
    show(f)
    rule.onNodeWithContentDescription("Conversazioni").assertExists()
    rule.onNodeWithContentDescription("Nuova conversazione").assertExists()
    rule.onNodeWithText("Temporanea").assertExists()
    rule.onNodeWithContentDescription("Chat temporanea, non resta").performClick()
    rule.waitForIdle()
    assertEquals(TEMPORARY_EXPLANATION, ShadowToast.getTextOfLatestToast())
  }

  @Test
  fun titleIsInlineNewChatHasNone() {
    val f = ChatVmFixture(context())
    f.messages.value = conversation(1)
    show(f)
    // In linea: il titolo sta solo nella barra, nessun titolo grande nella lista.
    assertEquals(1, rule.onAllNodes(hasText("Conversazione di prova")).fetchSemanticsNodes().size)
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("FluidToolbarTitleMode.Inline" in page && "FluidToolbarTitleMode.None" in page)
    assertFalse(FluidToolbarLargeTitle in page)
  }

  /**
   * § 9.1.3–5 · Il fondo e il seguito dentro `FluidScreen`. Le prove dinamiche (aprire 40 messaggi in fondo, la risposta che
   * cresce e il dito che stacca, la riga dei controlli che riporta in cima) **non si possono pilotare in Robolectric**: col
   * dispatcher delle prove Compose l'effetto di `FluidFollowBottom` riprende dentro la misura della lista quando un item si
   * compone (`performMeasureAndLayout called during measure layout`, da `FluidFollowBottom.jumpToEnd`); col
   * `StandardTestDispatcher` lo stato del ViewModel non arriva piu' alla pagina. Sul telefono gli effetti riprendono al
   * fotogramma dopo. Si guardano nel collaudo (passi 1 e 2) e sono la richiesta di prova P-45 all'engine. Qui la struttura:
   * la lista della schermata e' quella di `FluidChatScroll`, il seguito e' montato, e finche' la lista non e' in fondo la
   * schermata (lista e composer) non si disegna.
   */
  @Test
  fun followBottomRunsOnTheScreenList() {
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    assertTrue("val listState = scroll.list" in page && "FluidFollowBottom(scroll)" in page)
    val screen = page.substringAfter("FluidScreen(")
    assertTrue("la lista di FluidChatScroll, non una nuova", "listState = listState," in screen.substringBefore("toolbar ="))
    assertTrue("il primo fotogramma e' gia' in fondo", ".drawWithContent { if (scroll.positioned) drawContent() }" in screen.substringBefore("toolbar ="))
    assertTrue("revealLatest all'invio", "if (accepted) scroll.revealLatest()" in page)
  }

  @Test
  fun keyboardItemLastAndWithoutSemantics() {
    val page = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt").readText()
    val list = page.substringAfter("FluidScreen(")
    assertTrue("la tastiera e' l'ultimo item, misurato", list.contains("item(key = KEYBOARD_ITEM_KEY)") &&
      list.contains("windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars))"))
    val modifierOfScreen = list.substringAfter("modifier = Modifier").substringBefore("toolbar =")
    assertFalse("mai imePadding sulla schermata", "imePadding" in modifierOfScreen)
    assertFalse("niente semantica sull'item della tastiera", list.substringAfter("item(key = KEYBOARD_ITEM_KEY)").substringBefore("}").contains("semantics"))
    // La tastiera non si legge in composizione: niente getBottom nella pagina.
    assertFalse("WindowInsets.ime.getBottom" in page)
  }

  @Test
  fun rootGlassKeepsItsThreeGuarantees() {
    val root = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt").readText()
    assertTrue("il cassetto rifrange la chat", "backdrop = chatStack," in root)
    assertTrue("la chat e' la pagina davanti, o il fondale al primo fotogramma", "val chatStack = active ?: chatBackdrops.canvas" in root)
    assertTrue("sul cassetto la pila chat + cassetto", "rememberCombinedGlassBackdrop(chatStack, drawerBackdrop)" in root)
    assertTrue("sulle altre pagine la pagina", "if (currentRoute == Routes.Home) homeBackdrop else chatStack" in root)
    assertTrue("il cassetto si registra a parte", ".fluidGlassModalObscured().glassBackdropSource(drawerBackdrop)" in root)
    val backdrops = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatBackdrops.kt").readText()
    assertFalse("niente corpo e pila di PampAI", "val body" in backdrops || "val chrome" in backdrops)
    assertFalse("ChatTopBar non c'e' piu'", File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatTopBar.kt").exists())
  }

  private fun context() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

  private companion object {
    const val FluidToolbarLargeTitle = "FluidToolbarTitleMode.Large"
  }
}
