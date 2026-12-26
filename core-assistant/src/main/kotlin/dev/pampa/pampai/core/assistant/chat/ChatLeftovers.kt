package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * 2.0.2 (engine E-333) · Quello che le chat lasciano sul telefono fuori dall'archivio, e che «Elimina tutto» non toccava:
 * - `cacheDir/fluid-map/`, le cartoline della mappa gia' disegnate dall'engine: fino a 240 immagini **centrate sul punto**.
 *   Il nome e' un'impronta, quindi non si sa di che chat sono;
 * - `filesDir/mbgl-offline.db`, l'archivio di MapLibre: le tessere scaricate e i loro indirizzi (la zona, non il punto);
 * - il resto di `cacheDir`: foto appena scattate, ritagli, audio, copertine. Le esportazioni le gestisce [ChatShareFiles].
 *
 * La memoria viva (mappe e copertine) sta in librerie che questo modulo non vede: la svuota [live], messa all'avvio da
 * `:feature-assistant` (`installLiveCaches`).
 *
 * Un file che non si toglie si annota per nome ([pendingFile]) e [retryPending] ci riprova all'avvio dopo: solo quei file, mai
 * le cartelle, che intanto possono contenere cose nuove.
 */
class ChatLeftovers internal constructor(private val context: Context, private val delete: (File) -> Boolean) {

  constructor(context: Context) : this(context, File::delete)

  /** Le memorie aperte del processo. Le copertine hanno un archivio aperto: si svuota da li', la cartella non si tocca. */
  interface LiveCaches {
    fun clearMaps()

    fun clearImages()
  }

  private val pendingFile: File get() = File(context.noBackupFilesDir, PENDING)

  /**
   * I luoghi guardati: le cartoline e l'archivio delle tessere. Sono condivisi fra le chat, quindi se ne va una e se ne vanno
   * tutti; le altre chat li rifanno da sole. Torna vero se non resta niente.
   */
  fun clearPlaces(): Boolean = clearChat(emptyList(), hadPlace = true)

  /** Una chat sola: gli allegati suoi e, se aveva luoghi, anche le mappe. */
  internal fun clearChat(attachments: List<File>, hadPlace: Boolean): Boolean {
    val live = !hadPlace || clearLive { it.clearMaps() }
    val places = if (hadPlace) placesLeft() else emptyList()
    return report(live, places + attachments.flatMap(::remove))
  }

  /** «Elimina tutto»: i luoghi, la cache tranne [KEEP] e gli allegati [others] delle chat cancellate. */
  fun clearAll(others: List<File> = emptyList()): Boolean {
    val live = clearLive { it.clearMaps() } and clearLive { it.clearImages() }
    val left = placesLeft() + context.cacheDir.listFiles().orEmpty().filter { it.name !in KEEP }.flatMap(::remove) + oldScans().flatMap(::remove) +
      others.flatMap(::remove)
    return report(live, left)
  }

  /** Una scansione aperta la toglie lo scanner quando si chiude; restano da togliere quelle lasciate da un processo finito. */
  private fun oldScans(): List<File> {
    val before = System.currentTimeMillis() - 60 * 60_000L
    return File(context.cacheDir, SCANS).listFiles().orEmpty().filter { scan -> scan.walk().all { it.lastModified() < before } }
  }

  /** All'avvio (su IO): i file che l'altra volta non si erano tolti. Vero se non ne resta nessuno. */
  fun retryPending(): Boolean = synchronized(lock) {
    val paths = runCatching { pendingFile.takeIf { it.exists() }?.readLines() }.getOrNull().orEmpty().filter { it.isNotBlank() }
    if (paths.isEmpty()) return@synchronized true
    val left = paths.map(::File).filter(::ours).flatMap(::remove)
    remember(left)
    left.isEmpty()
  }

  private fun clearLive(clear: (LiveCaches) -> Unit): Boolean =
    runCatching { live?.let(clear) }.onFailure { Log.w(TAG, "memoria non svuotata: ${it.javaClass.simpleName}") }.isSuccess

  private fun placesLeft(): List<File> =
    remove(File(context.cacheDir, MAPS)) + MAP_ARCHIVE.flatMap { remove(File(context.filesDir, it)) }

  /** Toglie [target] e torna i file che sono rimasti. */
  private fun remove(target: File): List<File> {
    if (!target.exists()) return emptyList()
    return target.walkBottomUp().filter { file ->
      val removed = try { ChatPhotoFiles.deleteIfIdle(file, delete) } catch (_: SecurityException) { false }
      !removed && file.isFile && file.exists()
    }.toList()
  }

  private fun report(live: Boolean, left: List<File>): Boolean {
    if (left.isNotEmpty()) {
      Log.w(TAG, "file rimasti: ${left.size}")
      synchronized(lock) { remember((pendingPaths() + left.map { it.path }).distinct().map(::File)) }
    }
    return live && left.isEmpty()
  }

  private fun pendingPaths(): List<String> = runCatching { pendingFile.takeIf { it.exists() }?.readLines() }.getOrNull().orEmpty()

  private fun remember(files: List<File>) {
    try {
      if (files.isEmpty()) pendingFile.delete() else pendingFile.writeText(files.joinToString("\n") { it.path })
    } catch (e: IOException) {
      Log.w(TAG, "file rimasti non annotati: ${e.javaClass.simpleName}")
    }
  }

  /** Solo dentro le cartelle dell'app: la nota e' un file, e un file si puo' rovinare. */
  private fun ours(file: File): Boolean {
    val path = runCatching { file.canonicalPath }.getOrNull() ?: return false
    return listOf(context.cacheDir, context.filesDir).any { path.startsWith(it.canonicalPath + File.separator) }
  }

  companion object {
    private const val TAG = "ChatLeftovers"
    private const val PENDING = "da-togliere.txt"

    /** `FluidMapSnapshots` dell'engine: scritta a mano, questo modulo non vede `engine-map`. */
    internal const val MAPS = "fluid-map"

    /** `ScanFiles` dell'engine: una cartella per ogni scansione. */
    internal const val SCANS = "fluid-scan"

    /** `FileSource` di MapLibre 13, coi file di servizio di SQLite. */
    internal val MAP_ARCHIVE = listOf("mbgl-offline.db", "mbgl-offline.db-wal", "mbgl-offline.db-shm", "mbgl-offline.db-journal")

    /**
     * Quello che in `cacheDir` resta: `image_cache` e' l'archivio aperto di Coil (lo svuota [LiveCaches.clearImages]) e
     * `engine_updates` l'APK di un aggiornamento che forse si sta scaricando, senza niente della persona.
     */
    internal val KEEP = setOf("image_cache", "engine_updates", ChatShareFiles.FOLDER, ChatShareFiles.INDEX, SCANS)

    private val lock = Any()

    /** Chi svuota le memorie del processo; null nelle prove e finche' l'app non parte. */
    @Volatile var live: LiveCaches? = null

    private const val LEFT = "qualche file è rimasto sul telefono. Chiudi e riapri PampAI: ci riprovo."
    const val SOMETHING_LEFT = "Le chat sono cancellate, ma $LEFT"
    internal const val CHAT_FILE_LEFT = "La chat è cancellata, ma $LEFT"
  }
}
