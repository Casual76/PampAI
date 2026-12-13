package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.content.Intent
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport
import java.io.File

/**
 * F12.pampai.6b2 (§ 2.4, D-1) · Il selettore di Android per il file della chat ([ChatShareFiles][dev.pampa.pampai.core.assistant.chat.ChatShareFiles]):
 * `FluidShareItem.file` col tipo `text/markdown`, l'oggetto e il titolo della chat; `FluidShareIntents.chooser` toglie le
 * attivita' di PampAI che ricevono condivisioni. Il file sta sotto `cacheDir/fluid-share/`, che il `FileProvider` di
 * condivisione dell'engine espone gia' (`${applicationId}.fluid.share`, non esportato): niente provider nuovo, niente
 * modifica al manifest. Chi riceve ha solo il permesso di lettura (`FLAG_GRANT_READ_URI_PERMISSION` col `ClipData`).
 */
internal object ChatShare {
  const val MIME = "text/markdown"
  const val CHOOSER_TITLE = "Condividi la chat"

  /**
   * Il selettore per [file]. [title] passa da `ChatMarkdownExport.title` (giro 1 di correzioni, rilievo 2): l'oggetto della
   * mail e l'anteprima del selettore non portano mai una chiave incollata nel titolo.
   */
  fun chooser(context: Context, file: File, title: String): Intent {
    val subject = ChatMarkdownExport.title(title)
    val item = FluidShareItem.file(context, file, mimeType = MIME, title = subject).copy(subject = subject)
    return FluidShareIntents.chooser(context, item, title = CHOOSER_TITLE)
  }
}
