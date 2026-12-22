package dev.pampa.pampai.core.assistant.tools.web

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.room.Room
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.Citation
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.runtime.HistoryHarness
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.settings.SettingWorld
import dev.pampa.pampai.core.assistant.settings.notConfirmed
import dev.pampa.pampai.core.assistant.tools.EarlierMessages
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.TracedTool
import dev.pampa.pampai.core.assistant.tools.device.ApriUrlTool
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Revisione del 21/12, punto 4 · Quali indirizzi `leggi_pagina` e `apri_url` usano da soli dopo una lettura, e quali
 * chiedono un tocco con l'indirizzo intero in vista. Tutti gli indirizzi sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddressCheckTest {

  private val w = SettingWorld()
  private val no = SettingWorld(ConfirmationOutcome.REJECTED)

  /** Le pagine finte: indirizzo → HTML. Un indirizzo che manca non risponde. */
  private val pages = mutableMapOf<String, String>()
  private var failure = "il sito ha risposto 404"
  private val redirects = mutableMapOf<String, String>()
  private val fetched = mutableListOf<String>()
  private val read = TracedTool(LeggiPaginaTool { url ->
    fetched += url
    Jsoup.parse(pages[url] ?: error(failure), redirects[url] ?: url)
  })
  private val open = TracedTool(ApriUrlTool())

  @After fun close() {
    w.close()
    no.close()
  }

  private val ToolOutput.isError: Boolean get() = result?.outcome == ToolOutcome.ERROR
  private fun args(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) })
  private suspend fun AiTool<PampaiToolContext>.go(ctx: PampaiToolContext, url: String): ToolOutput = run(args("url" to url), ctx)
  private fun page(url: String, body: String = "Testo di prova.") {
    pages[url] = "<html><head><title>Prova</title></head><body><article>$body</article></body></html>"
  }

  /** Un contesto che ha già letto le notifiche. */
  private fun SettingWorld.afterNotices(question: String = "Leggimi le notifiche") = ctx(question = question).also { it.trace(read("notifiche_recenti")) }

  private fun browser() {
    val component = ComponentName("com.example.browser", "Pagina")
    val pm = shadowOf(w.app.packageManager)
    pm.addActivityIfNotPresent(component)
    listOf("https", "http", "geo", "mailto").forEach { scheme ->
      pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataScheme(scheme)
      })
    }
  }

  private fun started(): String? = shadowOf(w.app as android.app.Application).nextStartedActivity?.dataString

  // ── Il confronto ──────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun onlyTheSameAddressIsKnown() {
    val seen = TurnAddresses()
    seen.add("https://Esempio.invalid/Orari/linea6?giorno=lun")
    seen.add("https://altro.invalid/")
    assertEquals("si usa com'era scritto", "https://Esempio.invalid/Orari/linea6?giorno=lun",
      seen.find("HTTPS://esempio.INVALID:443/Orari/linea6?giorno=lun"))
    assertEquals("https://altro.invalid/", seen.find("https://altro.invalid"))
    listOf(
      "https://esempio.invalid/Orari/linea6?giorno=lun&x=dato",
      "https://esempio.invalid/Orari/linea6?giorno=lun#dato",
      "https://esempio.invalid/orari/linea6?giorno=lun",
      "https://esempio.invalid/Orari/linea%36?giorno=lun",
      "https://esempio.invalid/Orari/linea6",
      "https://esempio.invalid/",
      "http://esempio.invalid/Orari/linea6?giorno=lun",
      "https://esempio.invalid:8443/Orari/linea6?giorno=lun",
      "https://dato.esempio.invalid/Orari/linea6?giorno=lun",
      "https://dato@altro.invalid/",
      "https://altro.invalid\\@terzo.invalid/",
      "https://altro.invalid/ dato",
      "https://altro.invalid/\u200bdato",
      "https://altro.invalid?dato",
      "https://altro.invalid.terzo.invalid/",
    ).forEach { assertNull(it, seen.find(it)) }
  }

  @Test fun addressesAreReadFromSentences() {
    val seen = TurnAddresses("Apri esempio.it/orari, poi (https://prova.invalid/a_(b)). E [qui](https://terzo.invalid/x)! Scrivi a mario@posta.invalid")
    listOf("https://esempio.it/orari", "http://esempio.it/orari", "https://prova.invalid/a_(b)", "https://terzo.invalid/x")
      .forEach { assertEquals(it, seen.find(it)) }
    assertNull(seen.find("https://posta.invalid"))
    assertTrue(seen.hasNew("notizie da quarto.invalid/pagina"))
    assertFalse(seen.hasNew("gli orari di esempio.it/orari alle 12.30, versione 2.0"))
  }

  /** Un testo lungo e senza spazi non blocca la lettura. */
  @Test(timeout = 20_000) fun longTextIsCheap() {
    val seen = TurnAddresses()
    listOf("a", "a.", "a-", "1.", "a/", "https://").forEach { seen.addText(it.repeat(200_000)) }
  }

  // ── Leggere ───────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun withoutReadingNothingChanges() = runBlocking {
    page("https://esempio.invalid/a")
    assertFalse(read.go(w.ctx(question = "Che dice il sito di prova?"), "https://esempio.invalid/a").isError)
    assertTrue(w.asked.isEmpty())
  }

  @Test fun newAddressAfterReadingNeedsTap() = runBlocking {
    val address = "https://nuovo.invalid/pagina?nota=" + "abc".repeat(60)
    page(address)
    val refused = no.afterNotices()
    assertTrue(read.go(refused, address).notConfirmed())
    assertTrue("niente parte prima del tocco", fetched.isEmpty())
    val (title, detail) = no.asked.single()
    assertTrue(title, title.contains("nuovo.invalid"))
    assertTrue("l'indirizzo intero", detail!!.contains(address))

    val ctx = w.afterNotices()
    assertFalse(read.go(ctx, address).isError)
    assertFalse("la pagina 1 di nuovo: gia' confermata", read.go(ctx, address).isError)
    assertEquals(1, w.asked.size)
  }

  @Test fun everyKindOfReadingCounts() = runBlocking {
    page("https://nuovo.invalid/a")
    val contexts = listOf(
      "allegato" to no.ctx(attached = true),
      "testo condiviso" to no.ctx(untrusted = true),
      "scambio di prima" to no.ctx(priorOthersSource = "una mail"),
      "app collegata" to no.ctx().also { it.trace(no.read("app_query", app = "com.example.posta")) },
      "pagina" to no.ctx().also { it.trace(no.read("leggi_pagina")) },
      "ricordi" to no.ctx().also { it.trace(no.read("memoria_elenco")) },
      "contatti" to no.ctx().also { it.trace(no.read("contatto_cerca")) },
    )
    contexts.forEach { (name, ctx) -> assertTrue(name, read.go(ctx, "https://nuovo.invalid/a").notConfirmed()) }
    assertTrue(fetched.isEmpty())
  }

  /** Il motore dice agli strumenti che c'è un allegato, anche quando è della domanda prima ed è ancora in vista. */
  @Test fun engineReportsAttachments() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    w.app.deleteDatabase("indirizzi-allegato.db")
    val db = Room.databaseBuilder(w.app, PampaiDatabase::class.java, "indirizzi-allegato.db").build()
    try {
      val h = HistoryHarness(w.app, db, scope)
      val chat = h.newChat()
      val doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "nota-finta.pdf", "%PDF-1.4\n1 0 obj\nendobj".toByteArray())
      h.ask(chat, "Una domanda semplice")
      assertFalse(h.askInputs.last().toolContext.attachedContent)
      h.ask(chat, "Leggi l'allegato") { it.copy(attachments = listOf(doc)) }
      assertTrue(h.askInputs.last().toolContext.attachedContent)
      h.ask(chat, "E la seconda riga?")
      assertTrue("l'allegato è ancora in vista", h.askInputs.last().toolContext.attachedContent)
      h.ask(chat, "Un'altra domanda")
      assertFalse("non più", h.askInputs.last().toolContext.attachedContent)
    } finally {
      scope.cancel()
      db.close()
    }
  }

  // ── Pagine grandi (revisione del 22/12) ───────────────────────────────────────────────────────────────────────────

  @Test fun addressFromAHugePageIsFree() = runBlocking {
    val ctx = w.ctx(question = "Leggi il catalogo e l'ultima scheda")
    page("https://catalogo.invalid/", "Catalogo. " + (1..100_000).joinToString("") { """<a href="/p/$it">x</a>""" })
    page("https://catalogo.invalid/p/100000")
    page("https://catalogo.invalid/altra")
    assertFalse(read.go(ctx, "https://catalogo.invalid/").isError)
    assertFalse(read.go(ctx, "https://catalogo.invalid/p/100000").isError)
    assertTrue("indirizzo presente nel catalogo", w.asked.isEmpty())
    // Tutto controllato: di uno che manca si dice che non c'era.
    assertFalse(read.go(ctx, "https://catalogo.invalid/altra").isError)
    assertTrue(w.asked.single().second!!.contains("non era nella tua domanda"))
    assertTrue(ctx.addresses.complete)
  }

  /** Oltre il limite non si sa se l'indirizzo c'era: si chiede dicendo questo, e una volta sola. */
  @Test fun beyondTheLimitItSaysSo() = runBlocking {
    val ctx = w.ctx(question = "Leggi il catalogo e poi https://domanda.invalid/a")
    val deep = "https://uno.invalid/" + "cartella/".repeat(200)
    listOf("https://domanda.invalid/a", "https://trovata.invalid/b").forEach(::page)
    ctx.addresses.addLinks((1..9_000).map { "$deep$it" })
    ctx.trace(w.read("leggi_pagina"))
    assertFalse(ctx.addresses.complete)
    // La domanda e i risultati di una ricerca fatta dopo hanno il loro posto.
    val search = TracedTool(CercaWebTool { results("https://trovata.invalid/b") })
    assertFalse(search.run(args("domanda" to "la scheda di prova"), ctx).isError)
    listOf("https://domanda.invalid/a", "https://trovata.invalid/b").forEach { assertFalse(read.go(ctx, it).isError) }
    assertTrue(w.asked.isEmpty())
    // Pieno anche il loro: un indirizzo confermato resta comunque.
    (1..9_000).forEach { ctx.addresses.add("https://due.invalid/" + "cartella/".repeat(200) + it) }
    page("https://nuovo.invalid/a")
    repeat(3) { assertFalse(read.go(ctx, "https://nuovo.invalid/a").isError) }
    val detail = w.asked.single().second!!
    assertTrue(detail, detail.contains("https://nuovo.invalid/a") && detail.contains(WHY_ASK_UNCHECKED) && !detail.contains("non era nella tua domanda"))
    // Dove il tocco non c'e', il motivo e' lo stesso.
    val locked = w.ctx(locked = true).also { it.trace(w.read("leggi_pagina")); it.addresses.addLinks(emptyList(), all = false) }
    assertTrue(read.go(locked, "https://nuovo.invalid/b").text.contains(NO_TAP_UNCHECKED))
  }

  /** Una pagina scaricata solo in parte: i collegamenti del resto non si sono visti. */
  @Test fun cutPageIsNotFullyChecked() = runBlocking {
    val cut = TracedTool(LeggiPaginaTool { url -> Jsoup.parse("<p>Testo</p><a href='/a'>a</a>", url).also { it.attr(SafeFetch.CUT, "") } })
    val ctx = no.ctx(question = "Leggi il sito di prova")
    assertFalse(cut.go(ctx, "https://lungo.invalid/").isError)
    assertTrue(read.go(ctx, "https://lungo.invalid/zzz").notConfirmed())
    assertTrue(no.asked.single().second!!.contains(WHY_ASK_UNCHECKED))
  }

  /** Due strumenti partiti insieme sullo stesso indirizzo nuovo: un tocco solo. */
  @Test fun parallelToolsAskOnce() = runBlocking {
    browser()
    page("https://nuovo.invalid/a")
    val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
    val turn = gate.forTurn()
    val ctx = w.ctx(gate = gate).also { it.trace(w.read("notifiche_recenti")) }
    val both = listOf(read, open).map { tool -> async(Dispatchers.IO) { withContext(turn) { tool.go(ctx, "https://nuovo.invalid/a") } } }
    val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
    turn.gate.resolve(pending.id, true)
    withTimeout(5_000) { both.forEach { assertFalse(it.await().isError) } }
    assertNull(turn.gate.current.value)
  }

  /** Anche un no vale per tutti e due, e per il resto della risposta. In una domanda nuova si può richiedere. */
  @Test fun oneRefusalCoversTheAnswer() = runBlocking {
    browser()
    val ctx = no.afterNotices()
    val both = listOf(read, open).map { tool -> async(Dispatchers.IO) { tool.go(ctx, "https://nuovo.invalid/a") } }
    both.forEach { assertTrue(it.await().notConfirmed()) }
    assertTrue(read.go(ctx, "https://NUOVO.invalid/a").notConfirmed())
    assertEquals(1, no.asked.size)
    assertTrue("un altro indirizzo si chiede", read.go(ctx, "https://nuovo.invalid/b").notConfirmed())
    assertEquals(2, no.asked.size)
    assertTrue("una domanda nuova", read.go(no.afterNotices(), "https://nuovo.invalid/a").notConfirmed())
    assertEquals(3, no.asked.size)
    assertTrue(fetched.isEmpty())
  }

  /** `apri_url` e `ricorda` chiedono solo in certi casi: l'avviso di una ripetizione sta nel loro foglio, o ne ha uno suo. */
  @Test fun repeatNoticeNeedsOneSheet() = runBlocking {
    browser()
    fun notice() = dev.pampa.pampai.core.assistant.tools.RepeatNotice("Fare di nuovo questa azione?", "Tutto il foglio.", "Era già partito.")
    withContext(notice()) { assertFalse(open.go(w.afterNotices(), "https://nuovo.invalid/a").isError) }
    val (title, detail) = w.asked.single()
    assertTrue(title, title.contains("nuovo.invalid"))
    assertTrue(detail, detail!!.startsWith("https://nuovo.invalid/a\n") && detail.endsWith("\nEra già partito."))
    assertEquals("https://nuovo.invalid/a", started())

    withContext(notice()) { assertTrue(open.go(no.ctx(question = "Apri esempio.invalid"), "https://esempio.invalid").notConfirmed()) }
    assertEquals(listOf("Fare di nuovo questa azione?" to "Tutto il foglio."), no.asked.toList())
    assertNull(started())

    no.asked.clear()
    val remember = dev.pampa.pampai.core.assistant.tools.aria.RicordaTool()
    withContext(notice()) { assertTrue(remember.run(args("testo" to "Beve il tè"), no.ctx()).notConfirmed()) }
    withContext(notice()) { assertTrue(remember.run(args("testo" to "Beve il tè"), no.afterNotices()).notConfirmed()) }
    assertEquals(listOf("Tutto il foglio.", "Beve il tè\nEra già partito."), no.asked.map { it.second })
  }

  // ── Quello che si era letto prima (revisione del 22/12) ───────────────────────────────────────────────────────────

  /** Una pagina letta nel messaggio precedente e ancora in vista vale come una letta adesso, e la conferma lo dice. */
  @Test fun earlierReadingAsksAndSaysSo() = runBlocking {
    page("https://nuovo.invalid/a")
    listOf(
      "una mail" to no.ctx(priorOthersSource = "una mail"),
      "una pagina web" to no.ctx(earlier = EarlierMessages(readSource = "una pagina web")),
      "un allegato" to no.ctx(attached = true, earlier = EarlierMessages(attached = true)),
    ).forEach { (source, ctx) ->
      no.asked.clear()
      assertTrue(source, read.go(ctx, "https://nuovo.invalid/a").notConfirmed())
      val detail = no.asked.single().second!!
      assertTrue(detail, detail.endsWith("Prima avevo letto $source."))
    }
    no.asked.clear()
    val now = no.ctx(priorOthersSource = "una mail").also { it.trace(no.read("leggi_pagina")) }
    assertTrue(read.go(now, "https://nuovo.invalid/a").notConfirmed())
    assertFalse("letta in questo messaggio", no.asked.single().second!!.contains("Prima avevo letto"))
    assertTrue(fetched.isEmpty())
  }

  /** Dal motore vero: si cerca, e nel messaggio dopo si apre un risultato (libero) o un indirizzo nuovo (col tocco). */
  @Test fun engineRemembersTheWebPageOfTheLastMessage() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    w.app.deleteDatabase("indirizzi-prima.db")
    val db = Room.databaseBuilder(w.app, PampaiDatabase::class.java, "indirizzi-prima.db").build()
    try {
      page("https://pagina.invalid/", "Orari su orari.invalid/linea6.")
      val holder = run {
        val tools = listOf(read, TracedTool(CercaWebTool { results("https://trovata.invalid/a") }))
        val registry = dev.antigravity.fluidengine.ai.tools.ToolRegistry<PampaiToolContext>(tools, listOf(dev.pampa.pampai.core.assistant.tools.PampaiGroup.WEB))
        val catalog = dev.pampa.pampai.core.assistant.tools.MountedCatalog(registry, dev.pampa.pampai.core.assistant.tools.ariaRouter(registry),
          dev.pampa.pampai.core.assistant.tools.summaryOf(registry), emptyList(), emptySet())
        mockk<dev.pampa.pampai.core.assistant.tools.RegistryHolder>().also { every { it.catalog } returns kotlinx.coroutines.flow.MutableStateFlow(catalog) }
      }
      val h = HistoryHarness(w.app, db, scope, holder = holder)
      val chat = h.newChat()
      fun calls(vararg steps: Pair<String, String>) {
        val left = ArrayDeque(steps.toList())
        h.streamHandler = {
          left.removeFirstOrNull()?.let { (tool, args) -> HistoryHarness.toolCall(tool, args, "c-${left.size}-$tool") }
            ?: listOf(HistoryHarness.text("Fatto."), HistoryHarness.finish())
        }
      }
      h.ask(chat, "Ciao")
      assertNull("senza letture non cambia niente", readSource(h.askInputs.last().toolContext))
      calls("cerca_web" to """{"domanda":"orari di prova"}""", "leggi_pagina" to """{"url":"https://trovata.invalid/a"}""", "leggi_pagina" to """{"url":"https://pagina.invalid/"}""")
      page("https://trovata.invalid/a")
      h.ask(chat, "Cerca gli orari e leggi https://pagina.invalid/")
      calls()
      suspend fun check(engine: HistoryHarness) {
        engine.ask(chat, "Apri gli orari")
        val ctx = engine.askInputs.last().toolContext
        val source = readSource(ctx)!!
        assertTrue(source.before)
        assertEquals("una pagina web", source.label)
        listOf("https://trovata.invalid/a", "https://pagina.invalid/", "https://orari.invalid/linea6").forEach { assertEquals(it, ctx.addresses.find(it)) }
        assertNull(ctx.addresses.find("https://nuovo.invalid/a"))
      }
      check(h)
      check(HistoryHarness(w.app, db, scope, holder = holder))
      // Un comando rapido o una risposta senza strumenti non contano come letture; una chat nuova riparte da zero.
      val fresh = h.newChat()
      h.ask(fresh, "Ciao")
      h.ask(fresh, "E poi?")
      assertNull(readSource(h.askInputs.last().toolContext))
    } finally {
      scope.cancel()
      db.close()
    }
  }

  /** Il pulsante di un collegamento: dopo una lettura un indirizzo nuovo ci sta solo se si legge tutto. */
  @Test fun linkButtonsShowTheWholeAddress() {
    val long = "https://nuovo.invalid/pagina?nota=" + "abc".repeat(30)
    assertTrue(canOfferLink(w.ctx(), long))
    val ctx = w.afterNotices("Leggi le notifiche")
    assertFalse(canOfferLink(ctx, long))
    assertTrue(canOfferLink(ctx, "https://nuovo.invalid/a"))
    ctx.addresses.add(long)
    assertTrue(canOfferLink(ctx, long))
  }

  /** La lingua di Wikipedia diventa parte dell'host: solo due lettere. */
  @Test fun wikipediaLanguageIsTwoLetters() = runBlocking {
    val hosts = mutableListOf<String>()
    val http = mockk<dev.antigravity.fluidengine.ai.net.AiHttp>()
    coEvery { http.getJson(any(), any()) } answers { hosts += firstArg<String>().substringBefore("/w/"); error("ferma") }
    val ctx = mockk<PampaiToolContext>().also { every { it.http } returns http }
    listOf("en" to "en", "x/" to "it", "e." to "it", "e" to "it", "Francese" to "fr").forEach { (asked, host) ->
      WikipediaTool().run(args("voce" to "prova", "lingua" to asked), ctx)
      assertEquals("https://$host.wikipedia.org", hosts.last())
    }
  }

  @Test fun addressInTheQuestionIsFree() = runBlocking {
    page("https://esempio.invalid/Orari")
    val ctx = w.afterNotices("Leggi le notifiche e poi https://esempio.invalid/Orari.")
    assertFalse(read.go(ctx, "https://ESEMPIO.invalid/Orari").isError)
    assertEquals("si apre com'era nella domanda", listOf("https://esempio.invalid/Orari"), fetched)
    page("https://esempio.invalid/a%20b")
    assertFalse(read.go(w.afterNotices("Notifiche e https://esempio.invalid/a%20b"), "https://esempio.invalid/a b").isError)
    val shared = w.ctx(question = "Riassumi https://esempio.invalid/Orari", untrusted = true)
    assertFalse(read.go(shared, "https://esempio.invalid/Orari").isError)
    assertTrue(w.asked.isEmpty())
  }

  /** Un testo condiviso senza parole della persona: quello che vi è scritto è già scelto, uno diverso anche di poco si chiede. */
  @Test fun addressInASharedTextIsFree() = runBlocking {
    page("https://esempio.invalid/Orari")
    val ctx = no.ctx(question = "", quoted = "> Gli orari sono su https://esempio.invalid/Orari.", untrusted = true)
    assertFalse(read.go(ctx, "https://esempio.invalid/Orari").isError)
    assertTrue(no.asked.isEmpty())
    listOf("https://esempio.invalid/Orari?di=me", "https://esempio.invalid/", "https://altro.invalid/Orari").forEachIndexed { i, url ->
      assertTrue(url, read.go(ctx, url).notConfirmed())
      assertEquals(url, i + 1, no.asked.size)
    }
  }

  @Test fun linksOfAPageAndItsRealAddressAreFree() = runBlocking {
    page("https://uno.invalid/", """Vai alla <a href="/due">seconda</a> o su https://tre.invalid/x.""")
    redirects["https://uno.invalid/"] = "https://www.uno.invalid/casa"
    listOf("https://www.uno.invalid/casa", "https://www.uno.invalid/due", "https://tre.invalid/x").forEach(::page)
    val ctx = w.ctx(question = "Leggi il sito di prova")
    listOf("https://uno.invalid/", "https://www.uno.invalid/casa", "https://www.uno.invalid/due", "https://tre.invalid/x")
      .forEach { assertFalse(it, read.go(ctx, it).isError) }
    assertTrue(w.asked.isEmpty())
    read.go(ctx, "https://www.uno.invalid/due?x=1")
    assertEquals(1, w.asked.size)
  }

  /** Una pagina che non arriva non ha portato testo: il modello prova un altro indirizzo senza chiedere. */
  @Test fun failedPageIsNotAReading() = runBlocking {
    page("https://www.esempio.invalid/")
    val ctx = w.ctx(question = "Leggi il sito di esempio")
    assertTrue(read.go(ctx, "https://esempio.invalid/").isError)
    failure = "host sconosciuto: esempio.invalid"
    assertTrue(read.go(ctx, "https://esempio.invalid/a").isError)
    assertFalse(read.go(ctx, "https://www.esempio.invalid/").isError)
    assertTrue(w.asked.isEmpty())

    // Un errore che riporta parole del sito invece conta.
    val other = no.ctx(question = "Leggi il sito di esempio")
    failure = "non e' una pagina da leggere: parole del sito"
    assertTrue(read.go(other, "https://esempio.invalid/").isError)
    assertTrue(read.go(other, "https://www.esempio.invalid/").notConfirmed())
  }

  @Test fun unclearOrUntappableIsRefused() = runBlocking {
    val ctx = w.afterNotices()
    listOf(
      "https://esempio.invalid@nuovo.invalid/a",
      "https://nuovo.invalid/\u202Ea",
      "https://nuovo.invalid/" + "a".repeat(600),
      "https://nuovo.invalid\\a",
    ).forEach { address ->
      val out = read.go(ctx, address)
      assertTrue(address, out.isError && out.text.contains(UNCLEAR_ADDRESS))
    }
    val untappable = listOf(w.ctx(locked = true), w.ctx(surface = Surface.ASSIST, external = true))
    untappable.forEach { blocked ->
      blocked.trace(w.read("cerca_web"))
      val out = read.go(blocked, "https://nuovo.invalid/a")
      assertTrue(out.isError && out.text.contains(NO_TAP_HERE))
    }
    assertTrue(fetched.isEmpty())
    assertTrue("non si chiede a chi non puo' toccare", w.asked.isEmpty())
  }

  // ── Cercare ───────────────────────────────────────────────────────────────────────────────────────────────────────

  private fun results(vararg urls: String) = Jsoup.parse(urls.joinToString("") { url ->
    """<div class="result"><a class="result__a" href="//duckduckgo.com/l/?uddg=${URLEncoder.encode(url, "UTF-8")}&rut=x">Titolo</a>
      <a class="result__snippet">Estratto</a></div>"""
  })

  @Test fun searchThenReadNeverAsks() = runBlocking {
    page("https://primo.invalid/articolo?id=7")
    page("https://secondo.invalid/")
    val search = TracedTool(CercaWebTool { results("https://primo.invalid/articolo?id=7", "https://secondo.invalid/") })
    val ctx = w.afterNotices("Leggi le notifiche, cerca una ricetta e leggi il primo risultato")
    assertFalse(search.run(args("domanda" to "ricetta di prova"), ctx).isError)
    assertFalse(read.go(ctx, "https://primo.invalid/articolo?id=7").isError)
    assertFalse(read.go(ctx, "https://secondo.invalid").isError)
    assertTrue(w.asked.isEmpty())
  }

  private class Service(val answer: String, vararg val urls: String) {
    val calls = AtomicInteger()
    val ready = ReadyProvider(mockk<ChatProvider>().also { p ->
      every { p.id } returns ProviderId.GEMINI
      coEvery { p.complete(any()) } answers {
        calls.incrementAndGet()
        ChatTurn(Message.Assistant(answer), FinishReason.STOP, null, RateLimitInfo(), urls.map { Citation(it, "Fonte") })
      }
    }, "modello-di-prova", null, null)
  }

  @Test fun serviceSourcesAreFree() = runBlocking {
    listOf("https://fonte.invalid/a", "https://nel-testo.invalid/b").forEach(::page)
    val service = Service("Lo dice https://nel-testo.invalid/b", "https://fonte.invalid/a")
    val public = AtomicInteger()
    val search = TracedTool(CercaWebTool { public.incrementAndGet(); results("https://pubblico.invalid/") })
    val first = w.ctx(question = "Cerca e leggi il primo", provider = service.ready)
    search.run(args("domanda" to "notizie di prova"), first)
    listOf("https://fonte.invalid/a", "https://nel-testo.invalid/b").forEach { assertFalse(read.go(first, it).isError) }
    assertTrue(w.asked.isEmpty())

    // Dopo una lettura: le fonti sì, gli indirizzi scritti nel riassunto no.
    val later = no.ctx(question = "Leggi le notifiche e cerca", provider = service.ready).also { it.trace(no.read("notifiche_recenti")) }
    search.run(args("domanda" to "notizie di prova"), later)
    assertFalse(read.go(later, "https://fonte.invalid/a").isError)
    assertTrue(read.go(later, "https://nel-testo.invalid/b").notConfirmed())
    assertEquals(2, service.calls.get())
    assertEquals(0, public.get())

    // Una ricerca con dentro un indirizzo mai visto resta al motore pubblico.
    search.run(args("domanda" to "guarda https://nuovo.invalid/x?y=1"), later)
    assertEquals(2, service.calls.get())
    assertEquals(1, public.get())
  }

  // ── Aprire ────────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun openFollowsTheSameRule() = runBlocking {
    browser()
    assertFalse(open.go(w.ctx(question = "Apri il sito di prova"), "libero.invalid").isError)
    assertEquals("https://libero.invalid", started())
    assertFalse(open.go(w.ctx(question = "Fammi vedere il centro"), "geo:0,0?q=centro").isError)
    assertEquals("geo:0,0?q=centro", started())

    val ctx = w.afterNotices("Leggi le notifiche e apri esempio.it/orari")
    assertFalse(open.go(ctx, "https://esempio.it/orari").isError)
    assertEquals("https://esempio.it/orari", started())
    assertTrue(w.asked.isEmpty())

    val refused = no.afterNotices("Leggi le notifiche e apri esempio.it/orari")
    listOf("https://esempio.it/orari?x=1", "https://nuovo.invalid/", "tel:000", "mailto:prova@nuovo.invalid?body=x").forEach { address ->
      assertTrue(address, open.go(refused, address).isError)
      assertNull(address, started())
      assertTrue(address, no.asked.last().second!!.contains(address))
    }
  }

  @Test fun onlyATapOnTheRealGateOpens() = runBlocking {
    browser()
    val before = w.pampai.current().trustedActions
    try {
      w.pampai.setTrustedActions(setOf("apri_url", "leggi_pagina"))
      val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
      for (yes in listOf(false, true)) {
        val turn = gate.forTurn()
        val ctx = w.ctx(gate = gate).also { it.trace(w.read("notifiche_recenti")) }
        val out = async { withContext(turn) { open.go(ctx, "https://nuovo.invalid/a") } }
        val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
        assertTrue("solo con un tocco", turn.touchOnly(pending))
        assertNull("prima del tocco non si apre", started())
        turn.gate.resolve(pending.id, yes)
        assertEquals(!yes, out.await().isError)
        assertEquals("https://nuovo.invalid/a".takeIf { yes }, started())
      }
    } finally {
      w.pampai.setTrustedActions(before)
    }
  }
}
