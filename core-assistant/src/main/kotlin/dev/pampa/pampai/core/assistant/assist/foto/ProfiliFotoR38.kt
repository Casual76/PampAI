package dev.pampa.pampai.core.assistant.assist.foto

import dev.antigravity.fluidengine.ai.provider.ProviderId

/**
 * F12.pampai.27a · Cosa sa fare un modello di foto, oltre a quello che dice il catalogo.
 *
 * @param misura la risoluzione da chiedere (`ImageEditRequest.size`); null = quella di serie del servizio, non si chiede niente.
 * @param mascheraNativa il modello usa da se' la selezione. Per gli altri la selezione non lascia il telefono.
 * @param proporzioni quelle che il modello restituisce: il ritaglio di una zona si allarga alla piu' vicina. Senza, la foto
 *   tornerebbe con proporzioni diverse dal ritaglio e il ponte la butterebbe **dopo averla pagata**. Vuoto = non si sanno.
 * @param latoLungo il lato lungo della copia senza selezione, in pixel, per dire prima che sara' piu' piccola; null = non si sa.
 */
internal data class ProfiloFoto(
  val misura: String? = null,
  val mascheraNativa: Boolean = false,
  val proporzioni: List<String> = emptyList(),
  val latoLungo: Int? = null,
)

/**
 * **Ripiego sulla R38, fino alla R40 (P-112).** L'engine non da' ancora le misure e le proporzioni di ogni modello: qui
 * ci sono solo quelle lette nei documenti, con la data. Le proporzioni non si mandano al servizio (`ImageEditRequest` non ha
 * dove scriverle): servono a ritagliare la zona in una forma che torna uguale.
 *
 * Letto il 20/12/2026 su `ai.google.dev/gemini-api/docs/models/gemini-3.1-flash-lite-image`: solo 1K, dieci proporzioni. La
 * stessa pagina parla anche di quattordici, e quelle di Google Cloud ne aggiungono quattro (1:4, 4:1, 1:8, 8:1): restano
 * fuori finche' non concordano.
 */
internal object ProfiliFotoR38 {
  private val profili = mapOf(
    // 1K: la misura col prezzo in `CostTable`.
    (ProviderId.GEMINI to "gemini-3.1-flash-lite-image") to ProfiloFoto(
      misura = "1K", proporzioni = listOf("1:1", "3:2", "2:3", "3:4", "4:3", "4:5", "5:4", "9:16", "16:9", "21:9"), latoLungo = 1024,
    ),
    // L'unico con la selezione nativa nella R38.
    (ProviderId.GEMINI to "gemini-nano-banana-3") to ProfiloFoto(mascheraNativa = true),
  )

  fun di(servizio: ProviderId, modello: String): ProfiloFoto = profili[servizio to modello] ?: ProfiloFoto()
}
