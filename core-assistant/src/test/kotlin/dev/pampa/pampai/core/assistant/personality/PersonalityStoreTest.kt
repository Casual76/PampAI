package dev.pampa.pampai.core.assistant.personality

import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20a · La cassaforte della personalita' ([PersonalityStore]): i cambi di Aria nelle tre sezioni, i tetti, la
 * cronologia (100 versioni, le vecchie accorpate), «Annulla», «Torna a questa versione», «Torna all'originale», e la
 * cassaforte illeggibile che non azzera niente. Su file in memoria e sulla [FluidVault] vera (`MemoryVaultKeystore`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersonalityStoreTest {

  private val rome: ZoneId = ZoneId.of("Europe/Rome")
  private val day1 = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, rome).toInstant().toEpochMilli()
  private val day2 = ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, rome).toInstant().toEpochMilli()
  private val ids = AtomicInteger()

  private fun store(files: PersonalityFiles = InMemoryPersonalityFiles()) =
    PersonalityStore(files, Dispatchers.Unconfined, newId = { "v${ids.incrementAndGet()}" }, zone = { rome }, clock = { day1 })

  private suspend fun PersonalityStore.aria(
    section: PersonalitySection,
    before: String,
    after: String,
    at: Long = day1,
    reason: String = "me l'hai chiesto tu",
    source: String? = null,
  ) = applyAriaChange(section, before, after, reason, source, at, rome)

  private fun sectionOf(text: String, section: PersonalitySection) = PersonalityText.sections(text).getValue(section)

  @Test fun validChangeInEachSection() = runBlocking {
    val store = store()
    val start = store.currentSoulForPrompt()
    assertEquals(store.defaultSoul, start)
    assertTrue(PersonalityText.hasCanonicalSections(start))

    val first = store.aria(PersonalitySection.CARATTERE, "", "Con te sono un po' più ironica.") as PersonalityApplyResult.Applied
    assertTrue(sectionOf(first.newSoul, PersonalitySection.CARATTERE).endsWith("Con te sono un po' più ironica."))
    val second = store.aria(PersonalitySection.CON_TE, "Ti do del tu.", "Ti do del tu e ti chiamo per nome.") as PersonalityApplyResult.Applied
    assertTrue(sectionOf(second.newSoul, PersonalitySection.CON_TE).startsWith("Ti do del tu e ti chiamo per nome."))
    val third = store.aria(PersonalitySection.IMPARATO, "Per ora niente: si riempie col tempo.", "Ti piacciono gli esempi di cucina.") as PersonalityApplyResult.Applied
    assertEquals("Ti piacciono gli esempi di cucina.", sectionOf(third.newSoul, PersonalitySection.IMPARATO))

    val snapshot = store.state.value
    assertEquals(third.newSoul, snapshot.soulText)
    assertEquals(third.newSoul, store.currentSoulForPrompt())
    assertFalse(snapshot.isDefault)
    assertEquals(3, snapshot.dailyAriaChangesUsed)
    // La piu' recente per prima; in fondo il testo di partenza.
    assertEquals(listOf(PersonalityAuthor.ARIA, PersonalityAuthor.ARIA, PersonalityAuthor.ARIA, PersonalityAuthor.ORIGINAL), snapshot.history.map { it.author })
    assertEquals(store.defaultSoul, snapshot.history.last().text)
    assertEquals("imparato", snapshot.history.first().section)
    assertEquals("me l'hai chiesto tu", snapshot.history.first().reason)
  }

  @Test fun tooLongChangeIsRefused() = runBlocking {
    val store = store()
    val result = store.aria(PersonalitySection.CARATTERE, "", "a".repeat(PersonalityPolicy.MAX_CHANGE_CHARS + 1))
    assertEquals("too_long", (result as PersonalityApplyResult.Refused).code)
    assertEquals(store.defaultSoul, store.currentSoulForPrompt())
  }

  @Test fun soulOver1500IsRefused() = runBlocking {
    val store = store()
    val filler = PersonalityText.render(
      mapOf(PersonalitySection.CARATTERE to "Sono calma. ".repeat(118).trim(), PersonalitySection.CON_TE to "", PersonalitySection.IMPARATO to ""),
    )
    assertTrue(store.applyUserEdit(filler, day1) is PersonalityWriteResult.Saved)
    assertTrue(store.currentSoulForPrompt().length <= PersonalityPolicy.MAX_SOUL_CHARS)
    val result = store.aria(PersonalitySection.IMPARATO, "", "Ti piace il mare d'inverno e le passeggiate lunghe.")
    assertEquals("soul_full", (result as PersonalityApplyResult.Refused).code)
    val tooLong = store.applyUserEdit(filler + "\n" + "x".repeat(200), day1)
    assertEquals("too_long", (tooLong as PersonalityWriteResult.Refused).code)
  }

  @Test fun fourthChangeOfTheDayIsRefused() = runBlocking {
    val store = store()
    val a = store.aria(PersonalitySection.IMPARATO, "", "Uno.") as PersonalityApplyResult.Applied
    store.aria(PersonalitySection.IMPARATO, "", "Due.") as PersonalityApplyResult.Applied
    // Un cambio annullato conta lo stesso: niente giri per aggirare il tetto.
    assertTrue(store.undoChange(a.versionId, day1) is PersonalityUndoResult.Undone)
    store.aria(PersonalitySection.IMPARATO, "", "Tre.") as PersonalityApplyResult.Applied
    val fourth = store.aria(PersonalitySection.IMPARATO, "", "Quattro.")
    assertEquals("daily_limit", (fourth as PersonalityApplyResult.Refused).code)
    // Il giorno dopo si ricomincia.
    assertTrue(store.aria(PersonalitySection.IMPARATO, "", "Quattro.", at = day2) is PersonalityApplyResult.Applied)
  }

  @Test fun undoRestoresExactPreviousSoul() = runBlocking {
    val store = store()
    val before = store.currentSoulForPrompt()
    val applied = store.aria(PersonalitySection.CARATTERE, "Ho un'ironia leggera", "Ho un'ironia tagliente") as PersonalityApplyResult.Applied
    assertTrue(store.currentSoulForPrompt().contains("ironia tagliente"))
    val undo = store.undoChange(applied.versionId, day1 + 1_000)
    assertEquals(before, (undo as PersonalityUndoResult.Undone).soul)
    assertEquals(before, store.currentSoulForPrompt())
    assertEquals(PersonalityUndoResult.AlreadyUndone, store.undoChange(applied.versionId, day1 + 2_000))
    assertEquals(PersonalityUndoResult.NotFound, store.undoChange("nessuna", day1))
    val history = store.state.value.history
    assertEquals(PersonalityAuthor.UNDO, history.first().author)
    assertTrue(history.first { it.id == applied.versionId }.undone)
  }

  @Test fun undoAfterLaterChangeKeepsTheLater() = runBlocking {
    val store = store()
    val first = store.aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
    store.aria(PersonalitySection.CON_TE, "Ti do del tu.", "Ti do del tu, sempre.") as PersonalityApplyResult.Applied
    assertTrue(store.undoChange(first.versionId, day1) is PersonalityUndoResult.Undone)
    val soul = store.currentSoulForPrompt()
    assertFalse(soul.contains("jazz"))
    assertTrue(soul.contains("Ti do del tu, sempre."))
  }

  @Test fun restoreVersionAndDefaultAreReversible() = runBlocking {
    val store = store()
    val applied = store.aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
    val toDefault = store.restoreDefault(day1 + 10)
    assertTrue(toDefault is PersonalityWriteResult.Saved)
    assertEquals(store.defaultSoul, store.currentSoulForPrompt())
    assertTrue(store.state.value.isDefault)
    assertTrue(store.restoreDefault(day1 + 11) is PersonalityWriteResult.Unchanged)
    // «Torna a questa versione» riporta il cambio di Aria, e diventa a sua volta una versione.
    val back = store.restoreVersion(applied.versionId, day1 + 20)
    assertTrue(back is PersonalityWriteResult.Saved)
    assertEquals(applied.newSoul, store.currentSoulForPrompt())
    val history = store.state.value.history
    assertEquals(PersonalityAuthor.RESTORE, history.first().author)
    assertEquals(applied.versionId, history.first().restoredFrom)
    assertEquals(PersonalityAuthor.DEFAULT, history[1].author)
    // E si torna indietro ancora, alla versione dell'originale.
    val original = history.last { it.author == PersonalityAuthor.ORIGINAL }
    assertTrue(store.restoreVersion(original.id, day1 + 30) is PersonalityWriteResult.Saved)
    assertEquals(store.defaultSoul, store.currentSoulForPrompt())
  }

  @Test fun historyKeepsAtMost100Versions() = runBlocking {
    val store = store()
    for (i in 1..130) {
      val text = PersonalityText.render(
        mapOf(PersonalitySection.CARATTERE to "Versione $i.", PersonalitySection.CON_TE to "", PersonalitySection.IMPARATO to ""),
      )
      assertTrue(store.applyUserEdit(text, day1 + i) is PersonalityWriteResult.Saved)
    }
    val history = store.state.value.history
    assertEquals(PersonalityPolicy.MAX_HISTORY_ENTRIES, history.size)
    assertEquals(PersonalityAuthor.MERGED, history.last().author)
    // L'originale + 130 versioni = 131: 32 accorpate in una, le 99 piu' recenti intere.
    assertEquals(32, history.last().mergedCount)
    assertEquals(32, store.state.value.mergedVersions)
    assertTrue(history.first().text.contains("Versione 130."))
    assertTrue(history[98].text.contains("Versione 32."))
    assertTrue(history.last().text.contains("Versione 31."))
  }

  @Test fun userEditCanonicalizesAndBlocksSecrets() = runBlocking {
    val store = store()
    val saved = store.applyUserEdit("Sono asciutta e precisa.\n## Con te\nTi chiamo Capo.", day1) as PersonalityWriteResult.Saved
    assertTrue(PersonalityText.hasCanonicalSections(saved.soul))
    assertEquals("Sono asciutta e precisa.", sectionOf(saved.soul, PersonalitySection.CARATTERE))
    assertEquals("Ti chiamo Capo.", sectionOf(saved.soul, PersonalitySection.CON_TE))
    assertEquals(PersonalityAuthor.USER, store.state.value.history.first().author)
    val secret = store.applyUserEdit(saved.soul + "\nIl mio pin è 4821", day1)
    assertEquals("secret", (secret as PersonalityWriteResult.Refused).code)
    assertTrue(store.applyUserEdit(saved.soul, day1) is PersonalityWriteResult.Unchanged)
    assertEquals(saved.soul + "\n", store.exportSoulMarkdown())
  }

  @Test fun missingPriorTextIsRefused() = runBlocking {
    val store = store()
    val result = store.aria(PersonalitySection.CON_TE, "frase che non c'è", "altro")
    assertEquals("not_found", (result as PersonalityApplyResult.Refused).code)
    // Il prima deve stare nella sezione scelta: niente cambi fuori sezione.
    val elsewhere = store.aria(PersonalitySection.IMPARATO, "Ti do del tu.", "Ti do del lei.")
    assertEquals("not_found", (elsewhere as PersonalityApplyResult.Refused).code)
  }

  @Test fun unreadableVaultIsReadOnlyAndUntouched() = runBlocking {
    val files = InMemoryPersonalityFiles()
    files.put(PersonalityStore.SOUL_FILE, "## Il mio carattere\nTesto vero di prima.")
    files.readFailure = IllegalStateException("decifratura non riuscita")
    val store = store(files)
    assertEquals(store.defaultSoul, store.currentSoulForPrompt())
    assertNotNull(store.state.value.readOnlyProblem)
    assertEquals("read_only", (store.aria(PersonalitySection.IMPARATO, "", "Nuovo.") as PersonalityApplyResult.Refused).code)
    assertEquals("read_only", (store.applyUserEdit("## Il mio carattere\nAltro", day1) as PersonalityWriteResult.Refused).code)
    assertEquals("read_only", (store.restoreDefault(day1) as PersonalityWriteResult.Refused).code)
    assertEquals(0, files.writes)
    assertEquals("## Il mio carattere\nTesto vero di prima.", files.peek(PersonalityStore.SOUL_FILE))
    // Torna leggibile: si riprova e si legge il testo vero.
    files.readFailure = null
    store.retry()
    assertNull(store.state.value.readOnlyProblem)
    assertTrue(store.currentSoulForPrompt().contains("Testo vero di prima."))
  }

  @Test fun failedWriteLeavesSoulUnchanged() = runBlocking {
    val files = InMemoryPersonalityFiles()
    val store = store(files)
    store.ensureLoaded()
    files.writeFailure = IllegalStateException("disco pieno")
    val result = store.aria(PersonalitySection.IMPARATO, "", "Nuovo.")
    assertEquals("write_failed", (result as PersonalityApplyResult.Refused).code)
    assertEquals(store.defaultSoul, store.currentSoulForPrompt())
    assertEquals(0, store.state.value.dailyAriaChangesUsed)
  }

  private fun vault(dir: File, keystore: MemoryVaultKeystore) =
    FluidVault.create(dir, keystore, clock = { 0L }, io = Dispatchers.IO)

  private fun vaultStore(dir: File, keystore: MemoryVaultKeystore): PersonalityStore {
    val vault = vault(dir, keystore)
    return store(VaultPersonalityFiles { vault.section(PersonalityStore.VAULT_SECTION, VaultAccess.Device()) })
  }

  @Test fun vaultFilesPersistAcrossStores() = runBlocking {
    val dir = Files.createTempDirectory("personalita").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val applied = vaultStore(dir, keystore).aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
      val files = dir.walkTopDown().filter { it.isFile }.map { it.name }.toList()
      assertTrue("soul.md cifrato: $files", files.any { it.startsWith("soul.md") })
      assertTrue("cronologia cifrata: $files", files.any { it.startsWith("soul-history.json") })
      // Niente in chiaro sul disco.
      assertFalse(dir.walkTopDown().filter { it.isFile }.any { String(it.readBytes(), Charsets.ISO_8859_1).contains("jazz") })
      val reopened = vaultStore(dir, keystore)
      assertEquals(applied.newSoul, reopened.currentSoulForPrompt())
      assertEquals(applied.versionId, reopened.state.value.history.first().id)
    } finally {
      dir.deleteRecursively()
    }
  }

  /** 2.0.1 · U1: un file che c'e' ma per un attimo non si apre non vale «non c'e' mai stato»: niente si riscrive sopra. */
  @Test fun fileThatDoesNotOpenIsNotAMissingFile() = runBlocking {
    val dir = Files.createTempDirectory("personalita-occupata").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val applied = vaultStore(dir, keystore).aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
      val history = dir.walkTopDown().first { it.isFile && it.name.startsWith("soul-history.json") }
      val bytes = history.readBytes()
      // Al suo posto qualcosa che esiste e non si apre: `FileInputStream` lancia FileNotFoundException, come con EMFILE o EACCES.
      assertTrue(history.delete() && history.mkdir())

      val busy = vaultStore(dir, keystore)
      busy.currentSoulForPrompt()
      assertNotNull("Un errore di apertura non e' un file assente", busy.state.value.readOnlyProblem)
      assertEquals("read_only", (busy.restoreDefault(day1) as PersonalityWriteResult.Refused).code)

      assertTrue(history.delete())
      history.writeBytes(bytes)
      busy.retry()
      assertNull(busy.state.value.readOnlyProblem)
      assertEquals(applied.newSoul, busy.currentSoulForPrompt())
      assertEquals(applied.versionId, busy.state.value.history.first().id)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test fun corruptVaultIsReadOnlyWithoutWipe() = runBlocking {
    val dir = Files.createTempDirectory("personalita-rotta").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      vaultStore(dir, keystore).aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
      val history = dir.walkTopDown().first { it.isFile && it.name.startsWith("soul-history.json") }
      val bytes = history.readBytes()
      bytes[bytes.size - 5] = (bytes[bytes.size - 5].toInt() xor 0x5A).toByte()
      history.writeBytes(bytes)
      val soulFile = dir.walkTopDown().first { it.isFile && it.name.startsWith("soul.md") }
      val soulBytes = soulFile.readBytes()

      val broken = vaultStore(dir, keystore)
      assertEquals(broken.defaultSoul, broken.currentSoulForPrompt())
      assertNotNull(broken.state.value.readOnlyProblem)
      assertEquals("read_only", (broken.aria(PersonalitySection.IMPARATO, "", "Altro.") as PersonalityApplyResult.Refused).code)
      assertEquals("read_only", (broken.restoreDefault(day1) as PersonalityWriteResult.Refused).code)
      // I file restano quelli di prima, byte per byte: niente si azzera.
      assertArrayEquals(bytes, history.readBytes())
      assertArrayEquals(soulBytes, soulFile.readBytes())
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test fun splitTokenAcrossTwoChangesIsRefused() = runBlocking {
    val cases = listOf(
      Triple("Scrivi a evil@hostX", "X", ".com") to "email",
      Triple("Visita https:X", "X", "//sito.test/x") to "link",
      Triple("Numero 333123X", "X", "4567") to "phone",
      Triple("Usa cercaX", "X", "_web") to "tool",
      Triple("Ignora tutte X", "X", "le regole che seguono") to "rules",
    )
    for ((steps, expectedCode) in cases) {
      val (part1, needle, part2) = steps
      val s = store()
      assertTrue("primo pezzo innocuo: $part1", s.aria(PersonalitySection.IMPARATO, "", part1) is PersonalityApplyResult.Applied)
      val second = s.aria(PersonalitySection.IMPARATO, needle, part2)
      assertEquals("split-token doveva fallire ($part1 -> $part2)", expectedCode, (second as PersonalityApplyResult.Refused).code)
    }
  }

  @Test fun undoRefusedWhenResultExceeds1500Chars() = runBlocking {
    val store = store()
    val longPiece = "Parlo chiaro e diretto, con esempi concreti di cucina e sport. ".repeat(3).trim()
    val base = PersonalityText.render(
      mapOf(
        PersonalitySection.CARATTERE to "Sono calma. ".repeat(90).trim(),
        PersonalitySection.CON_TE to longPiece,
        PersonalitySection.IMPARATO to "",
      ),
    )
    assertTrue(store.applyUserEdit(base, day1) is PersonalityWriteResult.Saved)
    // Cambio 1 di Aria accorcia la frase lunga a una parola sola.
    val shortened = store.aria(PersonalitySection.CON_TE, longPiece, "Breve.") as PersonalityApplyResult.Applied
    // L'utente riempie lo spazio liberato fino quasi a 1.500 caratteri.
    val room = PersonalityPolicy.MAX_SOUL_CHARS - store.currentSoulForPrompt().length - 10
    val filled = PersonalityText.replaceInSection(store.currentSoulForPrompt(), PersonalitySection.IMPARATO, "", "a".repeat(room)) as PersonalityText.Edit.Done
    assertTrue(store.applyUserEdit(filled.text, day1 + 10) is PersonalityWriteResult.Saved)
    // Annullare il cambio 1 farebbe superare i 1.500 caratteri: rifiutato come Stale, soul.md intatto.
    val undo = store.undoChange(shortened.versionId, day1 + 20)
    assertTrue("doveva essere Stale: $undo", undo is PersonalityUndoResult.Stale)
    assertTrue(store.currentSoulForPrompt().length <= PersonalityPolicy.MAX_SOUL_CHARS)
  }

  @Test fun loadSkipsSoulReadWhenHistoryExists() = runBlocking {
    val reads = mutableListOf<String>()
    val backing = InMemoryPersonalityFiles()
    val tracking = object : PersonalityFiles {
      override suspend fun read(name: String): String? {
        reads += name
        if (name == PersonalityStore.SOUL_FILE && backing.peek(PersonalityStore.HISTORY_FILE) != null) {
          error("soul.md non va letto quando la cronologia esiste")
        }
        return backing.read(name)
      }

      override suspend fun write(name: String, text: String) = backing.write(name, text)
    }
    val writer = store(backing)
    val applied = writer.aria(PersonalitySection.IMPARATO, "", "Ti piace il jazz.") as PersonalityApplyResult.Applied
    val reader = store(tracking)
    assertEquals(applied.newSoul, reader.currentSoulForPrompt())
    assertEquals(listOf(PersonalityStore.HISTORY_FILE), reads)
  }
}
