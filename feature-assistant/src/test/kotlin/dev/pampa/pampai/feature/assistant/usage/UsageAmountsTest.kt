package dev.pampa.pampai.feature.assistant.usage

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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
    callerApp: String?,
    costUsd: Double?,
    costSource: String?,
    kind: String = RicevuteFoto.CONSUMO,
  ) = UsageEventEntity(
    atMillis = atMillis,
    provider = provider.id,
    model = model,
    kind = kind,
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

  private fun waitMain(condition: () -> Boolean) = rule.waitUntil(15_000) {
    rule.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  @Test
  fun consumiPerAppSenzaZeriFalsi() {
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

      // 1. Solo costi non noti (incluso foto con costSource = null e costUsd = 0.0!) e da verificare: MAI «0 $» o «0,00 USD».
      runBlocking {
        db.usageEvents().insert(
          photoEvent(now - 3_000L, ProviderId.OPENROUTER, "google/gemini-2.5-flash-image", GALLERY, 0.0, null),
        )
        db.usageEvents().insert(
          photoEvent(now - 2_000L, ProviderId.OPENROUTER, "google/gemini-2.5-flash-image", GALLERY, null, OrigineCosto.IGNOTO),
        )
        db.usageEvents().insert(
          photoEvent(now - 1_000L, ProviderId.GEMINI, "gemini-3.1-flash-lite-image", AiAssistPolicy.KeyboardPackage, null, OrigineCosto.INCERTO),
        )
      }

      rule.setContent {
        val loaded by vm.summary.collectAsState()
        PampaiTheme(EngineSettings()) {
          UsageScreen(
            summary = loaded ?: UsageSummary(),
            ready = loaded != null,
            period = UsagePeriod.DAY,
            onPeriod = {},
            onSetDailyCap = {},
            onClear = {},
            onBack = {},
          )
        }
      }
      waitMain { vm.summary.value?.requests == 3 }
      rule.waitForIdle()
      val initialAmounts = checkNotNull(vm.summary.value?.amounts)
      assertEquals("foto con costSource=null e 0.0 deve contare come ignoto, mai gratuito", 2, initialAmounts.unknownCount)
      assertEquals("nessun gratuito falso per foto 0.0 senza costSource", 0, initialAmounts.freeCount)
      assertEquals(1, initialAmounts.uncertainCount)

      rule.onAllNodesWithText("0 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("costi non noti/incerti non devono mai apparire come 0 $", it.isEmpty())
      }
      rule.onAllNodesWithText("0,00", substring = true).fetchSemanticsNodes().let {
        assertTrue("costi non noti/incerti non devono mai apparire come 0,00", it.isEmpty())
      }
      rule.onAllNodesWithText("2 costi non noti", substring = true).fetchSemanticsNodes().let {
        assertTrue("devono comparire «2 costi non noti» (foto 0.0/null + foto IGNOTO)", it.isNotEmpty())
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
      runBlocking {
        db.usageEvents().insert(
          photoEvent(now - 500L, ProviderId.OPENROUTER, "google/gemini-2.5-flash-image", GALLERY, 0.05, OrigineCosto.DICHIARATO),
        )
        db.usageEvents().insert(
          photoEvent(now - 400L, ProviderId.GEMINI, "gemini-3.1-flash-lite-image", GALLERY, 0.04, OrigineCosto.STIMATO),
        )
        db.usageEvents().insert(
          photoEvent(now - 300L, ProviderId.OPENROUTER, "black-forest-labs/flux:free", AiAssistPolicy.KeyboardPackage, 0.0, OrigineCosto.GRATUITO),
        )
      }
      waitMain { vm.summary.value?.requests == 6 }
      rule.waitForIdle()

      val summaryAllFive = checkNotNull(vm.summary.value)
      assertEquals("Speso include solo gli importi dichiarati, mai le stime", 0.05, summaryAllFive.paidUsd, 1e-6)
      val gallery = summaryAllFive.apps.first { it.callerApp == GALLERY }
      val keyboard = summaryAllFive.apps.first { it.callerApp == AiAssistPolicy.KeyboardPackage }
      assertEquals(0.05, gallery.billedUsd, 1e-6)
      assertEquals(0.0, keyboard.billedUsd, 1e-6)

      // 2b. Combinazioni legacy non-foto (CORRECT, STT/Groq, OpenRouter, Gemini CHAT) mantengono la classificazione attesa.
      runBlocking {
        db.usageEvents().insert(
          photoEvent(now - 250L, ProviderId.GEMINI, "gemini-correct", "dev.pampa.pampanotes", 0.02, null, kind = "CORRECT"),
        )
        db.usageEvents().insert(
          photoEvent(now - 200L, ProviderId.OPENROUTER, "or/chat", null, 0.03, null, kind = "CHAT"),
        )
        db.usageEvents().insert(
          photoEvent(now - 150L, ProviderId.GEMINI, "gemini-chat", null, 0.01, null, kind = "CHAT"),
        )
        db.usageEvents().insert(
          photoEvent(now - 100L, ProviderId.GROQ, "whisper-large-v3", null, 0.0, null, kind = "STT"),
        )
      }
      waitMain { vm.summary.value?.requests == 10 }
      rule.waitForIdle()
      val mixedAmounts = checkNotNull(vm.summary.value?.amounts)
      assertEquals("dichiarato: 0,05 foto + 0,02 CORRECT + 0,03 OpenRouter", 0.10, mixedAmounts.declaredUsd, 1e-6)
      assertEquals("stimato: 0,04 foto + 0,01 Gemini CHAT", 0.05, mixedAmounts.estimatedUsd, 1e-6)
      assertEquals("gratuiti: 1 foto GRATUITO + 1 Groq STT 0.0", 2, mixedAmounts.freeCount)
      assertEquals("ignoti: 1 foto 0.0/null + 1 foto IGNOTO", 2, mixedAmounts.unknownCount)
      assertEquals("incerti: 1 foto INCERTO", 1, mixedAmounts.uncertainCount)

      rule.onAllNodesWithText("0,10 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire il dichiarato 0,10 $", it.isNotEmpty())
      }
      rule.onAllNodesWithText("0,15", substring = true).fetchSemanticsNodes().let {
        assertTrue("stima (0,05) e dichiarato (0,10) non devono mai sommarsi in 0,15", it.isEmpty())
      }
      rule.onAllNodesWithText("Stimato 0,05 $", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire lo stimato separato «Stimato 0,05 $»", it.isNotEmpty())
      }
      rule.onAllNodesWithText("gratuito", substring = true, ignoreCase = true).fetchSemanticsNodes().let {
        assertTrue("deve comparire l'uso gratuito", it.isNotEmpty())
      }
      rule.onAllNodesWithText("2 costi non noti", substring = true).fetchSemanticsNodes().let {
        assertTrue("deve restare visibile «2 costi non noti»", it.isNotEmpty())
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
      shadowOf(Looper.getMainLooper()).idle()
      db.close()
    }
  }
}
