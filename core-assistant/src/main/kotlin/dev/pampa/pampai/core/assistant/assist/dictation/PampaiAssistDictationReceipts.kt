package dev.pampa.pampai.core.assistant.assist.dictation

import android.os.Looper
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipts
import dev.pampa.pampai.core.assistant.db.DictationReceiptDao
import dev.pampa.pampai.core.assistant.db.DictationReceiptEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.startup.usable
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * F12.pampai.4c · Registro durevole delle ricevute senza contenuto della dettatura (`dictation_receipts`, Room v12).
 *
 * **Contratto R7-C4 fail-closed (obbligatorio):**
 * - [get] e [put] girano su [io] (mai sul filo chiamante), sincronizzati sulle scritture (`@Upsert` atomico).
 * - Se `DataStartup` non e' usabile (dopo breve attesa) o se Room lancia qualsiasi eccezione, [get] e [put] **devono
 *   lanciare**: non restituiscono mai `null` silenziosamente. Cosi' `AiAssistHost` rifiuta con `failed` prima di aprire
 *   l'URI o contattare la rete ed evita doppioni a pagamento.
 * - [duringStartup] consente al passo di pulizia dell'avvio dati di operare col database gia' aperto.
 */
@Singleton
class PampaiAssistDictationReceipts internal constructor(
  private val database: () -> PampaiDatabase,
  private val ready: () -> Boolean = { true },
  private val awaitReady: suspend (Long) -> Boolean = { true },
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : AiAssistDictationReceipts {

  @Inject constructor(
    database: dagger.Lazy<PampaiDatabase>,
    startup: DataStartup,
  ) : this(
    database = { database.get() },
    ready = { startup.usable },
    awaitReady = { millis ->
      withTimeoutOrNull(millis) {
        startup.state.first { it.usable || it is DataStartupState.Failed }
      }?.usable == true
    },
  )

  private val startupDepth = AtomicInteger()

  private fun dao(): DictationReceiptDao = database().dictationReceipts()

  private fun usable(): Boolean = startupDepth.get() > 0 || ready()

  private fun onMainThread(): Boolean = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)

  private fun ensureUsable(): Boolean {
    if (usable()) return true
    val waited = runBlocking { awaitReady(if (onMainThread()) MAIN_WAIT_MILLIS else WAIT_MILLIS) }
    return waited || usable()
  }

  /** Esegue [block] col database gia' aperto dal passo dell'avvio dei dati (PA-22). */
  suspend fun <T> duringStartup(block: suspend () -> T): T {
    startupDepth.incrementAndGet()
    try {
      return block()
    } finally {
      startupDepth.decrementAndGet()
    }
  }

  override fun get(key: String): AiAssistDictationReceipt? {
    check(ensureUsable()) { "dati non pronti" }
    return runBlocking(io) { dao().get(key)?.toReceipt() }
  }

  override fun put(receipt: AiAssistDictationReceipt) {
    check(ensureUsable()) { "dati non pronti" }
    synchronized(this) {
      runBlocking(io) { dao().upsert(receipt.toEntity()) }
    }
  }

  /**
   * Legge tutte le ricevute su [io]. Non aspetta l'avvio dati (usato anche in `AiAssistHost.init` sul filo del provider),
   * ma resta fail-closed: se i dati non sono ancora usabili lancia invece di restituire una lista vuota finta.
   */
  override fun all(): List<AiAssistDictationReceipt> {
    check(usable()) { "dati non pronti" }
    return runBlocking(io) { dao().all().map { it.toReceipt() } }
  }

  override fun removeBefore(millis: Long) {
    check(ensureUsable()) { "dati non pronti" }
    synchronized(this) {
      runBlocking(io) { dao().deleteBefore(millis) }
    }
  }

  internal companion object {
    const val WAIT_MILLIS = 5_000L
    const val MAIN_WAIT_MILLIS = 1_500L
  }
}

private fun DictationReceiptEntity.toReceipt(): AiAssistDictationReceipt = AiAssistDictationReceipt(
  key = key,
  atMillis = atMillis,
  accepted = accepted,
  finished = finished,
  outcome = outcome,
  spent = spent,
)

private fun AiAssistDictationReceipt.toEntity(): DictationReceiptEntity = DictationReceiptEntity(
  key = key,
  atMillis = atMillis,
  accepted = accepted,
  finished = finished,
  outcome = outcome,
  spent = spent,
)
