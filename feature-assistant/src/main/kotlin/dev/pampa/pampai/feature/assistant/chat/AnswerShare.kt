package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ai.keys.AiCredentialText
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet

/** «Questa risposta»: il suo testo e le sue fonti, e nient'altro. */
internal object AnswerShare {

  /**
   * Il testo da mandare, o null se non ce n'e' uno (la risposta arriva ancora, non e' riuscita, e' vuota). Senza segni
   * Markdown, come «Copia come testo semplice», e senza chiavi incollate per sbaglio, come il file della chat. Mai la
   * domanda, i passaggi o le ricevute.
   */
  fun text(message: Message, sources: AnswerSourceSet): String? {
    if (message.status != MessageStatus.DONE && message.status != MessageStatus.CANCELLED) return null
    val body = AriaPlainText.of(message.text).trim()
    if (body.isEmpty()) return null
    val list = sourceLines(sources)
    val whole = if (list.isEmpty()) body else body + "\n\nFonti:\n" + list.joinToString("\n")
    return AiCredentialText.scrub(whole, ChatMarkdownExport.SCRUBBED).replace(WORD_JOINER, "")
  }

  /** Le pagine col loro indirizzo; di un rinvio di Google solo il sito. Delle app solo il nome: i loro indirizzi sono privati. */
  private fun sourceLines(sources: AnswerSourceSet): List<String> =
    (sources.web.map { if (it.isGroundingRedirect) named(it.title, it.domain) else "${oneLine(it.title)}: ${it.url}" } +
      sources.apps.map { oneLine(it.appLabel) }).filter { it.isNotBlank() }.distinct()

  private fun named(title: String, domain: String): String = oneLine(title).let { if (it.equals(domain, ignoreCase = true)) it else "$it ($domain)" }

  private fun oneLine(text: String): String = text.replace(Regex("\\s+"), " ").trim()

  /** Il segno invisibile con cui la chat tiene unite certe parole. */
  private const val WORD_JOINER = "\u2060"

  /** Apre il selettore di Android col testo; falso se non si apre. */
  fun send(context: Context, text: String): Boolean = runCatching {
    context.startActivity(FluidShareIntents.chooser(context, FluidShareItem.text(text, title = CHOOSER_TITLE), title = CHOOSER_TITLE))
  }.isSuccess

  const val TITLE = "Che cosa vuoi condividere?"
  const val ANSWER = "Questa risposta"
  const val ANSWER_DETAIL = "Solo il testo."
  const val ANSWER_DETAIL_SOURCES = "Il testo, con le fonti."
  const val ANSWER_NONE = "Qui non c'è un testo da condividere."
  const val CHAT = "Tutta la chat"
  const val CHAT_DETAIL = "Un file con le domande e le risposte."
  const val CANCEL = "Annulla"
  const val CHOOSER_TITLE = "Condividi la risposta"
  const val NOT_SENT = "Non sono riuscita ad aprire la condivisione."
}

/** La domanda di «Condividi» sotto una risposta. [canShareAnswer] falso: «Questa risposta» resta, spenta, e dice perche'. */
@Composable
internal fun ShareChoiceSheet(
  visible: Boolean,
  canShareAnswer: Boolean,
  hasSources: Boolean,
  onAnswer: () -> Unit,
  onChat: () -> Unit,
  onDismiss: () -> Unit,
) {
  FluidGlassModalPortal(
    visible = visible,
    onDismissRequest = onDismiss,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = AnswerShare.TITLE,
  ) {
    FluidSheetScaffold(
      title = AnswerShare.TITLE,
      modifier = Modifier.testTag(SHARE_CHOICE_TAG),
      actions = { FluidButton(AnswerShare.CANCEL, onClick = onDismiss, style = FluidButtonStyle.Tinted, fillWidth = true) },
    ) {
      FluidListGroup(glass = true) {
        FluidListRow(
          title = AnswerShare.ANSWER,
          subtitle = when {
            !canShareAnswer -> AnswerShare.ANSWER_NONE
            hasSources -> AnswerShare.ANSWER_DETAIL_SOURCES
            else -> AnswerShare.ANSWER_DETAIL
          },
          onClick = onAnswer.takeIf { canShareAnswer },
          disclosure = canShareAnswer,
        )
        FluidListDivider()
        FluidListRow(title = AnswerShare.CHAT, subtitle = AnswerShare.CHAT_DETAIL, onClick = onChat)
      }
    }
  }
}

internal const val SHARE_CHOICE_TAG = "chat-share-choice"
