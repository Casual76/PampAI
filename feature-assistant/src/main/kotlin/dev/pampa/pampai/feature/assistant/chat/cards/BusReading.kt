package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/*
 * I passaggi dell'autobus valgono nel momento in cui sono stati letti. La scheda resta nella chat, quindi dice a che ora li ha
 * letti e, passati pochi minuti, mostra l'orario al posto di «Adesso», senza verde e senza «In tempo reale».
 */

/** Per quanto i minuti all'arrivo restano veri come sono stati letti. */
internal const val BusFreshMillis = 2 * 60_000L

/** Un orologio appena spostato indietro non rende vecchia una lettura di adesso; di piu' si' (non si sa piu' quando e'). */
private const val ClockSlackMillis = 60_000L

/** Ogni quanto si riguarda l'ora mentre la scheda e' a schermo. */
private const val BusTickMillis = 10_000L

/** L'orologio delle schede; le prove ne danno uno loro. */
internal val LocalCardClock = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** Come si presenta una lettura: se vale ancora, e quando e' stata fatta. */
internal data class BusReading(val fresh: Boolean, val label: String)

/**
 * Quando sono stati letti i dati di [receipt], o null se non si sa: l'ora detta dall'app, altrimenti quella in cui la risposta
 * e' stata salvata. Vale per tutte le schede gia' salvate, senza cambiare il database.
 */
internal fun busReadAt(receipt: ToolReceipt): Long? =
  listOfNotNull(receipt.result.freshness?.observedAtMillis, receipt.updatedAtMillis).filter { it > 0L }.minOrNull()

internal fun busReading(readAtMillis: Long?, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): BusReading {
  if (readAtMillis == null || readAtMillis <= 0L) return BusReading(fresh = false, label = BUS_READ_UNKNOWN)
  val age = nowMillis - readAtMillis
  val read = Instant.ofEpochMilli(readAtMillis).atZone(zone)
  val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
  val time = read.format(BusTime)
  val label = when (read.toLocalDate()) {
    today -> "Letto alle $time"
    today.minusDays(1) -> "Letto ieri alle $time"
    else -> "Letto il ${read.format(if (read.year == today.year) BusDay else BusDayYear).replace(".", "")} alle $time"
  }
  return BusReading(fresh = age >= -ClockSlackMillis && age < BusFreshMillis, label = label)
}

/** Quanto manca, o l'ora del passaggio quando la lettura non vale piu'. Null se non si sa quando e' stata letta. */
internal fun busEta(minutes: Int, readAtMillis: Long?, fresh: Boolean, zone: ZoneId = ZoneId.systemDefault()): String? = when {
  fresh -> if (minutes == 0) "Adesso" else "$minutes min"
  readAtMillis == null || readAtMillis <= 0L -> null
  else -> Instant.ofEpochMilli(readAtMillis + minutes * 60_000L).atZone(zone).format(BusTime)
}

/** [busReading] che invecchia anche con la schermata aperta, e appena si torna nell'app. */
@Composable
internal fun rememberBusReading(readAtMillis: Long?): State<BusReading> {
  val clock = LocalCardClock.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  var now by remember(clock) { mutableLongStateOf(clock()) }
  LaunchedEffect(lifecycle, clock) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        now = clock()
        delay(BusTickMillis)
      }
    }
  }
  return remember(readAtMillis, clock) { derivedStateOf { busReading(readAtMillis, now) } }
}

internal const val BUS_READ_UNKNOWN = "Orari di prima: chiedimeli di nuovo"

private val BusTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)
private val BusDay: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)
private val BusDayYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)
