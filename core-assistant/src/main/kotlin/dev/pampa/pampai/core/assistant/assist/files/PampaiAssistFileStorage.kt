package dev.pampa.pampai.core.assistant.assist.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileStorage
import dev.pampa.pampai.core.assistant.db.lastSetAsideMillis
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F12.pampai.4b · L'archivio delle copie dei file delle chat di PampAI (`filesDir/assist_attachments/`), al posto di
 * `DirectoryAiAssistFileStorage` dell'engine, che ignora l'esito di una cancellazione (P-15, `BR/AiAssistChats.kt:139`).
 *
 * - `tmp/` i temporanei dei file in arrivo (`.part`), `kept/` le copie tenute (`.bin`): **nomi a caso** in base64url,
 *   mai il nome del file dell'utente (SEC-35).
 * - [keep] sposta il temporaneo fra le copie; se la rinomina non riesce (filesystem diversi) copia, porta i byte sul
 *   disco, controlla la lunghezza e solo allora toglie il temporaneo; una copia a meta' (un errore durante la copia) va
 *   via subito (L9).
 * - [delete] accetta solo file dentro lo spazio delle copie, col loro percorso vero (un percorso fuori, anche con `..`,
 *   o una cartella come `kept/` e' una `IOException`, L9); se il file non se ne va **segna il percorso** in
 *   `assist_pending_deletes` e lancia, cosi' l'ospite dell'engine conserva il percorso e riprova; se non si riesce
 *   nemmeno a segnarlo lancia [CopyNotQueuedException]. Una cancellazione riuscita (o un file gia' sparito) toglie il segno.
 * - [retryPendingDeletes] riprova le cancellazioni segnate (anche dopo un riavvio), [sweepOrphans] toglie le copie che
 *   nessuna chat tiene piu', ma non quelle appena create (la grazia di [orphanGraceMillis]: la copia nasce un attimo
 *   prima della sua chat), [cleanTemps] i temporanei all'avvio.
 *
 * Niente log: un percorso o un nome non ci finisce mai.
 */
@Singleton
class PampaiAssistFileStorage internal constructor(
  val root: File,
  private val pending: AssistPendingDeletes,
  private val clock: () -> Long = System::currentTimeMillis,
  private val remover: (File) -> Unit = { Files.deleteIfExists(it.toPath()) },
  private val orphanGraceMillis: Long = ORPHAN_GRACE_MILLIS,
  /** Quando la persona ha messo da parte l'archivio di prima, o null se mai (U7). */
  private val setAsideAt: () -> Long? = { null },
) : AiAssistFileStorage {

  @Inject constructor(@ApplicationContext context: Context, store: AssistChatStore) :
    this(File(context.filesDir, ROOT), store, setAsideAt = { lastSetAsideMillis(context) })

  private val random = SecureRandom()

  val keptDir: File get() = File(root, KEPT)
  val tempDir: File get() = File(root, TMP)

  private fun name(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(12).also { random.nextBytes(it) })

  override fun newTemp(): File {
    tempDir.mkdirs()
    while (true) {
      val f = File(tempDir, name() + ".part")
      if (!f.exists()) return f
    }
  }

  override fun keep(temp: File): File {
    keptDir.mkdirs()
    var target = File(keptDir, name() + ".bin")
    while (target.exists()) target = File(keptDir, name() + ".bin")
    if (!temp.renameTo(target)) {
      try {
        val length = temp.length()
        temp.inputStream().use { input ->
          FileOutputStream(target).use { out ->
            input.copyTo(out)
            out.flush()
            // Al disco se il filesystem lo permette; la lunghezza si controlla comunque prima di togliere il temporaneo.
            runCatching { out.fd.sync() }
          }
        }
        if (target.length() != length) throw IOException("copia incompleta")
      } catch (t: Throwable) {
        // L9: niente copie a meta' fra le tenute.
        runCatching { target.delete() }
        throw t
      }
      runCatching { temp.delete() }
    }
    target.setLastModified(clock())
    return target
  }

  override fun delete(path: String) {
    val f = inside(path)
    val failure = try {
      remover(f)
      null
    } catch (e: IOException) {
      e
    } catch (e: SecurityException) {
      e
    }
    if (failure != null || f.exists()) {
      try {
        pending.addPending(f.path, (failure ?: IOException()).let { it::class.java.simpleName })
      } catch (e: Exception) {
        throw CopyNotQueuedException(e)
      }
      throw IOException("copia non tolta: da riprovare", failure)
    }
    runCatching { pending.removePending(f.path) }
  }

  override fun cleanTemps() {
    tempDir.listFiles()?.forEach { runCatching { Files.deleteIfExists(it.toPath()) } }
  }

  /** Riprova le cancellazioni segnate; toglie il segno solo a file davvero sparito. Restituisce quante ne restano. */
  fun retryPendingDeletes(): Int {
    var left = 0
    for (path in pending.pendingPaths()) {
      val outside = runCatching { inside(path) }.isFailure
      if (outside) {
        // Un percorso fuori dallo spazio delle copie non si tocca mai: il segno si toglie e basta.
        pending.removePending(path)
        continue
      }
      if (runCatching { delete(path) }.isFailure) left++
    }
    return left
  }

  /**
   * Toglie le copie di `kept/` che nessuna chat tiene ([referencedPaths]), tranne quelle appena create. Una che non se ne
   * va resta in `assist_pending_deletes`. Restituisce quante ne ha tolte.
   *
   * 2.0.1 · U7: le copie nate prima di «Ricomincia con un archivio nuovo» sono dell'archivio messo da parte, che resta
   * intero: si tengono per la loro durata normale ([SET_ASIDE_KEEP_MILLIS]). Se lo stato dell'archivio non si legge, lancia.
   */
  fun sweepOrphans(referencedPaths: Set<String>): Int {
    val referenced = referencedPaths.mapNotNullTo(HashSet()) { runCatching { File(it).canonicalPath }.getOrNull() }
    val now = clock()
    val setAside = setAsideAt()?.takeIf { now - it < SET_ASIDE_KEEP_MILLIS }
    var removed = 0
    keptDir.listFiles()?.forEach { f ->
      if (!f.isFile) return@forEach
      if (f.canonicalPath in referenced) return@forEach
      if (now - f.lastModified() < orphanGraceMillis) return@forEach
      if (setAside != null && f.lastModified() <= setAside) return@forEach
      if (runCatching { delete(f.path) }.isSuccess) removed++
    }
    return removed
  }

  /**
   * Il file di [path] col suo percorso vero (L9: quello controllato e' quello che si usa), solo se sta dentro lo spazio
   * delle copie e non e' una cartella.
   */
  private fun inside(path: String): File {
    val base = root.canonicalFile
    val f = File(path).canonicalFile
    if (!f.path.startsWith(base.path + File.separator)) throw IOException("copia fuori dalla cartella")
    if (f.isDirectory) throw IOException("una cartella non e' una copia")
    return f
  }

  companion object {
    const val ROOT = "assist_attachments"
    private const val KEPT = "kept"
    private const val TMP = "tmp"

    /** Una copia piu' giovane di cosi' puo' ancora aspettare la sua chat (§ 8.1: la copia e poi la voce). */
    const val ORPHAN_GRACE_MILLIS: Long = 10L * 60_000L

    /** U7 · Quanto si tengono le copie di un archivio messo da parte: 30 giorni, come una copia che nessuno usa piu'. */
    private const val SET_ASIDE_KEEP_MILLIS = 30L * 24 * 60 * 60 * 1000
  }
}

/** L9: una copia che non e' andata via e che non si e' riusciti nemmeno a segnare in `assist_pending_deletes`. */
class CopyNotQueuedException(cause: Throwable) : IOException("copia non tolta e non segnata", cause)
