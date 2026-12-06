package dev.pampa.pampai.core.assistant.reminders

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il registro durevole dei rinvii dei promemoria (secondo giro della F12.pampai.1a, Sol N9): una riga per
 * (id, azione), senza doppioni; un riavvio la ritrova; si toglie solo quella giusta; un file illeggibile
 * vale «nessuna» e non fa cadere niente. Il giro intero (rinvio e scadenza senza dati, i dati che
 * tornano, il testo consegnato) e' in `ReminderSnoozeTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PendingRemindersTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val file: File get() = File(context.filesDir, "promemoria-in-sospeso.txt")

  @Before
  fun pulisci() {
    file.delete()
  }

  @Test
  fun `niente doppioni, e un riavvio le ritrova`() {
    val pending = PendingReminders(context)
    pending.put(7, "rinvio", 1_000L)
    pending.put(7, "rinvio", 2_000L)
    pending.put(7, "scadenza", 3_000L)
    pending.put(8, "rinvio", 4_000L)

    val again = PendingReminders(context).all()

    assertEquals(
      listOf(PendingReminders.Entry(7, "rinvio", 2_000L), PendingReminders.Entry(7, "scadenza", 3_000L), PendingReminders.Entry(8, "rinvio", 4_000L)),
      again.sortedWith(compareBy({ it.id }, { it.action })),
    )
  }

  @Test
  fun `si toglie solo quella giusta`() {
    val pending = PendingReminders(context)
    pending.put(7, "rinvio", 1_000L)
    pending.put(7, "scadenza", 2_000L)
    pending.put(8, "rinvio", 3_000L)

    pending.remove(7, "rinvio")
    assertEquals(listOf(7L to "scadenza", 8L to "rinvio"), pending.all().map { it.id to it.action }.sortedBy { it.first })
    pending.remove(7)
    assertEquals(listOf(8L to "rinvio"), pending.all().map { it.id to it.action })
  }

  @Test
  fun `file illeggibile - nessuna, senza cadere`() {
    file.parentFile!!.mkdirs()
    file.writeText("una riga senza senso inventata\n")

    assertEquals(emptyList<PendingReminders.Entry>(), PendingReminders(context).all())
    PendingReminders(context).remove(7)
    assertEquals("una riga senza senso inventata\n", file.readText())
  }
}
