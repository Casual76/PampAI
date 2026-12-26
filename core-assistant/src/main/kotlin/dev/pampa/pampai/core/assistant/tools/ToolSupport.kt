package dev.pampa.pampai.core.assistant.tools

import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.tools.ToolOutcome

import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.debug.ProvaReadReceipt
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * Le date come le scrive il modello e come le legge l'utente. Il modello riceve sempre `yyyy-MM-dd`
 * piu' il giorno della settimana fra parentesi: la seconda parte e' quella che gli evita di dire
 * "venerdi'" di un sabato. Portato da ClasseViva Expressive, con le ore in piu'.
 */
object Dates {
  private val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

  /** Un giorno, un'ora, o tutti e due. Quello che la frase non dice e' `null`. */
  data class Moment(val date: LocalDate?, val time: LocalTime?)

  private val weekdays = listOf("lunedi", "martedi", "mercoledi", "giovedi", "venerdi", "sabato", "domenica")
  private val months = listOf("gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno", "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre")
  private val relatives = listOf("oggi", "domani", "dopodomani")

  // Le cifre sono scritte [0-9]: sul telefono «\d» accetta anche quelle di altri alfabeti.
  private val iso = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})(?: \\((${DayOfWeek.values().joinToString("|") { shortDay(it) }})\\))?")
  private val stamp = Regex("([0-9]{4}-[0-9]{2}-[0-9]{2})t([0-9]{2}:[0-9]{2})(?::00)?")
  private val numeric = Regex("([0-9]{1,2})/([0-9]{1,2})(?:/([0-9]{4}))?")
  private val dotted = Regex("([0-9]{1,2})\\.([0-9]{1,2})\\.([0-9]{4})")
  private val worded = Regex("([0-9]{1,2}) (${months.joinToString("|")})(?: ([0-9]{4}))?")
  private val named = Regex("(${weekdays.joinToString("|")})'?(?: (.+))?")
  private val clock = Regex("(alle )?([0-9]{1,2})(?:([:.])([0-9]{2}))?(?: (e mezz[ao]|e un quarto|meno un quarto))?(?: di (mattina|pomeriggio|sera|notte))?")
  private val gap = Regex(" ?, | ")

  /**
   * **L'unica lettura** di giorni e ore, per tutti gli strumenti. Non interpreta: la frase intera deve essere una di queste forme, e
   * se avanza anche una parola e' `null`. Chi chiama e' quasi sempre il modello, che sa che giorno e' e riscrive ([unclear]).
   *
   * - Giorno: `2026-12-23`, anche come lo scrive [label], `2026-12-23 (mer)`, se quel giorno e' davvero mercoledi'; `23/12`, `23/12/2026`, `23.12.2026`; «23 dicembre», «23 dicembre 2026»; oggi, domani, dopodomani;
   *   «mercoledi'»; «mercoledi' 23», «mercoledi' 23 dicembre» (anche con l'anno) solo se quel giorno e' davvero mercoledi'.
   *   Senza anno, o senza mese, e' la prima volta che capita, oggi compreso.
   * - Ora: `18:30`; «alle 18», «alle 18:30», «alle 8.05», «alle 6 e mezza», «alle 7 e un quarto», «alle 8 meno un quarto», anche
   *   con «di mattina», «di pomeriggio», «di sera», «di notte» se l'ora e' compatibile; mezzogiorno, mezzanotte.
   * - Insieme: «giorno ora», «giorno, ora», «ora, giorno», e la forma ISO con la `T`. Mezzanotte solo da sola: di un giorno non si
   *   sa se sia l'inizio o la fine.
   */
  fun moment(raw: String?, today: LocalDate): Moment? {
    val text = plain(raw ?: return null).let { stamp.replace(it) { m -> "${m.groupValues[1]} ${m.groupValues[2]}" } }
    day(text, today)?.let { return Moment(it, null) }
    hour(text)?.let { return Moment(null, it) }
    if ("mezzanotte" in text) return null
    return gap.findAll(text).firstNotNullOfOrNull { m ->
      val before = text.substring(0, m.range.first)
      val after = text.substring(m.range.last + 1)
      val date = day(before, today)
      if (date != null) hour(after)?.let { Moment(date, it) }
      else if (',' in m.value) hour(before)?.let { at -> day(after, today)?.let { Moment(it, at) } } else null
    }
  }

  /** Il giorno di [moment], per gli strumenti a cui l'ora non serve. */
  fun parse(raw: String?, today: LocalDate): LocalDate? = moment(raw, today)?.date

  /** L'ora di [moment], per gli strumenti che non vogliono un giorno: con un giorno e' `null`, se no si perderebbe in silenzio. */
  fun parseTime(raw: String?): LocalTime? = moment(raw, LocalDate.of(2000, 1, 1))?.takeIf { it.date == null }?.time

  /** Quando non si capisce: il modello riscrive e riprova. */
  fun unclear(today: LocalDate): String = unclear("2026-12-23 18:30 (AAAA-MM-GG HH:MM)", "il giorno o l'ora non si sanno, chiedili", today)

  /** [unclear] dove serve solo il giorno: con un'ora nell'esempio il modello ne inventerebbe una. */
  fun unclearDay(today: LocalDate): String = unclear("2026-12-23 (AAAA-MM-GG)", "il giorno non si sa, chiedilo", today)

  private fun unclear(example: String, missing: String, today: LocalDate): String =
    "Data non chiara. Riscrivila cosi': $example. Oggi e' ${spoken(today)} ($today). Se $missing all'utente"

  const val UNCLEAR_TIME = "Ora non chiara. Riscrivila cosi': 18:30 (HH:MM), senza il giorno. Se non si sa, chiedila all'utente"

  /** Minuscole, senza accenti e senza spazi doppi. Ogni altro segno resta, e fa fallire la lettura. */
  private fun plain(raw: String): String = Normalizer.normalize(raw.lowercase(Locale.ITALIAN), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    .replace('\u2019', '\'').replace(Regex("[ \\t\\r\\n\u00a0\u202f]+"), " ").trim()

  private fun day(text: String, today: LocalDate): LocalDate? {
    relatives.indexOf(text).takeIf { it >= 0 }?.let { return today.plusDays(it.toLong()) }
    iso.matchEntire(text)?.destructured?.let { (year, month, day, name) ->
      return date(day, month.toInt(), year, today)?.takeIf { name.isEmpty() || name == shortDay(it.dayOfWeek) }
    }
    (numeric.matchEntire(text) ?: dotted.matchEntire(text))?.destructured?.let { (day, month, year) -> return date(day, month.toInt(), year, today) }
    worded.matchEntire(text)?.destructured?.let { (day, month, year) -> return date(day, months.indexOf(month) + 1, year, today) }
    val (name, rest) = named.matchEntire(text)?.destructured ?: return null
    val weekday = DayOfWeek.of(weekdays.indexOf(name) + 1)
    val found = when {
      rest.isEmpty() -> today.with(TemporalAdjusters.nextOrSame(weekday))
      rest.length <= 2 -> rest.takeIf { it.all { digit -> digit in '0'..'9' } }?.toInt()?.let { number -> (0L..2L).firstNotNullOfOrNull { plus -> today.plusMonths(plus).let { of(it.year, it.monthValue, number) }?.takeIf { it >= today } } }
      else -> worded.matchEntire(rest)?.destructured?.let { (day, month, year) -> date(day, months.indexOf(month) + 1, year, today) }
    }
    return found?.takeIf { it.dayOfWeek == weekday }
  }

  /** Senza [year], la prima volta che capita (il 29 febbraio puo' essere lontano otto anni). */
  private fun date(day: String, month: Int, year: String, today: LocalDate): LocalDate? =
    if (year.isNotEmpty()) of(year.toInt(), month, day.toInt()) else (0..8).firstNotNullOfOrNull { plus -> of(today.year + plus, month, day.toInt())?.takeIf { it >= today } }

  private fun of(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

  private fun hour(text: String): LocalTime? {
    when (text) {
      "mezzogiorno", "a mezzogiorno" -> return LocalTime.NOON
      "mezzanotte", "a mezzanotte" -> return LocalTime.MIDNIGHT
    }
    val (at, number, sign, minutes, more, part) = clock.matchEntire(text)?.destructured ?: return null
    // Senza «alle» solo 18:30; e i minuti si dicono una volta sola.
    if (at.isEmpty() && sign != ":" || sign.isNotEmpty() && more.isNotEmpty()) return null
    // «Alle 1»: di notte o di giorno? Nessuna delle due si da' per buona. «1:00» invece e' un'ora scritta per intero.
    if (number == "1" && sign.isEmpty() && part.isEmpty()) return null
    val hour = hourOf(number.toInt(), part) ?: return null
    val whole = LocalTime.of(hour, minutes.ifEmpty { "0" }.toInt().takeIf { it < 60 } ?: return null)
    return when (more) {
      "e mezza", "e mezzo" -> whole.plusMinutes(30)
      "e un quarto" -> whole.plusMinutes(15)
      "meno un quarto" -> if (hour == 0) null else whole.minusMinutes(15)
      else -> whole
    }
  }

  /** L'ora con la parte del giorno: «6 di sera» = 18, «11 di notte» = 23. `null` se le due cose si contraddicono. */
  private fun hourOf(hour: Int, part: String): Int? = when (part) {
    "" -> hour.takeIf { it <= 23 }
    "mattina" -> hour.takeIf { it <= 12 }
    "pomeriggio" -> when (hour) { in 1..7 -> hour + 12; in 12..19 -> hour; else -> null }
    "sera" -> when (hour) { in 4..11 -> hour + 12; in 16..23 -> hour; else -> null }
    // Le 12 di notte sono mezzanotte: come lei, non si sa di quale giorno.
    else -> when (hour) { in 0..5 -> hour; in 9..11 -> hour + 12; in 21..23 -> hour; else -> null }
  }

  /** [moment] sul calendario di [now]: senza ora le 9, senza giorno oggi, o domani se l'ora e' gia' passata e [rollForward]. */
  fun resolve(moment: Moment, now: LocalDateTime, rollForward: Boolean = true): LocalDateTime {
    val time = moment.time ?: LocalTime.of(9, 0)
    if (moment.date != null) return LocalDateTime.of(moment.date, time)
    val candidate = LocalDateTime.of(now.toLocalDate(), time)
    return if (rollForward && candidate.isBefore(now)) candidate.plusDays(1) else candidate
  }

  /** «martedì 22 dicembre 2026»: per le frasi che legge la persona. */
  fun spoken(date: LocalDate): String = date.format(spokenFull)

  /** «dal 2 gennaio 2027», «dall'8 gennaio 2027». */
  fun from(date: LocalDate): String = (if (date.dayOfMonth in ELIDED) "dall'" else "dal ") + date.format(spokenShort)

  /** «al 6 gennaio 2027», «all'11 gennaio 2027». */
  fun to(date: LocalDate): String = (if (date.dayOfMonth in ELIDED) "all'" else "al ") + date.format(spokenShort)

  private val ELIDED = setOf(8, 11)
  private val spokenFull: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ITALIAN)
  private val spokenShort: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

  /** Come gli strumenti scrivono un giorno al modello: [moment] deve saperlo rileggere uguale, perche' il modello lo ricopia. */
  fun label(date: LocalDate): String = "$date (${shortDay(date.dayOfWeek)})"

  fun label(dateTime: LocalDateTime): String = "${label(dateTime.toLocalDate())} ${dateTime.toLocalTime().format(time)}"

  fun label(dateTime: ZonedDateTime): String = label(dateTime.toLocalDateTime())

  fun shortDay(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "lun"
    DayOfWeek.TUESDAY -> "mar"
    DayOfWeek.WEDNESDAY -> "mer"
    DayOfWeek.THURSDAY -> "gio"
    DayOfWeek.FRIDAY -> "ven"
    DayOfWeek.SATURDAY -> "sab"
    DayOfWeek.SUNDAY -> "dom"
  }

  fun longDay(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "lunedi'"
    DayOfWeek.TUESDAY -> "martedi'"
    DayOfWeek.WEDNESDAY -> "mercoledi'"
    DayOfWeek.THURSDAY -> "giovedi'"
    DayOfWeek.FRIDAY -> "venerdi'"
    DayOfWeek.SATURDAY -> "sabato"
    DayOfWeek.SUNDAY -> "domenica"
  }
}

/**
 * Un argomento da riscrivere: lo strumento **non e' partito**. Con [ToolOutput.error] il registro delle operazioni segnerebbe la
 * scrittura come incerta e fermerebbe il secondo tentativo del modello.
 */
fun badArguments(message: String): ToolOutput =
  ToolOutput("errore: $message", result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError(INVALID_ARGUMENTS, message, retryable = true)))

/** Anche qui non e' partito niente, ma riscrivere gli argomenti non serve: lo si dice alla persona. */
fun notPossible(message: String): ToolOutput =
  ToolOutput("errore: $message", result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("not_possible", message)))

private const val INVALID_ARGUMENTS = "invalid_arguments"

/** Vero per [badArguments]: non e' un'operazione e il messaggio e' per il modello. Resta nel registro, la persona non lo vede. */
val ToolResultDetails.refusedArguments: Boolean get() = outcome == ToolOutcome.ERROR && error?.code == INVALID_ARGUMENTS

/** Confronti fra testi scritti da persone diverse: senza accenti, senza maiuscole, senza doppi spazi. */
object Text {
  fun normalize(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
    return decomposed.replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9/'\\-.:]+"), " ").trim().replace(Regex(" +"), " ")
  }

  /** Vero se tutte le parole di [query] compaiono in [candidate] (come prefissi di parola). */
  fun matches(query: String, candidate: String): Boolean {
    val words = normalize(query).split(" ").filter { it.length > 1 }
    if (words.isEmpty()) return false
    val target = normalize(candidate)
    val targetWords = target.split(" ")
    return words.all { w -> targetWords.any { it.startsWith(w) } || target.contains(w) }
  }

  /**
   * 2.0.1 · U3: vero se tutte le parole di [query] sono parole **intere** di [candidate]. Per le cancellazioni: con
   * [matches] «Roma» prende anche «romanzo» e «cromature». Accenti, maiuscole e punteggiatura non contano.
   */
  fun matchesWholeWords(query: String, candidate: String): Boolean {
    val wanted = wholeWords(query).filter { it.length > 1 || it[0].isDigit() }
    return wanted.isNotEmpty() && wholeWords(candidate).toSet().containsAll(wanted)
  }

  private fun wholeWords(text: String): List<String> =
    Normalizer.normalize(text.lowercase(Locale.ITALIAN), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
      .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

  /** Quante parole di [query] compaiono in [candidate]: zero se nessuna. Per la ricerca larga. */
  fun score(query: String, candidate: String): Int {
    val words = normalize(query).split(" ").filter { it.length > 2 }
    if (words.isEmpty()) return 0
    val target = normalize(candidate)
    return words.count { target.contains(it) }
  }

  /** Una riga sola, tagliata: per gli elenchi che tornano al modello. */
  fun oneLine(text: String, max: Int = 120): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    return if (flat.length <= max) flat else flat.take(max - 1) + "…"
  }
}

/** Una chiamata a uno strumento com'e' andata davvero: argomenti, durata, esito, anteprima. */
data class PampaiToolTrace(
  val name: String,
  val args: String,
  val millis: Long,
  val ok: Boolean,
  val chars: Int,
  val preview: String,
  /** L'app collegata che l'ha eseguito, null se locale. */
  val app: String? = null,
  /** Authoritative when present; null keeps legacy boolean evidence unverified. */
  val outcome: ToolOutcome? = null,
  /** Falso se non ha fatto niente: argomenti rifiutati, un'azione respinta prima di partire. Non e' un passo della risposta. */
  val started: Boolean = true,
)

/**
 * Avvolge uno strumento e annota ogni chiamata nel contesto della domanda. Le tracce finiscono
 * nella telemetria dello scambio e nei "passi" sotto la risposta: la diagnosi di una risposta
 * storta non deve richiedere un cavo.
 *
 * F12.pampai.4a1 · E' un [DelegatingAiTool]: dice cosa avvolge (`AiToolWrapper.wrapped`, cosi' l'orchestratore riconosce lo
 * strumento ammesso in una domanda non fidata) e **delega davvero** `run` (a due e a tre argomenti, con la stessa
 * identita' dell'operazione) e `describe` allo strumento avvolto (F8.123c/d).
 */
class TracedTool(
  private val inner: AiTool<PampaiToolContext>,
  private val app: String? = null,
  /** F12.pampai.7a · Il pacchetto dell'app collegata, solo dal catalogo del ponte verificato per firma (fonti apribili). */
  private val appPackage: String? = null,
  private val provaReceipt: ProvaReadReceipt? = null,
) : DelegatingAiTool<PampaiToolContext>(inner) {

  /** Come nel registro: un'azione con `ERROR` non era partita, con un errore generico («tool_error») non si sa. */
  private val action = SourceBridgePolicy.actionFor(inner.name, inner.isAction)
  private val remoteWrite = inner is RemoteTool<*> && (action || inner.needsConfirmation)

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? = inner.describe(args, ctx)

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput {
    return traced(args, ctx) { inner.run(args, ctx) }
  }

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput =
    traced(args, ctx) { inner.run(args, ctx, execution) }

  private suspend fun traced(args: JsonObject, ctx: PampaiToolContext, invoke: suspend () -> ToolOutput): ToolOutput {
    val started = System.currentTimeMillis()
    val output = try {
      // Il ponte con le azioni spente restituirebbe solo il testo, senza l'esito del rifiuto.
      val refusal = if (remoteWrite) ctx.requireActions() else null
      val read = refusal ?: invoke()
      val lost = if (action || inner.needsConfirmation) read.result?.let(SourceBridgePolicy::lostWriteReply) else null
      if (lost != null) read.copy(text = requireNotNull(lost.error).message, result = lost)
      else if (provaReceipt != null && ctx.variant.testBuild && read.result == null && !read.text.startsWith("errore", ignoreCase = true)) {
        provaReceipt.details()?.let { read.copy(result = it) } ?: read
      } else read
    } catch (e: CancellationException) {
      ctx.trace(PampaiToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "fermato prima di finire", app = app, outcome = ToolOutcome.UNCERTAIN))
      throw e
    } catch (e: Throwable) {
      ctx.trace(PampaiToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "eccezione: ${e.message ?: e::class.simpleName}", app = app, outcome = ToolOutcome.UNCERTAIN))
      throw e
    }
    ctx.trace(
      PampaiToolTrace(
        name = inner.name,
        args = compact(args),
        millis = System.currentTimeMillis() - started,
        ok = output.result?.outcome?.let { it == ToolOutcome.COMPLETED || it == ToolOutcome.ACCEPTED }
          ?: !output.text.startsWith("errore", ignoreCase = true),
        chars = output.text.length,
        // «Riscrivila cosi'» e' per il modello: nei passaggi della risposta basta dire che non e' partito niente.
        preview = if (output.result?.refusedArguments == true) "dati non chiari: non è partito niente" else output.text.take(PREVIEW_CHARS),
        app = app,
        outcome = output.result?.outcome ?: if (output.text.startsWith("errore", ignoreCase = true)) ToolOutcome.ERROR else null,
        started = output.result?.let { it.refusedArguments || it.outcome == ToolOutcome.ERROR && it.error?.code != "tool_error" && (action || remoteWrite) } != true,
      ),
    )
    // F12.pampai.7a · Le app e il luogo del risultato tipizzato: l'isolamento (altre app, telefono bloccato) lo applica
    // chi salva la risposta. Mai un errore della raccolta al posto del risultato dello strumento.
    output.result?.let { result ->
      runCatching { ctx.sources.addToolResult(inner.name, appPackage, app, result) }
    }
    return output
  }

  /**
   * F12.pampai.20b · Gli argomenti nella traccia (che finisce su disco coi passi): mai un segreto. Se il modello ha messo una
   * chiave o una password negli argomenti (`imposta` con `chiave = "chiavi"`), la traccia dice solo che c'era un dato sensibile.
   */
  private fun compact(args: JsonObject): String {
    val text = args.toString()
    return if (dev.antigravity.fluidengine.ai.memory.AiMemoryPolicy.looksSecret(text)) REDACTED_ARGS else text.take(ARGS_CHARS)
  }

  companion object {
    const val ARGS_CHARS = 160
    const val PREVIEW_CHARS = 240
    /** F12.pampai.20b · Gli argomenti di una chiamata con un dato sensibile, nella traccia. */
    const val REDACTED_ARGS = "{\"argomenti\":\"tolti: contenevano un dato sensibile\"}"
  }
}
