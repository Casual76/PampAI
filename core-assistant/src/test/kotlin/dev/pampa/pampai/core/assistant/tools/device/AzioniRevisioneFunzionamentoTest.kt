package dev.pampa.pampai.core.assistant.tools.device

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.tools.Dates
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Revisione del 21/12: le azioni di Aria sul telefono. Prove che devono diventare rosse, con dati inventati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AzioniRevisioneFunzionamentoTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val zone: ZoneId = ZoneId.of("Europe/Rome")
  private val now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0)
  private val asked = mutableListOf<String>()

  private fun context(): PampaiToolContext {
    val permissions = mockk<PermissionGate>()
    coEvery { permissions.ensure(any(), *anyVararg()) } returns true
    return mockk(relaxed = true) {
      every { this@mockk.app } returns this@AzioniRevisioneFunzionamentoTest.app
      every { this@mockk.zone } returns this@AzioniRevisioneFunzionamentoTest.zone
      every { this@mockk.now } returns { this@AzioniRevisioneFunzionamentoTest.now.atZone(this@AzioniRevisioneFunzionamentoTest.zone).toInstant().toEpochMilli() }
      every { this@mockk.today } returns this@AzioniRevisioneFunzionamentoTest.now.toLocalDate()
      every { this@mockk.nowDateTime } returns this@AzioniRevisioneFunzionamentoTest.now
      every { this@mockk.actionsEnabled } returns true
      every { this@mockk.permissions } returns permissions
      every { requireActions() } returns null
      coEvery { confirm(any(), any(), any()) } answers { asked += listOfNotNull(secondArg<String>(), thirdArg<String?>()).joinToString(" "); null }
    }
  }

  /** Un contatto salvato come fanno quasi tutti in Italia: senza +39. */
  private class PhoneBook : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
      val cursor = MatrixCursor(projection!!)
      when (uri) {
        ContactsContract.Contacts.CONTENT_URI -> cursor.addRow(arrayOf(1L, "Prova Finta"))
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI -> cursor.addRow(arrayOf("333 000 0000", 2, null))
      }
      return cursor
    }
  }

  private lateinit var calendar: AospCalendar
  private val weeks = (0L..3L).map { ZonedDateTime.of(2026, 12, 22, 17, 0, 0, 0, ZoneId.of("Europe/Rome")).plusWeeks(it).toInstant().toEpochMilli() }

  @Before fun setUp() {
    calendar = AospCalendar().apply { series(77L, weeks, 3_600_000L) }
    ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendar)
    ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, PhoneBook())
    // Il telefono di chi scrive ha una SIM italiana.
    shadowOf(app.getSystemService(android.telephony.TelephonyManager::class.java)).setSimCountryIso("it")
  }

  /** D · «Togli la lezione di domani»: una lezione che si ripete ogni settimana. */
  @Test fun deletingOneLessonDoesNotDeleteSeries() = runBlocking {
    val ctx = context()
    val list = EventiCalendarioTool().run(buildJsonObject { put("da", "domani"); put("a", "domani") }, ctx).text
    assertTrue("il modello vede l'id della serie: $list", list.contains("#77"))
    // Senza la data non si tocca niente e si chiede quale; con la data si toglie solo quella.
    val unclear = EventoEliminaTool().run(buildJsonObject { put("id", 77) }, ctx).text
    assertTrue(unclear, unclear.startsWith("errore") && unclear.contains("si ripete") && asked.isEmpty())
    assertEquals(emptyList<String>(), calendar.writes)
    EventoEliminaTool().run(buildJsonObject { put("id", 77); put("data", "2026-12-22") }, ctx)
    assertEquals("restano le altre lezioni", weeks.drop(1), calendar.visible().map { it.second })
    val wholeSeries = calendar.rows[77L]?.getAsInteger(CalendarContract.Events.DELETED) != 0
    val warned = asked.single().contains(Regex("ripet|serie|tutte le", RegexOption.IGNORE_CASE))
    assertTrue("cancellata tutta la serie, e la conferma diceva solo: ${asked.single()}", !wholeSeries || warned)
  }

  /** E · «Segna le ferie dal 2 al 6 gennaio». */
  @Test fun multiDayHolidayKeepsItsEnd() = runBlocking {
    EventoCreaTool().run(buildJsonObject { put("titolo", "Ferie di prova"); put("inizio", "2027-01-02"); put("fine", "2027-01-06") }, context())
    val event = calendar.rows.entries.last().value
    val days = (event.getAsLong(CalendarContract.Events.DTEND) - event.getAsLong(CalendarContract.Events.DTSTART)) / 86_400_000L
    assertEquals("giorni di ferie scritti nel calendario (conferma: ${asked.single()})", 5L, days)
  }

  /** F · Un messaggio WhatsApp a un contatto col numero italiano senza prefisso. */
  @Test fun whatsappNumberKeepsCountry() = runBlocking {
    val component = ComponentName("com.whatsapp", "com.whatsapp.Prova")
    shadowOf(app.packageManager).apply {
      addActivityIfNotPresent(component)
      addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("https") })
    }
    val out = MessaggioPreparaTool().run(buildJsonObject { put("contatto", "Prova Finta"); put("testo", "arrivo"); put("canale", "whatsapp") }, context())
    val opened = checkNotNull(shadowOf(app).nextStartedActivity) { out.text }.data.toString()
    assertTrue("wa.me vuole il numero internazionale, senza 39 e' un numero di un altro Paese: $opened", opened.startsWith("https://wa.me/39333"))
  }

  /** G · Un promemoria «venerdi' alle 6 e mezza» o «venerdi' alle 6 di sera» non puo' diventare le 9 del mattino. */
  @Test fun halfPastSixIsNotNine() {
    val wrong = listOf("venerdi' alle 6 e mezza", "venerdi' alle 6 di sera", "venerdi' alle 18 in punto")
      .map { it to Dates.moment(it, now.toLocalDate())?.let { at -> Dates.resolve(at, now) } }.filter { (_, at) -> at?.hour == 9 }
    assertEquals("ore capite come le 9:00", emptyList<Any>(), wrong)
  }

  /** G2 · La data coi punti: «12.09» diventa l'ora 12:09. */
  @Test fun dottedDateIsNotAnHour() {
    assertEquals(LocalDateTime.of(2027, 9, 12, 18, 30), Dates.moment("12.09.2027 18:30", now.toLocalDate())?.let { at -> Dates.resolve(at, now) })
  }

  /** H · «Quanto fa 1.000 * 3»: il punto e' quello delle migliaia, e il comando rapido risponde da solo, senza il modello. */
  @Test fun thousandsDotIsNotDecimal() = runBlocking {
    val quick = checkNotNull(dev.pampa.pampai.core.assistant.prompt.QuickCommands.match("quanto fa 1.000 * 3"))
    val args = buildJsonObject { quick.args.forEach { (key, value) -> put(key, value) } }
    val out = dev.pampa.pampai.core.assistant.tools.calc.CalcolaTool().run(args, context())
    assertTrue("risposta mostrata alla persona: ${out.text}", out.text.contains("3000"))
  }

  /** I · Il giorno scritto come lo scrive un modello, senza ora: gli ultimi due numeri diventano l'ora, e il giorno diventa oggi. */
  @Test fun dateOnlyReminderIsNotToday() {
    val now = LocalDateTime.of(2026, 12, 21, 10, 0)
    val at = Dates.moment("2026-12-23", now.toLocalDate())?.let { at -> Dates.resolve(at, now) }
    assertTrue("promemoria chiesto per il 23 dicembre, messo: $at", at?.toLocalDate() == java.time.LocalDate.of(2026, 12, 23))
  }

  /** L · «Azioni di Aria» spento: niente parte nelle altre app. I promemoria di PampAI restano permessi (scelta di Alessio). */
  @Test fun actionsSwitchOffStopsActions() = runBlocking {
    val reminders = mockk<dev.pampa.pampai.core.assistant.reminders.ReminderRepository>(relaxed = true)
    var added = 0
    coEvery { reminders.add(any(), any(), any()) } answers {
      added++
      dev.pampa.pampai.core.assistant.db.ReminderEntity(id = 1L, text = "prova", atMillis = 0L, repeat = "NONE")
    }
    val ctx = context()
    every { ctx.actionsEnabled } returns false
    every { ctx.requireActions() } returns dev.antigravity.fluidengine.ai.tools.ToolOutput("spente")
    coEvery { ctx.confirm(any(), any(), any()) } returns dev.antigravity.fluidengine.ai.tools.ToolOutput("spente")
    every { ctx.reminders } returns reminders
    val component = ComponentName("com.whatsapp", "com.whatsapp.Prova")
    shadowOf(app.packageManager).apply {
      addActivityIfNotPresent(component)
      addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("https") })
    }
    val done = mutableListOf<String>()
    PromemoriaCreaTool().run(buildJsonObject { put("testo", "prova"); put("quando", "domani alle 18") }, ctx)
    if (added > 0) done += "promemoria creato"
    MessaggioPreparaTool().run(buildJsonObject { put("contatto", "Prova Finta"); put("testo", "arrivo"); put("canale", "whatsapp") }, ctx)
    shadowOf(app).nextStartedActivity?.let { done += "WhatsApp aperta su ${it.data}" }
    assertEquals("partite con le azioni spente", listOf("promemoria creato"), done)
  }
}
