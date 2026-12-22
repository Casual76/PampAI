package dev.pampa.pampai.core.assistant.runtime

import android.Manifest
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.db.OperationEntity
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.certain
import dev.pampa.pampai.core.assistant.receipts.outcome
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Text
import dev.pampa.pampai.core.assistant.tools.device.AppLauncher
import dev.pampa.pampai.core.assistant.tools.device.Contacts
import dev.pampa.pampai.core.assistant.tools.device.Durations
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Le parole per la persona su un'azione che dopo uno stop forse si ripete: che cosa era gia' partito e che cosa partirebbe. Degli
 * argomenti si mostra solo cio' che si riconosce: una durata, un'ora, un giorno, un livello, un contatto in rubrica, un'app
 * installata. Mai il testo libero (un titolo, un messaggio, una nota): puo' essere un codice o una cosa privata.
 */
internal object RepeatSheet {

  private val names = mapOf(
    "timer_crea" to "un timer", "sveglia_crea" to "una sveglia", "promemoria_crea" to "un promemoria", "torcia" to "la torcia",
    "evento_crea" to "un evento nel calendario", "evento_modifica" to "una modifica a un evento", "evento_elimina" to "l'eliminazione di un evento",
    "messaggio_prepara" to "un messaggio", "email_prepara" to "un'email", "chiama" to "una telefonata", "volume" to "il volume",
    "modalita_suoneria" to "la suoneria", "non_disturbare" to "il «non disturbare»", "apri_app" to "aprire un'app", "apri_url" to "aprire un link",
    "musica_riproduci" to "la musica", "musica_controllo" to "un comando alla musica", "condividi" to "una condivisione",
    "ricorda" to "una cosa da ricordare",
  )

  /** I valori fissi di uno stato, un modo o un livello. Un altro valore non si mostra. */
  private val fixed = mapOf(
    "on" to "accendere", "off" to "spegnere", "su" to "più alto", "giu" to "più basso", "muto" to "muto", "massimo" to "massimo", "minimo" to "minimo",
    "totale" to "silenzio totale", "normale" to "normale", "vibrazione" to "vibrazione", "silenzioso" to "silenzioso", "pausa" to "pausa",
    "riproduci" to "riprendi", "avanti" to "avanti", "indietro" to "indietro", "stop" to "stop",
  )

  const val TITLE = "Fare di nuovo questa azione?"

  /** Il foglio intero. [known]: i nomi riconosciuti da [knownNames]. */
  fun detail(doubt: RepeatDoubt, known: Set<String> = emptySet()): String = already(doubt, known) + "\nAdesso partirebbe:\n• " + asked(doubt, known)

  /** Solo che cosa era gia' partito: per il foglio di uno strumento che chiede gia' da se'. */
  fun already(doubt: RepeatDoubt, known: Set<String> = emptySet()): String {
    val shown = doubt.before.takeLast(MAX_SHOWN)
    val more = doubt.before.size - shown.size
    fun list(title: String, rows: List<OperationEntity>) = if (rows.isEmpty()) null else title + rows.joinToString("") { "\n• " + before(it, known) + ", " + end(it) }
    val (sure, unsure) = shown.partition { it.certain }
    return listOfNotNull(
      list("Prima che la risposta si fermasse era già partito:", sure),
      list(if (sure.isEmpty()) "Prima che la risposta si fermasse forse era già partito:" else "Forse era già partito anche:", unsure),
      if (more > 0) "• e altre $more" else null,
    ).joinToString("\n")
  }

  /** La risposta dell'app a un comando rapido rimasto fermo: non e' partito, e perche'. */
  fun refusal(doubt: RepeatDoubt, asked: Boolean): String =
    if (asked) "Non è partito: senza la tua conferma non lo faccio di nuovo."
    else "Non è partito niente. Prima che la risposta si fermasse ${if (doubt.certain) "" else "forse "}era già partito questo comando: ${before(doubt.before.last(), emptySet())}. " +
      "Da qui non posso chiederti conferma: se lo vuoi lo stesso, chiedimelo di nuovo."

  /** I nomi degli argomenti che sono proprio un contatto in rubrica o un'app installata. Senza il permesso dei contatti, nessuno. */
  suspend fun knownNames(doubt: RepeatDoubt, ctx: PampaiToolContext): Set<String> = try {
    val all = doubt.before.takeLast(MAX_SHOWN).map { parsed(it.argumentsJson) } + doubt.call.arguments
    val people = if (!ctx.permissions.has(Manifest.permission.READ_CONTACTS)) emptyList() else
      all.flatMap { args -> PEOPLE.mapNotNull { args.str(it) } }.distinct().filter { name -> Contacts.search(ctx, name).any { Text.normalize(it.name) == Text.normalize(name) } }
    val apps = all.mapNotNull { it.str(APP) }.distinct().filter { AppLauncher.isCalled(ctx.app, it) }
    (people + apps).toSet()
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    emptySet()
  }

  private fun end(row: OperationEntity): String = when (row.outcome) {
    ToolOutcome.COMPLETED -> "già fatto"
    ToolOutcome.ACCEPTED -> "già inviato"
    ToolOutcome.PARTIAL -> "fatto solo in parte"
    else -> "ma non so com'è finito"
  }

  private fun parsed(json: String): JsonObject = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

  /** «Domani» detto ieri e' oggi: si legge dal giorno in cui l'azione era partita. */
  private fun before(row: OperationEntity, known: Set<String>): String =
    action(row.toolName, parsed(row.argumentsJson), Instant.ofEpochMilli(row.createdAtMillis).atZone(ZoneId.systemDefault()).toLocalDate(), known)

  private fun asked(doubt: RepeatDoubt, known: Set<String>): String = action(doubt.call.name, doubt.call.arguments, LocalDate.now(), known)

  private fun action(tool: String, args: JsonObject, day: LocalDate, known: Set<String>): String {
    val shown = args.keys.mapNotNull { key -> args.str(key)?.let { value(key, it, day, known) } }
    return (names[tool] ?: tool.replace('_', ' ')) + if (shown.isEmpty()) "" else shown.joinToString(", ", " (", ")")
  }

  /** [raw] come lo si riscrive dopo averlo capito, o null: quello che non si capisce non si mostra. */
  private fun value(key: String, raw: String, day: LocalDate, known: Set<String>): String? = when (key) {
    "durata" -> Durations.parseSeconds(raw)?.takeIf { it > 0 }?.let(Durations::label)
    "durata_minuti" -> raw.toIntOrNull()?.takeIf { it in 1..MAX_MINUTES }?.let { Durations.label(it * 60) }
    "ora" -> Dates.parseTime(raw)?.let { "alle $it" }
    "quando", "inizio" -> Dates.moment(raw, day)?.let { at -> listOfNotNull(at.date?.let(Dates::spoken), at.time?.let { "alle $it" }).joinToString(" ") }
    "stato", "modo", "livello", "azione" -> Text.normalize(raw).trimEnd('\'').let { fixed[it] ?: it.toIntOrNull()?.takeIf { level -> level in 0..100 }?.let { level -> "$level%" } }
    in PEOPLE, APP -> raw.takeIf { it in known }?.let { Text.oneLine(it, MAX_NAME) }
    else -> null
  }

  private val PEOPLE = setOf("contatto", "a")
  private const val APP = "nome"
  private const val MAX_SHOWN = 3
  private const val MAX_NAME = 40
  private const val MAX_MINUTES = 60 * 24 * 7
}
