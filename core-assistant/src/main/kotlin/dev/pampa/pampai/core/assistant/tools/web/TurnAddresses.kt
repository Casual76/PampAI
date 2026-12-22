package dev.pampa.pampai.core.assistant.tools.web

import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.pampa.pampai.core.assistant.personality.PersonalityProvenance
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import java.util.Locale

/**
 * Gli indirizzi già comparsi per intero in questa risposta: nella domanda, nei risultati di ricerca, nelle pagine lette, o
 * confermati con un tocco. [find] torna l'indirizzo com'era scritto lì: si apre sempre quello.
 */
class TurnAddresses(question: String = "") {
  private val known = LinkedHashMap<String, String>()

  init {
    addText(question)
  }

  @Synchronized fun add(address: String?) {
    val text = address?.trim() ?: return
    val key = keyOf(text) ?: return
    if (known.size < MAX_ADDRESSES && key !in known) known[key] = text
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

  private companion object {
    const val MAX_ADDRESSES = 5_000
    const val PUNCTUATION = ".,;:!?)]}»”’*_~|"
    val PLAIN_SCHEMES = setOf("geo", "mailto", "tel")
    val SCHEME = Regex("^(?:https?://|(?:mailto|tel|geo):)", RegexOption.IGNORE_CASE)
    val ADDRESS = Regex(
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

/**
 * Vero se in questa risposta Aria ha già letto testo di altri o dati della persona: gli stessi segnali di `ricorda` e
 * `imposta` ([PersonalityProvenance]), più gli allegati e gli strumenti che leggono ricordi e personalità.
 */
internal fun hasReadContent(ctx: PampaiToolContext): Boolean {
  // Un sito che non c'è o che risponde solo con un numero non ha portato testo: il modello può provare un altro indirizzo.
  val traces = ctx.traces.filterNot { it.name == "leggi_pagina" && !it.ok && NOTHING_READ.matches(it.preview) }
  return ctx.attachedContent ||
    PersonalityProvenance.classify(traces, ctx.untrustedInput, ctx.priorOthersSource).kind != PersonalityProvenance.Kind.NONE ||
    traces.any { it.name in OWN_DATA_READERS }
}

/**
 * Il passaggio di `leggi_pagina` e `apri_url` prima di usare [url]. Senza letture nel turno non cambia niente. Dopo, si usa
 * da solo un indirizzo già comparso ([TurnAddresses]); per gli altri serve un tocco, con l'indirizzo intero in vista.
 */
internal suspend fun checkAddress(ctx: PampaiToolContext, tool: String, url: String, verb: String): AddressCheck {
  if (!hasReadContent(ctx)) {
    ctx.addresses.add(url)
    return AddressCheck.Open(url)
  }
  val shown = SafeFetch.sanitizeUrl(url)
  (ctx.addresses.find(url) ?: ctx.addresses.find(shown))?.let { return AddressCheck.Open(it) }
  val web = shown.startsWith("http:", ignoreCase = true) || shown.startsWith("https:", ignoreCase = true)
  val host = if (web) SafeSourceUri.web(shown)?.host else null
  if (shown.length > MAX_SHOWN || HIDDEN_CHARS.containsMatchIn(shown) || (web && host == null)) return AddressCheck.Stop(refused(UNCLEAR_ADDRESS))
  if (ctx.locked || ctx.surface == Surface.ASSIST) return AddressCheck.Stop(refused(NO_TAP_HERE))
  val title = if (host != null) "$verb questa pagina di $host?" else "$verb questo indirizzo?"
  ctx.confirmTouch(tool, title, "$shown\n$WHY_ASK")?.let { return AddressCheck.Stop(it) }
  ctx.addresses.add(shown)
  return AddressCheck.Open(shown)
}

private fun refused(message: String): ToolOutput = ToolOutput(
  "rifiutato: $message",
  result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("address_refused", message)),
)

private val OWN_DATA_READERS = setOf("memoria_elenco", "impostazioni_pampai")
private val NOTHING_READ = Regex("errore: pagina non raggiungibile: (?:il sito ha risposto \\d{3}|host sconosciuto: \\S+)")
private val HIDDEN_CHARS = Regex("[\\s\\p{Cc}\\p{Cf}]")

/** Oltre, nel foglio di conferma un indirizzo non si controlla più a occhio. */
private const val MAX_SHOWN = 500
private const val WHY_ASK = "Questo indirizzo non era nella tua domanda né nelle pagine che ho letto: controlla che sia quello giusto."
internal const val UNCLEAR_ADDRESS =
  "l'indirizzo è troppo lungo o scritto in modo poco chiaro, quindi non lo uso. Dillo all'utente: se gli serve, può scriverlo nella domanda."
internal const val NO_TAP_HERE =
  "l'indirizzo non era nella domanda né nelle pagine lette, e da qui l'utente non può confermarlo con un tocco. " +
    "Diglielo: può riprovare dalla chat di PampAI, col telefono sbloccato."
