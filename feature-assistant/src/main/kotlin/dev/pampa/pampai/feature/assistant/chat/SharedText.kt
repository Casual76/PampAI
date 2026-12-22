package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidComposerPill
import dev.antigravity.fluidengine.aiui.chat.FluidSmallAction
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.pampa.pampai.core.assistant.assist.texts.TestoDiAltri
import dev.pampa.pampai.core.assistant.assist.texts.TextLanguageDetector
import dev.pampa.pampai.core.assistant.runtime.SHARED_TITLE

/**
 * Un testo arrivato da un'altra app («Condividi con Aria», «Chiedi ad Aria»). L'ha scritto qualcun altro: sta sopra il
 * campo come una citazione, separato da quello che scrive la persona, e parte con la domanda dopo solo con un tocco.
 *
 * Vive in memoria: non finisce mai nello stato salvato dell'app. [cut]: era più lungo di [MAX_CHARS] e se ne tiene l'inizio.
 * [hidden]: aveva caratteri che non si vedono, e sono stati tolti ([TestoDiAltri]). [ended]: il pezzo che manca è prima, in un
 * testo a cui se n'è aggiunto un altro, e la fine c'è.
 */
@Immutable
internal data class SharedText(val text: String, val cut: Boolean = false, val hidden: Boolean = false, val ended: Boolean = false) {

  private val endCut: Boolean get() = cut && !ended

  /** La domanda [question] su questo testo: prima le parole della persona, poi il testo come citazione, riga per riga. */
  fun under(question: String): String {
    val lines = text.split(LineBreak) + if (endCut) listOf("", CUT_MARK) else emptyList()
    val quote = lines.joinToString("\n") { if (it.isBlank()) ">" else "> $it" }
    return if (question.isBlank()) quote else "${question.trim()}\n\n$quote"
  }

  /** Un altro testo arrivato mentre questo aspettava ancora: restano tutti e due, e se insieme sono troppo lunghi si accorciano. */
  operator fun plus(other: SharedText): SharedText {
    val room = MAX_CHARS - CUT_GAP.length
    val whole = text.length + other.text.length <= room
    // A chi è corto resta il suo posto; se sono lunghi tutti e due, metà per uno.
    val first = if (whole) this else shorten(text, maxOf(room - other.text.length, room / 2))
    val second = if (whole) other else shorten(other.text, room - first.text.length)
    val shortened = cut || other.cut || first.cut || second.cut
    return SharedText(first.text + (if (endCut || first.endCut) CUT_GAP else "\n\n") + second.text,
      cut = shortened, hidden = hidden || other.hidden, ended = shortened && !other.endCut && !second.endCut)
  }

  companion object {
    /** Circa otto pagine: di più non entra nella domanda di molti servizi gratuiti. */
    const val MAX_CHARS = 20_000

    private val LineBreak = Regex("\\R")
    private const val CUT_MARK = "[…]"
    private const val CUT_GAP = "\n\n$CUT_MARK\n\n"

    /** Il testo come si legge, senza spazi attorno e non più lungo di [MAX_CHARS]; null se non c'è niente da leggere. */
    fun of(raw: String): SharedText? {
      val clean = TestoDiAltri.di(raw, spazi = true)
      return clean.testo.takeIf { it.isNotBlank() }?.let { shorten(it).copy(hidden = clean.nascosti) }
    }

    /**
     * Il testo citato nel messaggio [message], che comincia con le parole [words] della persona ([under]); null se il messaggio
     * non è fatto così.
     */
    fun from(message: String, words: String): SharedText? {
      if (!message.startsWith(words)) return null
      val lines = message.substring(words.length).trimStart('\n').split('\n')
      if (lines.any { !it.startsWith('>') }) return null
      val text = lines.joinToString("\n") { it.removePrefix(">").removePrefix(" ") }
      val whole = text.removeSuffix("\n\n$CUT_MARK")
      return SharedText(whole, cut = whole != text)
    }

    private fun shorten(text: String, max: Int = MAX_CHARS): SharedText {
      if (text.length <= max) return SharedText(text)
      // Non a metà di una parola, se uno spazio è vicino; e mai a metà di un'emoji.
      val space = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), max)
      val end = when {
        space >= max - 200 -> space
        text[max - 1].isHighSurrogate() -> max - 1
        else -> max
      }
      return SharedText(text.substring(0, end).trimEnd(), cut = true)
    }
  }
}

/** I tre tasti sopra il campo: un tocco manda la richiesta sul testo in attesa. */
internal enum class SharedAsk(val label: String) {
  Summarize("Riassumi"),
  Translate("Traduci"),
  Explain("Spiega"),
  ;

  /** Le parole della richiesta su [text]. La lingua si riconosce sul telefono; se non è chiara, la guarda Aria. */
  fun question(text: String): String = when (this) {
    Summarize -> "Riassumi questo testo:"
    Explain -> "Spiegami questo testo con parole semplici:"
    Translate -> when (TextLanguageDetector.detect(text.take(LANGUAGE_SAMPLE))) {
      "it" -> "Traduci questo testo in inglese:"
      null -> "Traduci questo testo in italiano. Se è già in italiano, traducilo in inglese:"
      else -> "Traduci questo testo in italiano:"
    }
  }

  private companion object {
    /** Quanto testo basta per riconoscere la lingua. */
    const val LANGUAGE_SAMPLE = 4_000
  }
}

/** Quanto può occupare la scheda: intera, con una riga sola di anteprima, o ridotta a una pillola senza i tre tasti. */
internal enum class SharedTextSize {
  Full,
  Short,
  Pill,
  ;

  companion object {
    /** La misura che sta in [room] dp, dalla barra in alto al fondo del campo, col testo ingrandito di [fontScale]. */
    fun of(room: Float, fontScale: Float): SharedTextSize {
      val taller = 1f + (fontScale.coerceIn(1f, 2f) - 1f) * 0.7f
      return when {
        room >= 240f * taller -> Full
        room >= 195f * taller -> Short
        else -> Pill
      }
    }
  }
}

/** Il testo in attesa sopra il campo: la citazione con la sua X e, se [asks], i tre tasti. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SharedTextCard(
  shared: SharedText,
  asks: Boolean,
  fit: SharedTextSize,
  onAsk: (SharedAsk) -> Unit,
  onRemove: () -> Unit,
) {
  val preview = remember(shared) { shared.text.take(PREVIEW_CHARS).replace(Regex("\\s+"), " ") }
  val largeText = LocalDensity.current.fontScale >= 1.3f
  if (fit == SharedTextSize.Pill) {
    // Corta: la pillola non lascia posto alla sua X, se il testo la riempie.
    val note = listOfNotNull(SHARED_START.takeIf { shared.cut }, SHARED_CLEANED.takeIf { shared.hidden }).joinToString(". ")
    val start = "«${preview.take(if (largeText) 10 else 24).trimEnd()}…»"
    FluidComposerPill(Icons.Rounded.FormatQuote, if (note.isEmpty()) start else if (largeText) note else "$note: $start", onClick = onRemove,
      removeDescription = REMOVE_SHARED, modifier = Modifier.testTag(SHARED_TEXT_TAG))
    return
  }
  val full = fit == SharedTextSize.Full
  FluidCard(modifier = Modifier.fillMaxWidth().testTag(SHARED_TEXT_TAG), glass = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
      // La barra di lato è quella delle citazioni nelle risposte.
      val bar = MaterialTheme.colorScheme.onSurfaceVariant
      Column(
        Modifier.weight(1f)
          .semantics(mergeDescendants = true) {}
          .drawBehind {
            val width = 3.dp.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
            drawRoundRect(bar, Offset(x, 0f), Size(width, size.height), CornerRadius(width / 2f))
          }
          .padding(start = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        val label = if (full) SHARED_FROM
          else listOfNotNull(SHARED_FROM, SHARED_START.takeIf { shared.cut }, SHARED_CLEANED.takeIf { shared.hidden }).joinToString(". ")
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(preview, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
          maxLines = if (!full) 1 else if (largeText) 2 else 3, overflow = TextOverflow.Ellipsis)
        if (full) listOfNotNull(SHARED_CUT.takeIf { shared.cut }, SHARED_HIDDEN.takeIf { shared.hidden }).forEach {
          Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      // Il bersaglio di 48 dp sporge nel margine della scheda.
      FluidSmallAction(FluidIcons.Close, REMOVE_SHARED, onRemove, Modifier.offset(x = 12.dp, y = (-12).dp))
    }
    if (asks) FlowRow(
      Modifier.fillMaxWidth().testTag(SHARED_ASKS_TAG),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SharedAsk.entries.forEach { ask -> FluidChip(label = ask.label, selected = false, onClick = { onAsk(ask) }, selectable = false) }
    }
  }
}

/** Da dove viene il testo, il suo tasto per toglierlo, e l'avviso di un testo accorciato. */
internal const val SHARED_FROM = SHARED_TITLE
internal const val REMOVE_SHARED = "Togli il testo"
internal const val SHARED_START = "Solo l'inizio"
internal const val SHARED_CUT = "Era troppo lungo: ho tenuto solo l'inizio, circa 8 pagine."
internal const val SHARED_CLEANED = "Caratteri nascosti tolti"
internal const val SHARED_HIDDEN = "C'erano caratteri nascosti: li ho tolti."

/** Un testo fatto solo di caratteri che non si vedono: non c'è niente da chiedere. */
internal const val SHARED_NOTHING = "In quel testo non c'è niente da leggere."

internal const val SHARED_TEXT_TAG = "aria-shared-text"
internal const val SHARED_ASKS_TAG = "aria-shared-asks"

/** Quanto testo basta per tre righe di anteprima. */
private const val PREVIEW_CHARS = 400
