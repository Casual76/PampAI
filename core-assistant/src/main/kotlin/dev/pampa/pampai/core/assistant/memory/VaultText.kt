package dev.pampa.pampai.core.assistant.memory

import android.system.ErrnoException
import android.system.OsConstants
import dev.antigravity.fluidengine.vault.VaultSection
import java.io.FileNotFoundException
import java.io.IOException

/**
 * 2.0.1 · U1: il testo del file [name], o null **solo se il file non c'e' davvero**. `FileInputStream` usa la stessa
 * [FileNotFoundException] anche per un file che c'e' ma per un attimo non si apre (troppi file aperti, permesso negato):
 * letta come «non c'e'», chi chiama ripartirebbe da vuoto e alla prima scrittura coprirebbe quello che la persona aveva.
 */
internal suspend fun VaultSection.readTextOrNull(name: String): String? {
  val file = file(name)
  return try {
    file.read().toString(Charsets.UTF_8)
  } catch (e: FileNotFoundException) {
    // Su Android la causa dice il perche' vero: solo ENOENT e' «non c'e'». Le altre cause fermano anche a file non visibile.
    val reason = (e.cause as? ErrnoException)?.errno
    if (file.exists || (reason != null && reason != OsConstants.ENOENT)) throw IOException("il file c'e' ma non si apre", e)
    null
  }
}
