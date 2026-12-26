package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.antigravity.fluidengine.ui.theme.fluidToneColor
import dev.antigravity.fluidengine.ui.theme.fluidToneColors
import dev.pampa.pampai.core.assistant.cards.SmartCard
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

/** Un intervallo campionato di [SmartCard.WeatherNowcast] per mantenere leggibile [FluidBarChart] fino a 180 campioni. */
internal data class NowcastBucket(
  val label: String,
  val rainMmH: Double,
)

private val NOWCAST_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)

/**
 * Riduce fino a 180 campioni di pioggia in al piu' [maxBuckets] barre, conservando il **picco** di ciascun intervallo
 * cosi' un rovescio intenso non viene mai smussato via.
 */
internal fun bucketNowcast(
  from: String,
  stepMinutes: Int,
  rainMmH: List<Double>,
  maxBuckets: Int,
): List<NowcastBucket> {
  if (rainMmH.isEmpty() || maxBuckets <= 0) return emptyList()
  val start = runCatching { LocalTime.parse(from) }.getOrNull()
  fun labelAt(index: Int): String =
    start?.plusMinutes(index.toLong() * stepMinutes.toLong())?.format(NOWCAST_TIME_FORMAT) ?: "+${index * stepMinutes}m"

  if (rainMmH.size <= maxBuckets) {
    return rainMmH.mapIndexed { index, value -> NowcastBucket(labelAt(index), value) }
  }
  val bucketSize = ceil(rainMmH.size.toDouble() / maxBuckets.toDouble()).toInt().coerceAtLeast(1)
  val out = ArrayList<NowcastBucket>(maxBuckets)
  var i = 0
  while (i < rainMmH.size && out.size < maxBuckets) {
    val end = if (out.size == maxBuckets - 1) rainMmH.size else minOf(i + bucketSize, rainMmH.size)
    var peak = 0.0
    for (j in i until end) {
      if (rainMmH[j] > peak) peak = rainMmH[j]
    }
    out += NowcastBucket(labelAt(i), peak)
    i = end
  }
  return out
}

internal fun weatherAlertSeverityLabel(severity: String): String = when (severity) {
  "minor" -> "Lieve"
  "moderate" -> "Moderata"
  "severe" -> "Grave"
  "extreme" -> "Estrema"
  else -> severity
}

internal fun weatherAlertTone(severity: String): FluidTone = when (severity) {
  "minor" -> FluidTone.Info
  "moderate" -> FluidTone.Warning
  "severe", "extreme" -> FluidTone.Danger
  else -> FluidTone.Warning
}

// ── 1. weather/now ─────────────────────────────────────────────────────────────

@Composable
internal fun WeatherNowCardBody(
  card: SmartCard.WeatherNow,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tone = weatherConditionTone(card.conditionCode)
  val tempText = formatTemperature(card.temperatureC)
  val tempStyle = if (compact) MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum") else FluidTextStyles.largeNumeric

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
    if (largeType) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FluidToneTile(tone = tone, size = if (compact) 34.dp else 40.dp) {
          FluidIcon(weatherConditionIcon(card.conditionCode), contentDescription = null)
        }
        Column(Modifier.weight(1f)) {
          Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
          Text(card.condition, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Text(tempText, style = tempStyle, color = MaterialTheme.colorScheme.onSurface)
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        FluidToneTile(tone = tone, size = if (compact) 36.dp else 44.dp) {
          FluidIcon(weatherConditionIcon(card.conditionCode), contentDescription = null)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            card.place,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            card.condition,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(tempText, style = tempStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FluidStatusBadge("Aggiornato ${card.observedAt}", tone = FluidTone.Neutral)
      card.feelsLikeC?.let { feels ->
        FluidStatusBadge("Percepita ${formatTemperature(feels)}", tone = FluidTone.Neutral)
      }
      card.rainProbability?.let { rain ->
        FluidStatusBadge("Pioggia $rain%", tone = if (rain >= 50) FluidTone.Info else FluidTone.Neutral)
      }
    }
  }
}

// ── 2. weather/day ─────────────────────────────────────────────────────────────

@Composable
internal fun WeatherDayCardBody(
  card: SmartCard.WeatherDay,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tone = weatherConditionTone(card.conditionCode)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = tone, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(weatherConditionIcon(card.conditionCode), contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(
          "${formatItalianDate(card.date)} · ${card.condition}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    if (!compact && !largeType && (card.minC != null || card.maxC != null)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        card.minC?.let { min ->
          FluidMetricTile(label = "Minima", value = formatTemperature(min), tone = FluidTone.Info, glass = false, modifier = Modifier.weight(1f))
        }
        card.maxC?.let { max ->
          FluidMetricTile(label = "Massima", value = formatTemperature(max), tone = FluidTone.Warning, glass = false, modifier = Modifier.weight(1f))
        }
        card.rainProbability?.let { rain ->
          FluidMetricTile(label = "Pioggia", value = "$rain%", tone = if (rain >= 50) FluidTone.Info else FluidTone.Neutral, glass = false, modifier = Modifier.weight(1f))
        }
      }
    } else {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        card.minC?.let { FluidStatusBadge("Min ${formatTemperature(it)}", tone = FluidTone.Info) }
        card.maxC?.let { FluidStatusBadge("Max ${formatTemperature(it)}", tone = FluidTone.Warning) }
        card.rainProbability?.let { FluidStatusBadge("Pioggia $it%", tone = if (it >= 50) FluidTone.Info else FluidTone.Neutral) }
      }
    }
  }
}

// ── 3. weather/week ────────────────────────────────────────────────────────────

@Composable
internal fun WeatherWeekCardBody(
  card: SmartCard.WeatherWeek,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tones = fluidToneColors()
  val limit = if (compact) 3 else card.days.size
  val visibleDays = card.days.take(limit)
  val hiddenCount = (card.days.size - visibleDays.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      Text("Prossimi ${card.days.size} giorni", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
      visibleDays.forEachIndexed { index, day ->
        if (index > 0) SmartCardDivider()
        val dayTone = tones[weatherConditionTone(day.conditionCode)]
        if (largeType) {
          Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FluidIcon(weatherConditionIcon(day.conditionCode), contentDescription = null, size = 18.dp, tint = dayTone.color)
              Text(formatItalianDate(day.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(day.condition, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("${formatTemperature(day.minC)} / ${formatTemperature(day.maxC)}", style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurface)
              day.rainProbability?.let { Text("$it%", style = MaterialTheme.typography.labelMedium, color = tones.info.onContainer) }
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FluidIcon(weatherConditionIcon(day.conditionCode), contentDescription = null, size = 18.dp, tint = dayTone.color)
            Column(Modifier.weight(1f)) {
              Text(formatItalianDate(day.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(day.condition, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            day.rainProbability?.let { rain ->
              Text("$rain%", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = tones.info.onContainer)
            }
            Text(
              "${formatTemperature(day.minC)} / ${formatTemperature(day.maxC)}",
              style = FluidTextStyles.numeric,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
            )
          }
        }
      }
    }

    if (hiddenCount > 0) {
      Text(
        if (hiddenCount == 1) "+1 altro giorno" else "+$hiddenCount altri giorni",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 4. weather/hours ───────────────────────────────────────────────────────────

@Composable
internal fun WeatherHoursCardBody(
  card: SmartCard.WeatherHours,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tones = fluidToneColors()
  val minT = remember(card.hours) { card.hours.minOf { it.temperatureC } }
  val maxT = remember(card.hours) { card.hours.maxOf { it.temperatureC } }
  val maxRain = remember(card.hours) { card.hours.mapNotNull { it.rainProbability }.maxOrNull() }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
    if (largeType) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text("${formatTemperature(minT)} – ${formatTemperature(maxT)}", style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${formatTemperature(minT)} – ${formatTemperature(maxT)}", style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
      }
    }

    if (compact) {
      val shown = card.hours.take(4)
      val hidden = (card.hours.size - shown.size).coerceAtLeast(0)
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        shown.forEach { hour ->
          val hTone = tones[weatherConditionTone(hour.conditionCode)]
          val temperature = formatTemperature(hour.temperatureC)
          Row(
            // Una voce per ora anche quando la scheda intera si può aprire.
            modifier = Modifier.semantics(mergeDescendants = true) {
              contentDescription = "${hour.time}, ${weatherConditionLabel(hour.conditionCode)}, $temperature"
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            FluidIcon(weatherConditionIcon(hour.conditionCode), contentDescription = null, size = 16.dp, tint = hTone.color)
            Text(hour.time, modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(temperature, modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface)
          }
        }
      }
      if (hidden > 0) {
        Text(
          if (hidden == 1) "+1 altra ora" else "+$hidden altre ore",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      val primaryColor = MaterialTheme.colorScheme.primary
      val series = remember(primaryColor) { listOf(FluidChartSeries("Temperatura", primaryColor)) }
      val points = remember(card.hours) { listOf(card.hours.map { it.temperatureC.toFloat() }) }
      val xLabels = remember(card.hours) { card.hours.map { it.time } }
      FluidLineChart(
        series = series,
        points = points,
        xLabels = xLabels,
        fill = false,
        startAtZero = false,
        valueText = { formatTemperature(it.toDouble()) },
        showLegend = false,
        height = 148.dp,
        scrubbing = false,
        contentDescription = "Andamento orario a ${card.place}",
      )
    }

    if (maxRain != null && maxRain > 0) {
      FluidStatusBadge("Pioggia fino al $maxRain%", tone = if (maxRain >= 50) FluidTone.Info else FluidTone.Neutral)
    }
  }
}

// ── 5. weather/alert ───────────────────────────────────────────────────────────

@Composable
internal fun WeatherAlertCardBody(
  card: SmartCard.WeatherAlert,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val tone = weatherAlertTone(card.severity)
  val toneColor = fluidToneColor(tone)
  val severityLabel = weatherAlertSeverityLabel(card.severity)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = tone, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(FluidIcons.Warning, contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FluidStatusBadge(severityLabel, tone = tone)
          Text(
            card.place,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
        }
        Text(
          card.event,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = toneColor.onContainer,
          maxLines = if (compact) 2 else Int.MAX_VALUE,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    val alertFrom = card.from
    val alertTo = card.to
    val interval = when {
      alertFrom != null && alertTo != null -> "Dal ${formatIsoTimestamp(alertFrom)} al ${formatIsoTimestamp(alertTo)}"
      alertFrom != null -> "Dal ${formatIsoTimestamp(alertFrom)}"
      alertTo != null -> "Fino al ${formatIsoTimestamp(alertTo)}"
      else -> null
    }
    interval?.let {
      Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface)
    }
    card.area?.let { area ->
      Text("Area: $area", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Fonte: ${card.source}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

// ── 6. weather/window ──────────────────────────────────────────────────────────

@Composable
internal fun WeatherWindowCardBody(
  card: SmartCard.WeatherWindow,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val tone = weatherConditionTone(card.conditionCode ?: "clear")
  val endDate = card.endDate
  val span = if (endDate != null && endDate != card.date) {
    "${formatItalianDate(card.date)} ${card.from} – ${formatItalianDate(endDate)} ${card.to}"
  } else {
    "${formatItalianDate(card.date)} · ${card.from}–${card.to}"
  }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidToneTile(tone = tone, size = if (compact) 34.dp else 40.dp) {
        FluidIcon(weatherConditionIcon(card.conditionCode ?: "clear"), contentDescription = null)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(card.activity, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(card.place, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    Text(span, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.primary)

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      card.condition?.let { FluidStatusBadge(it, tone = FluidTone.Neutral) }
      card.temperatureC?.let { FluidStatusBadge(formatTemperature(it), tone = FluidTone.Warning) }
      card.rainProbability?.let { FluidStatusBadge("Pioggia $it%", tone = if (it >= 50) FluidTone.Info else FluidTone.Neutral) }
    }

    card.note?.let { note ->
      Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (compact) 2 else Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

// ── 7. weather/trip ────────────────────────────────────────────────────────────

@Composable
internal fun WeatherTripCardBody(
  card: SmartCard.WeatherTrip,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val largeType = isLargeFontScale()
  val tones = fluidToneColors()
  val title = card.title ?: "${card.legs.first().place} → ${card.legs.last().place}"
  val visibleLegs = if (compact && card.legs.size > 3) listOf(card.legs.first(), card.legs.last()) else card.legs
  val hiddenCount = (card.legs.size - visibleLegs.size).coerceAtLeast(0)

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      card.date?.let { Text(formatItalianDate(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    Column {
      visibleLegs.forEachIndexed { index, leg ->
        if (index > 0) SmartCardDivider()
        val legTone = tones[weatherConditionTone(leg.conditionCode)]
        val conditionText = leg.condition ?: weatherConditionLabel(leg.conditionCode)
        if (largeType) {
          Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(leg.time, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.primary)
              FluidIcon(weatherConditionIcon(leg.conditionCode), contentDescription = null, size = 18.dp, tint = legTone.color)
              Text(leg.place, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(conditionText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              leg.temperatureC?.let { Text(formatTemperature(it), style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurface) }
              leg.rainProbability?.let { Text("$it%", style = MaterialTheme.typography.labelMedium, color = tones.info.onContainer) }
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(leg.time, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            FluidIcon(weatherConditionIcon(leg.conditionCode), contentDescription = null, size = 18.dp, tint = legTone.color)
            Column(Modifier.weight(1f)) {
              Text(leg.place, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(conditionText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            leg.rainProbability?.let { Text("$it%", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = tones.info.onContainer) }
            leg.temperatureC?.let { Text(formatTemperature(it), style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurface, maxLines = 1) }
          }
        }
      }
    }

    if (hiddenCount > 0) {
      Text(
        if (hiddenCount == 1) "+1 tappa intermedia" else "+$hiddenCount tappe intermedie",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// ── 8. weather/nowcast ─────────────────────────────────────────────────────────

internal fun formatRainValue(mmH: Float): String = when {
  mmH <= 0f -> "0"
  mmH < 0.1f -> String.format(Locale.ITALIAN, "%.2f", mmH)
  else -> String.format(Locale.ITALIAN, "%.1f", mmH)
}

@Composable
internal fun WeatherNowcastCardBody(
  card: SmartCard.WeatherNowcast,
  compact: Boolean,
  modifier: Modifier = Modifier,
) {
  val maxBuckets = if (compact) 6 else 12
  val buckets = remember(card.from, card.stepMinutes, card.rainMmH, maxBuckets) {
    bucketNowcast(card.from, card.stepMinutes, card.rainMmH, maxBuckets)
  }
  val groups = remember(buckets) { buckets.map { FluidBarGroup(it.label, listOf(it.rainMmH.toFloat())) } }
  val peakFloat = remember(groups) { groups.maxOfOrNull { it.values.firstOrNull() ?: 0f } ?: 0f }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(card.place, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      card.summary?.let { summary ->
        Text(
          summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = if (compact) 2 else Int.MAX_VALUE,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (peakFloat > 0f) {
        val peakLabel = if (peakFloat < 0.1f) {
          "Picco < 0,1 mm/h"
        } else {
          "Picco ${String.format(Locale.ITALIAN, "%.1f", peakFloat)} mm/h"
        }
        FluidStatusBadge(
          label = peakLabel,
          tone = if (peakFloat >= 4f) FluidTone.Warning else FluidTone.Info,
        )
      }
    }

    val series = remember { listOf(FluidChartSeries("Pioggia (mm/h)")) }
    FluidBarChart(
      groups = groups,
      series = series,
      valueText = ::formatRainValue,
      scaleLabel = if (compact) null else "Pioggia in mm/h dalle ${card.from}",
      showLegend = false,
      height = if (compact) 104.dp else 144.dp,
      scrubbing = false,
      contentDescription = "Pioggia prevista a ${card.place} dalle ${card.from}",
      emptyText = "Nessuna pioggia prevista",
    )
  }
}
