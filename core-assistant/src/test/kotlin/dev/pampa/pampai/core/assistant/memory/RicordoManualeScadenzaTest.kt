package dev.pampa.pampai.core.assistant.memory

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Le regole della R39.5 viste da PampAI: un ricordo scritto a mano lo cambia solo la persona, e un si' vale per quello che la
 * domanda mostrava. U5 (E-316) · Nessuna scadenza da una proposta automatica con lo stesso testo.
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RicordoManualeScadenzaTest {
  private val giorno = 86_400_000L

  @Test
  fun u5UnaPropostaAutomaticaNonFaScadereUnRicordoScrittoAMano() = runBlocking {
    for (daSolo in listOf(false, true)) {
      var adesso = 1_800_000_000_000L
      val deposito = AiMemoryStore.inMemory()
      suspend fun apri() = AiMemoryBook.open(deposito, AiMemoryConfig(autoSave = daSolo), clock = { adesso })
      val libro = apri()
      libro.remember(AiMemoryProposal("Ha palestra ogni lunedi"), AiMemorySource.Manual, confirmed = true)
      libro.remember(AiMemoryProposal("Ha palestra ogni lunedi", expiresAtMillis = adesso + 2 * giorno), AiMemorySource.chat(1L), confirmed = false)
      assertNull("salva da solo=$daSolo: nessuno ha chiesto una scadenza", libro.memories.value.single().expiresAtMillis)
      adesso += 60 * giorno
      assertEquals("salva da solo=$daSolo", listOf("Ha palestra ogni lunedi"), apri().memories.value.map { it.text })
    }
  }

  /** U4 (E-317) · Se intanto il ricordo da sostituire e' cambiato, il primo si' rimostra la domanda e il secondo vale. */
  @Test
  fun u4UnSiSuUnaDomandaCambiataLaRimostra() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), PampaiDatabase::class.java).allowMainThreadQueries().build()
    try {
      val h = ResearchHarness(ApplicationProvider.getApplicationContext(), db, autoSave = false)
      val book = h.book()
      val roma = book.remember(AiMemoryProposal("Abita a Roma", key = "casa.citta"), AiMemorySource.Manual, confirmed = true).memory!!
      val ask = book.remember(AiMemoryProposal("Abita a Torino", key = "casa.citta"), AiMemorySource.chat(1L), confirmed = false).notice!!
      assertEquals("Abita a Roma", ask.previousText)
      book.correct(roma.id, "Abita a Roma solo il lunedi")

      val first = h.memory.answer(ask.id, accept = true)
      assertEquals(AiMemoryProposalResult.OutcomePending, first.result)
      assertEquals("Abita a Roma solo il lunedi", first.notice!!.previousText)
      assertEquals(listOf("Abita a Roma solo il lunedi"), book.memories.value.map { it.text })
      assertEquals(ask.id, book.pending.value.single().id)

      assertEquals(AiMemoryProposalResult.OutcomeUpdated, h.memory.answer(ask.id, accept = true).result)
      assertEquals(listOf("Abita a Torino"), book.memories.value.map { it.text })
      assertTrue(book.pending.value.isEmpty())
    } finally {
      db.close()
    }
  }
}
