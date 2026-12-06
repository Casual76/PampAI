package dev.pampa.pampai.core.assistant.language

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * PA-08 · **PampAI e' in italiano anche su un telefono in un'altra lingua.** Le parole che l'engine dice da se' seguono la
 * lingua che Android sceglie per le risorse (`FluidLanguage.of(context)`, le liste `FluidLabels` lette dalle risorse) o
 * quella del processo (`FluidLanguage.current`, cioe' `Locale.getDefault()`: le frasi delle notifiche, il foglio del
 * consenso delle app). Di serie sarebbero in inglese su un telefono inglese, accanto ai testi di PampAI in italiano.
 *
 * Cosa fa:
 * - la lingua dell'app e' `it` (`res/xml/locales_config.xml`, solo l'italiano) e da Android 13 PampAI la chiede al sistema
 *   ([install], `setApplicationLocales`): da li' vale per ogni attivita' e servizio, e resta fra un avvio e l'altro;
 * - la lingua del processo e' l'italiano ([install], e di nuovo dopo un cambio di configurazione, che Android la riporta a
 *   quella del telefono);
 * - sotto Android 13, dove la lingua dell'app non c'e', le risorse in italiano le danno l'Application e i servizi con
 *   [wrap], le attivita' con [applyTo].
 *
 * Su un telefono gia' in italiano non cambia niente: la Locale del telefono (it-IT, it-CH) resta quella.
 */
object PampaiLanguage {
  /** La lingua di PampAI: la stessa di `res/xml/locales_config.xml`. */
  const val TAG = "it"

  val locales: LocaleList get() = LocaleList.forLanguageTags(TAG)

  /** Vero se [config] ha gia' le risorse in italiano. */
  fun italian(config: Configuration): Boolean = !config.locales.isEmpty && config.locales[0].language == TAG

  /** Da `Application.onCreate`: la lingua del processo e, da Android 13, quella dell'app nel sistema (solo se non e' gia' italiana). */
  fun install(context: Context) {
    val systemDefaultWasItalian = Locale.getDefault().language == TAG
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val manager = context.getSystemService(LocaleManager::class.java)
      if (manager != null) {
        val appLocales = manager.applicationLocales
        val alreadyItalian = if (!appLocales.isEmpty) {
          appLocales[0].language == TAG
        } else {
          val systemLocales = manager.systemLocales
          if (!systemLocales.isEmpty) systemLocales[0].language == TAG
          else systemDefaultWasItalian && italian(context.resources.configuration)
        }
        if (!alreadyItalian) manager.applicationLocales = locales
      }
    }
    applyDefault()
  }

  /** La lingua del processo (`FluidLanguage.current`): da `Application.onCreate` e `onConfigurationChanged`. */
  fun applyDefault() {
    if (Locale.getDefault().language != TAG) Locale.setDefault(Locale.forLanguageTag(TAG))
  }

  /**
   * Un Context con le risorse in italiano, per l'Application e i servizi (`attachBaseContext`). La configurazione cambia
   * solo nella lingua: tema, orientamento e dimensioni restano quelli del Context di partenza.
   */
  fun wrap(base: Context): Context = if (italian(base.resources.configuration)) base else base.createConfigurationContext(override())

  /**
   * Le risorse in italiano per un'attivita': da `attachBaseContext`, subito dopo `super`. Solo la lingua; il resto della
   * configurazione (notte, rotazione) continua a seguire il telefono.
   */
  fun applyTo(activity: Activity, base: Context) {
    if (!italian(base.resources.configuration)) activity.applyOverrideConfiguration(override())
  }

  /**
   * Solo la lingua, il resto della configurazione resta quello del telefono (notte, rotazione, dimensioni seguono i cambi).
   * `it-IT` e non il solo `it`: le risorse sono le stesse (`values-it`), ma con la sola lingua Robolectric non applicava la
   * configurazione (il Context restava `en-US`), con `it-IT` si'. Vedi il report della F12.pampai.1b.
   */
  private fun override(): Configuration = Configuration().apply { setLocale(Locale.ITALY) }
}
