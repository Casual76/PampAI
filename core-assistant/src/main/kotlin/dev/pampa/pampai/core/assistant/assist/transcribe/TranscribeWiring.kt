package dev.pampa.pampai.core.assistant.assist.transcribe

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultIndex
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribe
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeService
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResults
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.open
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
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
  val reconcile: () -> Long = { 0L },
  val cloud: PampaiLongTranscriber,
  val clock: () -> Long = System::currentTimeMillis,
  val setBilling: suspend (BillingTarget, AiKeyBilling) -> Boolean = { _, _ -> false },
  private val enqueue: (String, String, Long) -> Unit = { _, _, _ -> },
  val index: AiAssistResultIndex = PampaiResultIndex(db),
) {
  init {
    jobs.billingTarget = { j -> selectTarget(j, cloud.offeredTo(j.packageName)) }
  }

  /** R38 non esporta la chiave di key_billing. Solo le chiavi Ask possono aver generato la
   * domanda. Filtrare prima le rotte in attesa, poi ordinare per precisione come options(). */
  private fun selectTarget(job: AiAssistTranscribeJob, offered: List<AiAssistTranscribeService>): BillingTarget? {
    val r = job.request ?: return null
    val now = clock()
    // All'accettazione approval() precede il controllo delle quote. A preparazione
    // terminata viene invece dopo selectAvailable() e la verifica della rotta.
    val blocked = if (!job.audioReleased) emptySet() else jobs.all().flatMap { it.control.quotas.filterValues { q -> q.checkAt > now }.keys }.toSet()
    val wanted = AiAssistTranscribe.Timings.indexOf(r.timestamps)
    val candidates = offered.filter { service ->
      val id = ProviderId.fromId(service.service) ?: return@filter false
      val route = "${service.service.length}:${service.service}${service.model}"
      val wait = job.control.waitRoute?.substringBeforeLast('@')
      AiKeyBilling.applies(id) && service.billing == AiKeyBilling.Unknown &&
        (r.language != "auto" || service.auto) && "$route@${service.keyRevision}" !in blocked &&
        (wait == null || job.control.fallbackRoute != null || route == wait)
    }.sortedByDescending { AiAssistTranscribe.Timings.indexOf(it.timing) >= wanted }
    val words = candidates.filter { it.timing == "word" }
    val preserve = r.timestamps == "word" && r.onWordsQuota != "continue_without_words" && words.isNotEmpty()
    val eligible = if (preserve && job.control.fallbackRoute == null) words else candidates
    val preferred = eligible.find { "${it.service}/${it.model}" == job.preferred }
    if (job.control.fallbackRoute != null && preferred == null) return null
    val service = preferred ?: eligible.firstOrNull() ?: return null
    val provider = ProviderId.fromId(service.service) ?: return null
    val key = db().aiKeyStates().get(provider.id) ?: return null
    if (key.keyRevision != service.keyRevision || key.billing != AiKeyBilling.Unknown.id) return null
    return BillingTarget(provider, service.model, key.keyRevision, key.keyPrint)
  }

  /**
   * R38 rivaluta le pause budget in nextAttempt. Basta un giro del worker per tutti i lavori.
   * Conserviamo la pausa finché il ponte non supera anche gli altri tetti, così non si ripete l'avviso.
   */
  internal fun recheckBudget(pkg: String, folder: String?) = synchronized(jobs) {
    for (row in jobs.all()) {
      if (row.packageName != pkg || row.finished || row.released || row.state != "paused" ||
        row.reason != "budget" || row.attempt != null || row.expiresAt <= clock()) continue
      val request = row.request ?: continue
      if (folder != null && request.budget.key != folder) continue
      enqueue(pkg, row.jobId, clock())
      break
    }
  }

  /**
   * Vero se la domanda sulla fatturazione di [job] ha gia' una risposta per la stessa chiave: gli manca solo il risveglio.
   * Un servizio che adesso non c'e' (Aria spenta, rete) non e' una risposta: la domanda resta quella.
   */
  fun billingDeclared(job: AiAssistTranscribeJob): Boolean {
    val saved = jobs.savedTarget(job) ?: return false
    val key = db().aiKeyStates().get(saved.provider.id) ?: return false
    return key.keyPrint == saved.print && key.billing != AiKeyBilling.Unknown.id
  }

  fun target(job: AiAssistTranscribeJob): BillingTarget? {
    val saved = jobs.savedTarget(job) ?: return null
    val current = cloud.capabilities(job.packageName).services.singleOrNull { it.service == saved.provider.id }
      ?: return null
    val key = db().aiKeyStates().get(saved.provider.id) ?: return null
    return saved.takeIf { current.model == saved.model && current.keyRevision == saved.revision &&
      current.billing == AiKeyBilling.Unknown && key.keyPrint == saved.print && key.billing == AiKeyBilling.Unknown.id }
  }
}

data class BillingTarget(val provider: ProviderId, val model: String, val revision: Long, val print: String) {
  override fun toString() = "BillingTarget(provider=$provider)"
}

object TranscribeWiring {

  // R38 incrementa la revisione nello stesso commit del no o di «Dimentica».
  // Si può leggerla anche se la trascrizione non è disponibile.
  internal fun consentRevision(context: Context): (String) -> Long {
    val prefs = context.getSharedPreferences(PampaiAssistHosting.CONSENTS, Context.MODE_PRIVATE)
    return { pkg -> prefs.getLong("transcription-revision:$pkg", 0) }
  }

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
    val revision = consentRevision(app)
    val transcriber = PampaiLongTranscriber(
      providers = { providers().ordered(ProviderFactory.Kind.STT) },
      settings = { settings().current() },
      keyState = { id -> keyStates.observe(id, keys().fingerprint(id), keys().billing(id)) },
      budgets = jobs::budget,
      attest = jobs::attest,
      approvals = { pkg, service, model ->
        val dao = db().modelApprovals()
        dao.clearOtherModels(service, model)
        dao.get(pkg, service, model)?.consentRevision == revision(pkg)
      },
      observedMicrosPerMinute = { service, model -> observedPrice(db(), service, model) },
      pieceFile = temps::file,
      dataUsable = usable,
      online = { online(app) },
    )
    val events = PampaiTranscribeEvents(
      context = app,
      screen = PampaiScreenTime.forApp(app),
      labelOf = labelOf,
      jobs = jobs,
    )
    val host = AiAssistTranscriptionHost(jobs, transcriber, temps, events)
    return TranscribeParts(
      host, registry, jobs, keyStates, db,
      reconcile = {
        val dao = db().modelApprovals()
        // I sì delle foto stanno nella stessa tabella con la loro revisione: qui si guardano solo quelli di Notes.
        dao.all().filter { !it.service.startsWith(RicevuteFoto.PREFISSO) && it.consentRevision != revision(it.packageName) }
          .forEach { dao.deleteFor(it.packageName) }
        events.reconcile()
      },
      cloud = transcriber,
      enqueue = events::enqueue,
      setBilling = save@{ target, billing ->
        // TranscribeChoices detiene KeyStoreWriteLock dal ricontrollo del foglio fino al salvataggio.
        val id = target.provider
        val fingerprint = keys().fingerprint(id) ?: return@save false
        if (keys().billing(id) != AiKeyBilling.Unknown || !keyStates.matches(target, fingerprint)) return@save false
        keys().setBilling(id, billing, fingerprint).also { saved ->
          if (saved) keyStates.recordBilling(id, fingerprint, billing)
        }
      },
      index = index,
    )
  }

  /**
   * La tariffa al minuto osservata per [service] e [model]: dai pezzi pagati del registro con un costo attestato
   * (l'`usage.costUsd` del servizio), mai un prezzo scritto nel codice. Null se non ce ne sono.
   */
  internal fun observedPrice(db: PampaiDatabase, service: String, model: String): Long? {
    return db.transcribeSpend().observations(service, model).maxOfOrNull { row ->
      val duration = if (service == ProviderId.GROQ.id) maxOf(row.durationMillis, 10_000) else row.durationMillis
      ceil(row.chargedMicros!! * 60_000.0 / duration).toLong()
    }?.takeIf { it in 1..Long.MAX_VALUE / 86_400_000L }
  }

  // Il permesso arriva dal manifest di `engine-net`, che da questo modulo il lint non vede.
  @SuppressLint("MissingPermission")
  internal fun online(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching true
    val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }.getOrDefault(true)
}
