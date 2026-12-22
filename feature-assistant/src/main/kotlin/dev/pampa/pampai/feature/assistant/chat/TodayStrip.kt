package dev.pampa.pampai.feature.assistant.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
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
import dev.pampa.pampai.feature.assistant.chat.cards.busEta
import dev.pampa.pampai.feature.assistant.chat.cards.cardGlyph
import dev.pampa.pampai.feature.assistant.chat.cards.formatItalianDate
import dev.pampa.pampai.feature.assistant.chat.cards.formatTemperature
import dev.pampa.pampai.feature.assistant.chat.cards.isLargeFontScale
import dev.pampa.pampai.feature.assistant.chat.cards.parseHexColor
import dev.pampa.pampai.feature.assistant.chat.cards.rememberBusReading
import dev.pampa.pampai.feature.assistant.chat.cards.schoolAgendaKindLabel
import dev.pampa.pampai.feature.assistant.chat.cards.schoolAgendaKindTone
import dev.pampa.pampai.feature.assistant.chat.cards.weatherConditionIcon
import dev.pampa.pampai.feature.assistant.chat.cards.weatherConditionTone

internal const val TODAY_STRIP_TAG = "today-strip"

internal const val TODAY_ASK = "Chiedi ad Aria"
internal const val TODAY_ASK_TAG = "today-ask"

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

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val spacing = 10.dp
      val count = snapshot.tiles.size
      val tabletGrid = maxWidth >= 540.dp && count in 2..4
      // Sul telefono due tessere entrano intere una accanto all'altra: prima i minuti dell'autobus restavano fuori schermo.
      // Con piu' di due, la terza spunta dal bordo: si capisce che la fila continua.
      val half = if (count > 2) (maxWidth - spacing * 2 - TodayPeek) / 2 else (maxWidth - spacing) / 2
      if (largeType || count == 1 || (!tabletGrid && half < TodayHalfTileMin)) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
          snapshot.tiles.forEach { tile ->
            key(tile.section) {
              TodayTileCard(
                tile = tile,
                readAtMillis = tile.readAtMillis ?: snapshot.loadedAtMillis,
                onClick = { onTileClick(tile) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      } else if (tabletGrid) {
        val rows = snapshot.tiles.chunked(2)
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
          rows.forEach { rowTiles ->
            // Le tessere di una riga sono alte uguali; una rimasta sola prende tutta la riga.
            Row(
              modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
              horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
              rowTiles.forEach { tile ->
                key(tile.section) {
                  TodayTileCard(
                    tile = tile,
                    readAtMillis = tile.readAtMillis ?: snapshot.loadedAtMillis,
                    onClick = { onTileClick(tile) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                  )
                }
              }
            }
          }
        }
      } else {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .height(IntrinsicSize.Max),
          horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
          snapshot.tiles.forEach { tile ->
            key(tile.section) {
              TodayTileCard(
                tile = tile,
                readAtMillis = tile.readAtMillis ?: snapshot.loadedAtMillis,
                narrow = true,
                onClick = { onTileClick(tile) },
                modifier = Modifier.width(half).fillMaxHeight(),
              )
            }
          }
        }
      }
    }
  }
}

/** Sotto questa larghezza due tessere affiancate non si leggono: vanno una sotto l'altra. */
private val TodayHalfTileMin = 140.dp

/** Quanto si vede della terza tessera. */
private val TodayPeek = 16.dp

@Composable
private fun TodayTileCard(
  tile: TodayTile,
  readAtMillis: Long,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  /** Mezza larghezza di telefono: il contenuto si impila come col testo grande. */
  narrow: Boolean = false,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val actionLabel = "Chiedi ad Aria: ${tile.openPrompt}"

  FluidCard(
    modifier = modifier
      .testTag(todayTileTag(tile.section))
      .semantics {
        // TalkBack dice che e' un tasto e che cosa fa il doppio tocco; l'azione resta quella della card.
        role = Role.Button
        onClick(label = "chiedere ad Aria", action = null)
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
      // In una tessera stretta il posto serve al nome dell'app: che si tocca lo dice la riga in fondo.
      if (!narrow) FluidIcon(
        imageVector = FluidIcons.ChevronRight,
        contentDescription = null,
        size = 16.dp,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
      )
    }

    when (val card = tile.card) {
      is SmartCard.WeatherNow -> TodayWeatherBody(card, narrow)
      is SmartCard.BusDepartures -> TodayBusBody(card, readAtMillis, narrow)
      is SmartCard.CalendarDay -> TodayCalendarBody(card, narrow)
      is SmartCard.SchoolAgenda -> TodaySchoolBody(card)
      else -> SmartCardBody(card = card, modifier = Modifier.fillMaxWidth(), compact = true)
    }
    if (narrow) {
      // In fondo a tutte le tessere della fila, alla stessa altezza.
      Spacer(Modifier.weight(1f))
      TodayAskRow()
    }
  }
}

/** «Chiedi ad Aria ›»: la tessera si tocca. TalkBack lo sa gia' dal ruolo e non lo rilegge. */
@Composable
private fun TodayAskRow() {
  Row(
    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { testTag = TODAY_ASK_TAG },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      text = TODAY_ASK,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f, fill = false),
    )
    FluidIcon(FluidIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = MaterialTheme.colorScheme.primary)
  }
}

@Composable
private fun TodayWeatherBody(card: SmartCard.WeatherNow, narrow: Boolean) {
  val largeType = isLargeFontScale() || narrow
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
private fun TodayBusBody(card: SmartCard.BusDepartures, readAtMillis: Long, narrow: Boolean) {
  val largeType = isLargeFontScale() || narrow
  val reading by rememberBusReading(readAtMillis)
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
    // Finche' vale adesso la striscia non lo ripete; dopo pochi minuti dice di quando sono gli orari.
    if (!reading.fresh) {
      Text(reading.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
      shown.forEachIndexed { index, dep ->
        if (index > 0) SmartCardDivider()
        val lineColor = remember(dep.lineColor) { parseHexColor(dep.lineColor) }
        val eta = busEta(dep.minutes, readAtMillis, reading.fresh)
        val isLive = reading.fresh && dep.source == "live"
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
            if (eta != null) Text(
              text = eta,
              style = if (largeType) {
                FluidTextStyles.numeric
              } else {
                MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
              },
              color = if (reading.fresh && (dep.minutes == 0 || isLive)) tones.success.onContainer else MaterialTheme.colorScheme.onSurface,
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
private fun TodayCalendarBody(card: SmartCard.CalendarDay, narrow: Boolean) {
  val largeType = isLargeFontScale() || narrow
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
