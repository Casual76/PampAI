package dev.pampa.pampai.core.assistant.chat

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.pampa.pampai.core.assistant.chat.FollowUpPolicy.TurnFacts
import dev.pampa.pampai.core.assistant.prompt.AriaChips
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.tools.device.Device
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b3 (§§ 3.1–3.2, § 9.3.1–2) · La regola dei suggerimenti di seguito (quando) e il filtro (quali), puri. Sulla R36
 * sono spenti ([FollowUpPolicy.AVAILABLE] falso): le prove passano `available` come parametro, la costante non cambia.
 */
class FollowUpsTest {

  private fun before(
    enabled: Boolean = true,
    surface: Surface = Surface.APP,
    mode: AskMode = AskMode.TEXT,
    available: Boolean = true,
  ) = FollowUpPolicy.beforeTurn(enabled, surface, mode, available)

  /** § 9.3.1 · Prima del turno: tutto vero → si'; ogni fatto stabile da solo toglie; con `AVAILABLE` falso mai. */
  @Test
  fun beforeTurnOneRowAtATime() {
    assertTrue(before())
    assertFalse("l'interruttore spento", before(enabled = false))
    assertFalse("l'overlay", before(surface = Surface.SESSION))
    assertFalse("a voce", before(mode = AskMode.VOICE))
    assertFalse("non ancora disponibile", before(available = false))
    assertTrue("sulla R38 (tappa 8) la costante e' accesa", FollowUpPolicy.AVAILABLE)
    assertTrue("di serie acceso scrivendo in chat", FollowUpPolicy.beforeTurn(true, Surface.APP, AskMode.TEXT))
  }

  /** § 9.8.4 · Costanti di PampAI allineate a `ChipParser` della R38. */
  @Test
  fun constantsMatchEngineChipParser() {
    assertEquals(ChipParser.FOLLOW_UP_ID, FollowUpPolicy.FOLLOW_UP_ID)
    assertEquals(ChipParser.FOLLOW_UP_MAX_CHARS, FollowUpPolicy.MAX_CHARS)
  }

  /**
   * § 3.1 · `beforeTurn` non prende allegati, condivisione, altra app, blocco, letture esterne ne' turno privato: lo dice la
   * firma (solo l'interruttore, la superficie, il modo e la disponibilita').
   */
  @Test
  fun beforeTurnTakesOnlyStableFacts() {
    val method = FollowUpPolicy::class.java.declaredMethods.single { it.name == "beforeTurn" }
    assertEquals(
      listOf(Boolean::class.javaPrimitiveType, Surface::class.java, AskMode::class.java, Boolean::class.javaPrimitiveType),
      method.parameterTypes.toList(),
    )
  }

  /** § 9.3.1 · Dopo il turno: ogni fatto che cambia da una domanda all'altra, da solo, toglie i suggerimenti. */
  @Test
  fun afterTurnOneRowAtATime() {
    val ok = TurnFacts()
    assertTrue(FollowUpPolicy.afterTurn(true, ok))
    assertFalse("non chiesti prima", FollowUpPolicy.afterTurn(false, ok))
    mapOf(
      "da bloccato" to ok.copy(locked = true),
      "dopo una lettura esterna" to ok.copy(externalReads = true),
      "con un allegato" to ok.copy(attachments = true),
      "da una condivisione non confermata" to ok.copy(shareUnconfirmed = true),
      "da un'altra app" to ok.copy(fromExternalApp = true),
      "in un turno privato" to ok.copy(privateTurn = true),
      "dopo un errore o uno Stop" to ok.copy(done = false),
    ).forEach { (why, facts) -> assertFalse(why, FollowUpPolicy.afterTurn(true, facts)) }
  }

  private fun segue(vararg texts: String) = texts.map { AnswerChip(FollowUpPolicy.FOLLOW_UP_ID, it) }

  private fun cleaned(vararg texts: String, question: String = "Domanda di prova", apps: List<String> = emptyList()) =
    FollowUpPolicy.clean(segue(*texts) + segue("Uno valido in piu'"), question, apps).map { it.value }

  /** § 9.3.2 · La lunghezza: 61 caratteri via, 60 restano; una riga sola, senza invisibili. */
  @Test
  fun cleanKeepsOneShortLine() {
    val sixty = "a".repeat(59) + "?"
    assertEquals(listOf(sixty, "Uno valido in piu'"), cleaned(sixty, "b".repeat(60) + "?"))
    listOf("Prima riga\nseconda", "Con lo​spazio nascosto", "Col word⁠joiner", "Con‏il segno").forEach { bad ->
      assertEquals(bad, listOf("Buono", "Uno valido in piu'"), cleaned(bad, "Buono"))
    }
    assertEquals("rifilato", listOf("Rifilato", "Uno valido in piu'"), cleaned("  Rifilato  "))
  }

  /** § 9.3.2 · Niente indirizzi ne' marcatori. */
  @Test
  fun cleanDropsAddressesAndMarkers() {
    listOf("Apri https://x", "Vai su www.x", "Scrivi a a@b", "Guarda prova.it", "Cerca su sito.COM", "Con [[ dentro", "Con ]] dentro").forEach { bad ->
      assertEquals(bad, listOf("Buono", "Uno valido in piu'"), cleaned(bad, "Buono"))
    }
  }

  /** § 9.3.2 · Niente nomi di app (O-5), le parole comuni si'. */
  @Test
  fun cleanDropsAppNamesKeepsWords() {
    listOf("Apri Fluidify", "Chiedi a ClasseViva", "Apri Maps", "Apri Notes Finte", "Su clàsseviva?").forEach { bad ->
      assertEquals(bad, listOf("Buono", "Uno valido in piu'"), cleaned(bad, "Buono", apps = listOf("Notes Finte")))
    }
    val good = listOf("E il meteo di domani?", "Che musica mi consigli?", "Cerca sulle mappe")
    assertEquals(good, FollowUpPolicy.clean(segue(*good.toTypedArray()), "Domanda", listOf("Notes Finte")).map { it.value })
  }

  /** I nomi propri della tabella di `apri_app` sono davvero li' (`Device.KNOWN`): se la tabella cambia, la lista segue. */
  @Test
  fun properAppNamesComeFromTheTable() {
    FollowUpPolicy.PROPER_APP_NAMES.forEach { assertTrue(it, it in Device.KNOWN) }
    listOf("meteo", "musica", "registro", "mappe", "aria", "calendario", "orologio", "impostazioni").forEach {
      assertFalse("«$it» e' una parola comune", it in FollowUpPolicy.PROPER_APP_NAMES)
    }
  }

  /** § 9.3.2 · Doppioni e la domanda stessa via; al piu' tre, nell'ordine; solo `segue`. */
  @Test
  fun cleanDropsRepeatsKeepsThreeInOrder() {
    val chips = segue("Primo", "primo ", "Che ore sono?", "Secondo", "Terzo", "Quarto") + AnswerChip("apri", "Meteo")
    assertEquals(listOf("Primo", "Secondo", "Terzo"), FollowUpPolicy.clean(chips, "che  ore sono?", emptyList()).map { it.value })
    assertTrue(FollowUpPolicy.clean(listOf(AnswerChip("apri", "Meteo"), AnswerChip("segue", null)), "x", emptyList()).isEmpty())
  }

  /** § 3.2 (DC-2: «due o tre») · Uno solo valido: nessuno; due validi: due. */
  @Test
  fun cleanNeedsAtLeastTwo() {
    assertEquals(emptyList<AnswerChip>(), FollowUpPolicy.clean(segue("Solo questo", "https://x"), "Domanda", emptyList()))
    assertEquals(listOf("Uno", "Due"), FollowUpPolicy.clean(segue("Uno", "Due"), "Domanda", emptyList()).map { it.value })
  }

  /**
   * E-6 dell'engine (risposte del 13/12) · Il filtro dei chip d'azione e' l'elenco esplicito dei tipi di PampAI, mai `{ true }`:
   * un `[[segue:…]]` non diventa mai un chip d'azione, su nessuna superficie.
   */
  @Test
  fun segueIsNeverAnActionChip() {
    assertFalse(AriaChips.accepts(AnswerChip(FollowUpPolicy.FOLLOW_UP_ID, "E per domani?")))
    assertTrue(AriaChips.accepts(AnswerChip("apri", "Meteo")))
    val engine = File("src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt").readText()
    val filters = Regex("""chipFilter = \{[^}]*\}""").findAll(engine).map { it.value }.toList()
    assertTrue("i filtri dei chip: $filters", filters.isNotEmpty() && filters.all { "AriaChips.accepts(chip)" in it })
  }
}
