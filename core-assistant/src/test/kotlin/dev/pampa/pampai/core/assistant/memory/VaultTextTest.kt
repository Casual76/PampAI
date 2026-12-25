package dev.pampa.pampai.core.assistant.memory

import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.pampa.pampai.core.assistant.settings.VaultSettingChangesFiles
import dev.pampa.pampai.core.assistant.tools.Text
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2.0.1 · U1 e U3, i pezzi piccoli: «non c'e'» non e' «non si apre», e una parola intera non e' un pezzo di parola. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultTextTest {

  @Test
  fun missingIsNullButPresentAndNotOpeningThrows() = runBlocking {
    val dir = Files.createTempDirectory("cassaforte-testo").toFile()
    try {
      val section = FluidVault.create(dir, MemoryVaultKeystore(), clock = { 0L }, io = Dispatchers.IO).section("prova", VaultAccess.Device())
      val changes = VaultSettingChangesFiles { section }
      assertNull(section.readTextOrNull("cambi.json"))
      changes.write("cambi.json", "contenuto inventato")
      assertEquals("contenuto inventato", changes.read("cambi.json"))
      val file = section.file("cambi.json").file
      assertTrue(file.delete() && file.mkdir())
      assertTrue(runCatching { section.readTextOrNull("cambi.json") }.isFailure)
      assertTrue("il registro delle impostazioni usa la stessa lettura", runCatching { changes.read("cambi.json") }.isFailure)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun wholeWordsOnly() {
    assertTrue(Text.matchesWholeWords("roma", "Abita a Roma."))
    assertTrue(Text.matchesWholeWords("L'università", "Frequenta l’Universita di prova"))
    assertTrue(Text.matchesWholeWords("classe 4", "Frequenta la classe 4 B"))
    assertFalse(Text.matchesWholeWords("roma", "Legge un romanzo"))
    assertFalse(Text.matchesWholeWords("roma", "Colleziona cromature"))
    assertFalse(Text.matchesWholeWords("classe 4", "Frequenta la classe 5 B"))
    assertFalse("senza parole non si prende niente", Text.matchesWholeWords("a !", "Abita a Roma"))
  }
}
