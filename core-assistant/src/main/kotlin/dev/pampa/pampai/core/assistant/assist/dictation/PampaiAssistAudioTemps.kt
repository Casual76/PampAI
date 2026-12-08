package dev.pampa.pampai.core.assistant.assist.dictation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAudioTemps
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4c · Spazio temporaneo per l'audio in arrivo della dettatura (`noBackupFilesDir/dictation`):
 * - escluso dai backup cloud (mai `filesDir` ne' `cacheDir`);
 * - nomi casuali base64url (128 bit `SecureRandom`) con estensione **`.wav`** (critico per `GroqProvider.kt:59`,
 *   che invia `fileName = audio.name` nel multipart verso Groq Whisper API); mai `opId`, pacchetto o testo nel nome;
 * - [cleanTemps] rimuove solo i file dentro la cartella dedicata, senza mai uscirne ne' loggare percorsi (SEC-35).
 */
@Singleton
class PampaiAssistAudioTemps internal constructor(val dir: File) : AiAssistAudioTemps {

  @Inject constructor(@ApplicationContext context: Context) : this(File(context.noBackupFilesDir, DIR))

  private val random = SecureRandom()

  private fun randomName(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(RANDOM_BYTES).also { random.nextBytes(it) }) + EXT

  override fun newTemp(): File {
    dir.mkdirs()
    while (true) {
      val candidate = File(dir, randomName())
      if (!candidate.exists()) return candidate
    }
  }

  override fun cleanTemps() {
    if (!dir.isDirectory) return
    val base = runCatching { dir.canonicalFile }.getOrNull() ?: return
    val prefix = base.path + File.separator
    dir.listFiles().orEmpty().forEach { entry ->
      runCatching {
        val canonical = entry.canonicalFile
        if (canonical.path.startsWith(prefix) && !canonical.isDirectory) {
          Files.deleteIfExists(canonical.toPath())
        }
      }
    }
  }

  companion object {
    const val DIR = "dictation"
    private const val EXT = ".wav"
    private const val RANDOM_BYTES = 16
  }
}
