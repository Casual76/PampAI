package dev.pampa.pampai

import android.app.Application
import android.content.Context
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import dev.antigravity.fluidengine.config.EngineRemoteConfig
import dev.antigravity.fluidengine.foundation.EngineCompatibility
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.language.PampaiLanguage
import dev.pampa.pampai.core.assistant.remote.PampaiFlags
import dev.pampa.pampai.core.assistant.runtime.ModelsMaintenance
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * L'applicazione. Hilt inietta questi campi **sul filo principale**, dentro `super.onCreate()`:
 * qui non si inietta niente che apra il database (la prova `DataStartupWiringTest` lo controlla).
 * Quello che lo legge arriva pigro ([dagger.Lazy]) e parte solo dopo l'avvio dei dati.
 */
@HiltAndroidApp
class PampaiApplication : Application(), androidx.work.Configuration.Provider, dev.pampa.pampai.assist.AssistHostSource {
  @Inject lateinit var researchWorkerFactory: dev.pampa.pampai.core.assistant.research.ResearchWorkerFactory
  @Inject lateinit var researchScheduler: dagger.Lazy<dev.pampa.pampai.core.assistant.research.ResearchScheduler>
  override val workManagerConfiguration: androidx.work.Configuration
    get() = androidx.work.Configuration.Builder().setWorkerFactory(researchWorkerFactory).build()

  @Inject lateinit var dataStartup: DataStartup

  /** I promemoria: pigri, apre il database solo dopo l'avvio dei dati (G4). */
  @Inject lateinit var reminders: dagger.Lazy<dev.pampa.pampai.core.assistant.reminders.ReminderRepository>
  /**
   * F12.pampai.6a · La ricerca (`engine-search`, derivata da Room): pigra, si allinea a Room solo dopo l'avvio dei dati
   * (mai sul filo principale, mai prima di `DataStartup.usable`: `DataStartupWiringTest`).
   */
  @Inject lateinit var search: dagger.Lazy<dev.pampa.pampai.core.assistant.search.PampaiSearchEngine>
  @Inject lateinit var remoteConfig: EngineRemoteConfig
  @Inject lateinit var remoteCatalogs: RemoteCatalogs
  @Inject lateinit var modelsMaintenance: ModelsMaintenance

  /** F12.pampai.6c · Le impostazioni dell'engine (tema), lette solo dallo scanner e dalle finestre sopra le altre app. */
  @Inject lateinit var engineSettings: dagger.Lazy<dev.antigravity.fluidengine.storage.EngineSettingsStore>

  /** Vive quanto il processo: niente di quello che parte qui ha qualcosa da cui essere cancellato. */
  private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  /**
   * F12.pampai.4a1 · L'ospite dell'assistenza, preso dal grafo solo quando un'altra app chiama (mai qui sopra fra i campi
   * iniettati): `PampaiAssistHosting` tiene l'esecutore e la cassetta dei ricordi dietro `dagger.Lazy`, e l'ospite
   * risponde «non pronto» finche' l'avvio dei dati non e' finito.
   */
  private val assistHostingLazy = lazy {
    dagger.hilt.android.EntryPointAccessors.fromApplication(this, dev.pampa.pampai.assist.AssistHostEntryPoint::class.java).hosting()
  }
  private val assistHosting by assistHostingLazy

  override fun assistHost(): dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost = assistHosting.host

  override fun consentPolicy() = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy(devBuild = BuildConfig.TEST_VARIANT)

  override suspend fun basicConsentHost() = kotlinx.coroutines.withContext(Dispatchers.IO) { assistHosting.host }

  override suspend fun consentHost() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    if (dataStartup.ensureStarted().usable) assistHosting.host else null
  }

  override suspend fun assistMemory(method: String, json: String, caller: dev.antigravity.fluidengine.ai.memory.AiMemoryCaller): String =
    assistHosting.memory(method, json, caller)

  override fun clearAssistThreadAdmission() {
    if (assistHostingLazy.isInitialized()) assistHosting.clearThreadAdmission()
  }

  /** F12.pampai.19: l'archivio delle conversazioni importate (`assist_import`); costruirlo non apre il database (PA-22). */
  override fun assistChatImporter(): dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter? = assistHosting.chatImporter

  /**
   * F12.pampai.4d · Il broker del sì delle scritture confermate delle altre app, col presentatore Android
   * (`AndroidAssistConfirmationPresenter`, da `AssistConfirmModule`): dal grafo solo quando serve, mai fra i campi
   * iniettati, e senza aprire il database.
   */
  private val assistConfirmationsLazy = lazy {
    dagger.hilt.android.EntryPointAccessors.fromApplication(this, dev.pampa.pampai.assist.AssistHostEntryPoint::class.java).confirmations()
  }

  override fun assistConfirmations(): dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker = assistConfirmationsLazy.value

  /**
   * F12.pampai.5a · I fogli delle scelte della trascrizione lunga: costruirli non apre niente; i pezzi della trascrizione
   * (e con loro l'ospite e Room) li prende il foglio fuori dal filo principale.
   */
  private val transcribeChoicesLazy = lazy {
    dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices(
      parts = { if (dataStartup.ensureStarted().usable) assistHosting.transcriptionParts else null },
      labelOf = { assistHosting.appLabel(it) },
    )
  }

  override fun themeSettings() = engineSettings.get().settings

  override fun transcribeChoices(): dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices = transcribeChoicesLazy.value

  /** F12.pampai.27a · Gli avvisi delle conferme foto: stesso singleton di `OspiteFoto`, senza aprire il database (PA-22). */
  private val photoAlertsLazy = lazy {
    dagger.hilt.android.EntryPointAccessors.fromApplication(this, dev.pampa.pampai.assist.AssistHostEntryPoint::class.java).photoAlerts()
  }

  override fun photoEditHost(): dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost? =
    if (assistHostingLazy.isInitialized()) assistHosting.photosIfBuilt?.host else null

  override fun photoConfirmations(): dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto? =
    if (assistHostingLazy.isInitialized()) assistHosting.photosIfBuilt?.conferme else null

  override fun photoAlerts(): dev.pampa.pampai.assist.AvvisiFoto = photoAlertsLazy.value

  override suspend fun photoConsentSummary(): dev.pampa.pampai.core.assistant.assist.foto.RiepilogoConsensoFoto? =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
      if (!dataStartup.ensureStarted().usable) return@withContext null
      dagger.hilt.android.EntryPointAccessors.fromApplication(this@PampaiApplication, dev.pampa.pampai.assist.AssistHostEntryPoint::class.java)
        .photoModels().get().riepilogoConsenso()
    }

  /** PA-08: le risorse dell'app in italiano anche sotto Android 13 (da li' in su lo fa la lingua dell'app). */
  override fun attachBaseContext(base: Context) {
    super.attachBaseContext(PampaiLanguage.wrap(base))
  }

  /** PA-08: Android riporta la lingua del processo a quella del telefono dopo un cambio di configurazione. */
  override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
    super.onConfigurationChanged(newConfig)
    PampaiLanguage.applyDefault()
  }

  override fun onCreate() {
    // PA-08: prima di tutto il resto, cosi' anche le parole dell'engine dette senza Context sono in italiano.
    PampaiLanguage.install(this)
    super.onCreate()
    // F12.pampai.6c: lo scanner di documenti del «+» (engine-scan) col tema di PampAI, anche riaperto da Android.
    dev.pampa.pampai.feature.assistant.theme.installPampaiScanTheme { engineSettings.get().settings }
    // 2.0.2 (engine E-333): le mappe e le copertine tenute in memoria, che «Elimina tutto» svuota.
    dev.pampa.pampai.feature.assistant.chat.installLiveCaches(this)
    // F12.pampai.6b2 (§ 10.1): il registro di «Leggi ad alta voce» nel logcat (tag AriaVoce), senza contenuto, solo in debug e prova.
    if (BuildConfig.TEST_VARIANT) {
      dev.pampa.pampai.core.assistant.voice.AriaVoiceLog.sink = { line ->
        android.util.Log.i(dev.pampa.pampai.core.assistant.voice.AriaVoiceLog.TAG, line)
      }
    }
    // Prima di tutto l'avvio dei dati (PA-22), in background: copia di sicurezza, migrazione e
    // apertura del database girano li', su IO, una volta sola. La ricerca programmata legge il
    // database: parte solo quando i dati si possono usare. Se l'avvio fallisce aspetta il giro che
    // riesce (il «Riprova» della pagina, un worker che rimanda), nello stesso processo.
    applicationScope.launch {
      dataStartup.ensureStarted()
      dataStartup.state.first { it.usable }
      launch(kotlinx.coroutines.Dispatchers.IO) {
        val hosting = built("ospite delle altre app") { assistHosting } ?: return@launch
        dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeWorker.start(this@PampaiApplication, hosting)
      }
      built("pianificatore degli aggiornamenti") { researchScheduler.get() }?.start(applicationScope)
      // F12.pampai.4b: la pulizia delle copie dei file delle chat, una volta al giorno anche a app chiusa.
      runCatching { dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanupWorker.schedule(this@PampaiApplication) }
      // F12.pampai.6b2 (§ 2.5): i file delle chat condivise piu' vecchi di un'ora, all'avvio e con il lavoro un'ora dopo.
      launch(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { dev.pampa.pampai.core.assistant.chat.ChatLeftovers(this@PampaiApplication).retryPending() }
        runCatching { dev.pampa.pampai.core.assistant.chat.ChatShareFiles(this@PampaiApplication).cleanOld() }
        // Le altre esportazioni, fra cui soul.md, scadono dopo un giorno.
        runCatching { dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles.clean(this@PampaiApplication) }
        runCatching { dev.pampa.pampai.core.assistant.chat.ChatShareCleanupWorker.schedule(this@PampaiApplication) }
      }
      // G4: le sveglie dei promemoria che Android ha tolto (arresto forzato, ibernazione, permesso revocato), a ogni avvio.
      launch(kotlinx.coroutines.Dispatchers.IO) {
        runCatching { reminders.get().watchNotifications(this@PampaiApplication, applicationScope) }
          .onFailure { Log.w(TAG, "ascolto delle notifiche dei promemoria non avviato", it) }
        runCatching { reminders.get().rescheduleOnAppStart() }.onFailure { Log.w(TAG, "sveglie dei promemoria non rimesse: ${it.javaClass.simpleName}") }
      }
      // I modelli scelti contro il catalogo vero, una volta al giorno: solo dopo l'avvio dei dati
      // (D1 / FreeOnlyStartupStep), cosi' refreshIfStale/reconcile non anticipa mai la decisione D1.
      launch { runCatching { modelsMaintenance.runDaily() } }
      // F12.pampai.6a: l'indice di ricerca si allinea a Room (lo rifa' solo se e' nuovo o rimasto indietro), su IO.
      launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { search.get().syncAll() } }
    }

    // Il file di controllo, se la copia in cache e' vecchia. Non blocca niente: finche' non
    // arriva, l'app usa l'ultima risposta valida (o i default compilati).
    applicationScope.launch {
      runCatching { remoteConfig.refreshIfStale() }
    }

    // Le app collegate: si cercano subito e a ogni pacchetto che cambia (se il flag remoto non le spegne).
    applicationScope.launch {
      val enabled = runCatching { remoteConfig.flag(PampaiFlags.FederatedTools).first() }.getOrDefault(true)
      if (enabled) remoteCatalogs.start()
    }

    // Cosa fare se questa build e' rimasta indietro: la chat lo mostra (RemoteSwitches), il kill
    // switch ferma le domande nell'engine. Qui resta la riga nel log per chi fa il debug.
    applicationScope.launch {
      runCatching {
        when (remoteConfig.compatibility()) {
          EngineCompatibility.OK -> Unit
          EngineCompatibility.UPDATE_RECOMMENDED -> Log.i(TAG, "engine: aggiornamento consigliato")
          EngineCompatibility.UPDATE_REQUIRED -> Log.w(TAG, "engine: aggiornamento necessario")
        }
      }
    }
  }

  /** Un pezzo dell'avvio che non si costruisce non chiude l'app: resta il tipo dell'errore, e chi lo chiede dopo riprova a costruirlo. */
  private fun <T : Any> built(name: String, build: () -> T): T? =
    runCatching(build).onFailure { Log.w(TAG, "$name non disponibile: ${it.javaClass.simpleName}") }.getOrNull()

  private companion object {
    const val TAG = "PampAI"
  }
}
