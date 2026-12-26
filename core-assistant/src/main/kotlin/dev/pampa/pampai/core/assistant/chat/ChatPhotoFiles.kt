package dev.pampa.pampai.core.assistant.chat

import java.io.File

/** La fotocamera, l'editor e la domanda a voce tengono i propri file fino alla consegna. A processo finito tornano tutti pulibili. */
object ChatPhotoFiles {
  private val active = mutableSetOf<File>()

  @Synchronized fun create(dir: File, prefix: String): File {
    dir.mkdirs()
    val before = System.currentTimeMillis() - 60 * 60 * 1000L
    dir.listFiles()?.filter { it.lastModified() < before }?.forEach { deleteIfIdle(it, File::delete) }
    return File.createTempFile(prefix, ".jpg", dir).also(::keep)
  }

  /** Anche quando Android riapre l'app con la fotocamera ancora davanti. */
  @Synchronized fun keep(file: File) { active += file }

  @Synchronized fun finish(file: File) {
    active -= file
    file.delete()
  }

  @Synchronized internal fun deleteIfIdle(file: File, delete: (File) -> Boolean): Boolean {
    if (file in active) return true
    // Durante l'esportazione l'editor scrive accanto al ritaglio, poi lo sostituisce.
    if (file.name.endsWith(".tmp") && active.any { it.parentFile == file.parentFile && file.name.startsWith(".${it.name}.") }) return true
    return delete(file)
  }
}
