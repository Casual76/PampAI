package dev.pampa.pampai.core.assistant.assist.dictation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAudioTemps
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4c · Spazio temporaneo per l'audio in arrivo della dettatura (`noBackupFilesDir/dictation`):
 * - escluso dai backup cloud (mai `filesDir` ne' `cacheDir`);
 * - creazione atomica ed esclusiva ([Files.createFile]) con nomi casuali base64url (128 bit `SecureRandom`) ed
 *   estensione **`.wav`** (critico per `GroqProvider.kt:59`); mai `opId`, pacchetto o testo nel nome;
 * - [cleanTemps] e [cleanStaleOrphans] operano tramite [Files.newDirectoryStream] senza seguire link simbolici
 *   (Sol #7), restituendo quanti residui non sono stati rimossi cosi' il worker periodico puo' riprovare.
 */
@Singleton
class PampaiAssistAudioTemps internal constructor(
  val dir: File,
  private val deleteEntry: (Path) -> Boolean = { path -> Files.deleteIfExists(path); !Files.exists(path, LinkOption.NOFOLLOW_LINKS) },
  private val lastModifiedOf: (Path) -> Long = { path -> Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis() },
) : AiAssistAudioTemps {

  @Inject constructor(@ApplicationContext context: Context) : this(File(context.noBackupFilesDir, DIR))

  private val random = SecureRandom()

  private fun randomName(): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(RANDOM_BYTES).also { random.nextBytes(it) }) + EXT

  override fun newTemp(): File {
    Files.createDirectories(dir.toPath())
    repeat(MAX_CREATE_ATTEMPTS) {
      val candidate = File(dir, randomName())
      try {
        Files.createFile(candidate.toPath())
        return candidate
      } catch (_: FileAlreadyExistsException) {
        // collisione rara: rigenera il nome
      }
    }
    throw IOException("impossibile creare un temporaneo audio univoco")
  }

  override fun cleanTemps() {
    cleanMatching { Match.YES }
  }

  private enum class Match { YES, NO, ERROR }

  /**
   * Pulisce tutti i temporanei nella cartella e restituisce quanti file sono rimasti per errore di eliminazione
   * (`-1` se la cartella non e' elencabile). Mai log con percorsi (SEC-35).
   */
  fun cleanTempsCount(): Int = cleanMatching { Match.YES }

  /**
   * Sol #7 + G2-07: riprova nel worker periodico i soli file audio orfani piu' vecchi di [minAgeMillis] (ben oltre il
   * tetto massimo di 155 s di una dettatura attiva), lasciando intatti eventuali temporanei di dettature in corso.
   * Un errore di lettura metadati (`getLastModifiedTime`) conta come residuo da riprovare (mai `audioLeft = 0`).
   * Restituisce quanti orfani non si sono potuti rimuovere (`-1` se la cartella non e' elencabile).
   */
  fun cleanStaleOrphans(nowMillis: Long, minAgeMillis: Long = STALE_ORPHAN_MILLIS): Int = cleanMatching { entry ->
    if (Files.isSymbolicLink(entry)) return@cleanMatching Match.YES
    val modified = try {
      lastModifiedOf(entry)
    } catch (_: Throwable) {
      return@cleanMatching Match.ERROR
    }
    if (nowMillis - modified >= minAgeMillis) Match.YES else Match.NO
  }

  private fun cleanMatching(predicate: (Path) -> Match): Int {
    val root = dir.toPath()
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return 0
    if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return -1
    var remaining = 0
    return try {
      Files.newDirectoryStream(root).use { stream ->
        for (entry in stream) {
          // Mai uscire dalla cartella e mai seguire symlink (elimina il link stesso, non il bersaglio).
          if (entry.parent != root) continue
          val isSymlink = Files.isSymbolicLink(entry)
          if (!isSymlink && Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) continue
          when (predicate(entry)) {
            Match.NO -> continue
            Match.ERROR -> {
              remaining++
              continue
            }
            Match.YES -> Unit
          }
          val removed = try {
            deleteEntry(entry)
          } catch (_: Throwable) {
            false
          }
          if (!removed && Files.exists(entry, LinkOption.NOFOLLOW_LINKS)) remaining++
        }
      }
      remaining
    } catch (_: Throwable) {
      -1
    }
  }

  companion object {
    const val DIR = "dictation"
    private const val EXT = ".wav"
    private const val RANDOM_BYTES = 16
    private const val MAX_CREATE_ATTEMPTS = 16

    /** 15 minuti: molto oltre il tetto complessivo (60+60+30+5 s) di qualunque dettatura attiva. */
    const val STALE_ORPHAN_MILLIS = 15 * 60_000L
  }
}
