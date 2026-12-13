package dev.pampa.pampai.core.assistant.chat

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.pampa.pampai.core.assistant.db.Message
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * F12.pampai.6b2 (§ 2.4, § 2.5) · I file della chat condivisa: ognuno in una cartella sua `chat-‹uuid›/‹nome›.md` sotto la
 * radice delle uscite dell'engine (`cacheDir/fluid-share/`, la stessa che il `FileProvider` di condivisione dell'engine
 * espone, `${applicationId}.fluid.share`, non esportato), mai in `/sdcard`. **Nel percorso non c'e' l'id della conversazione**
 * (chi riceve vede l'Uri): il legame cartella → conversazione sta in un indice **fuori** da `fluid-share/`
 * (`cacheDir/chat-share-index.json`).
 *
 * La regola [O]: si cancella tutto cio' che ha piu' di un'ora ([MAX_AGE_MILLIS]), e **subito** i file di una chat che non c'e'
 * piu' ([deleteFor]: la cancellazione, l'uscita da una temporanea) o di tutte ([deleteAll]). Le altre uscite dell'engine sotto
 * `fluid-share/` (cartelle che non cominciano con `chat-`) non si toccano.
 *
 * La cartella `"fluid-share"` e' scritta a mano ([FOLDER]): `core-assistant` non vede `engine-ui`. Una prova in
 * `feature-assistant` controlla che sia uguale a `FluidShareFiles.Folder`.
 */
class ChatShareFiles(private val context: Context) {

  /** La radice delle uscite dell'engine. */
  fun root(): File = File(context.cacheDir, FOLDER)

  private val indexFile: File get() = File(context.cacheDir, INDEX)

  /** Il file scritto, e se si e' fermato al tetto di 5 MB. */
  data class Written(val file: File, val truncated: Boolean)

  /**
   * Scrive la chat [conversationId] in una cartella nuova, a pezzi con un `BufferedWriter`. Prima toglie le cartelle `chat-*`
   * piu' vecchie di un'ora. Se [keepGoing] diventa falso (il lavoro annullato uscendo dalla chat) o la scrittura fallisce, la
   * cartella a meta' si cancella e torna null.
   */
  fun write(
    conversationId: Long,
    header: ChatMarkdownExport.Header,
    messages: List<Message>,
    now: Long = System.currentTimeMillis(),
    keepGoing: () -> Boolean = { true },
  ): Written? {
    cleanOld(now)
    val dir = File(root(), PREFIX + UUID.randomUUID().toString())
    return try {
      // Prima la cartella, poi l'indice: l'indice tiene solo le cartelle che ci sono.
      dir.mkdirs()
      remember(dir.name, conversationId)
      // Giro 1, rilievo 2: il nome dal titolo ripulito, come il `# titolo` del file (il nome finisce nell'Uri).
      val file = File(dir, fileName(ChatMarkdownExport.title(header.title)))
      var stopped = false
      val truncated = file.bufferedWriter(Charsets.UTF_8).use { out ->
        ChatMarkdownExport.write(out, header, messages.asSequence(), keepGoing = { keepGoing().also { if (!it) stopped = true } })
      }
      if (stopped || !keepGoing()) {
        drop(dir)
        null
      } else {
        Written(file, truncated)
      }
    } catch (e: Exception) {
      drop(dir)
      if (e is kotlinx.coroutines.CancellationException) throw e
      null
    }
  }

  /** Le cartelle `chat-*` piu' vecchie di [MAX_AGE_MILLIS] (all'avvio, a ogni condivisione, dal lavoro di un'ora dopo). */
  fun cleanOld(now: Long = System.currentTimeMillis()) {
    chatFolders().filter { now - it.lastModified() > MAX_AGE_MILLIS }.forEach(::drop)
  }

  /** Subito le cartelle della chat [conversationId] (cancellata, o temporanea lasciata). Le altre restano. */
  fun deleteFor(conversationId: Long) {
    val index = readIndex()
    chatFolders().filter { index[it.name] == conversationId }.forEach(::drop)
  }

  /** Tutte le cartelle `chat-*` e l'indice («Cancella tutto», un archivio nuovo). */
  fun deleteAll() {
    chatFolders().forEach { it.deleteRecursively() }
    synchronized(lock) { indexFile.delete() }
  }

  private fun chatFolders(): List<File> = root().listFiles()?.filter { it.isDirectory && it.name.startsWith(PREFIX) }.orEmpty()

  private fun drop(dir: File) {
    dir.deleteRecursively()
    synchronized(lock) {
      val index = readIndex() - dir.name
      writeIndex(index)
    }
  }

  private fun remember(folder: String, conversationId: Long) = synchronized(lock) {
    writeIndex(readIndex() + (folder to conversationId))
  }

  private fun readIndex(): Map<String, Long> = synchronized(lock) {
    runCatching {
      if (!indexFile.exists()) return@runCatching emptyMap()
      Json.parseToJsonElement(indexFile.readText()).jsonObject.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.longOrNull?.let { key to it } }.toMap()
    }.getOrDefault(emptyMap())
  }

  private fun writeIndex(index: Map<String, Long>) {
    runCatching {
      // Solo le cartelle che ci sono ancora: un indice non cresce per sempre.
      val alive = index.filterKeys { File(root(), it).exists() }
      if (alive.isEmpty()) indexFile.delete()
      else indexFile.writeText(JsonObject(alive.mapValues { JsonPrimitive(it.value) }).toString())
    }
  }

  companion object {
    /** La cartella delle uscite dell'engine, scritta a mano (`FluidShareFiles.Folder`). */
    const val FOLDER = "fluid-share"
    const val PREFIX = "chat-"
    const val INDEX = "chat-share-index.json"
    const val MAX_AGE_MILLIS = 60L * 60 * 1000
    const val FALLBACK_NAME = "Chat con Aria"
    private val lock = Any()

    private val allowed = setOf(' ', '-', '_', ',', '(', ')')

    /**
     * Il nome del file da un titolo (§ 2.3): lettere e cifre (accenti compresi), spazi e `-_,()`; il resto diventa `_`; i `_`
     * di fila uno; via `.`, spazi e `_` ai due capi; al piu' 60 caratteri, poi `.md`. Vuoto o di soli `_`: «Chat con Aria.md».
     */
    fun fileName(title: String): String {
      val mapped = buildString { title.forEach { append(if (it.isLetterOrDigit() || it in allowed) it else '_') } }
      val squeezed = mapped.replace(Regex("_+"), "_").trim('.', ' ', '_').take(60).trim('.', ' ', '_')
      return (squeezed.takeIf { it.isNotEmpty() && it.any { c -> c != '_' } } ?: FALLBACK_NAME) + ".md"
    }
  }
}

/**
 * F12.pampai.6b2 (§ 2.5) · Il lavoro una volta di WorkManager che cancella i file della chat condivisa dopo un'ora, per quando
 * l'app non si riapre. E' «quando il sistema lo permette»: con Doze puo' partire piu' tardi (resta la pulizia di un giorno
 * dell'engine). Nome unico, `REPLACE`: ogni condivisione lo rimanda di un'ora. Non legge il database: niente avvio dei dati.
 */
class ChatShareCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

  override suspend fun doWork(): Result {
    runCatching { ChatShareFiles(applicationContext).cleanOld() }
    return Result.success()
  }

  companion object {
    const val NAME = "aria.chat.share.cleanup"

    /** In coda, un'ora dopo adesso (sostituisce quello di prima). */
    fun schedule(context: Context) {
      val request = OneTimeWorkRequestBuilder<ChatShareCleanupWorker>()
        .setInitialDelay(ChatShareFiles.MAX_AGE_MILLIS, TimeUnit.MILLISECONDS)
        .build()
      WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
    }
  }
}
