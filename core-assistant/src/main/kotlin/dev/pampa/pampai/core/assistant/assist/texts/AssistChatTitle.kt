package dev.pampa.pampai.core.assistant.assist.texts

/**
 * F12.pampai.4c · Titolo pulito di una chat di testo, derivato **solo** da `call.task.text` (mai dal testo del campo
 * D-24): compatta spazi e a-capo e tronca al piu' a [MAX_CHARS] caratteri su confine di parola con ellissi.
 */
object AssistChatTitle {
  const val MAX_CHARS = 80

  private val WHITESPACE = Regex("\\s+")

  fun derive(question: String?): String? {
    val clean = question?.replace(WHITESPACE, " ")?.trim().orEmpty()
    if (clean.isEmpty()) return null
    if (clean.length <= MAX_CHARS) return clean
    val limit = MAX_CHARS - 1
    val slice = clean.substring(0, limit)
    val lastSpace = slice.lastIndexOf(' ')
    val cut = if (lastSpace >= limit / 2) slice.substring(0, lastSpace) else slice
    val trimmed = cut.trimEnd { it == ' ' || it == ',' || it == ';' || it == ':' || it == '-' }
    val base = trimmed.ifEmpty { slice.trimEnd() }
    return "$base…"
  }
}
