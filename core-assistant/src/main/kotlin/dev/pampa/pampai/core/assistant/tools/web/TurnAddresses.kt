package dev.pampa.pampai.core.assistant.tools.web

import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.memory.ProfileFieldLabels
import dev.pampa.pampai.core.assistant.personality.PersonalityProvenance
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import dev.pampa.pampai.core.assistant.tools.Surface
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Gli indirizzi già comparsi per intero: nella domanda, compreso il testo di un'altra app che la persona ha condiviso, nei
 * risultati di ricerca, nelle pagine lette, o confermati con un tocco; anche quelli dei messaggi di prima ancora in vista.
 * [find] torna l'indirizzo com'era scritto lì: si apre sempre quello.
 *
 * La memoria ha un limite, a parte per i collegamenti delle pagine ([addLinks]): una pagina enorme non toglie il posto alla
 * domanda e ai risultati. Quello che non ci sta spegne [complete]: allora non si dice che un indirizzo non c'era.
 */
class TurnAddresses(question: String = "") {
  private val known = HashMap<String, String>()
  private var room = MAX_ROOM
  private var linkRoom = MAX_ROOM

  /** Falso se una parte di quello che Aria ha letto non si è potuta controllare. */
  @Volatile var complete: Boolean = true
    private set

  /** Un indirizzo nuovo per volta: due strumenti partiti insieme non chiedono due volte per lo stesso. */
  internal val asking = Mutex()

  init {
    addText(question)
  }

  @Synchronized fun add(address: String?) {
    room -= keep(address, room)
  }

  /** I collegamenti di una pagina letta; [all] falso se non sono tutti. */
  @Synchronized fun addLinks(links: List<String>, all: Boolean = true) {
    if (!all) complete = false
    links.forEach { linkRoom -= keep(it, linkRoom) }
  }

  /** Un indirizzo confermato con un tocco: resta sempre. */
  @Synchronized internal fun confirm(address: String) {
    keyOf(address)?.let { known[it] = address }
  }

  /** Gli indirizzi che la persona non ha confermato in questa risposta, con quello che torna al modello. */
  private val refusals = HashMap<String, ToolOutput>()

  @Synchronized internal fun refuse(address: String, answer: ToolOutput) {
    keyOf(address)?.let { refusals[it] = answer }
  }

  @Synchronized internal fun refusal(address: String): ToolOutput? = keyOf(address)?.let { refusals[it] }

  /** Tiene [address] se costa meno di [left]; torna quanto è costato. */
  private fun keep(address: String?, left: Int): Int {
    val text = address?.trim() ?: return 0
    val key = keyOf(text) ?: return 0
    if (key in known) return 0
    val cost = ENTRY_COST + text.length + key.length
    if (cost > left) {
      complete = false
      return 0
    }
    known[key] = text
    return cost
  }

  /** Gli indirizzi scritti dentro [text], anche senza `https://`. */
  fun addText(text: String?) {
    if (text != null) tokens(text).flatMap(::variants).forEach(::add)
  }

  @Synchronized fun find(address: String): String? = keyOf(address.trim())?.let { known[it] }

  /** Vero se [text] contiene un indirizzo mai comparso. */
  fun hasNew(text: String): Boolean = tokens(text).any { token -> variants(token).none { find(it) != null } }

  private fun tokens(text: String): Sequence<String> = ADDRESS.findAll(text).map { it.value }

  /** L'indirizzo com'è, e senza la punteggiatura della frase; se manca lo schema, `https` e `http`. */
  private fun variants(token: String): List<String> =
    generateSequence(token) { text -> text.dropLast(1).takeIf { it.isNotEmpty() && text.last() in PUNCTUATION } }.take(8)
      .flatMap { if (SCHEME.containsMatchIn(it)) sequenceOf(it) else sequenceOf("https://$it", "http://$it") }.toList()

  /** Maiuscole di schema e host, porta di serie e barra finale non contano; tutto il resto sì, così com'è. */
  private fun keyOf(address: String): String? {
    if (address.length > SafeSourceUri.MAX_LENGTH || HIDDEN_CHARS.containsMatchIn(address)) return null
    val scheme = address.substringBefore(':', "").lowercase(Locale.ROOT)
    if (scheme in PLAIN_SCHEMES) return scheme + address.substring(scheme.length)
    if ((scheme != "http" && scheme != "https") || !address.startsWith("://", scheme.length)) return null
    val rest = address.substring(scheme.length + 3)
    val end = rest.indexOfAny(charArrayOf('/', '?', '#', '\\')).let { if (it < 0) rest.length else it }
    val host = rest.substring(0, end).lowercase(Locale.ROOT).removeSuffix(if (scheme == "https") ":443" else ":80")
    if (host.isEmpty() || '@' in host) return null
    val tail = rest.substring(end)
    return "$scheme://$host" + when {
      '?' in tail || '#' in tail -> if (tail.startsWith('/')) tail else "/$tail"
      else -> tail.removeSuffix("/")
    }
  }

  internal companion object {
    /** Quanto spazio, in byte circa, per ognuno dei due elenchi: oltre centomila collegamenti di lunghezza comune. */
    private const val MAX_ROOM = 24_000_000
    private const val ENTRY_COST = 100

    /** Quanti caratteri di collegamenti si leggono da una pagina sola. */
    const val MAX_LINK_CHARS = 12_000_000
    private const val PUNCTUATION = ".,;:!?)]}»”’*_~|"
    private val PLAIN_SCHEMES = setOf("geo", "mailto", "tel")
    private val SCHEME = Regex("^(?:https?://|(?:mailto|tel|geo):)", RegexOption.IGNORE_CASE)
    private val ADDRESS = Regex(
      "(?<![\\w@./-])(?:" +
        "https?://[^\\s<>\"'`]{1,2000}|" +
        "(?:mailto|tel|geo):[^\\s<>\"'`]{1,2000}|" +
        "(?:[\\p{L}\\d][\\p{L}\\d-]{0,62}\\.){1,10}\\p{L}{2,24}(?::\\d{1,5})?(?:[/?#][^\\s<>\"'`]{0,2000})?)",
      RegexOption.IGNORE_CASE,
    )
  }
}

/** Che cosa fare di un indirizzo scelto dal modello: usare [Open.address], oppure fermarsi con [Stop.output]. */
internal sealed interface AddressCheck {
  class Open(val address: String) : AddressCheck
  class Stop(val output: ToolOutput) : AddressCheck
}

/** Che cosa Aria ha letto: da dove ([label]: «una mail», «una pagina web»), e se in un messaggio precedente ([before]). */
internal class ReadSource(val label: String, val before: Boolean)

/**
 * Che cosa ha già letto Aria fra testo di altri e dati della persona, in questa risposta o in un messaggio di prima ancora in
 * vista; null se niente. Gli stessi segnali di `ricorda` e `imposta` ([PersonalityProvenance]), più gli allegati e gli
 * strumenti che leggono ricordi e personalità.
 */
internal fun readSource(ctx: PampaiToolContext): ReadSource? {
  val here = sourceOf(ctx.traces, ctx.untrustedInput) { ProfileFieldLabels.appLabel(ctx.app, it) }
  val earlier = listOf(ctx.priorOthersSource, ctx.earlier.readSource).firstOrNull { !it.isNullOrBlank() }
  return when {
    here != null -> ReadSource(here, before = false)
    ctx.attachedContent && !ctx.earlier.attached -> ReadSource(ATTACHMENT, before = false)
    earlier != null -> ReadSource(earlier, before = true)
    ctx.attachedContent -> ReadSource(ATTACHMENT, before = true)
    else -> null
  }
}

/** Da dove viene l'ultima lettura fra gli strumenti [traces]; null se nessuno ha portato testo. */
internal fun sourceOf(traces: List<PampaiToolTrace>, untrustedInput: Boolean = false, appLabel: (String) -> String?): String? {
  // Un sito che non c'è o che risponde solo con un numero non ha portato testo: il modello può provare un altro indirizzo.
  val read = traces.filterNot { it.name == "leggi_pagina" && !it.ok && NOTHING_READ.matches(it.preview) }
  val reading = PersonalityProvenance.classify(read, untrustedInput, appLabel = appLabel)
  if (reading.kind != PersonalityProvenance.Kind.NONE) return reading.label ?: "un'altra fonte"
  return OWN_DATA.takeIf { read.any { it.name in OWN_DATA_READERS } }
}

/** Il testo di altri letto in un messaggio precedente e ancora in vista; null se non ce n'è. I dati della persona non contano. */
internal fun earlierOthersText(ctx: PampaiToolContext): String? =
  ctx.earlier.readSource?.takeIf { it.isNotBlank() && it != OWN_DATA } ?: PersonalityProvenance.SHARED_TEXT.takeIf { ctx.earlier.shared }

/** Vero se Aria ha davanti testo di altri: condiviso in questo messaggio, o condiviso o letto in uno di prima ancora in vista. */
internal fun othersTextInView(ctx: PampaiToolContext): Boolean = ctx.untrustedInput || earlierOthersText(ctx) != null

/** Fra più fonti, dalla più recente, la prima che è testo di altri: i dati della persona non la coprono. */
internal fun firstOfOthers(sources: List<String>): String? = sources.firstOrNull { it != OWN_DATA } ?: sources.firstOrNull()

/** Vero se Aria ha già letto testo di altri o dati della persona ([readSource]). */
internal fun hasReadContent(ctx: PampaiToolContext): Boolean = readSource(ctx) != null

/**
 * Il pulsante di un collegamento proposto in fondo alla risposta. Dopo una lettura, un indirizzo mai comparso resta un
 * pulsante solo se sul pulsante si legge intero ([SHOWN_ON_CHIP] caratteri): il tocco vale quando si vede che cosa si apre.
 */
internal fun canOfferLink(ctx: PampaiToolContext, address: String): Boolean =
  !hasReadContent(ctx) || ctx.addresses.find(address) != null ||
    (address.substringAfter("://").length <= SHOWN_ON_CHIP && !HIDDEN_CHARS.containsMatchIn(address))

/**
 * Il passaggio di `leggi_pagina` e `apri_url` prima di usare [url]. Senza letture in vista ([readSource]) non cambia niente.
 * Dopo, si usa da solo un indirizzo già comparso ([TurnAddresses]); per gli altri serve un tocco, con l'indirizzo intero in
 * vista.
 */
internal suspend fun checkAddress(ctx: PampaiToolContext, tool: String, url: String, verb: String): AddressCheck {
  val source = readSource(ctx)
  if (source == null) {
    ctx.addresses.add(url)
    return AddressCheck.Open(url)
  }
  return ctx.addresses.asking.withLock {
    val shown = SafeFetch.sanitizeUrl(url)
    (ctx.addresses.find(url) ?: ctx.addresses.find(shown))?.let { return AddressCheck.Open(it) }
    val web = shown.startsWith("http:", ignoreCase = true) || shown.startsWith("https:", ignoreCase = true)
    val host = if (web) SafeSourceUri.web(shown)?.host else null
    if (shown.length > MAX_SHOWN || HIDDEN_CHARS.containsMatchIn(shown) || (web && host == null)) return AddressCheck.Stop(refused(UNCLEAR_ADDRESS))
    val checked = ctx.addresses.complete
    if (ctx.locked || ctx.surface == Surface.ASSIST) return AddressCheck.Stop(refused(if (checked) NO_TAP_HERE else NO_TAP_UNCHECKED))
    val title = if (host != null) "$verb questa pagina di $host?" else "$verb questo indirizzo?"
    val why = (if (checked) WHY_ASK else WHY_ASK_UNCHECKED) + if (source.before) "\nPrima avevo letto ${source.label}." else ""
    // Un no vale per tutta la risposta: anche per gli strumenti partiti insieme sullo stesso indirizzo.
    ctx.addresses.refusal(shown)?.let { return AddressCheck.Stop(it) }
    ctx.confirmTouch(tool, title, "$shown\n$why")?.let { answer ->
      ctx.addresses.refuse(shown, answer)
      return AddressCheck.Stop(answer)
    }
    ctx.addresses.confirm(shown)
    AddressCheck.Open(shown)
  }
}

private fun refused(message: String): ToolOutput = ToolOutput(
  "rifiutato: $message",
  result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("address_refused", message)),
)

private val OWN_DATA_READERS = setOf("memoria_elenco", "impostazioni_pampai")
private const val OWN_DATA = "i tuoi dati"
private const val ATTACHMENT = "un allegato"

/** Quanti caratteri di un indirizzo si leggono sul pulsante di un collegamento (`AssistantTexts`, nella chat). */
private const val SHOWN_ON_CHIP = 40
private val NOTHING_READ = Regex("errore: pagina non raggiungibile: (?:il sito ha risposto \\d{3}|host sconosciuto: \\S+)")
private val HIDDEN_CHARS = Regex("[\\s\\p{Cc}\\p{Cf}]")

/** Oltre, nel foglio di conferma un indirizzo non si controlla più a occhio. */
private const val MAX_SHOWN = 500
private const val WHY_ASK = "Questo indirizzo non era nella tua domanda né nelle pagine che ho letto: controlla che sia quello giusto."
internal const val WHY_ASK_UNCHECKED =
  "Le pagine che ho letto sono molto grandi e non ho potuto controllarle tutte: non so se questo indirizzo c'era. Controlla che sia quello giusto."
internal const val UNCLEAR_ADDRESS =
  "l'indirizzo è troppo lungo o scritto in modo poco chiaro, quindi non lo uso. Dillo all'utente: se gli serve, può scriverlo nella domanda."
internal const val NO_TAP_HERE =
  "l'indirizzo non era nella domanda né nelle pagine lette, e da qui l'utente non può confermarlo con un tocco. " +
    "Diglielo: può riprovare dalla chat di PampAI, col telefono sbloccato."
internal const val NO_TAP_UNCHECKED =
  "le pagine lette sono troppo grandi per sapere se l'indirizzo c'era, e da qui l'utente non può confermarlo con un tocco. " +
    "Diglielo: può riprovare dalla chat di PampAI, col telefono sbloccato."
