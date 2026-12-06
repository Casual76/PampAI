package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.di.writeAtomically
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I segni «fatto» dei passi dell'avvio (secondo giro della F12.pampai.1a, Sol N4 e N6): un file tutto
 * loro, scritto in modo atomico; un segno vale solo dopo una scrittura riuscita sul disco; la chiave
 * contiene il nome dell'archivio in uso. Robolectric per i file dell'app e per `android.util.Log`.
 *
 * La prima prova era rossa sul codice di `910cc27`, scritta su `PreferencesDataStartupMarks` (le
 * preferenze di Android, che aggiornano la memoria anche quando il disco rifiuta): «il segno non salvato
 * vale in memoria: Ready». Nel secondo giro quella classe non c'e' piu'; la scena e' la stessa, sul file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStartupMarksTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = File(context.filesDir, "pampai-passi.txt")

  /** Il disco: [works] falso, le scritture lanciano e il file resta com'era. */
  private class Disk(var works: Boolean) {
    val write: (File, String) -> Unit = { target, text ->
      if (!works) throw IOException("No space left on device (inventato)")
      writeAtomically(target, text)
    }
  }

  private class Step(override val key: String) : DataStartupStep {
    override val order: Int = 1
    val runs = AtomicInteger()

    override suspend fun run() {
      runs.incrementAndGet()
    }
  }

  @Before
  fun pulisci() {
    file.delete()
  }

  /**
   * Il disco rifiuta il segno: il passo e' fallito, e resta fallito anche al giro dopo nello stesso
   * processo (prima: il segno rimasto in memoria lo dava per fatto senza rifarlo) e dopo un riavvio.
   * Quando il disco torna a posto il passo si rifa' e il segno resta.
   */
  @Test
  fun `scrittura fallita - il segno non vale, nemmeno dopo`() = runBlocking {
    val disk = Disk(works = false)
    val marks = FileDataStartupMarks(file, disk.write)
    val step = Step("passaggio-inventato")
    val startup = DataStartup(setOf(step), marks, Dispatchers.IO)
    val key = "$PAMPAI_DB_NAME/passaggio-inventato"

    val first = startup.ensureStarted()
    assertTrue("$first", first is DataStartupState.Failed)
    val second = startup.ensureStarted()
    assertTrue("il segno non salvato vale in memoria: $second", second is DataStartupState.Failed)
    assertEquals(2, step.runs.get())
    assertFalse(marks.isDone(key))
    assertFalse("dopo un riavvio", FileDataStartupMarks(file, disk.write).isDone(key))

    // Il disco torna a posto: il giro dopo rifa' il passo (idempotente) e stavolta il segno resta.
    disk.works = true
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(3, step.runs.get())
    assertTrue(FileDataStartupMarks(file, disk.write).isDone(key))
  }

  /**
   * I segni sono dell'archivio in uso: dopo «Ricomincia con un archivio nuovo» il passo «una volta» si
   * rifa' sull'archivio nuovo, e il segno di quello vecchio resta suo.
   */
  @Test
  fun `archivio nuovo - i passi ripartono`() = runBlocking {
    val step = Step("passaggio-inventato")
    var archive = PAMPAI_DB_NAME
    fun startup() = DataStartup(setOf(step), FileDataStartupMarks(file), Dispatchers.IO) { archive }

    assertEquals(DataStartupState.Ready, startup().ensureStarted())
    assertEquals(DataStartupState.Ready, startup().ensureStarted())
    assertEquals("un riavvio sullo stesso archivio rifa' il passo", 1, step.runs.get())

    archive = "pampai-2.db"
    assertEquals(DataStartupState.Ready, startup().ensureStarted())
    assertEquals("l'archivio nuovo non ha rifatto il passo", 2, step.runs.get())
    val marks = FileDataStartupMarks(file)
    assertTrue(marks.isDone("$PAMPAI_DB_NAME/passaggio-inventato"))
    assertTrue(marks.isDone("pampai-2.db/passaggio-inventato"))
  }

  /** Un file dei segni che non si legge ferma il giro: meglio fermarsi che rifare o saltare un passo a caso. */
  @Test
  fun `segni illeggibili - il giro si ferma`() = runBlocking {
    file.parentFile!!.mkdirs()
    file.writeText("una riga senza senso inventata\n")
    val step = Step("passaggio-inventato")

    val state = DataStartup(setOf(step), FileDataStartupMarks(file), Dispatchers.IO).ensureStarted()

    assertTrue("$state", state is DataStartupState.Failed)
    assertEquals(0, step.runs.get())
    assertEquals("una riga senza senso inventata\n", file.readText())
  }
}
