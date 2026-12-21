package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.antigravity.fluidengine.ui.theme.fluidToneColors
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.today.TodaySnapshot
import dev.pampa.pampai.core.assistant.today.TodayTile
import dev.pampa.pampai.feature.assistant.chat.cards.SmartCardBody
import dev.pampa.pampai.feature.assistant.chat.cards.SmartCardDivider
import dev.pampa.pampai.feature.assistant.chat.cards.cardGlyph
import dev.pampa.pampai.feature.assistant.chat.cards.formatItalianDate
import dev.pampa.pampai.feature.assistant.chat.cards.formatTemperature
import dev.pampa.pampai.feature.assistant.chat.cards.isLargeFontScale
import dev.pampa.pampai.feature.assistant.chat.cards.parseHexColor
import dev.pampa.pampai.feature.assistant.chat.cards.schoolAgendaKindLabel
import dev.pampa.pampai.feature.assistant.chat.cards.schoolAgendaKindTone
import dev.pampa.pampai.feature.assistant.chat.cards.weatherConditionIcon
import dev.pampa.pampai.feature.assistant.chat.cards.weatherConditionTone

internal const val TODAY_STRIP_TAG = "today-strip"

internal fun todayTileTag(section: String): String = "today-tile-$section"

/**
 * F12.pampai.7b (Tappa 3) · Striscia «Oggi» sotto il saluto nella pagina vuota (`ChatEmptyPage`).
 * Caricata senza modelli IA; vetro **solo** sul contenitore esterno [FluidCard]; nessuna `contentDescription`
 * esterna o sui glifi/`FluidLiveDot` interni cosi' TalkBack legge tutti i testi fusi di ogni tessera.
 */
@Composable
internal fun TodayStrip(
  snapshot: TodaySnapshot,
  onTileClick: (TodayTile) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (snapshot.tiles.isEmpty()) return
  val largeType = isLargeFontScale()

  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(top = 8.dp, bottom = 14.dp)
      .testTag(TODAY_STRIP_TAG),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    FluidSectionHeader("Oggi")

    if (largeType) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        snapshot.tiles.forEach { tile ->
          key(tile.section) {
            TodayTileCard(
              tile = tile,
              onClick = { onTileClick(tile) },
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
    } else {
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val spacing = 10.dp
        val count = snapshot.tiles.size
        val tabletGrid = maxWidth >= 540.dp && count in 2..4
        if (tabletGrid) {
          val rows = snapshot.tiles.chunked(2)
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
          ) {
            rows.forEach { rowTiles ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
              ) {
                rowTiles.forEach { tile ->
                  key(tile.section) {
                    TodayTileCard(
                      tile = tile,
                      onClick = { onTileClick(tile) },
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
                if (rowTiles.size < 2) {
                  Spacer(Modifier.weight(1f))
                }
              }
            }
          }
        } else {
          val tileWidth = when {
            count == 1 -> maxWidth.coerceAtMost(360.dp)
            maxWidth >= 600.dp -> 260.dp
            else -> 256.dp.coerceAtMost((maxWidth - 24.dp).coerceAtLeast(180.dp))
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing),
          ) {
            snapshot.tiles.forEach { tile ->
              key(tile.section) {
                TodayTileCard(
                  tile = tile,
                  onClick = { onTileClick(tile) },
                  modifier = Modifier.width(tileWidth),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TodayTileCard(
  tile: TodayTile,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val actionLabel = "Chiedi ad Aria: ${tile.openPrompt}"

  FluidCard(
    modifier = modifier
      .testTag(todayTileTag(tile.section))
      .semantics {
        customActions = listOf(
          CustomAccessibilityAction(actionLabel) {
            onClick()
            true
          },
        )
      },
    onClick = onClick,
    animateContent = !reducedMotion,
    animatePress = !reducedMotion,
    glass = true,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AnswerSourceIcon(tile.appPackage, cardGlyph(tile.card), size = 18.dp)
      Text(
        text = tile.appLabel,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      FluidIcon(
        imageVector = FluidIcons.ChevronRight,
        contentDescription = null,
        size = 16.dp,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
      )
    }

    when (val card = tile.card) {
      is SmartCard.WeatherNow -> TodayWeatherBody(card)
      is SmartCard.BusDepartures -> TodayBusBody(card)
      is SmartCard.CalendarDay -> TodayCalendarBody(card)
      is SmartCard.SchoolAgenda -> TodaySchoolBody(card)
      else -> SmartCardBody(card = card, modifier = Modifier.fillMaxWidth(), compact = true)
    }
  }
}

@Composable
private fun TodayWeatherBody(card: SmartCard.WeatherNow) {
  val largeType = isLargeFontScale()
  val tone = weatherConditionTone(card.conditionCode)
  val tempText = formatTemperature(card.temperatureC)
  val rain = card.rainProbability

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (largeType) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FluidToneTile(tone = tone, size = 32.dp) {
          FluidIcon(weatherConditionIcon(card.conditionCode), contentDescription = null)
        }
        Column(Modifier.weight(1f)) {
          Text(
            text = card.place,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = card.condition,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(text = tempText, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurface)
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FluidToneTile(tone = tone, size = 32.dp) {
          FluidIcon(weatherConditionIcon(card.conditionCode), contentDescription = null)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = card.place,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = card.condition,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(text = tempText, style = FluidTextStyles.numeric, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
      }
    }

    if (rain != null) {
      FluidStatusBadge(
        label = "Pioggia $rain%",
        tone = if (rain >= 50) FluidTone.Info else FluidTone.Neutral,
      )
    }
  }
}

@Composable
private fun TodayBusBody(card: SmartCard.BusDepartures) {
  val largeType = isLargeFontScale()
  val tones = fluidToneColors()
  val shown = card.departures.take(2)
  val hidden = (card.departures.size - shown.size).coerceAtLeast(0)

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = card.stopName,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = if (largeType) 2 else 1,
      overflow = TextOverflow.Ellipsis,
    )

    Column(modifier = Modifier.fillMaxWidth()) {
      shown.forEachIndexed { index, dep ->
        if (index > 0) SmartCardDivider()
        val lineColor = remember(dep.lineColor) { parseHexColor(dep.lineColor) }
        val minutesLabel = if (dep.minutes == 0) "Adesso" else "${dep.minutes} min"
        val isLive = dep.source == "live"
        val lineBadge: @Composable () -> Unit = {
          if (lineColor != null) {
            FluidStatusBadge(label = dep.line, color = lineColor)
          } else {
            FluidStatusBadge(label = dep.line, tone = FluidTone.Primary)
          }
        }
        val etaRow: @Composable () -> Unit = {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (isLive) {
              FluidLiveDot(color = tones.success.color, contentDescription = null)
            }
            Text(
              text = minutesLabel,
              style = if (largeType) {
                FluidTextStyles.numeric
              } else {
                MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
              },
              color = if (dep.minutes == 0 || isLive) tones.success.onContainer else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
            )
          }
        }

        if (largeType) {
          Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              lineBadge()
              Text(
                text = dep.destination,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            if (isLive) {
              Text("In tempo reale", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            etaRow()
          }
        } else {
          Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              lineBadge()
              Text(
                text = dep.destination,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              etaRow()
            }
            if (isLive) {
              Text(
                text = "In tempo reale",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    if (hidden > 0) {
      Text(
        text = if (hidden == 1) "+1 altro" else "+$hidden altri",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun TodayCalendarBody(card: SmartCard.CalendarDay) {
  val largeType = isLargeFontScale()
  val shown = card.events.take(2)
  val hidden = (card.events.size - shown.size).coerceAtLeast(0)

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = formatItalianDate(card.date),
        style = MaterialTheme.typography.titleSmall,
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
      Text("Nessun impegno", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
      Column(modifier = Modifier.fillMaxWidth()) {
        shown.forEachIndexed { index, event ->
          if (index > 0) SmartCardDivider()
          val timeText = event.time ?: "Tutto il giorno"
          if (largeType) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = event.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 112.dp),
              )
              Text(
                text = event.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    if (hidden > 0) {
      Text(
        text = if (hidden == 1) "+1 altro" else "+$hidden altri",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun TodaySchoolBody(card: SmartCard.SchoolAgenda) {
  val shown = card.items.take(2)
  val hidden = (card.items.size - shown.size).coerceAtLeast(0)

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = formatItalianDate(card.date),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.align(Alignment.CenterVertically),
      )
      FluidStatusBadge(
        label = if (card.items.size == 1) "1 voce" else "${card.items.size} voci",
        tone = FluidTone.Primary,
      )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
      shown.forEachIndexed { index, item ->
        if (index > 0) SmartCardDivider()
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            FluidStatusBadge(
              label = schoolAgendaKindLabel(item.kind),
              tone = schoolAgendaKindTone(item.kind),
            )
            item.subject?.let { subject ->
              Text(
                text = subject,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
              )
            }
          }
          Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (hidden > 0) {
      Text(
        text = if (hidden == 1) "+1 altra voce" else "+$hidden altre voci",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
