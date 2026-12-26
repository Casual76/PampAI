package dev.pampa.pampai.feature.assistant.session

import android.app.Application
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.imelink.FluidImeLink
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook
import dev.antigravity.fluidengine.imelink.FluidVoiceLink
import dev.antigravity.fluidengine.imelink.FluidVoiceLinkContract
import dev.antigravity.fluidengine.imelink.fluidNoPersonalizedLearning
import java.io.File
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
 * F12.pampai.8a · «Modo Aria» (P-80, variante B «Quasi trasparente»): la riga che la tastiera si aspetta la scrive il
 * modulo dell'engine, identica carattere per carattere a quella di riferimento; le parole della barra reggono ≥ 4,5:1
 * sopra tutti i colori di `under` e sopra il foglio al 92 % (Samsung) su nero e su bianco, nei due temi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AriaKeyboardLookTest {

  private val context: Application = ApplicationProvider.getApplicationContext()

  @Test fun lightTokenIsTheP80LineByteForByte() {
    val token = AriaKeyboardLook.look(darkTheme = false).token()
    assertEquals(P80_LOOK, token)
    assertEquals(365, token.length)
    val full = FluidKeyboardLook.privateImeOptions(AriaKeyboardLook.look(darkTheme = false), voice = true)
    assertEquals(P80_LINE, full)
    // La riga del documento: se qualcuno la cambia lì (o sposta il file), la prova fallisce subito (N-1).
    val doc = listOf(File("../docs/piano-4.0/richieste/P-80-modo-aria.md"), File("docs/piano-4.0/richieste/P-80-modo-aria.md"))
      .firstOrNull { it.exists() }
    assertNotNull("P-80-modo-aria.md non trovato per il confronto byte-per-byte", doc)
    val line = doc!!.readLines(Charsets.UTF_8).single { it.startsWith(FluidKeyboardLook.LookTokenPrefix) }
    assertEquals(line, full)
    assertEquals(line.substringBefore(','), token)
  }

  @Test fun darkTokenChangesOnlyTheMode() {
    val dark = AriaKeyboardLook.look(darkTheme = true).token()
    assertEquals(P80_LOOK.replace(";mode:light;", ";mode:dark;"), dark)
    assertEquals(FluidKeyboardLook.Mode.Dark, FluidKeyboardLook.read(dark).look!!.mode)
    // Il lettore della tastiera rilegge esattamente quello che ha scritto il modulo.
    assertEquals(AriaKeyboardLook.look(darkTheme = true), FluidKeyboardLook.read(dark).look)
    assertTrue(FluidKeyboardLook.read(dark).ignoredKeys.isEmpty())
  }

  @Test fun inkReadsOnEveryUnderColor() {
    for (under in AriaKeyboardLook.UnderLight) {
      val ratio = AriaKeyboardLook.contrast(AriaKeyboardLook.InkLight, under)
      assertTrue("chiaro su ${hex(under)}: $ratio", ratio >= AriaKeyboardLook.MinContrast)
    }
    for (under in AriaKeyboardLook.UnderDark) {
      val ratio = AriaKeyboardLook.contrast(AriaKeyboardLook.InkDark, under)
      assertTrue("scuro su ${hex(under)}: $ratio", ratio >= AriaKeyboardLook.MinContrast)
    }
    // I minimi dichiarati da P-80: 4,64:1 in chiaro e 4,79:1 in scuro.
    assertEquals(4.64, AriaKeyboardLook.UnderLight.minOf { AriaKeyboardLook.contrast(AriaKeyboardLook.InkLight, it) }, 0.01)
    assertEquals(4.79, AriaKeyboardLook.UnderDark.minOf { AriaKeyboardLook.contrast(AriaKeyboardLook.InkDark, it) }, 0.01)
  }

  @Test fun hazeReadsOverBlackAndWhite() {
    for (dark in listOf(false, true)) {
      val sheet = if (dark) AriaKeyboardLook.SheetDark else AriaKeyboardLook.SheetLight
      val ink = if (dark) AriaKeyboardLook.InkDark else AriaKeyboardLook.InkLight
      for (behind in listOf(0xFF000000, 0xFFFFFFFF)) {
        // Con lo screenshot sfocato sotto, e senza (l'app vera, nitida).
        for (tint in listOf(HazeTint, HazeTintBlind)) {
          val ratio = AriaKeyboardLook.contrast(ink, AriaKeyboardLook.composite(sheet, tint, behind))
          assertTrue("${if (dark) "scuro" else "chiaro"} al $tint sopra ${hex(behind)}: $ratio", ratio >= AriaKeyboardLook.MinContrast)
        }
      }
    }
  }

  /**
   * 2.0.2 · La nebbia sotto la barra della tastiera: una pagina di qualunque colore, la tinta, e sopra le luci di `under` una
   * sull'altra alla loro forza piena. In nessun ordine le parole suggerite si leggono peggio che sul colore peggiore di
   * `under`: la Fluid Keyboard tara su quei quattro colori anche le parole secondarie e i segni dei tasti, e così la sua
   * misura vale anche qui.
   */
  @Test fun hazeKeepsTheBarReadable() {
    for (dark in listOf(false, true)) {
      val under = if (dark) AriaKeyboardLook.UnderDark else AriaKeyboardLook.UnderLight
      val ink = if (dark) AriaKeyboardLook.InkDark else AriaKeyboardLook.InkLight
      val strength = if (dark) BlobDark else BlobLight
      val promised = under.minOf { AriaKeyboardLook.contrast(ink, it) }
      val pages = (0..7).map { 0xFF000000 or (if (it and 4 != 0) 0xFF0000 else 0) or (if (it and 2 != 0) 0xFF00 else 0) or (if (it and 1 != 0) 0xFF else 0) }
      for (page in pages) {
        val base = AriaKeyboardLook.composite(under[0], HazeTint, page)
        val lights = under.drop(1)
        val piles = lights.map { listOf(it) } + lights.flatMap { a -> lights.map { b -> listOf(a, b) } } + lights.flatMap { a -> lights.flatMap { b -> lights.map { c -> listOf(a, b, c) } } }
        for (pile in piles) {
          val seen = pile.fold(base) { below, light -> AriaKeyboardLook.composite(light, strength, below) }
          val ratio = AriaKeyboardLook.contrast(ink, seen)
          assertTrue("${if (dark) "scuro" else "chiaro"} sopra ${hex(page)} con ${pile.map(::hex)}: $ratio, promesso $promised", ratio >= promised)
        }
      }
    }
  }

  @Test fun sheetColorsComeFromUnderZero() {
    assertEquals(Color(0xFFE4DFF4), AriaKeyboardLook.sheetColor(darkTheme = false))
    assertEquals(Color(0xFF16141F), AriaKeyboardLook.sheetColor(darkTheme = true))
    val light = AriaKeyboardLook.liveDictationColors(darkTheme = false)
    val dark = AriaKeyboardLook.liveDictationColors(darkTheme = true)
    assertEquals(Color(0xFF141925), light.ink)
    assertEquals(Color(0xFF5B3FE8), light.accent)
    assertEquals(Color(0xFFFFFFFF), dark.ink)
    assertEquals(Color(0xFFC9BCFF), dark.accent)
  }

  @Test fun lockedHasNoLookButKeepsVoiceToken() {
    assertNull(AriaKeyboardLook.lookFor(darkTheme = false, locked = true))
    val link = FluidImeLink(context, AriaKeyboardLook.lookFor(darkTheme = false, locked = true), FluidVoiceLink(context, NoListener))
    val info = textEditor()
    link.onCreateInputConnection(info, null, View(context))
    assertEquals(FluidVoiceLinkContract.Token, info.privateImeOptions)
    assertFalse(info.privateImeOptions.contains(FluidKeyboardLook.LookTokenPrefix))
  }

  @Test fun temporaryChatAsksNoPersonalizedLearning() {
    val link = FluidImeLink(context, AriaKeyboardLook.lookFor(darkTheme = false, locked = false), FluidVoiceLink(context, NoListener), noPersonalizedLearning = true)
    val info = textEditor()
    link.onCreateInputConnection(info, null, View(context))
    assertTrue(info.fluidNoPersonalizedLearning())
    assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    assertEquals(P80_LINE, info.privateImeOptions)
  }

  private fun textEditor() = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }

  private fun hex(color: Long) = String.format("%08X", color)

  private object NoListener : FluidVoiceLink.Listener {
    override fun onListen() = Unit
    override fun onStop() = Unit
    override fun onCancel() = Unit
  }

  companion object {
    /** La riga di riferimento di `P-80-modo-aria.md` (tema chiaro): 365 caratteri d'aspetto, poi la dettatura unica. */
    const val P80_LOOK =
      "dev.pampa.keyboard.look=1;id:aria;mode:light;bed:clear;under:FFE4DFF4/FF9774F2/FF5E7AF2/FF49C0B7;key:D9FFFFFF;" +
        "fn:99B4BBD3;ink:FF141925;edge:29141925;radius:12;accent:FF6A4DF5;bar:clear;pearl:off;tools:off;top:0;seam:none;" +
        "glow:aurora;glowBy:app;d.under:FF16141F/FF5F449A/FF3B4E9A/FF247F79;d.key:B82A2C38;d.fn:B81C1E27;d.ink:FFFFFFFF;" +
        "d.edge:33FFFFFF;d.accent:FF7E66FF"
    const val P80_LINE = "$P80_LOOK,dev.pampa.voice=1"
  }
}
