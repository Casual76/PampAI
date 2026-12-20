package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.pampa.pampai.core.assistant.chat.AriaChips
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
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

/** Le opzioni del Markdown di Aria: quelle dell'assistente dell'engine con `segue` sempre nascosto (P-46). */
val AriaMarkdownOptions: FluidMarkdownOptions = fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT)

object AriaMarkdown {

  /** Quanto indietro si guarda per un `[[` rimasto aperto in coda. */
  const val OpenChipWindow: Int = AriaChips.OPEN_TAIL

  /**
   * Il testo da disegnare: le formule riscritte ([MathText.rewrite]) e, **solo mentre il testo arriva**
   * ([AssistantState.Answering]), senza il `[[` rimasto aperto in coda. Il testo salvato non cambia.
   */
  fun shown(text: String, live: AssistantState?): String = shown(text, answering = live is AssistantState.Answering)

  /**
   * Come l'altra, per chi sa gia' se il testo sta arrivando (`ResponseBody`, `AssistPlainAnswer`). Con R38 (P-60)
   * `FluidMarkdownParser` preserva nativamente `[[…]]` nel codice in linea e nei recinti, quindi non serve piu' inserire
   * alcun carattere di protezione (U+2060).
   */
  fun shown(text: String, answering: Boolean): String =
    MathText.rewrite(if (answering) cutOpenChip(text) else text)

  /** Stessa regola delle risposte interrotte, anche mentre arriva la prima parentesi. */
  fun cutOpenChip(text: String): String = AriaChips.withoutOpenMarker(text, streaming = true)
}
