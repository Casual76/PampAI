package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * F12.pampai.5a · I fogli delle scelte della trascrizione lunga (P-36 § 4–7), la parte senza schermo: dal `jobId` di
 * `pampai://transcribe/confirm/<jobId>` (la notifica di PampAI o il `confirmUri` che Notes apre) al foglio da mostrare, e
 * dalla risposta alla chiamata giusta dell'ospite.
 *
 * - **Prezzo sconosciuto (C3)**: «Trascrivi», «Non chiedere più» (il sì per quel modello, G2, poi trascrive), «Annulla»
 *   (`price_refused`, zero spesa).
 * - **Fatturazione della chiave (G3, H5)**: «Sì», «No», «Non lo so» (la chiave conta a pagamento).
 * - **Quota delle parole (C4)**: «Aspetta», «Continua senza i tempi», «Usa un altro servizio» se l'engine ne offre uno.
 * - **Pezzo forse pagato (§ 5)**: «Riprova» (potresti pagare due volte), «Salta il pezzo».
 *
 * Testi in italiano; dell'app solo il nome; nessun titolo della registrazione, nessuna cartella, nessun importo. Le
 * chiamate a Room e all'ospite vanno su [io], mai sul filo principale. Una pausa che non c'e' piu' (decisa altrove,
 * finita, annullata) non da' nessun foglio; una risposta vecchia la scarta l'engine col `decisionId`.
 */
open class TranscribeChoices(
  private val parts: () -> TranscribeParts?,
  private val labelOf: (String) -> String,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) {
  data class Option(val id: String, val label: String)

  data class Sheet(
    val packageName: String,
    val jobId: String,
    val reason: String,
    val decisionId: String?,
    val title: String,
    val message: String,
    val options: List<Option>,
    val billingProvider: ProviderId? = null,
  ) {
    override fun toString() = "Sheet(reason=$reason, options=${options.map { it.id }})"
  }

  /** Il foglio per il lavoro [jobId] in pausa con una scelta di PampAI, o null. */
  open suspend fun sheet(jobId: String): Sheet? = withContext(io) {
    val p = parts() ?: return@withContext null
    val job = runCatching { p.jobs.all() }.getOrDefault(emptyList())
      .firstOrNull { it.jobId == jobId && !it.finished && it.state == "paused" && it.reason in REASONS } ?: return@withContext null
    val app = labelOf(job.packageName)
    val reason = job.reason!!
    when (reason) {
      PRICE -> Sheet(
        job.packageName, job.jobId, reason, job.control.decisionId,
        title = "$app: prezzo sconosciuto",
        message = listOfNotNull(
          job.control.quote?.let { "Il prezzo di ${it.model} su ${serviceName(it.service)} è sconosciuto." },
          AiAssistTexts.transcription(PRICE, LANGUAGE),
        ).joinToString("\n\n"),
        options = listOf(Option(CONFIRM, "Trascrivi"), Option(REMEMBER, "Non chiedere più"), Option(CANCEL, "Annulla")),
      )
      BILLING -> {
        val provider = runCatching { p.askBilling() }.getOrNull()
        Sheet(
          job.packageName, job.jobId, reason, job.control.decisionId,
          title = "$app: fatturazione della chiave",
          message = listOfNotNull(
            provider?.let { "La chiave di ${serviceName(it.id)} ha la fatturazione attiva?" },
            AiAssistTexts.transcription(BILLING, LANGUAGE),
          ).joinToString("\n\n"),
          options = listOf(Option(AiKeyBilling.Billing.id, "Sì"), Option(AiKeyBilling.Free.id, "No"), Option(AiKeyBilling.BillingAssumed.id, "Non lo so")),
          billingProvider = provider,
        )
      }
      WORDS -> Sheet(
        job.packageName, job.jobId, reason, job.control.decisionId,
        title = "$app: tempi delle parole",
        message = AiAssistTexts.transcription(WORDS, LANGUAGE),
        options = listOfNotNull(
          Option(WAIT, "Aspetta"),
          Option(WITHOUT_WORDS, "Continua senza i tempi"),
          Option(OTHER_SERVICE, "Usa un altro servizio").takeIf { job.fallback != null },
        ),
      )
      else -> Sheet(
        job.packageName, job.jobId, reason, job.control.decisionId,
        title = "$app: possibile addebito",
        message = AiAssistTexts.transcription(UNCERTAIN, LANGUAGE),
        options = listOf(Option(RETRY, "Riprova"), Option(SKIP, "Salta il pezzo")),
      )
    }
  }

  /** La risposta [option] al foglio [sheet]; false se PampAI non ha la trascrizione o la scelta non e' del foglio. */
  open suspend fun answer(sheet: Sheet, option: String): Boolean = withContext(io) {
    val p = parts() ?: return@withContext false
    if (sheet.options.none { it.id == option }) return@withContext false
    val job: AiAssistTranscribeJob? = runCatching { p.jobs.get(sheet.packageName, sheet.jobId) }.getOrNull()
    runCatching {
      when (sheet.reason) {
        PRICE -> {
          if (option == REMEMBER) job?.control?.quote?.let { p.approve(sheet.packageName, it.service, it.model) }
          p.host.confirmPrice(sheet.packageName, sheet.jobId, option != CANCEL, sheet.decisionId)
        }
        BILLING -> {
          sheet.billingProvider?.let { p.setBilling(it, AiKeyBilling.of(option)) }
          p.host.billingChanged(sheet.packageName, sheet.jobId)
        }
        else -> p.host.choose(sheet.packageName, sheet.jobId, option, sheet.decisionId)
      }
    }.isSuccess
  }

  companion object {
    const val PRICE = "price_confirm"
    const val BILLING = "key_billing"
    const val WORDS = "words_quota"
    const val UNCERTAIN = "uncertain_spend"
    const val CONFIRM = "confirm"
    const val REMEMBER = "remember"
    const val CANCEL = "cancel"
    const val WAIT = "wait"
    const val WITHOUT_WORDS = "continue_without_words"
    const val OTHER_SERVICE = "other_service"
    const val RETRY = "retry"
    const val SKIP = "skip"
    private const val LANGUAGE = "it"
    private val REASONS = setOf(PRICE, BILLING, WORDS, UNCERTAIN)

    /** Il `jobId` da `pampai://transcribe/confirm/<jobId>`, o null. */
    fun jobIdOf(scheme: String?, host: String?, segments: List<String>): String? =
      segments.takeIf { scheme == "pampai" && host == "transcribe" && it.size == 2 && it[0] == "confirm" }?.get(1)
        ?.takeIf { AiAssistDictation.validOpId(it) }

    fun serviceName(id: String): String = when (id) {
      ProviderId.GROQ.id -> "Groq"
      ProviderId.GEMINI.id -> "Gemini"
      ProviderId.OPENROUTER.id -> "OpenRouter"
      ProviderId.MISTRAL.id -> "Mistral"
      else -> id
    }
  }
}
