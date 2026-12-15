package dev.pampa.pampai.core.assistant.assist.transcribe

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResults
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.open
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import kotlinx.coroutines.sync.withLock
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import java.io.File
import kotlin.math.ceil

/**
 * F12.pampai.5a · I pezzi della trascrizione lunga di PampAI, montati insieme: l'ospite dell'engine
 * (`AiAssistTranscriptionHost`), il registro dei risultati (lo stesso per l'ospite e per `PampaiResultProvider`) e i
 * lavori in Room. Si costruiscono solo quando i dati sono usabili: alla nascita l'ospite legge subito i lavori, li
 * riconcilia coi risultati e pulisce i temporanei (con un elenco vuoto per errore toglierebbe tutto).
 */
class TranscribeParts(
  val host: AiAssistTranscriptionHost,
  val registry: AiAssistResultRegistry,
  val jobs: PampaiTranscribeJobs,
  val keyStates: PampaiKeyStates,
  val db: () -> PampaiDatabase,
  /** Il fornitore la cui chiave non ha ancora detto se ha la fatturazione (G3), o null. */
  val askBilling: suspend () -> ProviderId? = { null },
  /** La risposta del foglio G3 per la chiave di adesso: nell'engine (sotto [KeyStoreWriteLock]) e nello stato delle chiavi. */
  val setBilling: suspend (ProviderId, AiKeyBilling) -> Boolean = { _, _ -> false },
) {
  /** «Non chiedere più» per [packageName] e il modello [model] di [service] (G2). */
  fun approve(packageName: String, service: String, model: String, now: Long = System.currentTimeMillis()) {
    db().modelApprovals().upsert(AssistModelApprovalEntity(packageName, service, model, now))
  }
}

object TranscribeWiring {

  fun create(
    context: Context,
    db: () -> PampaiDatabase,
    providers: () -> ProviderFactory,
    settings: () -> AiSettingsStore,
    keys: () -> AiKeyStore,
    usable: () -> Boolean,
    labelOf: (String) -> String,
  ): TranscribeParts {
    val app = context.applicationContext ?: context
    val index = PampaiResultIndex(db, usable)
    val registry = AiAssistResults.registry(app, index)
    val jobs = PampaiTranscribeJobs(db, usable)
    val keyStates = PampaiKeyStates(db)
    val temps = PampaiTranscribeTemps(
      root = File(app.noBackupFilesDir, "transcribe"),
      codec = AndroidTranscribeCodec(),
      open = { job ->
        val fd = requireNotNull(job.audio).open(app, job.packageName)
        TranscribeAudioSource(fd.fileDescriptor, fd.statSize) { fd.close() }
      },
    )
    val transcriber = PampaiLongTranscriber(
      providers = { providers().ordered(ProviderFactory.Kind.STT) },
      settings = { settings().current() },
      keyState = { id -> keyStates.observe(id, keys().fingerprint(id), keys().billing(id)) },
      budgets = jobs::budget,
      approvals = { pkg, service, model -> db().modelApprovals().approved(pkg, service, model) },
      observedMicrosPerMinute = { service, model -> observedPrice(db(), service, model) },
      pieceFile = temps::file,
      dataUsable = usable,
      online = { online(app) },
    )
    val events = PampaiTranscribeEvents(
      context = app,
      screen = PampaiScreenTime(app),
      labelOf = labelOf,
      reasonOf = { pkg, id -> jobs.get(pkg, id)?.reason },
    )
    val host = AiAssistTranscriptionHost(jobs, transcriber, temps, events)
    return TranscribeParts(
      host, registry, jobs, keyStates, db,
      askBilling = {
        transcriber.services().firstOrNull { it.billing == AiKeyBilling.Unknown }?.let { ProviderId.fromId(it.service) }
          ?.takeIf { AiKeyBilling.applies(it) }
      },
      setBilling = { id, billing ->
        KeyStoreWriteLock.mutex.withLock {
          val fingerprint = keys().fingerprint(id) ?: return@withLock false
          keys().setBilling(id, billing, fingerprint).also { saved -> if (saved) keyStates.recordBilling(id, fingerprint, billing) }
        }
      },
    )
  }

  /**
   * La tariffa al minuto osservata per [service] e [model]: dai pezzi pagati del registro con un costo attestato
   * (l'`usage.costUsd` del servizio), mai un prezzo scritto nel codice. Null se non ce ne sono.
   */
  internal fun observedPrice(db: PampaiDatabase, service: String, model: String): Long? {
    val rows = db.transcribeSpend().all()
      .filter { it.service == service && it.model == model && it.outcome == PampaiTranscribeJobs.CHARGED && (it.chargedMicros ?: 0) > 0 && it.durationMillis > 0 }
      .takeLast(5)
    if (rows.isEmpty()) return null
    val charged = rows.sumOf { it.chargedMicros!! }
    val millis = rows.sumOf { it.durationMillis }
    return ceil(charged * 60_000.0 / millis).toLong().takeIf { it > 0 }
  }

  private fun online(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching true
    val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }.getOrDefault(true)
}
