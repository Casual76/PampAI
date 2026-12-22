package dev.pampa.pampai.feature.assistant.usage

import android.database.sqlite.SQLiteException
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.usage.SpendCapCoordinator
import dev.pampa.pampai.core.assistant.usage.SpendCapStatus
import dev.pampa.pampai.core.assistant.usage.UsageEvent
import dev.pampa.pampai.core.assistant.usage.UsageRepository
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Consumi» mostra solo i numeri del periodo scelto, e un errore di lettura si chiama errore. Dalla pagina vera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h2400dp-xxhdpi")
class UsageHonestTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val owner = ViewModelStore()
  private val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

  /** Che cosa risponde il database per «Oggi» e per i periodi piu' lunghi. */
  private var today: Flow<List<UsageEvent>> = MutableStateFlow(emptyList())
  private var longer: Flow<List<UsageEvent>> = MutableStateFlow(emptyList())

  @After fun tearDown() = owner.clear()

  private fun events(count: Int) = List(count) {
    UsageEvent(System.currentTimeMillis(), ProviderId.GROQ, "modello-di-prova", "CHAT", 100, 50, 0.001, null, 200L, null, false, null, null)
  }

  private fun show(spendCap: SpendCapCoordinator? = null) {
    val repo = mockk<UsageRepository>(relaxed = true)
    every { repo.observeSince(any()) } answers { if (firstArg<Long>() >= todayStart) today else longer }
    val vm = UsageViewModel(repo, spendCap)
    owner.put("consumi", vm)
    rule.setContent { PampaiTheme(EngineSettings()) { SessionModalRoot(1L) { UsageRoute(onBack = {}, viewModel = vm) } } }
    settle()
  }

  /** La lettura passa da IO: si aspetta la frase, non un tempo. */
  private fun settle() = repeat(3) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }
  private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
  private fun waitFor(text: String) = rule.waitUntil(10_000) { settle(); count(text) > 0 }

  @Test fun changingPeriodNeverShowsTheOldEmptyOne() {
    val slow = MutableSharedFlow<List<UsageEvent>>(replay = 1)
    longer = slow
    show()
    waitFor(EMPTY)
    rule.onNodeWithText("30 giorni").performClick()
    settle()
    assertEquals("i 30 giorni non sono ancora arrivati", 0, count(EMPTY))
    assertEquals(0, count("token per ora"))
    assertEquals(1, count("Carico i consumi…"))
    // Il tetto non dipende dal periodo: non torna a caricare.
    assertEquals(1, count("Nessun limite configurato"))
    slow.tryEmit(events(7))
    waitFor("token per giorno")
    assertEquals(0, count("Carico i consumi…"))
    rule.onNodeWithText("7", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test fun monthNumbersNeverStayUnderToday() {
    longer = MutableStateFlow(events(7))
    show()
    waitFor(EMPTY)
    rule.onNodeWithText("30 giorni").performClick()
    waitFor("token per giorno")
    today = MutableSharedFlow()
    rule.onNodeWithText("Oggi").performClick()
    settle()
    assertEquals("i numeri del mese non stanno sotto «Oggi»", 0, count("token per giorno"))
    assertEquals(0, count("7 richieste"))
    assertEquals(1, count("Carico i consumi…"))
  }

  @Test fun readErrorSaysSoAndRetries() {
    var broken = true
    val rows = events(3)
    today = flow {
      if (broken) throw SQLiteException("disco di prova")
      emit(rows)
    }
    show()
    waitFor("Non sono riuscita a leggere i consumi.")
    assertEquals(0, count("Carico i consumi…"))
    assertEquals(0, count(EMPTY))
    assertEquals("mai il nome tecnico", 0, count("SQLite"))
    broken = false
    rule.onNodeWithText("Riprova").performClick()
    waitFor("token per ora")
    assertEquals(0, count("Non sono riuscita"))
  }

  @Test fun capReadErrorIsNotNoLimit() {
    var broken = true
    val cap = mockk<SpendCapCoordinator>(relaxed = true)
    every { cap.dayTicks } returns MutableStateFlow(0L)
    every { cap.observeStatus() } returns flow {
      if (broken) throw SQLiteException("disco di prova")
      emit(SpendCapStatus.Ok(4, 50, 8))
    }
    today = MutableStateFlow(events(3))
    show(cap)
    // I consumi si leggono lo stesso; il tetto non letto non diventa «nessun limite».
    waitFor("token per ora")
    waitFor("Non sono riuscita a leggere il tetto.")
    assertEquals(0, count("Nessun limite configurato"))
    assertEquals(0, count("Carico il tetto…"))
    broken = false
    rule.onNodeWithText("Riprova").performClick()
    waitFor("4 su 50")
    assertEquals(0, count("Non sono riuscita"))
  }

  private companion object {
    const val EMPTY = "Niente nel periodo"
  }
}
