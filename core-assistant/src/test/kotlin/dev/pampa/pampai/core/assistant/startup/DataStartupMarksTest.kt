package dev.pampa.pampai.core.assistant.startup

import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I segni «fatto» dei passi dell'avvio (secondo giro della F12.pampai.1a, Sol N6): un segno vale solo
 * dopo una scrittura riuscita sul disco. Robolectric solo per `android.util.Log`, che l'avvio usa
 * quando un passo fallisce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStartupMarksTest {

  /** Il disco delle preferenze: sopravvive al processo. [works] falso: le scritture non arrivano. */
  private class Disk(var works: Boolean) {
    val values = mutableMapOf<String, Any?>()
  }

  /**
   * Preferenze che fanno come quelle di Android (`SharedPreferencesImpl`): `commit` aggiorna prima la
   * memoria e poi prova il disco; se il disco rifiuta, la memoria resta aggiornata e `commit` dice falso.
   */
  private class FakePreferences(private val disk: Disk) : SharedPreferences {
    private val values = disk.values.toMutableMap()

    override fun getAll(): MutableMap<String, *> = values

    override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues

    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue

    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue

    override fun contains(key: String?): Boolean = values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    inner class Editor : SharedPreferences.Editor {
      private val pending = mutableMapOf<String, Any?>()

      override fun putString(key: String, value: String?) = apply { pending[key] = value }

      override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values }

      override fun putInt(key: String, value: Int) = apply { pending[key] = value }

      override fun putLong(key: String, value: Long) = apply { pending[key] = value }

      override fun putFloat(key: String, value: Float) = apply { pending[key] = value }

      override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }

      override fun remove(key: String) = apply { pending.remove(key) }

      override fun clear() = apply { pending.clear() }

      override fun commit(): Boolean {
        values.putAll(pending)
        if (disk.works) disk.values.putAll(values)
        return disk.works
      }

      override fun apply() {
        commit()
      }
    }
  }

  private class Step(override val key: String) : DataStartupStep {
    override val order: Int = 1
    val runs = AtomicInteger()

    override suspend fun run() {
      runs.incrementAndGet()
    }
  }

  /**
   * Il disco rifiuta il segno: il passo e' fallito, e resta fallito anche al giro dopo nello stesso
   * processo (prima: il segno rimasto in memoria lo dava per fatto senza rifarlo) e dopo un riavvio.
   * Quando il disco torna a posto il passo si rifa' e il segno resta.
   */
  @Test
  fun `scrittura fallita - il segno non vale, nemmeno dopo`() = runBlocking {
    val disk = Disk(works = false)
    val marks = PreferencesDataStartupMarks { FakePreferences(disk) }
    val step = Step("passaggio-inventato")
    val startup = DataStartup(setOf(step), marks, Dispatchers.IO)

    val first = startup.ensureStarted()
    assertTrue("$first", first is DataStartupState.Failed)
    val second = startup.ensureStarted()
    assertTrue("il segno non salvato vale in memoria: $second", second is DataStartupState.Failed)
    assertEquals(2, step.runs.get())
    assertFalse(marks.isDone("passaggio-inventato"))
    assertFalse("dopo un riavvio", PreferencesDataStartupMarks { FakePreferences(disk) }.isDone("passaggio-inventato"))

    // Il disco torna a posto: il giro dopo rifa' il passo (idempotente) e stavolta il segno resta.
    disk.works = true
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(3, step.runs.get())
    assertTrue(PreferencesDataStartupMarks { FakePreferences(disk) }.isDone("passaggio-inventato"))
  }
}
