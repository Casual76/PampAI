package dev.pampa.pampai.feature.assistant.settings

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiKeyVerifier
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.assist.foto.ModelliFoto
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.PhotoEditSettings
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.BillingSelection
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionBilling
import dev.pampa.pampai.core.assistant.db.OrigineCosto
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.db.UsageEventEntity
import dev.pampa.pampai.core.assistant.durable.BudgetCap
import dev.pampa.pampai.core.assistant.durable.ProviderCooldown
import dev.pampa.pampai.core.assistant.durable.USER_DAILY_CAP_ID
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.feature.assistant.R
import dev.pampa.pampai.feature.assistant.Routes
import dev.pampa.pampai.feature.assistant.openSettingsSection
import dev.pampa.pampai.feature.assistant.profileOwnerEntry
import dev.pampa.pampai.feature.assistant.profile.ProfilePage
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.theme.rememberAriaAiBrands
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.27a · Tappa 5: Impostazioni → Modelli → Modifica delle foto.
 * Copre le tre prove richieste:
 * - [modelloUnicoSceltoAMano]
 * - [fatturazioneAllaSceltaEAvviso429]
 * - [tettoFotoEStatiDiBlocco]
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h1800dp-port-xhdpi")
class PhotoEditSettingsTest {

  private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String): String = "cifrata:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("cifrata:").takeIf { blob.startsWith("cifrata:") }
  }

  @get:Rule val tmp = TemporaryFolder()
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val vmStore = ViewModelStore()
  private var vmSeq = 0
  private var now = 10_000L
  private val appContext: Application = ApplicationProvider.getApplicationContext()
  private lateinit var settings: AiSettingsStore
  private lateinit var keys: AiKeyStore
  private lateinit var catalogs: ModelCatalogStore
  private lateinit var pampai: PampaiSettingsStore
  private lateinit var db: PampaiDatabase
  private lateinit var photoSettings: PhotoEditSettings
  private val verifier = mockk<AiKeyVerifier>(relaxed = true)

  private val geminiImageModel = ModelInfo(
    id = "gemini-3.1-flash-lite-image",
    displayName = "Gemini 3.1 Flash Lite Image",
    kind = ModelKind.IMAGE,
    free = false,
  )
  private val geminiSecondModel = ModelInfo(
    id = "gemini-3.5-pro-image",
    displayName = "Gemini 3.5 Pro Image",
    kind = ModelKind.IMAGE,
    free = false,
  )
  private val openRouterFreeImageModel = ModelInfo(
    id = "vendor/free-edit:free",
    displayName = "Free Edit",
    kind = ModelKind.IMAGE,
    free = true,
    pricing = mapOf(
      "prompt" to 0.0,
      "completion" to 0.0,
      "request" to 0.0,
      "image" to 0.0,
      "image_output" to 0.0,
      "image_token" to 0.0,
      "web_search" to 0.0,
    ),
  )
  private val openRouterUnknownPriceModel = ModelInfo(
    id = "vendor/paid-edit",
    displayName = "Paid Edit",
    kind = ModelKind.IMAGE,
    free = false,
  )

  @Before
  fun setUp() = runBlocking {
    shadowOf(appContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val dir = tmp.newFolder()
    keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), FakeCipher())
    settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    catalogs = ModelCatalogStore(File(dir, "models"))
    pampai = PampaiSettingsStore(appContext)
    pampai.clearPhotoEditModel()
    db = Room.inMemoryDatabaseBuilder(appContext, PampaiDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    now = 10_000L
    photoSettings = PhotoEditSettings.forTest(
      db = dagger.Lazy { db },
      startup = mockk<DataStartup> { every { state } returns MutableStateFlow(DataStartupState.Ready) },
      keyStore = keys,
      clock = { now },
    )
    every { verifier.keyInfo } returns MutableStateFlow(emptyMap())
    settings.setEnabled(true)
    settings.setConsentAccepted(1L)
    settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
  }

  @After
  fun tearDown() {
    vmStore.clear()
    shadowOf(Looper.getMainLooper()).idle()
    runBlocking { pampai.clearPhotoEditModel() }
    db.close()
    scope.cancel()
  }

  private fun viewModel(billingOverride: TranscriptionBilling? = TranscriptionBilling.forTest(keys, dagger.Lazy { db }, clock = { now })): AssistantSettingsViewModel {
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    return AssistantSettingsViewModel(
      settingsStore = settings,
      keyStore = keys,
      verifier = verifier,
      catalogs = catalogs,
      diagnostics = AiDiagnosticsLog(),
      pampaiStore = pampai,
      registryHolder = RegistryHolder(),
      remoteCatalogs = mockk(relaxed = true),
      engineStore = engine,
      billing = billingOverride,
      photoSettings = photoSettings,
    ).also { vmStore.put("photo-settings-${++vmSeq}", it) }
  }

  private fun waitMain(condition: () -> Boolean) = compose.waitUntil(15_000) {
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  /** Il dialogo entra con la sua animazione: a macchina carica il «Sì» arriva un attimo dopo. */
  private fun confirmYes() {
    waitMain { compose.onAllNodesWithText("Sì").fetchSemanticsNodes().size == 1 }
    compose.onNodeWithText("Sì").performClick()
  }

  private fun mountPage(
    vm: AssistantSettingsViewModel,
    page: SettingsPage = SettingsPage.PHOTO_EDIT,
    open: (String) -> Unit = {},
  ) {
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val strings = ariaKeyStrings()
        val state by vm.state.collectAsState()
        val brands = rememberAriaAiBrands()
        val photoNotifications = if (page == SettingsPage.PHOTO_EDIT) rememberPhotoNotificationsState() else null
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            SettingsPageContent(page, onBack = {}, onOpenSection = open, onOpenUsage = {}, state = state) {
              assistantSettingsItems(
                vm,
                state,
                onOpenConsent = {},
                page = page,
                brands = brands,
                strings = strings,
                onOpenSection = open,
                photoNotifications = photoNotifications,
              )
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Uscita 2.0.0 · Senza un'app che modifica le foto la voce non c'è, né in «Modelli» né nella ricerca. */
  @Test
  fun senzaAppPerLeFotoLaVoceNonCe() {
    val packages = appContext.packageManager
    assertFalse("nessuna app installata", photoEditAppInstalled(packages))
    val senza = settingsLinks(null, AssistantSettingsUiState(), false, false, true, photoEditAvailable = false)
    assertFalse("foto" in senza)
    assertFalse(searchSettings(senza.values, "modifica foto").any { it.section == "foto" })
    assertTrue("le altre voci restano", "trascrizione" in senza && "chiavi" in senza)

    shadowOf(packages).installPackage(
      android.content.pm.PackageInfo().apply {
        packageName = "dev.pampa.keyboard"
        applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "dev.pampa.keyboard" }
      },
    )
    assertTrue("con Fluid Keyboard la voce serve", photoEditAppInstalled(packages))
    assertTrue("foto" in settingsLinks(null, AssistantSettingsUiState(), false, false, true))
  }

  @Test
  fun modelloUnicoSceltoAMano() {
    // 1. Senza chiavi: la riga «Modifica delle foto» è visibile in Modelli → Configurazione e trovata dalla ricerca.
    val linksNoKeys = settingsLinks(null, AssistantSettingsUiState(), false, false, true)
    assertTrue("la ricerca trova Modifica delle foto", searchSettings(linksNoKeys.values, "modifica foto").any { it.section == "foto" })
    assertEquals(SettingsPage.PHOTO_EDIT, SettingsPage.fromSection("foto"))
    assertEquals(SettingsPage.PHOTO_EDIT, SettingsPage.fromSection("modifica-foto"))

    var currentVm by mutableStateOf(viewModel())
    var currentPage by mutableStateOf(SettingsPage.OVERVIEW)
    var opened = ""
    compose.setContent {
      PampaiTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        val strings = ariaKeyStrings()
        val vm = currentVm
        val page = currentPage
        val state by vm.state.collectAsState()
        val brands = rememberAriaAiBrands()
        val photoNotifications = if (page == SettingsPage.PHOTO_EDIT) rememberPhotoNotificationsState() else null
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            SettingsPageContent(page, onBack = {}, onOpenSection = { opened = it }, onOpenUsage = {}, state = state) {
              assistantSettingsItems(
                vm,
                state,
                onOpenConsent = {},
                page = page,
                brands = brands,
                strings = strings,
                onOpenSection = { opened = it },
                photoNotifications = photoNotifications,
              )
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Modifica delle foto").assertIsDisplayed().performClick()
    assertEquals("foto", opened)

    // 2. Nella pagina senza chiavi verificate: «Scegli un modello» e «Vai a Chiavi e privacy».
    compose.runOnIdle { currentPage = SettingsPage.PHOTO_EDIT }
    compose.waitForIdle()
    compose.onNodeWithText(PHOTO_CHOOSE_MODEL_LABEL).assertIsDisplayed()
    compose.onNodeWithText(PHOTO_OPEN_KEYS_ACTION).assertIsDisplayed().performClick()
    assertEquals("chiavi", opened)

    // 3. Con UNA sola opzione disponibile: MAI scelta automatica!
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-di-prova")
      keys.markVerified(ProviderId.GEMINI, 1L)
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, keys.fingerprint(ProviderId.GEMINI)!!)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel)))
    }
    val vmOne = viewModel()
    compose.runOnIdle { currentVm = vmOne }
    waitMain { vmOne.state.value.catalogues[ProviderId.GEMINI]?.image?.size == 1 }
    compose.waitForIdle()

    assertNull("mai scelta automatica nemmeno con un solo modello", runBlocking { pampai.current().photoEdit })
    compose.onNodeWithTag("photo-current-empty").assertIsDisplayed()
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").assertIsNotSelected()
    compose.onNodeWithContentDescription("Circa 0,04 USD a modifica", substring = true).assertExists()

    // 4. Scelta manuale: salva servizio + modello + costo con virgola; persiste al riavvio (nuovo ViewModel).
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { vmOne.state.value.pampai.photoEdit?.model == geminiImageModel.id }
    val saved = runBlocking { pampai.current().photoEdit }
    assertNotNull(saved)
    assertEquals(ProviderId.GEMINI, saved?.provider)
    assertEquals(geminiImageModel.id, saved?.model)
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").assertIsSelected()

    // Verifica etichette gratuito e prezzo non noto su OpenRouter (e separazione da Supporto per le immagini chat).
    runBlocking {
      keys.set(ProviderId.OPENROUTER, "chiave-openrouter-di-prova")
      keys.markVerified(ProviderId.OPENROUTER, 2L)
      catalogs.save(
        ProviderId.OPENROUTER,
        ModelCatalogue(emptyList(), emptyList(), image = listOf(openRouterFreeImageModel, openRouterUnknownPriceModel)),
      )
    }
    val vmRestart = viewModel()
    compose.runOnIdle { currentVm = vmRestart }
    waitMain {
      vmRestart.state.value.pampai.photoEdit?.model == geminiImageModel.id &&
        vmRestart.state.value.catalogues[ProviderId.OPENROUTER]?.image?.size == 2
    }
    compose.onNodeWithTag("photo-current-selected").assertIsDisplayed()
    compose.onAllNodesWithContentDescription("Gratuito", substring = true).onFirst().assertExists()
    compose.onAllNodesWithContentDescription("Prezzo non noto", substring = true).onFirst().assertExists()

    // 5. Se il modello scelto sparisce dal catalogo, PampAI non ne sceglie mai un altro da sola.
    runBlocking {
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiSecondModel)))
    }
    waitMain { vmRestart.state.value.catalogues[ProviderId.GEMINI]?.image?.singleOrNull()?.id == geminiSecondModel.id }
    compose.waitForIdle()
    assertEquals(geminiImageModel.id, runBlocking { pampai.current().photoEdit?.model })
    compose.onNodeWithText("Modello non più disponibile nel catalogo", substring = true).assertExists()
    compose.onNodeWithTag("photo-option-gemini-${geminiSecondModel.id}").assertIsNotSelected()
  }

  @Test
  fun fatturazioneAllaSceltaEAvviso429() {
    // 1. billing_detail nomina sia le trascrizioni lunghe sia la modifica delle foto.
    val billingDetail = compose.activity.getString(R.string.billing_detail)
    assertTrue("billing_detail deve nominare le trascrizioni lunghe", billingDetail.contains("trascrizioni lunghe"))
    assertTrue("billing_detail deve nominare la modifica delle foto", billingDetail.contains("modifica delle foto"))

    // 2. Chiave Gemini con fatturazione Unknown: toccando un modello si apre subito la domanda (TranscriptionBilling reale).
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-unknown")
      keys.markVerified(ProviderId.GEMINI, 1L)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel, geminiSecondModel)))
    }
    val vm = viewModel()
    var opened = ""
    mountPage(vm, SettingsPage.PHOTO_EDIT) { opened = it }
    waitMain { vm.state.value.catalogues[ProviderId.GEMINI]?.image?.size == 2 }

    // 2a. Annulla: non salva il modello e lascia Unknown.
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { compose.onAllNodesWithText("Questa chiave di Gemini ha la fatturazione attiva?").fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithText("Annulla").performClick()
    compose.waitForIdle()
    assertNull("annullando non si salva la scelta", runBlocking { pampai.current().photoEdit })
    assertEquals(AiKeyBilling.Unknown, runBlocking { keys.billing(ProviderId.GEMINI) })

    // 2a-bis. Cambio chiave a dialogo aperto: `TranscriptionBilling.set` reale torna false → mostra errore e NON salva `photoEdit`.
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { compose.onAllNodesWithText("Questa chiave di Gemini ha la fatturazione attiva?").fetchSemanticsNodes().isNotEmpty() }
    now += 1_000L
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-cambiata-a-dialogo-aperto")
      keys.markVerified(ProviderId.GEMINI, now)
    }
    confirmYes()
    waitMain {
      compose.onAllNodesWithText("Fatturazione non salvata").fetchSemanticsNodes().isNotEmpty()
    }
    assertNull("se setBilling torna false non si salva photoEdit", runBlocking { pampai.current().photoEdit })
    assertEquals(AiKeyBilling.Unknown, runBlocking { keys.billing(ProviderId.GEMINI) })

    // 2b. No: salva Free, non salva il modello e rende Gemini non disponibile.
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { compose.onAllNodesWithText("No").fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithText("No").performClick()
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.Free }
    assertNull("con No il modello Gemini non si salva", runBlocking { pampai.current().photoEdit })
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").assertIsNotEnabled()
    compose.onAllNodesWithText(ModelliFoto.MOTIVO_FATTURAZIONE, substring = true).onFirst().assertExists()

    // 2c. Chiave nuova (Unknown) → «Non lo so»: salva BillingAssumed (a pagamento) e salva il modello.
    now += 1_000L
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-nuova")
      keys.markVerified(ProviderId.GEMINI, now)
    }
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.Unknown }
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { compose.onAllNodesWithText("Non lo so").fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithText("Non lo so").performClick()
    waitMain {
      vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.BillingAssumed &&
        vm.state.value.pampai.photoEdit?.model == geminiImageModel.id
    }
    assertEquals(AiKeyBilling.BillingAssumed, runBlocking { keys.billing(ProviderId.GEMINI) })
    assertEquals(geminiImageModel.id, runBlocking { pampai.current().photoEdit?.model })

    // 3. 429 sulla chiave quota foto di Gemini con fatturazione billing_assumed: avviso senza diagnosi automatica + Vai a Chiavi e privacy.
    now += 1_000L
    val t429KeyA = now
    runBlocking {
      db.usageEvents().insert(
        UsageEventEntity(
          atMillis = t429KeyA,
          provider = ProviderId.GEMINI.id,
          model = geminiImageModel.id,
          kind = RicevuteFoto.CONSUMO,
          promptTokens = 10,
          completionTokens = 0,
          costUsd = null,
          audioSeconds = null,
          durationMillis = 300L,
          error = "429",
          rateLimited = true,
          remainingRequests = 0,
          remainingTokens = null,
          conversationId = null,
          callerApp = "dev.pampa.mycloudgallery",
          costSource = OrigineCosto.IGNOTO,
        ),
      )
    }
    waitMain { vm.state.value.photoStatus.geminiPhoto429 }
    compose.onNodeWithTag("photo-gemini-429-banner").assertIsDisplayed()
    compose.onNodeWithText(PHOTO_GEMINI_429_DETAIL).assertIsDisplayed()
    compose.onNodeWithText(PHOTO_OPEN_KEYS_ACTION).performClick()
    assertEquals("chiavi", opened)

    // 3b. Passaggio a Billing nasconde il banner 429; ritorno a BillingAssumed sulla stessa chiave lo rimostra.
    runBlocking {
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, keys.fingerprint(ProviderId.GEMINI)!!)
    }
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.Billing }
    compose.onNodeWithTag("photo-gemini-429-banner").assertDoesNotExist()
    runBlocking {
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.BillingAssumed, keys.fingerprint(ProviderId.GEMINI)!!)
    }
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.BillingAssumed }
    compose.onNodeWithTag("photo-gemini-429-banner").assertIsDisplayed()

    // 3c. Cambio modello verso un altro modello Gemini senza 429 nasconde il banner; ritorno al modello 429 lo rimostra.
    compose.onNodeWithTag("photo-option-gemini-${geminiSecondModel.id}").performClick()
    waitMain { vm.state.value.pampai.photoEdit?.model == geminiSecondModel.id && !vm.state.value.photoStatus.geminiPhoto429 }
    compose.onNodeWithTag("photo-gemini-429-banner").assertDoesNotExist()
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain { vm.state.value.pampai.photoEdit?.model == geminiImageModel.id && vm.state.value.photoStatus.geminiPhoto429 }
    compose.onNodeWithTag("photo-gemini-429-banner").assertIsDisplayed()

    // 4. Rilievo 2a: sostituire la chiave Gemini con una chiave nuova (anche Unknown o BillingAssumed) azzera l'avviso 429 vecchio.
    now += 1_000L
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-sostituita")
      keys.markVerified(ProviderId.GEMINI, now)
    }
    waitMain { !vm.state.value.photoStatus.geminiPhoto429 }
    compose.onNodeWithTag("photo-gemini-429-banner").assertDoesNotExist()
    runBlocking {
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.BillingAssumed, keys.fingerprint(ProviderId.GEMINI)!!)
    }
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.BillingAssumed }
    assertFalse("il vecchio 429 non torna nemmeno mettendo BillingAssumed sulla nuova chiave", vm.state.value.photoStatus.geminiPhoto429)
    compose.onNodeWithTag("photo-gemini-429-banner").assertDoesNotExist()

    // 5. Rilievo 2b + Rilievo 6 (tie-breaker `id DESC`): nuovo 429 sulla chiave nuova alza il banner; un 200 OK nello
    // STESSO millisecondo (con cooldown `OBSERVED_RETRY_ELIGIBILITY` attivo!) spegne il banner senza falsi positivi.
    now += 1_000L
    val tSameMs = now
    runBlocking {
      db.usageEvents().insert(
        UsageEventEntity(
          atMillis = tSameMs,
          provider = ProviderId.GEMINI.id,
          model = geminiImageModel.id,
          kind = RicevuteFoto.CONSUMO,
          promptTokens = 10,
          completionTokens = 0,
          costUsd = null,
          audioSeconds = null,
          durationMillis = 300L,
          error = "429",
          rateLimited = true,
          remainingRequests = 0,
          remainingTokens = null,
          conversationId = null,
          callerApp = "dev.pampa.mycloudgallery",
          costSource = OrigineCosto.IGNOTO,
        ),
      )
    }
    waitMain { vm.state.value.photoStatus.geminiPhoto429 }
    compose.onNodeWithTag("photo-gemini-429-banner").assertIsDisplayed()
    runBlocking {
      val quotaKey = "${RicevuteFoto.PREFISSO}${ProviderId.GEMINI.id}/${geminiImageModel.id}"
      db.durable().cooldown(ProviderCooldown(quotaKey, now + 60_000L, "OBSERVED_RETRY_ELIGIBILITY"))
      db.usageEvents().insert(
        UsageEventEntity(
          atMillis = tSameMs,
          provider = ProviderId.GEMINI.id,
          model = geminiImageModel.id,
          kind = RicevuteFoto.CONSUMO,
          promptTokens = 10,
          completionTokens = 5,
          costUsd = 0.04,
          audioSeconds = null,
          durationMillis = 300L,
          error = null,
          rateLimited = false,
          remainingRequests = 0,
          remainingTokens = null,
          conversationId = null,
          callerApp = "dev.pampa.mycloudgallery",
          costSource = OrigineCosto.STIMATO,
        ),
      )
    }
    waitMain { !vm.state.value.photoStatus.geminiPhoto429 }
    assertFalse("un 200 OK con cooldown nello stesso millisecondo non e' un rifiuto 429", vm.state.value.photoStatus.geminiPhoto429)
    compose.onNodeWithTag("photo-gemini-429-banner").assertDoesNotExist()

    // 6. Rilievo 5: con modello Gemini scelto e fatturazione Free, la frase d'errore non si duplica nella card «Modello scelto».
    runBlocking {
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Free, keys.fingerprint(ProviderId.GEMINI)!!)
    }
    waitMain { vm.state.value.keys[ProviderId.GEMINI]?.billing == AiKeyBilling.Free }
    compose.waitForIdle()
    val selectedNode = compose.onNodeWithTag("photo-current-selected").fetchSemanticsNode()
    val selectedText = (
      selectedNode.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        selectedNode.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
      ).joinToString("\n")
    val occurrences = ModelliFoto.MOTIVO_FATTURAZIONE.toRegex(RegexOption.LITERAL).findAll(selectedText).count()
    assertEquals("la frase sulla fatturazione non va ripetuta due volte in '$selectedText'", 1, occurrences)
  }

  @Test
  fun billingForNullOErroreMostraErroreENonSalva() {
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-null-billing")
      keys.markVerified(ProviderId.GEMINI, 1L)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel)))
    }
    val failingBilling = mockk<TranscriptionBilling>()
    coEvery { failingBilling.current(any()) } throws IllegalStateException("room-unavailable")
    val vm = viewModel(billingOverride = failingBilling)
    mountPage(vm, SettingsPage.PHOTO_EDIT)
    waitMain { vm.state.value.catalogues[ProviderId.GEMINI]?.image?.size == 1 }

    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    waitMain {
      compose.onAllNodesWithText("Fatturazione non salvata").fetchSemanticsNodes().isNotEmpty()
    }
    assertNull("se billingFor fallisce non si salva photoEdit", runBlocking { pampai.current().photoEdit })
  }

  @Test
  fun scritturaFatturazioneEModelloSopravviveAllaChiusura() {
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-split")
      keys.markVerified(ProviderId.GEMINI, 1L)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel)))
    }
    val gate = CompletableDeferred<Unit>()
    val entered = CompletableDeferred<Unit>()
    val engine = mockk<EngineSettingsStore>(relaxed = true)
    every { engine.settings } returns MutableStateFlow(EngineSettings())
    val billing = mockk<TranscriptionBilling>()
    coEvery { billing.current(any()) } coAnswers {
      val id = firstArg<ProviderId>()
      BillingSelection(id, keys.billing(id), 1L)
    }
    coEvery { billing.set(any(), any()) } coAnswers {
      entered.complete(Unit)
      gate.await()
      val id = firstArg<BillingSelection>().provider
      val print = keys.fingerprint(id) ?: return@coAnswers false
      keys.setBilling(id, secondArg(), print)
    }
    val vm = AssistantSettingsViewModel(
      settingsStore = settings,
      keyStore = keys,
      verifier = verifier,
      catalogs = catalogs,
      diagnostics = AiDiagnosticsLog(),
      pampaiStore = pampai,
      registryHolder = RegistryHolder(),
      remoteCatalogs = mockk(relaxed = true),
      engineStore = engine,
      billing = billing,
      photoSettings = photoSettings,
    ).also { vmStore.put("photo-settings-split-${++vmSeq}", it) }

    var mounted by mutableStateOf(true)
    compose.setContent {
      if (mounted) {
        PampaiTheme(EngineSettings()) {
          val host = rememberFluidGlassModalHostState()
          val strings = ariaKeyStrings()
          val state by vm.state.collectAsState()
          val brands = rememberAriaAiBrands()
          val photoNotifications = rememberPhotoNotificationsState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              SettingsPageContent(SettingsPage.PHOTO_EDIT, onBack = {}, onOpenSection = {}, onOpenUsage = {}, state = state) {
                assistantSettingsItems(
                  vm,
                  state,
                  onOpenConsent = {},
                  page = SettingsPage.PHOTO_EDIT,
                  brands = brands,
                  strings = strings,
                  onOpenSection = {},
                  photoNotifications = photoNotifications,
                )
              }
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    waitMain { vm.state.value.catalogues[ProviderId.GEMINI]?.image?.size == 1 }
    compose.onNodeWithTag("photo-option-gemini-${geminiImageModel.id}").performClick()
    compose.waitForIdle()
    confirmYes()
    waitMain { entered.isCompleted }

    // Simula Indietro / rotazione che smonta il composable mentre `setBilling` e' ancora in corso.
    compose.runOnIdle { mounted = false }
    compose.waitForIdle()
    gate.complete(Unit)

    waitMain {
      runBlocking {
        keys.billing(ProviderId.GEMINI) == AiKeyBilling.Billing &&
          pampai.current().photoEdit?.model == geminiImageModel.id
      }
    }
    assertEquals(AiKeyBilling.Billing, runBlocking { keys.billing(ProviderId.GEMINI) })
    assertEquals(geminiImageModel.id, runBlocking { pampai.current().photoEdit?.model })
  }

  @Test
  fun notificheFotoRifiutiRotazioneEScroll() {
    shadowOf(appContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-notif")
      keys.markVerified(ProviderId.GEMINI, 1L)
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, keys.fingerprint(ProviderId.GEMINI)!!)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel, geminiSecondModel)))
    }
    val shadowActivity = shadowOf(compose.activity)
    var nextAction: () -> Map<String, Boolean> = { emptyMap() }
    var promptLaunches = 0
    val registry = object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
      ) {
        promptLaunches++
        val map = nextAction()
        when (contract) {
          is ActivityResultContracts.RequestMultiplePermissions -> dispatchResult(requestCode, map)
          is ActivityResultContracts.RequestPermission -> dispatchResult(requestCode, map[Manifest.permission.POST_NOTIFICATIONS] == true)
          else -> error("Contratto inatteso: $contract")
        }
      }
    }
    val owner = object : ActivityResultRegistryOwner {
      override val activityResultRegistry: ActivityResultRegistry = registry
    }

    val restoration = StateRestorationTester(compose)
    val vm = viewModel()
    var compactScroll by mutableStateOf(false)
    restoration.setContent {
      val baseDensity = LocalDensity.current
      val density = if (compactScroll) Density(baseDensity.density, fontScale = 2.0f) else baseDensity
      CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides owner,
        LocalDensity provides density,
      ) {
        PampaiTheme(EngineSettings()) {
          val state by vm.state.collectAsState()
          val photoNotifications = rememberPhotoNotificationsState()
          val boxModifier = if (compactScroll) Modifier.size(360.dp, 420.dp) else Modifier.fillMaxSize()
          Box(boxModifier) {
            SettingsPageContent(SettingsPage.PHOTO_EDIT, onBack = {}, onOpenSection = {}, onOpenUsage = {}, state = state) {
              assistantSettingsItems(
                vm,
                state,
                onOpenConsent = {},
                page = SettingsPage.PHOTO_EDIT,
                onOpenSection = {},
                photoNotifications = photoNotifications,
              )
            }
          }
        }
      }
    }
    waitMain { vm.state.value.catalogues[ProviderId.GEMINI]?.image?.size == 2 }

    // 1. Indietro / grantResults vuoto: non apre di colpo le Impostazioni di Android.
    val shadowPm = shadowOf(appContext.packageManager)
    nextAction = {
      shadowPm.setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, false)
      emptyMap()
    }
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals(1, promptLaunches)
    assertNull("Indietro/grantResults vuoto non deve aprire le Impostazioni", shadowActivity.nextStartedActivity)

    // 2. 1° rifiuto esplicito (rationale = true): resta in pagina e il tocco dopo rilancia il 2° prompt nativo OS.
    nextAction = {
      shadowPm.setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
      mapOf(Manifest.permission.POST_NOTIFICATIONS to false)
    }
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals(2, promptLaunches)
    assertNull("1° rifiuto non deve aprire le Impostazioni", shadowActivity.nextStartedActivity)

    // 3. 2° rifiuto esplicito (rationale = false): lancia il prompt nativo e NON sbalza fuori nelle Impostazioni nella callback.
    nextAction = {
      shadowPm.setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, false)
      mapOf(Manifest.permission.POST_NOTIFICATIONS to false)
    }
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals("dopo il 1° rifiuto il tocco successivo deve ancora lanciare il 2° prompt nativo", 3, promptLaunches)
    assertNull("2° rifiuto non deve sbalzare subito nelle Impostazioni dalla callback", shadowActivity.nextStartedActivity)

    // 4. Rotazione (StateRestorationTester): conserva permanentlyDenied = true -> il tocco successivo apre subito le Impostazioni.
    restoration.emulateSavedInstanceStateRestore()
    compose.waitForIdle()
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals("dopo 2° rifiuto + rotazione non rilancia il prompt OS", 3, promptLaunches)
    assertNotNull("il tocco esplicito dopo 2° rifiuto apre le Impostazioni", shadowActivity.nextStartedActivity)

    // 5. Scorrimento fuori schermo (360dp / 200% fontScale): lo stato sollevato fuori da LazyColumn sopravvive allo scroll.
    compose.runOnIdle { compactScroll = true }
    compose.waitForIdle()
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag("photo-option-gemini-${geminiSecondModel.id}"))
    compose.waitForIdle()
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag("photo-notifications-banner"))
    compose.waitForIdle()
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals("dopo scroll fuori schermo permanentlyDenied resta true (non rilancia prompt)", 3, promptLaunches)
    assertNotNull("dopo scroll il tocco apre subito le Impostazioni", shadowActivity.nextStartedActivity)

    // 6. Permesso concesso ma canale notifiche spento: il banner resta visibile e il tocco apre le impostazioni del canale.
    val nm = appContext.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(
      NotificationChannel(NotificheFoto.CANALE_CONFERME, NotificheFoto.NOME_CANALE, NotificationManager.IMPORTANCE_NONE),
    )
    shadowOf(appContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    compose.waitForIdle()
    compose.onNodeWithTag("photo-notifications-banner").assertIsDisplayed()
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
    compose.waitForIdle()
    assertEquals("con canale spento non rilancia il prompt permesso", 3, promptLaunches)
    val channelIntent = shadowActivity.nextStartedActivity
    assertNotNull("con canale spento apre le impostazioni del canale", channelIntent)
    assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channelIntent.action)
  }

  @Test
  fun tettoFotoEStatiDiBlocco() {
    runBlocking {
      keys.set(ProviderId.GEMINI, "chiave-gemini-blocchi")
      keys.markVerified(ProviderId.GEMINI, 1L)
      keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, keys.fingerprint(ProviderId.GEMINI)!!)
      catalogs.save(ProviderId.GEMINI, ModelCatalogue(emptyList(), emptyList(), image = listOf(geminiImageModel)))
      pampai.setPhotoEditModel(ProviderId.GEMINI, geminiImageModel.id)
      // Limiti da ignorare: solo aggiornamenti in secondo piano + tetto giornaliero AI-06.
      db.durable().cap(
        BudgetCap(
          id = USER_DAILY_CAP_ID,
          backgroundOnly = false,
          start = 0L,
          end = Long.MAX_VALUE,
          requests = 50L,
          tokens = 0L,
          money = null,
        ),
      )
      db.durable().cap(
        BudgetCap(
          id = "bg-only-cap",
          backgroundOnly = true,
          start = 0L,
          end = Long.MAX_VALUE,
          requests = 10L,
          tokens = 0L,
          money = null,
        ),
      )
    }

    // 1. Notifiche spente + Solo modelli gratuiti senza opzioni gratuite + nessun falso positivo sui limiti globali.
    shadowOf(appContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    runBlocking { settings.setModelStyle(AiModelStyleChoice(freeOnly = true)) }

    val vm = viewModel()
    var opened = ""
    var showNavCheck by mutableStateOf(false)
    var navController: NavHostController? = null
    compose.setContent {
      if (showNavCheck) {
        val nav = rememberNavController()
        navController = nav
        NavHost(nav, startDestination = Routes.SettingsWithSection) {
          composable(
            Routes.SettingsWithSection,
            arguments = listOf(navArgument("section") { type = NavType.StringType; nullable = true; defaultValue = "foto" }),
          ) {}
          composable(Routes.Profile) {}
          composable(Routes.profile(ProfilePage.UPDATES)) {}
        }
      } else {
        PampaiTheme(EngineSettings()) {
          val host = rememberFluidGlassModalHostState()
          val strings = ariaKeyStrings()
          val state by vm.state.collectAsState()
          val brands = rememberAriaAiBrands()
          val photoNotifications = rememberPhotoNotificationsState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              SettingsPageContent(SettingsPage.PHOTO_EDIT, onBack = {}, onOpenSection = { opened = it }, onOpenUsage = {}, state = state) {
                assistantSettingsItems(
                  vm,
                  state,
                  onOpenConsent = {},
                  page = SettingsPage.PHOTO_EDIT,
                  brands = brands,
                  strings = strings,
                  onOpenSection = { opened = it },
                  photoNotifications = photoNotifications,
                )
              }
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    waitMain { vm.state.value.settings.modelStyle.freeOnly && vm.state.value.pampai.photoEdit != null }

    // 1a. Banner notifiche spente visibile; riattivando il permesso e tornando (ON_RESUME) sparisce.
    compose.onNodeWithTag("photo-notifications-banner").assertIsDisplayed()
    compose.onNodeWithText(NotificheFoto.AVVISO_NOTIFICHE).assertIsDisplayed()
    compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).assertIsDisplayed()

    // 1b. «Solo modelli gratuiti» blocca senza spegnersi da solo e conserva la scelta salvata.
    compose.onNodeWithTag("photo-free-only-banner").assertIsDisplayed()
    compose.onNodeWithText(PHOTO_FREE_ONLY_TITLE).assertIsDisplayed()
    compose.onNodeWithText(PHOTO_FREE_ONLY_DETAIL).assertIsDisplayed()
    assertTrue("freeOnly non si spegne mai da solo", runBlocking { settings.current().modelStyle.freeOnly })
    assertEquals("la scelta foto resta salvata", geminiImageModel.id, runBlocking { pampai.current().photoEdit?.model })

    // 1c. I limiti backgroundOnly e USER_DAILY_CAP_ID non attivano il banner dei limiti globali.
    compose.onNodeWithTag("photo-global-cap-banner").assertDoesNotExist()

    // 2. Limite globale del Profilo (anche con endMillis = Long.MAX_VALUE) → banner + «Vai ai limiti globali».
    runBlocking {
      db.durable().cap(
        BudgetCap(
          id = "profile-global-cap",
          backgroundOnly = false,
          start = 0L,
          end = Long.MAX_VALUE,
          requests = 0L,
          tokens = 0L,
          money = 5_000_000L,
        ),
      )
    }
    waitMain { vm.state.value.photoStatus.globalProfileCap }
    compose.onNodeWithTag("photo-global-cap-banner").assertIsDisplayed()
    compose.onNodeWithText(ModelliFoto.MOTIVO_LIMITI).assertIsDisplayed()
    compose.onNodeWithText(PHOTO_OPEN_GLOBAL_CAPS_ACTION).performClick()
    assertEquals("limiti-globali", opened)

    // 3. Ricontrollo notifiche al ritorno (ON_RESUME).
    shadowOf(appContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    compose.waitForIdle()
    compose.onNodeWithTag("photo-notifications-banner").assertDoesNotExist()

    // 4. Navigazione «limiti-globali» → ProfilePage.UPDATES senza crash anche senza Profile sullo stack, esercitando il fallback reale di PampaiRoot e il ritorno con Indietro.
    compose.runOnIdle { showNavCheck = true }
    compose.waitForIdle()
    compose.runOnIdle {
      val nav = checkNotNull(navController)
      nav.openSettingsSection("limiti-globali")
      assertEquals(Routes.profile(ProfilePage.UPDATES), nav.currentDestination?.route)
      val updatesEntry = checkNotNull(nav.currentBackStackEntry)
      assertEquals(
        "senza Routes.Profile sullo stack profileOwnerEntry deve ricadere sull'entry corrente",
        updatesEntry.id,
        nav.profileOwnerEntry(updatesEntry).id,
      )
      assertTrue("Indietro torna a Modifica delle foto", nav.popBackStack())
      assertEquals("foto", nav.currentBackStackEntry?.arguments?.getString("section"))

      // Con Routes.Profile sullo stack profileOwnerEntry condivide invece l'entry di Routes.Profile.
      nav.navigate(Routes.Profile)
      val profileEntry = checkNotNull(nav.currentBackStackEntry)
      nav.navigate(Routes.profile(ProfilePage.UPDATES))
      val nestedUpdates = checkNotNull(nav.currentBackStackEntry)
      assertEquals(profileEntry.id, nav.profileOwnerEntry(nestedUpdates).id)
    }

    // 5. Persistenza del tetto giornaliero foto in RegoleFoto via PhotoEditSettings.setPerDay.
    runBlocking {
      photoSettings.setPerDay("dev.pampa.mycloudgallery", 12)
      assertEquals(12, photoSettings.readAppState().perDayByApp["dev.pampa.mycloudgallery"])
    }
  }
}
