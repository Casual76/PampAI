package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.media.FluidAttachmentPanel
import dev.antigravity.fluidengine.media.FluidAttachmentPanelDefaults
import dev.antigravity.fluidengine.media.FluidAttachmentSource
import dev.antigravity.fluidengine.media.FluidMediaKind
import dev.antigravity.fluidengine.media.FluidMediaRequest
import dev.antigravity.fluidengine.media.FluidMediaSource
import dev.antigravity.fluidengine.media.FluidPickedMedia
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.pampa.pampai.core.assistant.chat.ComposerActionKind
import dev.pampa.pampai.feature.assistant.theme.AriaGlyph
import dev.pampa.pampai.feature.assistant.theme.OptionMark

internal enum class PlusPage { Main, Plugins }

/** I tag del pannello del «+» (le fonti hanno quelli dell'engine, `FluidAttachmentPanelTags`). */
internal const val PLUS_PANEL_TAG = "aria-plus-panel"
internal const val WHAT_TO_DO_TAG = "aria-what-to-do"
internal fun whatToDoTag(kind: ComposerActionKind) = "aria-what-to-do:${kind.id}"

/** Il titolo della fila delle azioni (C7). */
internal const val WHAT_TO_DO_LABEL = "Cosa vuoi fare"

/**
 * F12.pampai.6c · Il pannello del «+», al posto della tastiera ([dev.antigravity.fluidengine.media.FluidAttachmentPanelHost]):
 * - **gli allegati** di `engine-media` ([FluidAttachmentPanel]): la striscia delle foto di una sorgente di un'altra app
 *   quando c'e' (MyCloud Gallery, scoperta da sola: [remote]), la fotocamera, le foto (il Photo Picker di Android, senza
 *   permessi), i file e lo scanner di documenti;
 * - subito sotto **«Cosa vuoi fare»** (C7): oggi «Cerca sul web», che mette la pillola nel campo; Grafico, Pagina, Immagine
 *   e Parla dal vivo compaiono quando le loro sottofasi le accendono ([ComposerActionKind.available]). **Niente «Pensa di
 *   più»** (DC-3);
 * - la **conversazione** di sempre (.6b1, .6b2): Strumenti (i plugin, in una pagina sua), Nuova conversazione, Nuova chat
 *   temporanea.
 *
 * Il pannello scorre tutto insieme; le fonti stanno nel loro gruppo, alto quanto le righe. [firstFocus] e' il suo primo
 * posto per Tab dal «+» aperto (verifica 1, rilievo 5).
 */
@Composable
internal fun PlusPanel(
  page: PlusPage,
  model: ComposerModel,
  isNew: Boolean,
  attached: List<String>,
  maxAttachments: Int,
  remote: List<FluidMediaSource>,
  onPage: (PlusPage) -> Unit,
  firstFocus: FocusRequester? = null,
  onCamera: () -> Unit,
  onPhotos: () -> Unit,
  onFiles: () -> Unit,
  onScan: () -> Unit,
  onRemoteMedia: (FluidPickedMedia) -> Unit,
  onRemoveRemote: (String) -> Unit,
  onAction: (ComposerActionKind) -> Unit,
  onNewChat: () -> Unit,
  onTemporary: () -> Unit,
  onPlugin: (String?) -> Unit,
) {
  // Indietro nella pagina dei plugin torna alla prima pagina. Fuori dal pannello lo chiude l'host.
  FluidBackHandler(enabled = page == PlusPage.Plugins) { onPage(PlusPage.Main) }
  if (page == PlusPage.Plugins) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 10.dp)
      .testTag(PLUS_PANEL_TAG).then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)) {
      MenuRow(Icons.AutoMirrored.Rounded.ArrowBack, "Indietro") { onPage(PlusPage.Main) }
      MenuDivider()
      MenuRow(leading = { OptionMark(AriaGlyph.Models) }, label = "Scelta automatica", detail = "Decide Aria in base alla domanda",
        checked = model.plugin == null) { onPlugin(null) }
      model.plugins.forEach { option ->
        MenuRow(leading = { OptionMark(AriaGlyph.Tools) }, label = option.label, detail = option.hint,
          checked = option.id == model.plugin) { onPlugin(option.id) }
      }
    }
    return
  }
  val gallery = remote.firstOrNull()
  val currentOnCamera by rememberUpdatedState(onCamera)
  val currentOnPhotos by rememberUpdatedState(onPhotos)
  val currentOnFiles by rememberUpdatedState(onFiles)
  val currentOnScan by rememberUpdatedState(onScan)
  val sources = remember {
    listOf(
      FluidAttachmentSource.camera({ currentOnCamera() }, label = "Fotocamera"),
      FluidAttachmentSource.photos({ currentOnPhotos() }, label = "Foto"),
      FluidAttachmentSource.files({ currentOnFiles() }, label = "File"),
      FluidAttachmentSource.other(SCAN_SOURCE_ID, "Scansiona un documento", { currentOnScan() }, icon = Icons.Rounded.DocumentScanner),
    )
  }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)
    .testTag(PLUS_PANEL_TAG).then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)) {
    Spacer(Modifier.height(6.dp))
    MenuSectionLabelHeading("Allegati")
    FluidAttachmentPanel(
      recents = gallery,
      sources = sources,
      attached = attached,
      onAttach = onRemoteMedia,
      onRemove = onRemoveRemote,
      // La riga di sistema la conta la colonna intera, sotto le azioni.
      modifier = Modifier.fillMaxWidth().height(attachmentsHeight(gallery != null, sources.size))
        .consumeWindowInsets(WindowInsets.navigationBars),
      request = FluidMediaRequest(kinds = setOf(FluidMediaKind.Photo), limit = MAX_STRIP),
      maxAttachments = maxAttachments,
    )
    MenuSectionLabelHeading(WHAT_TO_DO_LABEL)
    Column(Modifier.fillMaxWidth().testTag(WHAT_TO_DO_TAG)) {
      ComposerActionKind.available.forEach { kind ->
        val on = kind == ComposerActionKind.WebSearch && model.webSearch
        MenuRow(
          icon = actionIcon(kind),
          label = kind.label,
          detail = actionDetail(kind),
          checked = on.takeIf { it },
          modifier = Modifier.testTag(whatToDoTag(kind)),
        ) { onAction(kind) }
      }
    }
    MenuDivider()
    MenuSectionLabelHeading("Conversazione")
    MenuRow(leading = { OptionMark(AriaGlyph.Tools) }, label = "Strumenti",
      detail = model.plugins.firstOrNull { it.id == model.plugin }?.label ?: "Scelta automatica",
      trailing = Icons.Rounded.ChevronRight) { onPage(PlusPage.Plugins) }
    if (!isNew) MenuRow(leading = { OptionMark(AriaGlyph.NewChat) }, label = "Nuova conversazione", onClick = onNewChat)
    MenuRow(leading = { OptionMark(AriaGlyph.Temporary) }, label = "Nuova chat temporanea",
      detail = "Senza cronologia né ricordi", onClick = onTemporary)
  }
}

/** L'id della fonte «Scansiona un documento» (il tag e' `FluidAttachmentPanelTags.source(SCAN_SOURCE_ID)`). */
internal const val SCAN_SOURCE_ID = "scanner"

/** Quante foto al piu' dalla striscia, come dal selettore delle foto. */
internal const val MAX_STRIP = 3

@Composable
private fun MenuSectionLabelHeading(title: String) {
  androidx.compose.foundation.layout.Box(Modifier.semantics { heading() }) { MenuSectionLabel(title) }
}

private fun actionIcon(kind: ComposerActionKind) = when (kind) {
  ComposerActionKind.WebSearch -> Icons.Rounded.TravelExplore
  // Le altre si accendono con le loro sottofasi, con l'icona loro.
  else -> Icons.Rounded.TravelExplore
}

private fun actionDetail(kind: ComposerActionKind): String? = when (kind) {
  ComposerActionKind.WebSearch -> "Aria cerca prima sul web e cita le fonti"
  else -> null
}

/**
 * L'altezza del gruppo degli allegati di `engine-media`: la striscia (se c'e') e le righe delle fonti, coi margini del
 * pannello. Con il testo grande le righe crescono; se non bastano, il gruppo scorre dentro di se'.
 */
@Composable
private fun attachmentsHeight(strip: Boolean, rows: Int): Dp {
  val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
  val row = SourceRowHeight * (1f + (scale - 1f) * 0.75f)
  val stripRoom = if (strip) FluidAttachmentPanelDefaults.RecentSize + 14.dp + 8.dp else 0.dp
  return 22.dp + stripRoom + row * rows + 12.dp
}

/** L'altezza di una riga delle fonti (`FluidListRow` di una riga, senza sottotitolo). */
private val SourceRowHeight = 52.dp
