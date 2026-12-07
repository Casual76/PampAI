package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import java.io.File
import java.nio.file.Files
import javax.inject.Inject
import javax.inject.Singleton

/** F12.pampai.4b · Scheletro dell'archivio delle copie di PampAI. */
@Singleton
class PampaiAssistFileStorage internal constructor(
  val root: File,
  private val pending: AssistPendingDeletes,
  private val clock: () -> Long = System::currentTimeMillis,
  private val remover: (File) -> Unit = { Files.deleteIfExists(it.toPath()) },
  private val orphanGraceMillis: Long = ORPHAN_GRACE_MILLIS,
) : AiAssistFileStorage {

  @Inject constructor(@ApplicationContext context: Context, store: AssistChatStore) : this(File(context.filesDir, ROOT), store)

  val keptDir: File get() = File(root, "kept")
  val tempDir: File get() = File(root, "tmp")

  override fun newTemp(): File = TODO("F12.pampai.4b")
  override fun keep(temp: File): File = TODO("F12.pampai.4b")
  override fun delete(path: String): Unit = TODO("F12.pampai.4b")
  override fun cleanTemps(): Unit = TODO("F12.pampai.4b")
  fun retryPendingDeletes(): Int = TODO("F12.pampai.4b")
  fun sweepOrphans(referencedPaths: Set<String>): Int = TODO("F12.pampai.4b")

  companion object {
    const val ROOT = "assist_attachments"
    const val ORPHAN_GRACE_MILLIS: Long = 10L * 60_000L
  }
}
