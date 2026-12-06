package dev.pampa.pampai.core.assistant.startup

import android.content.SharedPreferences
import java.io.IOException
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
 * I segni «fatto» dei passi dell'avvio (correzioni della F12.pampai.1a, Opus M2): un `commit` che
 * torna falso e' un segno non salvato, quindi un passo fallito, che si rifa' al giro dopo.
 * Robolectric solo per `android.util.Log`, che l'avvio usa quando un passo fallisce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStartupMarksTest {

  /** Preferenze in memoria il cui `commit` dice [commits] (le scritture restano in memoria comunque). */
  private class FakePreferences(var commits: Boolean) : SharedPreferences {
    val values = mutableMapOf<String, Any?>()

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

      /** Un disco che rifiuta la scrittura: niente resta, e il commit lo dice. */
      override fun commit(): Boolean {
        if (commits) values.putAll(pending)
        return commits
      }

      override fun apply() {
        values.putAll(pending)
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

  @Test
  fun `un commit falso e' un segno non salvato e un passo fallito`() = runBlocking {
    val preferences = FakePreferences(commits = false)
    val marks = PreferencesDataStartupMarks { preferences }
    val step = Step("passaggio-inventato")

    val error = runCatching { marks.markDone("passaggio-inventato") }.exceptionOrNull()
    assertTrue("$error", error is IOException)
    assertFalse(marks.isDone("passaggio-inventato"))

    val startup = DataStartup(setOf(step), marks, Dispatchers.IO)
    val state = startup.ensureStarted()
    assertTrue("$state", state is DataStartupState.Failed)
    assertEquals("passaggio-inventato", (state as DataStartupState.Failed).step)

    // Il disco torna a posto: il giro dopo rifa' il passo (idempotente) e stavolta il segno resta.
    preferences.commits = true
    assertEquals(DataStartupState.Ready, startup.ensureStarted())
    assertEquals(2, step.runs.get())
    assertTrue(marks.isDone("passaggio-inventato"))
  }
}
