package dev.pampa.pampai.feature.assistant.session

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationColors
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDefaults
import kotlin.math.pow

/**
 * F12.pampai.8a · «Modo Aria» (P-80, K-13.pampai.1): l'aspetto che il campo del pop-up chiede alla Fluid Keyboard, nella
 * **variante B «Quasi trasparente»** scelta da Alessio il 13/12 (D-112 della tastiera): niente fondo (`bed:clear`), solo
 * i tasti con un filo sottile, la barra senza fondo, la Perla e gli strumenti di Aria spenti nella barra, il fascio
 * della dettatura disegnato da PampAI (`glowBy:app`) e il foglio del pop-up che continua sotto la tastiera senza
 * cucitura (`top:0;seam:none`).
 *
 * **La stringa la scrive il modulo dell'engine** ([FluidKeyboardLook.token]), mai a mano: qui ci sono solo i valori
 * tipizzati. Le prove la confrontano carattere per carattere con la riga di riferimento di `P-80-modo-aria.md`.
 *
 * I colori del foglio e dell'alone delle parole dal vivo vengono da `under[0]` (`design/T15/NOTE.md` della tastiera): se
 * cambiano qui, vanno mandati alla tastiera, che ricontrolla i tasti (P-80).
 */
object AriaKeyboardLook {

  /** Il foglio del pop-up, chiaro e scuro: il primo colore di `under`. */
  const val SheetLight: Long = 0xFFE4DFF4
  const val SheetDark: Long = 0xFF16141F

  /** I quattro colori della pagina sotto la tastiera (foglio e luce), chiaro. */
  val UnderLight: List<Long> = listOf(SheetLight, 0xFF9774F2, 0xFF5E7AF2, 0xFF49C0B7)

  /** I quattro colori della pagina sotto la tastiera (foglio e luce), scuro. */
  val UnderDark: List<Long> = listOf(SheetDark, 0xFF5F449A, 0xFF3B4E9A, 0xFF247F79)

  /** Le lettere dei tasti e della barra (le parole suggerite stanno sopra la luce senza velo). */
  const val InkLight: Long = 0xFF141925
  const val InkDark: Long = 0xFFFFFFFF

  /** Il foglio sotto il campo e sotto la tastiera sui Samsung (niente sfocatura fra finestre): quasi pieno, 92 %. */
  const val SheetBackingAlpha: Float = 0.92f

  /** Il contrasto minimo delle parole della barra sopra la luce (WCAG AA, testo normale). */
  const val MinContrast: Double = 4.5

  private val Light = FluidKeyboardLook.Palette(
    under = UnderLight.map { it.toInt() },
    key = 0xD9FFFFFF.toInt(),
    fn = 0x99B4BBD3.toInt(),
    ink = InkLight.toInt(),
    edge = 0x29141925,
    accent = 0xFF6A4DF5.toInt(),
    glow = FluidKeyboardLook.Glow.Aurora,
  )

  private val Dark = FluidKeyboardLook.Palette(
    under = UnderDark.map { it.toInt() },
    key = 0xB82A2C38.toInt(),
    fn = 0xB81C1E27.toInt(),
    ink = InkDark.toInt(),
    edge = 0x33FFFFFF,
    accent = 0xFF7E66FF.toInt(),
  )

  /** L'aspetto della variante B per il tema della pagina: in quello scuro cambia solo `mode`. */
  fun look(darkTheme: Boolean): FluidKeyboardLook = FluidKeyboardLook(
    id = "aria",
    mode = if (darkTheme) FluidKeyboardLook.Mode.Dark else FluidKeyboardLook.Mode.Light,
    bed = FluidKeyboardLook.Bed.Clear,
    radius = 12,
    bar = FluidKeyboardLook.Bar.Clear,
    pearl = false,
    tools = false,
    top = 0,
    seam = FluidKeyboardLook.Seam.None,
    glowBy = FluidKeyboardLook.GlowBy.App,
    colors = Light,
    darkColors = Dark,
  )

  /**
   * L'aspetto da chiedere adesso: nessuno a schermo bloccato (il contratto è spento, § 6.1), ma il campo continua a
   * dichiarare `dev.pampa.voice=1` (lo fa `FluidImeLink` col suo `voice`), così la tastiera non apre mai un ascolto suo.
   */
  fun lookFor(darkTheme: Boolean, locked: Boolean): FluidKeyboardLook? = if (locked) null else look(darkTheme)

  /** Il foglio del pop-up: `under[0]`. */
  fun sheetColor(darkTheme: Boolean): Color = Color(if (darkTheme) SheetDark else SheetLight)

  /**
   * Il foglio sotto il campo e il suo prolungamento sotto la tastiera: al 92 % (Samsung, P-80), pieno con «Riduci
   * trasparenza» o col contrasto alto ([opaque]).
   */
  fun sheetBackingColor(darkTheme: Boolean, opaque: Boolean): Color =
    sheetColor(darkTheme).copy(alpha = if (opaque) 1f else SheetBackingAlpha)

  /** Le parole dal vivo (K-14) nei colori dell'aspetto: l'`ink` e il viola di Aria (`NOTE.md`). */
  fun liveDictationColors(darkTheme: Boolean): FluidLiveDictationColors {
    val ink = Color(if (darkTheme) InkDark else InkLight)
    val accent = if (darkTheme) Color(0xFFC9BCFF) else Color(0xFF5B3FE8)
    return FluidLiveDictationColors(ink = ink, accent = accent, press = FluidLiveDictationDefaults.pressColor(ink))
  }

  /** La luminanza relativa WCAG 2.x di un colore opaco `AARRGGBB` (l'alfa si ignora: va composto prima). */
  fun relativeLuminance(argb: Long): Double {
    fun channel(shift: Int): Double {
      val c = ((argb shr shift) and 0xFF).toDouble() / 255.0
      return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
  }

  /** Il rapporto di contrasto WCAG fra due colori opachi. */
  fun contrast(a: Long, b: Long): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
  }

  /** [top] con opacità [alpha] sopra [bottom] opaco: il colore che si vede, opaco. */
  fun composite(top: Long, alpha: Float, bottom: Long): Long {
    fun mix(shift: Int): Long {
      val t = (top shr shift) and 0xFF
      val b = (bottom shr shift) and 0xFF
      return Math.round(t * alpha + b * (1f - alpha)).toLong().coerceIn(0, 255)
    }
    return (0xFFL shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
  }
}
