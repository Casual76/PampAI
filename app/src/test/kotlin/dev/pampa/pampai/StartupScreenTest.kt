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
    val failed = DataStartupState.Failed("database", "Non c'e' abbastanza spazio libero (inventato)")
    assertEquals(StartupScreen.Failed("Non c'e' abbastanza spazio libero (inventato)"), startupScreen(failed, waitedLong = false))
    assertEquals(StartupScreen.Failed("Non c'e' abbastanza spazio libero (inventato)"), startupScreen(failed, waitedLong = true))
  }

  @Test
  fun `le pagine vere solo con i dati pronti`() {
    assertEquals(StartupScreen.Ready, startupScreen(DataStartupState.Ready, waitedLong = false))
  }

  @Test
  fun `un archivio rovinato offre anche di ricominciare`() {
    val damaged = DataStartupState.Failed("database", "Le conversazioni salvate sono rovinate (inventato)", freshStart = true)
    assertEquals(StartupScreen.Failed("Le conversazioni salvate sono rovinate (inventato)", freshStart = true), startupScreen(damaged, waitedLong = false))
    val busy = DataStartupState.Failed("database", "Le conversazioni sono occupate (inventato)")
    assertEquals(StartupScreen.Failed("Le conversazioni sono occupate (inventato)", freshStart = false), startupScreen(busy, waitedLong = true))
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
}
