package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.provider.ProviderId

/**
 * F12.pampai.27a · Cosa sa fare un modello di foto, oltre a quello che dice il catalogo.
 *
 * @param misura la risoluzione da chiedere (`ImageEditRequest.size`); null = quella di serie del servizio, non si chiede niente.
 * @param mascheraNativa il modello usa da se' la selezione. Per gli altri la selezione non lascia il telefono.
 */
internal data class ProfiloFoto(val misura: String? = null, val mascheraNativa: Boolean = false)

/**
 * **Ripiego sulla R38, fino alla R40 (P-112).** L'engine non da' ancora le misure e le proporzioni di ogni modello: qui
 * ci sono solo quelle che servono a inviare e a dire il prezzo. Le proporzioni mancano apposta, perche' `ImageEditRequest`
 * non ha dove scriverle. I lati in pixel per la risposta alle app si aggiungono solo dopo averli letti nei documenti.
 */
internal object ProfiliFotoR38 {
  private val profili = mapOf(
    // 1K: la misura col prezzo in `CostTable`.
    (ProviderId.GEMINI to "gemini-3.1-flash-lite-image") to ProfiloFoto(misura = "1K"),
    // L'unico con la selezione nativa nella R38.
    (ProviderId.GEMINI to "gemini-nano-banana-3") to ProfiloFoto(mascheraNativa = true),
  )

  fun di(servizio: ProviderId, modello: String): ProfiloFoto = profili[servizio to modello] ?: ProfiloFoto()
}
