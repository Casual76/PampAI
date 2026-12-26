package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.os.UserManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.vault.FluidVault
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import dev.pampa.pampai.core.assistant.db.readArchiveState
import dev.pampa.pampai.core.assistant.memory.MemoryVault
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** La 2.0.x scrive entrambi i segni di D1. Solo quello della scelta segue le impostazioni sul nuovo telefono. */
class PhoneTransferStep internal constructor(
  private val context: Context,
  private val vault: () -> FluidVault,
) : DataStartupStep {
  @Inject constructor(@ApplicationContext context: Context) : this(context, { FluidVault.get(context) })

  override val key = "phone_transfer"
  override val order = 5 // Prima di D1, che ricrea il file dei passi, e del passaggio dei ricordi.
  override val once = false

  override suspend fun run() {
    try {
      if (!Files.notExists(File(context.filesDir, FileDataStartupMarks.FILE).toPath(), LinkOption.NOFOLLOW_LINKS)) return
      val choices = context.getSharedPreferences(FreeOnlyStartupStep.PREFS, Context.MODE_PRIVATE)
      if (!choices.getBoolean(FreeOnlyStartupStep.WRITTEN, false)) return
      if (context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return
      val dir = context.getDatabasePath(PAMPAI_DB_NAME).parentFile ?: return
      val archive = readArchiveState(dir).inUse
      val file = vault().section(MemoryVault.sectionFor(archive)).file(AiMemoryStore.DefaultFile).file
      // notExists richiede assenza certa: un errore di accesso non basta. Non apriamo né scriviamo il libro.
      if (!Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return
      val prefs = context.getSharedPreferences(MemoryMigrationStartupStep.PREFS_NAME, Context.MODE_PRIVATE)
      if (!prefs.edit().putBoolean(PENDING, true).commit()) Log.w(TAG, "Avviso di ripristino non salvato")
    } catch (e: Exception) {
      // Un problema con l'avviso non deve impedire l'apertura delle chat.
      Log.w(TAG, "Avviso di ripristino non salvato: ${e.javaClass.simpleName}")
    }
  }

  companion object {
    private const val TAG = "PhoneTransfer"
    private const val PENDING = "avvisoTelefonoNuovo"
    private val delivery = Mutex()

    /** Un avvio in background o una chat chiusa prima della consegna lasciano l'avviso in attesa. */
    suspend fun showIfPending(context: Context, show: suspend () -> Boolean): Unit = delivery.withLock {
      val pending = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(MemoryMigrationStartupStep.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.takeIf { it.getBoolean(PENDING, false) }
      } ?: return@withLock
      if (show()) {
        val saved = withContext(NonCancellable + Dispatchers.IO) { pending.edit().remove(PENDING).commit() }
        if (!saved) Log.w(TAG, "Consegna dell'avviso non salvata")
      }
    }
  }
}
