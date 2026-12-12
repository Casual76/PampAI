package dev.pampa.pampai.feature.assistant.chat

/**
 * F12.pampai.6b1 (C10, DC-1, § 7.2) · Il tick per carattere della risposta che arriva: **puro**, con l'orologio passato da
 * fuori (le prove lo fanno correre a mano).
 *
 * - Conta i **caratteri visibili nuovi** di ogni pezzo di `Answering.partial`: code point che non sono spazi (un accento
 *   intero conta uno).
 * - Ogni carattere e' un tick «dovuto» dopo [lagMillis] (250, come `AriaArrival`), e i caratteri di un pezzo si spalmano
 *   come fa l'engine col testo: uno ogni [staggerMillis] (16 ms), stretti in modo che l'ultimo esca entro [spreadMillis]
 *   (200 ms) dall'arrivo. Cosi' i tick seguono quello che si vede, non quello che e' arrivato. L'attesa dell'ultima parola
 *   a meta' (`TailHoldMillis`) non si segue: va bene cosi'.
 * - Ne suona **al piu' uno ogni [minGapMillis]** (84 ms: 12 in ogni finestra di un secondo, 0…924 ms, il tredicesimo a
 *   1.008). I dovuti in piu' **si perdono**, non si accumulano: il tick che suona si porta via tutti i dovuti gia' passati,
 *   quindi finito di arrivare il testo i tick si fermano entro mezzo secondo (l'ultimo dovuto e' al piu' 450 ms dopo
 *   l'ultimo pezzo).
 * - Il testo che c'era gia' quando si comincia a guardare ([skip]) non suona: una chat che si ricompone a meta' risposta
 *   (rotazione, ritorno dalle impostazioni, l'interruttore toccato) non fa una raffica di tick a vuoto.
 * - Con [immediate] (testo intero, «Riduci animazioni» acceso e il tick riacceso dall'interruttore) i caratteri sono dovuti
 *   subito, senza il ritardo dell'arrivo.
 *
 * Nessun ciclo di fotogrammi: chi lo usa chiede [nextWakeAt] e dorme fino a li'.
 */
class ReplyTicker(
  private val lagMillis: Long = LagMillis,
  private val spreadMillis: Long = SpreadMillis,
  private val staggerMillis: Long = StaggerMillis,
  private val minGapMillis: Long = MinGapMillis,
) {
  /** I tick dovuti, in ordine. Pochi alla volta: i vecchi escono appena passano. */
  private val due = ArrayDeque<Long>()
  private var seen: String = ""
  private var lastTickAt: Long? = null
  private var endOfArrival = 0L

  /**
   * Il testo della risposta adesso. Se continua quello di prima, contano i caratteri nuovi. Correzioni dopo il collaudo:
   * se non lo continua (il testo finale di `Done` ripulito rispetto all'ultimo pezzo) contano solo i caratteri visibili in
   * piu', mai quelli gia' contati. Una risposta nuova comincia dopo [reset] (il null fra una domanda e l'altra), e conta
   * tutto da capo.
   */
  fun onText(text: String, nowMillis: Long, immediate: Boolean = false) {
    val count = if (text.startsWith(seen)) visibleChars(text.substring(seen.length)) else (visibleChars(text) - visibleChars(seen)).coerceAtLeast(0)
    seen = text
    if (count == 0) return
    val start = nowMillis + if (immediate) 0L else lagMillis
    endOfArrival = start + spreadMillis
    val step = if (immediate || count <= 1) 0L else minOf(staggerMillis, spreadMillis / (count - 1).coerceAtLeast(1))
    for (i in 0 until count) due.addLast(start + i * step)
  }

  /** Il testo che c'e' gia' quando si comincia a guardare: lo si segna come visto, senza tick. */
  fun skip(text: String) {
    seen = text
  }

  /** La risposta e' finita o un'altra e' cominciata: niente piu' tick dovuti, e il testo visto si dimentica. */
  fun reset() {
    due.clear()
    seen = ""
  }

  /** Quando svegliarsi per il prossimo tick, o null se non ce n'e' uno dovuto. */
  fun nextWakeAt(): Long? {
    val first = due.firstOrNull() ?: return null
    val gate = lastTickAt?.plus(minGapMillis) ?: first
    return maxOf(first, gate)
  }

  /**
   * Adesso suona un tick? Vero al piu' una volta ogni [minGapMillis]. Toglie i dovuti passati: quello che suona li
   * rappresenta tutti, e quelli scaduti senza posto si perdono.
   */
  fun poll(nowMillis: Long): Boolean {
    if (due.isEmpty() || due.first() > nowMillis) return false
    val last = lastTickAt
    if (last != null && nowMillis - last < minGapMillis) return false
    while (due.isNotEmpty() && due.first() <= nowMillis) due.removeFirst()
    // Su un pezzo lungo il quarto colpo cadrebbe a 250 + 3 × 84 = 502 ms, dopo ReplyReady.
    // Se non resta spazio nell'arrivo, l'ultimo tick rappresenta anche la coda del pezzo.
    if (nowMillis + minGapMillis > endOfArrival) due.clear()
    lastTickAt = nowMillis
    return true
  }

  val pending: Int get() = due.size

  companion object {
    /** Il ritardo dell'arrivo della chat (`AriaArrival.lagMillis`). */
    const val LagMillis: Long = AriaArrivalLagMillis.toLong()

    /** Lo spargimento massimo di un pezzo (`FluidTextMotion.ArrivalSpreadMillis`). */
    const val SpreadMillis: Long = 200L

    /** Il passo fra due caratteri quando non c'e' fretta (`FluidTextMotion.CharStaggerMillis`). */
    const val StaggerMillis: Long = 16L

    /** Al piu' 12 tick al secondo: uno ogni 84 ms. */
    const val MinGapMillis: Long = 84L

    /** I code point che non sono spazi. */
    fun visibleChars(text: String): Int {
      var count = 0
      var i = 0
      while (i < text.length) {
        val cp = text.codePointAt(i)
        // Gli spazi non contano; un accento staccato (un segno che si combina) fa parte della lettera prima.
        val mark = Character.getType(cp).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() }
        if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) && !mark) count++
        i += Character.charCount(cp)
      }
      return count
    }
  }
}
