package dev.pampa.pampai.core.assistant.chat

/**
 * F12.pampai.6c (C7) · Le azioni della fila «Cosa vuoi fare» nel «+» del campo. Ognuna, scelta, diventa una pillola nel
 * campo che si toglie con la X, e porta una riga nel contesto in coda della domanda che parte con lei.
 *
 * La fila si accende per sottofase: oggi c'e' solo [WebSearch]; le altre hanno gia' il loro posto ([phase]) e si accendono
 * con [shipped] quando arriva il loro lavoro. Nessuna voce finta o spenta si mostra prima. **Niente «Pensa di più»**
 * (DC-3; PA-12 non cambia): non e' un'azione del campo e non lo diventa.
 *
 * Senza Compose: le icone e il disegno sono di `:feature-assistant`.
 */
enum class ComposerActionKind(
  /** L'identita' stabile (prove, salvataggio della pillola). */
  val id: String,
  /** La voce della fila «Cosa vuoi fare». */
  val label: String,
  /** La parola della pillola nel campo. */
  val pillLabel: String,
  /** La sottofase che la accende (piano 4.0, § 5). */
  val phase: String,
  /** Vero quando la sua sottofase c'e': solo allora compare nella fila. */
  val shipped: Boolean,
) {
  /** La ricerca resta automatica: la pillola la obbliga (C7, .6c). */
  WebSearch("cerca-web", "Cerca sul web", "Cerca sul web", ".6c", shipped = true),

  /** I grafici (.21a). */
  Chart("grafico", "Grafico", "Grafico", ".21a", shipped = false),

  /** Le pagine, anche interattive (.21b). */
  Page("pagina", "Pagina", "Pagina", ".21b", shipped = false),

  /** Le immagini da una descrizione (.25). */
  Image("immagine", "Immagine", "Immagine", ".25", shipped = false),

  /** La voce dal vivo (.26). */
  LiveVoice("voce-dal-vivo", "Parla dal vivo", "Parla dal vivo", ".26", shipped = false),
  ;

  companion object {
    /** Le azioni che la fila mostra oggi, nell'ordine della fila. */
    val available: List<ComposerActionKind> get() = entries.filter { it.shipped }

    /** L'azione con questo [id], o null. */
    fun of(id: String): ComposerActionKind? = entries.firstOrNull { it.id == id }
  }
}
