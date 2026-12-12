package dev.pampa.pampai.feature.assistant.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.pampa.pampai.core.assistant.settings.SttMode
import dev.pampa.pampai.core.assistant.settings.TtsEngine

@Composable
internal fun DictationPreference(mode: SttMode, onChange: (SttMode) -> Unit) {
  VoiceChoice(
    title = "Dettatura",
    current = mode,
    choices = SttMode.entries,
    label = { it.label() },
    description = {
      when (it) {
        SttMode.DUAL -> "Vedi le parole mentre parli. Alla fine Whisper rielabora l’audio online, se disponibile."
        SttMode.WHISPER -> "Trascrive online quando finisci di parlare. Senza chiave subentra Android, se disponibile."
        SttMode.SYSTEM -> "Usa Android, anche senza chiave. Se manca il riconoscimento vocale, Aria prova a trascrivere online."
      }
    },
    onChange = onChange,
  )
}

@Composable
internal fun ReadingVoicePreference(engine: TtsEngine, onChange: (TtsEngine) -> Unit) {
  VoiceChoice(
    title = "Voce di lettura",
    current = engine,
    choices = TtsEngine.entries,
    label = { it.label() },
    description = {
      when (it) {
        TtsEngine.SYSTEM -> "Usa la voce configurata in Android."
        TtsEngine.GEMINI -> "Gemini legge il testo online, anche in italiano. Se non risponde, legge il telefono."
        TtsEngine.GROQ_EN -> "Groq legge online solo in inglese. In italiano o se il servizio non risponde, legge il telefono."
      }
    },
    onChange = onChange,
  )
}

/** Le alternative si aprono sotto la riga. Anche con testo grande il nome resta intero. */
@Composable
private fun <T> VoiceChoice(
  title: String,
  current: T,
  choices: List<T>,
  label: (T) -> String,
  description: (T) -> String,
  onChange: (T) -> Unit,
) {
  var open by rememberSaveable { mutableStateOf(false) }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  FluidListRow(
    title = title,
    subtitle = if (open) "" else label(current),
    onClick = { open = !open },
    disclosure = false,
    modifier = Modifier.semantics { stateDescription = if (open) "Opzioni visibili" else "Opzioni nascoste" },
    badge = { Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null) },
  )
  AnimatedVisibility(
    visible = open,
    enter = if (reduced) EnterTransition.None else expandVertically(FluidMotion.intSize(), expandFrom = Alignment.Top),
    exit = if (reduced) ExitTransition.None else shrinkVertically(FluidMotion.intSize(), shrinkTowards = Alignment.Top),
  ) {
    Column(Modifier.selectableGroup()) {
      choices.forEach { choice ->
        FluidListDivider()
        FluidChoiceRow(
          title = label(choice),
          subtitle = description(choice),
          selected = choice == current,
          onSelect = {
            open = false
            if (choice != current) onChange(choice)
          },
        )
      }
    }
  }
}
