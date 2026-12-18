package dev.pampa.pampai

import dev.antigravity.fluidengine.config.EngineRemoteConfig
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.pampa.pampai.core.assistant.bridge.RemoteCatalogs
import dev.pampa.pampai.core.assistant.permissions.PermissionGate
import dev.pampa.pampai.core.assistant.research.ResearchWorkerFactory
import dev.pampa.pampai.core.assistant.runtime.ModelsMaintenance
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import javax.inject.Inject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hilt inietta l'applicazione e l'Activity **sul filo principale**: se uno dei loro campi apre il
 * database (anche di seconda mano, un repository che vuole un DAO), la copia di sicurezza e la
 * migrazione girano li', prima dell'avvio dei dati, e bloccano l'app. Questa prova tiene la regola
 * di F12.pampai.1a: nei campi iniettati di [PampaiApplication] e [MainActivity] solo tipi che non
 * toccano il database, oppure [dagger.Lazy] / [javax.inject.Provider], che si usano dopo
 * [DataStartup.ensureStarted].
 *
 * L'elenco qui sotto e' una dichiarazione: chi ci aggiunge un tipo controlla che non dipenda da
 * `PampaiDatabase` nemmeno attraverso le sue dipendenze.
 */
class DataStartupWiringTest {

  private val withoutDatabase: Set<Class<*>> = setOf(
    DataStartup::class.java, // i passi tengono il database dietro un Provider
    ResearchWorkerFactory::class.java, // tiene lo scheduler e l'avvio dietro un Provider
    EngineRemoteConfig::class.java,
    RemoteCatalogs::class.java,
    ModelsMaintenance::class.java,
    EngineSettingsStore::class.java,
    PampaiSettingsStore::class.java,
    PermissionGate::class.java,
    dev.pampa.pampai.core.assistant.service.AlertsOffer::class.java, // il DataStore di PampAI e lo stato delle notifiche
    dagger.Lazy::class.java,
    javax.inject.Provider::class.java,
  )

  private fun assertNoEagerDatabase(type: Class<*>, extra: Set<Class<*>> = emptySet()) {
    val injected = type.declaredFields.filter { it.isAnnotationPresent(Inject::class.java) }
    assertTrue("${type.simpleName} non ha campi iniettati: la prova non guarda niente", injected.isNotEmpty())
    injected.forEach { field ->
      assertTrue(
        "${type.simpleName}.${field.name} (${field.type.simpleName}) si inietta sul filo principale: " +
          "se apre il database va reso pigro (dagger.Lazy) e usato dopo l'avvio dei dati",
        field.type in withoutDatabase + extra,
      )
    }
  }

  @Test
  fun `l'applicazione non inietta niente che apra il database`() = assertNoEagerDatabase(PampaiApplication::class.java)

  @Test
  fun `l'Activity non inietta niente che apra il database`() = assertNoEagerDatabase(MainActivity::class.java)

  /** Quello che la sessione di sistema prende dal grafo, sul filo principale, appena nasce (Sol M4, Opus M4). */
  @Test
  fun `la sessione dell'assistente non prende niente che apra il database`() {
    val safe = withoutDatabase + setOf(
      dev.pampa.pampai.core.assistant.screen.ScreenContextStore::class.java,
      dev.pampa.pampai.core.assistant.remote.RemoteSwitches::class.java,
    )
    val methods = dev.pampa.pampai.assist.SessionEntryPoint::class.java.declaredMethods
    assertTrue("SessionEntryPoint non ha metodi: la prova non guarda niente", methods.isNotEmpty())
    val eager = methods.filter { it.returnType !in safe }.map { "${it.name}(): ${it.returnType.simpleName}" }
    assertTrue("la sessione prende subito, sul filo principale: $eager. Va reso pigro e usato dopo l'avvio dei dati", eager.isEmpty())
  }

  /** Il servizio in primo piano puo' far partire il processo da solo (il tasto «ferma» di una notifica rimasta). */
  @Test
  fun `il servizio in primo piano non inietta niente che apra il database`() =
    assertNoEagerDatabase(dev.pampa.pampai.core.assistant.service.AssistantForegroundService::class.java, extra = setOf(dev.pampa.pampai.core.assistant.service.AssistantNotifications::class.java))

  @Test
  fun `i ricevitori dei promemoria non iniettano niente che apra il database`() {
    assertNoEagerDatabase(dev.pampa.pampai.core.assistant.reminders.ReminderReceiver::class.java)
    assertNoEagerDatabase(dev.pampa.pampai.core.assistant.reminders.BootReceiver::class.java)
  }

  /** Il worker che rimette le sveglie dei promemoria puo' far partire il processo da solo. */
  @Test
  fun `il worker dei promemoria non prende niente che apra il database`() {
    val methods = dev.pampa.pampai.core.assistant.reminders.ReminderWorkerEntryPoint::class.java.declaredMethods
    assertTrue("ReminderWorkerEntryPoint non ha metodi: la prova non guarda niente", methods.isNotEmpty())
    val eager = methods.filter { it.returnType !in withoutDatabase }.map { "${it.name}(): ${it.returnType.simpleName}" }
    assertTrue("il worker prende subito: $eager. Va reso pigro e usato dopo l'avvio dei dati", eager.isEmpty())
  }

  /** L7 (Neon N1): il lavoro periodico della pulizia delle copie puo' far partire il processo da solo. */
  @Test
  fun `il worker delle copie non apre il database`() {
    val methods = dev.pampa.pampai.core.assistant.assist.files.AssistFileCleanupEntryPoint::class.java.declaredMethods
    assertTrue("AssistFileCleanupEntryPoint non ha metodi: la prova non guarda niente", methods.isNotEmpty())
    val eager = methods.filter { it.returnType !in withoutDatabase }.map { "${it.name}(): ${it.returnType.simpleName}" }
    assertTrue("il worker delle copie prende subito: $eager. Va reso pigro e usato dopo l'avvio dei dati", eager.isEmpty())
  }

  /**
   * F12.pampai.6a · La ricerca (`engine-search`) e' pigra: chi la riceve la tiene dietro `dagger.Lazy`, e costruirla non
   * apre ne' Room ne' gli indici (la fila legge Room solo dopo `DataStartup.usable`).
   */
  @Test
  fun searchStaysLazyUntilDataStartup() {
    val engine = dev.pampa.pampai.core.assistant.search.PampaiSearchEngine::class.java
    val provider = dev.pampa.pampai.feature.assistant.search.PampaiSearchModule::class.java.declaredMethods.single { it.name == "searchEngine" }
    val allowed = setOf(
      android.content.Context::class.java,
      dagger.Lazy::class.java,
      DataStartup::class.java,
      dev.pampa.pampai.feature.assistant.search.FluidPampaiSearchBackends::class.java,
    )
    assertTrue("la ricerca prende subito ${provider.parameterTypes.map { it.simpleName }}", provider.parameterTypes.all { it in allowed })
    val backends = dev.pampa.pampai.feature.assistant.search.FluidPampaiSearchBackends::class.java.declaredConstructors
      .single { it.isAnnotationPresent(Inject::class.java) }
    assertTrue(backends.parameterTypes.toList() == listOf(android.content.Context::class.java))
    // Chi scrive nell'indice lo prende solo dietro dagger.Lazy: mai il motore (e quindi Room) costruendo se stesso.
    listOf(
      dev.pampa.pampai.core.assistant.db.ConversationsRepository::class.java,
      dev.pampa.pampai.core.assistant.assist.AssistHistoryStore::class.java,
      dev.pampa.pampai.core.assistant.assist.files.AssistChatStore::class.java,
      dev.pampa.pampai.feature.assistant.assist.FromAppsViewModel::class.java,
    ).forEach { clazz ->
      val ctor = clazz.declaredConstructors.single { it.isAnnotationPresent(Inject::class.java) }
      assertTrue("${clazz.simpleName} inietta la ricerca subito", engine !in ctor.parameterTypes)
      assertTrue("${clazz.simpleName} prende la ricerca dietro dagger.Lazy", ctor.genericParameterTypes.any { it.typeName.contains(engine.name) && it.typeName.startsWith("dagger.Lazy") })
    }
  }

  /** PA-22 (Opus #1, Sol #1): nessun costruttore @Inject della catena `PampaiAssistHosting.hostLazy` apre Room. */
  @Test
  fun assistHostPartsDoNotOpenDb() {
    val forbidden = setOf(
      dev.pampa.pampai.core.assistant.db.PampaiDatabase::class.java,
      dev.pampa.pampai.core.assistant.runtime.RuntimeBudgetCoordinator::class.java,
      dev.pampa.pampai.core.assistant.durable.BudgetLedger::class.java,
      dev.pampa.pampai.core.assistant.durable.DurableFoundation::class.java,
      dev.pampa.pampai.core.assistant.db.AssistHistoryDao::class.java,
      dev.pampa.pampai.core.assistant.db.AssistChatDao::class.java,
      dev.pampa.pampai.core.assistant.db.DictationReceiptDao::class.java,
      dev.pampa.pampai.core.assistant.db.UsageEventDao::class.java,
      // F12.pampai.19: i fili importati.
      dev.pampa.pampai.core.assistant.db.AssistImportedThreadDao::class.java,
    )
    val checked = listOf(
      dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting::class.java,
      dev.pampa.pampai.core.assistant.assist.AssistHistoryStore::class.java,
      dev.pampa.pampai.core.assistant.assist.AssistReadiness::class.java,
      dev.pampa.pampai.core.assistant.assist.files.AssistChatStore::class.java,
      dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileStorage::class.java,
      dev.pampa.pampai.core.assistant.assist.files.PdfBoxAssistPdfPages::class.java,
      dev.pampa.pampai.core.assistant.assist.files.PampaiAssistFileModels::class.java,
      dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistTranscriber::class.java,
      dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistAudioTemps::class.java,
      dev.pampa.pampai.core.assistant.assist.dictation.PampaiAssistDictationReceipts::class.java,
      // F12.pampai.19: l'archivio delle conversazioni importate (assist_import, P-04).
      dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter::class.java,
    )
    checked.forEach { clazz ->
      val ctor = clazz.declaredConstructors.firstOrNull { it.isAnnotationPresent(Inject::class.java) }
        ?: error("${clazz.simpleName} non ha costruttore @Inject")
      val bad = ctor.parameterTypes.filter { it in forbidden }.map { it.simpleName }
      assertTrue("${clazz.simpleName} inietta subito $bad: va dietro dagger.Lazy (PA-22)", bad.isEmpty())
    }
  }
}
