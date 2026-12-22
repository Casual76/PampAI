package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.dp
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MusicNote
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.receipts.*
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.feature.assistant.chat.cards.formatDurationSeconds
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ReceiptEntryPoint { fun receiptActions(): ReceiptActions }

internal fun receiptOutcomeLabel(outcome: ToolOutcome): String = when (outcome) {
  ToolOutcome.ACCEPTED -> "Richiesta inviata"
  ToolOutcome.COMPLETED -> "Verificato"
  ToolOutcome.PARTIAL -> "Verificato in parte"
  ToolOutcome.UNCERTAIN -> "Esito da verificare - nessuna ripetizione automatica"
  ToolOutcome.ERROR -> "Errore"
}


internal fun receiptTitle(receipt: ToolReceipt): String {
  val data = receipt.result.data
  val playlist = if (receipt.result.entities.any { it.source == "spotify" && it.type == "playlist" })
    (data?.get("playlist") as? JsonObject)?.get("name") as? JsonPrimitive else null
  return playlist?.contentOrNull?.takeIf { it.isNotBlank() }
    ?: (data?.get("title") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    ?: when {
      receipt.toolName == "timer_crea" -> "Timer"
      receipt.toolName == "sveglia_crea" -> "Sveglia"
      receipt.result.entities.any { it.type == "playlist" } -> "Playlist"
      else -> "Risultato dell'operazione"
    }
}

/** Source readback entries only: no MediaBrowser resolution of Spotify IDs, no playback claim. */
internal fun receiptTrackLabels(receipt: ToolReceipt): List<String> {
  val spotify = receipt.result.entities.any { it.source == "spotify" && it.type == "playlist" }
  return (receipt.result.data?.get("items") as? JsonArray).orEmpty().take(5).mapNotNull { value ->
    val entry = value as? JsonObject
    if (spotify) {
      val track = ((entry?.get("item") as? JsonObject)?.get("track") as? JsonObject)
      val name = (track?.get("name") as? JsonPrimitive)?.contentOrNull
      when {
        name.isNullOrBlank() -> "Brano non disponibile"
        (track?.get("is_playable") as? JsonPrimitive)?.booleanOrNull == false -> "$name (non disponibile)"
        else -> name
      }
    } else (entry?.get("title") as? JsonPrimitive)?.contentOrNull
  }
}

internal fun receiptCanOpen(receipt: ToolReceipt): Boolean =
  receipt.result.sources.any { it.id in setOf("android.clock", "android.calendar", "fluidify") } ||
    receipt.result.entities.any { it.source in setOf("android.calendar", "fluidify") || (it.source == "spotify" && it.type == "playlist") }

/** F12.pampai.7a · Gli strumenti del web: le loro letture sono pagine, e stanno nella riga «Fonti · N», non fra le ricevute. */
private val WebReads = setOf("cerca_web", "leggi_pagina", "wikipedia", "definizione", "valuta")

/**
 * F12.pampai.7a · Quali ricevute si vedono sotto la risposta. Le scritture sempre (l'esito onesto di un'azione). Le letture
 * solo con un contenuto tipizzato da mostrare (un titolo, i brani, una durata) o un'apertura di sistema: niente piu'
 * «Richiesta inviata / Risultato dell'operazione» per ogni lettura. Le pagine del web, il luogo (c'e' la cartolina) e le
 * letture di un'app collegata (c'e' la sua fonte apribile, con l'icona) stanno altrove.
 */
internal fun receiptVisible(receipt: ToolReceipt, appSources: List<AppSourceRef> = emptyList()): Boolean {
  if (receipt.isWrite) return true
  if (receipt.toolName in WebReads) return false
  if (receipt.result.entities.any { it.source == AnswerSources.LOCATION_SOURCE }) return false
  if (appSources.any { it.system == null && it.toolName == receipt.toolName }) return false
  if (receiptCanOpen(receipt)) return true
  val data = receipt.result.data
  return (data?.get("title") as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true ||
    (data?.get("requestedDurationSeconds") as? JsonPrimitive)?.intOrNull != null ||
    receiptTrackLabels(receipt).isNotEmpty()
}

/** F12.pampai.7a · Il pacchetto dell'app di una ricevuta: dalla fonte d'app dello stesso strumento (catalogo verificato) o Fluidify. */
internal fun receiptAppPackage(receipt: ToolReceipt, appSources: List<AppSourceRef>): String? =
  appSources.firstOrNull { it.toolName == receipt.toolName && it.appPackage != null }?.appPackage
    ?: AnswerSources.FLUIDIFY_PACKAGE.takeIf {
      receipt.result.entities.any { e -> e.source == AnswerSources.SYSTEM_FLUIDIFY || (e.source == "spotify" && e.type == "playlist") } ||
        receipt.result.sources.any { s -> s.id == AnswerSources.SYSTEM_FLUIDIFY }
    }

/** Il glifo Fluid di una ricevuta, quando l'icona vera dell'app non c'e'. */
private fun receiptGlyph(receipt: ToolReceipt): ImageVector = when {
  receipt.result.entities.any { it.source == AnswerSources.SYSTEM_CALENDAR } -> FluidIcons.CalendarMonth
  receipt.result.sources.any { it.id == AnswerSources.SYSTEM_CLOCK } || receipt.toolName.startsWith("timer") || receipt.toolName.startsWith("sveglia") -> FluidIcons.Schedule
  receipt.toolName.startsWith("musica") || receipt.result.entities.any { it.type == "playlist" } -> FluidIcons.MusicNote
  else -> FluidIcons.Apps
}

/** Le righe sotto il titolo di una ricevuta: l'esito onesto, la durata, i brani, l'errore, quando e' stata riletta. */
private fun receiptLines(receipt: ToolReceipt): String {
  val data = receipt.result.data
  return buildList {
    add(receiptOutcomeLabel(receipt.result.outcome))
    (data?.get("requestedDurationSeconds") as? JsonPrimitive)?.intOrNull?.let { add("Durata richiesta: ${formatDurationSeconds(it)}. Lo stato è in Orologio.") }
    addAll(receiptTrackLabels(receipt))
    receipt.result.error?.message?.takeIf { it.isNotBlank() }?.let(::add)
    receipt.result.freshness?.observedAtMillis?.let {
      val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
      add("Verificato: ${date.format(java.util.Date(it))}")
    }
  }.joinToString("\n")
}

/**
 * Same renderer in chat and overlay. All fields come from typed source metadata.
 *
 * F12.pampai.7a · Compatte: un gruppo Fluid con una riga per ricevuta (l'icona vera dell'app o il glifo, il titolo, l'esito
 * onesto) e l'apertura a un tocco sulla riga stessa (rilettura e apertura della fonte, mai una ripetizione dell'azione).
 */
@Composable
internal fun ToolResultCards(receipts: List<ToolReceipt>, appSources: List<AppSourceRef> = emptyList()) {
  val shown = receipts.filter { receiptVisible(it, appSources) }
  if (shown.isEmpty()) return
  val opener = rememberAnswerSourceOpener()
  val scope = rememberCoroutineScope()
  FluidListGroup(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag(RECEIPTS_TAG), glass = true) {
    shown.forEachIndexed { index, receipt ->
      key(receipt.operationId) {
        if (index > 0) FluidListDivider()
        var opening by remember { mutableStateOf(false) }
        var notice by remember { mutableStateOf<String?>(null) }
        val appPackage = receiptAppPackage(receipt, appSources)
        val canOpen = receiptCanOpen(receipt) || appSources.any { it.system == null && it.toolName == receipt.toolName }
        val lines = receiptLines(receipt)
        val open: () -> Unit = {
          if (!opening) scope.launch {
            opening = true
            try {
              notice = opener.receipt(receipt)
            } catch (e: Exception) {
              if (e is kotlinx.coroutines.CancellationException) throw e
              notice = "Fonte non disponibile"
            } finally {
              opening = false
            }
          }
        }
        FluidListRow(
          title = receiptTitle(receipt),
          subtitle = listOfNotNull(if (opening) "Rilettura..." else null, lines, notice).joinToString("\n"),
          leading = { AnswerSourceIcon(appPackage, receiptGlyph(receipt)) },
          onClick = if (canOpen) open else null,
          disclosure = canOpen,
          customActions = if (canOpen) listOf(CustomAccessibilityAction(RECEIPT_OPEN_LABEL) { open(); true }) else emptyList(),
          modifier = Modifier.testTag(RECEIPT_ROW_TAG),
        )
      }
    }
  }
}

/** L'azione di TalkBack sulle ricevute apribili (il tocco sulla riga fa lo stesso). */
internal const val RECEIPT_OPEN_LABEL = "Apri e verifica"
internal const val RECEIPTS_TAG = "answer-receipts"
internal const val RECEIPT_ROW_TAG = "answer-receipt-row"
