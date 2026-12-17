package dev.pampa.pampai.prova

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F12.pampai.6d · Il copione `controllo`: le scritture falliscono solo durante la prossima domanda, poi tutto torna com'era. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CopioneControlloTest {

  @Test fun nextQuestionCannotWriteOnlyOnce() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val file = context.getDatabasePath("controllo-${System.nanoTime()}.db").also { it.parentFile?.mkdirs() }
    val flags = SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
    val running = MutableStateFlow(0)
    SQLiteDatabase.openDatabase(file.path, null, flags).use { app ->
      app.execSQL("CREATE TABLE prova (testo TEXT)")
      fun write(text: String) = runCatching { app.execSQL("INSERT INTO prova VALUES (?)", arrayOf(text)) }
      val locked = openForLock(file)
      val fault = async(Dispatchers.IO) { lockNextQuestion(locked, running) }
      assertTrue("prima dell'invio si scrive", write("controllo del campo").isSuccess)
      running.value = 1
      delay(500)
      assertTrue(write("domanda").exceptionOrNull() is SQLiteDatabaseLockedException)
      running.value = 0
      withTimeout(5_000) { fault.await() }
      locked.close()
      running.value = 1
      assertTrue("il reinvio passa", write("domanda").isSuccess)
      app.rawQuery("SELECT count(*) FROM prova", null).use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
    }
  }
}
