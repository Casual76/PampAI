package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import dev.pampa.pampai.feature.assistant.theme.AriaGlyph
import dev.pampa.pampai.feature.assistant.theme.OptionMark
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable

internal enum class PlusPage { Main, Plugins }

@Composable
internal fun PlusMenu(
  page: PlusPage,
  visible: Boolean,
  model: ComposerModel,
  isNew: Boolean,
  onPage: (PlusPage) -> Unit,
  onCamera: () -> Unit,
  onPhotos: () -> Unit,
  onFiles: () -> Unit,
  onNewChat: () -> Unit,
  onTemporary: () -> Unit,
  onPlugin: (String?) -> Unit,
  /** La prima voce: Tab dal «+» aperto arriva qui. Va su una voce che prende il fuoco, mai su un gruppo. */
  firstFocus: FocusRequester? = null,
) {
  // Indietro nel sottomenu torna alla prima pagina. Fuori dal pannello si chiude tutto.
  FluidBackHandler(enabled = visible && page == PlusPage.Plugins) { onPage(PlusPage.Main) }
  val section: @Composable (PlusPage) -> Unit = { current ->
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 10.dp)) {
      if (current == PlusPage.Main) {
        MenuSectionLabel("Allegati")
        AttachmentChoices(onCamera, onPhotos, onFiles, firstFocus)
        MenuDivider()
        MenuSectionLabel("Conversazione")
        MenuRow(leading = { OptionMark(AriaGlyph.Tools) }, label = "Strumenti",
          detail = model.plugins.firstOrNull { it.id == model.plugin }?.label ?: "Scelta automatica",
          trailing = Icons.Rounded.ChevronRight) { onPage(PlusPage.Plugins) }
        if (!isNew) MenuRow(leading = { OptionMark(AriaGlyph.NewChat) }, label = "Nuova conversazione", onClick = onNewChat)
        MenuRow(leading = { OptionMark(AriaGlyph.Temporary) }, label = "Nuova chat temporanea",
          detail = "Senza cronologia né ricordi", onClick = onTemporary)
      } else {
        MenuRow(Icons.AutoMirrored.Rounded.ArrowBack, "Indietro") { onPage(PlusPage.Main) }
        MenuDivider()
        MenuRow(leading = { OptionMark(AriaGlyph.Models) }, label = "Scelta automatica", detail = "Decide Aria in base alla domanda",
          checked = model.plugin == null) { onPlugin(null) }
        model.plugins.forEach { option ->
          MenuRow(leading = { OptionMark(AriaGlyph.Tools) }, label = option.label, detail = option.hint,
            checked = option.id == model.plugin) { onPlugin(option.id) }
        }
      }
    }
  }
  if (LocalFluidMotionPolicy.current.reducedMotion) {
    androidx.compose.runtime.key(page) { section(page) }
  } else {
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    AnimatedContent(
      targetState = page,
      contentAlignment = Alignment.BottomStart,
      transitionSpec = {
        val direction = if (targetState == PlusPage.Plugins) forward else -forward
        val enter = slideInHorizontally(FluidMotion.snappy()) { direction * it / 5 } + fadeIn(FluidMotion.crossFade())
        val leave = slideOutHorizontally(FluidMotion.snappy()) { -direction * it / 5 } + fadeOut(FluidMotion.fadeOut())
        (enter togetherWith leave).using(SizeTransform { _, _ -> FluidMotion.snappy() })
      },
      label = "Pagine del menu allegati",
    ) { section(it) }
  }
}

@Composable
private fun AttachmentChoices(camera: () -> Unit, photos: () -> Unit, files: () -> Unit, first: FocusRequester?) {
  val firstModifier = if (first != null) Modifier.focusRequester(first) else Modifier
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.16f) {
      Column {
        MenuRow(leading = { OptionMark(AriaGlyph.Camera) }, label = "Fotocamera", onClick = camera, modifier = firstModifier)
        MenuRow(leading = { OptionMark(AriaGlyph.Photos) }, label = "Foto", onClick = photos)
        MenuRow(leading = { OptionMark(AriaGlyph.Files) }, label = "File", onClick = files)
      }
    } else {
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        AttachmentChoice(AriaGlyph.Camera, "Fotocamera", camera, firstModifier)
        AttachmentChoice(AriaGlyph.Photos, "Foto", photos)
        AttachmentChoice(AriaGlyph.Files, "File", files)
      }
    }
  }
}

@Composable
private fun RowScope.AttachmentChoice(icon: AriaGlyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Column(
    modifier.weight(1f)
      .fluidPressable(onClick = onClick, role = Role.Button, grip = FluidPressGrip.YieldsToScroll)
      .padding(vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    OptionMark(icon, 54.dp, round = true)
    Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
  }
}
