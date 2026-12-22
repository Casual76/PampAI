package dev.pampa.pampai.feature.assistant.chat.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/*
 * I passaggi dell'autobus valgono nel momento in cui sono stati letti. La scheda resta nella chat, quindi dice a che ora li ha
 * letti e, passati pochi minuti, mostra l'orario al posto di «Adesso», senza verde e senza «In tempo reale».
 */

/** Per quanto i minuti all'arrivo restano veri come sono stati letti. */
internal const val BusFreshMillis = 2 * 60_000L

/** Un orologio appena spostato indietro non rende vecchia una lettura di adesso; di piu' si' (non si sa piu' quando e'). */
private const val ClockSlackMillis = 60_000L

/** Ogni quanto si riguarda l'ora mentre a schermo c'e' almeno una scheda che vale ancora. */
private const val BusTickMillis = 10_000L

/**
 * L'orologio di tutte le schede dell'autobus: uno solo, qualunque sia il loro numero. Batte finche' ce n'e' una a schermo che
 * vale ancora, al piu' [BusFreshMillis] dalla sua lettura; quando sono tutte vecchie e' fermo e non sveglia piu' niente.
 */
internal class CardClock(private val read: () -> Long) {
  private var beats by mutableIntStateOf(0)

  /** Quante volte ha battuto, per le prove. */
  internal val beatsSoFar: Int get() = beats

  /** Lo tiene la scheda che fa battere l'orologio. Le altre fresche aspettano qui, e la prima prosegue se quella se ne va. */
  private val beating = Mutex()

  /** L'ora di adesso; chi la legge in una composizione si aggiorna a ogni battito. */
  fun now(): Long {
    beats
    return read()
  }

  /** Tiene aggiornata una scheda a schermo letta a [readAtMillis]; torna appena non vale piu'. */
  suspend fun follow(readAtMillis: Long?) {
    beats++
    if (!busFresh(readAtMillis, read())) return
    beating.withLock {
      while (busFresh(readAtMillis, read())) {
        delay(BusTickMillis)
        beats++
      }
    }
  }
}

/** L'orologio delle schede; le prove ne danno uno loro. */
internal val LocalCardClock = staticCompositionLocalOf { CardClock(System::currentTimeMillis) }

/** Come si presenta una lettura: se vale ancora, e quando e' stata fatta. */
internal data class BusReading(val fresh: Boolean, val label: String)

/**
 * Quando sono stati letti i dati di [receipt], o null se non si sa: l'ora detta dall'app, altrimenti quella in cui la risposta
 * e' stata salvata. Vale per tutte le schede gia' salvate, senza cambiare il database.
 */
internal fun busReadAt(receipt: ToolReceipt): Long? =
  listOfNotNull(receipt.result.freshness?.observedAtMillis, receipt.updatedAtMillis).filter { it > 0L }.minOrNull()

/** Vero se i minuti all'arrivo valgono ancora. */
private fun busFresh(readAtMillis: Long?, nowMillis: Long): Boolean =
  readAtMillis != null && readAtMillis > 0L && nowMillis - readAtMillis in -ClockSlackMillis until BusFreshMillis

internal fun busReading(readAtMillis: Long?, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): BusReading {
  if (readAtMillis == null || readAtMillis <= 0L) return BusReading(fresh = false, label = BUS_READ_UNKNOWN)
  val read = Instant.ofEpochMilli(readAtMillis).atZone(zone)
  val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
  val time = read.format(BusTime)
  val label = when (read.toLocalDate()) {
    today -> "Letto alle $time"
    today.minusDays(1) -> "Letto ieri alle $time"
    else -> "Letto il ${read.format(if (read.year == today.year) BusDay else BusDayYear).replace(".", "")} alle $time"
  }
  return BusReading(fresh = busFresh(readAtMillis, nowMillis), label = label)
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
  LaunchedEffect(lifecycle, clock, readAtMillis) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { clock.follow(readAtMillis) }
  }
  return remember(readAtMillis, clock) { derivedStateOf { busReading(readAtMillis, clock.now()) } }
}

internal const val BUS_READ_UNKNOWN = "Orari di prima: chiedimeli di nuovo"

private val BusTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)
private val BusDay: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)
private val BusDayYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)
