package dev.pampa.pampai.prova

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PAMPAI_DB_NAME
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Il comando del servizio IA finto «a copione» (PA-18), nelle build di prova (`debug` e `prova`, `app/src/diProva`): mai
 * nella release. Si comanda da adb:
 *
 * ```
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione testo
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op on --es copione testo
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione strumento
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione errore
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione spento
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op off
 * adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op status
 * adb logcat -s Copione
 * ```
 *
 * - `testo`, `strumento`, `errore` (anche con `--es op on`): il copione ([Copione]) vale dalla domanda dopo, per ogni
 *   servizio, finche' non si spegne (anche dopo un riavvio dell'app). Niente rete per chat, router, cataloghi e voce.
 * - **Senza chiavi verificate**: se nessun servizio e' verificato, il copione salva una chiave finta ([FAKE_KEY], che non
 *   ha la forma di una chiave vera) segnata come verificata sul primo servizio libero, senza mai sovrascrivere una chiave
 *   reale esistente (neanche se non verificata). Il segno di possesso si scrive prima della sentinella.
 * - `spento` / `op=off`: prima rimuove la chiave finta (solo se coincide ancora con [FAKE_KEY]), poi spegne il copione
 *   cosi' nessun client vero vede mai la sentinella.
 * - `controllo`: ad app aperta e ferma, la prossima domanda fallisce prima di arrivare in Room, una volta sola.
 * - `op=status`: il copione, le chiavi (solo «presente», «assente», «finta») e se Aria e' accesa e col consenso. Il copione
 *   non accende Aria e non da' il consenso: quello passa dall'app, come per chiunque.
 *
 * Nel registro (tag `Copione`) e nella riga che torna ad adb ci sono solo parole, mai il valore di una chiave.
 * `exported="true"` con `android:permission="android.permission.DUMP"`, come `FaultReceiver`: lo manda solo la shell di
 * adb, nessuna app installata puo' ottenere quel permesso.
 */
class CopioneReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION) return
    val command = Command.of(intent.getStringExtra(EXTRA_OP), intent.getStringExtra(EXTRA_COPIONE))
    val ordered = isOrderedBroadcast
    val pending = goAsync()
    val app = context.applicationContext
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        val entry = EntryPointAccessors.fromApplication(app, CopioneEntryPoint::class.java)
        if (command == Command.On(Copione.CONTROLLO)) {
          val db = openForLock(app.getDatabasePath(PAMPAI_DB_NAME))
          val running = entry.copioneRuntime().runningCount
          launch { runCatching { db.use { lockNextQuestion(it, running) } }.onFailure { Log.w(TAG, "controllo non riuscito (${it::class.java.simpleName})") } }
        }
        val summary = process(command, entry.copione().state, EngineCopioneKeys(entry.keyStore()), entry.settings())
        if (ordered) pending.setResult(if (summary.ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, summary.text, null)
      } catch (e: Throwable) {
        if (e is CancellationException) throw e
        Log.w(TAG, "copione non riuscito (${e::class.java.simpleName})")
        if (ordered) pending.setResult(Activity.RESULT_CANCELED, "copione non riuscito (${e::class.java.simpleName})", null)
      } finally {
        pending.finish()
      }
    }
  }

  /** Un broadcast in parole. */
  sealed interface Command {
    data class On(val copione: Copione) : Command
    data object Off : Command
    data object Status : Command
    data class Invalid(val reason: String) : Command

    companion object {
      fun of(op: String?, copione: String?): Command {
        val operation = op?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val wire = copione?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return when (operation) {
          OP_STATUS -> Status
          OP_OFF -> Off
          OP_ON -> Copione.of(wire)?.let(::On)
            ?: Invalid("op=$OP_ON richiede copione=${Copione.entries.joinToString("|") { it.wire }}")
          null -> when {
            wire == OFF -> Off
            else -> Copione.of(wire)?.let(::On)
              ?: Invalid("copione '${wire.orEmpty().take(20)}' sconosciuto; validi: ${Copione.entries.joinToString { it.wire }}, $OFF (o op=$OP_ON|$OP_OFF|$OP_STATUS)")
          }
          else -> Invalid("op '${operation.take(20)}' sconosciuta; valide: $OP_ON, $OP_OFF, $OP_STATUS")
        }
      }
    }
  }

  data class Summary(val ok: Boolean, val text: String)

  companion object {
    const val ACTION = "dev.pampa.pampai.debug.COPIONE"
    const val EXTRA_COPIONE = "copione"
    const val EXTRA_OP = "op"
    const val OP_ON = "on"
    const val OP_OFF = "off"
    const val OP_STATUS = "status"
    const val OFF = "spento"
    const val TAG = "Copione"

    /** La chiave finta: senza la forma di una chiave vera, e non manda mai niente alla rete finche' il copione e' acceso. */
    const val FAKE_KEY = "chiave-finta-del-copione"

    /** Il servizio preferito per la chiave finta (se libero). */
    val FAKE_PROVIDER = ProviderId.GROQ

    internal suspend fun process(command: Command, state: CopioneState, keys: CopioneKeys, settings: AiSettingsStore): Summary =
      ProvaKeyStoreLock.mutex.withLock {
        val summary = when (command) {
          is Command.Invalid -> Summary(false, "comando ignorato: ${command.reason}")
          is Command.On -> Summary(true, on(command.copione, state, keys))
          Command.Off -> Summary(true, off(state, keys))
          Command.Status -> Summary(true, status(state, keys, settings))
        }
        if (summary.ok) Log.i(TAG, summary.text) else Log.w(TAG, summary.text)
        summary
      }

    private suspend fun on(copione: Copione, state: CopioneState, keys: CopioneKeys): String {
      state.copione = copione
      val verified = keys.verified()
      val key = if (verified.values.none { it }) {
        // Se esiste gia' una nostra chiave finta (es. dopo un crash tra set e markVerified),
        // la riutilizza invece di occupare un secondo servizio lasciando il primo orfano (Sol V3).
        val existingFake = state.fakeKeyProvider?.takeIf { keys.isFake(it) }
          ?: ProviderId.entries.firstOrNull { keys.isFake(it) }
        val present = keys.states()
        val target = existingFake ?: ProviderId.entries.firstOrNull { present[it] != true }
        if (target != null) {
          // Segno scritto prima della sentinella: un crash tra i due passi lascia comunque `off` in grado di pulire.
          state.fakeKeyProvider = target
          keys.saveFake(target)
          "chiave finta salvata per ${target.id}"
        } else {
          "nessun servizio libero per la chiave finta: le chiavi presenti restano intatte"
        }
      } else {
        "le chiavi che c'erano restano"
      }
      return "copione ${copione.wire} acceso, vale dalla prossima domanda; $key"
    }

    private suspend fun off(state: CopioneState, keys: CopioneKeys): String {
      // Rimuove la sentinella da qualsiasi servizio la contenga (solo se coincide esattamente con FAKE_KEY)
      // PRIMA di spegnere il copione: nessun client reale puo' mai vederla e nessuna sentinella resta orfana.
      val candidates = (listOfNotNull(state.fakeKeyProvider) + ProviderId.entries).distinct()
      val removed = candidates.count { keys.removeFake(it) } > 0
      state.fakeKeyProvider = null
      state.copione = null
      return "copione spento, il servizio torna quello vero" + if (removed) "; chiave finta tolta" else ""
    }

    private suspend fun status(state: CopioneState, keys: CopioneKeys, settings: AiSettingsStore): String {
      val words = keys.states().map { (provider, present) ->
        "${provider.id} " + when {
          !present -> "assente"
          keys.isFake(provider) -> "finta"
          else -> "presente"
        }
      }
      val ai = settings.current()
      return "copione ${state.copione?.wire ?: OFF} · chiavi: ${words.joinToString(", ")} · " +
        "Aria ${if (ai.enabled) "accesa" else "spenta"}, consenso ${if (ai.consentAcceptedAtMillis != null) "dato" else "non dato"}"
    }
  }
}

/** Copione `controllo`: tiene occupate le scritture di Room dall'invio della prossima domanda alla fine del suo turno. */
internal suspend fun lockNextQuestion(db: SQLiteDatabase, running: StateFlow<Int>) {
  running.first { it > 0 }
  db.beginTransactionNonExclusive()
  // La transazione è legata al filo: qui si aspetta senza cambiarlo.
  try { runBlocking { withTimeoutOrNull(30_000) { running.first { it == 0 } } } } finally { db.endTransaction() }
}

/** Una seconda connessione allo stesso file. Il gestore vuoto evita che un errore lo cancelli. */
internal fun openForLock(file: File): SQLiteDatabase =
  SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING) { }

/** Le chiavi per il copione: l'engine nell'app, lo stesso store vero nelle prove. Mai il valore fuori di qui. */
internal interface CopioneKeys {
  /** Per ogni servizio: c'e' una chiave salvata. */
  suspend fun states(): Map<ProviderId, Boolean>

  /** Per ogni servizio: la chiave salvata e' verificata. */
  suspend fun verified(): Map<ProviderId, Boolean> = states()

  suspend fun isFake(provider: ProviderId): Boolean
  suspend fun saveFake(provider: ProviderId)

  /** Toglie la chiave di [provider] solo se e' ancora quella finta; vero se l'ha tolta. */
  suspend fun removeFake(provider: ProviderId): Boolean
}

internal class EngineCopioneKeys(private val keys: AiKeyStore, private val now: () -> Long = System::currentTimeMillis) : CopioneKeys {
  override suspend fun states(): Map<ProviderId, Boolean> =
    keys.currentStates().let { states -> ProviderId.entries.associateWith { states[it]?.present == true } }

  override suspend fun verified(): Map<ProviderId, Boolean> =
    keys.currentStates().let { states -> ProviderId.entries.associateWith { states[it]?.verified == true } }

  override suspend fun isFake(provider: ProviderId): Boolean = keys.key(provider) == CopioneReceiver.FAKE_KEY

  override suspend fun saveFake(provider: ProviderId) {
    val existing = keys.key(provider)
    check(existing == null || existing == CopioneReceiver.FAKE_KEY) { "chiave reale presente su ${provider.id}: non sovrascritta" }
    keys.set(provider, CopioneReceiver.FAKE_KEY)
    keys.markVerified(provider, now())
  }

  override suspend fun removeFake(provider: ProviderId): Boolean {
    if (!isFake(provider)) return false
    keys.set(provider, null)
    return true
  }
}
