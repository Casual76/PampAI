package dev.pampa.pampai.core.assistant.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeParts
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.research.ResearchSources
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * Errore aggregato restituito quando uno o piu' passi di una revoca falliscono nonostante il completamento
 * degli altri passi (solo nomi di passo e tipi d'eccezione, mai testo utente).
 */
class RevocationPartialException(
  val failedSteps: List<String>,
  cause: Throwable,
) : IllegalStateException("Revoca completata parzialmente (${failedSteps.joinToString(", ")})", cause)

/**
 * F12.pampai.4a2 · Tabella delle revoche (4 operazioni distinte, ognuna con il proprio perimetro esatto):
 * 1. [forgetApp] («Dimentica l'app»): revoca consensi + ferma subito le domande in corso (`host.forget`),
 *    cancella `assist_history` con guardia generazionale dentro la FIFO, chiama l'hook chat/file per `.4b`/`.4c` (con la
 *    guardia del registro delle chat dei file attorno alla revoca, F12.pampai.4b L2),
 *    cancella i ricordi proposti dall'app e resetta il blocco memoria. Non tocca **mai** le chat normali di PampAI.
 * 2. [clearAppHistory] («Togli la cronologia»): cancella solo `assist_history` + hook chat/file;
 *    lascia intatti consensi, domande in corso, ricordi proposti e chat normali.
 * 3. [forgetAppMemories] («Togli i ricordi di quest'app»): cancella solo i ricordi originati dall'app;
 *    lascia intatti consensi, cronologia «Dalle app» e chat normali.
 * 4. [revokeSourceGrant] («Revoca la fonte»): delega una sola volta a `ResearchSources.revoke(grantId)` (che revoca
 *    il `SourceGrant`, invalida cache/ricevute e cancella i ricordi del grant sotto lo stesso mutex); lascia intatti
 *    consensi Assist e cronologia «Dalle app».
 *
 * Tutte le revoche confermate girano su uno scope applicativo resiliente (`SupervisorJob` + `NonCancellable`),
 * cosi' la chiusura della pagina o la distruzione del ViewModel non lasciano mai una revoca a meta' (K6).
 */
@Singleton
class AssistRevocationCoordinator internal constructor(
  private val host: () -> AiAssistHost,
  private val historyStore: AssistHistoryStore,
  private val memoryRepository: MemoryRepository,
  private val revokeGrant: suspend (String) -> Unit,
  private val onForgetChats: suspend (String) -> Unit = {},
  /** L2: la guardia del registro delle chat dei file, per «Dimentica l'app». */
  private val onBeginForgetChats: (String) -> Unit = {},
  private val onEndForgetChats: (String, () -> Boolean) -> Unit = { _, _ -> },
  /** F12.pampai.19: guardia di cancellazione per app fin dall'inizio di «Togli la cronologia» (prima di `assist_history`). */
  private val onBeginClearChats: (String) -> Unit = {},
  private val onEndClearChats: (String) -> Unit = {},
  @Suppress("UNUSED_PARAMETER") clock: () -> Long = System::currentTimeMillis,
  io: CoroutineDispatcher = Dispatchers.IO,
  private val transcription: (() -> TranscribeParts?)? = null,
) {
  @Inject constructor(
    hosting: PampaiAssistHosting,
    historyStore: AssistHistoryStore,
    memoryRepository: MemoryRepository,
    researchSources: ResearchSources,
    chats: dev.pampa.pampai.core.assistant.assist.files.AssistChatRepository,
  ) : this(
    host = { hosting.host },
    transcription = { hosting.transcriptionParts },
    historyStore = historyStore,
    memoryRepository = memoryRepository,
    // K8: una sola cancellazione dei ricordi del grant, dentro ResearchSources.revoke sotto mutex.
    revokeGrant = { id -> researchSources.revoke(id) },
    // F12.pampai.4b: «Dimentica l'app» e «Togli la cronologia» tolgono subito le chat dei file dell'app, i turni e le
    // copie (le conversazioni normali di PampAI no).
    onForgetChats = { pkg -> chats.deleteAppChats(pkg) },
    onBeginForgetChats = { pkg -> chats.beginOwnerRevoke(pkg) },
    onEndForgetChats = { pkg, allowed -> chats.endOwnerRevoke(pkg, allowed) },
    onBeginClearChats = { pkg -> chats.beginOwnerClear(pkg) },
    onEndClearChats = { pkg -> chats.endOwnerClear(pkg) },
  )

  private val scope = CoroutineScope(SupervisorJob() + io)

  private fun parts(pkg: String): TranscribeParts? {
    if (transcription == null || !host().policy.allows(pkg, AiAssistPolicy.ScopeTranscribe)) return null
    // Senza parti non ci sono invii nel processo. Alla prossima attach R38 ritira
    // le righe con revisione precedente al no, già persistito nei consensi.
    return transcription.invoke()
  }

  suspend fun warning(pkg: String): String? = withContext(Dispatchers.IO) {
    val p = parts(pkg) ?: return@withContext null
    val jobs = p.jobs.all().filter { it.packageName == pkg && !it.finished }
    if (jobs.isEmpty()) return@withContext null
    val total = jobs.sumOf { it.receipt.spentMicros }
    val amount = TranscribeChoices.amount(total, jobs.first().receipt.currency)
    val cost = if (jobs.any { it.receipt.cost == "unknown" }) "Spesa non nota." else "Già spesi $amount."
    val count = if (jobs.size == 1) "1 trascrizione in corso" else "${jobs.size} trascrizioni in corso"
    "La revoca annulla $count. $cost"
  }

  private fun retire(pkg: String) {
    val p = parts(pkg) ?: return
    synchronized(p.jobs) {
      val db = p.db()
      try {
        p.host.sweep()
      } finally {
        // Gli importi e i tetti continuano a proteggere l'app anche dopo un nuovo consenso.
        db.runInTransaction {
          db.modelApprovals().deleteFor(pkg)
          db.transcribeJobs().clearLabels(pkg)
        }
      }
      p.reconcile()
      check(p.jobs.all().none { it.packageName == pkg && !it.released })
    }
  }

  /**
   * R39: [ConsentNotSavedException] se la scelta non e' salvata. Una revoca prova comunque tutta la sua pulizia: se il
   * permesso e' gia' cambiato e fallisce solo quella, lo dice [ConsentCleanupException]. Un errore della pulizia non
   * prende mai il posto di quello della scelta.
   */
  suspend fun changeAppConsent(pkg: String, state: AiAssistConsentState) = runDurable {
    val change = runCatching { host().setAppConsent(pkg, state).requireSaved() }
    val cleanup = if (state == AiAssistConsentState.Allowed) emptyList() else listOfNotNull(
      runCatching { historyStore.discardTimings(pkg) }.exceptionOrNull(),
      runCatching { retire(pkg) }.exceptionOrNull(),
    )
    change.onFailure { e -> cleanup.forEach(e::addSuppressed) }.getOrThrow()
    if (cleanup.isNotEmpty()) {
      throw ConsentCleanupException(cleanup.first().also { first -> cleanup.drop(1).forEach(first::addSuppressed) })
    }
  }

  /**
   * «Dimentica l'app»: revoca consensi, ferma domande in corso, svuota cronologia/chat/file/ricordi dell'app e
   * resetta il blocco memoria. Esegue tutti i passi anche se uno fallisce e completa anche se il chiamante si annulla.
   */
  suspend fun forgetApp(packageName: String) = runDurable {
    val errors = mutableListOf<Pair<String, Throwable>>()
    val assistHost = try {
      host()
    } catch (t: Throwable) {
      errors += "host" to t
      null
    }
    historyStore.beginForget(packageName)
    // L2: durante la revoca nessuna chat dei file dell'app si scrive (un file arrivato a meta' non la fa riapparire).
    try {
      onBeginForgetChats(packageName)
    } catch (t: Throwable) {
      errors += "chats_guard" to t
    }
    val allowed = { runCatching { host().consents.appConsent(packageName) == AiAssistConsentState.Allowed }.getOrDefault(false) }
    // F12.pampai.19: la guardia delle chat resta alzata fino a dopo la cancellazione delle chat ([onForgetChats]), cosi'
    // fra `forget` e la cancellazione non c'e' una finestra in cui un filo importato si salva, si conferma all'app e
    // sparisce un istante dopo.
    try {
      try {
        if (assistHost != null) {
          try {
            assistHost.forget(packageName)
          } catch (t: Throwable) {
            errors += "consents" to t
          }
        }
      } finally {
        historyStore.endForget(packageName, allowed)
      }
      try {
        retire(packageName)
      } catch (t: Throwable) {
        errors += "transcribe" to t
      }
      try {
        historyStore.deleteApp(packageName)
      } catch (t: Throwable) {
        errors += "history" to t
      }
      try {
        onForgetChats(packageName)
      } catch (t: Throwable) {
        errors += "chats" to t
      }
    } finally {
      try {
        onEndForgetChats(packageName, allowed)
      } catch (t: Throwable) {
        errors += "chats_guard" to t
      }
    }
    try {
      memoryRepository.forgetFromApp(packageName)
    } catch (t: Throwable) {
      errors += "memory" to t
    }
    try {
      memoryRepository.setAppBlocked(packageName, false)
    } catch (t: Throwable) {
      errors += "memory_block" to t
    }
    if (errors.isNotEmpty()) {
      val first = errors.first().second
      errors.drop(1).forEach { (_, e) -> first.addSuppressed(e) }
      throw RevocationPartialException(errors.map { "${it.first}:${it.second::class.java.simpleName}" }, first)
    }
  }

  /** «Togli la cronologia»: solo `assist_history` dell'app + hook chat/file; consensi, domande in corso e ricordi intatti. */
  suspend fun clearAppHistory(packageName: String) = runDurable {
    val errors = mutableListOf<Pair<String, Throwable>>()
    // F12.pampai.19: alza la guardia fin dall'inizio (prima di `assist_history`) fino alla fine di `onForgetChats`, cosi'
    // nessun filo importato viene confermato in mezzo e poi cancellato subito dopo.
    var guarded = false
    try {
      onBeginClearChats(packageName)
      guarded = true
    } catch (t: Throwable) {
      errors += "chats_guard" to t
    }
    try {
      try {
        historyStore.deleteApp(packageName)
      } catch (t: Throwable) {
        errors += "history" to t
      }
      try {
        onForgetChats(packageName)
      } catch (t: Throwable) {
        errors += "chats" to t
      }
    } finally {
      if (guarded) {
        try {
          onEndClearChats(packageName)
        } catch (t: Throwable) {
          errors += "chats_guard" to t
        }
      }
    }
    if (errors.isNotEmpty()) {
      val first = errors.first().second
      errors.drop(1).forEach { (_, e) -> first.addSuppressed(e) }
      throw RevocationPartialException(errors.map { "${it.first}:${it.second::class.java.simpleName}" }, first)
    }
  }

  /** «Togli i ricordi di quest'app»: solo i ricordi originati da [packageName]; consensi e cronologia intatti. */
  suspend fun forgetAppMemories(packageName: String) = runDurable {
    memoryRepository.forgetFromApp(packageName)
  }

  /** «Revoca la fonte»: revoca il `SourceGrant` e rimuove i ricordi legati a quel grant; consensi Assist e cronologia intatti. */
  suspend fun revokeSourceGrant(grantId: String) = runDurable {
    revokeGrant(grantId)
  }

  /** Esegue il lavoro sullo scope applicativo in `NonCancellable`, cosi' la distruzione del ViewModel non lo tronca. */
  private suspend fun runDurable(block: suspend () -> Unit) {
    val work = scope.async { withContext(NonCancellable) { block() } }
    work.await()
  }
}
