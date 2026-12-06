package dev.pampa.pampai.core.assistant.di

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L'open helper di Room non cancella un database rovinato ([KeepCorruptOpenHelperFactory]). Il giro
 * intero (Room, `openDatabase`, la fermata, l'avviso) e' in `DatabaseDefectsTest`, `DatabaseBackupTest`
 * e `ArchiveSafetyTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeepCorruptOpenHelperTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val name = "apertura-di-prova.db"
  private val file: File get() = context.getDatabasePath(name)

  @Before
  fun pulisci() {
    file.parentFile!!.mkdirs()
    file.parentFile!!.listFiles()?.forEach { it.deleteRecursively() }
  }

  /**
   * Un file che non e' un database: SQLite dice «corrotto», Android chiama `onCorruption`. Con il
   * callback di serie il file si cancella e se ne apre uno vuoto (rossa, vedi il report della
   * F12.pampai.1a); qui l'apertura fallisce e il file resta com'era, byte per byte.
   */
  @Test
  fun `un file rovinato resta com'era e l'apertura fallisce`() {
    val damaged = ByteArray(8192) { (it % 251).toByte() }.also { it.fill(0x41, 0, 100) }
    file.writeBytes(damaged)
    val helper = KeepCorruptOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
        override fun onCreate(db: SupportSQLiteDatabase) = Unit
        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
      }).build(),
    )

    val error = runCatching { helper.writableDatabase }.exceptionOrNull()
    runCatching { helper.close() }

    assertNotNull("l'apertura doveva fallire", error)
    assertTrue("il file rovinato e' stato cancellato", file.exists())
    assertTrue("il file rovinato e' cambiato", file.readBytes().contentEquals(damaged))
  }
}
