package dev.pampa.pampai.core.assistant.tools.device

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.assist.CALLER
import dev.pampa.pampai.core.assistant.assist.CALLER_AUTH
import dev.pampa.pampai.core.assistant.assist.CALLER_LABEL
import dev.pampa.pampai.core.assistant.assist.FakeBridge
import dev.pampa.pampai.core.assistant.assist.appSet
import dev.pampa.pampai.core.assistant.db.ReminderEntity
import dev.antigravity.fluidengine.ai.tools.modelText
import dev.pampa.pampai.core.assistant.music.MusicItem
import dev.pampa.pampai.core.assistant.music.NowPlaying
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.prompt.QuickCommands
import dev.pampa.pampai.core.assistant.reminders.ReminderRepository
import dev.pampa.pampai.core.assistant.tools.ACTIONS_OFF
import dev.pampa.pampai.core.assistant.tools.PampaiGroup
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** «Azioni di Aria» spento, i promemoria che restano, e il numero giusto per WhatsApp. Dati inventati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AzioniSpenteTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val rome: ZoneId = ZoneId.of("Europe/Rome")

  private fun context(actions: Boolean, now: LocalDateTime = LocalDateTime.of(2026, 12, 21, 9, 0), language: Locale = Locale.ITALY): PampaiToolContext {
    val off = ToolOutput(ACTIONS_OFF)
    val permissions = mockk<PermissionGate>()
    coEvery { permissions.ensure(any(), *anyVararg()) } returns true
    return mockk(relaxed = true) {
      every { this@mockk.app } returns this@AzioniSpenteTest.app
      every { this@mockk.zone } returns rome
      every { this@mockk.locale } returns language
      every { this@mockk.now } returns { now.atZone(rome).toInstant().toEpochMilli() }
      every { this@mockk.today } returns now.toLocalDate()
      every { this@mockk.nowDateTime } returns now
      every { this@mockk.actionsEnabled } returns actions
      every { this@mockk.permissions } returns permissions
      every { requireActions() } returns if (actions) null else off
      coEvery { confirm(any(), any(), any()) } returns if (actions) null else off
      coEvery { confirmOnScreen(any(), any(), any()) } returns if (actions) null else off
      coEvery { confirmSafety(any(), any(), any()) } returns null
      coEvery { memory.currentVaultProblem() } returns null
      every { fluidify.installed } returns true
      coEvery { fluidify.nowPlaying() } returns NowPlaying(MusicItem("prova", "Brano finto", null, null, false, null), true, 0L, 0L, false, 0, 1, 0)
    }
  }

  private fun args(vararg pairs: Pair<String, Any>) = JsonObject(pairs.associate { (key, value) -> key to if (value is Number) JsonPrimitive(value) else JsonPrimitive(value.toString()) })

  /** Con questi argomenti ogni strumento farebbe davvero qualcosa. Uno strumento nuovo che ne ha bisogno va aggiunto qui. */
  private val working: Map<String, JsonObject> = mapOf(
    "sveglia_crea" to args("ora" to "07:00"), "sveglia_disattiva" to args("quale" to "tutte"), "timer_crea" to args("durata" to "10 minuti"),
    "evento_crea" to args("titolo" to "Prova", "inizio" to "domani alle 15"), "evento_modifica" to args("id" to 1, "titolo" to "Prova"), "evento_elimina" to args("id" to 1),
    "chiama" to args("numero" to "333 000 0000"), "messaggio_prepara" to args("numero" to "333 000 0000", "testo" to "arrivo"),
    "email_prepara" to args("testo" to "arrivo"), "condividi" to args("testo" to "prova"), "notifica_chiudi" to args("tutte" to "true"),
    "media_sistema" to args("azione" to "pausa"), "torcia" to args("stato" to "on"), "volume" to args("livello" to "50"),
    "modalita_suoneria" to args("modo" to "normale"), "luminosita" to args("livello" to "50"), "rotazione" to args("modo" to "auto"),
    "non_disturbare" to args("stato" to "on"), "apri_app" to args("nome" to "orologio"), "apri_url" to args("url" to "https://example.org"),
    "apri_impostazioni" to args("sezione" to "wifi"), "dimentica" to args("testo" to "prova"), "musica_riproduci" to args("cosa" to "prova"),
    "musica_controllo" to args("azione" to "pausa"), "musica_shuffle_ripeti" to args("shuffle" to "true"), "musica_volume" to args("livello" to "50"),
    // Questi agiscono anche senza argomenti.
    "sveglia_posticipa" to args("minuti" to 5), "timer_elimina" to args(), "musica_radio" to args(), "musica_salva" to args(), "musica_apri" to args(),
  )

  /** Gli strumenti che agiscono anche con l'interruttore spento, e perche'. Aggiungerne uno e' una scelta di Alessio. */
  private val exceptions: Map<String, String> = mapOf(
    "promemoria_crea" to "i promemoria di PampAI restano sempre permessi (decisione del 21/12/2026)",
    "promemoria_elimina" to "come sopra; la conferma si chiede lo stesso",
    "ricorda" to "scrive solo nella memoria di Aria, non agisce sul telefono; quando serve chiede conferma",
  )

  private fun ignoring(tools: List<AiTool<PampaiToolContext>>): List<String> = runBlocking {
    tools.filter { it.isAction && it.name !in exceptions }.mapNotNull { tool ->
      while (shadowOf(app).nextStartedActivity != null) Unit
      val out = tool.run(working[tool.name] ?: JsonObject(emptyMap()), context(actions = false))
      val opened = shadowOf(app).nextStartedActivity
      if (out.text == ACTIONS_OFF && opened == null) null else "${tool.name}: ${out.text}${opened?.let { " (aperto $it)" } ?: ""}"
    }
  }

  @Test fun everyActionObeysTheSwitch() {
    val tools = RegistryHolder().catalog.value.rawLocal
    assertTrue("l'elenco degli strumenti non e' vuoto", tools.count { it.isAction } > 20)
    val actions = tools.filter { it.isAction && it.name !in exceptions }
    assertEquals("uno strumento nuovo va provato con argomenti veri", emptySet<String>(), actions.map { it.name }.toSet() - working.keys)
    actions.forEach { tool ->
      val known = (tool.parameters["properties"] as JsonObject).keys
      assertEquals("${tool.name}: argomenti che non esistono", emptySet<String>(), working.getValue(tool.name).keys - known)
    }
    assertEquals("strumenti che ignorano «Azioni di Aria»", emptyList<String>(), ignoring(tools))
    assertEquals("eccezioni che non esistono piu'", emptySet<String>(), exceptions.keys - tools.filter { it.isAction }.map { it.name }.toSet())
  }

  /** Gli strumenti delle app collegate: l'azione non deve nemmeno arrivare all'altra app. */
  @Test fun connectedAppsObeyTheSwitchToo() = runBlocking {
    val bridge = FakeBridge()
    val tools = appSet(CALLER, CALLER_AUTH, "meteo", CALLER_LABEL, bridge).tools.filter { it.isAction }
    assertTrue(tools.isNotEmpty())
    tools.forEach { tool ->
      tool.run(JsonObject(emptyMap()), context(actions = false), ToolExecution("op-${tool.name}"))
      assertEquals(tool.name, emptyList<Any>(), bridge.runs.toList())
      tool.run(JsonObject(emptyMap()), context(actions = true), ToolExecution("op2-${tool.name}"))
      assertEquals("con le azioni accese invece parte", 1, bridge.runs.size)
      bridge.runs.clear()
    }
  }

  @Test fun quickCommandsObeyTheSwitchToo() = runBlocking {
    val tools = RegistryHolder().catalog.value.rawLocal.associateBy { it.name }
    val phrases = listOf("timer di 10 minuti", "svegliami alle 7 di mattina", "accendi la torcia", "alza il volume", "metti il silenzioso", "attiva non disturbare", "apri il calendario", "metti in pausa la musica")
    for (phrase in phrases) {
      val match = checkNotNull(QuickCommands.match(phrase, java.time.LocalTime.of(9, 0))) { phrase }
      assertTrue(phrase, match.acts)
      val out = tools.getValue(match.tool!!).run(JsonObject(match.args.mapValues { JsonPrimitive(it.value) }), context(actions = false))
      assertEquals(phrase, ACTIONS_OFF, out.text)
      assertNull(phrase, shadowOf(app).nextStartedActivity)
    }
  }

  @Test fun aNewActionThatForgetsTheSwitchIsCaught() {
    val careless = object : AiTool<PampaiToolContext> {
      override val name = "strumento_distratto"
      override val group = PampaiGroup.SISTEMA
      override val description = "prova"
      override val parameters = Schema.obj(emptyMap())
      override val isAction = true
      override suspend fun run(args: JsonObject, ctx: PampaiToolContext) = ToolOutput("fatto: qualcosa")
    }
    assertEquals(listOf("strumento_distratto: fatto: qualcosa"), ignoring(listOf(careless)))
  }

  // I promemoria.

  private fun reminders(ctx: PampaiToolContext): Pair<ReminderRepository, MutableList<Long>> {
    val times = mutableListOf<Long>()
    val repository = mockk<ReminderRepository>(relaxed = true)
    coEvery { repository.add(any(), any(), any()) } answers { times += secondArg<Long>(); ReminderEntity(id = 1L, text = "prova", atMillis = secondArg(), repeat = "NONE") }
    coEvery { repository.get(1L) } returns ReminderEntity(id = 1L, text = "prova", atMillis = 0L, repeat = "NONE")
    every { ctx.reminders } returns repository
    return repository to times
  }

  @Test fun remindersWorkWithActionsOff() = runBlocking {
    val ctx = context(actions = false)
    val (repository, times) = reminders(ctx)
    PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "domani alle 18"), ctx)
    assertEquals(1, times.size)
    PromemoriaEliminaTool().run(args("id" to 1), ctx)
    coVerify(exactly = 1) { ctx.confirmSafety("promemoria_elimina", any(), any()) }
    coVerify(exactly = 1) { repository.remove(1L) }
  }

  @Test fun reminderWithoutAnHourSaysNine() = runBlocking {
    val ctx = context(actions = true)
    val (_, times) = reminders(ctx)
    val out = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "2026-12-23"), ctx).text
    assertEquals(LocalDateTime.of(2026, 12, 23, 9, 0).atZone(rome).toInstant().toEpochMilli(), times.single())
    assertTrue(out, out.contains("nessuna ora indicata: messo alle 09:00"))
    val exact = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "2026-12-23 alle 9"), ctx).text
    assertTrue(exact, !exact.contains("nessuna ora"))
    assertTrue(PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "domani sera"), ctx).text.startsWith("errore"))
    assertEquals(2, times.size)
  }

  /** Una data non chiara non fa partire niente: il modello la riscrive e il registro lascia passare il secondo tentativo. */
  @Test fun anUnclearDateCanBeWrittenAgain() = runBlocking {
    val ctx = context(actions = true)
    val (_, times) = reminders(ctx)
    val db = androidx.room.Room.inMemoryDatabaseBuilder(app, dev.pampa.pampai.core.assistant.db.PampaiDatabase::class.java).build()
    try {
      val attempt = dev.pampa.pampai.core.assistant.receipts.OperationLedger(db).attempt(1, "domanda", 2, { true })
      val tools = listOf(
        Triple(PromemoriaCreaTool(), args("testo" to "prova", "quando" to "martedì 22 sera"), args("testo" to "prova", "quando" to "2026-12-22 20:00")),
        Triple(EventoCreaTool(), args("titolo" to "prova", "inizio" to "venerdì 8 mattina"), args("titolo" to "prova", "inizio" to "2027-01-08 08:00")),
        Triple(SvegliaCreaTool(), args("ora" to "8.05 pm"), args("ora" to "20:05")),
      )
      for ((tool, unclear, clear) in tools) {
        val first = dev.antigravity.fluidengine.ai.provider.ToolCall("prima-${tool.name}", tool.name, unclear)
        val execution = attempt.prepare(first)
        val out = tool.run(unclear, ctx)
        assertTrue(out.text, out.text.startsWith("errore") && (out.text.contains("2026-12-23 18:30") && out.text.contains("lunedì 21 dicembre 2026 (2026-12-21)") || out.text.contains("Riscrivila cosi': 18:30")))
        assertTrue(out.modelText(4_000), out.modelText(4_000).startsWith("[esito: errore; si può riprovare]"))
        attempt.onOutput(first, execution, out)
        // Prima della correzione qui il registro fermava tutto: «un'azione forse era gia' partita».
        attempt.prepare(dev.antigravity.fluidengine.ai.provider.ToolCall("seconda-${tool.name}", tool.name, clear))
      }
      assertEquals("nessun promemoria dalla data non chiara", 0, times.size)
      PromemoriaCreaTool().run(tools[0].third, ctx)
      assertEquals(LocalDateTime.of(2026, 12, 22, 20, 0).atZone(rome).toInstant().toEpochMilli(), times.single())
    } finally { db.close() }
  }

  /** La data che stampano i promemoria, creati ed elencati, vale per crearne un altro alla stessa ora. */
  @Test fun printedReminderDatesAreReadBack() = runBlocking {
    val ctx = context(actions = true)
    val (repository, times) = reminders(ctx)
    val at = LocalDateTime.of(2027, 1, 8, 8, 5).atZone(rome).toInstant().toEpochMilli()
    coEvery { repository.list() } returns listOf(ReminderEntity(id = 1L, text = "prova", atMillis = at, repeat = "NONE"))
    val created = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "2027-01-08 08:05"), ctx).text
    val printed = listOf(created.substringAfter("quando: ").lines().first(), PromemoriaElencoTool().run(args(), ctx).text.substringAfter("#1 ").substringBefore(" · "))
    for (text in printed) PromemoriaCreaTool().run(args("testo" to "prova", "quando" to text), ctx).let { assertTrue("$text: ${it.text}", it.text.contains("promemoria creato")) }
    assertEquals(listOf(at, at, at), times)
  }

  /** Dove serve solo il giorno l'esempio non ha un'ora: il modello ne aggiungerebbe una finta. */
  @Test fun dayArgumentsAreTaughtWithoutAnHour() = runBlocking {
    val ctx = context(actions = true)
    val calculate = dev.pampa.pampai.core.assistant.tools.calc.DataCalcolaTool()
    val errors = listOf(EventiCalendarioTool().run(args("da" to "boh"), ctx), EventiCalendarioTool().run(args("a" to "boh"), ctx), calculate.run(args("data" to "boh"), ctx), calculate.run(args("data" to "oggi", "a" to "boh"), ctx))
    for (out in errors) assertTrue(out.text, out.text.contains("2026-12-23 (AAAA-MM-GG)") && !out.text.contains("HH:MM") && !out.text.contains("18:30"))
  }

  /** Tutti i giorni o nessuna sveglia: un giorno non capito non trasforma una sveglia ripetuta in una singola. */
  @Test fun alarmDaysAreAllUnderstoodOrNothingStarts() = runBlocking {
    val component = android.content.ComponentName("com.android.deskclock", "com.android.deskclock.Prova")
    shadowOf(app.packageManager).apply {
      addActivityIfNotPresent(component)
      addIntentFilterForActivity(component, android.content.IntentFilter(android.provider.AlarmClock.ACTION_SET_ALARM).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT) })
    }
    val ctx = context(actions = true)
    fun alarm(vararg days: String) = runBlocking { SvegliaCreaTool().run(JsonObject(mapOf("ora" to JsonPrimitive("07:00"), "giorni" to kotlinx.serialization.json.JsonArray(days.map { JsonPrimitive(it) }))), ctx) }
    fun started() = shadowOf(app).nextStartedActivity?.let { it.getIntegerArrayListExtra(android.provider.AlarmClock.EXTRA_DAYS)?.toList().orEmpty() }
    val expected = mapOf(
      listOf("lun", "mer", "ven") to listOf(2, 4, 6), listOf("lunedì", "Martedi'", "gio.") to listOf(2, 3, 5), listOf("feriali") to listOf(2, 3, 4, 5, 6), listOf("weekend") to listOf(7, 1),
      listOf("tutti i giorni") to listOf(2, 3, 4, 5, 6, 7, 1), listOf("sab", "sabato") to listOf(7), emptyList<String>() to emptyList(), listOf("") to emptyList(),
    )
    for ((days, ids) in expected) { alarm(*days.toTypedArray()); assertEquals("$days", ids, started()) }
    for (days in listOf(listOf("lun", "boh"), listOf("lunedi' e mercoledi'"), listOf("mon"), listOf("lun–ven"), listOf("domani"), listOf("?"))) {
      val out = alarm(*days.toTypedArray())
      assertTrue("$days: ${out.text}", out.text.contains("giorni non chiari") && out.result?.error?.retryable == true)
      assertNull("$days: nessuna sveglia", started())
    }
  }

  /** Il modello deve sapere come scrivere: ogni argomento con un giorno o un'ora lo dice, e in poche parole. */
  @Test fun everyDateArgumentSaysHowToWriteIt() {
    val fields = calendarTools().associate { it.name to it.parameters } + listOf(PromemoriaCreaTool(), SvegliaCreaTool(), SvegliaDisattivaTool(), dev.pampa.pampai.core.assistant.tools.calc.DataCalcolaTool(), dev.pampa.pampai.core.assistant.tools.calc.FusoOrarioTool()).associate { it.name to it.parameters }
    var seen = 0
    for ((tool, schema) in fields) for ((name, field) in schema["properties"] as JsonObject) {
      if (name !in setOf("da", "a", "data", "inizio", "fine", "quando", "ora")) continue
      seen++
      val text = field.toString()
      assertTrue("$tool.$name: $text", text.contains("AAAA-MM-GG") || text.contains("HH:MM"))
      assertTrue("$tool.$name non deve suggerire frasi: $text", listOf("domani", "lunedi", "venerdi", "alle ").none { it in text })
    }
    assertEquals(13, seen)
  }

  /** Il 28 marzo 2027 alle 2:30 non esiste: la risposta dice l'ora in cui suona davvero. */
  @Test fun reminderInTheDaylightSavingGapSaysTheRealHour() = runBlocking {
    val ctx = context(actions = true, now = LocalDateTime.of(2027, 3, 27, 12, 0))
    reminders(ctx)
    val out = PromemoriaCreaTool().run(args("testo" to "prova", "quando" to "domani alle 2:30"), ctx).text
    assertTrue(out, out.contains("2027-03-28 (dom) 03:30"))
  }

  // WhatsApp.

  private fun countries(sim: String, network: String) = shadowOf(app.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).run { setSimCountryIso(sim); setNetworkCountryIso(network) }

  /** Il numero a cui si apre WhatsApp; `null` se si apre senza destinatario, e allora la risposta deve dirlo. */
  private fun number(typed: String, language: Locale = Locale.ITALY): String? = runBlocking {
    val component = ComponentName("com.whatsapp", "com.whatsapp.Prova")
    shadowOf(app.packageManager).apply {
      addActivityIfNotPresent(component)
      addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("https") })
    }
    val out = MessaggioPreparaTool().run(args("numero" to typed, "testo" to "arrivo", "canale" to "whatsapp"), context(actions = true, language = language)).text
    val opened = checkNotNull(shadowOf(app).nextStartedActivity) { out }.data!!
    assertEquals("arrivo", opened.getQueryParameter("text"))
    opened.lastPathSegment.also { assertEquals(out, it == null, out.contains("SENZA destinatario")) }
  }

  @Test fun whatsappNumbersGetTheRightCountry() {
    countries("it", "fr")
    assertEquals("la SIM vince sulla rete", "393330000000", number("333 000 0000"))
    assertEquals("393330000000", number("333-000.0000"))
    assertEquals("il fisso tiene lo zero", "390550000000", number("055 0000000"))
    assertEquals("393330000000", number("+39 333 000 0000"))
    assertEquals("393330000000", number("0039 333 000 0000"))
    assertEquals("un altro Paese resta com'e'", "447400000000", number("+44 7400 000000"))
    assertEquals("447400000000", number("0044 7400 000000"))
    assertNull("un numero breve non e' di nessun Paese", number("4040"))
    // Dalla revisione: meglio nessun destinatario di uno sbagliato.
    assertNull("+0039 non e' un prefisso", number("+0039 333 000 0000"))
    assertEquals("393331234567", number("0-039 333 123 4567"))
    assertEquals("393331234567", number("0 039 333 1234567"))
    assertNull("300 non e' un cellulare italiano: prima partiva 1234567", number("0 039 300 1234567"))
    assertNull("un prefisso che non esiste", number("+999 000 0000"))
    assertNull(number("+39 12"))
    assertNull(number("00"))
    assertEquals("l'interno non conta", "393330000000", number("+39 333 000 0000 ext 12"))
    assertEquals("393330000000", number("39 333 000 0000"))
    assertEquals("442079460958", number("+44 (0)20 7946 0958"))
    assertEquals("393330000000", number("(+39) 333 000 0000"))
    countries("", "fr")
    assertEquals("senza SIM, la rete", "33600000000", number("06 00 00 00 00", Locale.ITALY))
    countries("", "")
    assertEquals("senza rete, la lingua", "393330000000", number("333 000 0000", Locale.ITALY))
    assertNull("senza Paese non si indovina", number("333 000 0000", Locale.ITALIAN))
  }
}
