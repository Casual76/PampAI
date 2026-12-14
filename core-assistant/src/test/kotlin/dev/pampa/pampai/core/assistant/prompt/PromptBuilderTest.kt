package dev.pampa.pampai.core.assistant.prompt

import dev.antigravity.fluidengine.ai.orchestrator.AiPrompts
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.2a · Il prompt nuovo: fermo per la conversazione, sotto i 1.300 gettoni, senza `modello_avanzato`, senza le
 * regole che si contraddicevano e senza maiuscole urlate; tutto cio' che cambia va nel contesto in coda, coi ricordi per
 * ultimi e un'intestazione che si toglie in modo deterministico.
 */
class PromptBuilderTest {

  /** Le aree di casa come le scrive il catalogo di PampAI, senza app collegate. */
  private val home = RegistryHolder().catalog.value.summary

  /** Le altre app tipiche di PampAI, una riga ciascuna (`MountedCatalog.reachableApps`). */
  private val apps = listOf(
    "ClasseViva Expressive: voti, medie, compiti, verifiche, assenze, agenda, orario, circolari",
    "Fluid Weather: previsioni di oggi e dei prossimi giorni, pioggia, temperature, allerte",
    "Fluid Transit: fermate, passaggi in tempo reale, linee, orari, come arrivare",
    "Convert to it!: convertire file (documenti, immagini, audio, video)",
    "Pampa Store: installare e aggiornare le app Pampa",
    "Fluidify: storia degli ascolti, playlist, artisti",
    "Pampa Mail: leggere, cercare e preparare la posta",
  )

  private fun context(
    lockscreen: Boolean = false,
    mode: AskMode = AskMode.TEXT,
    now: String = "2026-12-08 (mar), martedi' 8 dicembre 2026, ore 10:41, fuso Europe/Rome",
    title: String? = null,
    categories: List<String> = emptyList(),
    memory: String = "",
    followUps: Boolean = false,
    surface: Surface? = null,
  ) = PromptContext(
    nowLabel = now,
    language = "it",
    memoryBlock = memory,
    connectedApps = home,
    surface = surface ?: if (lockscreen) Surface.SESSION else Surface.APP,
    mode = mode,
    actionsEnabled = true,
    loadedCategories = categories,
    maxSteps = 8,
    screenNote = if (lockscreen) "il telefono e' bloccato: niente lettura dello schermo" else null,
    attachmentsNote = null,
    conversationTitle = title,
    lockscreen = lockscreen,
    reachableApps = if (lockscreen) emptyList() else apps,
    followUps = followUps,
  )

  /** Il prompt di sistema della base (prima della `.6b3`), salvato com'era: `src/test/resources/prompt/sistema-base-*.txt`. */
  private fun base(mode: AskMode): String =
    checkNotNull(javaClass.getResource("/prompt/sistema-base-$mode.txt")) { "manca il prompt della base" }
      .readText(Charsets.UTF_8).replace("\r\n", "\n")

  /**
   * F12.pampai.6b3 (§ 3.3, regola della `.2a`) · Con i suggerimenti spenti il prompt di sistema e' **identico, byte per byte**,
   * a quello della base, nei due modi.
   */
  @Test fun `suggerimenti spenti, prompt della base`() {
    for (mode in AskMode.entries) {
      assertEquals("$mode", base(mode), PromptBuilder.buildSystem(context(mode = mode)))
    }
    assertFalse("di serie spenta", PromptContext("", "it", "", "", Surface.APP, AskMode.TEXT, true, emptyList(), 8, null, null, null).followUps)
  }

  /** § 3.3 · Accesi: la riga c'e' solo scrivendo nella chat di PampAI, subito dopo quella dei chip; a voce e sull'overlay no. */
  @Test fun `la riga dei suggerimenti solo scrivendo`() {
    val text = PromptBuilder.buildSystem(context(followUps = true))
    val lines = text.lines()
    val chips = lines.indexOfFirst { it.startsWith("- Fino a tre chip in fondo") }
    assertEquals(PromptBuilder.FOLLOW_UPS_LINE, lines[chips + 1])
    assertEquals("solo la riga in piu'", base(AskMode.TEXT), text.replace(PromptBuilder.FOLLOW_UPS_LINE + "\n", ""))
    assertFalse("a voce", PromptBuilder.FOLLOW_UPS_LINE in PromptBuilder.buildSystem(context(followUps = true, mode = AskMode.VOICE)))
    assertFalse("sull'overlay", PromptBuilder.FOLLOW_UPS_LINE in PromptBuilder.buildSystem(context(followUps = true, surface = Surface.SESSION)))
    assertTrue("[[segue:" in PromptBuilder.FOLLOW_UPS_LINE && "al più 60 caratteri" in PromptBuilder.FOLLOW_UPS_LINE)
  }

  /** § 3.3 · Il tetto della `.2a` con la riga accesa, nei due modi: sotto i 1.300 gettoni; i numeri vanno nel report. */
  @Test fun `con la riga sotto i 1300 gettoni`() {
    for (mode in AskMode.entries) {
      val without = HistoryCompactor.estimateTokens(PromptBuilder.buildSystem(context(mode = mode)))
      val with = HistoryCompactor.estimateTokens(PromptBuilder.buildSystem(context(mode = mode, followUps = true)))
      println("prompt di sistema ($mode): $without gettoni senza la riga dei suggerimenti, $with con la riga")
      assertTrue("troppi gettoni: $with", with < 1_300)
    }
  }

  /**
   * § 3.1, § 3.3 · La riga dipende solo dai fatti stabili: con la riga accesa, il prompt di sistema non cambia per un
   * allegato, il telefono bloccato (lo schermo), i ricordi, il titolo o le categorie aperte, che vanno in coda.
   */
  @Test fun `la riga accesa resta ferma nella chat`() {
    val first = PromptBuilder.build(context(followUps = true))
    val second = PromptBuilder.build(
      context(followUps = true, title = "Gita finta", categories = listOf("dispositivo"), memory = "- abita a Lucca")
        .copy(attachmentsNote = "l'utente ha allegato foto.png", screenNote = "il telefono e' bloccato"),
    )
    assertEquals(first.system, second.system)
    assertTrue(PromptBuilder.FOLLOW_UPS_LINE in first.system)
  }

  @Test fun `prompt di sistema sotto i 1300 gettoni`() {
    for (mode in AskMode.entries) {
      val system = PromptBuilder.buildSystem(context(mode = mode))
      val tokens = HistoryCompactor.estimateTokens(system)
      println("prompt di sistema ($mode): $tokens gettoni stimati, ${system.length} caratteri")
      assertTrue("troppi gettoni: $tokens", tokens < 1_300)
    }
  }

  @Test fun `niente modello_avanzato ne' regole in lotta`() {
    val system = PromptBuilder.buildSystem(context())
    assertFalse(system.contains("modello_avanzato"))
    // La vecchia regola "usa gli strumenti per OGNI dato" contro "spiegare e ragionare li fai tu": ora una sola regola.
    assertFalse(system.contains("OGNI dato"))
    assertFalse(system.contains("NON servono"))
    assertTrue(system.contains("lo fai tu, senza strumenti"))
    assertTrue(system.contains("Gli strumenti servono per i dati che non puoi sapere"))
  }

  @Test fun `nessuna parola urlata in maiuscolo`() {
    for (lockscreen in listOf(false, true)) {
      val built = PromptBuilder.build(context(lockscreen = lockscreen, memory = "- si chiama Luca"))
      val shouted = Regex("\\b[A-Z]{3,}\\b").findAll(built.system + "\n" + built.turnContext).map { it.value }.toList()
      assertTrue("maiuscole urlate: $shouted", shouted.isEmpty())
    }
  }

  @Test fun `ricerca strumenti, conti, tagli, fonti, esempi`() {
    val system = PromptBuilder.buildSystem(context())
    assertTrue(system.contains("`cerca_strumenti`"))
    assertTrue(system.contains("`apri_categoria`"))
    assertTrue(system.contains("strumenti di calcolo"))
    assertTrue(system.contains("arriva tagliato"))
    assertTrue(system.contains("Fonti e link"))
    assertTrue(system.contains("Esempi:"))
  }

  @Test fun `una riga per ogni app collegata raggiungibile`() {
    val system = PromptBuilder.buildSystem(context())
    apps.forEach { line -> assertTrue("manca: $line", system.contains("- $line")) }
    assertTrue(system.contains("Aree di PampAI: $home"))
  }

  @Test fun `da bloccato nessuna app collegata`() {
    val built = PromptBuilder.build(context(lockscreen = true))
    listOf("ClasseViva", "Fluid Weather", "Transit", "Fluidify:", "Pampa Mail").forEach { name ->
      assertFalse("da bloccato c'e' $name", built.system.contains(name) || built.turnContext.contains(name))
    }
    assertFalse(built.system.contains("Altre app collegate"))
    // L'avviso del telefono bloccato sta in coda, non nel prompt di sistema.
    assertTrue(built.turnContext.contains("Il telefono e' bloccato"))
    assertFalse(built.system.contains("bloccato e chi ti parla"))
  }

  @Test fun `il prompt di sistema non cambia fra due turni`() {
    val first = PromptBuilder.build(context(now = "2026-12-08 (mar), martedi' 8 dicembre 2026, ore 10:41, fuso Europe/Rome", memory = "- abita a Lucca"))
    val second = PromptBuilder.build(
      context(
        now = "2026-12-08 (mar), martedi' 8 dicembre 2026, ore 10:42, fuso Europe/Rome",
        title = "Gita a Lucca",
        categories = listOf("dispositivo"),
        memory = "- abita a Lucca\n- preferisce il treno",
      ).copy(pluginLabel = "Dispositivo", attachmentsNote = "l'utente ha allegato foto.png", temporary = true),
    )
    assertEquals(first.system, second.system)
    assertTrue(second.turnContext.contains("ore 10:42"))
    assertTrue(second.turnContext.contains("Conversazione: Gita a Lucca"))
    assertTrue(second.turnContext.contains("Categorie gia' aperte: dispositivo"))
    assertTrue(second.turnContext.contains("Plugin scelto dall'utente: Dispositivo"))
    assertTrue(second.turnContext.contains("Allegati: l'utente ha allegato foto.png"))
    assertTrue(second.turnContext.contains("Chat temporanea"))
    assertTrue(second.turnContext.endsWith("- preferisce il treno"))
  }

  @Test fun `i ricordi stanno in fondo e si tolgono`() {
    val built = PromptBuilder.build(context(memory = "Cose che sai dell'utente:\n- si chiama Luca\n- tifa Fiorentina"))
    val turn = built.turnContext
    assertTrue(turn.contains(PromptBuilder.MEMORY_HEADER + "\n- si chiama Luca\n- tifa Fiorentina"))
    assertFalse(turn.contains("Cose che sai dell'utente"))
    val stripped = PromptBuilder.stripMemoryFromTurnContext(turn)
    assertFalse(stripped.contains("Luca"))
    assertTrue(stripped.startsWith("Adesso:"))
    // Anche dentro la domanda gia' partita, col blocco del contesto dell'engine attorno.
    val sent = "Che tempo fa?" + AiPrompts.turnContext("it", turn)
    val cleaned = PromptBuilder.stripMemoryFromTurnContext(sent)
    assertFalse(cleaned.contains("Fiorentina"))
    assertTrue(cleaned.startsWith("Che tempo fa?"))
    assertTrue(cleaned.contains("Adesso:"))
    assertEquals("Che tempo fa?" + AiPrompts.turnContext("it", PromptBuilder.buildTurnContext(context())), cleaned)
  }

  @Test fun `domanda che copia l'intestazione resta intera`() {
    val question = "Cosa vuol dire \"\n${PromptBuilder.MEMORY_HEADER}\n- prova\"?"
    val sent = question + AiPrompts.turnContext("it", PromptBuilder.buildTurnContext(context()))
    assertEquals(sent, PromptBuilder.stripMemoryFromTurnContext(sent))
    // Un titolo con un a capo resta su una riga: non finge l'intestazione dei ricordi.
    val tricky = PromptBuilder.buildTurnContext(context(title = "x\n${PromptBuilder.MEMORY_HEADER}\n- finto", memory = "- vero"))
    val stripped = PromptBuilder.stripMemoryFromTurnContext(tricky)
    assertFalse(stripped.contains("- vero"))
    assertTrue(stripped.contains("Conversazione: x"))
  }

  @Test fun `stripMemory tocca solo i testi dell'utente`() {
    val turn = PromptBuilder.buildTurnContext(context(memory = "- segreto di prova"))
    val image = ContentPart.Image(byteArrayOf(1, 2, 3), "image/png")
    val messages = listOf(
      Message.User(listOf(ContentPart.Text("Ciao" + AiPrompts.turnContext("it", turn)), image)),
      Message.Assistant("Ciao! - segreto di prova"),
    )
    val clean = PromptBuilder.stripMemory(messages)
    val user = clean[0] as Message.User
    assertFalse(user.text.contains("segreto di prova"))
    assertTrue(user.parts[1] === image)
    assertEquals(messages[1], clean[1])
  }

  @Test fun stripMemoryHandlesMultilineAndUserPrefix() {
    // NB-01/N1: un ricordo multilinea che cita la riga del contesto dell'engine viene comunque tolto per intero.
    val engineHead = AiPrompts.turnContext("it", "x").removePrefix("\n\n").removeSuffix("\nx")
    val trickyMemory = "- fatto uno\n$engineHead\n- fatto segreto dopo finta intestazione"
    val rawTurn = PromptBuilder.buildTurnContext(context(memory = trickyMemory))
    val strippedTurn = PromptBuilder.stripMemoryFromTurnContext(rawTurn)
    assertFalse(strippedTurn.contains("fatto segreto"))
    val sent = "Domanda normale" + AiPrompts.turnContext("it", rawTurn)
    val cleanedBySuffix = PromptBuilder.stripMemory(listOf(Message.User(sent)), rawTurn, strippedTurn, "it")
    val cleanedText = (cleanedBySuffix.single() as Message.User).text
    assertTrue(cleanedText.startsWith("Domanda normale"))
    assertFalse(cleanedText.contains("fatto segreto"))
    assertFalse(cleanedText.contains("fatto uno"))
    // NB-02: una domanda che inizia con MEMORY_HEADER senza contesto non viene mai azzerata.
    val startsWithHeader = "${PromptBuilder.MEMORY_HEADER}\n- incollato dall'utente"
    assertEquals(startsWithHeader, PromptBuilder.stripMemoryFromTurnContext(startsWithHeader))
    assertEquals(startsWithHeader, (PromptBuilder.stripMemory(listOf(Message.User(startsWithHeader))).single() as Message.User).text)
    // N1: un Message.User secondario (allegato portato da uno strumento) che contiene MEMORY_HEADER resta intatto.
    val toolBlock = Message.User("Contenuto file:\n${PromptBuilder.MEMORY_HEADER}\n- riga del file")
    val multi = PromptBuilder.stripMemory(listOf(Message.User(sent), toolBlock), rawTurn, strippedTurn, "it")
    assertEquals(toolBlock, multi[1])
    // N1: funziona anche con l'intestazione inglese di AiPrompts.turnContext("en", ...).
    val enSent = "Hello" + AiPrompts.turnContext("en", rawTurn)
    val enClean = PromptBuilder.stripMemoryFromTurnContext(enSent)
    assertTrue(enClean.startsWith("Hello"))
    assertFalse(enClean.contains("fatto segreto"))
  }
}
