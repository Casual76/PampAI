package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy
import dev.pampa.pampai.core.assistant.chat.MarkdownCode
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
  const val OpenChipWindow: Int = 80

  /**
   * Il testo da disegnare: le formule riscritte ([MathText.rewrite]) e, **solo mentre il testo arriva**
   * ([AssistantState.Answering]), senza il `[[` rimasto aperto in coda. Il testo salvato non cambia.
   */
  fun shown(text: String, live: AssistantState?): String = shown(text, answering = live is AssistantState.Answering)

  /**
   * Come l'altra, per chi sa gia' se il testo sta arrivando (`ResponseBody`). F12.pampai.6b2 (§ 3.3): il codice in linea e'
   * protetto ([protectInlineCode]).
   */
  fun shown(text: String, answering: Boolean): String =
    protectInlineCode(MathText.rewrite(if (answering) cutOpenChip(text) else text), openTail = answering)

  /** Il carattere invisibile (U+2060, word joiner) che separa le due `[` di un `[[` nel codice in linea mostrato. */
  const val WordJoiner: Char = '⁠'

  /**
   * F12.pampai.6b2 (§ 3.3, ripiego di P-60) · L'engine nasconde i marcatori `[[…]]` anche dentro gli spezzoni di codice in
   * linea (`FluidMarkdownParser`, la regex `\[\[[^\]\n]*]]`): `` `np.array([[1, 2]])` `` si vedeva `np.array()`. Fra le due
   * `[` si mette un [WordJoiner], invisibile, e la regex non lo prende piu'. **Solo nel testo mostrato**: il testo salvato,
   * copiato, condiviso e letto non lo ha mai. I blocchi recintati non servono (l'engine non li pulisce).
   */
  fun protectInlineCode(text: String, openTail: Boolean = false): String {
    if (!text.contains("[[")) return text
    val segments = MarkdownCode.segments(text)
    return segments.mapIndexed { index, segment ->
      when {
        segment.kind == MarkdownCode.Kind.INLINE_CODE -> segment.text.replace(DoubleBracket, "[$WordJoiner")
        // Mentre arriva, lo spezzone in linea dell'ultima riga puo' non avere ancora il suo apice di chiusura: quello che
        // segue l'apice aperto e' gia' codice, e un `]]` arrivato prima dell'apice farebbe sparire `[[1, 2]]` per un attimo.
        openTail && index == segments.lastIndex && segment.kind == MarkdownCode.Kind.PROSE -> {
          val lineStart = segment.text.lastIndexOf('\n') + 1
          val tick = segment.text.indexOf('`', lineStart)
          if (tick < 0) segment.text
          else segment.text.substring(0, tick) + segment.text.substring(tick).replace(DoubleBracket, "[$WordJoiner")
        }
        else -> segment.text
      }
    }.joinToString("")
  }

  private val DoubleBracket = Regex("\\[(?=\\[)")

  /**
   * F12.pampai.6b2, giro 1 di correzioni (N-D del collaudo) · Il testo per TalkBack di una risposta il cui testo mostrato ha
   * il [WordJoiner] (codice in linea con `[[`), o null se non ce l'ha: senza il carattere di protezione, senza il Markdown,
   * coi `[[…]]` del codice interi e senza marcatori dei chip fuori dal codice ([AriaPlainText.of]). Il testo mostrato e
   * copiato non cambia.
   */
  fun spoken(shown: String): String? =
    if (WordJoiner !in shown) null else AriaPlainText.of(shown.replace(WordJoiner.toString(), ""))

  /**
   * Il testo che si ferma prima di un `[[` aperto negli ultimi [OpenChipWindow] caratteri: mentre arriva, il modello puo'
   * aver scritto `[[segue:Fai` senza ancora `]]`, e `hideChipMarkers` toglie solo i marcatori chiusi.
   *
   * F12.pampai.6b2 (§ 3.3): **solo fuori dal codice.** Un `[[` dentro un blocco recintato aperto, o dentro uno spezzone in
   * linea ancora aperto (un apice inverso senza il suo compagno sulla stessa riga), resta: e' codice (`np.array([[`), e
   * prima spariva per qualche centinaio di millisecondi.
   */
  fun cutOpenChip(text: String): String {
    val segments = MarkdownCode.segments(text)
    // Una «[» sola in coda puo' essere l'inizio di un `[[`: si aspetta il pezzo dopo, cosi' il testo mostrato non si
    // accorcia mai mentre arriva (prima «…[», poi «…» quando arriva la seconda).
    if (text.endsWith("[") && !text.endsWith("[[") && outsideCode(text, segments, text.length - 1)) return cutOpenChip(text.dropLast(1))
    val from = (text.length - OpenChipWindow).coerceAtLeast(0)
    val open = text.lastIndexOf("[[").takeIf { it >= from } ?: return text
    if (text.indexOf("]]", startIndex = open + 2) >= 0) return text
    if (!outsideCode(text, segments, open)) return text
    return text.substring(0, open)
  }

  /**
   * Vero se [index] e' fuori da ogni codice: non in un blocco recintato (anche aperto), non in uno spezzone chiuso, e non dopo
   * un apice inverso rimasto aperto sulla stessa riga (gli spezzoni chiusi sono gia' pezzi a parte, quindi un apice inverso
   * rimasto nel testo normale e' uno spezzone che sta ancora arrivando).
   */
  private fun outsideCode(text: String, segments: List<MarkdownCode.Segment>, index: Int): Boolean {
    if (!MarkdownCode.isProse(segments, index)) return false
    val segment = segments.firstOrNull { index >= it.start && index < it.end } ?: return true
    val lineStart = maxOf(segment.start, text.lastIndexOf('\n', index - 1) + 1)
    return !text.substring(lineStart, index).contains('`')
  }
}
