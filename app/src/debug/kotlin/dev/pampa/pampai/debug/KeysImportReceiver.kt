package dev.pampa.pampai.debug

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.prova.ProvaKeyStoreLock
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Il caricatore delle chiavi di prova (PA-18), solo nella build di debug: mette le chiavi dei
 * servizi IA nella PampAI di prova **senza** che passino da una riga di comando, da un registro o
 * dalla chat. Le chiavi le scrive l'orchestratore in un file temporaneo dentro la cartella privata
 * dell'app, passandole su stdin; questo ricevitore le legge, **cancella il file a ogni broadcast**
 * (qualunque sia `op`, anche mancante o sbagliata, e anche se qualcosa va storto) e le salva con la
 * stessa strada dell'onboarding: [AiKeyStore.set]. La verifica ([AiKeyVerifier.verify], come fa la
 * pagina delle chiavi) viene dopo, fuori dal tempo del broadcast e fuori dalla fila: un servizio lento non
 * impedisce di salvare gli altri, ne' ferma il broadcast dopo.
 *
 * **In fila** (secondo giro della .1a, Sol N11): un'operazione alla volta sul file e sulle chiavi
 * ([queue]); un `clear` che arriva durante un `import` aspetta, e non lascia meta' delle chiavi. Le chiavi
 * stanno in un DataStore dell'engine, non in Room: il caricatore **non aspetta l'avvio dei dati**, e un
 * database che non si apre non gli impedisce di salvarle.
 *
 * **Niente rete sotto la fila** (terzo giro, Neon D4): nella fila stanno solo i millisecondi del file e
 * delle chiavi, poi il broadcast si chiude. La verifica di rete gira dopo, fuori dalla fila, in un lavoro
 * solo ([verification]) che si ferma **prima di ogni scrittura nuova**: un secondo broadcast cancella
 * subito il file in chiaro e chiude il suo, e una verifica vecchia non finisce dopo un `clear` o un
 * `import` nuovo (l'engine verifica la chiave attuale del servizio: vedi il report del secondo giro).
 *
 * Uso:
 *
 * ```
 * adb shell run-as dev.pampa.pampai.debug sh -c 'cat > files/keys-import.json' < chiavi.json
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op import
 * adb shell run-as dev.pampa.pampai.debug rm -f files/keys-import.json
 * adb logcat -s KeysImport
 * ```
 *
 * - `--include-stopped-packages`: senza, Android non consegna il broadcast a un pacchetto «fermo»
 *   (appena installato, o dopo un force-stop), e il file resterebbe li'.
 * - Il `rm -f` dopo, **sempre**, anche se l'esito e' buono: e' la garanzia che la chiave in chiaro non
 *   resti sul disco se il broadcast non e' arrivato. Se il ricevitore non riesce a cancellare ne' a
 *   svuotare il file, l'esito e' un fallimento che lo dice, e nessuna chiave si carica.
 * - Il file e' un oggetto JSON con le chiavi che servono, anche solo alcune:
 *   `{"groq": "…", "gemini": "…", "openrouter": "…"}`. Le voci sconosciute o non di testo si
 *   ignorano. Il file si legge solo da `files/keys-import.json` (la cartella dell'app, `run-as`).
 * - `op=import`: salva le chiavi del file, una per servizio; l'esito dice «caricate» solo per quelle
 *   salvate davvero, e «non salvate» per le altre. La verifica arriva dopo, nel registro.
 * - `op=clear`: toglie tutte le chiavi (e un eventuale file rimasto).
 * - `op=status` (F12.pampai.1b, punto 12): dice per ogni servizio solo «presente» o «assente», mai un valore; non scrive
 *   niente e non ferma le verifiche in corso (la protezione B4 resta: una scrittura dopo viene rifiutata lo stesso finche'
 *   una verifica non cooperativa non finisce). Come le altre, cancella un eventuale file rimasto. Serve alla prova delle
 *   chiavi fra la 1.4 e la 4.0:
 *   `adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op status`.
 *
 * **La variante `prova`** non ha questo ricevitore (vive in `src/debug`), ma ha lo stesso pacchetto, la
 * stessa firma e lo stesso `versionCode` della `debug`: si installa la `debug`, si caricano le chiavi
 * come sopra, e si installa sopra la `prova` con `adb install -r`, che tiene i dati (le chiavi comprese).
 *
 * Nel registro (tag `KeysImport`) e nella riga che torna ad adb (`Broadcast completed: …, data=…`)
 * ci sono **solo i nomi dei servizi** e gli esiti, mai un valore: nemmeno nei messaggi d'errore, che
 * di un JSON rotto ripeterebbero il testo (si scrive solo il tipo dell'errore).
 *
 * `exported="true"` con `android:permission="android.permission.DUMP"`, come [FaultReceiver]: lo
 * manda solo la shell di adb, nessuna app installata puo' ottenere quel permesso.
 */
class KeysImportReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION) return
    val op = intent.getStringExtra(EXTRA_OP)
    val ordered = isOrderedBroadcast
    val pending: PendingResult? = goAsync()
    val app = context.applicationContext
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      process(
        context = app,
        op = op,
        tools = {
          // Niente avvio dei dati: le chiavi non stanno in Room.
          val entry = EntryPointAccessors.fromApplication(app, KeysImportEntryPoint::class.java)
          EngineKeyTools(entry.keyStore(), entry.keyVerifier())
        },
        answer = { summary -> if (ordered) pending?.setResult(if (summary.ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, summary.text, null) },
        finish = { pending?.finish() },
      )
    }
  }

  companion object {
    const val ACTION = "dev.pampa.pampai.debug.KEYS"
    const val EXTRA_OP = "op"
    const val OP_IMPORT = "import"
    const val OP_CLEAR = "clear"
    const val OP_STATUS = "status"
    const val FILE_NAME = "keys-import.json"
    internal const val TAG = "KeysImport"

    /** Un file di chiavi e' qualche centinaio di byte: oltre questo non e' un file di chiavi. */
    internal const val MAX_BYTES = 16 * 1024

    /** Quanto aspettare la verifica di un servizio, dopo il broadcast. */
    internal const val VERIFY_TIMEOUT_MS = 20_000L

    /** Il file temporaneo, nella cartella privata dell'app (quella di `run-as … files/`). */
    fun importFile(context: Context): File = File(context.filesDir, FILE_NAME)

    /** Quanto si aspetta che una verifica fermata finisca davvero, prima di scrivere le chiavi nuove. */
    internal const val STOP_WAIT_MS = 2_000L

    /** La fila delle operazioni sul file e sulle chiavi: condivisa con `CopioneReceiver` (C8), mai sotto rete. */
    private val queue: Mutex get() = ProvaKeyStoreLock.mutex

    /**
     * Le verifiche di rete ancora attive (non terminate). Si legge e si cambia solo dentro [queue];
     * un job esce solo quando [Job.isCompleted] e' vero (quarto giro, B4), cosi' nemmeno un timeout o
     * una cancellazione del chiamante puo' far perdere traccia di una verifica non cooperativa.
     */
    private val activeVerifications = mutableListOf<Job>()

    /** Dove girano le verifiche: fuori dalla fila e dopo la fine del broadcast. */
    private val verifications = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Un broadcast intero: in fila il lavoro sul file e sulle chiavi ([work], che prima di scrivere ferma
     * le verifiche di prima) e l'esito ad adb ([answer]); poi la fine del broadcast ([finish], sempre).
     * La verifica delle chiavi appena salvate parte fuori dalla fila: torna il suo lavoro (null se non ce
     * n'e'), che il prossimo broadcast ferma prima di scrivere.
     */
    internal suspend fun process(
      context: Context,
      op: String?,
      files: ImportFileOps = RealImportFileOps,
      tools: suspend () -> KeyTools,
      answer: (Summary) -> Unit = {},
      finish: () -> Unit = {},
      timeoutMillis: Long = VERIFY_TIMEOUT_MS,
      stopWaitMillis: Long = STOP_WAIT_MS,
    ): Job? = try {
      queue.withLock {
        var engine: KeyTools? = null
        val summary = work(context, op, files, { tools().also { engine = it } }, stopWaitMillis)
        answer(summary)
        // Fuori dalla fila e dal tempo del broadcast: l'esito e' gia' tornato ad adb, la verifica va nel registro.
        engine?.takeIf { summary.saved.isNotEmpty() }?.let { keys ->
          activeVerifications.removeAll { it.isCompleted }
          verifications.launch { verifyAll(keys, summary.saved, timeoutMillis) }.also { activeVerifications += it }
        }
      }
    } finally {
      finish()
    }

    /**
     * Ferma tutte le verifiche di prima, dentro la fila, prima di scrivere le chiavi. I job restano
     * tracciati finche' non sono davvero terminati: se qualcuno non si ferma entro [stopWaitMillis],
     * torna falso e la scrittura viene rifiutata (il file in chiaro e' gia' stato cancellato).
     */
    private suspend fun stopVerifications(stopWaitMillis: Long): Boolean {
      activeVerifications.removeAll { it.isCompleted }
      if (activeVerifications.isEmpty()) return true
      val running = activeVerifications.toList()
      running.forEach { it.cancel() }
      withTimeoutOrNull(stopWaitMillis) {
        running.forEach { it.join() }
      }
      activeVerifications.removeAll { it.isCompleted }
      if (activeVerifications.isNotEmpty()) {
        Log.w(TAG, "una verifica delle chiavi di prima non si ferma entro ${stopWaitMillis}ms: scrittura rifiutata")
        return false
      }
      return true
    }

    private fun busyVerification(): Summary =
      Summary(false, "una verifica delle chiavi di prima e' ancora in corso: riprova fra un momento").also { Log.w(TAG, it.text) }

    /**
     * Il lavoro del ricevitore, separato da Android per le prove. Per **ogni** `op` il file si legge (solo
     * per `import`) e si cancella prima di tutto il resto; se non si cancella ne' si svuota, l'esito e' un
     * fallimento e non si carica niente. [tools] si chiede solo dopo: se procurarsele fallisce, il file
     * e' gia' sparito. La verifica non e' qui: e' [verifyAll], dopo. In fila con le altre operazioni.
     */
    internal suspend fun handle(
      context: Context,
      op: String?,
      files: ImportFileOps = RealImportFileOps,
      stopWaitMillis: Long = STOP_WAIT_MS,
      tools: suspend () -> KeyTools,
    ): Summary = queue.withLock { work(context, op, files, tools, stopWaitMillis) }

    private suspend fun work(
      context: Context,
      op: String?,
      files: ImportFileOps,
      tools: suspend () -> KeyTools,
      stopWaitMillis: Long,
    ): Summary {
      val file = importFile(context)
      val operation = op?.trim()?.lowercase()
      val content = if (operation == OP_IMPORT) readImport(file) else null
      // Sempre, qualunque sia op: la chiave in chiaro non resta sul disco.
      if (!erase(file, files)) {
        return Summary(false, "il file ${file.name} non si cancella e non si svuota: toglilo con run-as … rm -f files/${file.name}; nessuna chiave caricata")
          .also { Log.e(TAG, it.text) }
      }
      return when (operation) {
        OP_IMPORT -> {
          if (!stopVerifications(stopWaitMillis)) return busyVerification()
          import(content!!, tools)
        }
        OP_CLEAR -> {
          if (!stopVerifications(stopWaitMillis)) return busyVerification()
          clear(tools)
        }
        // Solo lettura: niente stop delle verifiche, che restano tracciate (B4).
        OP_STATUS -> status(tools)
        else -> Summary(false, "op sconosciuta: usa import, clear o status (il file, se c'era, e' stato cancellato)").also { Log.w(TAG, it.text) }
      }
    }

    /**
     * La verifica delle chiavi salvate, una per servizio e tutte insieme, ognuna col suo tempo massimo:
     * una che non risponde non ferma le altre. Torna l'esito in parole (e lo scrive nel registro).
     */
    internal suspend fun verifyAll(tools: KeyTools, providers: List<ProviderId>, timeoutMillis: Long = VERIFY_TIMEOUT_MS): String {
      val outcomes = coroutineScope {
        providers.map { provider ->
          async {
            val outcome = try {
              withTimeoutOrNull(timeoutMillis) { tools.verify(provider) } ?: "senza risposta"
            } catch (e: Throwable) {
              if (e is CancellationException) throw e
              "non riuscita (${e::class.java.simpleName})"
            }
            "${provider.id} $outcome"
          }
        }.awaitAll()
      }
      return "verifica: ${outcomes.joinToString(", ")}".also { Log.i(TAG, it) }
    }

    /** Il contenuto del file, letto prima di cancellarlo. */
    private sealed interface ImportContent {
      data object Missing : ImportContent
      data object TooBig : ImportContent
      data class Unreadable(val type: String) : ImportContent
      data class Text(val text: String) : ImportContent
    }

    private fun readImport(file: File): ImportContent = try {
      when {
        !file.exists() -> ImportContent.Missing
        file.length() > MAX_BYTES -> ImportContent.TooBig
        else -> ImportContent.Text(file.readText())
      }
    } catch (e: Exception) {
      ImportContent.Unreadable(e::class.java.simpleName)
    }

    private suspend fun import(content: ImportContent, tools: suspend () -> KeyTools): Summary {
      val text = when (content) {
        ImportContent.Missing -> return Summary(false, "nessun file $FILE_NAME: niente da caricare").also { Log.w(TAG, it.text) }
        ImportContent.TooBig -> return Summary(false, "file troppo grande: nessuna chiave caricata").also { Log.w(TAG, it.text) }
        is ImportContent.Unreadable -> return Summary(false, "file non leggibile (${content.type}): nessuna chiave caricata").also { Log.w(TAG, it.text) }
        is ImportContent.Text -> content.text
      }
      val keys: Map<ProviderId, String>
      val skipped = mutableListOf<String>()
      try {
        val json = Json.parseToJsonElement(text).jsonObject
        keys = buildMap {
          for ((name, value) in json) {
            val provider = ProviderId.fromId(name.trim().lowercase())
            val key = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (provider == null || key.isNullOrEmpty()) skipped += name.take(20) else put(provider, key)
          }
        }
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        // Mai e.message: l'errore di un JSON rotto riporta il testo, cioe' le chiavi.
        return Summary(false, "file non valido (${e::class.java.simpleName}): nessuna chiave caricata").also { Log.w(TAG, it.text) }
      }
      if (keys.isEmpty()) return Summary(false, "nessuna chiave nel file").also { Log.w(TAG, it.text) }
      val engine = try {
        tools()
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        return Summary(false, "salvataggio non riuscito (${e::class.java.simpleName})").also { Log.w(TAG, it.text) }
      }
      // Un servizio che non si salva non ferma gli altri, e non si dice «caricato».
      val saved = mutableListOf<ProviderId>()
      val failed = mutableListOf<String>()
      for ((provider, key) in keys) {
        try {
          engine.save(provider, key)
          saved += provider
        } catch (e: Throwable) {
          if (e is CancellationException) throw e
          failed += "${provider.id} (${e::class.java.simpleName})"
        }
      }
      val summary = buildString {
        append("caricate: ").append(saved.joinToString(", ") { it.id }.ifEmpty { "nessuna" })
        if (failed.isNotEmpty()) append(" · non salvate: ").append(failed.joinToString(", "))
        if (skipped.isNotEmpty()) append(" · voci ignorate: ").append(skipped.size)
        if (saved.isNotEmpty()) append(" · la verifica arriva nel registro")
      }
      return Summary(failed.isEmpty() && saved.isNotEmpty(), summary, saved).also { if (it.ok) Log.i(TAG, it.text) else Log.w(TAG, it.text) }
    }

    private suspend fun clear(tools: suspend () -> KeyTools): Summary = try {
      val engine = tools()
      ProviderId.entries.forEach { engine.save(it, null) }
      Summary(true, "tolte tutte le chiavi: ${ProviderId.entries.joinToString(", ") { it.id }}").also { Log.i(TAG, it.text) }
    } catch (e: Throwable) {
      if (e is CancellationException) throw e
      Summary(false, "pulizia non riuscita (${e::class.java.simpleName})").also { Log.w(TAG, it.text) }
    }

    /** Per ogni servizio solo «presente» o «assente»: il valore non si legge nemmeno (lo stato dello store dell'engine). */
    private suspend fun status(tools: suspend () -> KeyTools): Summary = try {
      val engine = tools()
      val words = ProviderId.entries.map { "${it.id} ${if (engine.present(it)) "presente" else "assente"}" }
      Summary(true, "chiavi: ${words.joinToString(", ")}").also { Log.i(TAG, it.text) }
    } catch (e: Throwable) {
      if (e is CancellationException) throw e
      Summary(false, "stato non riuscito (${e::class.java.simpleName})").also { Log.w(TAG, it.text) }
    }

    /**
     * Cancella il file; se Android non lo lascia cancellare, almeno lo svuota. Vero solo se alla fine
     * il file non c'e' piu' o e' vuoto: lo si controlla, non lo si spera.
     */
    private fun erase(file: File, files: ImportFileOps): Boolean {
      if (!file.exists()) return true
      if (!runCatching { files.delete(file) }.getOrDefault(false)) {
        runCatching { files.truncate(file) }
        if (!runCatching { files.delete(file) }.getOrDefault(false)) Log.w(TAG, "il file ${file.name} non si cancella")
      }
      val gone = runCatching { !file.exists() || file.length() == 0L }.getOrDefault(false)
      if (gone && file.exists()) Log.w(TAG, "il file ${file.name} non si cancella: e' stato svuotato")
      return gone
    }
  }

  /** L'esito in parole, senza valori: va nel registro e torna ad adb. [saved] sono i servizi da verificare. */
  internal data class Summary(val ok: Boolean, val text: String, val saved: List<ProviderId> = emptyList())
}

/** Le operazioni sul file delle chiavi: un parametro, cosi' le prove simulano un file che non si toglie. */
internal interface ImportFileOps {
  fun delete(file: File): Boolean

  /** Svuota il file; lancia se non ci riesce. */
  fun truncate(file: File)
}

internal object RealImportFileOps : ImportFileOps {
  override fun delete(file: File): Boolean = file.delete()

  override fun truncate(file: File) = file.writeBytes(ByteArray(0))
}

/** Dove finiscono le chiavi: l'engine nell'app, un finto nelle prove. */
internal interface KeyTools {
  suspend fun save(provider: ProviderId, key: String?)

  /** L'esito della verifica in una parola o due, mai il testo dell'errore del servizio. */
  suspend fun verify(provider: ProviderId): String

  /** C'e' una chiave salvata per [provider] (`op=status`). Di serie non si sa: lo stato torna «non riuscito». */
  suspend fun present(provider: ProviderId): Boolean = throw UnsupportedOperationException()
}

/** La strada dell'onboarding: la chiave salvata cifrata, poi verificata come dalla pagina delle chiavi. */
private class EngineKeyTools(private val keys: AiKeyStore, private val verifier: AiKeyVerifier) : KeyTools {
  override suspend fun save(provider: ProviderId, key: String?) = keys.set(provider, key)

  override suspend fun present(provider: ProviderId): Boolean = keys.currentStates()[provider]?.present == true

  override suspend fun verify(provider: ProviderId): String = when (verifier.verify(provider)) {
    is VerifyResult.Ok -> "verificata"
    VerifyResult.Invalid -> "non valida"
    is VerifyResult.Failed -> "non verificata"
  }
}

/** Il ricevitore non e' iniettato da Hilt: prende da qui le chiavi (non l'avvio dei dati: le chiavi non stanno in Room). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface KeysImportEntryPoint {
  fun keyStore(): AiKeyStore
  fun keyVerifier(): AiKeyVerifier
}
