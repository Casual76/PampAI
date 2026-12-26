package dev.pampa.pampai.feature.assistant.chat

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold

/**
 * Un testo o dei file di un'altra app, arrivati mentre qui c'era qualcosa da perdere: una domanda non inviata, scritta o ancora
 * dettata ([unsent]), una chat temporanea ([temporary]), o tutte e due.
 */
@Immutable
internal data class IncomingShare(val text: SharedText?, val files: List<Uri>, val unsent: Boolean, val temporary: Boolean) {
  val title: String get() = if (unsent) UNSENT_TITLE else TEMPORARY_TITLE

  /** Che cosa sparisce aprendo una chat nuova. */
  val loses: String get() = when {
    unsent && temporary -> LOSES_BOTH
    unsent -> LOSES_UNSENT
    else -> LOSES_TEMPORARY
  }

  /** Un altro arrivo mentre la persona sta ancora scegliendo: la scelta vale per tutti e due. */
  operator fun plus(other: IncomingShare): IncomingShare = IncomingShare(
    text = if (text != null && other.text != null) text + other.text else text ?: other.text,
    files = files + other.files, unsent = unsent || other.unsent, temporary = temporary || other.temporary,
  )

  companion object {
    const val UNSENT_TITLE = "Hai una domanda non inviata"
    const val TEMPORARY_TITLE = "Sei in una chat temporanea"
    const val ADD = "Aggiungi qui"
    const val ADD_DETAIL = "Va insieme a quello che c'è già. Non perdi niente."
    const val OPEN = "Apri una chat nuova"
    const val LOSES_UNSENT = "Quella domanda si perde."
    const val LOSES_TEMPORARY = "Questa chat sparisce."
    const val LOSES_BOTH = "Quella domanda si perde e questa chat temporanea sparisce."
    const val CANCEL = "Annulla"
  }
}

/** Dove mettere quello che arriva da un'altra app, se una chat nuova farebbe perdere qualcosa. Chiudendo, si scarta. */
@Composable
internal fun IncomingShareSheet(incoming: IncomingShare?, onAdd: (() -> Unit)?, onOpen: () -> Unit, onDismiss: () -> Unit) {
  // Mentre il foglio esce, le sue parole restano quelle di prima.
  var last by remember { mutableStateOf(incoming) }
  SideEffect { if (incoming != null) last = incoming }
  val shown = incoming ?: last ?: return
  FluidGlassModalPortal(
    visible = incoming != null,
    onDismissRequest = onDismiss,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = shown.title,
  ) {
    FluidSheetScaffold(
      title = shown.title,
      modifier = Modifier.testTag(INCOMING_SHARE_TAG),
      actions = { FluidButton(IncomingShare.CANCEL, onClick = onDismiss, style = FluidButtonStyle.Tinted, fillWidth = true) },
    ) {
      FluidListGroup(glass = true) {
        if (onAdd != null) {
          FluidListRow(title = IncomingShare.ADD, subtitle = IncomingShare.ADD_DETAIL, onClick = onAdd)
          FluidListDivider()
        }
        FluidListRow(title = if (onAdd == null) "Apri la chat" else IncomingShare.OPEN, subtitle = shown.loses, onClick = onOpen)
      }
    }
  }
}

internal const val INCOMING_SHARE_TAG = "chat-incoming-share"
