package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.pampa.pampai.core.assistant.chat.MathText

/**
 * F12.pampai.6b1 (C1, § 3) · **Le regole del Markdown di Aria in un posto solo.** Il Markdown si disegna in due posti (la
 * bolla dell'engine nella chat e nella chat nuova; `ResponseBody` nella card dell'overlay) e resteranno due fino alla `.8`;
 * ma l'arrivo, le opzioni, la riscrittura delle formule e il taglio del `[[` aperto stanno qui, e li usano tutti e due.
 * Quando arriva P-42, i blocchi disegnati dall'app entrano da questo file.
 */

/**
 * L'arrivo del testo della chat: carattere per carattere, **250 ms** dietro al testo arrivato (di serie 16), cosi' il
 * Markdown sa che blocco e' prima che il testo compaia (un elenco nasce elenco). 250 e non 300 [O]: l'engine sparge un pezzo
 * su al piu' 200 ms, quindi ogni carattere comincia a comparire entro 450 ms + un fotogramma dal suo arrivo (esclusa
 * l'ultima parola a meta', che aspetta la sua fine). `exit = Cut`: quando la stessa bolla torna vuota (la bolla `"live"`
 * della chat nuova, una domanda che riparte) il testo vecchio sparisce di colpo. Il taglio di «Rigenera» invece sta in
 * `MessageSlot` (§ 3.1).
 */
val AriaArrival: FluidTextArrival = FluidTextArrival.Streaming.copy(lagMillis = AriaArrivalLagMillis, exit = FluidTextExit.Cut)

/** Il ritardo dell'arrivo della chat, in millisecondi (lo segue anche il tick per carattere, `ReplyTicker`). */
const val AriaArrivalLagMillis: Int = 250

/** Le opzioni del Markdown di Aria: quelle dell'assistente dell'engine (i marcatori `[[chip]]` chiusi spariscono). */
val AriaMarkdownOptions: FluidMarkdownOptions = FluidAssistantMarkdownOptions

object AriaMarkdown {

  /** Quanto indietro si guarda per un `[[` rimasto aperto in coda. */
  const val OpenChipWindow: Int = 80

  /**
   * Il testo da disegnare: le formule riscritte ([MathText.rewrite]) e, **solo mentre il testo arriva**
   * ([AssistantState.Answering]), senza il `[[` rimasto aperto in coda. Il testo salvato non cambia.
   */
  fun shown(text: String, live: AssistantState?): String = shown(text, answering = live is AssistantState.Answering)

  /** Come l'altra, per chi sa gia' se il testo sta arrivando (`ResponseBody`). */
  fun shown(text: String, answering: Boolean): String = MathText.rewrite(if (answering) cutOpenChip(text) else text)

  /**
   * Il testo che si ferma prima di un `[[` aperto negli ultimi [OpenChipWindow] caratteri: mentre arriva, il modello puo'
   * aver scritto `[[segue:Fai` senza ancora `]]`, e `hideChipMarkers` toglie solo i marcatori chiusi. Un `[[` dentro un
   * blocco di codice aperto sparisce per qualche centinaio di millisecondi e torna appena arriva `]]`: va bene (il difetto
   * vero del codice e' P-60, nella `.6b2`).
   */
  fun cutOpenChip(text: String): String {
    // Una «[» sola in coda puo' essere l'inizio di un `[[`: si aspetta il pezzo dopo, cosi' il testo mostrato non si
    // accorcia mai mentre arriva (prima «…[», poi «…» quando arriva la seconda).
    if (text.endsWith("[") && !text.endsWith("[[")) return cutOpenChip(text.dropLast(1))
    val from = (text.length - OpenChipWindow).coerceAtLeast(0)
    val open = text.lastIndexOf("[[").takeIf { it >= from } ?: return text
    if (text.indexOf("]]", startIndex = open + 2) >= 0) return text
    return text.substring(0, open)
  }
}
