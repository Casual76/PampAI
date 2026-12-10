package dev.pampa.pampai.core.assistant.startup

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.research.savedResearchPlanModels
import dev.pampa.pampai.core.assistant.runtime.FreeOnly
import dev.pampa.pampai.core.assistant.runtime.savedModelChoices
import dev.pampa.pampai.core.assistant.settings.ModelStyleEdits
import javax.inject.Inject
import javax.inject.Provider

/**
 * D1 (PA-06, risposta A di Alessio): **«Solo modelli gratuiti» scritto in modo esplicito per chi aggiorna**, prima di
 * qualunque richiesta (l'avvio dei dati finisce prima che parta una domanda: `MainActivity`, la sessione, il servizio e la
 * ricerca aspettano `usable`).
 *
 * L'engine 4.0 accende l'interruttore di serie, anche per chi aggiorna dalla 1.4 con un modello a pagamento scelto apposta:
 * da un giorno all'altro le sue domande sarebbero passate a un modello gratuito. Qui la regola: se fra i modelli salvati di
 * OpenRouter ce n'e' uno **sicuramente a pagamento** secondo il catalogo salvato ([FreeOnly.surelyPaid]: prezzo maggiore di
 * zero, non `:free`, non il router dei gratuiti), l'interruttore si spegne; in tutti gli altri casi (tutto gratuito, prezzo
 * sconosciuto, catalogo assente, nessun modello salvato, chi installa da zero) si accende. I modelli guardati:
 * - chat, profondo e router di OpenRouter scelti nelle impostazioni (non i valori di serie dell'engine), e le riserve;
 * - i modelli della ricerca (`aria_area_models`, il modello di ogni area e il suo aiuto);
 * - i modelli scelti dal menu del modello (per conversazione, l'ultimo scelto, gli aiuti per le immagini).
 *
 * Una volta sola per installazione: il segno «fatto» di [DataStartup] e' legato all'archivio, e un archivio nuovo
 * («Ricomincia con un archivio nuovo») rifarebbe il passo sopra una scelta fatta nel frattempo; il segno qui
 * ([PREFS]/[WRITTEN]) e' dell'app e non si rifa'.
 */
class FreeOnlyStartupStep internal constructor(
  private val settings: AiSettingsStore,
  private val catalogue: suspend () -> ModelCatalogue?,
  /** I modelli di OpenRouter della ricerca (`aria_area_models`, `aria_research_plans`, job attivi di `aria_jobs`). */
  private val researchModels: suspend () -> List<String>,
  /** I modelli di OpenRouter del menu del modello. */
  private val chosenModels: suspend () -> List<String>,
  /** Pigro (Neon N-09b): apre le SharedPreferences solo in [run], fuori dal costruttore sul filo principale. */
  private val marks: () -> SharedPreferences,
) : DataStartupStep {

  internal constructor(
    settings: AiSettingsStore,
    catalogue: suspend () -> ModelCatalogue?,
    researchModels: suspend () -> List<String>,
    chosenModels: suspend () -> List<String>,
    marks: SharedPreferences,
  ) : this(settings, catalogue, researchModels, chosenModels, { marks })

  @Inject constructor(
    @ApplicationContext context: Context,
    settings: AiSettingsStore,
    catalogs: ModelCatalogStore,
    database: Provider<PampaiDatabase>,
  ) : this(
    settings = settings,
    catalogue = { catalogs.load(ProviderId.OPENROUTER) },
    researchModels = {
      val openRouter = ProviderId.OPENROUTER.name
      val dao = database.get().durable()
      val areaModels = dao.allModels().filter { it.provider == openRouter }.map { it.model }
      val planModels = savedResearchPlanModels(context).filter { it.provider == ProviderId.OPENROUTER }.map { it.model }
      val jobModels = dao.activeJobs().flatMap { job ->
        buildList {
          if (job.provider == openRouter && job.model.isNotBlank()) add(job.model)
          if (job.helperProvider == openRouter && !job.helperModel.isNullOrBlank()) add(job.helperModel)
        }
      }
      areaModels + planModels + jobModels
    },
    chosenModels = { savedModelChoices(context).filter { it.provider == ProviderId.OPENROUTER }.map { it.model } },
    marks = { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) },
  )

  override val key: String = KEY

  /** Dopo l'apertura del database (0): i modelli della ricerca stanno li'. */
  override val order: Int = 10

  override suspend fun run() {
    val prefs = marks()
    if (prefs.getBoolean(WRITTEN, false)) return
    val current = settings.current()
    val catalogue = catalogue()
    val saved = settingsModels(current) + researchModels() + chosenModels()
    val sttSaved = listOfNotNull(current.sttModels[ProviderId.OPENROUTER])
    val freeOnly = saved.none { FreeOnly.surelyPaid(it, catalogue) } && sttSaved.none { FreeOnly.surelyPaidStt(it, catalogue) }
    // Correzioni dopo il collaudo sul Tab S9 (riga 5): la scelta si rilegge adesso, non quella di prima del catalogo. Il
    // catalogo puo' metterci a lungo (la rete), e intanto la chat puo' aver segnato il consiglio come mostrato
    // (`tipShown`): riscrivere la copia vecchia lo cancellava, e il consiglio tornava al riavvio.
    // Giro 2 (N5): rilettura e scrittura sotto il lucchetto della scelta, cosi' la chat non passa in mezzo ai due passi.
    ModelStyleEdits.update(settings) { it.copy(freeOnly = freeOnly) }
    // Dopo la scrittura: se l'app si chiude in mezzo, il passo si rifa' al prossimo avvio (e riscrive lo stesso valore).
    check(prefs.edit().putBoolean(WRITTEN, true).commit()) { "segno di «Solo modelli gratuiti» non salvato" }
  }

  /** I modelli chat/router/riserve di OpenRouter scelti esplicitamente nelle impostazioni (non i valori di serie). */
  private fun settingsModels(settings: AiSettings): List<String> = listOfNotNull(
    settings.chatModels[ProviderId.OPENROUTER],
    settings.deepModels[ProviderId.OPENROUTER],
    settings.classifierModels[ProviderId.OPENROUTER],
  ) + settings.openRouterFallbacks

  companion object {
    /** Il nome stabile del passo (il segno di [DataStartup]). Non si cambia mai. */
    const val KEY = "free_only_d1"
    const val PREFS = "pampai_once"
    const val WRITTEN = "free_only_d1_written"
  }
}
