package dev.pampa.pampai.core.assistant.sources

import android.content.Intent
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
 * F12.pampai.7a · Le regole con cui una fonte diventa un `Intent`: gli indirizzi F8.12 delle app (`FluidAddressTable`) legati
 * al pacchetto verificato, le pagine web solo `http`/`https`, i luoghi solo da un `geo:` costruito qui.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafeSourceUriTest {

  private val pkg = "dev.pampa.fluidweather"

  @Test
  fun appAddressesBindTheVerifiedPackage() {
    listOf(
      "classeviva://voti/oggi",
      "fluidweather://open/daily?placeId=gps",
      "fluidtransit://stop/1a2b",
      "mycloudgallery://media/foto-prova",
    ).forEach { address ->
      val intent = SafeSourceUri.deepLinkIntent(address, pkg)
      assertNotNull(address, intent)
      intent!!
      assertEquals(Intent.ACTION_VIEW, intent.action)
      assertEquals(pkg, intent.`package`)
      assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
      assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
      assertEquals(address, intent.dataString)
    }
  }

  @Test
  fun forbiddenSchemesNeverOpenAnApp() {
    listOf(
      "http://esempio.invalid/a", "https://esempio.invalid/a", "file://host/sdcard/x", "javascript://host/alert(1)",
      "content://host/dati", "data://host/x", "intent://host/#Intent;end", "android-app://host/x", "blob://host/x",
      "about://host/blank", "vbscript://host/x", "tel://host/123", "sms://host/1", "smsto://host/1", "mms://host/1",
      "mailto://host/x", "geo://host/0,0", "market://details/x",
    ).forEach { assertNull(it, SafeSourceUri.deepLink(it, pkg)) }
  }

  @Test
  fun malformedAddressesAreRefused() {
    listOf(
      "fluidweather://utente@open/daily",
      "fluidweather://utente:segreto@open/daily",
      "fluidweather://open:0/daily",
      "fluidweather://open:70000/daily",
      "fluidweather://open:/daily",
      "fluidweather://open/da ily",
      "fluidweather://open/daily\u0000",
      "fluidweather://open/\u202Edaily",
      "fluidweather://open/daily%0A",
      "fluidweather://open/x%E2%80%AE",
      "fluidweather:///senza-host",
      "fluidweather:open",
      "Fluid weather://open",
      "x://open/a",
      "fluidweather://open/" + "a".repeat(SafeSourceUri.MAX_LENGTH),
      "",
      "   ",
    ).forEach { assertNull(it, SafeSourceUri.deepLink(it, pkg)) }
    assertNotNull(SafeSourceUri.deepLink("fluidweather://open:8080/daily", pkg))
  }

  @Test
  fun aPackageMustBeWellFormed() {
    assertNull(SafeSourceUri.deepLink("fluidweather://open/daily", null))
    assertNull(SafeSourceUri.deepLink("fluidweather://open/daily", ""))
    assertNull(SafeSourceUri.deepLink("fluidweather://open/daily", "non un pacchetto"))
    assertNull(SafeSourceUri.deepLink("fluidweather://open/daily", "singolo"))
    assertTrue(SafeSourceUri.isPackageName("dev.pampa.fluidify"))
    assertFalse(SafeSourceUri.isPackageName("dev..pampa"))
  }

  @Test
  fun webPagesAreOnlyHttpOrHttps() {
    assertNotNull(SafeSourceUri.web("https://www.wikipedia.org/wiki/Firenze"))
    assertNotNull(SafeSourceUri.web("http://esempio.invalid/pagina?q=1#parte"))
    listOf(
      "javascript:alert(1)", "file:///sdcard/x", "intent://x#Intent;end", "content://com.android.calendar/events/1",
      "data:text/html,ciao", "https://utente@esempio.invalid/", "https://esempio.invalid/\u0000",
      "https://esempio.invalid/\u202Eabc", "ftp://esempio.invalid/", "https:///senza-host",
    ).forEach { assertNull(it, SafeSourceUri.web(it)) }
    val intent = SafeSourceUri.webIntent("https://openfreemap.org/")!!
    assertNull("il browser lo sceglie il sistema", intent.`package`)
    assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
    assertEquals("openfreemap.org", SafeSourceUri.domainOf("https://www.openfreemap.org/x"))
  }

  @Test
  fun geoIsBuiltOnlyFromValidCoordinates() {
    assertEquals("geo:43.769600,11.255800?q=43.769600,11.255800", SafeSourceUri.geoUri(43.7696, 11.2558))
    assertNull(SafeSourceUri.geoUri(Double.NaN, 11.0))
    assertNull(SafeSourceUri.geoUri(95.0, 11.0))
    assertNull(SafeSourceUri.geoUri(43.0, 181.0))
    assertNull(SafeSourceUri.geoUri(0.0, 0.0))
    assertEquals(43.7696 to 11.2558, SafeSourceUri.parseGeo("geo:43.7696,11.2558?z=15"))
    assertEquals(-33.5 to 151.25, SafeSourceUri.parseGeo("geo:-33.5,151.25;u=10"))
    assertNull(SafeSourceUri.parseGeo("geo:0,0"))
    assertNull(SafeSourceUri.parseGeo("geo:abc,def"))
    assertNull(SafeSourceUri.parseGeo("https://maps.invalid/?q=1,2"))
    assertNull(SafeSourceUri.parseGeo("geo:43.7\u0000,11.2"))
    val intent = SafeSourceUri.geoIntent(43.7696, 11.2558)!!
    assertEquals(Intent.ACTION_VIEW, intent.action)
    assertTrue(intent.dataString!!.startsWith("geo:43.769600,11.255800"))
  }

  @Test
  fun schemesNormalizeAndMinusZeroIsClean() {
    assertEquals("fluidweather://open/daily", SafeSourceUri.deepLink("FluidWeather://open/daily", pkg).toString())
    assertEquals("https://esempio.invalid/a", SafeSourceUri.web("HTTPS://esempio.invalid/a").toString())
    assertEquals("geo:0.000000,11.255800?q=0.000000,11.255800", SafeSourceUri.geoUri(-0.0, 11.2558))
  }
}
