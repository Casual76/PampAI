package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
import dev.antigravity.fluidengine.ui.fluid.icons.Bolt
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.Cloud
import dev.antigravity.fluidengine.ui.fluid.icons.Convert
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.LocationOn
import dev.antigravity.fluidengine.ui.fluid.icons.Map
import dev.antigravity.fluidengine.ui.fluid.icons.MusicNote
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsActive
import dev.antigravity.fluidengine.ui.fluid.icons.PhotoLibrary
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.VideoFile
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.fluid.icons.WbSunny
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.pampa.pampai.core.assistant.cards.SelectedSmartCard
import dev.pampa.pampai.core.assistant.cards.SmartCard
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.feature.assistant.chat.AnswerSourceIcon
import dev.pampa.pampai.feature.assistant.chat.openSafely
import dev.pampa.pampai.feature.assistant.chat.rememberAnswerSourceOpener
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal const val SMART_CARD_TAG = "smart-card"
internal const val SMART_CARD_HEADER_TAG = "smart-card-header"
internal const val SMART_CARD_NOTICE_TAG = "smart-card-notice"
internal const val SMART_CARD_OPEN_LABEL = "Apri nell'app"

/** Tag stabile per ogni vista tipizzata (`smart-card-<domain>-<view>`). */
internal fun smartCardViewTag(card: SmartCard): String = "smart-card-${card.domain}-${card.view}"

/** Destinazione di apertura verificata per una scheda selezionata: mai scritture ripetute, mai mutazioni Room, mai URI non verificati. */
internal sealed interface SmartCardOpenTarget {
  data class App(val source: AppSourceRef) : SmartCardOpenTarget
  data class Place(val pin: PlacePin) : SmartCardOpenTarget
}

/**
 * Risolve il bersaglio di apertura verificato per [selected] (coerente con `SmartCardSelector.resolveApp` e
 * `ReceiptActions.openSource` / `openPlace`): priorita' sempre al pacchetto verificato dell'app del ponte rispetto
 * ai metadati di sistema; restituisce `null` se la scheda non ha una destinazione sicura e apribile (es. `CalendarDay`
 * anche con `entities` reali, o `CalendarEvent` senza `openUri` verificato).
 */
internal fun smartCardOpenTarget(selected: SelectedSmartCard): SmartCardOpenTarget? {
  val card = selected.card
  val receipt = selected.receipt

  if (card is SmartCard.PlaceCard) {
    if (!SafeSourceUri.validCoordinates(card.latitude, card.longitude)) return null
    val safePkg = selected.appPackage?.takeIf(SafeSourceUri::isPackageName)
    val safeUri = safePkg?.let { pkg -> selected.openUri?.let { SafeSourceUri.deepLink(it, pkg)?.toString() } }
    return SmartCardOpenTarget.Place(PlacePin(card.latitude, card.longitude, card.name, card.region, safePkg, safeUri))
  }

  val verifiedPkg = selected.appPackage?.takeIf(SafeSourceUri::isPackageName)
  if (verifiedPkg != null) {
    val safeUri = selected.openUri?.let { SafeSourceUri.deepLink(it, verifiedPkg)?.toString() }
    val system = if (verifiedPkg == AnswerSources.FLUIDIFY_PACKAGE && safeUri == null) AnswerSources.SYSTEM_FLUIDIFY else null
    return SmartCardOpenTarget.App(
      AppSourceRef(
        appPackage = verifiedPkg,
        appLabel = selected.appLabel ?: verifiedPkg,
        title = null,
        uri = safeUri,
        toolName = receipt.toolName,
        system = system,
      ),
    )
  }

  val calendarEventUri = if (card is SmartCard.CalendarEvent) {
    selected.openUri?.takeIf { AnswerSources.calendarEventId(it) != null }
  } else {
    null
  }
  if (calendarEventUri != null) {
    return SmartCardOpenTarget.App(
      AppSourceRef(
        appPackage = null,
        appLabel = selected.appLabel ?: "Calendario",
        title = null,
        uri = calendarEventUri,
        toolName = receipt.toolName,
        system = AnswerSources.SYSTEM_CALENDAR,
      ),
    )
  }

  if (receipt.result.sources.any { it.id == AnswerSources.SYSTEM_CLOCK }) {
    return SmartCardOpenTarget.App(
      AppSourceRef(
        appPackage = null,
        appLabel = selected.appLabel ?: "Orologio",
        title = null,
        uri = null,
        toolName = receipt.toolName,
        system = AnswerSources.SYSTEM_CLOCK,
      ),
    )
  }

  val isSystemFluidify = receipt.result.sources.any { it.id == AnswerSources.SYSTEM_FLUIDIFY } ||
    receipt.result.entities.any {
      it.source == AnswerSources.SYSTEM_FLUIDIFY || (it.source == "spotify" && it.type == "playlist")
    }
  if (isSystemFluidify) {
    return SmartCardOpenTarget.App(
      AppSourceRef(
        appPackage = AnswerSources.FLUIDIFY_PACKAGE,
        appLabel = selected.appLabel ?: "Fluidify",
        title = null,
        uri = null,
        toolName = receipt.toolName,
        system = AnswerSources.SYSTEM_FLUIDIFY,
      ),
    )
  }

  return null
}

/**
 * F12.pampai.7b (Tappa 2) · Scheda intelligente Fluid Engine (`ToolCard` v1) per chat (`compact = false`) e pop-up
 * (`compact = true`). Vetro **solo** sul contenitore esterno [FluidCard]; apertura verificata al tocco tramite
 * [rememberAnswerSourceOpener] con guardia anti-doppio tocco e avvisi in [LiveRegionMode.Polite].
 *
 * Semantica TalkBack:
 * - nessuna `contentDescription` sul contenitore [FluidCard] che oscuri i dettagli fusi dei figli;
 * - sulle schede con grafico (`WeatherHours` esteso, `WeatherNowcast`) solo l'intestazione e' cliccabile (bersaglio
 *   48 dp), cosi' il grafico mantiene il proprio nodo di esplorazione TalkBack e i propri gesti senza conflitti.
 */
@Composable
internal fun SmartCardView(
  selected: SelectedSmartCard,
  modifier: Modifier = Modifier,
  compact: Boolean = false,
) {
  val opener = rememberAnswerSourceOpener()
  val scope = rememberCoroutineScope()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val target = remember(selected) { smartCardOpenTarget(selected) }
  var opening by remember(selected) { mutableStateOf(false) }
  var notice by remember(selected) { mutableStateOf<String?>(null) }

  val openAction: (() -> Unit)? = target?.let { resolved ->
    {
      if (!opening) {
        opening = true
        notice = null
        scope.launch {
          try {
            notice = openSafely {
              when (resolved) {
                is SmartCardOpenTarget.App -> opener.app(resolved.source)
                is SmartCardOpenTarget.Place -> opener.place(resolved.pin)
              }
            }
          } finally {
            opening = false
          }
        }
      }
    }
  }

  val hasChart = (selected.card is SmartCard.WeatherHours && !compact) || selected.card is SmartCard.WeatherNowcast
  val cardOpenAction = if (hasChart) null else openAction
  val headerOpenAction = if (hasChart) openAction else null

  val headerLabel = selected.appLabel ?: cardDefaultLabel(selected.card)
  val openLabel = selected.appLabel?.let { "Apri in $it" } ?: SMART_CARD_OPEN_LABEL

  Column(modifier = modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 6.dp)) {
    FluidCard(
      modifier = Modifier
        .testTag(SMART_CARD_TAG)
        .then(
          if (cardOpenAction != null) {
            Modifier.semantics {
              customActions = listOf(CustomAccessibilityAction(openLabel) { cardOpenAction(); true })
            }
          } else {
            Modifier
          },
        ),
      highlighted = selected.card is SmartCard.WeatherAlert,
      onClick = cardOpenAction,
      animateContent = !reducedMotion,
      animatePress = !reducedMotion,
      glass = true,
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .then(
            if (headerOpenAction != null) {
              Modifier
                .defaultMinSize(minHeight = 48.dp)
                .fluidRowPressable(
                  onClick = headerOpenAction,
                  animateFeedback = !reducedMotion,
                  shape = ContinuousCornerShape(FluidRadius.Control),
                  role = Role.Button,
                )
                .semantics(mergeDescendants = true) {
                  contentDescription = if (opening) "$headerLabel, Apertura…" else "$headerLabel, $openLabel"
                  customActions = listOf(CustomAccessibilityAction(openLabel) { headerOpenAction(); true })
                }
            } else {
              Modifier
            },
          )
          .testTag(SMART_CARD_HEADER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AnswerSourceIcon(selected.appPackage, cardGlyph(selected.card), size = if (compact) 18.dp else 20.dp)
        Text(
          text = headerLabel,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (opening) {
          Text(
            text = "Apertura…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        } else if (openAction != null) {
          FluidIcon(
            imageVector = FluidIcons.ChevronRight,
            contentDescription = null,
            size = 18.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
          )
        }
      }

      SmartCardBody(
        card = selected.card,
        modifier = Modifier.fillMaxWidth().testTag(smartCardViewTag(selected.card)),
        compact = compact,
        readAtMillis = busReadAt(selected.receipt),
      )
    }

    notice?.let { text ->
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .padding(top = 4.dp)
          .testTag(SMART_CARD_NOTICE_TAG)
          .semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
  }
}

/**
 * Corpo tipizzato riutilizzabile anche in Tappa 3 (`TodayStrip`).
 * Nessuna superficie di vetro interna: il materiale sta solo sul contenitore esterno.
 */
@Composable
internal fun SmartCardBody(
  card: SmartCard,
  modifier: Modifier = Modifier,
  compact: Boolean = false,
  /** Quando sono stati letti i dati: conta per i passaggi dell'autobus, che dopo pochi minuti non valgono piu'. */
  readAtMillis: Long? = null,
) {
  when (card) {
    is SmartCard.WeatherNow -> WeatherNowCardBody(card, compact, modifier)
    is SmartCard.WeatherDay -> WeatherDayCardBody(card, compact, modifier)
    is SmartCard.WeatherWeek -> WeatherWeekCardBody(card, compact, modifier)
    is SmartCard.WeatherHours -> WeatherHoursCardBody(card, compact, modifier)
    is SmartCard.WeatherAlert -> WeatherAlertCardBody(card, compact, modifier)
    is SmartCard.WeatherWindow -> WeatherWindowCardBody(card, compact, modifier)
    is SmartCard.WeatherTrip -> WeatherTripCardBody(card, compact, modifier)
    is SmartCard.WeatherNowcast -> WeatherNowcastCardBody(card, compact, modifier)
    is SmartCard.SchoolGrade -> SchoolGradeCardBody(card, compact, modifier)
    is SmartCard.SchoolAverage -> SchoolAverageCardBody(card, compact, modifier)
    is SmartCard.SchoolAgenda -> SchoolAgendaCardBody(card, compact, modifier)
    is SmartCard.SchoolTimetable -> SchoolTimetableCardBody(card, compact, modifier)
    is SmartCard.SchoolNotice -> SchoolNoticeCardBody(card, compact, modifier)
    is SmartCard.BusDepartures -> BusDeparturesCardBody(card, compact, modifier, readAtMillis)
    is SmartCard.CalendarEvent -> CalendarEventCardBody(card, compact, modifier)
    is SmartCard.CalendarDay -> CalendarDayCardBody(card, compact, modifier)
    is SmartCard.ClockAlarm -> ClockAlarmCardBody(card, compact, modifier)
    is SmartCard.ClockTimer -> ClockTimerCardBody(card, compact, modifier)
    is SmartCard.MusicTrack -> MusicTrackCardBody(card, compact, modifier)
    is SmartCard.MusicQueue -> MusicQueueCardBody(card, compact, modifier)
    is SmartCard.MusicPlaylist -> MusicPlaylistCardBody(card, compact, modifier)
    is SmartCard.PlaceCard -> PlaceCardBody(card, compact, modifier)
    is SmartCard.FileConverted -> FileConvertedCardBody(card, compact, modifier)
    is SmartCard.StoreApp -> StoreAppCardBody(card, compact, modifier)
    is SmartCard.GalleryMedia -> GalleryMediaCardBody(card, compact, modifier)
  }
}

/** Separatore hairline coerente con `FluidListDivider`, senza rientro fisso, per le righe interne di una scheda. */
@Composable
internal fun SmartCardDivider(modifier: Modifier = Modifier) {
  HorizontalDivider(
    modifier = modifier,
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
  )
}

@Composable
internal fun isLargeFontScale(): Boolean = LocalDensity.current.fontScale >= 1.5f

// ── Icone, toni e formattazione condivisi (riusabili in Tappa 3 `TodayStrip`) ──

internal fun weatherConditionIcon(code: String?): ImageVector = when (code) {
  "clear" -> FluidIcons.WbSunny
  "thunderstorm" -> FluidIcons.Bolt
  else -> FluidIcons.Cloud
}

internal fun weatherConditionTone(code: String?): FluidTone = when (code) {
  "clear" -> FluidTone.Warning
  "thunderstorm" -> FluidTone.Danger
  "drizzle", "rain", "heavy_rain", "snow", "sleet" -> FluidTone.Info
  "partly_cloudy" -> FluidTone.Primary
  else -> FluidTone.Neutral
}

internal fun weatherConditionLabel(code: String): String = when (code) {
  "clear" -> "Sereno"
  "partly_cloudy" -> "Poco nuvoloso"
  "cloudy" -> "Nuvoloso"
  "fog" -> "Nebbia"
  "drizzle" -> "Pioggerella"
  "rain" -> "Pioggia"
  "heavy_rain" -> "Pioggia forte"
  "snow" -> "Neve"
  "sleet" -> "Nevischio"
  "thunderstorm" -> "Temporale"
  "wind" -> "Ventoso"
  else -> code
}

internal fun cardGlyph(card: SmartCard): ImageVector = when (card) {
  is SmartCard.WeatherNow -> weatherConditionIcon(card.conditionCode)
  is SmartCard.WeatherDay -> weatherConditionIcon(card.conditionCode)
  is SmartCard.WeatherWeek -> FluidIcons.Cloud
  is SmartCard.WeatherHours -> FluidIcons.Cloud
  is SmartCard.WeatherAlert -> FluidIcons.Warning
  is SmartCard.WeatherWindow -> weatherConditionIcon(card.conditionCode)
  is SmartCard.WeatherTrip -> FluidIcons.Map
  is SmartCard.WeatherNowcast -> FluidIcons.Cloud
  is SmartCard.SchoolGrade, is SmartCard.SchoolAverage, is SmartCard.SchoolTimetable -> FluidIcons.School
  is SmartCard.SchoolAgenda -> FluidIcons.Checklist
  is SmartCard.SchoolNotice -> FluidIcons.Campaign
  // L'orologio e' gia' del timer: l'autobus ha il suo segno.
  is SmartCard.BusDepartures -> Icons.Rounded.DirectionsBus
  is SmartCard.CalendarEvent, is SmartCard.CalendarDay -> FluidIcons.CalendarMonth
  is SmartCard.ClockAlarm -> FluidIcons.NotificationsActive
  is SmartCard.ClockTimer -> FluidIcons.Schedule
  is SmartCard.MusicTrack, is SmartCard.MusicQueue, is SmartCard.MusicPlaylist -> FluidIcons.MusicNote
  is SmartCard.PlaceCard -> FluidIcons.LocationOn
  is SmartCard.FileConverted -> FluidIcons.Convert
  is SmartCard.StoreApp -> FluidIcons.Apps
  is SmartCard.GalleryMedia -> if (card.kind == "video") FluidIcons.VideoFile else FluidIcons.PhotoLibrary
}

internal fun cardDefaultLabel(card: SmartCard): String = when (card.domain) {
  "weather" -> "Meteo"
  "school" -> "Scuola"
  "bus" -> "Trasporti"
  "calendar" -> "Calendario"
  "clock" -> "Orologio"
  "music" -> "Musica"
  "places" -> "Luogo"
  "file" -> "File"
  "store" -> "Store"
  "gallery" -> "Galleria"
  else -> "Scheda"
}

internal fun formatTemperature(tempC: Double): String =
  if (abs(tempC - tempC.roundToInt()) < 0.05) {
    "${tempC.roundToInt()}°"
  } else {
    String.format(Locale.ITALIAN, "%.1f°", tempC)
  }

private val ITALIAN_DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN)
private val ITALIAN_DAY_MONTH_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)
private val ITALIAN_DAY_MONTH_YEAR_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)
private val ITALIAN_TIMESTAMP_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ITALIAN)
private val ITALIAN_TIMESTAMP_FULL: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN)
private val TIME_HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)
private val TIME_HMS: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ITALIAN)

internal fun formatItalianDate(isoDate: String): String = runCatching {
  val formatted = LocalDate.parse(isoDate).format(ITALIAN_DAY_MONTH).replace(".", "")
  formatted.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ITALIAN) else it.toString() }
}.getOrDefault(isoDate)

/** Formatta un timestamp ISO-8601 nell'offset dichiarato (deterministico in qualsiasi fuso del dispositivo/CI). */
internal fun formatIsoTimestamp(iso: String, includeYear: Boolean = false): String = runCatching {
  val odt = OffsetDateTime.parse(iso)
  val formatter = if (includeYear) ITALIAN_TIMESTAMP_FULL else ITALIAN_TIMESTAMP_SHORT
  odt.format(formatter).replace(".", "")
}.getOrDefault(iso)

/** Etichetta onesta e stato (scaduto / futuro) per l'istante di fine di [SmartCard.ClockTimer]. */
internal fun formatTimerEndBadge(
  endsAtMillis: Long,
  includeSeconds: Boolean,
  nowMillis: Long = System.currentTimeMillis(),
  zone: ZoneId = ZoneId.systemDefault(),
): Pair<String, Boolean> {
  val endZdt = Instant.ofEpochMilli(endsAtMillis).atZone(zone)
  val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
  val timeStr = endZdt.format(if (includeSeconds) TIME_HMS else TIME_HM)
  val sameDay = endZdt.toLocalDate() == nowZdt.toLocalDate()
  val expired = endsAtMillis <= nowMillis
  val label = if (sameDay) {
    if (expired) "Scaduto alle $timeStr" else "Fine alle $timeStr"
  } else {
    val includeYear = endZdt.year != nowZdt.year &&
      abs(ChronoUnit.DAYS.between(nowZdt.toLocalDate(), endZdt.toLocalDate())) > 180L
    val dateFormatter = if (includeYear) ITALIAN_DAY_MONTH_YEAR_SHORT else ITALIAN_DAY_MONTH_SHORT
    val dateStr = endZdt.format(dateFormatter).replace(".", "")
    if (expired) "Scaduto il $dateStr, $timeStr" else "Fine il $dateStr, $timeStr"
  }
  return label to expired
}

internal fun formatDurationSeconds(seconds: Int): String {
  val safe = seconds.coerceAtLeast(0)
  val hours = safe / 3600
  val minutes = (safe % 3600) / 60
  val secs = safe % 60
  return buildList {
    if (hours > 0) add("$hours h")
    if (minutes > 0) add("$minutes min")
    if (secs > 0 || isEmpty()) add("$secs s")
  }.joinToString(" ")
}

internal fun formatDurationMs(durationMs: Long): String {
  val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3_600L
  val minutes = (totalSeconds % 3_600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    String.format(Locale.ITALIAN, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.ITALIAN, "%d:%02d", minutes, seconds)
  }
}

internal fun formatByteSize(bytes: Long): String =
  if (bytes >= 0L) fluidFormatFileSize(bytes, Locale.ITALIAN) else ""

internal fun formatWeekdayShort(day: String): String = when (day) {
  "monday" -> "Lun"
  "tuesday" -> "Mar"
  "wednesday" -> "Mer"
  "thursday" -> "Gio"
  "friday" -> "Ven"
  "saturday" -> "Sab"
  "sunday" -> "Dom"
  else -> day
}

/** Converte `#RRGGBB` in [Color], oppure `null` se non valido (mai eccezioni). */
internal fun parseHexColor(hex: String?): Color? {
  if (hex == null || hex.length != 7 || hex[0] != '#') return null
  val rgb = hex.substring(1).toIntOrNull(16) ?: return null
  val r = (rgb shr 16) and 0xFF
  val g = (rgb shr 8) and 0xFF
  val b = rgb and 0xFF
  return Color(red = r / 255f, green = g / 255f, blue = b / 255f, alpha = 1f)
}
