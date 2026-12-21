package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidFileChip
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.fluidFileGlyph
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FormatListBulleted
import dev.antigravity.fluidengine.ui.fluid.icons.Image
import dev.antigravity.fluidengine.ui.fluid.icons.LocationOn
import dev.antigravity.fluidengine.ui.fluid.icons.MusicNote
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsActive
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.SystemUpdateAlt
import dev.antigravity.fluidengine.ui.fluid.icons.VideoFile
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.antigravity.fluidengine.ui.theme.fluidToneColor
import dev.antigravity.fluidengine.ui.theme.fluidToneColors
import dev.pampa.pampai.core.assistant.cards.SmartCard
import java.util.Locale
import kotlin.math.roundToInt

// ── 14. bus/departures ─────────────────────────────────────────────────────────

@Composable
internal fun BusDeparturesCardBody(
  card: SmartCard.BusDepartures,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tones = fluidToneColors()
  val limit = if (compact) 3 else card.departures.size
  val shown = card.departures.take(limit)
  val hidden = (card.departures.size - shown.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      FluidToneTile(tone = FluidTone.Info, size = if (compact) 30.dp else 34.dp) {
        FluidIcon(FluidIcons.LocationOn, contentDescription = null)
      }
      Text(
        card.stopName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Column {
      shown.forEachIndexed { index, dep ->
        if (index > 0) SmartCardDivider()
        val lineColor = remember(dep.lineColor) { parseHexColor(dep.lineColor) }
        val minutesLabel = if (dep.minutes == 0) "Adesso" else "${dep.minutes} min"
        val isLive = dep.source == "live"
        val delay = dep.delayMinutes
        val delayLabel = when {
          delay == null -> null
          delay > 0 -> "+$delay min ritardo"
          delay < 0 -> "${-delay} min anticipo"
          else -> "In orario"
        }
        val delayColor = when {
          delay != null && delay > 0 -> tones.warning.onContainer
          delay != null && delay < 0 -> tones.info.onContainer
          else -> tones.success.onContainer
        }
        val sourceLabel = when (dep.source) {
          "estimated" -> "Stimato"
          "scheduled" -> "Programmato"
          else -> null
        }

        val lineBadge: @Composable () -> Unit = {
          if (lineColor != null) {
            FluidStatusBadge(label = dep.line, color = lineColor)
          } else {
            FluidStatusBadge(label = dep.line, tone = FluidTone.Primary)
          }
        }

        val etaBlock: @Composable () -> Unit = {
          Column(horizontalAlignment = if (largeType) Alignment.Start else Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (isLive) {
                FluidLiveDot(color = tones.success.color, contentDescription = "In tempo reale")
              }
              Text(
                minutesLabel,
                style = FluidTextStyles.numeric,
                color = if (dep.minutes == 0 || isLive) tones.success.onContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
              )
            }
            delayLabel?.let {
              Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = delayColor, maxLines = 1)
            }
          }
        }

        if (largeType) {
          Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              lineBadge()
              Text(dep.destination, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            }
            sourceLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            etaBlock()
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            lineBadge()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                dep.destination,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
              )
              sourceLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            etaBlock()
          }
        }
      }
    }

    if (hidden > 0) {
      Text(
        if (hidden == 1) "+1 altro passaggio" else "+$hidden altri passaggi",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 15. calendar/event ─────────────────────────────────────────────────────────

@Composable
internal fun CalendarEventCardBody(
  card: SmartCard.CalendarEvent,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val endDate = card.endDate
  val datePart = if (endDate != null && endDate != card.date) {
    "${formatItalianDate(card.date)} – ${formatItalianDate(endDate)}"
  } else {
    formatItalianDate(card.date)
  }
  val startTime = card.time
  val endTime = card.endTime
  val timePart = when {
    startTime != null && endTime != null -> "$startTime–$endTime"
    startTime != null -> startTime
    else -> "Tutto il giorno"
  }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = FluidTone.Primary, size = if (compact) 32.dp else 38.dp) {
        FluidIcon(FluidIcons.Event, contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          card.title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = if (compact) 2 else Int.MAX_VALUE,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          "$datePart · $timePart",
          style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    card.place?.let { place ->
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FluidIcon(FluidIcons.LocationOn, contentDescription = null, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
          place,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = if (compact) 1 else 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

// ── 16. calendar/day ───────────────────────────────────────────────────────────

@Composable
internal fun CalendarDayCardBody(
  card: SmartCard.CalendarDay,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val limit = if (compact) 3 else card.events.size
  val shown = card.events.take(limit)
  val hidden = (card.events.size - shown.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        formatItalianDate(card.date),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.align(Alignment.CenterVertically),
      )
      if (card.events.isNotEmpty()) {
        FluidStatusBadge(
          label = if (card.events.size == 1) "1 impegno" else "${card.events.size} impegni",
          tone = FluidTone.Primary,
        )
      }
    }

    if (card.events.isEmpty()) {
      Text("Nessun impegno", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
      Column {
        shown.forEachIndexed { index, event ->
          if (index > 0) SmartCardDivider()
          val eventTime = event.time
          val eventEndTime = event.endTime
          val timeText = when {
            eventTime != null && eventEndTime != null -> "$eventTime–$eventEndTime"
            eventTime != null -> eventTime
            else -> "Tutto il giorno"
          }
          if (largeType) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(timeText, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.primary)
              Text(event.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
              event.place?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(timeText, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.primary, maxLines = 1)
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(event.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                event.place?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
              }
            }
          }
        }
      }
    }

    if (hidden > 0) {
      Text(
        if (hidden == 1) "+1 altro impegno" else "+$hidden altri impegni",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 17. clock/alarm ────────────────────────────────────────────────────────────

@Composable
internal fun ClockAlarmCardBody(
  card: SmartCard.ClockAlarm,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val timeStyle = if (compact) MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum") else FluidTextStyles.largeNumeric

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    if (largeType) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidToneTile(tone = FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
            FluidIcon(FluidIcons.NotificationsActive, contentDescription = null)
          }
          Text(card.time, style = timeStyle, color = MaterialTheme.colorScheme.onSurface)
        }
        card.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface) }
        Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    } else {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidToneTile(tone = FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
          FluidIcon(FluidIcons.NotificationsActive, contentDescription = null)
        }
        Text(card.time, style = timeStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          card.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis) }
          Text(formatItalianDate(card.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    if (card.repeatDays.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        card.repeatDays.forEach { day ->
          FluidStatusBadge(formatWeekdayShort(day), tone = FluidTone.Neutral)
        }
      }
    }
  }
}

// ── 18. clock/timer ────────────────────────────────────────────────────────────

@Composable
internal fun ClockTimerCardBody(
  card: SmartCard.ClockTimer,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val durationText = remember(card.durationSeconds) { formatDurationSeconds(card.durationSeconds) }
  val endTimeText = remember(card.endsAtMillis, card.durationSeconds) {
    card.endsAtMillis?.let { formatTimerEndTime(it, includeSeconds = card.durationSeconds % 60 != 0) }
  }
  val durationStyle = if (compact) MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum") else FluidTextStyles.largeNumeric

  // Nessun loop infinito o ticker: durata e orario di fine sono deterministici e leggibili.
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    if (largeType) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FluidToneTile(tone = FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
          FluidIcon(FluidIcons.Schedule, contentDescription = null)
        }
        Text(durationText, style = durationStyle, color = MaterialTheme.colorScheme.onSurface)
        card.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      }
    } else {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidToneTile(tone = FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
          FluidIcon(FluidIcons.Schedule, contentDescription = null)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(durationText, style = durationStyle, color = MaterialTheme.colorScheme.onSurface)
          card.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
      }
    }

    endTimeText?.let { end ->
      FluidStatusBadge("Fine alle $end", tone = FluidTone.Info)
    }
  }
}

// ── 19. music/track ────────────────────────────────────────────────────────────

@Composable
internal fun MusicTrackCardBody(
  card: SmartCard.MusicTrack,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val artSize = if (compact) 44.dp else 56.dp
  val artistsText = card.artists.joinToString(", ")
  val meta = listOfNotNull(card.album, card.durationMs?.let(::formatDurationMs)).joinToString(" · ")

  val artwork: @Composable () -> Unit = {
    if (card.artworkUrl != null) {
      AsyncImage(
        model = card.artworkUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .size(artSize)
          .clip(ContinuousCornerShape(FluidRadius.Control))
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      )
    } else {
      FluidToneTile(tone = FluidTone.Primary, size = artSize) {
        FluidIcon(FluidIcons.MusicNote, contentDescription = null)
      }
    }
  }

  val details: @Composable () -> Unit = {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        card.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = if (compact) 1 else 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        artistsText,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (meta.isNotBlank()) {
        Text(
          meta,
          style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }

  if (largeType) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
      artwork()
      details()
    }
  } else {
    Row(
      modifier = modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      artwork()
      Column(Modifier.weight(1f)) { details() }
    }
  }
}

// ── 20. music/queue ────────────────────────────────────────────────────────────

@Composable
internal fun MusicQueueCardBody(
  card: SmartCard.MusicQueue,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val limit = if (compact) 2 else card.next.size
  val shownNext = card.next.take(limit)
  val hidden = (card.next.size - shownNext.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FluidStatusBadge("In riproduzione", tone = FluidTone.Primary)
    MusicTrackCardBody(card.nowPlaying, compact = compact)

    if (shownNext.isNotEmpty()) {
      SmartCardDivider()
      Text(
        "In coda",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shownNext.forEachIndexed { index, track ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              "${index + 1}",
              style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
              Text(
                track.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                track.artists.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
      if (hidden > 0) {
        Text(
          if (hidden == 1) "+1 brano in coda" else "+$hidden brani in coda",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

// ── 21. music/playlist ─────────────────────────────────────────────────────────

@Composable
internal fun MusicPlaylistCardBody(
  card: SmartCard.MusicPlaylist,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val countLabel = if (card.trackCount == 1) "1 brano" else "${card.trackCount} brani"
  val meta = listOfNotNull(countLabel, card.owner?.let { "di $it" }).joinToString(" · ")

  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    FluidToneTile(tone = FluidTone.Primary, size = if (compact) 36.dp else 44.dp) {
      FluidIcon(FluidIcons.FormatListBulleted, contentDescription = null)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        card.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = if (compact) 1 else 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

// ── 22. places/place ───────────────────────────────────────────────────────────

@Composable
internal fun PlaceCardBody(
  card: SmartCard.PlaceCard,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  // Mai mostrare o esporre a TalkBack le coordinate grezze (lat/lon).
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    FluidToneTile(tone = FluidTone.Info, size = if (compact) 34.dp else 40.dp) {
      FluidIcon(FluidIcons.LocationOn, contentDescription = null)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        card.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      card.region?.let { region ->
        Text(region, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

// ── 23. file/converted ─────────────────────────────────────────────────────────

@Composable
internal fun FileConvertedCardBody(
  card: SmartCard.FileConverted,
  compact: Boolean,
  onOpen: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val formatUpper = card.format.uppercase(Locale.ITALIAN)
  val statusText = listOfNotNull(
    "Formato $formatUpper",
    card.operationId?.let { "Operazione $it" },
  ).joinToString(" · ")

  if (compact && onOpen != null) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      FluidFileChip(name = card.name, onClick = onOpen)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FluidStatusBadge(formatUpper, tone = FluidTone.Primary)
        card.sizeBytes?.let { FluidStatusBadge(formatByteSize(it), tone = FluidTone.Neutral) }
        card.operationId?.let { FluidStatusBadge(it, tone = FluidTone.Neutral) }
      }
    }
  } else if (onOpen != null) {
    FluidFileTile(
      name = card.name,
      onClick = onOpen,
      sizeBytes = card.sizeBytes,
      status = FluidFileStatus.Ready,
      locale = Locale.ITALIAN,
      contentPadding = PaddingValues(0.dp),
      statusText = statusText,
      modifier = modifier.fillMaxWidth(),
    )
  } else {
    val kind = remember(card.name) { FluidFileKind.from(null, card.name) }
    val sizeText = remember(card.sizeBytes) { card.sizeBytes?.let(::formatByteSize) }
    val meta = listOfNotNull(formatUpper, sizeText, card.operationId?.let { "Operazione $it" }).joinToString(" · ")
    Row(
      modifier = modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      FluidToneTile(tone = if (kind == FluidFileKind.Executable) FluidTone.Warning else FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(fluidFileGlyph(kind, card.name), contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(card.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

// ── 24. store/app ──────────────────────────────────────────────────────────────

@Composable
internal fun StoreAppCardBody(
  card: SmartCard.StoreApp,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val statusTone = when (card.status) {
    "installed" -> FluidTone.Success
    "update_available" -> FluidTone.Primary
    "downloading", "installing" -> FluidTone.Info
    "failed" -> FluidTone.Danger
    else -> FluidTone.Neutral
  }
  val statusLabel = when (card.status) {
    "installed" -> "Installata"
    "update_available" -> "Aggiornamento disponibile"
    "downloading" -> "Download in corso"
    "installing" -> "Installazione in corso"
    "failed" -> "Errore"
    "not_installed" -> "Non installata"
    else -> null
  }
  val channelLabel = when (card.channel) {
    "stable" -> "Stabile"
    "beta" -> "Beta"
    else -> null
  }
  val statusGlyph = when (card.status) {
    "installed" -> FluidIcons.CheckCircle
    "update_available" -> FluidIcons.SystemUpdateAlt
    "downloading", "installing" -> FluidIcons.Download
    "failed" -> FluidIcons.Error
    else -> FluidIcons.Apps
  }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = statusTone, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(statusGlyph, contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(card.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("v${card.version}", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    if (statusLabel != null || channelLabel != null) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        statusLabel?.let { FluidStatusBadge(it, tone = statusTone) }
        channelLabel?.let { FluidStatusBadge(it, tone = if (card.channel == "beta") FluidTone.Warning else FluidTone.Neutral) }
      }
    }

    card.state?.let { stateText ->
      Text(
        stateText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (compact) 2 else Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
      )
    }

    card.progress?.let { pct ->
      val fraction = (pct / 100.0).toFloat().coerceIn(0f, 1f)
      val barColor = when (statusTone) {
        FluidTone.Success, FluidTone.Danger, FluidTone.Warning -> fluidToneColor(statusTone).color
        else -> MaterialTheme.colorScheme.primary
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FluidProgressBar(progress = { fraction }, color = barColor, modifier = Modifier.weight(1f))
        Text(
          "${pct.roundToInt()}%",
          style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
    }
  }
}

// ── 25. gallery/media ──────────────────────────────────────────────────────────

@Composable
internal fun GalleryMediaCardBody(
  card: SmartCard.GalleryMedia,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val isVideo = card.kind == "video"
  val kindLabel = if (isVideo) "Video" else "Foto"
  val resolution = if (card.width != null && card.height != null) "${card.width}×${card.height}" else null
  val dangerColor = fluidToneColor(FluidTone.Danger).color

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = FluidTone.Primary, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(if (isVideo) FluidIcons.VideoFile else FluidIcons.Image, contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          card.name,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = if (compact) 1 else 2,
          overflow = TextOverflow.Ellipsis,
        )
        card.takenAt?.let { taken ->
          Text(formatIsoTimestamp(taken, includeYear = true), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (card.favorite == true) {
        FluidIcon(FluidIcons.Filled.Favorite, contentDescription = "Preferito", size = 18.dp, tint = dangerColor)
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FluidStatusBadge(kindLabel, tone = FluidTone.Primary)
      resolution?.let { FluidStatusBadge(it, tone = FluidTone.Neutral) }
      card.durationMs?.let { FluidStatusBadge(formatDurationMs(it), tone = FluidTone.Neutral) }
      card.sizeBytes?.let { FluidStatusBadge(formatByteSize(it), tone = FluidTone.Neutral) }
    }

    val extra = listOfNotNull(
      card.place,
      card.album?.let { "Album: $it" },
    ).joinToString(" · ")
    if (extra.isNotBlank()) {
      Text(
        extra,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (compact) 1 else 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
