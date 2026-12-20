package dev.pampa.pampai.feature.assistant.usage

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.27a · Tappa 5: Consumi per app, servizio e modello senza zeri falsi.
 * Verifica tutte e 5 le origini di costo (`DICHIARATO`, `STIMATO`, `GRATUITO`, `IGNOTO`, `INCERTO`),
 * separazione netta tra dichiarato e stimato, assenza di falsi `0 $`/`0,00` per costi ignoti/incerti,
 * e assenza di voci foto in `assist_history`, `memories` e `conversations`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
class UsageAmountsTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun photoEvent(
    atMillis: Long,
    provider: ProviderId,
    model: String,
    callerApp: String,
    costUsd: Double?,
    costSource: String,
  ) = UsageEventEntity(
    atMillis = atMillis,
    provider = provider.id,
    model = model,
    kind = RicevuteFoto.CONSUMO,
    promptTokens = 120,
    completionTokens = 80,
    costUsd = costUsd,
    audioSeconds = null,
    durationMillis = 420L,
    error = null,
    rateLimited = false,
    remainingRequests = null,
    remainingTokens = null,
    conversationId = null,
    callerApp = callerApp,
    costSource = costSource,
  )

  private companion object {
    const val GALLERY = "dev.pampa.mycloudgallery"
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun consumiPerAppSenzaZeriFalsi() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val db = Room.inMemoryDatabaseBuilder(
      ApplicationProvider.getApplicationContext(),
      PampaiDatabase::class.java,
    ).allowMainThreadQueries().build()
    val store = ViewModelStore()
    try {
      val now = System.currentTimeMillis()
      val repo = UsageRepository(db.usageEvents())
      val vm = UsageViewModel(repo)
      store.put("usage-photo", vm)

      // 1. Solo costi non noti e da verificare: MAI «0 $» o «0,00 USD» da nessuna parte.
      val summaryOnlyMissing = runBlocking {
        db.usageEvents().insert(
          photoEvent(now - 2_000L, ProviderId.OPENROUTER, "google/gemini-2.5-flash-image", GALLERY, null, OrigineCosto.IGNOTO),
        )
        db.usageEvents().insert(
          photoEvent(now - 1_000L, ProviderId.GEMINI, "gemini-3.1-flash-lite-image", AiAssistPolicy.KeyboardPackage, null, OrigineCosto.INCERTO),
        )
        withTimeout(5_000L) { vm.summary.filterNotNull().first { it.requests == 2 } }
      }

      var shownSummary by mutableStateOf(summaryOnlyMissing)
      rule.setContent {
        PampaiTheme(EngineSettings()) {
          UsageScreen(
            summary = shownSummary,
            ready = true,
            period = UsagePeriod.DAY,
            onPeriod = {},
            onSetDailyCap = {},
            onClear = {},
            onBack = {},
          )
        }
      }
      rule.waitForIdle()

      rule.onAllNodesWithText("0 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("costi non noti/incerti non devono mai apparire come 0 $", it.isEmpty())
      }
      rule.onAllNodesWithText("0,00", substring = true).fetchSemanticsNodes().let {
        assertTrue("costi non noti/incerti non devono mai apparire come 0,00", it.isEmpty())
      }
      rule.onAllNodesWithText("Costo non noto", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire «Costo non noto»", it.isNotEmpty())
      }
      rule.onAllNodesWithText("Addebito da verificare", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire «Addebito da verificare»", it.isNotEmpty())
      }
      rule.onAllNodesWithText("modifica foto", substring = true).fetchSemanticsNodes().let {
        assertTrue("il tipo IMAGE_EDIT deve apparire come «modifica foto»", it.isNotEmpty())
      }
      rule.onNodeWithText("MyCloud Gallery").assertExists()
      rule.onNodeWithText("Fluid Keyboard").assertExists()

      // 2. Tutte e 5 le origini insieme: dichiarato 0,05 USD separato da stimato 0,04 USD, gratuito, ignoto e incerto.
      val summaryAllFive = runBlocking {
        db.usageEvents().insert(
          photoEvent(now - 500L, ProviderId.OPENROUTER, "google/gemini-2.5-flash-image", GALLERY, 0.05, OrigineCosto.DICHIARATO),
        )
        db.usageEvents().insert(
          photoEvent(now - 400L, ProviderId.GEMINI, "gemini-3.1-flash-lite-image", GALLERY, 0.04, OrigineCosto.STIMATO),
        )
        db.usageEvents().insert(
          photoEvent(now - 300L, ProviderId.OPENROUTER, "black-forest-labs/flux:free", AiAssistPolicy.KeyboardPackage, 0.0, OrigineCosto.GRATUITO),
        )
        withTimeout(5_000L) { vm.summary.filterNotNull().first { it.requests == 5 } }
      }

      assertEquals("Speso include solo gli importi dichiarati, mai le stime", 0.05, summaryAllFive.paidUsd, 1e-6)
      val gallery = summaryAllFive.apps.first { it.callerApp == GALLERY }
      val keyboard = summaryAllFive.apps.first { it.callerApp == AiAssistPolicy.KeyboardPackage }
      assertEquals(0.05, gallery.billedUsd, 1e-6)
      assertEquals(0.0, keyboard.billedUsd, 1e-6)

      rule.runOnIdle { shownSummary = summaryAllFive }
      rule.waitForIdle()

      rule.onAllNodesWithText("0,05 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire il dichiarato 0,05 $", it.isNotEmpty())
      }
      rule.onAllNodesWithText("0,09", substring = true).fetchSemanticsNodes().let {
        assertTrue("stima (0,04) e dichiarato (0,05) non devono mai sommarsi in 0,09", it.isEmpty())
      }
      rule.onAllNodesWithText("Stimato 0,04 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire lo stimato separato «Stimato 0,04 $»", it.isNotEmpty())
      }
      rule.onAllNodesWithText("gratuito", substring = true, ignoreCase = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire l'uso gratuito", it.isNotEmpty())
      }
      rule.onAllNodesWithText("Costo non noto", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve restare visibile «Costo non noto»", it.isNotEmpty())
      }
      rule.onAllNodesWithText("Addebito da verificare", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve restare visibile «Addebito da verificare»", it.isNotEmpty())
      }

      // 3. Nessuna voce foto in «Dalle app», ricordi o chat recenti.
      runBlocking {
        assertTrue("nessuna foto in assist_history", db.assistHistory().listAll().isEmpty())
        assertTrue("nessuna foto nei ricordi", db.memories().listAll().isEmpty())
        assertTrue("nessuna foto nelle conversazioni", db.conversations().latest() == null)
      }
    } finally {
      store.clear()
      db.close()
      Dispatchers.resetMain()
    }
  }
}
