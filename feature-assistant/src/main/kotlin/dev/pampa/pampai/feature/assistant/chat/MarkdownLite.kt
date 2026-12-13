package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import dev.pampa.pampai.core.assistant.chat.AriaChips
import dev.pampa.pampai.core.assistant.chat.MathText
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.voice.PlainText

/**
 * Il Markdown ridotto a testo per le anteprime (cronologia, notifiche, condivisione in chiaro).
 * La versione vera vive nel core ([PlainText]), dove la usa anche la voce: qui c'e' solo il nome
 * che la UI conosce.
 */
object MarkdownLite {
  fun plainText(markdown: String): String = PlainText.of(markdown)
}

/**
 * F12.pampai.6b2 (§ 2.2) · «Copia come testo semplice»: il testo di una risposta senza il Markdown, col **codice intero** e
 * gli elenchi coi puntini, dal parser dell'engine.
 *
 * **Le opzioni di serie, non quelle dell'assistente:** con `FluidAssistantMarkdownOptions` (`hideChipMarkers = true`) il
 * parser toglie i `[[…]]` anche dal codice in linea, e `np.array([[1, 2]])` diventerebbe `np.array()`. Il testo salvato non
 * ha marcatori dei chip fuori dal codice (li toglie l'orchestratore, o `AriaChips.repair`), quindi le opzioni di serie non
 * lasciano niente in piu'.
 *
 * Giro 1 di correzioni (rilievo 3 della verifica della logica): una risposta fermata a meta' invece ha in Room il testo
 * grezzo del giro, coi marcatori: prima passa da [AriaChips.withoutMarkers], che li toglie solo fuori dal codice.
 */
object AriaPlainText {
  fun of(text: String): String = FluidMarkdownParser.plainText(
    MathText.rewrite(AriaChips.withoutMarkers(text)), includeCode = true, bullets = true, options = FluidMarkdownOptions(),
  )
}

/**
 * F12.pampai.6b2-bis (punto 0) · Il testo di **«Copia»** (il tasto, l'azione di TalkBack) e di «Copia tutto» del foglio
 * «Seleziona testo»: il testo come l'ha scritto Aria (§ 2.1).
 * - Su una risposta riuscita, `message.text` **identico**: la riparazione (`AriaChips.repair`) ha gia' tolto i marcatori dei
 *   chip fuori dal codice, e un `[[` rimasto nel testo e' del testo.
 * - Su una risposta fermata, fallita o rimasta aperta, in Room c'e' il testo **grezzo** del giro, coi marcatori interi
 *   (`[[apri:Meteo]]`) o tagliati in coda (`[[segue:Fa`): via, solo fuori dal codice ([AriaChips.withoutMarkers]), come gia'
 *   il file di «Condividi» e «Copia come testo semplice». Il codice resta intero.
 */
object AriaCopy {
  fun of(message: Message): String =
    if (message.status == MessageStatus.DONE) message.text else AriaChips.withoutMarkers(message.text).trimEnd()
}
