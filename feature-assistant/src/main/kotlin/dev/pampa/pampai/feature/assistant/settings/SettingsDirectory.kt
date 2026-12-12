package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.runtime.ExactModel
import dev.pampa.pampai.feature.assistant.chat.modelName
import java.text.Normalizer
import java.util.Locale

/** Un solo indice per le pagine e la ricerca. Mai chiavi, chat o testi dei ricordi. */
internal data class SettingLink(
  val section: String,
  val title: String,
  val summary: String,
  val icon: ImageVector,
  val tone: FluidTone,
  val keywords: String,
) {
  private val terms = normalized("$title $summary $keywords")
  fun matches(words: List<String>) = words.all { it in terms }
}

private val accents = Regex("\\p{M}+")
private val searchFillers = setOf("di", "da", "le", "i", "il", "la", "lo", "del", "della", "dei", "delle", "per", "al", "alla", "l", "un", "una")
private fun normalized(value: String) = Normalizer.normalize(value.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
  .replace(accents, "").trim()

internal fun settingsLinks(
  currentModel: String?,
  state: AssistantSettingsUiState?,
  hasMemories: Boolean,
  hasReminders: Boolean,
  hasAssistApps: Boolean,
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
  val defaults = state?.settings?.chatOrder.orEmpty().filter { it in keys }.mapNotNull { provider ->
    val model = state?.settings?.chatModel(provider)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    "${provider.label} · ${modelName(ExactModel(provider, model), state.catalogues)}"
  }
  return buildMap {
    fun link(id: String, icon: ImageVector, tone: FluidTone, detail: String, words: String, label: String? = null) {
      put(id, SettingLink(id, label ?: SettingsPage.fromSection(id).title, detail, icon, tone, words))
    }
    val icons = Icons.Rounded
    link("modelli", icons.AutoAwesome, FluidTone.Primary, currentModel ?: "Scegli chi risponde",
      "modello conversazione cambiare chi risponde chat impegno ragionamento immagini supporto preferiti intelligenza artificiale ai uso attuale")
    link("chiavi", icons.Key, FluidTone.Info, services, "chiave api token verifica servizi gemini groq openrouter dati privacy")
    link("voce", icons.Mic, FluidTone.Success, "Dettatura, lettura e vibrazione",
      "microfono permessi permesso accesso registrazione riconoscimento audio parole whisper assistente predefinito tastiera tasto di accensione leggi risposte vibra aptica volume voce di lettura")
    link("ai", icons.PowerSettingsNew, FluidTone.Neutral, enabled, "attiva accendi disattiva spegni abilita consenso assistente")
    link("consumi", icons.Insights, FluidTone.Info, "Richieste, token e costi", "spesa costo prezzo budget quota limite credito", "Consumi")
    if (hasMemories) link("ricordi", icons.Psychology, FluidTone.Primary, "Rivedi o cancella ciò che Aria ricorda",
      "memoria conferma cancella dimentica ricordo", "Ricordi")
    link("profilo", icons.Person, FluidTone.Info, "Fonti, aggiornamenti ed esclusioni", "impara apprendimento profilo personale", "Il tuo profilo")
    if (hasReminders) link("promemoria", icons.Notifications, FluidTone.Warning, "Avvisi programmati", "notifiche ricordamelo", "Promemoria")
    link("azioni", icons.Bolt, FluidTone.Warning, "Comandi rapidi, permessi e conferme", "telefono azioni esegui offline")
    if (hasAssistApps) link("consensi", icons.Apps, FluidTone.Info, "Consensi e cronologia per ogni app",
      "accessi blocca revoca assistenza dalle app richieste", "App che usano PampAI")
    link("aspetto", icons.Palette, FluidTone.Primary, "Tema, colori e vetro", "scuro chiaro nero sfondo accento animazioni movimento interfaccia")
    link("informazioni", icons.Info, FluidTone.Neutral, "Versione, aggiornamenti e licenze", "aggiorna sorgente codice github beta")
    // Pagine raggiungibili anche direttamente cercando il nome del controllo.
    link("predefiniti", icons.Tune, FluidTone.Primary, defaults.joinToString("\n").ifBlank { "Stile e modelli per ogni servizio" },
      "stile modello avanzato veloce bilanciata accurata gratuiti trascrizione dettatura solo gratis router")
    link("servizi", icons.FormatListNumbered, FluidTone.Info, "Quale servizio provare per primo",
      "ordine priorità preferenza riserva trascrizione")
    link("preferenze", icons.History, FluidTone.Neutral, "Ultime richieste ai servizi", "registro recenti diagnostica attività")
    link("permessi", icons.Shield, FluidTone.Info, "Accesso a posizione, contatti e calendario",
      "accesso autorizzazioni android telefono posizione notifiche musica schermo luminosità rotazione non disturbare suoneria sveglie puntuali permission")
    link("fidate", icons.VerifiedUser, FluidTone.Success, "Cosa può fare Aria senza chiedertelo",
      "fiducia conferma automatiche chiedi sempre")
    link("app", icons.Extension, FluidTone.Primary, "Strumenti che Aria può usare nelle altre app", "collegamenti strumenti integrazioni connettori plugin")
  }
}

internal fun LazyListScope.settingsDirectory(
  links: Map<String, SettingLink>,
  query: String,
  open: (String) -> Unit,
) {
  val words = normalized(query).split(Regex("[^\\p{L}\\p{N}]+"))
    .filter { it.isNotBlank() && it !in searchFillers }
  if (words.isEmpty()) {
    settingsGroup("Aria", links, open, "modelli", "chiavi", "voce", "ai", "consumi")
    settingsGroup("Personale", links, open, "ricordi", "profilo", "promemoria")
    settingsGroup("App e dispositivo", links, open, "azioni", "consensi")
    settingsGroup("PampAI", links, open, "aspetto", "informazioni")
    return
  }
  val matching = links.values.filter { it.matches(words) }
    .sortedByDescending { normalized(it.title).startsWith(words.first()) }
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
            tone = row.tone,
            leading = { Icon(row.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
            modifier = Modifier.testTag("settings-${row.section}"),
            onClick = { open(row.section) },
          )
        }
      }
    }
  }
}
