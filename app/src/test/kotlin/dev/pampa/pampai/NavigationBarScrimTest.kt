package dev.pampa.pampai

import android.app.Application
import android.content.res.Configuration
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Punto 7 della .1b · Il velo di contrasto sotto la barra di navigazione resta spento dopo `enableEdgeToEdge()`, anche dopo
 * un cambio di configurazione (che lo riaccende). Lo stesso giro di `MainActivity.onCreate`, su un'attivita' semplice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NavigationBarScrimTest {

  class EdgeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
      super.onCreate(savedInstanceState)
      enableEdgeToEdge()
      navigationBarScrimOff()
    }
  }

  @Test fun `spento dopo enableEdgeToEdge e rispento dopo un cambio di configurazione`() {
    val activity = Robolectric.buildActivity(EdgeActivity::class.java).setup().get()
    assertFalse(activity.window.isNavigationBarContrastEnforced)

    // Quello che fa la vista di enableEdgeToEdge a un cambio di configurazione: lo riaccende.
    activity.window.isNavigationBarContrastEnforced = true
    activity.onConfigurationChanged(Configuration(activity.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE })
    shadowOf(Looper.getMainLooper()).idle()

    assertFalse("dopo la rotazione il velo e' tornato", activity.window.isNavigationBarContrastEnforced)
  }
}
