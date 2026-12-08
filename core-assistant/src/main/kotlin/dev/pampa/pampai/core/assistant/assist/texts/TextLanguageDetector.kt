package dev.pampa.pampai.core.assistant.assist.texts

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistWriting

/**
 * F12.pampai.4c · Rilevatore locale della lingua sorgente di un testo (tag BCP-47) per `translate` quando l'app
 * chiamante non passa `textLanguage`.
 *
 * Kotlin puro: nessuna rete, nessuna dipendenza esterna, nessuna persistenza, nessun log (SEC-35).
 * Restituisce `null` se il testo e' troppo corto, ambiguo o privo di lettere significative, evitando falsi positivi.
 */
object TextLanguageDetector {

  private val URL_REGEX = Regex("(?i)\\b(?:https?://|www\\.)\\S+")
  private val EMAIL_REGEX = Regex("(?i)\\b[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+")
  private val MENTION_REGEX = Regex("(?<![\\p{L}\\p{N}_.@])@[\\p{L}\\p{N}_][\\p{L}\\p{N}_.]{0,62}")
  private val WORD_SPLIT = Regex("[^\\p{L}’']+")

  private val UKRAINIAN_ONLY_CHARS = setOf('є', 'Є', 'і', 'І', 'ї', 'Ї', 'ґ', 'Ґ')
  // Sol #9 + Opus #5: esclude `ъ`/`Ъ` (presente anche in bulgaro) e blocca segni esclusivi di serbo/macedone/bielorusso/kazako.
  private val RUSSIAN_ONLY_CHARS = setOf('ы', 'Ы', 'э', 'Э', 'ё', 'Ё')
  private val OTHER_CYRILLIC_ONLY_CHARS = setOf(
    'ј', 'Ј', 'љ', 'Љ', 'њ', 'Њ', 'ћ', 'Ћ', 'ђ', 'Ђ', 'џ', 'Џ',
    'ѓ', 'Ѓ', 'ќ', 'Ќ', 'ѕ', 'Ѕ', 'ў', 'Ў',
    'қ', 'Қ', 'ғ', 'Ғ', 'ұ', 'Ұ', 'ү', 'Ү', 'һ', 'Һ', 'ә', 'Ә', 'ө', 'Ө',
  )
  private val PERSIAN_URDU_ONLY_CHARS = setOf('پ', 'چ', 'ژ', 'گ', 'ک', 'ی', 'ے', 'ٹ', 'ڈ', 'ڑ', 'ں', 'ہ', 'ھ', 'ۂ', 'ۓ')
  // G2-09: evidenza lessicale araba (esclude `من` condiviso col persiano `سلام دوست من`) e parole hindi distinte dal nepalese.
  private val ARABIC_WORDS = setOf(
    "في", "على", "إلى", "الى", "هذا", "هذه", "التي", "الذي", "كان", "كانت", "هو", "هي",
    "ليس", "نحن", "أنتم", "انتم", "مرحبا", "شكرا", "كيف", "أين", "اين", "متى", "لماذا",
    "حالك", "اليوم", "أتمنى", "اتمنى", "لك", "سعيدا", "جدا", "مع", "عن", "أو", "او", "لا", "نعم",
  )
  private val HINDI_WORDS = setOf(
    "है", "हैं", "में", "नहीं", "और", "यह", "वह", "था", "थी", "थे",
    "हूँ", "हूं", "आप", "हम", "मैं", "कैसे", "क्या", "कृपया",
  )
  // G2-09 + Opus N3-3: solo particelle grammaticali cinesi (senza punteggiatura CJK `，。？！` condivisa col giapponese).
  private val CHINESE_HINT_CHARS = setOf('的', '是', '了', '不', '在', '我', '们', '这', '那', '个', '吗', '呢')
  private val UKRAINIAN_WORDS = setOf(
    "привіт", "справи", "це", "український", "текст", "літерами", "дякую", "будь", "ласка",
    "сьогодні", "завтра", "також", "але", "від", "для", "що", "як", "він", "вона", "вони",
  )
  private val RUSSIAN_WORDS = setOf(
    "привет", "дела", "это", "сегодня", "хорошая", "погода", "спасибо", "пожалуйста",
    "завтра", "также", "что", "как", "или", "для", "очень", "можно", "нужно", "здесь",
  )

  private data class LatinProfile(
    val tag: String,
    val strongWords: Set<String>,
    val softWords: Set<String> = emptySet(),
    val uniqueChars: Set<Char> = emptySet(),
    val strongChars: Set<Char> = emptySet(),
    val sharedChars: Set<Char> = emptySet(),
    val contractions: Set<String> = emptySet(),
  )

  private val LATIN_PROFILES: List<LatinProfile> = listOf(
    LatinProfile(
      tag = "it",
      strongWords = setOf(
        "il", "lo", "gli", "del", "della", "dello", "dei", "degli", "delle", "nel", "nella", "nello",
        "nei", "negli", "nelle", "sul", "sulla", "sullo", "sui", "sugli", "sulle", "alla", "allo",
        "alle", "dalla", "dallo", "dalle", "che", "non", "per", "con", "sono", "siamo", "siete",
        "ciao", "grazie", "mille", "buongiorno", "buonasera", "domani", "oggi", "perché", "perche",
        "anche", "come", "dove", "quando", "questo", "questa", "questi", "queste", "quello", "quella",
        "tutto", "tutti", "tutte", "molto", "bene", "posso", "puoi", "possiamo", "vorrei", "messaggio",
        "vediamo", "stai", "hai", "abbiamo", "avete", "essere", "fare", "uno", "una", "tra", "fra",
        "più", "piu", "già", "gia", "così", "cosi", "sempre", "adesso", "subito", "prego", "scusa",
        "certo", "allora", "quindi", "però", "pero", "oppure", "mentre", "dopo", "prima", "nostro",
        "nostra", "vostro", "vostra", "suo", "sua", "mio", "mia", "loro", "ci", "vi", "ne",
      ),
      softWords = setOf("la", "le", "un", "di", "da", "su"),
      sharedChars = setOf('à', 'è', 'é', 'ì', 'ò', 'ù'),
      contractions = setOf("un'", "dell'", "all'", "nell'", "sull'", "dall'", "c'è", "po'", "l'", "d'"),
    ),
    LatinProfile(
      tag = "en",
      strongWords = setOf(
        "the", "and", "for", "that", "with", "this", "from", "have", "has", "had", "are", "was",
        "were", "been", "will", "would", "should", "could", "can", "not", "you", "your", "they",
        "their", "them", "we", "our", "she", "his", "her", "its", "but", "what", "when", "where",
        "which", "who", "why", "how", "about", "into", "over", "after", "before", "because", "hello",
        "thank", "thanks", "please", "tomorrow", "today", "weather", "nice", "good", "morning",
        "message", "meet", "very", "just", "some", "there", "here", "also", "only", "other", "more",
        "than", "then", "these", "those", "does", "did", "doing", "know", "think", "make", "time",
        "want", "need", "people", "work", "well", "back", "still", "even", "never", "always",
      ),
      softWords = setOf("to", "of", "is", "it", "be", "at", "by", "on", "or", "if", "so", "he"),
      contractions = setOf("don't", "can't", "won't", "isn't", "aren't", "didn't", "i'm", "you're", "we're", "it's", "that's"),
    ),
    LatinProfile(
      tag = "fr",
      strongWords = setOf(
        "les", "des", "une", "dans", "pour", "avec", "sur", "pas", "plus", "tout", "tous", "toute",
        "toutes", "vous", "nous", "elle", "elles", "ils", "sont", "suis", "êtes", "etes", "être",
        "etre", "avoir", "mais", "aussi", "très", "tres", "bien", "merci", "bonjour", "bonsoir",
        "beaucoup", "votre", "notre", "leur", "leurs", "cette", "ces", "celui", "celle", "quoi",
        "quand", "comment", "pourquoi", "où", "voudrais", "savoir", "sommes", "demain", "aujourd",
        "donc", "alors", "encore", "jamais", "toujours", "chez", "sans", "sous", "vers", "entre",
        "peut", "faire", "faut", "quel", "quelle", "message", "je", "tu", "il", "aux", "du", "est",
      ),
      softWords = setOf("le", "la", "un", "de", "en", "et", "au", "ou", "ce", "se", "ne"),
      uniqueChars = setOf('œ', 'Œ'),
      strongChars = setOf('ç', 'ê', 'î', 'ô', 'û', 'ë', 'ï', 'ù'),
      sharedChars = setOf('é', 'è', 'à', 'â'),
      contractions = setOf("j'", "qu'", "n'", "s'", "c'est", "d'un", "d'une", "aujourd'hui", "l'", "d'"),
    ),
    LatinProfile(
      tag = "es",
      strongWords = setOf(
        "los", "las", "unos", "unas", "del", "para", "por", "sin", "sobre", "entre", "pero", "sino",
        "porque", "como", "cómo", "cuando", "cuándo", "donde", "dónde", "quien", "quién", "este",
        "esta", "estos", "estas", "ese", "esa", "todo", "todos", "toda", "muy", "más", "mas",
        "también", "tambien", "gracias", "muchas", "hola", "buenos", "buenas", "días", "dias",
        "tardes", "noches", "estás", "estas", "estoy", "está", "estamos", "son", "soy", "eres",
        "somos", "hoy", "mañana", "manana", "ayuda", "problema", "mensaje", "quiero", "puedo",
        "puede", "hacer", "tengo", "tiene", "tienen", "nosotros", "ellos", "ellas", "usted",
        "ustedes", "nada", "algo", "siempre", "nunca", "ahora", "después", "antes", "con", "que",
      ),
      softWords = setOf("el", "la", "un", "de", "en", "es", "al", "lo", "tu", "su", "mi"),
      uniqueChars = setOf('ñ', 'Ñ', '¿', '¡'),
      sharedChars = setOf('á', 'é', 'í', 'ó', 'ú', 'ü'),
    ),
    LatinProfile(
      tag = "de",
      strongWords = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "und",
        "oder", "aber", "nicht", "auch", "noch", "schon", "sehr", "mehr", "immer", "wieder", "heute",
        "morgen", "guten", "tag", "vielen", "dank", "für", "fuer", "ihre", "ihr", "ihnen",
        "nachricht", "hilfe", "große", "grosse", "ist", "sind", "war", "waren", "sein", "haben",
        "habe", "hat", "wird", "werden", "kann", "können", "muss", "müssen", "ich", "wir", "sie",
        "mit", "von", "zum", "zur", "auf", "aus", "bei", "nach", "über", "unter", "vor", "zwischen",
        "durch", "gegen", "ohne", "bitte", "danke", "hallo", "wie", "was", "wer", "wo", "wann",
        "warum", "weil", "dass", "wenn", "als", "bis",
      ),
      softWords = setOf("zu", "im", "am", "er", "es", "an"),
      uniqueChars = setOf('ß'),
      strongChars = setOf('ä', 'ö', 'ü', 'Ä', 'Ö', 'Ü'),
    ),
    LatinProfile(
      tag = "pt",
      strongWords = setOf(
        "uns", "umas", "dos", "das", "nos", "nas", "pelo", "pela", "pelos", "pelas", "com", "sem",
        "para", "por", "mas", "também", "tambem", "muito", "muita", "muitos", "obrigado", "obrigada",
        "olá", "ola", "bom", "boa", "dia", "tarde", "noite", "não", "nao", "sim", "são", "sao",
        "está", "estão", "estao", "estou", "estamos", "podemos", "pode", "posso", "amanhã", "amanha",
        "hoje", "você", "voce", "vocês", "voces", "nós", "eles", "elas", "seu", "sua", "seus",
        "suas", "meu", "minha", "nosso", "nossa", "mensagem", "isto", "isso", "este", "esta",
        "esse", "essa", "aqui", "agora", "sempre", "nunca", "tudo", "todos", "porque", "como",
        "quando", "onde", "quem", "mais", "menos", "ainda", "depois", "antes", "então", "entao",
      ),
      softWords = setOf("os", "as", "um", "uma", "do", "da", "no", "na", "em", "de", "que"),
      uniqueChars = setOf('ã', 'õ', 'Ã', 'Õ'),
      strongChars = setOf('ç', 'ê', 'ô'),
      sharedChars = setOf('á', 'à', 'â', 'é', 'í', 'ó', 'ú'),
    ),
    LatinProfile(
      tag = "nl",
      strongWords = setOf(
        "het", "een", "van", "voor", "met", "aan", "uit", "bij", "naar", "maar", "ook", "nog", "wel",
        "niet", "geen", "meer", "zeer", "heel", "goedemorgen", "goedemiddag", "goedenavond",
        "bedankt", "dank", "bericht", "wij", "jij", "hij", "zij", "jullie", "ons", "onze", "mijn",
        "jouw", "zijn", "haar", "hun", "hebben", "heeft", "heb", "hebt", "had", "hadden", "ben",
        "bent", "was", "waren", "worden", "wordt", "kan", "kunnen", "moet", "moeten", "zal",
        "zullen", "vandaag", "morgen", "tijd", "gaan", "komen", "doen", "zien", "deze", "dit",
        "dat", "die", "wat", "wie", "waar", "wanneer", "waarom", "hoe", "omdat", "want", "als",
        "dan", "toen", "terwijl", "altijd", "nooit", "alles", "iedereen", "iets", "niets", "graag",
        "alstublieft", "hallo",
      ),
      softWords = setOf("de", "en", "op", "om", "te", "ik", "je", "we", "ze"),
    ),
    LatinProfile(
      tag = "ro",
      strongWords = setOf(
        "și", "sau", "dar", "însă", "insa", "pentru", "din", "către", "catre", "despre", "peste",
        "sub", "între", "intre", "fără", "fara", "lângă", "langa", "bună", "buna", "ziua", "seara",
        "dimineața", "mulțumesc", "multumesc", "frumos", "mesaj", "astăzi", "astazi", "azi",
        "mâine", "maine", "mergem", "împreună", "impreuna", "oraș", "oras", "este", "sunt", "sînt",
        "era", "erau", "fost", "avem", "aveți", "pot", "poate", "putem", "vreau", "vrei", "vrea",
        "acest", "această", "aceasta", "aceste", "acel", "acea", "foarte", "mult", "mai", "aici",
        "acolo", "acum", "mereu", "niciodată", "tot", "toți", "toate", "cine", "unde", "când",
        "cand", "cum", "niște", "niste", "meu", "mea", "tău", "tau", "nostru", "voastră", "în",
      ),
      softWords = setOf("si", "de", "pe", "cu", "la", "un", "ce", "fi", "am", "ai", "au"),
      uniqueChars = setOf('ă', 'Ă', 'ș', 'Ș', 'ț', 'Ț', 'ş', 'Ş', 'ţ', 'Ţ'),
      strongChars = setOf('î', 'Î', 'â', 'Â'),
    ),
    LatinProfile(
      tag = "pl",
      strongWords = setOf(
        "dzień", "dzien", "dobry", "wieczór", "cześć", "czesc", "bardzo", "dziękuję", "dziekuje",
        "proszę", "prosze", "wiadomość", "wiadomosc", "dzisiaj", "dziś", "dzis", "jutro", "też",
        "tez", "możemy", "mozemy", "może", "moze", "się", "sie", "spotkać", "spotkac", "jest",
        "był", "byl", "była", "byla", "być", "byc", "będzie", "bedzie", "mam", "masz", "mamy",
        "mają", "maja", "nie", "tak", "ale", "lub", "albo", "oraz", "który", "ktory", "która",
        "ktora", "które", "ktore", "ten", "tego", "tej", "tym", "dla", "przez", "przy", "bez",
        "nad", "pod", "przed", "między", "miedzy", "jak", "kiedy", "gdzie", "dlaczego", "kto",
        "tutaj", "tam", "teraz", "zawsze", "nigdy", "wszystko", "wszyscy", "tylko", "jeszcze",
        "już", "juz", "więc", "wiec", "ponieważ", "poniewaz", "chcę", "chce", "trzeba", "można",
        "mozna", "są", "że",
      ),
      softWords = setOf("to", "ta", "co", "za", "do", "od", "na", "po"),
      uniqueChars = setOf('ł', 'Ł', 'ą', 'Ą', 'ę', 'Ę', 'ś', 'Ś', 'ć', 'Ć', 'ź', 'Ź', 'ż', 'Ż', 'ń', 'Ń'),
      sharedChars = setOf('ó', 'Ó'),
    ),
  )

  /**
   * Rileva il tag BCP-47 della lingua di [text], oppure `null` se il testo e' troppo corto, ambiguo o privo di lettere
   * riconoscibili. Garantisce sempre `result == null || AiAssistWriting.validLanguage(result)`.
   */
  fun detect(text: String): String? {
    if (text.isBlank()) return null
    val cleaned = stripNonProse(text)
    if (cleaned.isBlank()) return null

    var latin = 0
    var greek = 0
    var cyrillic = 0
    var arabic = 0
    var hebrew = 0
    var devanagari = 0
    var hangul = 0
    var kana = 0
    var cjk = 0
    var thai = 0
    var otherLetters = 0

    var i = 0
    while (i < cleaned.length) {
      val cp = cleaned.codePointAt(i)
      i += Character.charCount(cp)
      // Sol #9: conta SOLO vere lettere Unicode per script (esclude cifre come `١٢٣`, punteggiatura e simboli).
      if (!Character.isLetter(cp)) continue
      when {
        isLatinLetter(cp) -> latin++
        cp in 0x0370..0x03FF || cp in 0x1F00..0x1FFF -> greek++
        cp in 0x0400..0x052F -> cyrillic++
        cp in 0x0600..0x06FF || cp in 0x0750..0x077F || cp in 0x08A0..0x08FF -> arabic++
        cp in 0x0590..0x05FF -> hebrew++
        cp in 0x0900..0x097F -> devanagari++
        cp in 0xAC00..0xD7AF || cp in 0x1100..0x11FF || cp in 0x3130..0x318F -> hangul++
        cp in 0x3040..0x30FF || cp in 0x31F0..0x31FF -> kana++
        cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF || cp in 0xF900..0xFAFF -> cjk++
        cp in 0x0E00..0x0E7F -> thai++
        else -> otherLetters++
      }
    }

    val total = latin + greek + cyrillic + arabic + hebrew + devanagari + hangul + kana + cjk + thai + otherLetters
    if (total == 0) return null

    // Scritture non latine: univoche o disambiguabili con evidenza linguistica (Sol #9 + Opus #5).
    val japanese = kana + cjk
    if (kana >= 2 && japanese * 100 / total >= 55) return validated("ja")
    if (hangul >= 2 && (hangul + cjk) * 100 / total >= 55) return validated("ko")
    // Sol #9 + G2-09: Han senza kana richiede >= 6 ideogrammi oppure >= 4 con particelle/punteggiatura cinese,
    // cosi' cognomi giapponesi di 4-5 kanji (`勅使河原`) restano `null` mentre brevi frasi cinesi restano `zh`.
    if (cjk >= 4 && kana == 0 && hangul == 0 && cjk * 100 / total >= 55 &&
      (cjk >= 6 || cleaned.any { it in CHINESE_HINT_CHARS })
    ) {
      return validated("zh")
    }

    val scriptCounts = listOf(
      "el" to greek,
      "cyrillic" to cyrillic,
      "ar" to arabic,
      "he" to hebrew,
      "hi" to devanagari,
      "th" to thai,
    )
    val bestScript = scriptCounts.maxByOrNull { it.second }
    if (bestScript != null && bestScript.second >= 3 && bestScript.second * 100 / total >= 55) {
      val tag = when (bestScript.first) {
        "cyrillic" -> detectCyrillic(cleaned)
        "ar" -> detectArabic(cleaned, arabic)
        "hi" -> detectDevanagari(cleaned, devanagari)
        else -> bestScript.first
      }
      return tag?.let(::validated)
    }

    // Lingue latine: servono almeno 8 lettere latine e una netta dominanza dello script latino.
    if (latin < 8 || latin * 100 / total < 70) return null
    return detectLatin(cleaned)?.let(::validated)
  }

  private fun stripNonProse(text: String): String {
    var s = URL_REGEX.replace(text, " ")
    s = EMAIL_REGEX.replace(s, " ")
    s = MENTION_REGEX.replace(s, " ")
    return s.trim()
  }

  private fun isLatinLetter(cp: Int): Boolean =
    cp in 'A'.code..'Z'.code ||
      cp in 'a'.code..'z'.code ||
      (cp in 0x00C0..0x024F && cp != 0x00D7 && cp != 0x00F7) ||
      cp in 0x1E00..0x1EFF

  /** Sol #9 + Opus #5: restituisce `uk`/`ru` solo con evidenza positiva e senza segni di altre lingue cirilliche. */
  private fun detectCyrillic(text: String): String? {
    if (text.any { it in OTHER_CYRILLIC_ONLY_CHARS }) return null
    var ukScore = 0
    var ruScore = 0
    for (ch in text) {
      if (ch in UKRAINIAN_ONLY_CHARS) ukScore += 4
      if (ch in RUSSIAN_ONLY_CHARS) ruScore += 4
    }
    val words = WORD_SPLIT.split(text.lowercase()).filter { it.isNotEmpty() }
    for (w in words) {
      if (w in UKRAINIAN_WORDS) ukScore += 2
      if (w in RUSSIAN_WORDS) ruScore += 2
    }
    return when {
      ukScore == 0 && ruScore == 0 -> null
      ukScore > ruScore -> "uk"
      ruScore > ukScore -> "ru"
      else -> null
    }
  }

  /** G2-09: script arabo condiviso da arabo, persiano e urdu -> `ar` solo senza segni persiani/urdu e con evidenza lessicale araba. */
  private fun detectArabic(text: String, letters: Int): String? {
    if (letters < 4 || text.any { it in PERSIAN_URDU_ONLY_CHARS }) return null
    val words = text.split(Regex("\\s+")).map { it.trim('؟', '،', ',', '.', '!', '?', '"', '\'') }.filter { it.isNotEmpty() }
    val hasEvidence = words.any { w ->
      w in ARABIC_WORDS || (w.startsWith("ال") && w.length >= 4) || w.endsWith("ة")
    }
    return if (hasEvidence) "ar" else null
  }

  /** Opus #5 + G2-09: devanagari condiviso da hindi, marathi e nepalese -> `hi` solo con parole grammaticali hindi. */
  private fun detectDevanagari(text: String, letters: Int): String? {
    if (letters < 4) return null
    val words = text.split(Regex("\\s+")).map { it.trim('।', ',', '.', '!', '?', '"', '\'') }.filter { it.isNotEmpty() }
    return if (words.any { it in HINDI_WORDS }) "hi" else null
  }

  private fun detectLatin(text: String): String? {
    val lower = text.lowercase()
    val rawTokens = WORD_SPLIT.split(lower).filter { it.isNotEmpty() }
    if (rawTokens.size < 2) return null

    // Separa le contrazioni apostrofate (es. "l'amico" -> "l'", "amico") mantenendo anche il token intero.
    val words = ArrayList<String>(rawTokens.size * 2)
    val contractionTokens = ArrayList<String>()
    for (raw in rawTokens) {
      val norm = raw.replace('’', '\'')
      val idx = norm.indexOf('\'')
      if (idx > 0 && idx < norm.length - 1) {
        contractionTokens += norm
        contractionTokens += norm.substring(0, idx + 1)
        words += norm.substring(idx + 1)
      } else {
        words += norm.trim('\'')
      }
    }

    val scores = DoubleArray(LATIN_PROFILES.size)
    val lexicalEvidence = IntArray(LATIN_PROFILES.size)
    for (pIdx in LATIN_PROFILES.indices) {
      val profile = LATIN_PROFILES[pIdx]
      var score = 0.0
      var strongHits = 0
      var softHits = 0

      // Diacritici e segni di punteggiatura tipici (es. ¿ ¡ ß ñ ł ă ã œ).
      for (ch in lower) {
        when (ch) {
          in profile.uniqueChars -> score += 5.0
          in profile.strongChars -> score += 2.0
          in profile.sharedChars -> score += 0.6
        }
      }

      // Contrazioni caratteristiche (es. "don't", "c'est", "dell'").
      for (c in contractionTokens) {
        if (c in profile.contractions) {
          score += if (c == "l'" || c == "d'") 1.2 else 3.0
          if (c != "l'" && c != "d'") strongHits++ else softHits++
        }
      }

      // Digramma olandese "ij" (es. wij, tijd, zijn, mijn).
      if (profile.tag == "nl") {
        for (w in words) {
          if (w.contains("ij")) {
            score += 2.0
            softHits++
          }
        }
      }

      // Parole funzione e comuni ad alta precisione.
      for (w in words) {
        when (w) {
          in profile.strongWords -> {
            score += 3.0
            strongHits++
          }
          in profile.softWords -> {
            score += 0.8
            softHits++
          }
        }
      }

      scores[pIdx] = score
      lexicalEvidence[pIdx] = strongHits * 2 + softHits
    }

    var bestIdx = -1
    var bestScore = 0.0
    var secondScore = 0.0
    for (idx in scores.indices) {
      val s = scores[idx]
      if (s > bestScore) {
        secondScore = bestScore
        bestScore = s
        bestIdx = idx
      } else if (s > secondScore) {
        secondScore = s
      }
    }

    // Sol #9: soglia minima, evidenza lessicale (non basta un solo diacritico in un cognome) e margine netto.
    if (bestIdx < 0 || bestScore < 4.5 || lexicalEvidence[bestIdx] < 2) return null
    if (secondScore > 0.0 && (bestScore - secondScore < 2.0 || bestScore < secondScore * 1.25)) return null
    return LATIN_PROFILES[bestIdx].tag
  }

  private fun validated(tag: String): String? = tag.takeIf { AiAssistWriting.validLanguage(it) }
}
