package dev.pampa.pampai.core.assistant.usage

import android.util.Log
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageEvent
import dev.antigravity.fluidengine.ai.orchestrator.AiUsageSink
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.pampa.pampai.core.assistant.db.UsageEventDao
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Cosa ha consumato una chiamata: un evento per riga, dal piu' recente. */
data class UsageEvent(
  val atMillis: Long,
  val provider: ProviderId,
  val model: String,
  val kind: String,
  val promptTokens: Int?,
  val completionTokens: Int?,
  val costUsd: Double?,
  val audioSeconds: Double?,
  val durationMillis: Long,
  val error: String?,
  val rateLimited: Boolean,
  val remainingRequests: Int?,
  val remainingTokens: Int?,
  val callerApp: String? = null,
  /** Per le foto, da dove viene [costUsd] (`OrigineCosto`); null per gli altri consumi. */
  val costSource: String? = null,
) {
  val tokens: Int get() = (promptTokens ?: 0) + (completionTokens ?: 0)
}

/**
 * Il tracker dei consumi: ogni chiamata a un provider (router, chat, profondo, trascrizione,
 * voce) finisce qui, su disco, e da qui escono i totali per giorno, settimana e mese. E' il
 * `AiUsageSink` dell'orchestratore: viene chiamato sul thread della domanda, quindi scrive altrove.
 */
@Singleton
class UsageRepository @Inject constructor(private val dao: UsageEventDao) : AiUsageSink {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** La risposta c'e' gia': un consumo che non si scrive non la butta e non chiude l'app. */
  private suspend fun write(row: UsageEventEntity) {
    try { dao.insert(row) } catch (e: CancellationException) { throw e } catch (e: Exception) {
      Log.w("Consumi", "consumo non scritto: ${e.javaClass.simpleName}")
    }
  }

  /** Gli eventi piu' vecchi del periodo piu' lungo che la pagina Consumi mostra non servono a nessuno. */
  suspend fun prune(nowMillis: Long) = dao.prune(nowMillis - RETENTION_MILLIS)

  // Il diniego locale non ha raggiunto il servizio. Il tetto dei gratuiti conserva la sua voce.
  private fun localCooldown(error: Throwable?) =
    (error is AiError.RateLimited && error.httpCode == null && !error.freeModelCap) ||
      (error is ProviderAdmissionDenied && error.reason == "COOLDOWN")

  override fun onTurn(event: AiUsageEvent) {
    if (event.usage == null && localCooldown(event.error)) return
    scope.launch {
      write(
        UsageEventEntity(
          atMillis = event.atMillis,
          provider = event.provider.id,
          model = event.model,
          kind = event.tier.name,
          promptTokens = event.usage?.promptTokens,
          completionTokens = event.usage?.completionTokens,
          costUsd = event.usage?.costUsd ?: CostTable.estimate(event.provider, event.model, event.usage),
          durationMillis = event.durationMillis,
          conversationId = event.conversationId,
          error = event.error?.let { describe(it) },
          rateLimited = event.rateLimited,
          remainingRequests = event.rateLimit.remainingRequests,
          remainingTokens = event.rateLimit.remainingTokens,
        ),
      )
    }
  }

  /** Una trascrizione: i secondi di audio, nessun token. */
  fun recordSpeech(provider: ProviderId, model: String, audioSeconds: Double, durationMillis: Long, error: String? = null) {
    scope.launch {
      write(
        UsageEventEntity(
          atMillis = System.currentTimeMillis(), provider = provider.id, model = model, kind = "STT",
          promptTokens = null, completionTokens = null, costUsd = CostTable.estimateAudio(provider, model, audioSeconds),
          audioSeconds = audioSeconds, durationMillis = durationMillis, conversationId = null, error = error,
          rateLimited = false, remainingRequests = null, remainingTokens = null,
        ),
      )
    }
  }

  fun observeSince(fromMillis: Long): Flow<List<UsageEvent>> = dao.observeSince(fromMillis).map { list -> list.map { it.toModel() } }

  suspend fun countToday(provider: ProviderId, dayStartMillis: Long): Int = dao.countSince(dayStartMillis, provider.id)

  suspend fun clear() = dao.deleteAll()

  /** Helper calls happen during preflight too. Account only real calls, including failures;
   * cached descriptions never reach this method. Persist even if the caller was cancelled. */
  suspend fun recordVision(provider: ProviderId, model: String, turn: ChatTurn?, durationMillis: Long,
    conversationId: Long?, error: Throwable?) = withContext(NonCancellable + Dispatchers.IO) {
    val cause = (error as? AssistantFailure)?.error ?: error
    if (turn == null && localCooldown(cause)) return@withContext
    write(UsageEventEntity(
      atMillis = System.currentTimeMillis(), provider = provider.id, model = model, kind = "VISION_HELPER",
      promptTokens = turn?.usage?.promptTokens, completionTokens = turn?.usage?.completionTokens,
      costUsd = turn?.usage?.costUsd ?: CostTable.estimate(provider, model, turn?.usage),
      durationMillis = durationMillis, conversationId = conversationId,
      // Do not store arbitrary exception messages, which may contain request details.
      error = cause?.let { if (it is AiError) describe(it) else it.javaClass.simpleName },
      rateLimited = cause is AiError.RateLimited, remainingRequests = turn?.rateLimit?.remainingRequests,
      remainingTokens = turn?.rateLimit?.remainingTokens,
    ))
  }

  /**
   * L'errore in una riga per i Consumi. Con quello che ha detto il servizio (engine 2.8.0, gia' corto
   * e senza chiavi): "richiesta rifiutata (404)" da solo non diceva mai perche', e un router sparito
   * restava un mistero a ogni domanda.
   */
  private fun describe(error: AiError): String {
    val base = when (error) {
      is AiError.RateLimited -> if (error.freeModelCap) "tetto giornaliero gratuito" else "limite di richieste"
      is AiError.Unauthorized -> "chiave rifiutata"
      is AiError.Server -> "errore del servizio (${error.code})"
      is AiError.BadRequest -> "richiesta rifiutata (${error.code})"
      is AiError.Network -> "rete"
      is AiError.Timeout -> "tempo scaduto"
      is AiError.Parse -> "risposta illeggibile"
    }
    return error.providerMessage?.takeIf { it.isNotBlank() }?.let { "$base: $it" } ?: base
  }

  private fun UsageEventEntity.toModel() = UsageEvent(
    atMillis, ProviderId.fromId(provider) ?: ProviderId.GROQ, model, kind, promptTokens, completionTokens, costUsd, audioSeconds, durationMillis, error, rateLimited, remainingRequests, remainingTokens, callerApp, costSource,
  )
}

/**
 * I prezzi pubblici di Groq e Gemini, in dollari per milione di token, per stimare una spesa che
 * il provider non dichiara (OpenRouter la dichiara e vince). Un listino locale con la sua data:
 * quando un prezzo cambia, cambia qui.
 */
object CostTable {
  const val UPDATED = "2026-09"

  private data class Price(val prompt: Double, val completion: Double)

  private val prices: Map<String, Price> = mapOf(
    // Groq (i modelli gratuiti del free tier costano zero finche' si resta nel tier).
    "groq/qwen/qwen3.8-27b" to Price(0.29, 0.59),
    "groq/llama-3.1-8b-instant" to Price(0.05, 0.08),
    "groq/llama-3.3-70b-versatile" to Price(0.59, 0.79),
    "groq/openai/gpt-oss-20b" to Price(0.10, 0.50),
    "groq/openai/gpt-oss-120b" to Price(0.15, 0.75),
    "groq/groq/compound-mini" to Price(0.15, 0.75),
    "groq/meta-llama/llama-4-scout-17b-16e-instruct" to Price(0.11, 0.34),
    // Gemini (listino a pagamento; il free tier costa zero).
    "gemini/gemini-3.6-flash" to Price(0.30, 2.50),
    "gemini/gemini-3.5-flash-lite" to Price(0.10, 0.40),
    "gemini/gemini-3.6-pro" to Price(2.00, 12.00),
    "gemini/gemini-3.5-transcribe" to Price(0.30, 2.50),
  )

  fun estimate(provider: ProviderId, model: String, usage: dev.antigravity.fluidengine.ai.provider.Usage?): Double? {
    val u = usage ?: return null
    val price = prices["${provider.id}/${model.removePrefix("models/")}"] ?: return null
    return (u.promptTokens * price.prompt + u.completionTokens * price.completion) / 1_000_000.0
  }

  /**
   * F12.pampai.27a · Le modifiche di foto, per modello **e misura** d'uscita. Si paga soprattutto la foto che torna, quindi
   * il prezzo per token del catalogo non basta a dire quanto costa: chi non e' qui ha prezzo ignoto, mai zero.
   */
  private class PhotoPrice(val image: Double, val prompt: Double)

  /**
   * Listino standard di Google, letto il 16/12/2026: 0,0336 $ a foto 1K, 0,25 $ per milione di token in ingresso. Va
   * ricontrollato prima di ogni invio vero.
   */
  private val photos: Map<String, PhotoPrice> = mapOf("gemini/gemini-3.1-flash-lite-image@1K" to PhotoPrice(0.0336, 0.25))

  /** Il prezzo da mostrare **prima** di una modifica, al centesimo per eccesso; null se non e' noto. Non e' un massimo. */
  fun photoPrice(provider: ProviderId, model: String, size: String?): Double? =
    photos["${provider.id}/$model@$size"]?.let { kotlin.math.ceil(it.image * 100 - 1e-9) / 100 }

  /**
   * La stima **dopo** una modifica riuscita: la foto piu' i token d'ingresso detti dal servizio. Il poco testo d'uscita non
   * si somma, perche' nei token d'uscita c'e' gia' la foto. Senza token detti vale [photoPrice].
   */
  fun estimatePhoto(provider: ProviderId, model: String, size: String?, usage: dev.antigravity.fluidengine.ai.provider.Usage?): Double? {
    val price = photos["${provider.id}/$model@$size"] ?: return null
    val prompt = usage?.promptTokens?.takeIf { it > 0 } ?: return photoPrice(provider, model, size)
    return price.image + prompt * price.prompt / 1_000_000.0
  }

  /** Whisper su Groq: 0,04 $ per ora di audio (large-v3), 0,111 $ (large-v3-turbo). */
  fun estimateAudio(provider: ProviderId, model: String, audioSeconds: Double): Double? {
    if (provider != ProviderId.GROQ) return null
    val perHour = if (model.contains("turbo")) 0.04 else 0.111
    return audioSeconds / 3600.0 * perHour
  }
}

/** 90 giorni: il triplo del periodo piu' lungo della pagina Consumi. */
private const val RETENTION_MILLIS = 90L * 24 * 60 * 60 * 1000
