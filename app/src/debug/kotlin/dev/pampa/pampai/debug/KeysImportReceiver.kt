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
import dev.pampa.pampai.core.assistant.startup.DataStartup
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Il caricatore delle chiavi di prova (PA-18), solo nella build di debug: mette le chiavi dei
 * servizi IA nella PampAI di prova **senza** che passino da una riga di comando, da un registro o
 * dalla chat. Le chiavi le scrive l'orchestratore in un file temporaneo dentro la cartella privata
 * dell'app, passandole su stdin; questo ricevitore le legge, **cancella subito il file** (anche se
 * qualcosa va storto) e le salva con la stessa strada dell'onboarding: [AiKeyStore.set] e poi la
 * verifica di [AiKeyVerifier.verify], come fa la pagina delle chiavi.
 *
 * Uso (l'app va aperta almeno una volta dopo l'installazione o un force-stop: Android non consegna
 * broadcast a un pacchetto "fermo"):
 *
 * ```
 * adb shell run-as dev.pampa.pampai.debug sh -c 'cat > files/keys-import.json' < chiavi.json
 * adb shell am broadcast -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op import
 * adb shell am broadcast -a dev.pampa.pampai.debug.KEYS -p dev.pampa.pampai.debug --es op clear
 * adb logcat -s KeysImport
 * ```
 *
 * - Il file e' un oggetto JSON con le chiavi che servono, anche solo alcune:
 *   `{"groq": "…", "gemini": "…", "openrouter": "…"}`. Le voci sconosciute o non di testo si
 *   ignorano. Il file si legge solo da `files/keys-import.json` (la cartella dell'app, `run-as`).
 * - `op=import`: carica le chiavi del file, una per servizio, e le fa verificare.
 * - `op=clear`: toglie tutte le chiavi (e un eventuale file rimasto).
 *
 * Nel registro (tag `KeysImport`) e nella riga che torna ad adb (`Broadcast completed: …, data=…`)
 * ci sono **solo i nomi dei servizi** e l'esito della verifica, mai un valore: nemmeno nei messaggi
 * d'errore, che di un JSON rotto ripeterebbero il testo (si scrive solo il tipo dell'errore).
 *
 * `exported="true"` con `android:permission="android.permission.DUMP"`, come [FaultReceiver]: lo
 * manda solo la shell di adb, nessuna app installata puo' ottenere quel permesso. La variante
 * `prova` e la release non hanno questo ricevitore (vive in `src/debug`).
 */
class KeysImportReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION) return
    val op = intent.getStringExtra(EXTRA_OP)
    val ordered = isOrderedBroadcast
    val pending: PendingResult? = goAsync()
    val app = context.applicationContext
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        val summary = handle(app, op) {
          val entry = EntryPointAccessors.fromApplication(app, KeysImportEntryPoint::class.java)
          // Come ogni porta da cui puo' partire il processo: prima l'avvio dei dati (PA-22).
          entry.dataStartup().ensureStarted()
          EngineKeyTools(entry.keyStore(), entry.keyVerifier())
        }
        if (ordered) pending?.setResult(if (summary.ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, summary.text, null)
      } finally {
        pending?.finish()
      }
    }
  }

  companion object {
    const val ACTION = "dev.pampa.pampai.debug.KEYS"
    const val EXTRA_OP = "op"
    const val OP_IMPORT = "import"
    const val OP_CLEAR = "clear"
    const val FILE_NAME = "keys-import.json"
    internal const val TAG = "KeysImport"

    /** Un file di chiavi e' qualche centinaio di byte: oltre questo non e' un file di chiavi. */
    internal const val MAX_BYTES = 16 * 1024

    /** Il file temporaneo, nella cartella privata dell'app (quella di `run-as … files/`). */
    fun importFile(context: Context): File = File(context.filesDir, FILE_NAME)

    /**
     * Il lavoro del ricevitore, separato da Android per le prove. [tools] si chiede solo dopo aver
     * letto e cancellato il file: se procurarsele fallisce, il file e' gia' sparito.
     */
    internal suspend fun handle(context: Context, op: String?, tools: suspend () -> KeyTools): Summary = when (op?.trim()?.lowercase()) {
      OP_IMPORT -> import(importFile(context), tools)
      OP_CLEAR -> clear(importFile(context), tools)
      else -> Summary(false, "op sconosciuta: usa import o clear").also { Log.w(TAG, it.text) }
    }

    private suspend fun import(file: File, tools: suspend () -> KeyTools): Summary {
      val text: String
      try {
        if (!file.exists()) return Summary(false, "nessun file ${file.name}: niente da caricare").also { Log.w(TAG, it.text) }
        if (file.length() > MAX_BYTES) return Summary(false, "file troppo grande: nessuna chiave caricata").also { Log.w(TAG, it.text) }
        text = file.readText()
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        return Summary(false, "file non leggibile (${e::class.java.simpleName}): nessuna chiave caricata").also { Log.w(TAG, it.text) }
      } finally {
        // Sempre, qualunque cosa succeda: la chiave in chiaro non resta sul disco.
        erase(file)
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
      return try {
        val engine = tools()
        val outcomes = keys.map { (provider, key) ->
          // Un servizio che non risponde non ferma gli altri.
          val outcome = try {
            engine.save(provider, key)
            engine.verify(provider)
          } catch (e: Throwable) {
            if (e is CancellationException) throw e
            "non riuscita (${e::class.java.simpleName})"
          }
          "${provider.id} $outcome"
        }
        val loaded = keys.keys.joinToString(", ") { it.id }
        val ignored = if (skipped.isEmpty()) "" else " · voci ignorate: ${skipped.size}"
        Summary(true, "caricate: $loaded · verifica: ${outcomes.joinToString(", ")}$ignored").also { Log.i(TAG, it.text) }
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        Summary(false, "salvataggio non riuscito (${e::class.java.simpleName})").also { Log.w(TAG, it.text) }
      }
    }

    private suspend fun clear(file: File, tools: suspend () -> KeyTools): Summary {
      erase(file)
      return try {
        val engine = tools()
        ProviderId.entries.forEach { engine.save(it, null) }
        Summary(true, "tolte tutte le chiavi: ${ProviderId.entries.joinToString(", ") { it.id }}").also { Log.i(TAG, it.text) }
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        Summary(false, "pulizia non riuscita (${e::class.java.simpleName})").also { Log.w(TAG, it.text) }
      }
    }

    /** Cancella il file; se Android non lo lascia cancellare, almeno lo svuota. */
    private fun erase(file: File) {
      if (!file.exists()) return
      if (runCatching { file.delete() }.getOrDefault(false)) return
      runCatching { file.writeBytes(ByteArray(0)) }
      if (!runCatching { file.delete() }.getOrDefault(false)) Log.w(TAG, "il file ${file.name} non si cancella: e' stato svuotato")
    }
  }

  /** L'esito in parole, senza valori: va nel registro e torna ad adb. */
  internal data class Summary(val ok: Boolean, val text: String)
}

/** Dove finiscono le chiavi: l'engine nell'app, un finto nelle prove. */
internal interface KeyTools {
  suspend fun save(provider: ProviderId, key: String?)

  /** L'esito della verifica in una parola o due, mai il testo dell'errore del servizio. */
  suspend fun verify(provider: ProviderId): String
}

/** La strada dell'onboarding: la chiave salvata cifrata, poi verificata come dalla pagina delle chiavi. */
private class EngineKeyTools(private val keys: AiKeyStore, private val verifier: AiKeyVerifier) : KeyTools {
  override suspend fun save(provider: ProviderId, key: String?) = keys.set(provider, key)

  override suspend fun verify(provider: ProviderId): String = when (verifier.verify(provider)) {
    is VerifyResult.Ok -> "verificata"
    VerifyResult.Invalid -> "non valida"
    is VerifyResult.Failed -> "non verificata"
  }
}

/** Il ricevitore non e' iniettato da Hilt: prende da qui l'avvio dei dati e le chiavi. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface KeysImportEntryPoint {
  fun dataStartup(): DataStartup
  fun keyStore(): AiKeyStore
  fun keyVerifier(): AiKeyVerifier
}
