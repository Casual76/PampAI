package dev.pampa.pampai.core.assistant.tools.device

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.modelText
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.OperationEntity
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.prompt.QuickCommands
import dev.pampa.pampai.core.assistant.receipts.OperationLedger
import dev.pampa.pampai.core.assistant.receipts.PreviousOperationRequiresDecision
import dev.pampa.pampai.core.assistant.receipts.RepeatDoubt
import dev.pampa.pampai.core.assistant.receipts.toReceipt
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.runtime.RepeatSheet
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.calc.CalcolaTool
import dev.pampa.pampai.core.assistant.tools.calc.ConvertiUnitaTool
import dev.pampa.pampai.core.assistant.tools.calc.DataCalcolaTool
import dev.pampa.pampai.core.assistant.tools.calc.FusoOrarioTool
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** I casi di confine della quarta revisione: date, secondi tentativi, comandi rapidi, sveglie. Dati inventati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AzioniConfiniTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val rome: ZoneId = ZoneId.of("Europe/Rome")
  private val monday: LocalDate = LocalDate.of(2026, 12, 21)
  private val baseNow: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0)
  private val asked = mutableListOf<Pair<String, String>>()
  private lateinit var calendar: AospCalendar

  private val weeks = (0L..3L).map {
    ZonedDateTime.of(2026, 12, 22, 17, 0, 0, 0, rome).plusWeeks(it).toInstant().toEpochMilli()
  }

  @Before
  fun setUp() {
    asked.clear()
    calendar = AospCalendar().apply { series(77L, weeks, 3_600_000L) }
    ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendar)
    registerClockActivities()
  }

  private fun registerClockActivities() {
    val pm = shadowOf(app.packageManager)
    val component = ComponentName("com.android.deskclock", "com.android.deskclock.FakeClock")
    pm.addActivityIfNotPresent(component)
    for (action in listOf(AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_DISMISS_ALARM, AlarmClock.ACTION_SET_TIMER,
      AlarmClock.ACTION_SNOOZE_ALARM, AlarmClock.ACTION_DISMISS_TIMER)) {
      pm.addIntentFilterForActivity(component, IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }
  }

  private fun clearStartedActivities() {
    while (shadowOf(app).nextStartedActivity != null) Unit
  }

  private fun args(vararg pairs: Pair<String, Any>) = buildJsonObject {
    pairs.forEach { (k, v) ->
      when (v) {
        is Boolean -> put(k, v)
        is Number -> put(k, v)
        is List<*> -> put(k, JsonArray(v.map { JsonPrimitive(it.toString()) }))
        else -> put(k, v.toString())
      }
    }
  }

  private fun context(
    now: LocalDateTime = baseNow,
    actions: Boolean = true,
    duringConfirm: (Int) -> Unit = {},
  ): Pair<PampaiToolContext, MutableList<Long>> {
    val permissions = mockk<PermissionGate>()
    coEvery { permissions.ensure(any(), *anyVararg()) } returns true
    val reminderTimes = mutableListOf<Long>()
    val reminders = mockk<ReminderRepository>(relaxed = true)
    coEvery { reminders.add(any(), any(), any()) } answers {
      reminderTimes += secondArg<Long>()
      ReminderEntity(id = reminderTimes.size.toLong(), text = firstArg(), atMillis = secondArg(), repeat = "NONE")
    }
    coEvery { reminders.get(1L) } returns ReminderEntity(id = 1L, text = "prova", atMillis = now.plusHours(2).atZone(rome).toInstant().toEpochMilli(), repeat = "NONE")
    coEvery { reminders.list() } returns listOf(ReminderEntity(id = 1L, text = "prova", atMillis = now.plusHours(2).atZone(rome).toInstant().toEpochMilli(), repeat = "NONE"))
    val ctx = mockk<PampaiToolContext>(relaxed = true) {
      every { this@mockk.app } returns this@AzioniConfiniTest.app
      every { this@mockk.zone } returns rome
      every { this@mockk.now } returns { now.atZone(rome).toInstant().toEpochMilli() }
      every { this@mockk.today } returns now.toLocalDate()
      every { this@mockk.nowDateTime } returns now
      every { this@mockk.actionsEnabled } returns actions
      every { this@mockk.permissions } returns permissions
      every { this@mockk.reminders } returns reminders
      every { requireActions() } returns if (actions) null else ToolOutput("off")
      coEvery { confirm(any(), any(), any()) } answers {
        asked += firstArg<String>() to listOfNotNull(secondArg<String>(), thirdArg<String?>()).joinToString(" | ")
        duringConfirm(asked.size)
        if (actions) null else ToolOutput("off")
      }
      coEvery { confirmSafety(any(), any(), any()) } returns null
    }
    return ctx to reminderTimes
  }

  @Test fun eventShowsNotesReminderAndTheActualCalendarBeforeWriting() = runBlocking {
    val (ctx, _) = context(duringConfirm = {
      assertTrue(calendar.writes.isEmpty())
      calendar.primaryId = 8L
      calendar.primaryName = "Sport"
    })
    val tool = EventoCreaTool()
    val fields = args("titolo" to "Lettura", "inizio" to "2027-01-08 08:00", "luogo" to "Biblioteca",
      "note" to "Porta il libro", "promemoria_minuti" to 15)
    val preview = tool.describe(fields, ctx)!!
    tool.run(fields, ctx)
    val question = asked.single().second
    for (value in listOf("Biblioteca", "Porta il libro", "15 minuti prima", "Calendario di prova")) {
      assertTrue(question, question.contains(value))
      assertTrue(preview.detail.orEmpty().contains(value))
    }
    val event = calendar.rows.values.last()
    assertEquals(1L, event.getAsLong(Events.CALENDAR_ID).toLong())
    assertEquals("Porta il libro", event.getAsString(Events.DESCRIPTION))
    assertEquals(15, calendar.reminders.single().getAsInteger(CalendarContract.Reminders.MINUTES).toInt())
  }

  private fun nextAlarm(hour: Int, owner: String = "com.android.deskclock") {
    val manager = checkNotNull(app.getSystemService(AlarmManager::class.java))
    val show = PendingIntent.getActivity(app, 42, Intent("prova.mostra"), PendingIntent.FLAG_IMMUTABLE)
    manager.cancel(show)
    shadowOf(show).setCreatorPackage(owner)
    val at = monday.plusDays(1).atTime(hour, 0).atZone(rome).toInstant().toEpochMilli()
    manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), show)
  }

  private fun onlyAlarmCommand(mode: String): Intent {
    val sent = checkNotNull(shadowOf(app).nextStartedActivity)
    assertEquals(AlarmClock.ACTION_DISMISS_ALARM, sent.action)
    assertEquals(mode, sent.getStringExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE))
    assertTrue(sent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
    assertNull(shadowOf(app).nextStartedActivity)
    return sent
  }

  @Test fun nextAlarmShowsWhenAndWarnsAboutTheRingingAlarm() = runBlocking {
    val (ctx, _) = context()
    nextAlarm(7)
    for (fields in listOf(args(), args("quale" to "prossima"))) {
      asked.clear()
      SvegliaDisattivaTool().run(fields, ctx)
      val question = asked.single().second
      assertTrue(question, question.contains("07:00") && question.contains("domani"))
      assertTrue(question, question.contains("Se una sta già suonando, si spegne quella."))
      onlyAlarmCommand(AlarmClock.ALARM_SEARCH_MODE_NEXT)
    }
  }

  @Test fun changedTimeOrOwnerStopsTheDismissal() = runBlocking {
    for (changeTime in listOf(true, false)) {
      asked.clear()
      nextAlarm(7)
      val (ctx, _) = context(duringConfirm = {
        if (changeTime) nextAlarm(8) else nextAlarm(7, "app.altra")
      })
      val out = SvegliaDisattivaTool().run(args(), ctx)
      assertTrue(asked.single().second.contains("07:00"))
      assertTrue(out.text, out.text.contains("La scelta è cambiata. Non ho spento nulla."))
      assertNull(shadowOf(app).nextStartedActivity)
    }
  }

  @Test fun nextAlarmFromAnotherAppNeedsAnExplicitTime() = runBlocking {
    val (ctx, _) = context()
    nextAlarm(7, "app.altra")
    val tool = SvegliaDisattivaTool()
    assertNull(tool.describe(args(), ctx))
    val out = tool.run(args(), ctx)
    assertTrue(out.text, out.text.contains("che ora"))
    assertTrue(asked.isEmpty())
    assertNull(shadowOf(app).nextStartedActivity)
  }

  @Test fun withoutANextAlarmAskAboutTheRingingOne() = runBlocking {
    val (ctx, _) = context()
    SvegliaDisattivaTool().run(args(), ctx)
    assertEquals("Spegnere la sveglia che sta suonando?", asked.single().second)
    onlyAlarmCommand(AlarmClock.ALARM_SEARCH_MODE_NEXT)
    val (changed, _) = context(duringConfirm = { nextAlarm(7) })
    SvegliaDisattivaTool().run(args(), changed)
    assertNull(shadowOf(app).nextStartedActivity)
  }

  @Test fun explicitAlarmChoicesStillWorkIndependentlyOfTheNextAlarm() = runBlocking {
    val (ctx, _) = context()
    val tool = SvegliaDisattivaTool()
    nextAlarm(6, "app.altra")
    tool.run(args("ora" to "07:15"), ctx)
    val at = onlyAlarmCommand(AlarmClock.ALARM_SEARCH_MODE_TIME)
    assertEquals(7, at.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
    assertEquals(15, at.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    tool.run(args("etichetta" to "Lavoro"), ctx)
    assertEquals("Lavoro", onlyAlarmCommand(AlarmClock.ALARM_SEARCH_MODE_LABEL).getStringExtra(AlarmClock.EXTRA_MESSAGE))
    tool.run(args("quale" to "tutte"), ctx)
    onlyAlarmCommand(AlarmClock.ALARM_SEARCH_MODE_ALL)
    assertEquals(listOf("Spegnere la sveglia delle 07:15?", "Spegnere la sveglia \"Lavoro\"?", "Spegnere tutte le sveglie?"),
      asked.map { it.second })
  }

  @Test fun dismissTimerAsksAboutAllRingingTimersAndSendsNoLabel() = runBlocking {
    val (ctx, _) = context()
    val tool = TimerEliminaTool()
    assertEquals(args(), tool.parameters["properties"])
    for (fields in listOf(args(), args("etichetta" to "Pasta"))) {
      asked.clear()
      val out = tool.run(fields, ctx)
      assertEquals("Fermare i timer che stanno suonando?", asked.single().second)
      val sent = checkNotNull(shadowOf(app).nextStartedActivity)
      assertEquals(AlarmClock.ACTION_DISMISS_TIMER, sent.action)
      assertTrue(sent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
      assertNull(sent.data)
      assertFalse(sent.hasExtra(AlarmClock.EXTRA_MESSAGE))
      assertNull(shadowOf(app).nextStartedActivity)
      assertTrue(out.text, out.text.contains("richiesta inviata") && out.text.contains("effetto non verificabile"))
      assertTrue(out.text, out.text.contains("ancora in corso") && out.text.contains("Orologio"))
    }
  }

  @Test fun snoozeNeedsExplicitMinutes() = runBlocking {
    val (ctx, _) = context()
    val tool = SvegliaPosticipaTool()
    clearStartedActivities()
    val missing = tool.run(args(), ctx)
    assertNull(shadowOf(app).nextStartedActivity)
    assertEquals(ToolOutcome.ERROR, missing.result?.outcome)
    assertTrue(missing.text, missing.text.contains("quanti minuti", ignoreCase = true))
    assertEquals(JsonArray(listOf(JsonPrimitive("minuti"))), tool.parameters["required"])

    tool.run(args("minuti" to 5), ctx)
    val sent = shadowOf(app).nextStartedActivity
    assertEquals(AlarmClock.ACTION_SNOOZE_ALARM, sent.action)
    assertEquals(5, sent.getIntExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, -1))
  }

  /** Punto 1: anno bisestile, 31 mesi corti, cambio ora, fine anno, giorno uguale a oggi, ora passata, spazi strani, cifre non latine, trattini lunghi, tutti gli strumenti e foglio di conferma. */
  @Test
  fun closedGrammarEdgeCasesAndAllTools() = runBlocking {
    // 1. Anno bisestile (incluso salto secolo 2100 -> 2104!)
    assertEquals(LocalDate.of(2028, 2, 29), Dates.parse("29/02", monday))
    assertEquals(LocalDate.of(2028, 2, 29), Dates.parse("29 febbraio", monday))
    assertEquals(LocalDate.of(2028, 2, 29), Dates.parse("29/02", LocalDate.of(2028, 2, 29)))
    assertEquals(LocalDate.of(2032, 2, 29), Dates.parse("29/02", LocalDate.of(2028, 3, 1)))
    assertEquals(LocalDate.of(2104, 2, 29), Dates.parse("29/02", LocalDate.of(2096, 3, 1)))
    assertEquals(LocalDate.of(2028, 2, 29), Dates.parse("martedì 29 febbraio 2028", monday))
    assertEquals(LocalDate.of(2028, 2, 29), Dates.parse("martedì 29", LocalDate.of(2028, 2, 1)))
    assertEquals(LocalDate.of(2027, 3, 29), Dates.parse("lunedì 29", LocalDate.of(2027, 2, 1)))
    for (badLeap in listOf("29/02/2027", "2027-02-29", "29 febbraio 2027", "29.02.2027", "2100-02-29", "29/02/2100", "lunedì 29 febbraio 2028")) {
      assertNull(badLeap, Dates.moment(badLeap, monday))
    }

    // 2. 31 di mesi corti
    for (bad31 in listOf("31/04", "31/06", "31/09", "31/11", "31/02", "30/02", "31 aprile", "31 giugno", "31 settembre", "31 novembre", "2027-04-31", "31.04.2027", "31/04/2027", "sabato 31 aprile 2027")) {
      assertNull(bad31, Dates.moment(bad31, monday))
    }
    assertEquals(LocalDate.of(2027, 3, 31), Dates.parse("mercoledì 31", LocalDate.of(2027, 2, 1)))
    assertNull(Dates.parse("giovedì 31", LocalDate.of(2027, 2, 1)))
    assertEquals(LocalDate.of(2027, 3, 30), Dates.parse("martedì 30", LocalDate.of(2027, 1, 31)))

    // 3. Fine anno
    val dec31 = LocalDate.of(2026, 12, 31)
    assertEquals(LocalDate.of(2027, 1, 1), Dates.parse("domani", dec31))
    assertEquals(LocalDate.of(2027, 1, 2), Dates.parse("dopodomani", dec31))
    assertEquals(LocalDate.of(2027, 1, 1), Dates.parse("1/1", dec31))
    assertEquals(LocalDate.of(2027, 1, 1), Dates.parse("1 gennaio", dec31))
    assertEquals(LocalDate.of(2027, 1, 1), Dates.parse("venerdì", dec31))
    assertEquals(LocalDate.of(2027, 1, 1), Dates.parse("venerdì 1", dec31))
    assertEquals(LocalDate.of(2026, 12, 31), Dates.parse("giovedì", dec31))
    assertEquals(LocalDate.of(2026, 12, 31), Dates.parse("31 dicembre", dec31))
    assertEquals(LocalDate.of(2027, 12, 30), Dates.parse("30 dicembre", dec31))

    // 4. Giorno della settimana uguale a oggi & ora gia' passata
    assertEquals(monday, Dates.parse("lunedì", monday))
    assertEquals(Dates.Moment(monday, LocalTime.of(18, 0)), Dates.moment("lunedì alle 18", monday))
    assertNull(Dates.moment("lunedì prossimo", monday))
    val (ctx9, remTimes) = context(now = baseNow)
    val pastMon = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "lunedì alle 8"), ctx9)
    assertTrue("lunedì alle 8 alle 9 e' passato: ${pastMon.text}", pastMon.text.startsWith("errore") && pastMon.text.contains("passato"))
    assertEquals(true, pastMon.result?.error?.retryable)
    val rollFwd = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "alle 8"), ctx9)
    assertTrue(rollFwd.text, rollFwd.text.contains("2026-12-22 (mar) 08:00"))
    val pastToday = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "oggi alle 8"), ctx9)
    assertTrue(pastToday.text, pastToday.text.startsWith("errore") && pastToday.text.contains("passato"))
    val (ctx12, _) = context(now = LocalDateTime.of(2026, 12, 21, 12, 0))
    val pastDateOnly = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "2026-12-21"), ctx12)
    assertTrue("solo data oggi alle 12 (default 09:00) e' passato: ${pastDateOnly.text}", pastDateOnly.text.startsWith("errore") && pastDateOnly.text.contains("passato"))
    assertEquals(1, remTimes.size)

    // 5. Cambio dell'ora (DST spring forward & fall back)
    val (ctxDstSpring, _) = context(now = LocalDateTime.of(2027, 3, 27, 12, 0))
    val springRem = PromemoriaCreaTool().run(args("testo" to "dst", "quando" to "2027-03-28 02:30"), ctxDstSpring)
    assertTrue(springRem.text, springRem.text.contains("2027-03-28 (dom) 03:30"))
    val springEvtConfirm = EventoCreaTool().describe(args("titolo" to "DST", "inizio" to "2027-03-28 02:30"), ctxDstSpring)
    assertTrue(springEvtConfirm!!.title, springEvtConfirm.title.contains("03:30–04:30"))
    val springInverted = EventoCreaTool().run(args("titolo" to "DST", "inizio" to "2027-03-28 02:30", "fine" to "03:00"), ctxDstSpring)
    assertTrue("02:30->03:30 dopo 03:00 deve rifiutare: ${springInverted.text}", springInverted.text.startsWith("errore"))
    val (ctxDstFall, _) = context(now = LocalDateTime.of(2027, 10, 30, 12, 0))
    val fallRem = PromemoriaCreaTool().run(args("testo" to "dst", "quando" to "2027-10-31 02:30"), ctxDstFall)
    assertTrue(fallRem.text, fallRem.text.contains("2027-10-31 (dom) 02:30"))
    val fallMulti = EventoCreaTool().run(args("titolo" to "Ponte", "inizio" to "2027-10-30", "fine" to "2027-11-01"), ctxDstFall)
    assertEquals(ToolOutcome.COMPLETED, fallMulti.result?.outcome)
    val ponte = calendar.rows.entries.last().value
    assertEquals(3L * 86_400_000L, ponte.getAsLong(Events.DTEND) - ponte.getAsLong(Events.DTSTART))

    // 6. Spazi strani
    assertEquals(Dates.Moment(LocalDate.of(2026, 12, 23), LocalTime.of(18, 30)), Dates.moment("2026-12-23\u00a018:30", monday))
    assertEquals(Dates.Moment(LocalDate.of(2026, 12, 23), LocalTime.of(18, 30)), Dates.moment("2026-12-23\u202f18:30", monday))
    assertEquals(Dates.Moment(LocalDate.of(2026, 12, 23), LocalTime.of(18, 30)), Dates.moment("2026-12-23\t18:30", monday))
    assertEquals(Dates.Moment(LocalDate.of(2026, 12, 23), LocalTime.of(18, 30)), Dates.moment("domani\nalle 18:30", monday.plusDays(1)))
    for (weird in listOf("2026-12-23\u200b18:30", "2026-12-23\u200918:30", "2026-12-23\u200218:30", "2026-12-23\u200318:30", "2026-12-23\u300018:30", "\ufeff2026-12-23 18:30", "2026-12-23 1\u00a08:30")) {
      assertNull("spazio strano non deve dare un'altra data: $weird", Dates.moment(weird, monday))
    }

    // 7. Cifre non latine (arabo, persiano, devanagari, fullwidth, apici)
    for (nonLatin in listOf("٢٠٢٦-١٢-٢٣", "١٨:٣٠", "alle ٧", "٢٣/١٢", "۱۸:۳۰", "۲۰۲۶-۱۲-۲۳", "१८:३०", "२३/१२", "２０２６-１２-２３", "１８:３０", "alle ７", "domani alle ²", "2026-12-23 ١٨:٣٠")) {
      assertNull("cifre non latine devono fallire: $nonLatin", Dates.moment(nonLatin, monday))
    }

    // 8. Trattini lunghi (en-dash, em-dash, minus, non-breaking hyphen)
    for (dash in listOf("2–6 gennaio", "2—6 gennaio", "2−6 gennaio", "2026–12–23", "2026—12—23", "2026−12−23", "2026\u201112\u201123", "18:00–19:00", "18:00—19:00", "lunedì–venerdì", "5 - 10 gennaio")) {
      assertNull("trattini lunghi/intervalli devono fallire: $dash", Dates.moment(dash, monday))
    }

    // 9. Tutti gli usi (9 strumenti + describe + RepeatSheet) su frasi trappola
    val traps = listOf("venerdì 8 mattina", "8.05 pm", "2–6 gennaio", "martedì 22 sera", "domani a mezzanotte", "alle 12 di notte", "2027-02-29", "31/04", "١٨:٣٠", "2026–12–23", "2026-12-23\u200b18:30")
    for (trap in traps) {
      assertTrue("EventiCalendario(da=$trap)", EventiCalendarioTool().run(args("da" to trap), ctx9).text.startsWith("errore"))
      assertTrue("EventoCrea(inizio=$trap)", EventoCreaTool().run(args("titolo" to "T", "inizio" to trap), ctx9).text.startsWith("errore"))
      assertNull("EventoCrea.describe($trap)", EventoCreaTool().describe(args("titolo" to "T", "inizio" to trap), ctx9))
      assertTrue("EventoModifica(data=$trap)", EventoModificaTool().run(args("id" to 77, "data" to trap, "titolo" to "X"), ctx9).text.startsWith("errore"))
      assertTrue("EventoModifica(inizio=$trap)", EventoModificaTool().run(args("id" to 77, "data" to "2026-12-22", "inizio" to trap), ctx9).text.startsWith("errore"))
      assertTrue("EventoElimina(data=$trap)", EventoEliminaTool().run(args("id" to 77, "data" to trap), ctx9).text.startsWith("errore"))
      assertTrue("PromemoriaCrea($trap)", PromemoriaCreaTool().run(args("testo" to "T", "quando" to trap), ctx9).text.startsWith("errore"))
      assertTrue("SvegliaCrea($trap)", SvegliaCreaTool().run(args("ora" to trap), ctx9).text.startsWith("errore"))
      assertNull("SvegliaCrea.describe($trap)", SvegliaCreaTool().describe(args("ora" to trap), ctx9))
      assertTrue("SvegliaDisattiva($trap)", SvegliaDisattivaTool().run(args("ora" to trap), ctx9).text.startsWith("errore"))
      assertTrue("DataCalcola($trap)", DataCalcolaTool().run(args("data" to trap), ctx9).text.startsWith("errore"))
      assertTrue("FusoOrario($trap)", FusoOrarioTool().run(args("luogo" to "Tokyo", "ora" to trap), ctx9).text.startsWith("errore"))
      // RepeatSheet non deve mai inventare una data o un'ora.
      val sheet = RepeatSheet.detail(RepeatDoubt(
        ToolCall("c", "promemoria_crea", args("quando" to trap)),
        listOf(OperationEntity("op", 1, "1", 2, "a", "{}", "promemoria_crea", "{}", true, "COMPLETED", 1, 1)),
      ))
      assertTrue("RepeatSheet($trap) non deve mostrare parentesi con data/ora inventata: $sheet", sheet.endsWith("• un promemoria"))
    }
  }

  /** Punto 3: ogni strumento che scrive lascia davvero riprovare dopo errore di data, senza mai duplicare, e nessun errore post-scrittura e' retryable. */
  @Test
  fun modelCanRetryAllSixWriteToolsAndNeverDuplicate() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      val (ctx, remTimes) = context(now = baseNow)

      // 1. promemoria_crea (data non chiara + data passata -> retry -> riuscito)
      run {
        val attempt = ledger.attempt(1, "q-rem", 10, { true })
        val c1 = ToolCall("r1", "promemoria_crea", args("testo" to "Dentista", "quando" to "martedì 22 sera"))
        val e1 = attempt.prepare(c1)
        val o1 = PromemoriaCreaTool().run(c1.arguments, ctx)
        assertEquals(ToolOutcome.ERROR, o1.result?.outcome)
        assertEquals(true, o1.result?.error?.retryable)
        assertTrue(o1.modelText(4_000, write = true).startsWith("[esito: errore; si può riprovare]"))
        attempt.onOutput(c1, e1, o1)
        assertEquals(0, remTimes.size)
        // Stessi identici argomenti rotti -> bloccati (niente loop infinito)
        val sameBlocked = runCatching { attempt.prepare(c1.copy(id = "r1-dup")) }.exceptionOrNull()
        assertTrue("stessi argomenti rotti bloccati", sameBlocked is PreviousOperationRequiresDecision)
        // Data passata -> ancora retryable
        val c2 = ToolCall("r2", "promemoria_crea", args("testo" to "Dentista", "quando" to "2026-12-21 08:00"))
        val e2 = attempt.prepare(c2)
        val o2 = PromemoriaCreaTool().run(c2.arguments, ctx)
        assertEquals(true, o2.result?.error?.retryable)
        attempt.onOutput(c2, e2, o2)
        assertEquals(0, remTimes.size)
        // Terzo tentativo corretto -> passa e crea 1 solo promemoria
        val c3 = ToolCall("r3", "promemoria_crea", args("testo" to "Dentista", "quando" to "2026-12-22 20:00"))
        val e3 = attempt.prepare(c3)
        val o3 = PromemoriaCreaTool().run(c3.arguments, ctx)
        attempt.onOutput(c3, e3, o3)
        assertEquals(1, remTimes.size)
      }

      // 2. evento_crea
      run {
        asked.clear()
        val beforeCount = calendar.rows.size
        val attempt = ledger.attempt(1, "q-ecrea", 11, { true })
        val c1 = ToolCall("ec1", "evento_crea", args("titolo" to "Visita", "inizio" to "venerdì 8 mattina"))
        val e1 = attempt.prepare(c1)
        val o1 = EventoCreaTool().run(c1.arguments, ctx)
        assertEquals(true, o1.result?.error?.retryable)
        assertTrue(o1.modelText(4_000, write = true).startsWith("[esito: errore; si può riprovare]"))
        attempt.onOutput(c1, e1, o1)
        assertEquals("nessuna conferma ne' scrittura", 0, asked.size)
        assertEquals(beforeCount, calendar.rows.size)
        val c2 = ToolCall("ec2", "evento_crea", args("titolo" to "Visita", "inizio" to "2027-01-08 08:00"))
        val e2 = attempt.prepare(c2)
        val o2 = EventoCreaTool().run(c2.arguments, ctx)
        attempt.onOutput(c2, e2, o2)
        assertEquals(ToolOutcome.COMPLETED, o2.result?.outcome)
        assertEquals(1, asked.size)
        assertEquals(beforeCount + 1, calendar.rows.size)
      }

      // 3. evento_modifica (data non chiara + inizio non chiaro + serie inizio non chiaro -> retry -> riuscito)
      run {
        asked.clear()
        val attempt = ledger.attempt(1, "q-emod", 12, { true })
        val c1 = ToolCall("em1", "evento_modifica", args("id" to 77, "data" to "martedì 22 sera", "titolo" to "Esame"))
        val e1 = attempt.prepare(c1)
        val o1 = EventoModificaTool().run(c1.arguments, ctx)
        assertEquals(true, o1.result?.error?.retryable)
        attempt.onOutput(c1, e1, o1)
        assertEquals(0, asked.size)
        val c2 = ToolCall("em2", "evento_modifica", args("id" to 77, "data" to "2026-12-22", "inizio" to "domani sera"))
        val e2 = attempt.prepare(c2)
        val o2 = EventoModificaTool().run(c2.arguments, ctx)
        assertEquals(true, o2.result?.error?.retryable)
        attempt.onOutput(c2, e2, o2)
        assertEquals(0, asked.size)
        val c3 = ToolCall("em3", "evento_modifica", args("id" to 77, "data" to "2026-12-22", "inizio" to "18:30"))
        val e3 = attempt.prepare(c3)
        val o3 = EventoModificaTool().run(c3.arguments, ctx)
        attempt.onOutput(c3, e3, o3)
        assertEquals(ToolOutcome.COMPLETED, o3.result?.outcome)
        assertEquals(1, asked.size)
      }

      // 4. evento_elimina (data non chiara -> retry -> riuscito)
      run {
        asked.clear()
        val attempt = ledger.attempt(1, "q-edel", 13, { true })
        val c1 = ToolCall("ed1", "evento_elimina", args("id" to 77, "data" to "2026-12-29 (mer)"))
        val e1 = attempt.prepare(c1)
        val o1 = EventoEliminaTool().run(c1.arguments, ctx)
        assertEquals(true, o1.result?.error?.retryable)
        attempt.onOutput(c1, e1, o1)
        assertEquals(0, asked.size)
        val c2 = ToolCall("ed2", "evento_elimina", args("id" to 77, "data" to "2026-12-29"))
        val e2 = attempt.prepare(c2)
        val o2 = EventoEliminaTool().run(c2.arguments, ctx)
        attempt.onOutput(c2, e2, o2)
        assertEquals(ToolOutcome.COMPLETED, o2.result?.outcome)
        assertEquals(1, asked.size)
      }

      // 5. sveglia_crea (ora non chiara -> retry -> riuscito)
      run {
        clearStartedActivities()
        val attempt = ledger.attempt(1, "q-screa", 14, { true })
        val c1 = ToolCall("sc1", "sveglia_crea", args("ora" to "8.05 pm"))
        val e1 = attempt.prepare(c1)
        val o1 = SvegliaCreaTool().run(c1.arguments, ctx)
        assertEquals(true, o1.result?.error?.retryable)
        attempt.onOutput(c1, e1, o1)
        assertNull(shadowOf(app).nextStartedActivity)
        val c2 = ToolCall("sc2", "sveglia_crea", args("ora" to "20:05"))
        val e2 = attempt.prepare(c2)
        val o2 = SvegliaCreaTool().run(c2.arguments, ctx)
        attempt.onOutput(c2, e2, o2)
        assertEquals(ToolOutcome.ACCEPTED, o2.result?.outcome)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(20, started.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(5, started.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
      }

      // 6. sveglia_disattiva (ora non chiara -> retry -> riuscito)
      run {
        clearStartedActivities()
        asked.clear()
        val attempt = ledger.attempt(1, "q-sdis", 15, { true })
        val c1 = ToolCall("sd1", "sveglia_disattiva", args("ora" to "8.05 pm"))
        val e1 = attempt.prepare(c1)
        val o1 = SvegliaDisattivaTool().run(c1.arguments, ctx)
        assertEquals(true, o1.result?.error?.retryable)
        attempt.onOutput(c1, e1, o1)
        assertEquals(0, asked.size)
        assertNull(shadowOf(app).nextStartedActivity)
        val c2 = ToolCall("sd2", "sveglia_disattiva", args("ora" to "20:05"))
        val e2 = attempt.prepare(c2)
        val o2 = SvegliaDisattivaTool().run(c2.arguments, ctx)
        attempt.onOutput(c2, e2, o2)
        assertEquals(1, asked.size)
        assertNotNull(shadowOf(app).nextStartedActivity)
      }

      // 7. CONTROLLO CRITICO INVERSO: errori DOPO la conferma o DOPO una scrittura NON sono MAI retryable e il registro blocca il secondo tentativo!
      run {
        setUp()
        // 7a. Evento sparisce durante la conferma (confirmFresh round 0 -> fresh == Refused)
        val (raceCtx, _) = context(now = baseNow, duringConfirm = {
          calendar.rows[77L]!!.put(Events.DELETED, 1)
          calendar.expandAgain()
        })
        val attempt = ledger.attempt(1, "q-race", 16, { true })
        val c1 = ToolCall("rc1", "evento_elimina", args("id" to 77, "data" to "2026-12-22"))
        val e1 = attempt.prepare(c1)
        val o1 = EventoEliminaTool().run(c1.arguments, raceCtx)
        assertEquals("dopo conferma cambiata non deve essere retryable", false, o1.result?.error?.retryable)
        assertTrue(o1.modelText(4_000, write = true), o1.modelText(4_000, write = true).contains("non ripeterlo da solo"))
        attempt.onOutput(c1, e1, o1)
        val blocked = runCatching { attempt.prepare(ToolCall("rc2", "evento_elimina", args("id" to 77, "data" to "2026-12-29"))) }.exceptionOrNull()
        assertTrue("dopo race in conferma il registro deve bloccare", blocked is PreviousOperationRequiresDecision)
      }

      run {
        setUp()
        // 7b. Rollback dopo scrittura fallita (CalendarOneDate.UNDONE)
        calendar.damage = { instances[77L] = emptyList() }
        val attempt = ledger.attempt(1, "q-undo", 17, { true })
        val c1 = ToolCall("u1", "evento_elimina", args("id" to 77, "data" to "2026-12-22"))
        val e1 = attempt.prepare(c1)
        val o1 = EventoEliminaTool().run(c1.arguments, ctx)
        assertEquals("rollback UNDONE non deve essere retryable", false, o1.result?.error?.retryable)
        attempt.onOutput(c1, e1, o1)
        val blocked = runCatching { attempt.prepare(ToolCall("u2", "evento_elimina", args("id" to 77, "data" to "2026-12-29"))) }.exceptionOrNull()
        assertTrue("dopo UNDONE il registro deve bloccare", blocked is PreviousOperationRequiresDecision)
      }
    } finally {
      db.close()
    }
  }

  /** Punto 3 (osservazione): timer_crea con durata non capita usa ancora ToolOutput.error e blocca il secondo tentativo. */
  @Test
  fun timerCreaBadDurationBlocksRetry() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val (ctx, _) = context(now = baseNow)
      val attempt = OperationLedger(db).attempt(1, "q-timer", 18, { true })
      val c1 = ToolCall("t1", "timer_crea", args("durata" to "un quarto d'ora"))
      val e1 = attempt.prepare(c1)
      val o1 = TimerCreaTool().run(c1.arguments, ctx)
      attempt.onOutput(c1, e1, o1)
      val retryErr = runCatching { attempt.prepare(ToolCall("t2", "timer_crea", args("durata" to "15 minuti"))) }.exceptionOrNull()
      assertNull("timer_crea dopo durata non capita dovrebbe lasciare riprovare, invece: ${retryErr?.message}", retryErr)
    } finally {
      db.close()
    }
  }

  /** Punto 4: sveglie comuni con «e mezzo» che funzionavano in 6e1501a8 ora vanno all'IA (e timer «per il primo»). */
  @Test
  fun quickCommandsLostCommonAlarms() {
    val evening = LocalTime.of(22, 0)
    val lostAlarms = listOf(
      "sveglia alle 6 e mezzo del mattino",
      "sveglia alle 6 e mezzo di mattina",
      "svegliami domattina alle 6 e mezzo",
      "svegliami domani mattina alle 7 e mezzo",
      "sveglia alle 7 e mezzo di sera",
      "sveglia alle 9 e mezzo stasera",
      "sveglia alle 3 e mezzo del pomeriggio",
      "sveglia alle 14 e mezzo",
      "sveglia alle 12 e mezzo",
      "sveglia alle 07 e mezzo",
      "sveglia alle 2 e mezzo di notte",
    )
    val broken = lostAlarms.filter { QuickCommands.match(it, evening) == null }
    assertEquals("sveglie comuni ora perse dai comandi rapidi", emptyList<String>(), broken)
  }

  /** Punto 4/1: QuickCommands bypassa il rifiuto «mezzanotte con un giorno» togliendo «domani» prima di chiamare Dates.parseTime. */
  @Test
  fun quickCommandsMidnightWithTomorrowBypassesClosedGrammar() {
    val evening = LocalTime.of(22, 0)
    val hits = listOf("svegliami domani alle mezzanotte", "metti la sveglia per le mezzanotte domani")
      .mapNotNull { q -> QuickCommands.match(q, evening)?.let { "$q -> ${it.args}" } }
    assertEquals("mezzanotte con domani non deve passare come comando rapido", emptyList<String>(), hits)
  }

  /** Punto 5: quando badArguments fallisce (anche se poi il secondo tentativo riesce!), la ricevuta di errore con il testo grezzo per il modello resta attaccata al messaggio. */
  @Test
  fun badArgumentsReceiptCarriesRawModelInstructionOnMessage() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val repo = ConversationsRepository(app, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      val convId = repo.createConversation("prova", 1L)
      val turn = repo.startTurn(convId, Anchor.Continue, "Ricordami venerdì 8 mattina", AskMode.TEXT, emptyList(), 2L)
      val attempt = OperationLedger(db).attempt(convId, turn.questionId.toString(), turn.assistantId, { true })
      val (ctx, _) = context(now = baseNow)

      // Tentativo 1: data non chiara -> badArguments
      val c1 = ToolCall("p1", "promemoria_crea", args("testo" to "affitto", "quando" to "venerdì 8 mattina"))
      val e1 = attempt.prepare(c1)
      val o1 = PromemoriaCreaTool().run(c1.arguments, ctx)
      attempt.onOutput(c1, e1, o1)

      // Tentativo 2: il modello corregge e riesce!
      val c2 = ToolCall("p2", "promemoria_crea", args("testo" to "affitto", "quando" to "2027-01-08 08:00"))
      val e2 = attempt.prepare(c2)
      val o2 = PromemoriaCreaTool().run(c2.arguments, ctx)
      attempt.onOutput(c2, e2, o2)
      repo.complete(turn.assistantId, "Fatto, promemoria creato per venerdì 8 gennaio alle 8:00.", emptyList())

      val messages = repo.observeMessages(convId).first()
      val assistant = messages.single { it.id == turn.assistantId }
      // ToolResultCards.receiptVisible torna sempre true per isWrite==true e stampa receipt.result.error.message!
      val leaked = assistant.receipts.filter { it.isWrite && it.result.error?.message?.contains("Riscrivila cosi'") == true }
      assertEquals("nessuna ricevuta visibile deve portare istruzioni grezze per il modello: ${leaked.map { it.result.error }}", emptyList<Any>(), leaked)
    } finally {
      db.close()
    }
  }

  /** Punto 1 (altra lettura fuori da Dates): SvegliaCreaTool.days scarta in silenzio giorni abbreviati e imposta sveglia singola. */
  @Test
  fun clockDaysDropsAbbreviatedWeekdaysSilently() = runBlocking {
    clearStartedActivities()
    val (ctx, _) = context(now = baseNow)
    val out = SvegliaCreaTool().run(args("ora" to "07:00", "giorni" to listOf("lun", "mer", "ven")), ctx)
    val intent = shadowOf(app).nextStartedActivity
    assertTrue("giorni abbreviati non devono diventare silenziosamente sveglia una-tantum (out=${out.text}, days=${intent?.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)})",
      out.text.startsWith("errore") || intent?.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)?.size == 3)
  }

  /** Punto 7: regressioni su eventi semplici, promemoria, sveglie, calcoli e comandi rapidi funzionanti. */
  @Test
  fun regressionsCoreFlows() = runBlocking {
    val (ctx, remTimes) = context(now = baseNow)

    // Evento semplice: crea, modifica, elimina
    val created = EventoCreaTool().run(args("titolo" to "Dentista", "inizio" to "2026-12-23 15:00", "durata_minuti" to 45, "luogo" to "Via Finta 1"), ctx)
    assertEquals(ToolOutcome.COMPLETED, created.result?.outcome)
    val eventId = calendar.rows.keys.last()
    val mod = EventoModificaTool().run(args("id" to eventId, "inizio" to "16:30", "titolo" to "Dentista nuovo"), ctx)
    assertEquals(ToolOutcome.COMPLETED, mod.result?.outcome)
    val del = EventoEliminaTool().run(args("id" to eventId), ctx)
    assertEquals(ToolOutcome.COMPLETED, del.result?.outcome)

    // Promemoria (ISO, parlata ammessa, solo giorno -> 09:00 con nota, elenco, elimina anche con azioni spente)
    val r1 = PromemoriaCreaTool().run(args("testo" to "Acqua", "quando" to "2026-12-23 18:30", "ripeti" to "ogni giorno"), ctx)
    assertTrue(r1.text, r1.text.contains("2026-12-23 (mer) 18:30") && r1.text.contains("ogni giorno"))
    val r2 = PromemoriaCreaTool().run(args("testo" to "Pane", "quando" to "venerdì alle 6 e mezza di sera"), ctx)
    assertTrue(r2.text, r2.text.contains("2026-12-25 (ven) 18:30"))
    val r3 = PromemoriaCreaTool().run(args("testo" to "Bolletta", "quando" to "2026-12-24"), ctx)
    assertTrue(r3.text, r3.text.contains("2026-12-24 (gio) 09:00") && r3.text.contains("nessuna ora indicata"))
    assertEquals(3, remTimes.size)
    assertTrue(PromemoriaElencoTool().run(args(), ctx).text.contains("prova"))
    val (ctxOff, _) = context(now = baseNow, actions = false)
    assertTrue(PromemoriaEliminaTool().run(args("id" to 1), ctxOff).text.contains("cancellato"))

    // Sveglie (crea singola + ripetuta, disattiva)
    clearStartedActivities()
    val a1 = SvegliaCreaTool().run(args("ora" to "06:30", "etichetta" to "Lavoro", "giorni" to listOf("feriali")), ctx)
    assertEquals(ToolOutcome.ACCEPTED, a1.result?.outcome)
    val a1Intent = shadowOf(app).nextStartedActivity
    assertEquals(6, a1Intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
    assertEquals(30, a1Intent.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    assertEquals(5, a1Intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)?.size)
    val a2 = SvegliaDisattivaTool().run(args("ora" to "06:30"), ctx)
    assertTrue(a2.text, a2.text.contains("fatto:"))

    // Calcoli (Calcola, ConvertiUnita, FusoOrario, DataCalcola)
    assertTrue(CalcolaTool().run(args("espressione" to "1.500 * 2"), ctx).text.contains("risultato: 3000"))
    assertTrue(ConvertiUnitaTool().run(args("valore" to "1.500", "da" to "m", "a" to "km"), ctx).text.contains("a: 1,5 km"))
    val fuso = FusoOrarioTool().run(args("luogo" to "Tokyo", "ora" to "18:30"), ctx).text
    assertTrue(fuso, fuso.contains("le 18:30 qui sono la'") && fuso.contains("02:30"))
    val data = DataCalcolaTool().run(args("data" to "2026-12-21", "a" to "2026-12-28", "aggiungi_giorni" to 10), ctx).text
    assertTrue(data, data.contains("7 giorni") && data.contains("2026-12-31"))

    // Comandi rapidi: timer, sveglie comuni valide, calcoli; promemoria sempre all'IA
    val night = LocalTime.of(22, 0)
    assertEquals("07:00", QuickCommands.match("svegliami alle 7 di mattina", night)?.args?.get("ora"))
    assertEquals("06:30", QuickCommands.match("sveglia alle 6 e mezza del mattino", night)?.args?.get("ora"))
    assertEquals("01:00", QuickCommands.match("svegliami all'1 di notte", night)?.args?.get("ora"))
    assertEquals("13:00", QuickCommands.match("sveglia all'1 del pomeriggio", night)?.args?.get("ora"))
    assertEquals("15:00", QuickCommands.match("sveglia alle 15", night)?.args?.get("ora"))
    assertEquals("07:15", QuickCommands.match("svegliami domattina alle 7.15", night)?.args?.get("ora"))
    assertNull(QuickCommands.match("ricordami domani alle 18 di chiamare", night))
    assertNull(QuickCommands.match("timer di 10 minuti per il primo", night))
    assertNull(QuickCommands.match("timer di 10 minuti per il secondo", night))
    assertEquals("pasta", QuickCommands.match("timer di 10 minuti per la pasta", night)?.args?.get("etichetta"))
  }
}
