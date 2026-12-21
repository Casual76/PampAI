package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.fluidToneColor
import dev.pampa.pampai.core.assistant.cards.SmartCard
import java.util.Locale

internal fun schoolGradeKindLabel(kind: String?): String? = when (kind) {
  "written" -> "Scritto"
  "oral" -> "Orale"
  "practical" -> "Pratico"
  "other" -> "Altro"
  else -> null
}

internal fun schoolAgendaKindLabel(kind: String): String = when (kind) {
  "homework" -> "Compito"
  "test" -> "Verifica"
  "event" -> "Evento"
  "other" -> "Altro"
  else -> kind
}

internal fun schoolAgendaKindTone(kind: String): FluidTone = when (kind) {
  "homework" -> FluidTone.Primary
  "test" -> FluidTone.Danger
  "event" -> FluidTone.Info
  else -> FluidTone.Neutral
}

// ── 9. school/grade ────────────────────────────────────────────────────────────

@Composable
internal fun SchoolGradeCardBody(
  card: SmartCard.SchoolGrade,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val numeric = card.numericValue
  val gradeTone = when {
    numeric == null -> FluidTone.Primary
    numeric >= 6.0 -> FluidTone.Success
    else -> FluidTone.Danger
  }
  val toneColor = fluidToneColor(gradeTone)
  val valueStyle = if (compact) FluidTextStyles.numeric else FluidTextStyles.largeNumeric

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    val gradeBadge: @Composable () -> Unit = {
      Box(
        modifier = Modifier
          .background(toneColor.container, ContinuousCornerShape(FluidRadius.Control))
          .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(card.valueLabel, style = valueStyle, color = toneColor.onContainer, maxLines = 1)
      }
    }

    if (largeType) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        gradeBadge()
        Text(card.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        gradeBadge()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            card.subject,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    val kindLabel = schoolGradeKindLabel(card.kind)
    if (kindLabel != null || card.countsInAverage == false) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        kindLabel?.let { FluidStatusBadge(it, tone = FluidTone.Neutral) }
        if (card.countsInAverage == false) {
          FluidStatusBadge("Non fa media", tone = FluidTone.Warning)
        }
      }
    }

    card.description?.let { desc ->
      Text(
        desc,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (compact) 2 else Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

// ── 10. school/average ─────────────────────────────────────────────────────────

@Composable
internal fun SchoolAverageCardBody(
  card: SmartCard.SchoolAverage,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val avgTone = if (card.average >= 6.0) FluidTone.Success else FluidTone.Danger
  val avgFormatted = String.format(Locale.ITALIAN, "%.2f", card.average)
  val countLabel = card.gradesCount?.let { if (it == 1) "1 voto" else "$it voti" }
  val detail = listOfNotNull(card.period, countLabel).joinToString(" · ").takeIf { it.isNotBlank() }

  if (!compact) {
    FluidMetricTile(
      label = card.subject,
      value = avgFormatted,
      detail = detail,
      tone = avgTone,
      glass = false,
      modifier = modifier.fillMaxWidth(),
      locale = Locale.ITALIAN,
    )
  } else {
    val toneColor = fluidToneColor(avgTone)
    if (largeType) {
      Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(card.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(avgFormatted, style = FluidTextStyles.largeNumeric, color = toneColor.onContainer)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      }
    } else {
      Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(card.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
          detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Box(
          modifier = Modifier
            .background(toneColor.container, ContinuousCornerShape(FluidRadius.Control))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Text(avgFormatted, style = FluidTextStyles.numeric, color = toneColor.onContainer, maxLines = 1)
        }
      }
    }
  }
}

// ── 11. school/agenda ──────────────────────────────────────────────────────────

@Composable
internal fun SchoolAgendaCardBody(
  card: SmartCard.SchoolAgenda,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val limit = if (compact) 3 else card.items.size
  val shown = card.items.take(limit)
  val hidden = (card.items.size - shown.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text("Agenda scolastica", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Column {
      shown.forEachIndexed { index, item ->
        if (index > 0) SmartCardDivider()
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            FluidStatusBadge(schoolAgendaKindLabel(item.kind), tone = schoolAgendaKindTone(item.kind))
            item.subject?.let { subject ->
              Text(
                subject,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterVertically),
              )
            }
            item.time?.let { time ->
              Text(
                time,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
              )
            }
          }
          Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (compact) 2 else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (hidden > 0) {
      Text(
        if (hidden == 1) "+1 altra voce" else "+$hidden altre voci",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 12. school/timetable ───────────────────────────────────────────────────────

@Composable
internal fun SchoolTimetableCardBody(
  card: SmartCard.SchoolTimetable,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val limit = if (compact) 3 else card.lessons.size
  val shown = card.lessons.take(limit)
  val hidden = (card.lessons.size - shown.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text("Orario", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Column {
      shown.forEachIndexed { index, lesson ->
        if (index > 0) SmartCardDivider()
        val meta = listOfNotNull(
          lesson.teacher,
          lesson.room?.let { "Aula $it" },
        ).joinToString(" · ")

        if (largeType) {
          Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(lesson.time, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.primary)
              lesson.hour?.let { Text("${it}ª ora", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(lesson.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            if (meta.isNotBlank()) {
              Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (lesson.planned == true) {
              FluidStatusBadge("Prevista", tone = FluidTone.Neutral)
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Column(horizontalAlignment = Alignment.Start) {
              Text(lesson.time, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.primary, maxLines = 1)
              lesson.hour?.let { Text("${it}ª ora", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(lesson.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
              if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
            if (lesson.planned == true) {
              FluidStatusBadge("Prevista", tone = FluidTone.Neutral)
            }
          }
        }
      }
    }

    if (hidden > 0) {
      Text(
        if (hidden == 1) "+1 altra lezione" else "+$hidden altre lezioni",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 13. school/notice ──────────────────────────────────────────────────────────

@Composable
internal fun SchoolNoticeCardBody(
  card: SmartCard.SchoolNotice,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    if (card.read != null || card.hasAttachment == true) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        when (card.read) {
          false -> FluidStatusBadge("Da leggere", tone = FluidTone.Warning)
          true -> FluidStatusBadge("Letta", tone = FluidTone.Success)
          null -> Unit
        }
        if (card.hasAttachment == true) {
          FluidStatusBadge("Allegato", tone = FluidTone.Info)
        }
      }
    }

    Text(
      card.title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = if (compact) 2 else Int.MAX_VALUE,
      overflow = TextOverflow.Ellipsis,
    )

    val meta = listOfNotNull(card.sender, formatItalianDate(card.date)).joinToString(" · ")
    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
