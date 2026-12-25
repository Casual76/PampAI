package dev.pampa.pampai.core.assistant.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposal
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.pampa.pampai.core.assistant.db.MemoryDao
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.tools.aria.DimenticaTool
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2.0.1 · Giro «azioni che non si annullano»: un ricordo si perde solo se la persona ha detto si' a quel ricordo.
 * U3 («Dimentica» prende solo cio' che mostra) e U6 («Dimentica tutto» fermato a meta' non tocca i ricordi nuovi).
 * Tutti i dati sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RicordiPersiTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var db: PampaiDatabase
  private lateinit var bg: CoroutineScope

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }

  @After
  fun tearDown() {
    bg.cancel()
    db.close()
  }

  private suspend fun EngineHarness.scrivi(testo: String) =
    memory.remember(AiMemoryProposal(testo), AiMemorySource.Manual, confirmed = true).memory!!

  /** Fa «Dimentica [parole]» dicendo si' a ogni domanda; torna le domande viste. */
  private suspend fun EngineHarness.dimentica(parole: String, risposta: Boolean = true): List<PendingConfirmation> {
    val viste = CopyOnWriteArrayList<PendingConfirmation>()
    val chi = bg.launch { gate.current.filterNotNull().collect { viste += it; gate.resolve(it.id, risposta) } }
    DimenticaTool().run(buildJsonObject { put("testo", parole) }, toolContext(newChat()))
    chi.cancelAndJoin()
    return viste
  }

  private suspend fun EngineHarness.testi() = memory.listAiMemories().map { it.text }

  @Test
  fun u3DimenticaUnaParolaNonPrendeLeParoleCheLaContengono() = runBlocking {
    val h = EngineHarness(context, db, bg)
    h.scrivi("Abita a Roma vicino al parco finto")
    h.scrivi("La sera legge un romanzo giallo")
    h.scrivi("Colleziona cromature di biciclette")
    h.dimentica("Roma")
    assertEquals(listOf("Colleziona cromature di biciclette", "La sera legge un romanzo giallo"), h.testi().sorted())
  }

  @Test
  fun u3LaConfermaMostraIRicordiCheSiPerdono() = runBlocking {
    val h = EngineHarness(context, db, bg)
    h.scrivi("Abita a Roma vicino al parco finto")
    h.scrivi("A Roma ha un cugino immaginario")
    val viste = h.dimentica("Roma", risposta = false)
    assertEquals(1, viste.size)
    val domanda = viste.single().let { it.title + "\n" + it.detail.orEmpty() }
    assertTrue(domanda, domanda.contains("Abita a Roma vicino al parco finto"))
    assertTrue(domanda, domanda.contains("A Roma ha un cugino immaginario"))
    assertEquals("Ha detto no: restano", 2, h.testi().size)
  }

  /** Quello che la domanda non puo' mostrare non si cancella; e quello cambiato dopo la domanda nemmeno. */
  @Test
  fun u3SiCancellaSoloCioCheSiEVisto() = runBlocking {
    val h = EngineHarness(context, db, bg)
    repeat(9) { h.scrivi("Roma inventata numero $it") }
    assertTrue("troppi: niente domanda", h.dimentica("Roma").isEmpty())
    assertEquals(9, h.testi().size)

    val primo = h.memory.listAiMemories().first { it.text.endsWith("0") }
    val visti = h.memory.matching("numero 0")
    assertEquals(listOf(primo.id), visti.map { it.id })
    h.memory.correct(primo.id, "Roma corretta a mano numero 0")
    assertEquals("il si' valeva per il testo di prima", 0, h.memory.forgetShown(visti))
    assertEquals(9, h.testi().size)
  }

  @Test
  fun u6DimenticaTuttoFermatoAMetaNonTogliePiuTardiIRicordiNuovi() = runBlocking {
    val dentro = CompletableDeferred<Unit>()
    val via = CompletableDeferred<Unit>()
    val vero = db.memories()
    // Room occupato: la cancellazione aspetta, e intanto la persona preme Stop.
    val lento = object : MemoryDao by vero {
      override suspend fun markAllForgotten() {
        dentro.complete(Unit)
        via.await()
        vero.markAllForgotten()
      }
    }
    val deposito = AiMemoryStore.inMemory()
    val registro = MemoryJournal(null)
    val memoria = MemoryRepository(MemoryVault({ AiMemoryBook.open(deposito) }, registro), lento, db.durable())
    memoria.remember(AiMemoryProposal("Ricordo di prima inventato"), AiMemorySource.Manual, confirmed = true)

    val turno = bg.launch { memoria.forgetAll() }
    dentro.await()
    turno.cancel()
    via.complete(Unit)
    turno.join()
    memoria.remember(AiMemoryProposal("Ricordo nuovo inventato"), AiMemorySource.Manual, confirmed = true)
    val prima = memoria.listAiMemories().map { it.text }
    assertTrue("$prima", "Ricordo nuovo inventato" in prima)

    // Il telefono si riavvia: stesso deposito, stesso registro.
    val riaperta = MemoryRepository(MemoryVault({ AiMemoryBook.open(deposito) }, registro), vero, db.durable())
    assertEquals("Il si' valeva per i ricordi di allora", listOf("Ricordo nuovo inventato"), riaperta.listAiMemories().map { it.text })
  }

  @Test
  fun u6SeIlRegistroNonSiScriveUnRicordoAccettatoRestaDavvero() = runBlocking {
    val file = File(context.noBackupFilesDir, "registro-prova.json").apply { parentFile?.mkdirs() }
    var scritto = ""
    val vero = db.memories()
    // Il comando e' fatto, ma nel registro non si riesce piu' a scrivere: li' resta «Dimentica tutto».
    val dao = object : MemoryDao by vero {
      override suspend fun markAllForgotten() {
        vero.markAllForgotten()
        scritto = file.readText()
        assertTrue(file.delete() && File(file, "occupato").mkdirs())
      }
    }
    val deposito = AiMemoryStore.inMemory()
    val memoria = MemoryRepository(MemoryVault({ AiMemoryBook.open(deposito) }, MemoryJournal(file)), dao, db.durable())
    memoria.remember(AiMemoryProposal("Ricordo di prima inventato"), AiMemorySource.Manual, confirmed = true)
    runCatching { memoria.forgetAll() }
    val accettato = runCatching {
      memoria.remember(AiMemoryProposal("Ricordo nuovo inventato"), AiMemorySource.Manual, confirmed = true).memory != null
    }.getOrDefault(false)

    assertTrue(scritto, scritto.contains(MemoryIntent.FORGET_ALL))
    file.deleteRecursively()
    file.writeText(scritto)
    val riaperta = MemoryRepository(MemoryVault({ AiMemoryBook.open(deposito) }, MemoryJournal(file)), vero, db.durable())
    assertEquals("un ricordo accettato non sparisce dopo", accettato, riaperta.listAiMemories().any { it.text == "Ricordo nuovo inventato" })
  }
}
