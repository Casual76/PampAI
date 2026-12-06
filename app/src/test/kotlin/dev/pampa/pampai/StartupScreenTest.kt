package dev.pampa.pampai

import dev.pampa.pampai.core.assistant.startup.DataStartupState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * La pagina d'avvio dell'Activity (correzioni della F12.pampai.1a): le pagine vere solo con i dati
 * usabili; prima niente per un secondo, poi «Sto preparando le conversazioni…»; con un fallimento il
 * perche' e «Riprova», mai le pagine (e quindi mai un DAO). Dal secondo giro non c'e' piu' lo stato
 * «degradato» (un database nuovo al posto di quello vero): con una causa che riprovare non fa passare
 * la pagina offre anche «Ricomincia con un archivio nuovo».
 */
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
}
