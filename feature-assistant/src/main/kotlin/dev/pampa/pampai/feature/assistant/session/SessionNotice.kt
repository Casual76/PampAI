package dev.pampa.pampai.feature.assistant.session

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.pampa.pampai.core.assistant.chat.AriaFailures
import dev.pampa.pampai.feature.assistant.chat.AssistantTexts
import dev.pampa.pampai.feature.assistant.chat.OPEN_KEYS_LABEL

/**
 * La nota breve sopra la barra: lo schermo che manca, il ritaglio troppo piccolo, "Non ho sentito
 * niente". Un tocco sulle sue parole la manda via; quella che dice com'e' finito l'ascolto resta finche' vale.
 *
 * **Niente vetro.** E' una riga di due parole che compare e sparisce: una superficie rifrangente
 * qui costerebbe una cattura del fondale per ogni nota, e in mezzo alla pila ne farebbe una terza
 * dopo la card e la barra. Un colore opaco del tema basta, e si legge sopra qualunque app.
 *
 * Raccoglie anche gli epiloghi **senza domanda**: se Aria fallisce o viene fermata prima ancora di
 * avere una domanda (o non sente niente), non c'e' nessuno scambio da mostrare e la card non
 * esiste — quella riga finirebbe nel vuoto. Con una domanda, invece, la riga sta nella card,
 * attaccata a cio' che si era chiesto.
 *
 * @param notice la nota del controller; ha la precedenza sull'epilogo, perche' e' piu' recente.
 */
@Composable
internal fun SessionNotice(
  notice: String?,
  live: AssistantState?,
  onDismiss: () -> Unit,
  onOpenAssistSettings: () -> Unit,
  modifier: Modifier = Modifier,
  /** «Apri le chiavi», quando l'ascolto non parte perche' manca una chiave buona. */
  onOpenKeys: () -> Unit = {},
) {
  val text = notice ?: live?.noticeLine()
  val keys = notice == null && live is AssistantState.Failed && live.question == null && AriaFailures.classify(live).offersKeys
  // Il testo dell'uscita: mentre la riga si chiude ha ancora bisogno di qualcosa da disegnare.
  var shown by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(text) { if (text != null) shown = text }
  // F12.pampai.8a · Le dissolvenze sui token dell'engine (FluidMotion), non i valori di serie di Compose; col movimento
  // ridotto la riga compare e sparisce di colpo.
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedVisibility(
    visible = text != null,
    enter = if (reducedMotion) EnterTransition.None else fadeIn(FluidMotion.fadeIn()) + expandVertically(FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)),
    exit = if (reducedMotion) ExitTransition.None else fadeOut(FluidMotion.fadeOut()) + shrinkVertically(FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)),
    modifier = modifier.testTag(SessionNoticeTag),
  ) {
    val message = shown.orEmpty()
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 8.dp)
        .background(
          sessionVeil(MaterialTheme.colorScheme.surface.luminance() < 0.5f, opaque = currentFluidReduceTransparency() || LocalFluidSystemContrast.current >= FluidSystemContrast.High, strength = 0.92f),
          // 2.0.2 · Sta da sola sulla pagina, sopra il campo: angoli morbidi come i suoi vicini.
          ContinuousCornerShape(FluidRadius.Group),
        )
        // Il testo che si tocca e' gia' alto quanto un dito.
        .padding(horizontal = 16.dp, vertical = if (notice == null) 10.dp else 0.dp),
    ) {
      Column(Modifier.weight(1f)) {
        Text(
          text = message,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          // Si tocca solo il testo, e solo se toccarlo la manda via: i tasti della riga gli stanno accanto, non dentro.
          modifier = if (notice == null) Modifier else {
            Modifier.fluidPressable(onClick = onDismiss, role = Role.Button, haptic = null).fillMaxWidth().heightIn(min = 48.dp).wrapContentHeight().padding(vertical = 4.dp)
          },
        )
        if (keys) FluidPillAction(Icons.Rounded.Key, OPEN_KEYS_LABEL, onClick = onOpenKeys)
        // Sotto, non accanto: su un telefono stretto il tasto lasciava al testo una lettera per riga, o niente.
        if (message.contains(AssistSettingsHint)) {
          FluidButton(
            text = "Impostazioni assistente",
            onClick = onOpenAssistSettings,
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
      }
    }
  }
}

/** L'epilogo che non ha una card dove stare: nessuna domanda, nessuno scambio. */
private fun AssistantState.noticeLine(): String? = when (this) {
  AssistantState.HeardNothing -> AssistantTexts.statusLine(this)
  is AssistantState.Failed -> if (question == null) AssistantTexts.statusLine(this) else null
  is AssistantState.Cancelled -> if (question == null) AssistantTexts.statusLine(this) else null
  else -> null
}

/** Le note che parlano delle impostazioni dell'assistente si portano dietro il tasto per aprirle. */
private const val AssistSettingsHint = "impostazioni dell'assistente"

/** Il segno della nota, per le prove. */
internal const val SessionNoticeTag = "aria-session-notice"
