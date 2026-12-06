package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.ARCHIVE_STATE_FILE
import dev.pampa.pampai.core.assistant.db.DatabaseProblem
import dev.pampa.pampai.core.assistant.db.DatabaseRecovery
import dev.pampa.pampai.core.assistant.db.DatabaseUnavailableException
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.db.startFreshArchive
import dev.pampa.pampai.core.assistant.di.openDatabase
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il terzo giro della F12.pampai.1a (la verifica di Neon, D1): «Ricomincia con un archivio nuovo» in fila
 * con l'avvio dei dati. Il database dell'app e' un singleton: il primo archivio che si apre resta aperto
 * per tutto il processo. Se il cambio d'archivio e un giro dell'avvio si incrociano, l'app scrive in un
 * archivio mentre lo stato ne indica un altro, e al riavvio riparte vuota.
 *
 * Le prove usano solo le firme che c'erano gia' (`FreshStart`, `DataStartup`, `startFreshArchive`,
 * `openDatabase`), cosi' compilano sul codice di `4bf90a1`. L'incrocio si mette in scena nel punto in cui
 * `confirm` chiede la cartella dei database, subito prima di scrivere lo stato. Tutte le righe sono inventate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FreshStartRaceTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val dir: File get() = context.getDatabasePath(PAMPAI_DB_NAME).parentFile!!

  /**
   * Il passo del database come lo vede l'app: il primo archivio che si apre resta quello del processo
   * (il singleton di Hilt); finche' [failing] l'apertura si ferma con un archivio rovinato.
   */
  private inner class Database : DataStartupStep {
    override val key: String = "database"
    override val order: Int = 0
    override val once: Boolean = false

    @Volatile var failing = true

    @Volatile var opened: String? = null

    override suspend fun run() {
      if (opened != null) return
      val name = readArchiveState(dir).inUse
      if (failing) throw DatabaseUnavailableException(DatabaseProblem.CORRUPT, "rovinato (inventato)")
      opened = name
    }
  }

  @Before
  fun pulisci() {
    assertTrue("percorso troppo lungo per Windows (${dir.path.length}): accorcia il nome della prova", dir.path.length + 54 < 260)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun startup(database: Database) = DataStartup(setOf(database), MemoryMarks(), Dispatchers.IO, { readArchiveState(dir).inUse })

  /**
   * L'avvio fallisce e offre di ricominciare. La persona dice si'; proprio mentre il cambio parte, un altro
   * (un worker, la sessione, «Riprova») chiede l'avvio dei dati, e stavolta l'archivio di prima si apre.
   * Prima: l'altro apriva `pampai.db`, poi il cambio scriveva `pampai-2.db` nello stato, e il giro dopo
   * tornava «pronto» sull'archivio gia' aperto. Ora il cambio e i giri vanno in fila: l'archivio aperto e'
   * sempre quello dello stato.
   */
  @Test
  fun `ricomincia e un giro insieme - un archivio solo`() = runBlocking {
    val database = Database()
    val startup = startup(database)
    val failed = startup.ensureStarted()
    assertTrue("$failed", failed is DataStartupState.Failed && failed.freshStart)
    database.failing = false
    val other = CountDownLatch(1)
    var crossed = false
    val fresh = FreshStart(
      {
        if (!crossed) {
          crossed = true
          thread {
            runBlocking { startup.ensureStarted() }
            other.countDown()
          }
          // Il tempo per finire, se niente lo ferma.
          other.await(1, TimeUnit.SECONDS)
        }
        dir
      },
      DatabaseRecovery(context),
      startup,
      now = { 5_000L },
    )

    fresh.confirm("rovinato (inventato)")
    assertTrue("l'altro giro non e' finito", other.await(10, TimeUnit.SECONDS))

    val inUse = readArchiveState(dir).inUse
    assertEquals("l'archivio aperto non e' quello dello stato (aperto ${database.opened}, nello stato $inUse)", inUse, database.opened)
    assertEquals(DataStartupState.Ready, startup.state.value)
  }

  /**
   * Due tocchi su «Ricomincia»: il secondo arriva mentre il primo sta cambiando archivio. Prima tutti e
   * due passavano il controllo, il primo apriva `pampai-2.db` e il secondo scriveva `pampai-3.db` nello
   * stato: al riavvio l'app ripartiva vuota su `pampai-3.db`. Ora il secondo trova il cambio gia' fatto e
   * non fa niente.
   */
  @Test
  fun `doppio si' - un archivio nuovo solo`() = runBlocking {
    val database = Database()
    val startup = startup(database)
    assertTrue(startup.ensureStarted() is DataStartupState.Failed)
    database.failing = false
    val second = CountDownLatch(1)
    var crossed = false
    lateinit var fresh: FreshStart
    fresh = FreshStart(
      {
        if (!crossed) {
          crossed = true
          thread {
            runBlocking { fresh.confirm("secondo tocco (inventato)") }
            second.countDown()
          }
          second.await(1, TimeUnit.SECONDS)
        }
        dir
      },
      DatabaseRecovery(context),
      startup,
      now = { 6_000L },
    )

    fresh.confirm("primo tocco (inventato)")
    assertTrue("il secondo tocco non e' finito", second.await(10, TimeUnit.SECONDS))

    val state = readArchiveState(dir)
    assertEquals("piu' di un archivio nuovo: $state", listOf(PAMPAI_DB_NAME), state.setAside.map { it.name })
    assertEquals("l'archivio aperto non e' quello dello stato ($state)", state.inUse, database.opened)
  }

  /**
   * Con un archivio aperto da Room lo stato non cambia, chiunque lo chieda: il cambio d'archivio sta
   * sotto lo stesso lucchetto dell'apertura e la rifiuta. Chiuso l'archivio, si puo'.
   */
  @Test
  fun `archivio aperto - lo stato non cambia sotto Room`() {
    val database = openDatabase(context, DatabaseRecovery(context))
    val error = try {
      runCatching { startFreshArchive(dir, "per sbaglio (inventato)", 1_000L) }.exceptionOrNull()
    } finally {
      database.close()
    }

    assertNotNull("lo stato e' cambiato con l'archivio aperto: ${readArchiveState(dir)}", error)
    assertFalse(File(dir, ARCHIVE_STATE_FILE).exists())
    assertEquals(PAMPAI_DB_NAME, readArchiveState(dir).inUse)
    assertEquals("pampai-2.db", startFreshArchive(dir, "dopo la chiusura (inventato)", 2_000L).inUse)
  }

  /**
   * Quarto giro (terza verifica di Sol, B2): due giri consecutivi con lo stesso errore devono
   * produrre due `Failed` distinti (`!=`) cosi' `StateFlow` non li confla se il collector salta
   * `Running`; `replaceArchive` rifiuta il primo e accetta il secondo.
   */
  @Test
  fun `due fallimenti uguali - distinti in StateFlow e replaceArchive`() = runBlocking {
    val database = Database()
    val startup = startup(database)
    val seen = java.util.Collections.synchronizedList(mutableListOf<DataStartupState.Failed>())
    val firstSeen = CompletableDeferred<Unit>()
    val resumeCollector = CompletableDeferred<Unit>()
    val secondSeen = CompletableDeferred<Unit>()

    val collector = launch(Dispatchers.Default) {
      startup.state.collect { state ->
        if (state is DataStartupState.Failed) {
          seen += state
          if (seen.size == 1) {
            firstSeen.complete(Unit)
            // Simula un collector UI che salta lo stato intermedio Running.
            resumeCollector.await()
          } else {
            secondSeen.complete(Unit)
          }
        }
      }
    }

    try {
      val first = startup.ensureStarted() as DataStartupState.Failed
      withTimeout(5_000) { firstSeen.await() }

      val second = startup.ensureStarted() as DataStartupState.Failed
      resumeCollector.complete(Unit)

      assertNotEquals("due tentativi con lo stesso errore sono uguali: StateFlow li confla", first, second)
      assertTrue("attempt deve essere crescente (${first.attempt} -> ${second.attempt})", second.attempt > first.attempt)
      withTimeout(5_000) { secondSeen.await() }
      assertEquals(listOf(first, second), seen.toList())

      database.failing = false
      val stale = startup.replaceArchive(first) { startFreshArchive(dir, first.notice, 7_000L) }
      assertTrue("replaceArchive con il primo fallimento doveva rispondere NotOffered: $stale", stale is ArchiveSwitch.NotOffered)

      val fresh = startup.replaceArchive(second) { startFreshArchive(dir, second.notice, 8_000L) }
      assertTrue("replaceArchive con il secondo fallimento doveva riuscire: $fresh", fresh is ArchiveSwitch.Done && fresh.state == DataStartupState.Ready)
    } finally {
      resumeCollector.complete(Unit)
      collector.cancel()
    }
  }
}
