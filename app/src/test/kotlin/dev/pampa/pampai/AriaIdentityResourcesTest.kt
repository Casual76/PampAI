package dev.pampa.pampai

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.LayerDrawable
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6a (PA-07) · L'identita' di Aria: l'icona di PampAI e' la Perla di engine-ai-ui (adattiva, con lo strato in
 * un colore solo), quella delle build di prova e' la Perla col segno «prova» sul fondo da cantiere, il tile e le
 * notifiche hanno la Perla monocromatica, e la pagina d'avvio prepara la Perla (`FluidAriaWarmUp`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AriaIdentityResourcesTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun res(path: String) = File(path).readText()

  private fun drawableId(name: String) = context.resources.getIdentifier(name, "drawable", context.packageName)

  @Test
  fun mainLauncherIsThePerla() {
    listOf("ic_launcher", "ic_launcher_round").forEach { name ->
      val xml = res("src/main/res/mipmap-anydpi-v26/$name.xml")
      assertTrue(name, xml.contains("@drawable/fluid_aria_launcher_background"))
      assertTrue(name, xml.contains("@drawable/fluid_aria_launcher_foreground"))
      assertTrue(name, xml.contains("<monochrome android:drawable=\"@drawable/fluid_aria_launcher_monochrome\""))
    }
    // La vecchia «a» disegnata non c'e' piu'.
    assertTrue(!File("src/main/res/drawable/ic_launcher_foreground.xml").exists())
  }

  @Test
  fun provaLauncherIsPerlaWithBadge() {
    listOf("ic_launcher", "ic_launcher_round").forEach { name ->
      val xml = res("src/diProva/res/mipmap-anydpi-v26/$name.xml")
      assertTrue(name, xml.contains("@drawable/ic_launcher_background"))
      assertTrue(name, xml.contains("@drawable/ic_launcher_foreground_prova"))
      assertTrue(name, xml.contains("<monochrome android:drawable=\"@drawable/ic_launcher_monochrome_prova\""))
    }
    val foreground = res("src/diProva/res/drawable/ic_launcher_foreground_prova.xml")
    assertTrue(foreground.contains("@drawable/fluid_aria_launcher_foreground") && foreground.contains("@drawable/ic_launcher_prova_badge"))
    val monochrome = res("src/diProva/res/drawable/ic_launcher_monochrome_prova.xml")
    assertTrue(monochrome.contains("@drawable/fluid_aria_launcher_monochrome") && monochrome.contains("@drawable/ic_launcher_prova_badge"))
    // Le prove girano sulla build debug: l'icona caricata davvero e' quella di prova, coi due strati e il segno.
    val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
    assertEquals(2, (icon.foreground as LayerDrawable).numberOfLayers)
    assertEquals(2, (icon.monochrome as LayerDrawable).numberOfLayers)
  }

  @Test
  fun tileAndNotificationsUsePerlaMono() {
    val mono = drawableId("fluid_aria_mark_mono")
    assertTrue("fluid_aria_mark_mono e' fra le risorse dell'app", mono != 0)
    val tile = context.packageManager.getServiceInfo(ComponentName(context, dev.pampa.pampai.assist.PampaiTileService::class.java), 0)
    assertEquals(mono, tile.icon)
    assertTrue(res("src/main/AndroidManifest.xml").contains("android:icon=\"@drawable/fluid_aria_mark_mono\""))
    // Le icone piccole delle notifiche (app e core) disegnano le stesse due gocce della Perla monocromatica.
    val engine = pathsOf(res("../engine/engine-ai-ui/src/main/res/drawable/fluid_aria_mark_mono.xml"))
    assertEquals(2, engine.size)
    assertEquals(engine, pathsOf(res("src/main/res/drawable/ic_tile_aria.xml")))
    assertEquals(engine, pathsOf(res("../core-assistant/src/main/res/drawable/ic_stat_aria.xml")))
    assertNotNull(context.getDrawable(R.drawable.ic_tile_aria))
  }

  @Test
  fun startupPageWarmsUpThePerla() {
    // Dentro PampaiTheme, nel ramo della pagina d'avvio (mentre DataStartup prepara il database), prima di StartupPage.
    val activity = res("src/main/kotlin/dev/pampa/pampai/MainActivity.kt")
    val theme = activity.indexOf("PampaiTheme(settings = engine)")
    val warmUp = activity.indexOf("FluidAriaWarmUp()")
    val startupPage = activity.indexOf("StartupPage(\n")
    val root = activity.indexOf("PampaiRoot(")
    assertTrue("PampaiTheme $theme < PampaiRoot $root < FluidAriaWarmUp $warmUp < StartupPage $startupPage", theme in 0 until root && root < warmUp && warmUp < startupPage)
  }

  private fun pathsOf(xml: String): List<String> = Regex("android:pathData=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()
}
