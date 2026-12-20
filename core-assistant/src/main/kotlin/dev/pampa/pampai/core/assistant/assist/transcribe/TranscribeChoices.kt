package dev.pampa.pampai.core.assistant.assist.transcribe

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeJob
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.KeyStoreWriteLock
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Un foglio è una fotografia della sola decisione mostrata. Non contiene testo o titolo dell'audio. */
open class TranscribeChoices(
  private val parts: suspend () -> TranscribeParts?,
  private val labelOf: (String) -> String,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) {
  data class Option(val id: String, val label: String)
  data class Quote(val service: String, val model: String, val revision: Long, val amount: Long?, val currency: String)
  data class Sheet(
    val packageName: String,
    val jobId: String,
    val reason: String,
    val decisionId: String,
    val title: String,
    val message: String,
    val options: List<Option>,
    val createdAt: Long = 0,
    val quote: Quote? = null,
    val key: BillingTarget? = null,
    val rememberWarning: String? = null,
  ) {
    override fun toString() = "Sheet(reason=$reason, options=${options.map { it.id }})"
  }

  private fun AiAssistTranscribeJob.quote() = control.quote?.let {
    Quote(it.service, it.model, it.keyRevision, it.estimatedMicros, it.currency)
  }

  open suspend fun sheet(address: ChoiceAddress): Sheet? = withContext(io) {
    val p = parts() ?: return@withContext null
    synchronized(p.jobs) {
      val j = p.jobs.get(address.owner, address.job) ?: return@synchronized null
      if (ChoiceAddress.of(j) != address || p.clock() >= j.expiresAt) return@synchronized null
      val app = labelOf(j.packageName)
      val reason = checkNotNull(j.reason)
      fun build(title: String, message: String, options: List<Option>, key: BillingTarget? = null, warning: String? = null) =
        Sheet(j.packageName, j.jobId, reason, address.decision, "$app · $title", message, options,
          j.createdAt, j.quote(), key, warning)
      when (reason) {
        PRICE -> {
          val quote = j.quote() ?: return@synchronized null
          val unknown = quote.amount == null
          val message = buildList {
            add("${serviceName(quote.service)} · ${quote.model}")
            add(j.durationMillis?.let { "L’audio dura ${(it + 59_999) / 60_000} min." }
              ?: "Durata dell’audio in corso di verifica.")
            if (j.receipt.spent) {
              add(if (j.receipt.cost == "unknown") "La spesa precedente non è nota."
                else "Già spesi ${amount(j.receipt.spentMicros, j.receipt.currency)}.")
            }
            if (quote.amount == null) {
              add("Il prezzo di questo modello non è noto.")
              add("Dopo il primo uso PampAI conoscerà il prezzo e non chiederà più, se il servizio comunica il costo.")
            } else add("Per la parte restante la stima è di ${amount(quote.amount, quote.currency)}.")
          }.joinToString("\n\n")
          build(if (unknown) "Prezzo sconosciuto" else "Conferma la spesa", message,
            listOf(Option(CONFIRM, "Trascrivi"), Option(CANCEL, "Annulla")),
            warning = if (unknown) "Da adesso $app potrà usare questo modello senza chiedere e la spesa non avrà un limite. Puoi rivederlo o toglierlo in PampAI." else null)
        }
        BILLING -> {
          val target = p.target(j)
          if (target == null) {
            // Una dichiarazione già resa o una selezione mutata richiede una nuova valutazione.
            p.host.billingChanged(j.packageName, j.jobId)
            // Se gli archivi si stavano aprendo quando la persona ha risposto, il risveglio è mancato anche agli altri
            // lavori fermi sulla stessa chiave: resterebbero in pausa fino alla scadenza.
            p.jobs.all().filter { it.reason == BILLING && !it.finished && p.billingDeclared(it) }
              .forEach { p.host.billingChanged(it.packageName, it.jobId) }
            return@synchronized null
          }
          build("Fatturazione della chiave",
            "La chiave di ${serviceName(target.provider.id)} ha la fatturazione attiva?\n\nSe scegli «Non lo so», PampAI la considera a pagamento.",
            listOf(Option(AiKeyBilling.Billing.id, "Sì"), Option(AiKeyBilling.Free.id, "No"),
              Option(AiKeyBilling.BillingAssumed.id, "Non lo so")), key = target)
        }
        WORDS -> build("Tempi delle parole", AiAssistTexts.transcription(reason, "it"), listOfNotNull(
          Option("wait", "Aspetta"), Option("continue_without_words", "Continua senza i tempi"),
          Option("other_service", "Usa un altro servizio").takeIf { j.fallback != null }))
        UNCERTAIN -> {
          val free = p.jobs.uncertainPieceIsFree(j)
          build(if (free) "Pezzo senza risposta" else "Possibile addebito",
            if (free) "Il servizio gratuito non ha restituito il testo. Puoi riprovare o saltare il pezzo."
            else AiAssistTexts.transcription(reason, "it"),
            listOf(Option("retry", "Riprova"), Option("skip", "Salta il pezzo")))
        }
        else -> {
          val guidance = when (reason) {
            "budget" -> "Il limite di spesa è stato raggiunto. Controlla il budget prima di riprendere."
            "charge_unresolved" -> "Decidi prima se saltare il pezzo senza risposta o riprovare nell’altra trascrizione."
            "uri_lost" -> "Apri $app e concedi di nuovo l’accesso alla registrazione."
            else -> return@synchronized null
          }
          build("Trascrizione in pausa", guidance, listOf(Option(CLOSE, "Chiudi")))
        }
      }
    }
  }

  open suspend fun answer(sheet: Sheet, option: String): Boolean = withContext(io) {
    val p = parts() ?: return@withContext false
    val remember = option == REMEMBER && sheet.rememberWarning != null
    if (!remember && sheet.options.none { it.id == option }) return@withContext false
    val address = ChoiceAddress(sheet.packageName, sheet.jobId, sheet.decisionId)
    runCatching {
      KeyStoreWriteLock.mutex.withLock {
        synchronized(p.jobs) {
          fun read() = p.jobs.get(address.owner, address.job)
          val j = read() ?: return@synchronized false
          if (ChoiceAddress.of(j) != address || j.createdAt != sheet.createdAt || j.reason != sheet.reason ||
            p.clock() >= j.expiresAt) return@synchronized false
          when (sheet.reason) {
            PRICE -> {
              val q = sheet.quote ?: return@synchronized false
              if (j.quote() != q || j.confirmModels.isEmpty()) return@synchronized false
              val yes = option != CANCEL
              val confirm = { p.host.confirmPrice(j.packageName, j.jobId, yes, sheet.decisionId) }
              if (remember) {
                if (q.amount != null || p.cloud.capabilities(j.packageName).services.none {
                    it.service == q.service && it.model == q.model && it.keyRevision == q.revision && it.cost == "unknown"
                  }) return@synchronized false
                p.jobs.rememberOnConfirmation(j) { confirm() }
              } else confirm()
              val saved = read() ?: return@synchronized false
              if (yes) !saved.finished && saved.reason == null && saved.approvedModels.containsAll(j.confirmModels)
              else saved.reason == "price_refused"
            }
            BILLING -> {
              val key = sheet.key ?: return@synchronized false
              val waiting = p.jobs.all().filter { it.reason == BILLING && !it.finished && p.jobs.savedTarget(it) == key }
              if (p.target(j) != key) {
                waiting.forEach { p.host.billingChanged(it.packageName, it.jobId) }
                return@synchronized false
              }
              if (!runBlocking { p.setBilling(key, AiKeyBilling.of(option)) }) return@synchronized false
              waiting.forEach { p.host.billingChanged(it.packageName, it.jobId) }
              read()?.reason != BILLING
            }
            else -> if (option == CLOSE) true else {
              // R39: un altro `decisionId` puo' essere la stessa domanda con una proposta nuova. Vale solo l'esito.
              p.host.choose(j.packageName, j.jobId, option, sheet.decisionId) == AiAssistChoiceOutcome.Applied
            }
          }
        }
      }
    }.getOrDefault(false)
  }

  companion object {
    const val PRICE = "price_confirm"
    const val BILLING = "key_billing"
    const val WORDS = "words_quota"
    const val UNCERTAIN = "uncertain_spend"
    const val CONFIRM = "confirm"
    const val REMEMBER = "remember"
    const val CANCEL = "cancel"
    const val CLOSE = "close"
    fun amount(micros: Long, currency: String) =
      BigDecimal.valueOf(micros, 6).stripTrailingZeros().toPlainString().replace('.', ',') + " " + currency

    fun serviceName(id: String): String = when (id) {
      ProviderId.GROQ.id -> "Groq"
      ProviderId.GEMINI.id -> "Gemini"
      ProviderId.OPENROUTER.id -> "OpenRouter"
      ProviderId.MISTRAL.id -> "Mistral"
      else -> id
    }
  }
}
