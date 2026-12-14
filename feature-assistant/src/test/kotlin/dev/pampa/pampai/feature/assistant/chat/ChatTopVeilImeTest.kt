package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 (P-77 a) · Il velo superiore di `FluidScreen` in `ChatRoute` con tastiera aperta:
 * - in orizzontale (`w860dp-h400dp`), con spazio stretto sotto il velo intero (< [ChatTopVeilMinRoom]), la coda del velo si
 *   accorcia alla riga dei tasti (`topOverlayInset()` scende di 55,2 dp, da 64,4 dp a 9,2 dp) lasciando nitidi composer e
 *   pillole, e torna intera quando la tastiera si chiude;
 * - in verticale (`w400dp-h860dp`), dove c'e' ampio spazio libero, il velo resta intero (nessun effetto collaterale).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w860dp-h400dp-land-xxhdpi")
class ChatTopVeilImeTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private lateinit var rootView: View
  private var topInset: Dp = Dp.Unspecified

  private fun mount(f: ChatVmFixture) {
    rule.setContent {
      rootView = LocalView.current
      CompositionLocalProvider(LocalTopOverlayInsetProbe provides { topInset = it }) {
        PampaiTheme(EngineSettings()) {
          SessionModalRoot(1L) {
            ChatRoute(
              bottomInset = 0.dp,
              backdrops = rememberChatBackdrops(),
              onChip = {},
              onOpenMenu = {},
              onOpenSettings = {},
              viewModel = f.vm,
            )
          }
        }
      }
    }
    rule.waitForIdle()
  }

  private fun setImeHeight(heightDp: Int) {
    rule.runOnUiThread {
      val px = (heightDp * rootView.resources.displayMetrics.density).toInt()
      ViewCompat.dispatchApplyWindowInsets(
        rootView,
        WindowInsetsCompat.Builder()
          .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
          .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
          .build(),
      )
    }
    repeat(10) {
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      rule.waitForIdle()
    }
  }

  @Test
  fun landscapeImeShortensTopVeil() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(
      ChatVmFixture.question(100, "Domanda di prova"),
      ChatVmFixture.answer(101, 100, "Risposta di prova."),
    )
    mount(f)
    val fullInset = topInset
    assertTrue("velo iniziale valido: $fullInset", fullInset > 60.dp)

    setImeHeight(200)
    val shortInset = topInset
    // La coda passa da 64,4 dp (1,4 * 46) a 9,2 dp (0,2 * 46): risparmio atteso ~55,2 dp.
    val reduction = fullInset.value - shortInset.value
    assertTrue("in orizzontale con IME il velo si accorcia ($fullInset -> $shortInset, -$reduction dp)", reduction >= 50f)

    val composer = rule.onNodeWithTag("aria-composer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val insetPx = with(rule.density) { shortInset.toPx() }
    assertTrue("il composer (${composer.top} px) resta sotto il velo accorciato ($insetPx px)", composer.top >= insetPx - 1f)

    setImeHeight(0)
    assertEquals("chiusa la tastiera il velo torna intero", fullInset.value, topInset.value, 0.5f)
  }

  @Test
  @Config(qualifiers = "w400dp-h860dp-xxhdpi")
  fun portraitImeKeepsFullTopVeil() {
    val f = ChatVmFixture(context)
    f.messages.value = listOf(
      ChatVmFixture.question(100, "Domanda di prova"),
      ChatVmFixture.answer(101, 100, "Risposta di prova."),
    )
    mount(f)
    val fullInset = topInset
    setImeHeight(300)
    assertEquals("in verticale con spazio sufficiente il velo resta intero", fullInset.value, topInset.value, 0.5f)
  }
}
