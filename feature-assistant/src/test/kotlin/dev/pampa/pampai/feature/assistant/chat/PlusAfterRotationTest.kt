package dev.pampa.pampai.feature.assistant.chat

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.github.takahirom.roborazzi.captureRoboImage
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.chatPages
import dev.pampa.pampai.feature.assistant.history.PhoneHistoryPage
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F6b1, giro 2, punto 4 (D-A, catture 49 e 50) · Con «Conversazioni» aperta si ruota il telefono e si torna con Indietro: il
 * «+» restava un disco bianco senza segno, fuori dall'albero di TalkBack, finche' non si apriva e chiudeva il menu. Qui
 * l'attivita' si ricrea davvero (il contenuto rimesso come fa `onCreate`, lo stato della navigazione restituito dal
 * sistema) e si contano i pixel scuri del segno, prima e dopo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PlusAfterRotationTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var nav: NavHostController

  @Composable
  private fun App(f: ChatVmFixture, restored: Bundle? = null) {
    PampaiTheme(EngineSettings(dynamicColorEnabled = false)) {
      SessionModalRoot(1L) {
        val controller = rememberNavController()
        // La pila che il sistema rende all'attivita' ricreata (qui la `ComposeView` rimessa a mano non la ritrova da sola).
        if (restored != null) remember(controller) { controller.restoreState(restored); true }
        nav = controller
        FluidNavHost(navController = nav, startDestination = Routes.Home) {
          chatPages(
            nav = nav,
            chatOf = { f.vm },
            home = { chat, pausedBehind ->
              ChatRoute(0.dp, rememberChatBackdrops(), onChip = {}, onOpenMenu = { nav.navigate(Routes.History) },
                onOpenSettings = {}, pausedBehind = pausedBehind, viewModel = chat)
            },
            history = { chat, finish ->
              PhoneHistoryPage("", {}, onBack = { finish {} }, onNewChat = { finish(chat::newConversation) }, menu = { emptyList() }) {}
            },
          )
        }
      }
    }
  }

  private fun settle() {
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(2_000)
    rule.waitForIdle()
  }

  /** I pixel scuri al centro del «+» (il segno, sul tema chiaro). */
  private fun signPixels(): Int {
    val node = rule.onNodeWithContentDescription(PLUS_LABEL)
    node.assertIsDisplayed()
    val file = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots", "aria-piu-${System.nanoTime()}.png")
    file.parentFile?.mkdirs()
    node.captureRoboImage(file.absolutePath)
    val image = requireNotNull(BitmapFactory.decodeFile(file.absolutePath))
    if (System.getenv("SCREENSHOT_DIR") == null) file.delete()
    val cx = image.width / 2
    val cy = image.height / 2
    val half = (11 * rule.activity.resources.displayMetrics.density).toInt()
    var dark = 0
    for (y in cy - half until cy + half) for (x in cx - half until cx + half) {
      val c = image.getPixel(x.coerceIn(0, image.width - 1), y.coerceIn(0, image.height - 1))
      val luma = 0.2126f * (c shr 16 and 0xFF) + 0.7152f * (c shr 8 and 0xFF) + 0.0722f * (c and 0xFF)
      if (luma < 110f) dark++
    }
    return dark
  }

  /** Una chat con dei messaggi, come le altre prove in grafica vera (la chat vuota scorre in fondo durante la misura). */
  private fun chat(): ChatVmFixture {
    val f = ChatVmFixture(rule.activity, verifiedForLayout = true)
    f.messages.value = listOf(
      ChatVmFixture.question(1, "Domani vado a Bologna in treno."),
      ChatVmFixture.answer(2, 1, "A che ora parti?"),
    )
    return f
  }

  /**
   * La causa (report § 18.6, punto 4): il contenuto del vetro di un tasto prende l'alfa dell'inchiostro del suo vetro anche
   * quando il vetro, annidato sulla capsula del composer, non ha piu' l'inchiostro legato; se in quel momento l'inchiostro
   * aveva appena cambiato lato, l'alfa resta a zero e il contenuto (il segno e, con lui, il nome per TalkBack) non si vede
   * piu'. Il nome sta sul tasto che si tocca, il segno e' disegnato sopra il vetro e non nel suo contenuto.
   */
  @Test
  fun plusNameAndSignLiveOutsideTheGlassContent() {
    rule.setContent { App(chat()) }
    settle()
    val button = rule.onNodeWithContentDescription(PLUS_LABEL, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("il nome sta sul tasto che si tocca, non sul segno", button.config.contains(SemanticsActions.OnClick))
    val sign = rule.onNodeWithTag(PLUS_SIGN_TAG, useUnmergedTree = true).fetchSemanticsNode()
    var up = sign.parent
    while (up != null) {
      assertNotEquals("il segno non e' contenuto del vetro del tasto", button.id, up.id)
      up = up.parent
    }
    // Aperto, il tasto dice che chiude e il segno ruota con lui.
    rule.onNodeWithContentDescription(PLUS_LABEL).performClick()
    settle()
    val open = rule.onNodeWithContentDescription(PLUS_CLOSE_LABEL, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(open.config.contains(SemanticsActions.OnClick))
  }

  @Test
  fun plusKeepsItsSignAfterRotationWithHistoryOpen() {
    val f = chat()
    rule.setContent { App(f) }
    settle()
    val before = signPixels()
    assertTrue("il segno c'e' prima: $before pixel", before > 50)
    rule.runOnIdle { nav.navigate(Routes.History) }
    settle()
    val saved = rule.runOnIdle { nav.saveState() }
    rule.activityRule.scenario.recreate()
    rule.activityRule.scenario.onActivity { activity -> activity.setContent { App(f, saved) } }
    settle()
    assertEquals("la cronologia resta aperta dopo la rotazione", Routes.History, nav.currentDestination?.route)
    rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertEquals(Routes.Home, nav.currentDestination?.route)
    val after = signPixels()
    assertTrue("il segno del «+» c'e' dopo la rotazione: $after pixel (prima $before)", after >= before * 0.6f)
  }
}
