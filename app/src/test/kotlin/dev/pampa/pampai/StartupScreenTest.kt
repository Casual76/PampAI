package dev.pampa.pampai

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La pagina d'avvio dell'Activity (correzioni della F12.pampai.1a): le pagine vere solo con i dati
 * usabili; prima niente per un secondo, poi «Sto preparando le conversazioni…»; con un fallimento il
 * perche' e «Riprova», mai le pagine (e quindi mai un DAO). Dal secondo giro non c'e' piu' lo stato
 * «degradato» (un database nuovo al posto di quello vero): con una causa che riprovare non fa passare
 * la pagina offre anche «Ricomincia con un archivio nuovo».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StartupScreenTest {

  @Test
  fun `il primo secondo niente, poi l'attesa`() {
    assertEquals(StartupScreen.Blank, startupScreen(DataStartupState.NotStarted, waitedLong = false))
    assertEquals(StartupScreen.Blank, startupScreen(DataStartupState.Running, waitedLong = false))
    assertEquals(StartupScreen.Waiting, startupScreen(DataStartupState.Running, waitedLong = true))
    assertEquals(StartupScreen.Waiting, startupScreen(DataStartupState.NotStarted, waitedLong = true))
  }

  @Test
  fun `un fallimento mostra il perche', subito`() {
    val failed = DataStartupState.Failed("database", "Non c'e' abbastanza spazio libero (inventato)", attempt = 1L)
    assertEquals(StartupScreen.Failed(failed), startupScreen(failed, waitedLong = false))
    assertEquals(StartupScreen.Failed(failed), startupScreen(failed, waitedLong = true))
  }

  @Test
  fun `le pagine vere solo con i dati pronti`() {
    assertEquals(StartupScreen.Ready, startupScreen(DataStartupState.Ready, waitedLong = false))
  }

  @Test
  fun `un archivio rovinato offre anche di ricominciare`() {
    val damaged = DataStartupState.Failed("database", "Le conversazioni salvate sono rovinate (inventato)", freshStart = true, attempt = 1L)
    assertEquals(StartupScreen.Failed(damaged), startupScreen(damaged, waitedLong = false))
    val busy = DataStartupState.Failed("database", "Le conversazioni sono occupate (inventato)", attempt = 2L)
    assertEquals(StartupScreen.Failed(busy), startupScreen(busy, waitedLong = true))
  }

  /** Quarto giro (terza verifica di Sol, B2): due tentativi con lo stesso messaggio producono StartupScreen.Failed distinti. */
  @Test
  fun `due tentativi con lo stesso messaggio - StartupScreen distinti`() = runBlocking {
    val failingStep = object : DataStartupStep {
      override val key = "database"
      override val order = 0
      override val once = false

      override suspend fun run() {
        throw DatabaseUnavailableException(DatabaseProblem.CORRUPT, "rovinato (inventato)")
      }
    }
    val marks = object : DataStartupMarks {
      override fun isDone(key: String) = false
      override fun markDone(key: String) = Unit
    }
    val startup = DataStartup(setOf(failingStep), marks, ApplicationProvider.getApplicationContext())

    val first = startup.ensureStarted()
    val second = startup.ensureStarted()

    assertNotEquals(
      "due tentativi con lo stesso messaggio producono lo stesso StartupScreen.Failed",
      startupScreen(first, waitedLong = false),
      startupScreen(second, waitedLong = false),
    )
  }

  /** Quarto giro (B2): il dialogo di conferma resta legato solo al fallimento esatto che lo ha aperto. */
  @Test
  fun `dialogTarget si chiude se cambia il fallimento o busy`() {
    val first = DataStartupState.Failed("database", "rovinato (inventato)", freshStart = true, attempt = 1L)
    val secondSameText = DataStartupState.Failed("database", "rovinato (inventato)", freshStart = true, attempt = 2L)
    val different = DataStartupState.Failed("database", "altro errore (inventato)", freshStart = true, attempt = 3L)

    assertSame(first, dialogTarget(askingFor = first, current = first, busy = false))
    assertNull("il dialogo non si chiude su un nuovo tentativo con lo stesso messaggio", dialogTarget(askingFor = first, current = secondSameText, busy = false))
    assertNull("il dialogo non si chiude su un fallimento diverso", dialogTarget(askingFor = first, current = different, busy = false))
    assertNull("il dialogo resta aperto mentre busy e' vero", dialogTarget(askingFor = first, current = first, busy = true))
    assertNull("il dialogo resta aperto senza fallimento corrente", dialogTarget(askingFor = first, current = null, busy = false))
  }
}
