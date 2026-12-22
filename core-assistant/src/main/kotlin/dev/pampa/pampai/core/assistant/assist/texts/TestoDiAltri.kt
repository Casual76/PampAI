package dev.pampa.pampai.core.assistant.assist.texts

/**
 * Il testo di un'altra app (l'oggetto di una mail, un destinatario, una frase condivisa) prima di metterlo davanti alla persona:
 * senza i caratteri che non si vedono e quelli che girano la scrittura, e senza righe vuote a perdita d'occhio. Le parole
 * restano le stesse e nello stesso ordine. Se qualcosa si e' tolto, [nascosti] lo fa dire a chi lo mostra. Nei fogli di
 * conferma quello che parte e' l'originale; un testo citato nella chat parte com'e' qui.
 */
class TestoDiAltri private constructor(val testo: String, val nascosti: Boolean) {
  companion object {
    const val AVVISO_NASCOSTI = "Nel testo ci sono caratteri nascosti, che qui non si vedono. Controlla bene prima di confermare."

    /** Con [spazi] restano anche gli spazi di fila, che in una tabella o in un pezzo di codice contano. */
    fun di(originale: String, spazi: Boolean = false): TestoDiAltri {
      val righe = originale.replace(FINE_RIGA, "\n")
      val visibile = buildString(righe.length) {
        var i = 0
        while (i < righe.length) {
          val c = righe.codePointAt(i)
          val dopo = i + Character.charCount(c)
          if (!nascosto(c) || c == UNISCI && unisceEmoji(righe, i, dopo)) appendCodePoint(c)
          i = dopo
        }
      }
      val pulito = (if (spazi) visibile else visibile.replace(SPAZI, " ")).replace(RIGHE_VUOTE, "\n\n").trim()
      // Il trattino facoltativo di un testo impaginato non inganna nessuno.
      return TestoDiAltri(pulito, visibile.length != righe.count { it != TRATTINO_FACOLTATIVO })
    }

    private fun nascosto(c: Int): Boolean = when (Character.getType(c).toByte()) {
      Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE -> true
      Character.CONTROL -> c != '\n'.code && c != '\t'.code
      else -> c in RIEMPITIVI || c in 0xFE00..0xFE0D || c in 0xE0000..0xE0FFF
    }

    /** L'unione dentro un'emoji composta (una famiglia, una professione) si tiene: senza, si vedrebbe un'altra figura. */
    private fun unisceEmoji(testo: String, qui: Int, dopo: Int): Boolean {
      if (qui == 0 || dopo >= testo.length) return false
      val prima = testo.codePointBefore(qui)
      return (prima == VARIANTE_EMOJI || figura(prima)) && figura(testo.codePointAt(dopo))
    }

    private fun figura(c: Int): Boolean = Character.getType(c).toByte().let { it == Character.OTHER_SYMBOL || it == Character.MODIFIER_SYMBOL }

    private const val UNISCI = 0x200D
    private const val VARIANTE_EMOJI = 0xFE0F
    private const val TRATTINO_FACOLTATIVO = '\u00AD'

    /** Altri caratteri che non disegnano niente. */
    private val RIEMPITIVI = setOf(0x00AD, 0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x2800, 0x3164, 0xFFA0)
    private val FINE_RIGA = Regex("\r\n|[\r\u000B\u000C\u0085\u2028\u2029]")
    private val SPAZI = Regex("[\\p{Zs}\t]{4,}")
    private val RIGHE_VUOTE = Regex("\n(?:[\\p{Zs}\t]*\n){2,}")
  }
}
