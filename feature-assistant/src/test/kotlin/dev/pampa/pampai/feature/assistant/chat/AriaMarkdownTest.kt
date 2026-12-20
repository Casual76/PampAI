package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.antigravity.fluidengine.ui.fluid.FluidTextMotion
import dev.pampa.pampai.core.assistant.db.MessageStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b1 (C1, § 3, § 9.2.4–5, § 9.2.7) · Le regole del Markdown di Aria in un posto solo: l'arrivo a 250 ms, nessun
 * `[[` aperto mentre il testo arriva, il testo salvato com'era, gli stessi pezzi nell'overlay.
 */
class AriaMarkdownTest {

  private val full = "Ecco la risposta, con `np.array([[1, 2]])` nel testo.\n\nPoi un elenco:\n\n- uno\n- due\n\n[[segue:Fai qualcosa]]"

  @Test
  fun noOpenChipInAnyFrame() {
    var before = ""
    for (end in 1..full.length) {
      // Con R38 (P-60) il `[[` del codice in linea (anche aperto) resta intero senza word joiner.
      val shown = AriaMarkdown.shown(full.substring(0, end), answering = true)
      val prose = proseOnly(shown)
      val tail = prose.takeLast(AriaMarkdown.OpenChipWindow)
      val open = tail.lastIndexOf("[[")
      assertTrue("fotogramma $end: «$tail»", open < 0 || tail.indexOf("]]", open) >= 0)
      assertTrue("il testo mostrato non si accorcia (fotogramma $end)", shown.startsWith(before))
      before = shown
    }
  }

  @Test
  fun savedTextIsUnchanged() {
    val done = AssistantState.Done("Domanda", full, emptyList(), ProviderId.GROQ, AskMode.TEXT, null, emptyList(), 1L)
    assertEquals(full, AriaMarkdown.shown(full, done))
    assertEquals(full, AriaMarkdown.shown(full, answering = false))
    assertEquals(full, AriaMarkdown.shown(full, null))
    assertFalse("nessun word joiner U+2060", '\u2060' in AriaMarkdown.shown(full, null))
  }

  /** Il testo senza il codice (blocchi e spezzoni in linea, anche aperti in coda), per guardare solo i marcatori dei chip. */
  private fun proseOnly(text: String): String = dev.pampa.pampai.core.assistant.chat.MarkdownCode.segments(text)
    .filter { it.kind == dev.pampa.pampai.core.assistant.chat.MarkdownCode.Kind.PROSE }
    .joinToString("") { segment -> segment.text.lines().joinToString("\n") { line -> line.substringBefore('`') } }

  /**
   * R38 (P-60) · Con `FluidMarkdownParser` e `AriaMarkdownOptions` il codice in linea e nei recinti mantiene `[[…]]`
   * nativamente senza alcun carattere U+2060 (anche con `[[apri:Meteo]]` fuori dal codice che invece sparisce).
   */
  @Test
  fun inlineCodeKeepsDoubleBrackets() {
    val text = "Usa `np.array([[1, 2]])` e `grid[[0]]`.\n\n```python\nm[[1, 2]]\n```\n\n[[apri:Meteo]]"
    val shown = AriaMarkdown.shown(text, answering = false)
    assertEquals(text, shown)
    assertFalse('\u2060' in shown)
    val plain = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser.plainText(shown, includeCode = true, options = AriaMarkdownOptions)
    assertTrue("in linea intero: $plain", "np.array([[1, 2]])" in plain && "grid[[0]]" in plain)
    assertTrue("blocco intero: $plain", "m[[1, 2]]" in plain)
    assertFalse("chip fuori dal codice nascosto: $plain", "[[apri:" in plain)
  }

  /**
   * Giro 1 di correzioni (rilievo 1 e nota 5 della verifica della logica) · `MarkdownCode` vede il codice come il parser
   * dell'engine che disegna la bolla: gli stessi spezzoni in linea e lo stesso numero di blocchi, anche con un apice isolato,
   * i blocchi che chiudono uno spezzone, l'apice preceduto da `\`, le tilde, i recinti rientrati e con apici
   * nell'informazione, il codice rientrato senza recinto, un `[[` in un link.
   */
  @Test
  fun codeMatchesTheEngineParser() {
    listOf(
      "Il tasto ` sta in alto a sinistra.\n\nPoi scrivi `x = a[[0]]` e premi Invio.\n\n[[apri:Terminale]]",
      "# Il tasto `\nUsa `a[[1]]` qui.",
      "- il tasto `\n- usa `a[[1]]` qui\n- e `b`",
      "> il tasto `\nusa `a[[1]]` qui",
      "il tasto `\n---\nusa `a[[1]]` qui",
      "Un apice \\` e poi `c[[1]]` e \\\\`d[[2]]`.",
      "Prima:\n\n~~~python\nx = a[[0]]\n~~~\n\nDopo `z` e ``doppi ` apici``.",
      "- uno\n    ```\n    m[[1]]\n    ```\n- due `z`",
      "- uno\n      ~~~\n      m[[1]]\n      ~~~\n- due",
      "Esempio:\n\n    x = a[[0]]\n\nFine `f`.",
      "Vedi [la guida [[1]]](https://example.com/a[[2]]) e `c[[3]]`.",
      "```js`x`\nm[[1]]\n```\n\nPoi `q`.",
      full,
    ).forEach { text ->
      val segments = dev.pampa.pampai.core.assistant.chat.MarkdownCode.segments(text)
      val ours = segments.filter { it.kind == dev.pampa.pampai.core.assistant.chat.MarkdownCode.Kind.INLINE_CODE }.map { segment ->
        val ticks = segment.text.takeWhile { it == '`' }.length
        engineSpaces(segment.text.substring(ticks, segment.text.length - ticks))
      }
      val blocks = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser.parse(text, dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions())
      val engine = ArrayList<String>()
      var engineFences = 0
      fun inlines(items: List<dev.antigravity.fluidengine.ui.fluid.FluidMdInline>) {
        items.forEach { item ->
          when (item) {
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Code -> engine += item.text
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Bold -> inlines(item.children)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Italic -> inlines(item.children)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Strike -> inlines(item.children)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Link -> inlines(item.children)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdInline.Text -> Unit
          }
        }
      }
      fun walk(list: List<dev.antigravity.fluidengine.ui.fluid.FluidMdBlock>) {
        list.forEach { block ->
          when (block) {
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.Paragraph -> inlines(block.inlines)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.Heading -> inlines(block.inlines)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.ListBlock -> block.items.forEach { inlines(it.inlines); walk(it.children) }
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.Quote -> walk(block.blocks)
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.CodeBlock -> engineFences++
            is dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.Table -> (block.header + block.rows.flatten()).forEach { inlines(it) }
            dev.antigravity.fluidengine.ui.fluid.FluidMdBlock.Rule -> Unit
          }
        }
      }
      walk(blocks)
      assertEquals("spezzoni in «$text»", engine, ours)
      assertEquals("blocchi in «$text»", engineFences, segments.count { it.kind == dev.pampa.pampai.core.assistant.chat.MarkdownCode.Kind.FENCE })
    }
  }

  /** Lo spazio ai due capi di uno spezzone, tolto come fa l'engine. */
  private fun engineSpaces(code: String): String =
    if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.isNotBlank()) code.substring(1, code.length - 1) else code

  /** R38 (P-60) · Un apice isolato nel paragrafo precedente non danneggia `a[[0]]` nel codice in linea del paragrafo dopo. */
  @Test
  fun loneTickStillProtectsCode() {
    val shown = AriaMarkdown.shown("Il tasto ` sta in alto.\n\nPoi scrivi `x = a[[0]]` e premi Invio.", answering = false)
    val plain = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser.plainText(shown, includeCode = true, options = AriaMarkdownOptions)
    assertTrue(plain, "x = a[[0]]" in plain)
    assertFalse('\u2060' in shown)
  }

  /**
   * F12.pampai.6b2 (§ 2.2, § 9.2.9) · «Copia come testo semplice»: niente Markdown, il codice intero (anche `[[1, 2]]`, in
   * linea e nel blocco), gli elenchi coi puntini, nessun U+2060.
   */
  @Test
  fun plainCopyKeepsCodeAndBullets() {
    val text = "## Titolo\n\nUsa **sempre** `np.array([[1, 2]])`:\n\n- uno\n- due\n\n```python\nx = np.array([[1, 2]])\n```"
    val plain = AriaPlainText.of(text)
    assertEquals("Titolo\nUsa sempre np.array([[1, 2]]):\n- uno\n- due\nx = np.array([[1, 2]])", plain)
    assertFalse('\u2060' in plain)
  }

  /** Giro 1 di correzioni (rilievo 3) · «Copia come testo semplice» di una risposta fermata: nessun marcatore dei chip. */
  @Test
  fun plainCopyOfStoppedAnswer() {
    val plain = AriaPlainText.of("Ecco `x[[1]]` fatto. [[apri:Meteo]]\n\nE poi [[segue:Fa")
    assertEquals("Ecco x[[1]] fatto.\nE poi", plain)
  }

  /** `.6b2-bis`, punto 0 · «Copia»: una riuscita resta identica (anche con un `[[` suo); le altre perdono i marcatori. */
  @Test
  fun copyTouchesOnlyUnfinishedAnswers() {
    fun answer(text: String, status: MessageStatus) = dev.pampa.pampai.core.assistant.db.Message(
      id = 2, conversationId = 1, role = dev.pampa.pampai.core.assistant.db.MessageRole.ASSISTANT, text = text, chips = emptyList(),
      status = status, failureKind = null, createdAtMillis = 2, mode = AskMode.TEXT, parentId = 1,
    )
    val done = answer("Su Wikipedia un collegamento si apre con [[", MessageStatus.DONE)
    assertEquals(done.text, AriaCopy.of(done))
    val raw = "Ecco `x[[1]]` fatto. [[apri:Meteo]]\n\nE poi [[segue:Fa"
    for (status in listOf(MessageStatus.CANCELLED, MessageStatus.FAILED, MessageStatus.STREAMING)) {
      assertEquals("$status", "Ecco `x[[1]]` fatto. \n\nE poi", AriaCopy.of(answer(raw, status)))
    }
  }

  @Test
  fun openCodeIsNotCutWhileArriving() {
    val fence = "Ecco:\n\n```python\nx = np.array([["
    assertEquals(fence, AriaMarkdown.shown(fence, answering = true))
    val span = "Ecco `np.array([["
    assertEquals(span, AriaMarkdown.shown(span, answering = true))
    val closedBeforeTick = "Ecco `np.array([[1, 2]])"
    val shown = AriaMarkdown.shown(closedBeforeTick, answering = true)
    assertEquals(closedBeforeTick, shown)
    val rendered = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser.plainText(shown, includeCode = true, options = AriaMarkdownOptions)
    assertTrue("anche con l'apice aperto R38 non toglie [[1, 2]]: $rendered", "[[1, 2]]" in rendered)
    assertEquals("Fatto. ", AriaMarkdown.shown("Fatto. [[segue:Fai", answering = true))
    assertEquals("Fatto `x`. ", AriaMarkdown.shown("Fatto `x`. [[segue:Fai", answering = true))
  }

  @Test
  fun answeringCutsOnlyTheOpenTail() {
    val partial = "Ciao! Ecco cosa ho trovato. [[segue:Fai"
    val answering = AssistantState.Answering("Domanda", partial, ProviderId.GROQ)
    assertEquals("Ciao! Ecco cosa ho trovato. ", AriaMarkdown.shown(partial, answering))
    assertEquals("Ciao! Ecco cosa ho trovato. ", AriaMarkdown.shown("Ciao! Ecco cosa ho trovato. [", answering))
    val far = "[[ vecchio " + "x".repeat(200)
    assertEquals("oltre gli ultimi 80 caratteri non si taglia", far, AriaMarkdown.shown(far, answering))
  }

  /**
   * Giro 1 (Sonnet M5) · La finestra resta di 80 caratteri: un `[[segue:…` lungo 60 caratteri, mentre arriva, non si vede in
   * nessun suo punto. Se la finestra si accorciasse, il marcatore comparirebbe a meta'.
   */
  @Test
  fun longOpenChipHiddenWhileArriving() {
    val before = "Ecco la risposta. "
    val marker = "[[segue:" + "Apri le impostazioni delle chiavi e controlla quella di Groq"
    assertTrue(marker.length in 60..79)
    for (end in 2..marker.length) {
      val shown = AriaMarkdown.shown(before + marker.take(end), answering = true)
      assertEquals("con ${marker.take(end)}", before, shown)
    }
    assertEquals(80, AriaMarkdown.OpenChipWindow)
    val long = "[[segue:" + "🌱".repeat(60) + "]"
    for (end in 2..long.length) {
      assertEquals(before, AriaMarkdown.shown(before + long.take(end), answering = true))
    }
    val inline = before + "`" + long
    assertEquals(inline, AriaMarkdown.shown(inline, answering = true))
    assertEquals(before + long, AriaMarkdown.shown(before + long, answering = false))
  }

  @Test
  fun arrivalLagsTwoHundredFifty() {
    assertEquals(250, AriaArrival.lagMillis)
    assertEquals(FluidTextExit.Cut, AriaArrival.exit)
    // Ogni carattere comincia a comparire entro ritardo + spargimento (+ un fotogramma), esclusa l'ultima parola a meta'.
    assertTrue(AriaArrival.lagMillis + AriaArrival.maxSpreadMillis <= 450)
    assertEquals(FluidTextMotion.ArrivalSpreadMillis, AriaArrival.maxSpreadMillis)
  }

  @Test
  fun overlayAndChatShareTheRules() {
    val body = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerBody.kt").readText()
    assertTrue("arrival = AriaArrival" in body && "AriaMarkdown.shown(" in body && "AriaMarkdownOptions" in body)
    val messages = File("src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatMessages.kt").readText()
    assertEquals("la bolla salvata e la chat nuova usano l'arrivo di Aria", 2, Regex("arrival = AriaArrival").findAll(messages).count())
    assertFalse("la chat non usa piu' FluidLiveBubble", "FluidLiveBubble(" in messages)
  }
}
