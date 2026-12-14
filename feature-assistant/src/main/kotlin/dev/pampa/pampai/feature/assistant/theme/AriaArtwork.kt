package dev.pampa.pampai.feature.assistant.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape

/** Disegni originali su griglia 24. La tinta identifica l'azione anche quando la si trova con Cerca. */
internal enum class AriaGlyph(val top: Long, val bottom: Long, val lines: String = "", val solid: String = "") {
  Models(0xFFAB64FF, 0xFF6621CE, "M17 3V9 M14 6H20 M18 15V21 M15 18H21",
    "M9 3C10 10 11 11 17 12C11 13 10 14 9 21C8 14 7 13 1 12C7 11 8 10 9 3Z"),
  Keys(0xFFFFAE29, 0xFFE56503, "M11 13L4 20M5.5 18.5L8 21 M8.5 15.5L11 18 M21 8.5C21 16 10 16 10 8.5C10 1 21 1 21 8.5Z",
    "M18 7C18 9 15 9 15 7C15 5 18 5 18 7Z"),
  Voice(0xFFFF5B8E, 0xFFE21B50, "M3 10V14 M7.5 6V18 M12 2.8V21.2 M16.5 7.5V16.5 M21 10V14"),
  Power(0xFF3DD275, 0xFF009551, "M12 2.8V11.5 M6.8 5.7C0.4 10 3.2 21 12 21C20.8 21 23.6 10 17.2 5.7"),
  Usage(0xFF49B6FF, 0xFF1559DD, "M3 19.5H21 M5 15V11 M12 15V4 M19 15V8"),
  Memories(0xFFFF75AD, 0xFFCD2E92, "M4 13C2 4 14 0 19 6C25 14 14 23 8 17C3 12 10 6 14 10C18 14 12 17 11 13 M4 17L4 20L7 20"),
  Profile(0xFF609BFF, 0xFF374EDB, "", "M12 3C18 3 18 12 12 12C6 12 6 3 12 3Z M3.7 19C4 12 20 12 20.3 19Q20.3 21 18 21H6Q3.7 21 3.7 19Z"),
  /** F12.pampai.20a · «La personalità di Aria»: un viso che sorride. */
  Personality(0xFFFF8A5C, 0xFFE0457B, "M12 3A9 9 0 1 1 11.99 3 M8 14.5Q12 18.5 16 14.5",
    "M9 8.6A1.4 1.4 0 1 1 8.99 8.6Z M15 8.6A1.4 1.4 0 1 1 14.99 8.6Z"),
  Reminder(0xFFFF8B43, 0xFFF13E25, "M9.6 19Q12 23 14.4 19 M12 2V4",
    "M4 15Q6 13 6 10C6 1 18 1 18 10Q18 13 20 15Q21 17 19 17H5Q3 17 4 15Z"),
  Actions(0xFFFFB532, 0xFFED6500, "", "M14 2Q16 1 15 4L13 10H20L10 22Q8 23 9 20L11 14H4Z"),
  Apps(0xFF29C8CF, 0xFF017FAC, "M4 4H10V10H4Z M14 4H20V10H14Z M4 14H10V20H4Z M17 14V20M14 17H20"),
  Appearance(0xFFA962FF, 0xFF5440C5, "M12 3A9 9 0 1 1 11.99 3", "M12 5A7 7 0 0 1 12 19Z"),
  Info(0xFF889BAE, 0xFF465973, "M9.5 10H12V18M9 18H15", "M14 5C14 7.7 10 7.7 10 5C10 2.3 14 2.3 14 5Z"),
  Tune(0xFFB05EFF, 0xFF7135D2, "M3 7H9M15 7H21M3 17H6M12 17H21M15 7A3 3 0 1 1 14.99 6.9M12 17A3 3 0 1 1 11.99 16.9"),
  Order(0xFF4095F8, 0xFF1455C7, "M7 3V21M3.3 7L7 3L10.7 7 M17 3V21 M13.3 17L17 21L20.7 17"),
  History(0xFF5EB3FF, 0xFF4753DB, "M3.8 8.4A9 9 0 1 1 3.5 15M3 4V9H8 M12 7V12L15.5 14"),
  Shield(0xFF4DC98D, 0xFF008163, "M12 2L20 5V11Q20 18 12 22Q4 18 4 11V5Z M8.5 11.8L11 14.3L15.8 9.5"),
  Tools(0xFF9C68FF, 0xFF6531D7, "M7 4V20 M17 4V20 M4 9H10 M14 15H20",
    "M10 9A3 3 0 1 1 9.99 8.9 M20 15A3 3 0 1 1 19.99 14.9"),
  NewChat(0xFF43ADFF, 0xFF185EE5, "M20 12V16Q20 20 16 20H8Q4 20 4 16V8Q4 4 8 4H12 M10 14L11 10L18.5 2.5L21.5 5.5L14 13Z"),
  Temporary(0xFF8499B3, 0xFF465575, "M6 4Q9 2 12 2.5 M16 3Q20 4.5 21 8 M21.5 12Q21 16 18 18 M14 19H9L4 22L5 17 M3 13Q1.5 9 3.5 7 M12 7V11L15 13"),
  Camera(0xFF64738B, 0xFF26334C),
  Photos(0xFF41B9FF, 0xFF2661E5),
  Files(0xFFFFBC44, 0xFFFB790D),
}

@Composable
internal fun OptionMark(glyph: AriaGlyph, size: Dp = 34.dp, round: Boolean = false) {
  val wash = remember(glyph) { Brush.verticalGradient(listOf(Color(glyph.top), Color(glyph.bottom))) }
  val line = remember(glyph) { glyph.lines.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
  val fill = remember(glyph) { glyph.solid.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
  Box(Modifier.size(size).testTag("aria-art-" + glyph.name)
    .background(wash, ContinuousCornerShape(size * if (round) .5f else .32f)), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(size * if (round) .69f else .76f)) {
      scale(this.size.width / 24f, pivot = Offset.Zero) {
        line?.let { drawPath(it, Color.White, style = Stroke(2.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        fill?.let { drawPath(it, Color.White) }
        when (glyph) {
          AriaGlyph.Camera -> {
            drawRoundRect(Color.White, Offset(1f, 5.7f), Size(22f, 15.4f), CornerRadius(4f))
            drawRoundRect(Color.White, Offset(7f, 3f), Size(10f, 6f), CornerRadius(2f))
            drawCircle(Color(0xFF1B273B), 6f, Offset(12f, 13f))
            drawCircle(Color(0xFF55C9FA), 4.6f, Offset(12f, 13f), style = Stroke(.8f))
            drawCircle(Color(0xFF526DDC), 2.7f, Offset(12f, 13f))
            drawCircle(Color.White, 1.15f, Offset(10.7f, 11.6f))
            drawCircle(Color(0xFFE47A15), 1.15f, Offset(19.6f, 8.8f))
          }
          AriaGlyph.Photos -> {
            drawCircle(Color(0xFFFFE675), 3.2f, Offset(16.6f, 6.6f))
            drawPath(androidx.compose.ui.graphics.Path().apply {
              moveTo(1f, 17f); lineTo(7f, 9.5f); quadraticTo(8f, 8.3f, 9f, 9.5f)
              lineTo(18f, 21f); lineTo(4f, 21f); quadraticTo(1f, 21f, 1f, 17f)
            }, Color.White)
            drawPath(androidx.compose.ui.graphics.Path().apply {
              moveTo(6f, 21f); lineTo(16f, 13f); quadraticTo(17.5f, 11.8f, 19f, 13f)
              lineTo(23f, 17f); quadraticTo(23f, 21f, 20f, 21f); close()
            }, Color(0xFF6CF0BB))
          }
          AriaGlyph.Files -> {
            drawRoundRect(Color(0xFFC55709), Offset(1f, 4f), Size(10.5f, 10f), CornerRadius(2.5f))
            drawRoundRect(Color(0xFFC55709), Offset(1f, 6.3f), Size(22f, 14f), CornerRadius(2.5f))
            drawRoundRect(Color(0xFFFFD79D), Offset(3f, 7.8f), Size(18f, 9f), CornerRadius(1.6f))
            drawRoundRect(Color.White, Offset(1f, 10f), Size(22f, 10.5f), CornerRadius(2.7f))
          }
          else -> Unit
        }
      }
    }
  }
}
