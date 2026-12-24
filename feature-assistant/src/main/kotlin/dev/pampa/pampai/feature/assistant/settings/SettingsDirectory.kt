package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import dev.pampa.pampai.feature.assistant.theme.AriaGlyph
import dev.pampa.pampai.feature.assistant.theme.AriaBrand
import dev.pampa.pampai.feature.assistant.theme.BrandMark
import dev.pampa.pampai.feature.assistant.theme.brand
import dev.pampa.pampai.feature.assistant.theme.OptionMark
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.chat.modelName
import java.text.Normalizer
import java.util.Locale

/** Un solo indice per le pagine e la ricerca. Mai chiavi, chat o testi dei ricordi. */
internal data class SettingLink(
  val section: String,
  val title: String,
  val summary: String,
  val icon: AriaGlyph,
  val brand: AriaBrand?,
  val keywords: String,
) {
  private val terms = normalized("$title $summary $keywords")
  private val titleTerms = normalized(title)

  /** Quante delle parole cercate ([searchStem]) compaiono nella voce. */
  fun found(stems: List<String>) = stems.count { it in terms }

  /** Quante compaiono nel titolo: a parità di parole trovate, la voce che si chiama così viene prima. */
  fun foundInTitle(stems: List<String>) = stems.count { it in titleTerms }
}

private val accents = Regex("\\p{M}+")

/**
 * Verifica 1 (impostazioni, rilievo 4) · Le parole che non dicono quale impostazione si cerca: articoli e preposizioni, le
 * domande («come», «dove») e i verbi di chi chiede («metto», «cambio», «voglio»). «Non» resta: «non disturbare» è una voce.
 */
private val searchFillers = setOf(
  "di", "da", "le", "i", "il", "la", "lo", "gli", "del", "dello", "della", "dei", "degli", "delle", "per", "al", "allo", "alla",
  "ai", "agli", "alle", "nel", "nella", "nei", "nelle", "sul", "sulla", "dal", "dalla", "l", "un", "uno", "una", "a", "e", "o",
  "ed", "in", "con", "su", "tra", "fra", "che", "mi", "ti", "si", "ci", "vi", "me", "te", "se", "ho", "c",
  "come", "dove", "cosa", "quando", "quale", "quali", "perche", "chi",
  "posso", "puoi", "voglio", "vorrei", "devo", "serve", "metto", "mettere", "metti", "cambio", "cambiare", "cambia", "cambiarlo",
  "imposto", "impostare", "imposta", "trovo", "trovare", "faccio", "fare", "uso", "usare", "scelgo", "scegliere", "modifico",
  "modificare", "attivo", "aggiungo", "aggiungere", "vedo", "vedere",
)

/**
 * La parte di una parola che si confronta con l'indice: senza l'ultima lettera quando è lunga almeno cinque, così «modello»
 * trova «modelli», «chiave» trova «chiavi» e «scura» trova «scuro».
 */
private fun searchStem(word: String) = if (word.length >= 5) word.dropLast(1) else word

/** Le parole significative della ricerca, già ridotte. Se sono tutte parole vuote si tengono quelle scritte. */
internal fun searchStems(query: String): List<String> {
  val all = normalized(query).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
  val meaningful = all.filter { it !in searchFillers }.ifEmpty { all }
  return meaningful.map(::searchStem).distinct()
}

/** Le voci trovate: basta una parola significativa; prima chi ne trova di più, poi chi le ha nel titolo. */
internal fun searchSettings(links: Collection<SettingLink>, query: String): List<SettingLink> {
  val stems = searchStems(query)
  if (stems.isEmpty()) return emptyList()
  return links.map { it to it.found(stems) }.filter { it.second > 0 }
    .sortedWith(compareByDescending<Pair<SettingLink, Int>> { it.second }.thenByDescending { it.first.foundInTitle(stems) })
    .map { it.first }
}
private fun normalized(value: String) = Normalizer.normalize(value.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
  .replace(accents, "").trim()

internal fun settingsLinks(
  currentModel: String?,
  state: AssistantSettingsUiState?,
  hasMemories: Boolean,
  hasReminders: Boolean,
  hasAssistApps: Boolean,
  currentBrand: AriaBrand? = null,
  /** F12.pampai.6b3 (§ 3.7) · Le parole dei suggerimenti di seguito, solo quando l'interruttore si vede. */
  followUpsAvailable: Boolean = dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.AVAILABLE,
  /** «Modifica delle foto» serve solo alle app che la chiedono: senza, la voce non c'è ([photoEditAppInstalled]). */
  photoEditAvailable: Boolean = true,
): Map<String, SettingLink> {
  val keys = state?.verified.orEmpty()
  val services = when {
    state == null -> "Collega un servizio e scegli quali dati inviare"
    keys.isEmpty() -> "Aggiungi la prima chiave"
    else -> keys.joinToString(" · ") { it.label }
  }
  val enabled = when {
    state == null -> "Accendi o spegni l’assistente"
    keys.isEmpty() -> "Serve una chiave verificata"
    state.enabled -> "Attiva"
    else -> "Spenta"
  }
  // Sono preferenze salvate. Allegati, scelte esplicite e disponibilità possono cambiare il modello del singolo invio.
  val order = state?.settings?.chatOrder.orEmpty().filter { it in keys }
  val defaults = order.mapNotNull { provider ->
    val model = state?.settings?.chatModel(provider)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    "${provider.label} · ${modelName(ExactModel(provider, model), state.catalogues)}"
  }
  return buildMap {
    fun link(id: String, icon: AriaGlyph, detail: String, words: String, label: String? = null) {
      val brand = when (id) {
        "modelli" -> currentBrand
        "servizi" -> order.firstOrNull()?.brand
        else -> null
      }
      put(id, SettingLink(id, label ?: SettingsPage.fromSection(id).title, detail, icon, brand, words))
    }
    link("modelli", AriaGlyph.Models, currentModel ?: "Scegli chi risponde",
      "modello conversazione cambiare chi risponde chat impegno ragionamento immagini supporto preferiti intelligenza artificiale ai uso attuale")
    link("trascrizione", AriaGlyph.Voice, "Servizi, modelli e tempi per parola",
      "dettatura trascrizioni lunghe registrazioni audio notes whisper mistral")
    if (photoEditAvailable) link("foto", AriaGlyph.Photos, photoEditDirectorySummary(state),
      "foto immagini modifica galleria tastiera mycloud gallery keyboard ritocco")
    link("chiavi", AriaGlyph.Keys, services, "chiave api token verifica servizi gemini groq openrouter dati privacy fatturazione")
    link("voce", AriaGlyph.Voice, "Dettatura, lettura e vibrazione",
      "microfono permessi permesso accesso registrazione riconoscimento audio parole whisper assistente predefinito tastiera tasto di accensione leggi risposte vibra aptica volume voce di lettura")
    link("ai", AriaGlyph.Power, enabled, "attiva accendi disattiva spegni abilita consenso assistente")
    link("consumi", AriaGlyph.Usage, "Richieste, token e costi", "spesa costo prezzo budget quota limite credito tetto trascrizione lunga", "Consumi")
    // F12.pampai.20a · «Aria e tu»: la personalita', i ricordi, i promemoria. «Il tuo profilo» non c'e' piu': i suoi fatti
    // sono gia' ricordi; le fonti, gli aggiornamenti e le esclusioni restano in «Fonti e apprendimento».
    link("personalita", AriaGlyph.Personality, "Il carattere di Aria, come ti parla e la cronologia",
      PERSONALITY_WORDS, PERSONALITY_TITLE)
    // F12.pampai.20b · «Cosa ho cambiato»: le impostazioni cambiate da Aria dalla chat o a voce, con Annulla.
    link("cambi", AriaGlyph.History, SETTING_CHANGES_SUBTITLE, SETTING_CHANGES_WORDS, SETTING_CHANGES_TITLE)
    if (hasMemories) link("ricordi", AriaGlyph.Memories, "Rivedi o cancella ciò che Aria ricorda",
      "memoria conferma cancella dimentica ricordo", "Ricordi")
    if (hasReminders) link("promemoria", AriaGlyph.Reminder, "Avvisi programmati", "notifiche ricordamelo", "Promemoria")
    link("fonti", AriaGlyph.Profile, "Fonti collegate, aggiornamenti ed esclusioni",
      "fonti impara apprendimento profilo aggiornamenti esclusioni escluse account", SOURCES_TITLE)
    link("azioni", AriaGlyph.Actions, "Comandi rapidi, Oggi, permessi e conferme",
      "telefono azioni esegui offline $TODAY_SETTINGS_WORDS" + if (followUpsAvailable) " $FOLLOW_UPS_WORDS" else "")
    if (hasAssistApps) link("consensi", AriaGlyph.Apps, "Consensi e cronologia per ogni app",
      "accessi blocca revoca assistenza dalle app richieste", "App che usano PampAI")
    link("aspetto", AriaGlyph.Appearance, "Tema, colori e vibrazione", "scuro chiaro nero sfondo accento animazioni movimento interfaccia")
    link("informazioni", AriaGlyph.Info, "Versione, aggiornamenti e licenze", "aggiorna sorgente codice github beta")
    // Pagine raggiungibili anche direttamente cercando il nome del controllo.
    link("predefiniti", AriaGlyph.Tune, defaults.joinToString("\n").ifBlank { "Stile e modelli per ogni servizio" },
      "stile modello avanzato veloce bilanciata accurata gratuiti trascrizione dettatura solo gratis router")
    link("servizi", AriaGlyph.Order, order.joinToString(" → ") { it.label }.ifBlank { "Quale servizio provare per primo" },
      "ordine priorità preferenza riserva trascrizione")
    link("preferenze", AriaGlyph.History, "Ultime richieste ai servizi", "registro recenti diagnostica attività")
    link("permessi", AriaGlyph.Shield, "Accesso a posizione, contatti e calendario",
      "accesso autorizzazioni android telefono posizione notifiche musica schermo luminosità rotazione non disturbare suoneria sveglie puntuali permission")
    link("fidate", AriaGlyph.Shield, "Cosa può fare Aria senza chiedertelo",
      "fiducia conferma automatiche chiedi sempre")
    link("app", AriaGlyph.Tools, "Strumenti che Aria può usare nelle altre app", "collegamenti strumenti integrazioni connettori plugin")
  }
}

internal fun LazyListScope.settingsDirectory(
  links: Map<String, SettingLink>,
  query: String,
  open: (String) -> Unit,
) {
  if (searchStems(query).isEmpty()) {
    settingsGroup("Aria", links, open, "modelli", "chiavi", "voce", "ai", "consumi")
    settingsGroup(ARIA_AND_YOU, links, open, "personalita", "cambi", "ricordi", "promemoria")
    settingsGroup("App e dispositivo", links, open, "azioni", "fonti", "consensi")
    settingsGroup("PampAI", links, open, "aspetto", "informazioni")
    return
  }
  val matching = searchSettings(links.values, query)
  if (matching.isEmpty()) {
    item("settings-empty") {
      FluidListGroup(glass = true) {
        FluidListRow(title = "Nessuna impostazione trovata", subtitle = "Prova con una parola diversa.")
      }
    }
  } else settingsGroup("Risultati", links, open, *matching.map { it.section }.toTypedArray())
}

internal fun LazyListScope.settingsGroup(
  label: String?,
  links: Map<String, SettingLink>,
  open: (String) -> Unit,
  vararg ids: String,
) {
  val rows = ids.mapNotNull { links[it] }
  if (rows.isEmpty()) return
  val groupKey = label ?: ids.first()
  if (label != null) item("title-$groupKey") { FluidSectionHeader(label) }
  item("links-$groupKey") {
    FluidListGroup(glass = true) {
      rows.forEachIndexed { index, row ->
        if (index > 0) FluidListDivider()
        androidx.compose.runtime.key(row.section) {
          FluidListRow(
            title = row.title,
            subtitle = row.summary,
            leadingTile = false,
            leading = { if (row.brand != null) BrandMark(row.brand) else OptionMark(row.icon) },
            modifier = Modifier.testTag("settings-${row.section}"),
            onClick = { open(row.section) },
          )
        }
      }
    }
  }
}

/** F12.pampai.20a · Il gruppo delle impostazioni personali (piano § 912). */
internal const val ARIA_AND_YOU = "Aria e tu"

/** F12.pampai.20a · La voce della personalita' e le parole che la trovano. */
internal const val PERSONALITY_TITLE = "La personalità di Aria"
internal const val PERSONALITY_WORDS = "personalità carattere tono stile soul aria base cronologia versioni"

/** F12.pampai.20b · La voce «Cosa ho cambiato» sotto «Aria e tu» e le parole che la trovano. */
internal const val SETTING_CHANGES_TITLE = "Cosa ho cambiato"
internal const val SETTING_CHANGES_SUBTITLE = "Tutte le impostazioni cambiate da Aria, con Annulla"
internal const val SETTING_CHANGES_WORDS = "cambi cambiato impostazioni aria annulla cronologia modifiche"

/** F12.pampai.20a · Le fonti, gli aggiornamenti e le esclusioni della ricerca (la pagina che era «Il tuo profilo»). */
internal const val SOURCES_TITLE = "Fonti e apprendimento"

/** F12.pampai.6b3 (§ 3.7) · Le parole che trovano «Suggerimenti dopo la risposta» nella ricerca delle impostazioni. */
internal const val FOLLOW_UPS_WORDS = "suggerimenti seguito proposte domande"

/** F12.pampai.7b · Le parole che trovano «Schermata iniziale · Oggi» nella ricerca delle impostazioni. */
internal const val TODAY_SETTINGS_WORDS = "oggi schermata iniziale meteo trasporti calendario scuola home riepilogo"
