package dev.pampa.pampai

import androidx.activity.ComponentActivity

/**
 * Punto 7 della F12.pampai.1b: Android stende sotto la barra di navigazione a tre tasti un velo di contrasto (un nero al 40%
 * circa, su tutta la larghezza), che sopra il vetro e' una fascia scura in fondo. PampAI disegna da se' fino al bordo: lo
 * spegne dopo `enableEdgeToEdge()`, e lo rispegne dopo ogni cambio di configurazione, perche' `enableEdgeToEdge()` lo
 * riaccende (come la galleria dell'engine, `engine/sample/.../GalleryActivity.kt:133–141`).
 */
internal fun ComponentActivity.navigationBarScrimOff() {
  window.isNavigationBarContrastEnforced = false
  addOnConfigurationChangedListener { window.decorView.post { window.isNavigationBarContrastEnforced = false } }
}
