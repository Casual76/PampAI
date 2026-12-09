package dev.pampa.pampai.core.assistant.search

import java.text.Normalizer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F12.pampai.6a · Un indice di ricerca in memoria, puro Kotlin, con le stesse regole di massima di `FluidSearchIndex`:
 * parole intere, inizio dell'ultima parola, singolare e plurale, accenti ignorati, errori di battitura (una lettera fino
 * a 6, due da 7), il titolo che pesa piu' del corpo. Serve alle prove di `:core-assistant` (che non vede Compose, e
 * quindi non vede `engine-search`) e al ripiego di `ConversationsRepository` costruito a mano. In produzione c'e'
 * `FluidSearchIndex` (FTS4 su disco).
 */
class InMemorySearchBackend(
  private val weights: Map<String, Float> = DefaultWeights,
) : PampaiSearchBackend {
  private val mutex = Mutex()
  private val documents = LinkedHashMap<String, Indexed>()
  private var markerValue: String? = null
  private var recentsClearedCount: Int = 0

  override val rebuilt: Boolean = true

  val recentsCleared: Int get() = recentsClearedCount

  private class Indexed(val document: PampaiSearchDocument, val tokens: Map<String, List<Token>>)

  override suspend fun put(documents: List<PampaiSearchDocument>) = mutex.withLock {
    documents.forEach { doc ->
      this.documents.remove(doc.id)
      this.documents[doc.id] = Indexed(doc, doc.fields.mapValues { (_, text) -> tokenize(text) })
    }
  }

  override suspend fun delete(ids: Collection<String>) = mutex.withLock { ids.forEach { documents.remove(it) } }

  override suspend fun deleteAll() = mutex.withLock {
    documents.clear()
    markerValue = null
  }

  override suspend fun clearRecents() {
    mutex.withLock { recentsClearedCount++ }
  }

  override suspend fun count(): Int = mutex.withLock { documents.size }

  override suspend fun ids(kind: String?, attributes: Map<String, Set<String>>): List<String> = mutex.withLock {
    documents.values.filter { (kind == null || it.document.kind == kind) && passes(it.document, attributes) }.map { it.document.id }
  }

  override suspend fun marker(): String? = mutex.withLock { markerValue }

  override suspend fun setMarker(value: String?) = mutex.withLock { markerValue = value }

  override suspend fun search(request: PampaiSearchRequest): List<PampaiSearchMatch> = mutex.withLock {
    val words = tokenize(request.text).map { it.form }
    if (words.isEmpty()) return@withLock emptyList()
    val open = request.text.isNotEmpty() && !request.text.last().isWhitespace()
    val scored = documents.values.mapNotNull { indexed ->
      val doc = indexed.document
      if (request.kinds.isNotEmpty() && doc.kind !in request.kinds) return@mapNotNull null
      if (!passes(doc, request.attributes)) return@mapNotNull null
      var score = 0f
      var matched = 0
      var inBody = false
      val bodyMarks = ArrayList<Token>()
      words.forEachIndexed { i, word ->
        val prefix = open && i == words.lastIndex
        var best = 0f
        for ((field, tokens) in indexed.tokens) {
          val weight = weights[field] ?: 1f
          for (token in tokens) {
            val quality = quality(word, token.form, prefix, request.typos)
            if (quality > 0f) {
              if (field == PampaiSearchFields.Body) {
                inBody = true
                bodyMarks += token
              }
              best = maxOf(best, quality * weight)
            }
          }
        }
        if (best > 0f) {
          matched++
          score += best
        }
      }
      val missing = words.size - matched
      when {
        matched == 0 -> null
        missing == 0 -> Triple(indexed, score, bodyMarks.takeIf { inBody })
        missing == 1 && words.size >= 2 -> Triple(indexed, score * RelaxedFactor, bodyMarks.takeIf { inBody })
        else -> null
      }
    }
    // Come FTS: se almeno un documento ha tutte le parole, quelli a cui ne manca una non contano.
    val complete = scored.filter { (indexed, _, _) -> fullyMatched(indexed, words, open, request.typos) }
    val chosen = if (complete.isNotEmpty()) complete else scored
    chosen
      .sortedWith(compareByDescending<Triple<Indexed, Float, List<Token>?>> { it.second }.thenByDescending { it.first.document.timestamp ?: Long.MIN_VALUE })
      .drop(request.offset.coerceAtLeast(0))
      .take(request.limit)
      .map { (indexed, score, marks) ->
        val doc = indexed.document
        val body = doc.fields[PampaiSearchFields.Body].orEmpty()
        val piece = snippet(body, marks)
        PampaiSearchMatch(
          id = doc.id,
          kind = doc.kind,
          score = score,
          title = doc.fields[PampaiSearchFields.Title]?.takeIf { it.isNotEmpty() },
          snippet = piece?.first,
          bodyMatched = marks != null,
          fields = doc.fields,
          attributes = doc.attributes,
          timestamp = doc.timestamp,
          snippetHighlights = piece?.second.orEmpty(),
        )
      }
  }

  private fun fullyMatched(indexed: Indexed, words: List<String>, open: Boolean, typos: Boolean): Boolean =
    words.withIndex().all { (i, word) ->
      val prefix = open && i == words.lastIndex
      indexed.tokens.values.any { tokens -> tokens.any { quality(word, it.form, prefix, typos) > 0f } }
    }

  private fun passes(doc: PampaiSearchDocument, attributes: Map<String, Set<String>>): Boolean =
    attributes.all { (name, values) -> values.isEmpty() || doc.attributes[name].orEmpty().any { it in values } }

  /** Una parola trovata in un testo: la forma piegata (minuscole, senza accenti) e dove sta. */
  class Token(val form: String, val start: Int, val end: Int)

  companion object {
    val DefaultWeights: Map<String, Float> = mapOf(
      PampaiSearchFields.Title to 3f,
      PampaiSearchFields.AppName to 2f,
      PampaiSearchFields.Body to 1f,
    )

    private const val RelaxedFactor = 0.5f
    private const val SnippetChars = 180
    private val WordChar: (Char) -> Boolean = { it.isLetterOrDigit() }

    /** Le parole di [text], piegate: minuscole e senza accenti («perché» → «perche»). */
    fun tokenize(text: String): List<Token> {
      val out = ArrayList<Token>()
      var i = 0
      while (i < text.length) {
        if (!WordChar(text[i])) {
          i++
          continue
        }
        val start = i
        while (i < text.length && WordChar(text[i])) i++
        out += Token(fold(text.substring(start, i)), start, i)
      }
      return out
    }

    fun fold(word: String): String =
      Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

    /** La radice grossolana dell'italiano: senza l'ultima vocale («conversazioni», «conversazione» → «conversazion»). */
    private fun stem(form: String): String = if (form.length > 3 && form.last() in "aeiou") form.dropLast(1) else form

    /** Quanto [word] (della domanda) corrisponde a [token] (del testo): 0 se non corrisponde. */
    internal fun quality(word: String, token: String, prefix: Boolean, typos: Boolean): Float = when {
      token == word -> 1f
      stem(token) == stem(word) -> 0.9f
      prefix && word.length >= 2 && token.startsWith(word) -> 0.7f
      typos && word.length >= 4 && withinTypos(word, token) -> 0.5f
      else -> 0f
    }

    private fun withinTypos(word: String, token: String): Boolean {
      val allowed = if (word.length >= 7) 2 else 1
      if (kotlin.math.abs(word.length - token.length) > allowed) return false
      return distance(word, token, allowed) <= allowed
    }

    /** La distanza di Damerau-Levenshtein (con lo scambio di due lettere vicine), fermata oltre [limit]. */
    private fun distance(a: String, b: String, limit: Int): Int {
      val rows = a.length + 1
      val cols = b.length + 1
      val d = Array(rows) { IntArray(cols) }
      for (i in 0 until rows) d[i][0] = i
      for (j in 0 until cols) d[0][j] = j
      for (i in 1 until rows) {
        var rowMin = Int.MAX_VALUE
        for (j in 1 until cols) {
          val cost = if (a[i - 1] == b[j - 1]) 0 else 1
          var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
          if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
          d[i][j] = v
          rowMin = minOf(rowMin, v)
        }
        if (rowMin > limit) return limit + 1
      }
      return d[a.length][b.length]
    }

    /**
     * Il pezzo del corpo attorno alla prima parola trovata (o l'inizio), in testo semplice, con gli intervalli (inclusivi)
     * delle parole trovate dentro il pezzo, come `FluidSearchSnippet` di engine-search.
     */
    private fun snippet(body: String, marks: List<Token>?): Pair<String, List<IntRange>>? {
      if (body.isEmpty()) return null
      val at = marks?.minByOrNull { it.start }?.start ?: 0
      val start = if (body.length <= SnippetChars) 0 else (at - SnippetChars / 3).coerceAtLeast(0)
      val end = (start + SnippetChars).coerceAtMost(body.length)
      val lead = if (start > 0) 1 else 0
      val text = (if (start > 0) "…" else "") + body.substring(start, end) + (if (end < body.length) "…" else "")
      val ranges = marks.orEmpty()
        .filter { it.start >= start && it.end <= end }
        .map { (it.start - start + lead)..(it.end - 1 - start + lead) }
        .distinct()
        .sortedBy { it.first }
      return text to ranges
    }
  }
}
