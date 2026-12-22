package dev.pampa.pampai.assist

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.content.res.Configuration
import android.net.Uri
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClientConfig
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditLimits
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditOutput
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRaster
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.DirectoryAiAssistImageTemps
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.openImageEditConfirmation
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.assist.foto.ConfermeFoto
import dev.pampa.pampai.core.assistant.assist.foto.NotificheFoto
import dev.pampa.pampai.core.assistant.assist.foto.RiepilogoConsensoFoto
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowDialog

/**
 * F12.pampai.27a · Tappa 4: fogli, avvisi e porta P-113 sull'app Android reale (Robolectric SDK 35).
 * Copre le 8 prove di `:app` richieste dal § 9 tappa 4 (le altre 3 stanno in `OspiteFotoTest` con Room reale):
 * - `consensoUnicoConAvvisiETitoloProva`
 * - `notificheSpentePrimaDelTocco`
 * - `homeRiproponeLaNotifica`
 * - `dueFogliRotazioneEScadenza`
 * - `indirizzoVecchioRifiutato`
 * - `indirizzoGiaUsatoRifiutato`
 * - `indirizzoDiAltraAppRifiutato`
 * - `aprireNonAutorizzaLaSpesa`
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class ConfermaFotoTest {

  class TestFotoProvider : AiAssistHostProvider() {
    override fun host(): AiAssistHost = currentHost!!
    override fun compareSignatures(callingUid: Int, ownUid: Int): Int = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String> = arrayOf(currentCaller)
    override fun toolsAuthorityOf(packageName: String): String? = null
    override fun labelOf(packageName: String): String =
      currentHost?.policy?.entryFor(packageName)?.name ?: packageName

    companion object {
      @Volatile var currentHost: AiAssistHost? = null
      @Volatile var currentCaller: String = GALLERY
    }
  }

  @get:Rule val rule = createEmptyComposeRule()
  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val manager: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
  private val scopes = mutableListOf<CoroutineScope>()
  private val tempDirs = mutableListOf<File>()

  @Before fun setup() {
    val signer = arrayOf(Signature("0a1b2c3d4e5f"))
    val pm = shadowOf(app.packageManager)
    pm.getInternalMutablePackageInfo(app.packageName).signatures = signer
    listOf(GALLERY, KEYBOARD, NOTES, OTHER_SIGNED).forEach { pkg ->
      pm.installPackage(PackageInfo().apply {
        packageName = pkg
        signatures = signer
        applicationInfo = ApplicationInfo().apply { packageName = pkg }
      })
    }
    pm.installPackage(PackageInfo().apply {
      packageName = OTHER_SIGNER_APP
      signatures = arrayOf(Signature("ffeeddccbbaa"))
      applicationInfo = ApplicationInfo().apply { packageName = OTHER_SIGNER_APP }
    })
    notificheAccese(true)
    app.testVariant = BuildConfig.TEST_VARIANT
    app.photoSummary = { null }
    app.gateHost = null
    app.photoEdits = null
    app.photoConferme = null
    app.photoAvvisi = null
    ShadowDialog.reset()
  }

  @After fun tearDown() {
    scopes.forEach { it.cancel() }
    scopes.clear()
    tempDirs.forEach { it.deleteRecursively() }
    tempDirs.clear()
    app.gateHost = null
    app.photoEdits = null
    app.photoConferme = null
    app.photoAvvisi = null
    TestFotoProvider.currentHost = null
    manager.cancelAll()
  }

  private fun idle(millis: Long = 0L) {
    if (millis > 0L) shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
    else shadowOf(Looper.getMainLooper()).idle()
  }

  private fun notificheAccese(permesso: Boolean, appAbilitata: Boolean = permesso, canaleSpento: Boolean = false) {
    if (permesso) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    else shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    shadowOf(manager).setNotificationsEnabled(appAbilitata)
    if (canaleSpento) {
      manager.createNotificationChannel(
        NotificationChannel(NotificheFoto.CANALE_CONFERME, NotificheFoto.NOME_CANALE, NotificationManager.IMPORTANCE_NONE),
      )
    } else {
      manager.deleteNotificationChannel(NotificheFoto.CANALE_CONFERME)
    }
  }

  /** Attivita' finta di Gallery per provare `AiAssistClient.openImageEditConfirmation(...)` vero della R39. */
  class GalleryClientActivity : Activity() {
    var openedIntent: Intent? = null
    var openedRequestCode: Int = -1
    override fun startActivityForResult(intent: Intent, requestCode: Int) {
      openedIntent = intent
      openedRequestCode = requestCode
    }
  }

  private class PoisonedViewIntent(uri: String) : Intent(ACTION_VIEW, Uri.parse(uri)) {
    @Volatile var extrasTouched = 0
    private fun boom(): Nothing {
      extrasTouched++
      throw BadParcelableException("ClassNotFoundException: dev.prova.Veleno")
    }
    override fun getStringExtra(name: String?): String? = boom()
    override fun getExtras(): Bundle? = boom()
    override fun hasExtra(name: String?): Boolean = boom()
  }

  /** Il lavoro gira sui fili veri; le attese, scadenze comprese, passano solo quando la prova manda avanti [tempo]. */
  @OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
  private class OrologioComandato(val tempo: TestCoroutineScheduler = TestCoroutineScheduler()) :
    CoroutineDispatcher(), Delay by (StandardTestDispatcher(tempo) as Delay) {
    override fun dispatch(context: CoroutineContext, block: Runnable) = Dispatchers.Default.dispatch(context, block)

    fun avanza(millis: Long) {
      tempo.advanceTimeBy(millis)
      tempo.runCurrent()
    }
  }

  private inner class BancoFoto(
    percorsoDiretto: Boolean = true,
    attesaRipiegoMillis: Long = 400L,
    var costo: String = AiAssistImageEdit.CostPaid,
    var prezzoUsd: Double? = 0.04,
    var limiti: AiAssistImageEditLimits = AiAssistImageEditLimits(),
    var bloccoPrimaDiChiedi: CompletableDeferred<Unit>? = null,
    val bloccoApp: String? = null,
    fili: CoroutineDispatcher = Dispatchers.Default,
    apriInterna: ((android.content.Context, Intent) -> Boolean)? = null,
  ) {
    val internaAvviate = CopyOnWriteArrayList<Intent>()
    val editCalls = AtomicInteger()
    val scope = CoroutineScope(SupervisorJob() + fili).also { scopes += it }
    val avvisiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scopes += it }
    val root = File(app.cacheDir, "banco-foto-${UUID.randomUUID()}").also { it.mkdirs(); tempDirs += it }
    val pngBytes: ByteArray = AiAssistBitmapImageCodec.encode(AiAssistRaster(16, 16, IntArray(256) { 0xFF336699.toInt() }), "image/png")

    lateinit var conferme: ConfermeFoto
    val avvisi = AvvisiFoto(
      context = app,
      conferme = { if (::conferme.isInitialized) conferme else null },
      scope = avvisiScope,
      attesaRipiegoMillis = attesaRipiegoMillis,
      percorsoDiretto = percorsoDiretto,
      apriInterna = apriInterna ?: { _, intent ->
        internaAvviate += intent
        true
      },
    )

    init {
      conferme = ConfermeFoto(avvisi)
    }

    val editor = object : AiAssistImageEditor {
      override fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities {
        val blocked = !NotificheFoto.eTastiera(caller.packageName) && costo != AiAssistImageEdit.CostFree && !avvisi.raggiungibile()
        return AiAssistImageEditCapabilities(
          ready = !blocked,
          refusal = if (blocked) AiAssistError.NotReady else null,
          reason = if (blocked) NotificheFoto.AVVISO_NOTIFICHE else null,
          cost = costo,
          service = "Gemini",
          model = "gemini-3.1-flash-lite-image",
        )
      }

      override fun confirmUri(packageName: String, opId: String): String = AiAssistImageEdit.newConfirmUri()

      override suspend fun confirm(request: AiAssistImageEditConfirmation): Boolean {
        if (bloccoApp == null || request.caller.packageName == bloccoApp) bloccoPrimaDiChiedi?.await()
        return conferme.chiedi(
          app = request.caller.packageName,
          nomeApp = request.caller.label,
          opId = request.opId,
          servizio = request.service ?: "Gemini",
          modello = request.model ?: "gemini-3.1-flash-lite-image",
          prezzoUsd = if (costo == AiAssistImageEdit.CostFree) 0.0 else prezzoUsd,
          perSempre = request.unknownPriceFirstTime,
          sfondo = request.background,
        )
      }

      override suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput {
        editCalls.incrementAndGet()
        return AiAssistImageEditOutput(pngBytes, "image/png", service = "Gemini", model = "gemini-3.1-flash-lite-image", cost = costo)
      }
    }

    val reader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = authority.removeSuffix(".ai.attach").takeIf { it != authority }
      override fun open(uri: String): AiAssistIncoming = object : AiAssistIncoming {
        override val stream = ByteArrayInputStream(pngBytes)
        override fun checkError() = Unit
        override fun close() = Unit
      }
    }

    val editsHost = AiAssistImageEditHost(
      editor = editor,
      reader = reader,
      temps = DirectoryAiAssistImageTemps(File(root, "in")),
      limits = limiti,
      scope = scope,
    )
    val consents = InMemoryAiAssistConsentStore()
    val registry = AiAssistResultRegistry("${app.packageName}.ai.result", File(root, "results"), uidOf = { 101 })
    val host = AiAssistHost(app.executor, consents, texts = app.host.texts, results = registry, parts = listOf(editsHost))
    val provider: TestFotoProvider = Robolectric.buildContentProvider(TestFotoProvider::class.java).create(
      ProviderInfo().apply {
        authority = "${app.packageName}.ai.assist"
        name = TestFotoProvider::class.java.name
        packageName = app.packageName
        exported = true
      },
    ).get().also { ShadowContentResolver.registerProviderInternal("${app.packageName}.ai.assist", it) }

    init {
      listOf(GALLERY, KEYBOARD).forEach { pkg ->
        host.setAppConsent(pkg, AiAssistConsentState.Allowed)
        host.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      }
      app.gateHost = host
      app.photoEdits = editsHost
      app.photoConferme = conferme
      app.photoAvvisi = avvisi
      TestFotoProvider.currentHost = host
    }

    fun dispatch(method: String, pkg: String, json: String): JsonObject {
      TestFotoProvider.currentHost = host
      TestFotoProvider.currentCaller = pkg
      val out = provider.call(method, null, Bundle().apply { putString("json", json) })!!
      return Json.parseToJsonElement(out.getString("json")!!).jsonObject
    }

    fun avviaModifica(
      pkg: String = GALLERY,
      opId: String = AiAssistImageEdit.newOpId(),
      origin: String = "foreground",
      untrusted: Boolean = false,
    ): Pair<String, JsonObject> {
      val uri = "content://$pkg.ai.attach/f/$opId"
      val json = """{"protocol":5,"opId":"$opId","history":"none","lang":"it","untrusted":$untrusted,"origin":"$origin","imageEdit":{"instruction":"ISTRUZIONE-SEGRETA","image":{"uri":"$uri","mime":"image/png","size":${pngBytes.size},"width":16,"height":16},"output":{"mime":"same"}}}"""
      return opId to dispatch(AiAssistImageEdit.MethodEdit, pkg, json)
    }

    fun stato(opId: String, pkg: String = GALLERY): JsonObject =
      dispatch(AiAssistImageEdit.MethodStatus, pkg, """{"protocol":5,"opId":"$opId"}""")

    fun scopeFoto(pkg: String = GALLERY): JsonObject? =
      dispatch("assist_scope", pkg, """{"protocol":5}""")["imageEdit"] as? JsonObject

    fun attendi(cosa: String, timeoutMs: Long = 5_000L, cond: () -> Boolean) {
      val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
      while (System.nanoTime() < deadline) {
        idle()
        if (cond()) return
        Thread.sleep(5)
      }
      assertTrue("mai successo: $cosa", cond())
    }

    /** Costruisce un `AiAssistClient` vero della R39 collegato via Android ContentProvider per `openImageEditConfirmation`. */
    fun clientPer(pkg: String): AiAssistClient {
      TestFotoProvider.currentHost = host
      TestFotoProvider.currentCaller = pkg
      return AiAssistClient(app, AiAssistClientConfig(hostPackage = app.packageName, devHostPackage = null))
    }
  }

  private fun openExternal(intent: Intent, caller: String?): ActivityController<ConfermaFotoActivity> {
    val controller = Robolectric.buildActivity(ConfermaFotoActivity::class.java, intent)
    if (caller != null) shadowOf(controller.get()).setCallingPackage(caller)
    return controller.create().inPrimoPiano()
  }

  private fun openInternal(intent: Intent): ActivityController<ConfermaFotoInternaActivity> =
    Robolectric.buildActivity(ConfermaFotoInternaActivity::class.java, intent).create().inPrimoPiano()

  private fun waitForLatestDialog(previous: FinestraVista? = null): FinestraVista {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (System.nanoTime() < deadline) {
      idle()
      val d = rule.ultimaFinestra()
      if (d != null && d.dialog !== previous?.dialog && d.isShowing) return d
      Thread.sleep(5)
    }
    return rule.ultimaFinestra()!!
  }

  /** L'Activity [a] non ha mostrato niente, e non c'e' nessuna finestra aperta. */
  private fun nessunaFinestra(a: FinestraActivity) = a.finestra == null && ShadowDialog.getLatestDialog() == null

  private fun waitForFinishing(activity: Activity) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!activity.isFinishing && System.nanoTime() < deadline) {
      idle()
      Thread.sleep(5)
    }
    assertTrue(activity.isFinishing)
  }

  // ── Prova 1: consensoUnicoConAvvisiETitoloProva ──────────────────────────────────────────────────────────────

  @Test @Config(qualifiers = "it-rIT")
  fun consensoUnicoConAvvisiETitoloProva() {
    val banco = BancoFoto()
    banco.consents.forget(GALLERY)
    banco.consents.forget(KEYBOARD)
    val lettoFuoriMain = AtomicBoolean(false)
    app.photoSummary = {
      lettoFuoriMain.set(Looper.myLooper() != Looper.getMainLooper())
      RiepilogoConsensoFoto("Gemini", "gemini-3.1-flash-lite-image", AiAssistImageEdit.CostPaid, 0.04)
    }
    // 1) Gallery con variante di prova + notifiche spente (permesso negato su API 35).
    app.testVariant = true
    notificheAccese(permesso = false, appAbilitata = true)
    val galleryCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create().inPrimoPiano()
    val galleryDialog = waitForLatestDialog()
    assertTrue("scelta letta fuori dal filo principale", lettoFuoriMain.get())
    val titoloProva = galleryDialog.titolo
    assertTrue("A6: titolo identifica PampAI di prova ($titoloProva)", titoloProva.contains("PampAI di prova"))
    val msgGallery = galleryDialog.messaggio
    assertTrue("step.question intera", msgGallery.contains("MyCloud Gallery vuole usare Aria") && msgGallery.contains("Consenti?"))
    assertTrue(
      "paragrafo Gallery esatto: $msgGallery",
      msgGallery.contains("Ora useresti Gemini gemini-3.1-flash-lite-image, circa 0,04 USD a modifica. Ti chiederemo conferma per ogni modifica a pagamento. La copia resta in PampAI al massimo un'ora."),
    )
    assertTrue("tapjacking sulla radice", galleryDialog.radice.filterTouchesWhenObscured)

    // Avviso delle notifiche spente, col tasto «Attiva le notifiche».
    assertTrue(galleryDialog.messaggio, NotificheFoto.AVVISO_NOTIFICHE in galleryDialog.messaggio)
    val attivaNotifiche = { galleryDialog.premi(NotificheFoto.AZIONE_NOTIFICHE) }
    fun consegnaPermesso(risultati: IntArray) {
      // Replica esattamente `Activity.dispatchRequestPermissionsResult`: azzera `mHasCurrentPermissionsRequest` e consegna il risultato.
      org.robolectric.util.ReflectionHelpers.setField(galleryCtrl.get(), "mHasCurrentPermissionsRequest", false)
      galleryCtrl.get().onRequestPermissionsResult(
        AssistGateActivity.REQUEST_NOTIFICATIONS,
        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
        risultati,
      )
      idle()
    }

    // Toccare «Attiva le notifiche» con permesso mancante su API 35 chiede POST_NOTIFICATIONS.
    attivaNotifiche()
    idle()
    val permReq = shadowOf(galleryCtrl.get()).lastRequestedPermission
    assertNotNull("richiesta POST_NOTIFICATIONS avviata", permReq)
    assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), permReq.requestedPermissions.toList())
    // Drena l'intent del prompt di sistema accodato da Robolectric su requestPermissions.
    assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", shadowOf(galleryCtrl.get()).nextStartedActivity?.action)

    // Rilievo 5: Indietro / grantResults vuoto sul primo prompt NON apre di colpo le Impostazioni.
    galleryCtrl.pause().stop()
    idle()
    assertFalse("non muore sul prompt POST_NOTIFICATIONS", galleryCtrl.get().isFinishing)
    galleryCtrl.restart().resume()
    consegnaPermesso(intArrayOf())
    assertNull("Indietro sul primo prompt non apre Impostazioni", shadowOf(galleryCtrl.get()).nextStartedActivity)
    assertTrue(galleryDialog.ha(NotificheFoto.AVVISO_NOTIFICHE))

    // 1° rifiuto esplicito su Android 13+ (rationale = true): non apre Impostazioni; al tocco successivo ritenta il prompt OS.
    attivaNotifiche()
    idle()
    assertEquals("dopo Indietro ritenta il prompt, non Impostazioni", "android.content.pm.action.REQUEST_PERMISSIONS", shadowOf(galleryCtrl.get()).nextStartedActivity?.action)
    shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
    consegnaPermesso(intArrayOf(PackageManager.PERMISSION_DENIED))
    assertNull("primo rifiuto con rationale non apre Impostazioni", shadowOf(galleryCtrl.get()).nextStartedActivity)

    // 2° rifiuto esplicito (o permesso gia' negato definitivamente prima del foglio: rationale = false):
    // non apre di colpo in callback, ma il tocco successivo apre SUBITO le Impostazioni (niente due tocchi morti).
    attivaNotifiche()
    idle()
    assertEquals("dopo rationale=true ritenta il prompt OS", "android.content.pm.action.REQUEST_PERMISSIONS", shadowOf(galleryCtrl.get()).nextStartedActivity?.action)
    shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, false)
    consegnaPermesso(intArrayOf(PackageManager.PERMISSION_DENIED))
    assertNull("rifiuto con rationale=false non apre di colpo in callback", shadowOf(galleryCtrl.get()).nextStartedActivity)
    attivaNotifiche()
    idle()
    val appSettingsIntent = shadowOf(galleryCtrl.get()).nextStartedActivity
    assertNotNull("tocco successivo dopo rationale=false apre subito Impostazioni app", appSettingsIntent)
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, appSettingsIntent.action)
    // Rilievo 1: andando nelle Impostazioni (onStop), AssistGateActivity NON si chiude e rientra in onResume().
    galleryCtrl.pause().stop()
    idle()
    assertFalse("non muore aprendo le Impostazioni notifiche", galleryCtrl.get().isFinishing)

    // Seconda revisione #2a: rotazione dietro le Impostazioni (savedInstanceState conserva inAttesaDiNotifiche e richiesti).
    val statoSalvato = Bundle()
    galleryCtrl.saveInstanceState(statoSalvato)
    val recreatedCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).setPackage(app.packageName), // intent gia' ripulito da forgetExtras()
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create(statoSalvato).start().stop()
    idle()
    assertFalse("ricreata in rotazione dietro le Impostazioni NON si chiude su onStop", recreatedCtrl.get().isFinishing)
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = false)
    recreatedCtrl.restart().resume().visible()
    val recreatedDialog = waitForLatestDialog(galleryDialog)
    assertTrue("dopo rotazione conserva il paragrafo foto", recreatedDialog.messaggio.contains("Ora useresti"))
    assertFalse("avviso nascosto al ritorno con notifiche attive", recreatedDialog.ha(NotificheFoto.AVVISO_NOTIFICHE))
    recreatedCtrl.pause().stop().destroy()

    // Seconda revisione #1 (permesso gia' negato definitivamente prima di aprire il foglio): 1 solo prompt silenzioso -> 2° tocco apre subito Impostazioni.
    notificheAccese(permesso = false, appAbilitata = true, canaleSpento = false)
    shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, false)
    val userFixedCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create().inPrimoPiano()
    val userFixedDialog = waitForLatestDialog(recreatedDialog)
    userFixedDialog.premi(NotificheFoto.AZIONE_NOTIFICHE)
    idle()
    assertEquals("1° tocco prova requestPermissions", "android.content.pm.action.REQUEST_PERMISSIONS", shadowOf(userFixedCtrl.get()).nextStartedActivity?.action)
    // Cortocircuito sincrono senza onResume: azzera comunque inAttesaDiNotifiche e marca negato definitivo.
    userFixedCtrl.get().onRequestPermissionsResult(
      AssistGateActivity.REQUEST_NOTIFICATIONS,
      arrayOf(Manifest.permission.POST_NOTIFICATIONS),
      intArrayOf(PackageManager.PERMISSION_DENIED),
    )
    idle()
    // 2° tocco apre subito le Impostazioni (non servono 3 tocchi).
    userFixedDialog.premi(NotificheFoto.AZIONE_NOTIFICHE)
    idle()
    assertEquals("2° tocco su USER_FIXED apre subito Impostazioni", Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(userFixedCtrl.get()).nextStartedActivity?.action)
    // Seconda revisione #2b: callback sincrona con grantResults vuoto azzera inAttesaDiNotifiche -> onStop chiude il foglio.
    userFixedCtrl.get().onRequestPermissionsResult(
      AssistGateActivity.REQUEST_NOTIFICATIONS,
      emptyArray(),
      intArrayOf(),
    )
    userFixedCtrl.pause().stop()
    idle()
    assertTrue("onRequestPermissionsResult azzera inAttesaDiNotifiche -> onStop chiude", userFixedCtrl.get().isFinishing)

    galleryCtrl.restart().resume()
    idle()

    // Con permesso concesso ma canale disattivato: banner resta visibile e apre impostazioni del canale.
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = true)
    galleryCtrl.pause().stop()
    idle()
    // Qui non aveva toccato «Attiva le notifiche»: onStop normale (Home/cambio app) CHIUDE il foglio con RESULT_CANCELED!
    assertTrue("onStop normale senza attesa notifiche chiude AssistGateActivity", galleryCtrl.get().isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(galleryCtrl.get()).resultCode)

    // Riapre per verificare canale spento -> Impostazioni canale -> onStop sopravvive -> onResume nasconde banner -> salva.
    val galleryCtrl2 = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create().inPrimoPiano()
    val galleryDialog2 = waitForLatestDialog(userFixedDialog)
    assertTrue("canale spento -> avviso visibile", galleryDialog2.ha(NotificheFoto.AVVISO_NOTIFICHE))
    galleryDialog2.premi(NotificheFoto.AZIONE_NOTIFICHE)
    idle()
    val settingsIntent = shadowOf(galleryCtrl2.get()).nextStartedActivity
    assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, settingsIntent.action)
    assertEquals(NotificheFoto.CANALE_CONFERME, settingsIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    galleryCtrl2.pause().stop()
    idle()
    assertFalse("sopravvive all'apertura delle Impostazioni del canale", galleryCtrl2.get().isFinishing)

    // Al ritorno (onResume) con notifiche e canale attivi: banner sparisce.
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = false)
    galleryCtrl2.restart().resume()
    idle()
    assertFalse("notifiche riattivate -> avviso nascosto al ritorno", galleryDialog2.ha(NotificheFoto.AVVISO_NOTIFICHE))

    // Confermare salva sia app sia image_edit.
    galleryDialog2.premi("Consenti")
    waitForFinishing(galleryCtrl2.get())
    val ans = AiAssistConsent.resultOf(shadowOf(galleryCtrl2.get()).resultCode, shadowOf(galleryCtrl2.get()).resultIntent)
    assertEquals(AiAssistConsentState.Allowed, ans?.app)
    assertEquals(AiAssistConsentState.Allowed, ans?.state(AiAssistError.NeedsImageEdit))

    // Consenso NON-foto con testVariant = true: titolo invariato (niente «PampAI di prova») e nessun banner notifiche.
    app.testVariant = true
    notificheAccese(permesso = false, appAbilitata = false)
    banco.consents.forget(NOTES)
    val notesCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(NOTES) }.create().inPrimoPiano()
    val notesDialog = waitForLatestDialog(galleryDialog2)
    assertEquals("consenso non-foto conserva il titolo normale", "Pampa Notes", notesDialog.titolo)
    assertFalse("nessun avviso notifiche sui consensi non-foto", notesDialog.ha(NotificheFoto.AVVISO_NOTIFICHE))
    notesDialog.premi("Non consentire")
    waitForFinishing(notesCtrl.get())

    // 2) Keyboard in variante release (testVariant = false) senza modello scelto: avvisi dettatura/chat intatti, nessun segnaposto, niente «PampAI di prova».
    notificheAccese(permesso = true, appAbilitata = true)
    app.testVariant = false
    app.photoSummary = { null }
    val kbCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(KEYBOARD) }.create().inPrimoPiano()
    val kbDialog = waitForLatestDialog(notesDialog)
    assertFalse("release: niente PampAI di prova nel titolo", kbDialog.titolo.contains("PampAI di prova"))
    val msgKb = kbDialog.messaggio
    assertTrue("avviso dettatura intatto: $msgKb", msgKb.contains("dettature"))
    assertTrue("avviso chat intatto: $msgKb", msgKb.contains("Chiedi ad Aria"))
    assertTrue(
      "paragrafo Keyboard senza modello e senza segnaposto: $msgKb",
      msgKb.contains("Non hai ancora scelto un modello per modificare le foto in PampAI. Le modifiche che chiedi partono anche se costano. Ti chiederemo conferma alla prima modifica con prezzo ignoto, per richieste ravvicinate, in secondo piano o con testo non fidato. La copia resta in PampAI al massimo un'ora."),
    )
    assertFalse("nessun segnaposto rimasto", "[" in msgKb || "]" in msgKb)
    kbDialog.premi("Non consentire")
    waitForFinishing(kbCtrl.get())
    assertEquals(AiAssistConsentState.Denied, banco.consents.appConsent(KEYBOARD))
  }

  // ── Prova 2: notificheSpentePrimaDelTocco ────────────────────────────────────────────────────────────────────

  @Test
  fun notificheSpentePrimaDelTocco() = runBlocking {
    // 1) Verifica completa dei tre stati Android (permesso API 33+, app disabilitata, canale IMPORTANCE_NONE).
    notificheAccese(permesso = false, appAbilitata = true, canaleSpento = false)
    assertFalse(AvvisiFoto.notificheAttive(app))
    notificheAccese(permesso = true, appAbilitata = false, canaleSpento = false)
    assertFalse(AvvisiFoto.notificheAttive(app))
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = true)
    assertFalse(AvvisiFoto.notificheAttive(app))
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = false)
    assertTrue(AvvisiFoto.notificheAttive(app))

    // 2) Senza percorso diretto P-113 (client vecchio): notifiche spente -> Gallery paid/unknown bloccata nello scope con MOTIVO_AVVISI; gratuita NO.
    notificheAccese(permesso = false)
    val senzaDiretto = BancoFoto(percorsoDiretto = false, attesaRipiegoMillis = 40L)
    val scopeBloccato = senzaDiretto.scopeFoto(GALLERY)!!
    assertEquals("false", scopeBloccato["ready"].toString())
    assertEquals("not_ready", (scopeBloccato["code"] as JsonPrimitive).content)
    assertEquals(NotificheFoto.AVVISO_NOTIFICHE, (scopeBloccato["reason"] as JsonPrimitive).content)
    assertEquals("true", senzaDiretto.scopeFoto(KEYBOARD)!!["ready"].toString())
    // Gratuita fidata mai bloccata dalle notifiche spente.
    senzaDiretto.costo = AiAssistImageEdit.CostFree
    senzaDiretto.prezzoUsd = 0.0
    assertEquals("true", senzaDiretto.scopeFoto(GALLERY)!!["ready"].toString())
    val (opGratis, respGratis) = senzaDiretto.avviaModifica(GALLERY)
    assertNull(respGratis["error"])
    senzaDiretto.attendi("modifica gratuita finita") { senzaDiretto.stato(opGratis)["done"] != null }
    assertEquals(1, senzaDiretto.editCalls.get())

    // 3) Con P-113 attiva (R39) e notifiche spente (canale spento):
    //    - Gallery in primo piano resta consentita via confirmUri diretto;
    //    - Gallery in secondo piano (background) chiude rapidamente con cancelled, spent=false senza restare appesa 120 s;
    //    - Keyboard (servizio senza Activity) che richiede conferma (untrusted) chiude rapidamente con cancelled, spent=false.
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = true)
    val banco = BancoFoto(percorsoDiretto = true, attesaRipiegoMillis = 40L)
    assertEquals("P-113 attiva: Gallery pronta anche con notifiche spente", "true", banco.scopeFoto(GALLERY)!!["ready"].toString())

    // 3a) Gallery in primo piano: apre ConfermaFotoActivity tramite P-113 e porta a termine la modifica.
    val (opFg, _) = banco.avviaModifica(GALLERY, origin = "foreground")
    banco.attendi("attesa Gallery fg") { banco.stato(opFg)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opFg) != null }
    // Anche passato il timer dei 40 ms non chiude e non pubblica notifiche: Gallery puo' aprire via P-113.
    idle(100)
    assertTrue("nessuna notifica pubblicata con canale spento", shadowOf(manager).allNotifications.isEmpty())
    assertNotNull("attesa Gallery fg ancora viva per P-113", banco.conferme.inAttesaPerLavoro(GALLERY, opFg))
    val uriFg = (banco.stato(opFg)["confirmUri"] as JsonPrimitive).content
    val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriFg)).setPackage(app.packageName), GALLERY)
    val dlg = waitForLatestDialog()
    dlg.premi(NotificheFoto.TASTO_MODIFICA)
    banco.attendi("Gallery fg completata") { banco.stato(opFg)["done"] != null }
    assertEquals(1, banco.editCalls.get())
    assertTrue(ctrl.get().isFinishing)

    // 3b) Gallery in secondo piano (background) con notifiche spente: chiude subito false senza invio ne' attesa 120 s.
    val (opBg, _) = banco.avviaModifica(GALLERY, origin = "background")
    banco.attendi("Gallery bg chiusa rapidamente") {
      idle(60)
      (banco.stato(opBg)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals("false", banco.stato(opBg)["spent"].toString())
    assertEquals(1, banco.editCalls.get())

    // 3c) Keyboard (servizio) che richiede conferma con notifiche spente: chiude subito false senza invio ne' attesa 120 s.
    val (opKb, _) = banco.avviaModifica(KEYBOARD, untrusted = true)
    banco.attendi("Keyboard chiusa rapidamente") {
      idle(60)
      (banco.stato(opKb, KEYBOARD)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals("false", banco.stato(opKb, KEYBOARD)["spent"].toString())
    assertEquals(1, banco.editCalls.get())
    assertTrue(shadowOf(manager).allNotifications.isEmpty())
  }

  // ── Prova 3: homeRiproponeLaNotifica ─────────────────────────────────────────────────────────────────────────

  @Test
  fun homeRiproponeLaNotifica() {
    val banco = BancoFoto(attesaRipiegoMillis = 400L)
    val (opId, _) = banco.avviaModifica(GALLERY)
    banco.attendi("domanda in attesa") { banco.conferme.inAttesaPerLavoro(GALLERY, opId) != null }
    val domanda = banco.conferme.inAttesaPerLavoro(GALLERY, opId)!!
    val uri = (banco.stato(opId)["confirmUri"] as JsonPrimitive).content

    // Apre via P-113: onResume ferma il timer da 400 ms -> nessuna notifica mentre la finestra e' visibile.
    val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), GALLERY)
    val dlg = waitForLatestDialog()
    idle(600)
    assertTrue("finestra visibile: nessuna notifica", shadowOf(manager).allNotifications.isEmpty())

    // Home / cambio app (onStop con !isChangingConfigurations): NON risponde false e ripropone la notifica privata.
    ctrl.pause().stop()
    idle()
    assertNotNull("Home non annulla l'attesa", banco.conferme.inAttesa(domanda.gettone))
    assertEquals("nessuna spesa su Home", 0, banco.editCalls.get())
    val posted = shadowOf(manager).allNotifications
    assertEquals("notifica riproposta su Home", 1, posted.size)
    val notifica = posted.single()
    assertEquals(NotificheFoto.CANALE_CONFERME, notifica.channelId)
    assertEquals(Notification.VISIBILITY_PRIVATE, notifica.visibility)
    assertEquals(AvvisiFoto.TITOLO_PRIVATO, notifica.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    assertTrue("autoCancel attivo sulla notifica", notifica.flags and Notification.FLAG_AUTO_CANCEL != 0)
    assertTrue("nessun tasto di conferma/pagamento nella notifica", notifica.actions.isNullOrEmpty())
    assertNotNull("versione pubblica per schermo bloccato", notifica.publicVersion)
    assertEquals(
      AvvisiFoto.TITOLO_PUBBLICO,
      notifica.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
    )
    assertNull("schermo bloccato: solo Apri PampAI", notifica.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
    // PendingIntent interno porta solo il gettone casuale, mai opId o istruzione.
    val openIntent = shadowOf(notifica.contentIntent).savedIntent
    assertEquals(ConfermaFotoInternaActivity::class.java.name, openIntent.component?.className)
    assertEquals(setOf(ConfermaFotoInternaActivity.EXTRA_GETTONE), openIntent.extras?.keySet())
    assertEquals(domanda.gettone, openIntent.getStringExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE))
    assertNotEquals(opId, domanda.gettone)
    val deleteIntent = shadowOf(notifica.deleteIntent).savedIntent
    assertEquals(AvvisiFotoScartoReceiver::class.java.name, deleteIntent.component?.className)
    assertEquals(setOf(AvvisiFotoScartoReceiver.EXTRA_GETTONE), deleteIntent.extras?.keySet())

    // Riapre dalla notifica: onResume toglie la notifica; uno scarto mentre la finestra e' aperta non chiude l'attesa.
    val internalCtrl = openInternal(openIntent)
    val dlgInt1 = waitForLatestDialog(dlg)
    assertTrue("aperta dalla notifica: notifica rimossa", shadowOf(manager).allNotifications.isEmpty())
    AvvisiFotoScartoReceiver().onReceive(app, deleteIntent)
    assertNotNull("scarto con finestra aperta non chiude l'attesa", banco.conferme.inAttesa(domanda.gettone))

    // Rilievo 2a: ordine reale Android `Act1.pause -> Act2.resume -> Act1.stop` sullo stesso gettone:
    // Act1 viene chiusa silenziosamente, Act2 resta proprietaria, Act1.stop NON ripubblica la notifica e scarto non annulla Act2.
    val idAct1 = internalCtrl.get().idIstanza
    internalCtrl.pause()
    val internalCtrl2 = openInternal(openIntent)
    val dlgInt2 = waitForLatestDialog(dlgInt1)
    assertTrue("Act1 chiusa silenziosamente", internalCtrl.get().isFinishing)
    assertFalse("Act2 resta visibile", internalCtrl2.get().isFinishing)
    assertTrue(dlgInt2.isShowing)
    internalCtrl.stop()
    // Anche un'invocazione diretta tardiva di finestraNascosta con l'istanza vecchia e' un no-op.
    banco.avvisi.finestraNascosta(domanda.gettone, idAct1)
    idle()
    assertTrue("nessuna notifica spuria dopo Act1.stop", shadowOf(manager).allNotifications.isEmpty())
    AvvisiFotoScartoReceiver().onReceive(app, deleteIntent)
    assertNotNull("scarto dopo Act1.stop non annulla Act2 visibile", banco.conferme.inAttesa(domanda.gettone))
    assertFalse("Act2 ancora aperta", internalCtrl2.get().isFinishing)

    // Home su Act2 -> ripropone la notifica; ora lo scarto (deleteIntent senza finestra aperta) chiude con false.
    internalCtrl2.pause().stop()
    idle()
    assertEquals(1, shadowOf(manager).allNotifications.size)
    // Un gettone sbagliato sul ricevitore non tocca l'attesa legittima.
    AvvisiFotoScartoReceiver().onReceive(app, AvvisiFotoScartoReceiver.intent(app, "gettone-falso"))
    assertNotNull(banco.conferme.inAttesa(domanda.gettone))
    // Scarto del gettone giusto senza finestra aperta -> chiude con false, spent=false.
    AvvisiFotoScartoReceiver().onReceive(app, deleteIntent)
    banco.attendi("chiusa dallo scarto") {
      (banco.stato(opId)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals("false", banco.stato(opId)["spent"].toString())
    assertEquals(0, banco.editCalls.get())
    assertTrue("notifica ritirata a chiusura", shadowOf(manager).allNotifications.isEmpty())

    // Rilievo 6: Home durante attesaLavoro (prima che chiedi inserisca DomandaFoto) chiude subito l'Activity e cancella l'attesa.
    val sbloccaAttesa = CompletableDeferred<Unit>()
    banco.bloccoPrimaDiChiedi = sbloccaAttesa
    val (opAttesa, _) = banco.avviaModifica(GALLERY)
    banco.attendi("uri pronto prima di chiedi") { banco.stato(opAttesa)["confirmUri"] != null }
    val uriAttesa = (banco.stato(opAttesa)["confirmUri"] as JsonPrimitive).content
    ShadowDialog.reset()
    val ctrlAttesa = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriAttesa)).setPackage(app.packageName), GALLERY)
    assertTrue("in attesaLavoro", banco.conferme.eReclamata(GALLERY, opAttesa))
    assertFalse(ctrlAttesa.get().isFinishing)
    ctrlAttesa.pause().stop()
    idle()
    assertTrue("Home durante attesaLavoro chiude subito", ctrlAttesa.get().isFinishing)
    assertFalse("finestra liberata su Home durante attesaLavoro", banco.conferme.eReclamata(GALLERY, opAttesa))
    sbloccaAttesa.complete(Unit)
    banco.attendi("domanda arrivata dopo Home in attesaLavoro") { banco.conferme.inAttesaPerLavoro(GALLERY, opAttesa) != null }
    idle(50)
    assertNull("nessun dialogo mostrato sull'Activity andata in background", rule.ultimaFinestra())
    banco.conferme.chiudiPerApp(GALLERY)
  }

  // ── Prova 4: dueFogliRotazioneEScadenza ──────────────────────────────────────────────────────────────────────

  @Test
  fun dueFogliRotazioneEScadenza() {
    // 1) Verifica anche la corsa R39: claimConfirmation arriva PRIMA che editor.confirm inserisca DomandaFoto!
    val sbloccaChiedi = CompletableDeferred<Unit>()
    val banco = BancoFoto(attesaRipiegoMillis = 400L, bloccoPrimaDiChiedi = sbloccaChiedi)
    val (opA, _) = banco.avviaModifica(GALLERY)
    banco.attendi("confirmUri pronto prima di chiedi") { banco.stato(opA)["confirmUri"] != null }
    assertNull("corsa R39: chiedi non ha ancora inserito la domanda", banco.conferme.inAttesaPerLavoro(GALLERY, opA))
    val uriA = (banco.stato(opA)["confirmUri"] as JsonPrimitive).content

    val ctrlA = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriA)).setPackage(app.packageName), GALLERY)
    assertNull("claimConfirmation consumato una volta sola", banco.stato(opA)["confirmUri"])
    assertNull("dialogo non ancora mostrato prima di chiedi", rule.ultimaFinestra())
    // Rotazione durante attesaLavoro: conserva (app, opId) senza liberare la finestra ne' richiamare claimConfirmation.
    ctrlA.gira(Configuration.ORIENTATION_LANDSCAPE)
    idle()
    assertFalse("sopravvive alla rotazione durante attesaLavoro", ctrlA.get().isFinishing)
    assertTrue("prenotazione finestra preservata in rotazione", banco.conferme.eReclamata(GALLERY, opA))
    // Ora entra chiedi -> ConfermaFotoActivity aggancia senza corsa e mostra il dialogo senza richiamare claimConfirmation.
    sbloccaChiedi.complete(Unit)
    val dlgA = waitForLatestDialog()
    val domandaA = banco.conferme.inAttesaPerLavoro(GALLERY, opA)!!
    assertTrue(dlgA.messaggio.contains("MyCloud Gallery vuole modificare una foto con Gemini gemini-3.1-flash-lite-image"))
    assertTrue(dlgA.messaggio.contains("Circa 0,04 USD a modifica"))
    assertTrue("tapjacking sulla radice", dlgA.radice.filterTouchesWhenObscured)

    // 2) Mentre A e' aperta arriva richiesta B (Keyboard untrusted): UNA finestra alla volta, B va subito in notifica!
    val avviiPrimaDiB = banco.internaAvviate.size
    val (opB, _) = banco.avviaModifica(KEYBOARD, untrusted = true)
    banco.attendi("domanda B arrivata e notificata") {
      banco.conferme.inAttesaPerLavoro(KEYBOARD, opB) != null && shadowOf(manager).allNotifications.size == 1
    }
    assertEquals("nessuna seconda finestra lanciata sopra A", avviiPrimaDiB, banco.internaAvviate.size)
    val domandaB = banco.conferme.inAttesaPerLavoro(KEYBOARD, opB)!!
    val notificaB = shadowOf(manager).allNotifications.single()
    val intentB = shadowOf(notificaB.contentIntent).savedIntent
    assertEquals(domandaB.gettone, intentB.getStringExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE))

    // 3) Rotazione con finestra A aperta: conserva la sessione e lo stesso idIstanza senza rispondere false.
    val idPrimaRotazione = ctrlA.get().idIstanza
    ctrlA.gira(Configuration.ORIENTATION_PORTRAIT)
    idle()
    assertEquals("idIstanza preservato in rotazione", idPrimaRotazione, ctrlA.get().idIstanza)
    assertFalse("A sopravvive alla rotazione", ctrlA.get().isFinishing)
    assertNotNull("rotazione non annulla A", banco.conferme.inAttesa(domandaA.gettone))
    assertEquals("solo notifica B presente (nessuna notifica per A)", 1, shadowOf(manager).allNotifications.size)
    val dlgARotated = rule.ultimaFinestra()!!
    assertTrue(dlgARotated.isShowing)

    // 4) Rilievo 2b: aprire B MENTRE A e' ancora aperta chiude silenziosamente A (senza rispondere false) e ripropone
    //    la notifica di A, mantenendo strettamente una finestra alla volta!
    val ctrlB = openInternal(intentB)
    val dlgB = waitForLatestDialog(dlgARotated)
    assertTrue("B visibile", dlgB.isShowing && !ctrlB.get().isFinishing)
    assertTrue("A chiusa silenziosamente all'apertura di B", ctrlA.get().isFinishing)
    assertFalse("dialogo A dismesso (mai due dialoghi sovrapposti)", dlgARotated.isShowing)
    assertNotNull("A non e' stata annullata", banco.conferme.inAttesa(domandaA.gettone))
    val notificaADopoB = shadowOf(manager).allNotifications.single()
    val intentADopoB = shadowOf(notificaADopoB.contentIntent).savedIntent
    assertEquals("notifica di A riproposta mentre B e' aperta", domandaA.gettone, intentADopoB.getStringExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE))

    // Chiude B (revoca/chiusura esterna): la finestra di B si chiude da sola e il vecchio gettone non apre piu'.
    banco.conferme.chiudiPerApp(KEYBOARD)
    waitForFinishing(ctrlB.get())
    assertFalse(dlgB.isShowing)
    ShadowDialog.reset()
    val ctrlBVecchio = openInternal(intentB)
    assertTrue(ctrlBVecchio.get().isFinishing)
    assertNull(rule.ultimaFinestra())

    // Riapre A dalla sua notifica e la conferma -> A completa!
    val ctrlARiaperta = openInternal(intentADopoB)
    val dlgARiaperta = waitForLatestDialog()
    assertTrue("notifica A tolta alla riapertura", shadowOf(manager).allNotifications.isEmpty())
    dlgARiaperta.premi(NotificheFoto.TASTO_MODIFICA)
    banco.attendi("A completata") { banco.stato(opA)["done"] != null }
    assertTrue(ctrlARiaperta.get().isFinishing)

    // 5) Scadenza da confirmMillis + Rilievo 4 (finestraVisibile su gettone gia' chiuso non blocca finestraAttiva).
    val orologio = OrologioComandato()
    val bancoScad = BancoFoto(limiti = AiAssistImageEditLimits(confirmMillis = 150L), attesaRipiegoMillis = 400L, fili = orologio)
    val (opScad, _) = bancoScad.avviaModifica(GALLERY)
    bancoScad.attendi("domanda a scadenza breve") {
      bancoScad.stato(opScad)["confirmUri"] != null && bancoScad.conferme.inAttesaPerLavoro(GALLERY, opScad) != null
    }
    val domandaScad = bancoScad.conferme.inAttesaPerLavoro(GALLERY, opScad)!!
    val uriScad = (bancoScad.stato(opScad)["confirmUri"] as JsonPrimitive).content
    val ctrlScad = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriScad)).setPackage(app.packageName), GALLERY)
    val dlgScad = waitForLatestDialog()
    assertTrue(dlgScad.isShowing)
    // Un attimo prima della scadenza la finestra resta; alla scadenza si chiude da sola e l'esito e' Timeout.
    orologio.avanza(149L)
    idle()
    assertTrue("aperta fino alla scadenza", dlgScad.isShowing && !ctrlScad.get().isFinishing)
    orologio.avanza(1L)
    waitForFinishing(ctrlScad.get())
    assertFalse(dlgScad.isShowing)
    bancoScad.attendi("tempo scaduto") {
      (bancoScad.stato(opScad)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Timeout)
    }
    // Rilievo 4: una chiamata finestraVisibile tardiva sul gettone gia' scaduto ritorna false e NON blocca la prossima finestra.
    assertFalse("gettone chiuso rifiutato da finestraVisibile", bancoScad.avvisi.finestraVisibile(domandaScad.gettone, 999_999L))
    val avviiPrimaDiC = bancoScad.internaAvviate.size
    val (opC, _) = bancoScad.avviaModifica(GALLERY)
    bancoScad.attendi("nuova finestra C avviata normalmente") { bancoScad.internaAvviate.size > avviiPrimaDiC }
    bancoScad.conferme.chiudiPerApp(GALLERY)

    // 6) Seconda revisione #3: ActA in attesaLavoro messa in PAUSA (!resumed, non onStop) da ActB trasparente NON impila un secondo dialogo.
    val sbloccaPausa = CompletableDeferred<Unit>()
    val bancoPausa = BancoFoto(attesaRipiegoMillis = 80L, bloccoPrimaDiChiedi = sbloccaPausa, bloccoApp = GALLERY)
    val (opPA, _) = bancoPausa.avviaModifica(GALLERY)
    bancoPausa.attendi("confirmUri PA pronto") { bancoPausa.stato(opPA)["confirmUri"] != null }
    val uriPA = (bancoPausa.stato(opPA)["confirmUri"] as JsonPrimitive).content
    val ctrlPA = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriPA)).setPackage(app.packageName), GALLERY)
    // Arriva B mentre PA e' in attesaLavoro: B si apre sopra PA, mettendo PA solo in onPause() (windowIsTranslucent).
    val (opPB, _) = bancoPausa.avviaModifica(KEYBOARD, untrusted = true)
    bancoPausa.attendi("domanda PB pronta") { bancoPausa.conferme.inAttesaPerLavoro(KEYBOARD, opPB) != null }
    val domandaPB = bancoPausa.conferme.inAttesaPerLavoro(KEYBOARD, opPB)!!
    ctrlPA.pause()
    val ctrlPB = openInternal(ConfermaFotoInternaActivity.intent(app, domandaPB.gettone))
    val dlgPB = waitForLatestDialog()
    assertTrue("dialogo PB visibile", dlgPB.isShowing)
    // Ora arriva domandaPA mentre ctrlPA e' ancora in pausa: NON deve mostrare un secondo dialogo impilato!
    sbloccaPausa.complete(Unit)
    bancoPausa.attendi("domanda PA arrivata") { bancoPausa.conferme.inAttesaPerLavoro(GALLERY, opPA) != null }
    val domandaPA = bancoPausa.conferme.inAttesaPerLavoro(GALLERY, opPA)!!
    idle(20)
    assertSame("nessun secondo dialogo impilato sopra PB", dlgPB.dialog, rule.ultimaFinestra()!!.dialog)
    assertFalse("reclamo finestra di PA liberato in pausa", bancoPausa.conferme.eReclamata(GALLERY, opPA))
    // Dopo il timer di ripiego (80 ms sul looper Robolectric) compare la notifica di PA, che resta confermabile senza aver impilato dialoghi.
    idle(120)
    assertTrue(
      "notifica di PA pubblicata",
      shadowOf(manager).allNotifications.any {
        shadowOf(it.contentIntent).savedIntent.getStringExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE) == domandaPA.gettone
      },
    )
    bancoPausa.conferme.chiudiPerApp(GALLERY)
    bancoPausa.conferme.chiudiPerApp(KEYBOARD)
    waitForFinishing(ctrlPB.get())

    // 7) Seconda revisione #4: rotazione interrotta prima di onResume conserva idIstanza, libera finestraAttiva e ripropone la notifica.
    val bancoRot = BancoFoto(attesaRipiegoMillis = 400L)
    val (opRot, _) = bancoRot.avviaModifica(GALLERY)
    bancoRot.attendi("domanda rotazione pronta") { bancoRot.conferme.inAttesaPerLavoro(GALLERY, opRot) != null }
    val domandaRot = bancoRot.conferme.inAttesaPerLavoro(GALLERY, opRot)!!
    val ctrlRot1 = openInternal(ConfermaFotoInternaActivity.intent(app, domandaRot.gettone))
    waitForLatestDialog()
    assertTrue("nessuna notifica mentre Rot1 e' visibile", shadowOf(manager).allNotifications.isEmpty())
    val trattenuta = ctrlRot1.get().onRetainCustomNonConfigurationInstance()!!
    val idRot1 = ctrlRot1.get().idIstanza
    // Simula la distruzione di Rot1 per cambio configurazione (staccaCallback lascia finestraAttiva su idRot1).
    bancoRot.avvisi.staccaCallback(idRot1)
    ConfermaRotazioneInterrottaActivity.sessione = trattenuta
    try {
      // Rot2 nasce con lo stesso idIstanza, ma va in onStop/onDestroy PRIMA di passare da onResume!
      val ctrlRot2 = Robolectric.buildActivity(ConfermaRotazioneInterrottaActivity::class.java)
        .create().start().stop().destroy()
      idle()
      assertEquals("Rot2 ha ereditato idRot1", idRot1, ctrlRot2.get().idIstanza)
    } finally {
      ConfermaRotazioneInterrottaActivity.sessione = null
    }
    assertEquals("notifica riproposta dopo rotazione interrotta prima di onResume", 1, shadowOf(manager).allNotifications.size)
    // E finestraAttiva e' stata liberata: una nuova richiesta apre subito la sua finestra interna.
    val avviiPrimaDiD = bancoRot.internaAvviate.size
    val (opRot2, _) = bancoRot.avviaModifica(KEYBOARD, untrusted = true)
    bancoRot.attendi("finestraAttiva libera dopo rotazione interrotta") {
      bancoRot.conferme.inAttesaPerLavoro(KEYBOARD, opRot2) != null && bancoRot.internaAvviate.size > avviiPrimaDiD
    }
    bancoRot.conferme.chiudiPerApp(GALLERY)
    bancoRot.conferme.chiudiPerApp(KEYBOARD)
  }

  // ── Prova 5: indirizzoVecchioRifiutato ───────────────────────────────────────────────────────────────────────

  @Test
  fun indirizzoVecchioRifiutato() = runBlocking {
    // Un solo BancoFoto / AiAssistImageEditHost: verifica l'URI scaduto sullo STESSO host che lo ha emesso.
    val orologio = OrologioComandato()
    val banco = BancoFoto(limiti = AiAssistImageEditLimits(confirmMillis = 1_500L), fili = orologio)
    // 1) Richiesta 1 che scade sullo stesso host: il suo confirmUri diventa vecchio/scaduto.
    val (opScaduta, _) = banco.avviaModifica(GALLERY)
    banco.attendi("richiesta 1 in attesa") { banco.stato(opScaduta)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opScaduta) != null }
    val uriScaduto = (banco.stato(opScaduta)["confirmUri"] as JsonPrimitive).content
    orologio.avanza(1_500L)
    banco.attendi("richiesta 1 scaduta") {
      (banco.stato(opScaduta)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Timeout)
    }

    // 2) Sullo STESSO banco/host nasce richiesta 2 legittima.
    val (opViva, _) = banco.avviaModifica(GALLERY)
    banco.attendi("richiesta 2 viva") { banco.stato(opViva)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opViva) != null }
    val uriVivo = (banco.stato(opViva)["confirmUri"] as JsonPrimitive).content
    val domandaViva = banco.conferme.inAttesaPerLavoro(GALLERY, opViva)!!

    // Aprire con URI scaduto dello stesso host, inesistente o malformato chiude subito, non mostra nulla e NON tocca la richiesta 2.
    val cattivi = listOf(
      uriScaduto,
      AiAssistImageEdit.newConfirmUri(),
      "pampai://image-edit/confirm/corto",
      "pampai://image-edit/confirm/${"a".repeat(22)}?extra=1",
      "https://example.invalid/confirm",
    )
    cattivi.forEach { bad ->
      ShadowDialog.reset()
      val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(bad)).setPackage(app.packageName), GALLERY)
      assertTrue("URI rifiutato: $bad", ctrl.get().isFinishing)
      assertTrue("nessun dialogo per $bad", nessunaFinestra(ctrl.get()))
    }
    // Anche openImageEditConfirmation del client R39 rifiuta l'URI scaduto/diverso sullo stesso host.
    val galleryAct = Robolectric.buildActivity(GalleryClientActivity::class.java).setup().get()
    val client = banco.clientPer(GALLERY)
    assertFalse(client.openImageEditConfirmation(galleryAct, AiAssistImageEditProgress(opViva, accepted = true, awaitingConfirmation = true, confirmUri = uriScaduto)))
    assertNull(galleryAct.openedIntent)

    // La richiesta 2 legittima e' ancora intatta col suo confirmUri!
    assertEquals(uriVivo, (banco.stato(opViva)["confirmUri"] as JsonPrimitive).content)
    assertNotNull(banco.conferme.inAttesa(domandaViva.gettone))
    assertEquals(0, banco.editCalls.get())
    banco.conferme.chiudiPerApp(GALLERY)
  }

  // ── Prova 6: indirizzoGiaUsatoRifiutato ──────────────────────────────────────────────────────────────────────

  @Test
  fun indirizzoGiaUsatoRifiutato() = runBlocking {
    val banco = BancoFoto()
    val (opId, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa attiva") { banco.stato(opId)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opId) != null }
    val uri = (banco.stato(opId)["confirmUri"] as JsonPrimitive).content
    val domanda = banco.conferme.inAttesaPerLavoro(GALLERY, opId)!!

    // Prima apertura via client reale R39 `openImageEditConfirmation`.
    val galleryAct = Robolectric.buildActivity(GalleryClientActivity::class.java).setup().get()
    val progress = AiAssistImageEditProgress(opId, accepted = true, awaitingConfirmation = true, confirmUri = uri)
    assertTrue(banco.clientPer(GALLERY).openImageEditConfirmation(galleryAct, progress, 19))
    val intentPrimo = requireNotNull(galleryAct.openedIntent)
    assertEquals(19, galleryAct.openedRequestCode)

    val ctrl1 = openExternal(intentPrimo, GALLERY)
    val dlg1 = waitForLatestDialog()
    assertTrue(dlg1.isShowing)
    assertNull("URI consumato atomicamente alla prima apertura", banco.stato(opId)["confirmUri"])

    // Seconda apertura con lo stesso identico URI (mentre il primo foglio e' ancora aperto): rifiutata senza disturbare!
    val ctrl2 = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), GALLERY)
    assertTrue("replay dello stesso URI chiuso subito", ctrl2.get().isFinishing)
    assertTrue("il primo foglio resta intatto", dlg1.isShowing && !ctrl1.get().isFinishing)
    assertNotNull("l'attesa legittima non viene consumata dal replay", banco.conferme.inAttesa(domanda.gettone))
    assertFalse("anche openImageEditConfirmation ora torna false", banco.clientPer(GALLERY).openImageEditConfirmation(galleryAct, progress))

    // Conferma dal primo foglio -> funziona normalmente.
    dlg1.premi(NotificheFoto.TASTO_MODIFICA)
    banco.attendi("completata") { banco.stato(opId)["done"] != null }
    assertEquals(1, banco.editCalls.get())

    // Replay dopo chiusura: ancora rifiutato.
    ShadowDialog.reset()
    val ctrl3 = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), GALLERY)
    assertTrue(ctrl3.get().isFinishing)
    assertNull(rule.ultimaFinestra())
  }

  // ── Prova 7: indirizzoDiAltraAppRifiutato ────────────────────────────────────────────────────────────────────

  @Test
  fun indirizzoDiAltraAppRifiutato() {
    val banco = BancoFoto()
    val (opId, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa Gallery") { banco.stato(opId)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opId) != null }
    val uri = (banco.stato(opId)["confirmUri"] as JsonPrimitive).content
    val domanda = banco.conferme.inAttesaPerLavoro(GALLERY, opId)!!

    // 1) Un'altra app in tabella con stessa firma (Keyboard, Notes), un'app fuori tabella, firma diversa, chiamante nullo.
    listOf(KEYBOARD, NOTES, OTHER_SIGNED, OTHER_SIGNER_APP, null).forEach { intruso ->
      ShadowDialog.reset()
      val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), intruso)
      assertTrue("intruso $intruso chiuso subito", ctrl.get().isFinishing)
      assertTrue("intruso $intruso non vede niente", nessunaFinestra(ctrl.get()))
    }

    // 2) Porta esportata NON accetta mai extra o gettoni interni (neanche da Gallery, ne' extra avvelenati).
    ShadowDialog.reset()
    val conGettoneInterno = Intent(Intent.ACTION_VIEW, Uri.parse(AiAssistImageEdit.newConfirmUri()))
      .setPackage(app.packageName)
      .putExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE, domanda.gettone)
    val ctrlExtra = openExternal(conGettoneInterno, GALLERY)
    assertTrue("gettone interno ignorato sulla porta esterna", ctrlExtra.get().isFinishing)
    assertNull(rule.ultimaFinestra())

    ShadowDialog.reset()
    val avvelenato = PoisonedViewIntent(uri).apply { setPackage(app.packageName) }
    val ctrlVeleno = openExternal(avvelenato, OTHER_SIGNER_APP)
    assertTrue(ctrlVeleno.get().isFinishing)
    assertEquals("chiamante verificato prima di qualsiasi extra", 0, avvelenato.extrasTouched)

    // 3) L'attesa e l'URI legittimi di Gallery NON sono stati disturbati ne' consumati!
    assertEquals("URI ancora disponibile per Gallery", uri, (banco.stato(opId)["confirmUri"] as JsonPrimitive).content)
    assertNotNull(banco.conferme.inAttesa(domanda.gettone))
    assertEquals(0, banco.editCalls.get())

    // Gallery legittima riesce ad aprire normalmente lo stesso URI.
    val ctrlOk = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), GALLERY)
    val dlg = waitForLatestDialog()
    assertTrue(dlg.isShowing)
    dlg.premi(NotificheFoto.TASTO_ANNULLA)
    banco.attendi("annullata da Gallery") {
      (banco.stato(opId)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertTrue(ctrlOk.get().isFinishing)
    assertEquals(0, banco.editCalls.get())
  }

  // ── Prova 8: aprireNonAutorizzaLaSpesa ───────────────────────────────────────────────────────────────────────

  @Test
  fun aprireNonAutorizzaLaSpesa() = runBlocking {
    val banco = BancoFoto()
    val (opId, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa attiva") { banco.stato(opId)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opId) != null }
    val uri = (banco.stato(opId)["confirmUri"] as JsonPrimitive).content
    val domanda = banco.conferme.inAttesaPerLavoro(GALLERY, opId)!!

    // 1) Aprire via P-113 (client reale), visualizzare, ruotare, premere Home e distruggere: ZERO invii, ZERO spesa!
    val galleryAct = Robolectric.buildActivity(GalleryClientActivity::class.java).setup().get()
    assertTrue(banco.clientPer(GALLERY).openImageEditConfirmation(galleryAct, AiAssistImageEditProgress(opId, accepted = true, awaitingConfirmation = true, confirmUri = uri)))
    val ctrlExt = openExternal(requireNotNull(galleryAct.openedIntent), GALLERY)
    val dlgExt = waitForLatestDialog()
    assertTrue("difesa tapjacking sulla radice", dlgExt.radice.filterTouchesWhenObscured)
    assertEquals("aprire P-113 non autorizza", 0, banco.editCalls.get())
    assertEquals("false", banco.stato(opId)["spent"].toString())

    // Rotazione + Home + distruzione: ancora zero invii.
    ctrlExt.gira(Configuration.ORIENTATION_LANDSCAPE)
    idle()
    ctrlExt.pause().stop().destroy()
    idle()
    assertEquals("rotazione/Home/destroy non autorizzano", 0, banco.editCalls.get())
    assertNotNull("l'attesa resta aperta in attesa di una scelta esplicita", banco.conferme.inAttesa(domanda.gettone))

    // 2) Aprire la porta interna dalla notifica: ancora ZERO invii, ZERO spesa!
    val notifica = shadowOf(manager).allNotifications.single()
    val ctrlInt = openInternal(shadowOf(notifica.contentIntent).savedIntent)
    val dlgInt = waitForLatestDialog()
    assertEquals("aprire la porta interna non autorizza", 0, banco.editCalls.get())
    assertEquals("false", banco.stato(opId)["spent"].toString())

    // 3) Solo il tocco esplicito su «Modifica» autorizza la spesa e fa partire l'unico invio!
    assertEquals(listOf(NotificheFoto.TASTO_ANNULLA, NotificheFoto.TASTO_MODIFICA), dlgInt.tasti)
    dlgInt.premi(NotificheFoto.TASTO_MODIFICA)
    banco.attendi("invio autorizzato dal tocco") { banco.stato(opId)["done"] != null }
    assertEquals(1, banco.editCalls.get())
    assertTrue(ctrlInt.get().isFinishing)

    // 4) «Annulla» chiude con cancelled, spent=false e 0 invii aggiuntivi.
    val (opAnnulla, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa per Annulla") { banco.stato(opAnnulla)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opAnnulla) != null }
    val uriAnnulla = (banco.stato(opAnnulla)["confirmUri"] as JsonPrimitive).content
    val ctrlAnnulla = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriAnnulla)).setPackage(app.packageName), GALLERY)
    val dlgAnnulla = waitForLatestDialog(dlgInt)
    dlgAnnulla.premi(NotificheFoto.TASTO_ANNULLA)
    banco.attendi("chiusa con Annulla") {
      (banco.stato(opAnnulla)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals("false", banco.stato(opAnnulla)["spent"].toString())
    assertEquals(1, banco.editCalls.get())
    assertTrue(ctrlAnnulla.get().isFinishing)

    // 5) Indietro (`onBackPressed` / `cancel()` sul dialogo) chiude con cancelled, spent=false e 0 invii aggiuntivi.
    val (opIndietro, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa per Indietro") { banco.stato(opIndietro)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opIndietro) != null }
    val uriIndietro = (banco.stato(opIndietro)["confirmUri"] as JsonPrimitive).content
    val ctrlIndietro = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriIndietro)).setPackage(app.packageName), GALLERY)
    val dlgIndietro = waitForLatestDialog(dlgAnnulla)
    dlgIndietro.indietro()
    banco.attendi("chiusa con Indietro") {
      (banco.stato(opIndietro)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals("false", banco.stato(opIndietro)["spent"].toString())
    assertEquals(1, banco.editCalls.get())
    assertTrue(ctrlIndietro.get().isFinishing)

    // 5b) Un tocco fuori o coperto non decide niente; due tocchi insieme valgono come il primo.
    val (opFuori, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa per il tocco fuori") { banco.stato(opFuori)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, opFuori) != null }
    val uriFuori = (banco.stato(opFuori)["confirmUri"] as JsonPrimitive).content
    val ctrlFuori = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uriFuori)).setPackage(app.packageName), GALLERY)
    val dlgFuori = waitForLatestDialog(dlgIndietro)
    dlgFuori.toccaFuori()
    listOf(NotificheFoto.TASTO_MODIFICA, NotificheFoto.TASTO_ANNULLA).forEach { dlgFuori.premiCoperto(it) }
    idle(200)
    assertTrue(ctrlFuori.get().window.decorView.filterTouchesWhenObscured)
    assertTrue("ancora aperta", dlgFuori.isShowing)
    assertNotNull(banco.conferme.inAttesaPerLavoro(GALLERY, opFuori))
    dlgFuori.premiInsieme(NotificheFoto.TASTO_ANNULLA, NotificheFoto.TASTO_MODIFICA)
    banco.attendi("vale il primo tocco") {
      (banco.stato(opFuori)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertEquals(1, banco.editCalls.get())

    // 6) Rilievo 3 end-to-end con AvvisiFoto reale: revoca durante mostra() non lascia alcuna notifica orfana dopo 400 ms.
    lateinit var confermeCorsa: ConfermeFoto
    val avvisiCorsa = AvvisiFoto(
      context = app,
      conferme = { confermeCorsa },
      scope = banco.avvisiScope,
      attesaRipiegoMillis = 40L,
      percorsoDiretto = true,
      apriInterna = { _, _ ->
        // Simula chiudiPerApp che scatta MENTRE AvvisiFoto.mostra() sta girando!
        confermeCorsa.chiudiPerApp(GALLERY)
        true
      },
    )
    confermeCorsa = ConfermeFoto(avvisiCorsa)
    val risCorsa = confermeCorsa.chiedi(GALLERY, "MyCloud Gallery", AiAssistImageEdit.newOpId(), "Gemini", "lite", 0.04, false)
    assertFalse("chiusa dalla revoca durante mostra", risCorsa)
    idle(200)
    assertTrue("nessuna notifica orfana dopo revoca in corsa con mostra()", shadowOf(manager).allNotifications.isEmpty())
  }

  /** «Consenti» e «Attiva le notifiche» quasi insieme: si e' gia' risposto, e sopra l'app che chiede non si apre altro. */
  @Test @Config(qualifiers = "it-rIT")
  fun notificheDopoLaRispostaNonSiAprono() {
    val banco = BancoFoto()
    banco.consents.forget(GALLERY)
    notificheAccese(permesso = false, appAbilitata = true)
    val foglio = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create().inPrimoPiano().get()
    waitForLatestDialog().premiInsieme("Consenti", NotificheFoto.AZIONE_NOTIFICHE)
    waitForFinishing(foglio)
    assertNull("nessuna richiesta di permesso", shadowOf(foglio).lastRequestedPermission)
    assertNull(shadowOf(foglio).nextStartedActivity)
    assertEquals(AiAssistConsentState.Allowed, banco.consents.appConsent(GALLERY))
  }

  /** Indietro mentre si legge il tema e' un «no»; se l'app muore a meta', la finestra ricreata non mostra e non spende niente. */
  @Test
  fun indietroPrimaDelTemaEProcessoMorto() {
    val banco = BancoFoto()
    app.themeNeverArrives = true
    val (op, _) = banco.avviaModifica(GALLERY)
    banco.attendi("attesa") { banco.stato(op)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, op) != null }
    fun intent(id: String) = Intent(Intent.ACTION_VIEW, Uri.parse((banco.stato(id)["confirmUri"] as JsonPrimitive).content)).setPackage(app.packageName)
    val activity = openExternal(intent(op), GALLERY).get()
    assertNull("aspetta il tema", ShadowDialog.getLatestDialog())
    activity.onBackPressedDispatcher.onBackPressed()
    banco.attendi("Indietro e' un no") {
      (banco.stato(op)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Cancelled)
    }
    assertTrue(activity.isFinishing)

    app.themeNeverArrives = false
    val (seconda, _) = banco.avviaModifica(GALLERY)
    banco.attendi("seconda attesa") { banco.stato(seconda)["confirmUri"] != null && banco.conferme.inAttesaPerLavoro(GALLERY, seconda) != null }
    val prima = openExternal(intent(seconda), GALLERY)
    waitForLatestDialog()
    val stato = Bundle()
    prima.saveInstanceState(stato)
    ShadowDialog.reset()
    app.photoConferme = ConfermeFoto(banco.avvisi)
    val rinata = Robolectric.buildActivity(ConfermaFotoActivity::class.java, prima.get().intent).also { shadowOf(it.get()).setCallingPackage(GALLERY) }
      .create(stato).inPrimoPiano().get()
    assertTrue(rinata.isFinishing)
    assertNull(ShadowDialog.getLatestDialog())
    assertEquals(0, banco.editCalls.get())
  }

  /** Verifica che `AssistConfirmModule` leghi la stessa istanza `AvvisiFoto` come `PresentatoreFoto` senza toccare Room a freddo. */
  @Test
  fun moduloConfermeCondivideAvvisiFotoSingleton() {
    var hostingCreato = false
    val avvisi = dev.pampa.pampai.di.AssistConfirmModule.avvisiFoto(
      context = app,
      hosting = dagger.Lazy {
        hostingCreato = true
        error("non deve aprire PampaiAssistHosting in costruzione")
      },
    )
    val presentatore = dev.pampa.pampai.di.AssistConfirmModule.presentatoreFoto(avvisi)
    assertTrue("PresentatoreFoto deve essere la stessa istanza AvvisiFoto", presentatore === avvisi)
    assertFalse("costruire AvvisiFoto non deve toccare PampaiAssistHosting ne' Room", hostingCreato)
  }

  /** Sottoclasse di prova per simulare una rotazione interrotta prima di `onResume` conservando `SessioneTrattenuta`. */
  class ConfermaRotazioneInterrottaActivity : ConfermaFotoBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
      super.onCreate(savedInstanceState)
      val source = applicationContext as? AssistHostSource ?: return finish()
      val s = sessione as? SessioneTrattenuta ?: return finish()
      if (!ripristina(source, s)) finish()
    }

    companion object {
      @Volatile var sessione: Any? = null
    }
  }

  private companion object {
    const val GALLERY = "dev.pampa.mycloudgallery"
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
    const val NOTES = "dev.pampa.pampanotes"
    const val OTHER_SIGNED = "dev.prova.fuori.tabella"
    const val OTHER_SIGNER_APP = "dev.pampa.altra.firma"
  }
}
