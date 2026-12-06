package dev.pampa.pampai.core.assistant.variant

/**
 * Che build di PampAI e' questa, per chi sta in `core-assistant` (che non vede il `BuildConfig` dell'app).
 *
 * [testBuild] e' vero nelle build di prova, la `debug` e la `prova` (pacchetto `dev.pampa.pampai.debug`, PA-23), falso
 * nella vera. Lo da' `:app` con Hilt da `BuildConfig.TEST_VARIANT` (`app/…/di/VariantModule.kt`). Serve a PA-24: nelle
 * build di prova gli strumenti che scrivono nelle app vere di Alessio non si offrono e non partono.
 */
data class PampaiVariant(val testBuild: Boolean) {
  companion object {
    /** La PampAI vera: tutto acceso come sempre. */
    val Release = PampaiVariant(testBuild = false)
  }
}
