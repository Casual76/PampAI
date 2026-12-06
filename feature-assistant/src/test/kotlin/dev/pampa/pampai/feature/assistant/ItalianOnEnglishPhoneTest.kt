package dev.pampa.pampai.feature.assistant

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.robolectric.RuntimeEnvironment
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.transfer.live.TransferNotificationPhrases
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PA-08 · PampAI in italiano su un telefono in inglese (`en-rUS`). Prima di `PampaiLanguage` le parole che l'engine dice da
 * se' seguivano il telefono: «Back» accanto ai testi di PampAI in italiano, il foglio del consenso e le frasi delle notifiche
 * in inglese. Ogni prova ha il suo controllo: senza `PampaiLanguage` lo stesso Context e' davvero in inglese.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS", application = Application::class)
class ItalianOnEnglishPhoneTest {
  @get:Rule val compose = createEmptyComposeRule()

  /** Un'attivita' come `MainActivity`: le risorse in italiano da `attachBaseContext`. */
  class ItalianActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
      super.attachBaseContext(newBase)
      PampaiLanguage.applyTo(this, newBase)
    }
  }

  private val app: Application get() = RuntimeEnvironment.getApplication()
  private lateinit var before: Locale

  @Before fun ricorda() {
    before = Locale.getDefault()
  }

  @After fun rimetti() = Locale.setDefault(before)

  @Test fun `FluidLanguage of context - italiano coi Context di PampAI`() {
    assertEquals("il telefono e' davvero in inglese", FluidLanguage.English, FluidLanguage.of(app))
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(PampaiLanguage.wrap(app)))
    val activity = Robolectric.buildActivity(ItalianActivity::class.java).setup().get()
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(activity))
  }

  @Test fun `FluidLanguage current - la lingua del processo, anche dopo un cambio di configurazione`() {
    assertEquals(FluidLanguage.English, FluidLanguage.current)
    PampaiLanguage.install(app)
    assertEquals(FluidLanguage.Italian, FluidLanguage.current)
    // Android la riporta a quella del telefono a ogni cambio di configurazione: l'Application la rimette.
    Locale.setDefault(Locale.US)
    PampaiLanguage.applyDefault()
    assertEquals(FluidLanguage.Italian, FluidLanguage.current)
  }

  @Test fun `da Android 13 la lingua dell'app nel sistema e' l'italiano`() {
    PampaiLanguage.install(app)
    assertEquals("it", app.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags())
  }

  @Test fun `una notifica - le frasi dell'engine nella lingua del processo`() {
    val english = TransferNotificationPhrases.of(FluidLanguage.current).title
    PampaiLanguage.install(app)
    val italian = TransferNotificationPhrases.of(FluidLanguage.current).title
    assertEquals(TransferNotificationPhrases.of(FluidLanguage.Italian).title, italian)
    assertNotEquals("prima era in inglese", italian, english)
  }

  @Test fun `il foglio del consenso di un'app - la domanda in italiano`() {
    val ask = AiAssistConsent.Step.Ask(packageName = "dev.pampa.prova", appName = "Prova", askApp = true, askPage = false)
    assertEquals("prima era in inglese", ask.question(FluidLanguage.English), ask.question)
    PampaiLanguage.install(app)
    assertEquals(ask.question(FluidLanguage.Italian), ask.question)
  }

  @Test fun `un testo dell'engine in Compose - Indietro, non Back`() {
    assertEquals("Back", FluidLabels.fromResources(app.resources).back)
    val activity = Robolectric.buildActivity(ItalianActivity::class.java).setup().get()
    activity.setContent {
      PampaiTheme(EngineSettings()) {
        Text(LocalFluidLabels.current.back + " · " + fluidLanguage().tag)
      }
    }
    compose.onNodeWithText("Indietro · it").assertExists()
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-rIT", application = Application::class)
  fun `C9 - su telefono gia' in italiano it-IT non sovrascrive applicationLocales`() {
    val manager = app.getSystemService(LocaleManager::class.java)
    assertTrue("applicationLocales parte vuoto su telefono italiano", manager.applicationLocales.isEmpty)
    PampaiLanguage.install(app)
    assertTrue("su it-IT applicationLocales deve restare vuoto: '${manager.applicationLocales.toLanguageTags()}'",
      manager.applicationLocales.isEmpty)
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(app))
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-rCH", application = Application::class)
  fun `C9 - su telefono gia' in italiano it-CH non sovrascrive applicationLocales`() {
    val manager = app.getSystemService(LocaleManager::class.java)
    assertTrue(manager.applicationLocales.isEmpty)
    PampaiLanguage.install(app)
    assertTrue("su it-CH applicationLocales deve restare vuoto: '${manager.applicationLocales.toLanguageTags()}'",
      manager.applicationLocales.isEmpty)
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(app))
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-rIT", application = Application::class)
  fun `C9 - su telefono italiano con applicationLocales non italiano rimette it`() {
    val manager = app.getSystemService(LocaleManager::class.java)
    manager.applicationLocales = LocaleList.forLanguageTags("en")
    PampaiLanguage.install(app)
    assertEquals("it", manager.applicationLocales.toLanguageTags())
  }

  @Test
  @Config(sdk = [31], qualifiers = "en-rUS", application = Application::class)
  fun `C9 - sotto Android 13 (API 31) su telefono inglese tutto e' in italiano`() {
    assertEquals("il telefono API 31 e' davvero in inglese", FluidLanguage.English, FluidLanguage.of(app))
    assertEquals(FluidLanguage.English, FluidLanguage.current)
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(PampaiLanguage.wrap(app)))

    val activity = Robolectric.buildActivity(ItalianActivity::class.java).setup().get()
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(activity))

    PampaiLanguage.install(app)
    assertEquals(FluidLanguage.Italian, FluidLanguage.current)
    Locale.setDefault(Locale.US)
    PampaiLanguage.applyDefault()
    assertEquals(FluidLanguage.Italian, FluidLanguage.current)

    assertEquals(TransferNotificationPhrases.of(FluidLanguage.Italian).title, TransferNotificationPhrases.of(FluidLanguage.current).title)
    val ask = AiAssistConsent.Step.Ask(packageName = "dev.pampa.prova", appName = "Prova", askApp = true, askPage = false)
    assertEquals(ask.question(FluidLanguage.Italian), ask.question)

    activity.setContent {
      PampaiTheme(EngineSettings()) {
        Text(LocalFluidLabels.current.back + " · " + fluidLanguage().tag)
      }
    }
    compose.onNodeWithText("Indietro · it").assertExists()
  }
}
