package dev.pampa.pampai.feature.assistant.assist

import android.Manifest
import android.app.Application
import android.os.Looper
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
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChoiceOutcome
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.AssistRevocationCoordinator
import dev.pampa.pampai.core.assistant.assist.ConsentCleanupException
import dev.pampa.pampai.core.assistant.assist.ConsentNotSavedException
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.PhotoEditSettings
import dev.pampa.pampai.core.assistant.assist.foto.PhotoModelApproval
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeModelApprovals
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscriptionSettings
import dev.pampa.pampai.core.assistant.db.AssistModelApprovalEntity
import dev.pampa.pampai.core.assistant.db.ImageEditPolicyEntity
import dev.pampa.pampai.core.assistant.db.MemoryRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PhotoEditChoice
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupState
import dev.pampa.pampai.core.assistant.usage.UsageCostTotals
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsUiState
import dev.pampa.pampai.feature.assistant.settings.AssistantSettingsViewModel
import dev.pampa.pampai.feature.assistant.settings.SettingsPage
import dev.pampa.pampai.feature.assistant.settings.SettingsPageContent
import dev.pampa.pampai.feature.assistant.settings.photoEditItems
import dev.pampa.pampai.feature.assistant.settings.rememberPhotoNotificationsState
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import dev.pampa.pampai.feature.assistant.usage.AppUsage
import dev.pampa.pampai.feature.assistant.usage.ModelUsage
import dev.pampa.pampai.feature.assistant.usage.ProviderUsage
import dev.pampa.pampai.feature.assistant.usage.UsagePeriod
import dev.pampa.pampai.feature.assistant.usage.UsageScreen
import dev.pampa.pampai.feature.assistant.usage.UsageSummary
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.27a · Tappa 5:
 * - [siH4PersistenteSeparatoDaNotes]: sì permanente H4 su Fluid Keyboard, «Chiedi di nuovo» singolo con
 *   confronto `approvedAtMillis`, separazione completa da Pampa Notes e dalla pulizia periodica/revoca di Notes,
 *   tetto giornaliero modificabile «Fino a 30 modifiche in 24 ore», avviso revoca foto viva e notifiche ON_RESUME.
 * - [telefonoTabletETestoGrande]: telefono 360dp con testo al 200%, temi chiaro e scuro, tablet 1280dp con colonna di
 *   lettura e accessibilità TalkBack sulle tre schermate della Tappa 5 (Modifica delle foto, App che usano PampAI, Consumi).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoEditAppsAndLayoutTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val appContext: Application = ApplicationProvider.getApplicationContext()

  private fun waitMain(condition: () -> Boolean) = compose.waitUntil(15_000) {
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    condition()
  }

  @Test
  fun siH4PersistenteSeparatoDaNotes() {
    shadowOf(appContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val db = Room.inMemoryDatabaseBuilder(appContext, PampaiDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val store = ViewModelStore()
    try {
      val startup = mockk<DataStartup> { every { state } returns MutableStateFlow(DataStartupState.Ready) }
      val photoSettings = PhotoEditSettings.forTest(dagger.Lazy { db }, startup)
      val transcription = mockk<TranscriptionSettings> {
        every { approvalChanges() } returns flowOf(emptyList())
      }
      val notesPkg = "dev.pampa.pampanotes"
      val keyboardPkg = AiAssistPolicy.KeyboardPackage
      val modelA = "vendor/photo-model-a"
      val modelB = "vendor/photo-model-b"

      runBlocking {
        // Due sì H4 foto su Fluid Keyboard e un sì Notes con lo stesso modello A su OpenRouter (senza prefisso foto/).
        db.modelApprovals().upsert(
          AssistModelApprovalEntity(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelA, approvedAtMillis = 1_000L, consentRevision = 0L),
        )
        db.modelApprovals().upsert(
          AssistModelApprovalEntity(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelB, approvedAtMillis = 2_000L, consentRevision = 0L),
        )
        db.modelApprovals().upsert(
          AssistModelApprovalEntity(notesPkg, "openrouter", modelA, approvedAtMillis = 3_000L, consentRevision = 0L),
        )
        db.modelApprovals().upsert(
          AssistModelApprovalEntity(keyboardPkg, "openrouter", modelA, approvedAtMillis = 4_000L, consentRevision = 0L),
        )
      }

      appContext.getSharedPreferences(PampaiAssistHosting.CONSENTS, android.content.Context.MODE_PRIVATE).edit().clear().commit()
      val historyStore = mockk<AssistHistoryStore>(relaxed = true) {
        every { observeAppCounts() } returns flowOf(emptyList())
      }
      val host = PampaiAssistHosting.build(
        context = appContext,
        executor = { _, _ -> },
        history = historyStore,
        ready = { ReadyState(true) },
        devBuild = true,
      )
      host.setAppConsent(keyboardPkg, AiAssistConsentState.Allowed)
      host.setPageConsent(keyboardPkg, AiAssistConsentState.Allowed)
      host.setFileConsent(keyboardPkg, AiAssistConsentState.Allowed)
      host.setNeedConsent(keyboardPkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      val memoryRepo = mockk<MemoryRepository>(relaxed = true) {
        every { observeBlockedApps() } returns flowOf(emptySet())
        every { observeVaultProblem() } returns flowOf(null)
      }
      var livePhotoEdit = true
      var photoWarningCalls = 0
      var changeImageEditCalls = 0
      var nextConsentFailure: Throwable? = null
      val revocations = mockk<AssistRevocationCoordinator>(relaxed = true) {
        coEvery { photoWarning(keyboardPkg) } answers {
          photoWarningCalls++
          if (livePhotoEdit) NotificheFoto.AVVISO_REVOCA else null
        }
        coEvery { changeImageEditConsent(any(), any()) } coAnswers {
          changeImageEditCalls++
          nextConsentFailure?.let {
            nextConsentFailure = null
            throw it
          }
          host.setNeedConsent(firstArg(), AiAssistError.NeedsImageEdit, secondArg())
        }
      }
      var notifPromptLaunches = 0
      val notifRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
          requestCode: Int,
          contract: ActivityResultContract<I, O>,
          input: I,
          options: ActivityOptionsCompat?,
        ) {
          notifPromptLaunches++
          @Suppress("UNCHECKED_CAST")
          dispatchResult(requestCode, emptyMap<String, Boolean>() as O)
        }
      }
      val notifOwner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = notifRegistry
      }
      val vm = AssistAppsViewModel(
        context = appContext,
        hostProvider = { host },
        historyStore = historyStore,
        memoryRepository = memoryRepo,
        revocations = revocations,
        variant = PampaiVariant(testBuild = false),
        transcription = transcription,
        photoSettings = photoSettings,
      )
      store.put("apps-photo-h4", vm)

      compose.setContent {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides notifOwner) {
          PampaiTheme(EngineSettings()) {
            val modalHost = rememberFluidGlassModalHostState()
            val apps by vm.apps.collectAsState()
            val actionError by vm.actionError.collectAsState()
            CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
              Box(Modifier.fillMaxSize()) {
                AssistAppsScreen(
                  apps = apps,
                  onBack = {},
                  onSetAppConsent = vm::setAppConsent,
                  onSetBlocked = vm::setBlocked,
                  onSetPageConsent = vm::setPageConsent,
                  onSetFileConsent = vm::setFileConsent,
                  onSetMemoryProposalAllowed = vm::setMemoryProposalAllowed,
                  onClearHistory = vm::clearHistory,
                  onForgetMemories = vm::forgetMemories,
                  onForgetApp = vm::forgetApp,
                  initialExpanded = keyboardPkg,
                  actionError = actionError,
                  onDismissError = vm::clearActionError,
                  warning = vm::revocationWarning,
                  onRevokeApproval = vm::revokeApproval,
                  onCorrection = vm::setCorrection,
                  onSetImageEditConsent = vm::setImageEditConsent,
                  onSetImageEditPerDay = vm::setImageEditPerDay,
                  onRevokePhotoApproval = vm::revokePhotoApproval,
                  photoWarning = vm::photoRevocationWarning,
                )
                FluidGlassModalHost(state = modalHost, backdrop = null)
              }
            }
          }
        }
      }

      waitMain {
        vm.apps.value.firstOrNull { it.packageName == keyboardPkg }?.photoApprovals?.size == 2
      }
      compose.waitForIdle()

      // 1. Sezione «Modifica delle foto», notifiche spente (tocco lancia il prompt senza sbalzare in Impostazioni), tetto 30 e i due sì H4 foto.
      compose.onNodeWithText("Modifica delle foto").assertExists()
      compose.onNodeWithTag("photo-notifications-banner").assertIsDisplayed()
      compose.onNodeWithText(NotificheFoto.AVVISO_NOTIFICHE).assertIsDisplayed()
      compose.onNodeWithText(NotificheFoto.AZIONE_NOTIFICHE).performClick()
      compose.waitForIdle()
      assertEquals("tocco su Attiva le notifiche deve lanciare il prompt permesso", 1, notifPromptLaunches)
      assertNull("risultato vuoto non deve aprire le Impostazioni", shadowOf(compose.activity).nextStartedActivity)
      compose.onNodeWithText("Fino a 30 modifiche in 24 ore").assertExists()
      compose.onNodeWithTag("assist-app-photo-h4-foto/openrouter-$modelA").assertExists()
      compose.onNodeWithTag("assist-app-photo-h4-foto/openrouter-$modelB").assertExists()

      // 2. «Chiedi di nuovo» sul singolo modello A: revoca SOLO foto/openrouter modelA; modelB e i sì Notes restano intatti!
      // Prima verifichiamo che un `approvedAtMillis` diverso NON cancelli modelB.
      runBlocking {
        photoSettings.revokeApproval(
          PhotoModelApproval(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", ProviderId.OPENROUTER, "OpenRouter", modelB, approvedAtMillis = 9_999L),
        )
      }
      assertNotNull("approvedAtMillis diverso non deve revocare modelB", db.modelApprovals().get(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelB))

      compose.onNodeWithTag("assist-app-photo-h4-revoke-$modelA")
        .assertHasClickAction()
        .performClick()
      waitMain {
        vm.apps.value.first { it.packageName == keyboardPkg }.photoApprovals.map { it.model } == listOf(modelB)
      }
      assertNull(db.modelApprovals().get(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelA))
      assertNotNull("l'altro modello foto resta approvato", db.modelApprovals().get(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelB))
      assertNotNull("il sì di Pampa Notes resta intatto", db.modelApprovals().get(notesPkg, "openrouter", modelA))
      assertNotNull("il sì non-foto sullo stesso package resta intatto", db.modelApprovals().get(keyboardPkg, "openrouter", modelA))

      // 3. Pulizia/revoca lato Notes (clearService + deleteFor) non tocca mai i sì H4 delle foto (prefisso foto/).
      runBlocking {
        TranscribeModelApprovals(dagger.Lazy { db }).clearService(ProviderId.OPENROUTER)
        db.modelApprovals().deleteFor(keyboardPkg)
      }
      assertNull("clearService toglie Notes", db.modelApprovals().get(notesPkg, "openrouter", modelA))
      assertNotNull("pulizia Notes non tocca il sì foto H4", db.modelApprovals().get(keyboardPkg, "${RicevuteFoto.PREFISSO}openrouter", modelB))

      // 3b. Filtro `consentRevision` e `!revoking` in `PhotoEditSettings.observeAppState`: i sì di una revisione vecchia o durante revoca non appaiono.
      runBlocking {
        db.imageEdits().upsert(ImageEditPolicyEntity(keyboardPkg, perDay = 30, consentRevision = 0L, revoking = true))
      }
      waitMain { vm.apps.value.first { it.packageName == keyboardPkg }.photoApprovals.isEmpty() }
      runBlocking {
        db.imageEdits().upsert(ImageEditPolicyEntity(keyboardPkg, perDay = 30, consentRevision = 1L, revoking = false))
      }
      compose.waitForIdle()
      assertTrue("revisione 0 scartata quando la policy e' a revisione 1", runBlocking { photoSettings.readAppState().approvals.isEmpty() })
      // Ripristina revisione 0 per il seguito della prova.
      runBlocking {
        db.imageEdits().upsert(ImageEditPolicyEntity(keyboardPkg, perDay = 30, consentRevision = 0L, revoking = false))
      }
      waitMain { vm.apps.value.first { it.packageName == keyboardPkg }.photoApprovals.map { it.model } == listOf(modelB) }

      // 4. Tetto giornaliero modificabile «Fino a 30 modifiche in 24 ore» → salva 15 in RegoleFoto (rifiuta 0).
      compose.onNodeWithTag("assist-app-photo-cap-$keyboardPkg").performClick()
      compose.waitForIdle()
      compose.onNode(hasSetTextAction()).performTextReplacement("0")
      compose.onAllNodesWithText("Salva").onFirst().performClick()
      compose.waitForIdle()
      assertEquals(30, vm.apps.value.first { it.packageName == keyboardPkg }.imageEditPerDay)
      compose.onNode(hasSetTextAction()).performTextReplacement("15")
      compose.onAllNodesWithText("Salva").onFirst().performClick()
      waitMain { vm.apps.value.first { it.packageName == keyboardPkg }.imageEditPerDay == 15 }
      compose.onNodeWithText("Fino a 15 modifiche in 24 ore").assertExists()

      // 5. Avviso revoca durante una modifica viva: «La modifica si ferma...»; Annulla non revoca, Togli permesso sì.
      compose.onNodeWithTag("assist-app-image-edit-deny-$keyboardPkg").performScrollTo().performClick()
      compose.waitForIdle()
      compose.onNodeWithText(NotificheFoto.AVVISO_REVOCA).assertIsDisplayed()
      compose.onNodeWithText("Annulla").performClick()
      compose.waitForIdle()
      assertEquals(AiAssistConsentState.Allowed, host.consents.needConsent(keyboardPkg, AiAssistError.NeedsImageEdit))

      compose.onNodeWithTag("assist-app-image-edit-deny-$keyboardPkg").performScrollTo().performClick()
      compose.waitForIdle()
      compose.onNodeWithText("Togli permesso").performClick()
      waitMain { host.consents.needConsent(keyboardPkg, AiAssistError.NeedsImageEdit) == AiAssistConsentState.Denied }
      // Revocare imageEdit lascia intatti tutti gli altri permessi dell'app.
      assertEquals(AiAssistConsentState.Allowed, host.consents.appConsent(keyboardPkg))
      assertEquals(AiAssistConsentState.Allowed, host.consents.pageConsent(keyboardPkg))
      assertEquals(AiAssistConsentState.Allowed, host.consents.fileConsent(keyboardPkg))

      // 5b. Rilievo 6: ritoccare il chip «Nega» gia' attivo non deve rilanciare photoWarning ne' la revoca.
      val warningsBefore = photoWarningCalls
      val changesBefore = changeImageEditCalls
      compose.onNodeWithTag("assist-app-image-edit-deny-$keyboardPkg").performScrollTo().performClick()
      compose.waitForIdle()
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("ritoccare il chip gia' attivo non deve chiamare photoWarning", warningsBefore, photoWarningCalls)
      assertEquals("ritoccare il chip gia' attivo non deve chiamare changeImageEditConsent", changesBefore, changeImageEditCalls)

      // 5c. Errori di salvataggio/pulizia consenso e `setPerDay` esposti in UI su `actionError` senza crash.
      livePhotoEdit = false
      nextConsentFailure = ConsentNotSavedException(AiAssistChoiceOutcome.NotReady)
      compose.onNodeWithTag("assist-app-image-edit-ask-$keyboardPkg").performScrollTo().performClick()
      waitMain { vm.actionError.value != null }
      compose.onNodeWithTag(ASSIST_APPS_ERROR_TAG).assertIsDisplayed()
      vm.clearActionError()

      nextConsentFailure = ConsentCleanupException(IllegalStateException("cleanup-failed"))
      compose.onNodeWithTag("assist-app-image-edit-ask-$keyboardPkg").performScrollTo().performClick()
      waitMain { vm.actionError.value != null }
      compose.onNodeWithTag(ASSIST_APPS_ERROR_TAG).assertIsDisplayed()
      vm.clearActionError()

      vm.setImageEditPerDay(keyboardPkg, 0)
      waitMain { vm.actionError.value != null }
      compose.onNodeWithTag(ASSIST_APPS_ERROR_TAG).assertIsDisplayed()
      vm.clearActionError()

      // 6. Ricontrollo notifiche al ritorno (ON_RESUME).
      shadowOf(appContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
      compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
      compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
      compose.waitForIdle()
      compose.onNodeWithTag("photo-notifications-banner").assertDoesNotExist()
    } finally {
      store.clear()
      db.close()
    }
  }

  private enum class ScreenUnderTest { PHOTO_SETTINGS, ASSIST_APPS, USAGE }

  @Test
  @Config(qualifiers = "it-rIT-w1280dp-h900dp-land-xhdpi")
  fun telefonoTabletETestoGrande() {
    shadowOf(appContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

    val photoModel = ModelInfo(
      id = "gemini-3.1-flash-lite-image",
      displayName = "Gemini 3.1 Flash Lite Image",
      kind = ModelKind.IMAGE,
      free = false,
    )
    val settingsState = AssistantSettingsUiState(
      settings = AiSettings(enabled = true),
      keys = mapOf(ProviderId.GEMINI to KeyState(present = true, verifiedAtMillis = 1L, billing = AiKeyBilling.Billing)),
      catalogues = mapOf(ProviderId.GEMINI to ModelCatalogue(emptyList(), emptyList(), image = listOf(photoModel))),
      pampai = PampaiSettings(photoEdit = PhotoEditChoice(ProviderId.GEMINI, photoModel.id, 1L)),
    )
    val fakeSettingsVm = mockk<AssistantSettingsViewModel>(relaxed = true)
    val keyboardApp = AssistAppItem(
      packageName = AiAssistPolicy.KeyboardPackage,
      label = "Fluid Keyboard",
      installed = true,
      appConsent = AiAssistConsentState.Allowed,
      imageEdit = AiAssistConsentState.Allowed,
      imageEditPerDay = 30,
      photoApprovals = listOf(
        PhotoModelApproval(
          pkg = AiAssistPolicy.KeyboardPackage,
          service = "foto/openrouter",
          provider = ProviderId.OPENROUTER,
          serviceLabel = "OpenRouter",
          model = "vendor/photo-model-a",
          approvedAtMillis = 1_000L,
        ),
      ),
      isKeyboard = true,
    )
    val usageSummary = UsageSummary(
      period = UsagePeriod.DAY,
      requests = 3,
      tokens = 400,
      costUsd = 0.04,
      paidUsd = 0.0,
      providers = listOf(
        ProviderUsage(
          provider = ProviderId.GEMINI,
          requests = 3,
          tokens = 400,
          costUsd = 0.04,
          billed = false,
          rateLimited = 0,
          errors = 0,
          remainingRequests = null,
          remainingTokens = null,
          models = listOf(
            ModelUsage(
              model = photoModel.id,
              kind = RicevuteFoto.CONSUMO,
              requests = 3,
              tokens = 400,
              costUsd = 0.04,
              audioSeconds = 0.0,
              errors = 0,
              amounts = UsageCostTotals(estimatedUsd = 0.04, estimatedCount = 1, unknownCount = 1, uncertainCount = 1),
            ),
          ),
          amounts = UsageCostTotals(estimatedUsd = 0.04, estimatedCount = 1, unknownCount = 1, uncertainCount = 1),
        ),
      ),
      apps = listOf(
        AppUsage(
          callerApp = AiAssistPolicy.KeyboardPackage,
          label = "Fluid Keyboard",
          requests = 3,
          tokens = 400,
          costUsd = 0.04,
          billedUsd = 0.0,
          amounts = UsageCostTotals(estimatedUsd = 0.04, estimatedCount = 1, unknownCount = 1, uncertainCount = 1),
        ),
      ),
      amounts = UsageCostTotals(estimatedUsd = 0.04, estimatedCount = 1, unknownCount = 1, uncertainCount = 1),
    )

    var screen by mutableStateOf(ScreenUnderTest.PHOTO_SETTINGS)
    var tablet by mutableStateOf(false)
    var fontScale by mutableStateOf(2.0f)
    var themeMode by mutableStateOf(ThemeMode.DARK)

    compose.setContent {
      val baseDensity = LocalDensity.current
      val boxModifier = if (tablet) Modifier.size(1280.dp, 900.dp) else Modifier.size(360.dp, 860.dp)
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = fontScale)) {
        PampaiTheme(EngineSettings(themeMode = themeMode, dynamicColorEnabled = false)) {
          Box(boxModifier) {
            when (screen) {
              ScreenUnderTest.PHOTO_SETTINGS -> {
                val photoNotifications = rememberPhotoNotificationsState()
                SettingsPageContent(
                  page = SettingsPage.PHOTO_EDIT,
                  onBack = {},
                  onOpenSection = {},
                  onOpenUsage = {},
                  state = settingsState,
                ) {
                  photoEditItems(settingsState, fakeSettingsVm, photoNotifications, onOpenSection = {})
                }
              }

              ScreenUnderTest.ASSIST_APPS -> AssistAppsScreen(
                apps = listOf(keyboardApp),
                onBack = {},
                onSetAppConsent = { _, _ -> },
                onSetBlocked = { _, _ -> },
                onSetPageConsent = { _, _ -> },
                onSetFileConsent = { _, _ -> },
                onSetMemoryProposalAllowed = { _, _ -> },
                onClearHistory = {},
                onForgetMemories = {},
                onForgetApp = {},
                initialExpanded = keyboardApp.packageName,
              )

              ScreenUnderTest.USAGE -> UsageScreen(
                summary = usageSummary,
                ready = true,
                period = UsagePeriod.DAY,
                onPeriod = {},
                onSetDailyCap = {},
                onClear = {},
                onBack = {},
              )
            }
          }
        }
      }
    }

    // 1. Telefono 360dp + testo 200% + tema scuro e chiaro sulle tre schermate.
    for (mode in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
      compose.runOnIdle {
        tablet = false
        fontScale = 2.0f
        themeMode = mode
        screen = ScreenUnderTest.PHOTO_SETTINGS
      }
      compose.waitForIdle()
      compose.onNode(hasScrollToIndexAction())
        .performScrollToNode(hasTestTag("photo-option-gemini-${photoModel.id}"))
      val photoOption = compose.onNodeWithTag("photo-option-gemini-${photoModel.id}")
      photoOption.assertExists().assertHasClickAction()
      val photoBounds = photoOption.fetchSemanticsNode().boundsInRoot
      assertTrue("target touch >= 48dp su Modifica delle foto ($mode)", photoBounds.height >= 48f * compose.density.density - 1f)
      compose.onNodeWithContentDescription("Circa 0,04 USD a modifica", substring = true).assertExists()

      compose.runOnIdle { screen = ScreenUnderTest.ASSIST_APPS }
      compose.waitForIdle()
      compose.onNode(hasScrollToIndexAction())
        .performScrollToNode(hasTestTag("assist-app-photo-h4-revoke-vendor/photo-model-a"))
      val revokeBtn = compose.onNodeWithTag("assist-app-photo-h4-revoke-vendor/photo-model-a")
      revokeBtn.assertExists().assertHasClickAction()
      val revokeBounds = revokeBtn.fetchSemanticsNode().boundsInRoot
      assertTrue("tasto «Chiedi di nuovo» >= 48dp ($mode)", revokeBounds.height >= 48f * compose.density.density - 1f)
      compose.onNodeWithContentDescription("Chiedi di nuovo per OpenRouter vendor/photo-model-a").assertExists()

      compose.runOnIdle { screen = ScreenUnderTest.USAGE }
      compose.waitForIdle()
      compose.onNode(hasScrollToIndexAction())
        .performScrollToNode(hasTestTag("usage-stat-spent"))
      val spentBounds = compose.onNodeWithTag("usage-stat-spent").assertExists().fetchSemanticsNode().boundsInRoot
      val phoneWidthPx = 360f * compose.density.density
      // A 200% su 360dp i 3 contatori si impilano in colonna e non vengono schiacciati in colonne strette.
      assertTrue(
        "a 200% su 360dp il contatore Speso deve occupare la larghezza piena della card (trovato ${spentBounds.width} su $phoneWidthPx)",
        spentBounds.width > phoneWidthPx * 0.5f,
      )
      compose.onNodeWithText("0 $", substring = true).assertDoesNotExist()
    }

    // 2. Tablet 1280dp (larghezza colonna di lettura FluidScreen < 90% dello schermo) su tutte e 3 le schermate.
    compose.runOnIdle {
      tablet = true
      fontScale = 1.0f
      themeMode = ThemeMode.LIGHT
    }
    for ((target, tag) in listOf(
      ScreenUnderTest.PHOTO_SETTINGS to "photo-current-selected",
      ScreenUnderTest.ASSIST_APPS to "assist-app-image-edit-${keyboardApp.packageName}",
    )) {
      compose.runOnIdle { screen = target }
      compose.waitForIdle()
      compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag(tag))
      val rootWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
      val rowWidth = compose.onNodeWithTag(tag).assertExists().fetchSemanticsNode().boundsInRoot.width
      assertTrue("colonna di lettura tablet contenuta su $target ($rowWidth / $rootWidth)", rowWidth < rootWidth * 0.8f)
    }
    compose.runOnIdle { screen = ScreenUnderTest.USAGE }
    compose.waitForIdle()
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Fluid Keyboard"))
    val usageRootWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
    val usageRowWidth = compose.onNodeWithText("Fluid Keyboard").assertExists().fetchSemanticsNode().boundsInRoot.width
    assertTrue("colonna di lettura tablet contenuta su Consumi ($usageRowWidth / $usageRootWidth)", usageRowWidth < usageRootWidth * 0.8f)
  }
}
