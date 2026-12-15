package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistException
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPreparedAudio
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribe
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeAttempt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribePart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeTemps
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Una sorgente audio aperta: il descrittore dell'app (l'URI concesso) o un pezzo gia' fatto. */
class TranscribeAudioSource(val fd: FileDescriptor, val length: Long, val close: () -> Unit = {})

/**
 * Il codec della trascrizione lunga. In PampAI e' [AndroidTranscribeCodec] (MediaExtractor e MediaCodec); nelle prove un
 * codec finto. Non vede mai il testo, non scrive log.
 */
interface TranscribeAudioCodec {
  fun compatible(source: TranscribeAudioSource, mime: String): Boolean

  /** La durata dell'audio, in millisecondi (dall'intestazione: costa poco). */
  fun durationMillis(source: TranscribeAudioSource): Long

  /**
   * Scrive in [out] l'intervallo che parte da [startMillis] e finisce al punto di taglio scelto da [cut] (che riceve i
   * silenzi trovati, in millisecondi assoluti, nella finestra da [windowStartMillis] a [windowEndMillis]); M4A AAC-LC mono
   * 16 kHz 48 kbps. Ritorna la fine vera del pezzo.
   */
  suspend fun encode(
    source: TranscribeAudioSource,
    startMillis: Long,
    windowStartMillis: Long,
    windowEndMillis: Long,
    cut: (silences: List<Long>) -> Long,
    out: File,
    last: Boolean = false,
  ): Long
}

/**
 * F12.pampai.5a · Il preparatore della trascrizione lunga (`AiAssistTranscribeTemps`, P-36a, Allegato B § 4): taglia
 * l'audio dell'app in pezzi di circa 10 minuti (±30 s sul silenzio piu' vicino, almeno 60 s salvo l'ultimo), li codifica
 * in M4A AAC-LC mono 16 kHz 48 kbps e li tiene in `noBackupFilesDir/transcribe/<lavoro>/`, fuori dai backup.
 *
 * - **Checkpoint cumulativo**: [prepare] riparte dalla fine di `job.parts` e aggiunge almeno un pezzo per giro, entro
 *   [budgetMillis] (l'engine ferma un giro dopo 120 s). `complete` solo dopo l'ultimo file rinominato.
 * - Ogni pezzo nasce in un temporaneo, si sincronizza e prende il nome vero con una rinomina atomica; SHA-256 e peso
 *   vanno nella parte (`fileKey` resta fuori dal protocollo).
 * - [split] divide un pezzo troppo grande una sola volta, dal suo file; [delete] toglie un pezzo o la cartella;
 *   [cleanOrphans] solo le cartelle senza un lavoro vivo.
 */
class PampaiTranscribeTemps(
  private val root: File,
  private val codec: TranscribeAudioCodec,
  private val open: (AiAssistTranscribeJob) -> TranscribeAudioSource,
  private val space: () -> Long = { root.apply { mkdirs() }.usableSpace },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val budgetMillis: Long = 60_000L,
  private val monotonic: () -> Long = { System.nanoTime() / 1_000_000L },
) : AiAssistTranscribeTemps {

  override fun availableBytes(): Long = runCatching { space() }.getOrDefault(0L)

  override suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio = withContext(io) {
    val request = requireNotNull(job.request)
    val audio = requireNotNull(job.audio)
    val started = monotonic()
    val source = open(job)
    try {
      // Peso o impronta diversi da quelli dichiarati all'accettazione: un altro file (Allegato B § 10), nessuna spesa.
      if (source.length != audio.bytes) throw AiAssistException(AiAssistError("audio_changed"))
      val fingerprint = fingerprint(source)
      if (audio.fingerprint != null && audio.fingerprint != fingerprint) throw AiAssistException(AiAssistError("audio_changed"))
      if (!codec.compatible(source, request.mime)) throw AiAssistException(AiAssistError("audio_unreadable"))
      var duration = codec.durationMillis(source)
      if (duration <= 0) throw AiAssistException(AiAssistError("audio_unreadable"))
      if (duration > AiAssistTranscribe.MaxDurationMillis) throw AiAssistException(AiAssistError("audio_too_long"))
      val dir = dir(job).apply { mkdirs() }
      val parts = job.parts.toMutableList()
      var start = parts.lastOrNull()?.endMillis ?: 0L
      while (start < duration) {
        currentCoroutineContext().ensureActive()
        if (parts.size > job.parts.size && monotonic() - started > budgetMillis) break
        val index = parts.size
        val name = "p$index.m4a"
        val target = File(dir, name)
        val temp = File(dir, "$name.tmp")
        temp.delete()
        var selected = 0L
        val end = codec.encode(
          source = source,
          startMillis = start,
          windowStartMillis = nextTarget(start, duration) - WINDOW,
          windowEndMillis = minOf(duration, nextTarget(start, duration) + WINDOW),
          cut = { silences -> nextCut(start, duration, silences).also { selected = it } },
          last = duration - start <= PIECE,
          out = temp,
        )
        if (end <= start || temp.length() == 0L || selected == 0L ||
          (end != selected && (selected != duration || kotlin.math.abs(end - selected) > END_TOLERANCE))) {
          throw AiAssistException(AiAssistError("audio_unreadable"))
        }
        if (selected == duration) duration = end
        if (duration > AiAssistTranscribe.MaxDurationMillis) throw AiAssistException(AiAssistError("audio_too_long"))
        sync(temp)
        if (!temp.renameTo(target)) throw IOException("rinomina non riuscita")
        parts += AiAssistTranscribePart(start, end, target.length(), name, sha256(target))
        start = end
      }
      AiAssistPreparedAudio(fingerprint, audio.bytes, request.mime, duration, parts, complete = start >= duration)
    } finally {
      runCatching { source.close() }
    }
  }

  override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart): List<AiAssistTranscribePart> {
    if (part.split) return emptyList()
    val file = File(dir(job), part.fileKey)
    if (!valid(file, part)) return emptyList()
    val middle = part.startMillis + (part.endMillis - part.startMillis) / 2
    return runCatching {
      kotlinx.coroutines.runBlocking(io) {
        val stream = java.io.FileInputStream(file)
        val source = TranscribeAudioSource(stream.fd, file.length()) { stream.close() }
        try {
          val halves = mutableListOf<AiAssistTranscribePart>()
          var from = 0L
          val length = part.endMillis - part.startMillis
          for ((i, to) in listOf(middle - part.startMillis, length).withIndex()) {
            val name = part.fileKey.removeSuffix(".m4a") + "-$i.m4a"
            val target = File(file.parentFile, name)
            val temp = File(file.parentFile, "$name.tmp")
            temp.delete()
            val end = codec.encode(source, from, to, to, { to }, temp)
            check(end == to) { "meta' tagliata male" }
            sync(temp)
            if (!temp.renameTo(target)) throw IOException("rinomina non riuscita")
            halves += AiAssistTranscribePart(part.startMillis + from, part.startMillis + end, target.length(), name, sha256(target), split = true)
            from = end
          }
          halves.toList()
        } finally {
          source.close()
        }
      }
    }.getOrDefault(emptyList())
  }

  override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) {
    val dir = dir(job)
    if (part == null) dir.deleteRecursively() else if (part.fileKey.isNotEmpty()) File(dir, part.fileKey).delete()
  }

  override fun cleanOrphans(live: List<AiAssistTranscribeJob>) {
    val keep = live.mapTo(HashSet()) { key(it.packageName, it.jobId) }
    root.listFiles()?.filter { it.isDirectory && it.name !in keep }?.forEach { it.deleteRecursively() }
  }

  /** Il file di un pezzo, per il trascrittore. */
  fun file(attempt: AiAssistTranscribeAttempt): File = File(File(root, key(attempt.packageName, attempt.jobId)), attempt.part.fileKey)

  private fun dir(job: AiAssistTranscribeJob) = File(root, key(job.packageName, job.jobId))

  private fun sync(file: File) {
    FileOutputStream(file, true).use { it.fd.sync() }
  }

  internal companion object {
    const val PIECE = 600_000L
    const val END_TOLERANCE = 2_000L

    fun valid(file: File, part: AiAssistTranscribePart): Boolean = runCatching {
      file.isFile && file.length() == part.bytes && sha256(file) == part.sha256
    }.getOrDefault(false)

    const val WINDOW = 30_000L

    /** La cartella di un lavoro: un'impronta, mai il nome dell'app o l'id in chiaro. */
    fun key(packageName: String, jobId: String): String =
      MessageDigest.getInstance("SHA-256").digest("$packageName|$jobId".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(32)

    fun nextTarget(start: Long, duration: Long): Long = minOf(duration, start + PIECE)

    /** Il taglio dopo [start], come `AiAssistTranscribe.cuts`: l'ultimo pezzo va alla fine. */
    fun nextCut(start: Long, duration: Long, silences: List<Long>): Long {
      val rest = duration - start
      val relative = silences.map { it - start }.filter { it in 1 until rest }
      return start + AiAssistTranscribe.cuts(rest, relative)[1]
    }

    fun sha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(65_536)
        while (true) {
          val n = input.read(buffer)
          if (n <= 0) break
          digest.update(buffer, 0, n)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * L'impronta dell'audio come la calcola l'engine (`audioFingerprint`, interno al ponte): SHA-256 del primo e
     * dell'ultimo MiB e della lunghezza. Deve restare identica, o l'engine vede un `audio_changed`.
     */
    fun fingerprint(source: TranscribeAudioSource): String {
      val channel = java.io.FileInputStream(source.fd).channel
      return fingerprint(channel)
    }

    fun fingerprint(channel: FileChannel): String {
      val sha = MessageDigest.getInstance("SHA-256")
      val size = channel.size()
      val length = minOf(size, 1_048_576L).toInt()
      val buffer = ByteBuffer.allocate(65536)
      for (start in longArrayOf(0, size - length)) {
        var offset = 0
        while (offset < length) {
          buffer.clear()
          buffer.limit(minOf(buffer.capacity(), length - offset))
          val n = channel.read(buffer, start + offset)
          if (n <= 0) throw AiAssistException(AiAssistError("audio_changed"))
          sha.update(buffer.array(), 0, n)
          offset += n
        }
      }
      return sha.digest(ByteBuffer.allocate(8).putLong(size).array()).joinToString("") { "%02x".format(it) }
    }
  }
}
