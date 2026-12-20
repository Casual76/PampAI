package dev.pampa.pampai.assist

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowContentResolver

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
    ShadowAlertDialog.reset()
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

  private inner class BancoFoto(
    percorsoDiretto: Boolean = true,
    attesaRipiegoMillis: Long = 400L,
    var costo: String = AiAssistImageEdit.CostPaid,
    var prezzoUsd: Double? = 0.04,
    var limiti: AiAssistImageEditLimits = AiAssistImageEditLimits(),
    var bloccoPrimaDiChiedi: CompletableDeferred<Unit>? = null,
    apriInterna: ((android.content.Context, Intent) -> Boolean)? = null,
  ) {
    val internaAvviate = CopyOnWriteArrayList<Intent>()
    val editCalls = AtomicInteger()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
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
        bloccoPrimaDiChiedi?.await()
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
    return controller.create().start().resume()
  }

  private fun openInternal(intent: Intent): ActivityController<ConfermaFotoInternaActivity> =
    Robolectric.buildActivity(ConfermaFotoInternaActivity::class.java, intent).create().start().resume()

  private fun findTextViews(root: View?): List<TextView> {
    if (root == null) return emptyList()
    val out = mutableListOf<TextView>()
    if (root is TextView) out += root
    if (root is ViewGroup) {
      for (i in 0 until root.childCount) out += findTextViews(root.getChildAt(i))
    }
    return out
  }

  private fun waitForLatestDialog(previous: AlertDialog? = null): AlertDialog {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (System.nanoTime() < deadline) {
      idle()
      val d = ShadowAlertDialog.getLatestAlertDialog() as? AlertDialog
      if (d != null && d !== previous && d.isShowing) return d
      Thread.sleep(5)
    }
    return ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
  }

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
    ).also { shadowOf(it.get()).setCallingPackage(GALLERY) }.create().start().resume()
    val galleryDialog = waitForLatestDialog()
    assertTrue("scelta letta fuori dal filo principale", lettoFuoriMain.get())
    val titoloProva = shadowOf(galleryDialog).title.toString()
    assertTrue("A6: titolo identifica PampAI di prova ($titoloProva)", titoloProva.contains("PampAI di prova"))
    val msgGallery = shadowOf(galleryDialog).message.toString()
    assertTrue("step.question intera", msgGallery.contains("MyCloud Gallery vuole usare Aria") && msgGallery.contains("Consenti?"))
    assertTrue(
      "paragrafo Gallery esatto: $msgGallery",
      msgGallery.contains("Ora useresti Gemini gemini-3.1-flash-lite-image, circa 0,04 USD a modifica. Ti chiederemo conferma per ogni modifica a pagamento. La copia resta in PampAI al massimo un'ora."),
    )
    assertTrue("tapjacking sul tasto positivo", galleryDialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured)
    assertTrue("tapjacking sulla radice", galleryDialog.window!!.decorView.filterTouchesWhenObscured)

    // Banner notifiche spente visibile con testo e tasto «Attiva le notifiche».
    val banner = shadowOf(galleryDialog).view
    assertNotNull(banner)
    assertEquals(View.VISIBLE, banner.visibility)
    val testiBanner = findTextViews(banner).map { it.text.toString() }
    assertTrue(testiBanner.toString(), NotificheFoto.AVVISO_NOTIFICHE in testiBanner)
    val tastoNotifiche = findTextViews(banner).filterIsInstance<Button>().single { it.text.toString() == NotificheFoto.AZIONE_NOTIFICHE }
    assertTrue(tastoNotifiche.filterTouchesWhenObscured)
    // Toccare «Attiva le notifiche» con permesso mancante su API 35 chiede POST_NOTIFICATIONS.
    tastoNotifiche.performClick()
    idle()
    val permReq = shadowOf(galleryCtrl.get()).lastRequestedPermission
    assertNotNull("richiesta POST_NOTIFICATIONS avviata", permReq)
    assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), permReq.requestedPermissions.toList())

    // Con permesso concesso ma canale disattivato: banner resta visibile e apre impostazioni del canale.
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = true)
    galleryCtrl.pause().resume()
    idle()
    assertEquals("canale spento -> banner ancora visibile", View.VISIBLE, banner.visibility)
    tastoNotifiche.performClick()
    idle()
    val settingsIntent = shadowOf(galleryCtrl.get()).nextStartedActivity
    assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, settingsIntent.action)
    assertEquals(NotificheFoto.CANALE_CONFERME, settingsIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID))

    // Al ritorno (onResume) con notifiche e canale attivi: banner sparisce.
    notificheAccese(permesso = true, appAbilitata = true, canaleSpento = false)
    galleryCtrl.pause().resume()
    idle()
    assertEquals("notifiche riattivate -> banner nascosto al ritorno", View.GONE, banner.visibility)

    // Confermare salva sia app sia image_edit.
    galleryDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    waitForFinishing(galleryCtrl.get())
    val ans = AiAssistConsent.resultOf(shadowOf(galleryCtrl.get()).resultCode, shadowOf(galleryCtrl.get()).resultIntent)
    assertEquals(AiAssistConsentState.Allowed, ans?.app)
    assertEquals(AiAssistConsentState.Allowed, ans?.state(AiAssistError.NeedsImageEdit))

    // 2) Keyboard in variante release (testVariant = false) senza modello scelto: avvisi dettatura/chat intatti, nessun segnaposto, niente «PampAI di prova».
    app.testVariant = false
    app.photoSummary = { null }
    val kbCtrl = Robolectric.buildActivity(
      AssistGateActivity::class.java,
      Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf(AiAssistError.NeedsImageEdit)).setPackage(app.packageName),
    ).also { shadowOf(it.get()).setCallingPackage(KEYBOARD) }.create().start().resume()
    val kbDialog = waitForLatestDialog(galleryDialog)
    assertFalse("release: niente PampAI di prova nel titolo", shadowOf(kbDialog).title.toString().contains("PampAI di prova"))
    val msgKb = shadowOf(kbDialog).message.toString()
    assertTrue("avviso dettatura intatto: $msgKb", msgKb.contains("dettature"))
    assertTrue("avviso chat intatto: $msgKb", msgKb.contains("Chiedi ad Aria"))
    assertTrue(
      "paragrafo Keyboard senza modello e senza segnaposto: $msgKb",
      msgKb.contains("Non hai ancora scelto un modello per modificare le foto in PampAI. Le modifiche che chiedi partono anche se costano. Ti chiederemo conferma alla prima modifica con prezzo ignoto, per richieste ravvicinate, in secondo piano o con testo non fidato. La copia resta in PampAI al massimo un'ora."),
    )
    assertFalse("nessun segnaposto rimasto", "[" in msgKb || "]" in msgKb)
    kbDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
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
    dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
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
    assertFalse("tocco fuori non annulla", shadowOf(dlg).isCancelableOnTouchOutside)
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
    waitForLatestDialog(dlg)
    assertTrue("aperta dalla notifica: notifica rimossa", shadowOf(manager).allNotifications.isEmpty())
    AvvisiFotoScartoReceiver().onReceive(app, deleteIntent)
    assertNotNull("scarto con finestra aperta non chiude l'attesa", banco.conferme.inAttesa(domanda.gettone))

    // Home di nuovo -> ripropone la notifica; ora lo scarto (deleteIntent senza finestra aperta) chiude con false.
    internalCtrl.pause().stop()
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
    assertNull("dialogo non ancora mostrato prima di chiedi", ShadowAlertDialog.getLatestAlertDialog())
    // Ora entra chiedi -> ConfermaFotoActivity aggancia senza corsa e mostra il dialogo senza richiamare claimConfirmation.
    sbloccaChiedi.complete(Unit)
    val dlgA = waitForLatestDialog()
    val domandaA = banco.conferme.inAttesaPerLavoro(GALLERY, opA)!!
    assertTrue(shadowOf(dlgA).message.toString().contains("MyCloud Gallery vuole modificare una foto con Gemini gemini-3.1-flash-lite-image"))
    assertTrue(shadowOf(dlgA).message.toString().contains("Circa 0,04 USD a modifica"))
    assertTrue("tapjacking sul tasto Modifica", dlgA.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured)
    assertTrue("tapjacking sulla radice", dlgA.window!!.decorView.filterTouchesWhenObscured)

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

    // 3) Rotazione con finestra A aperta: conserva la sessione senza rispondere false, senza notifica per A e senza claimConfirmation.
    val landscape = Configuration(ctrlA.get().resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE }
    ctrlA.configurationChange(landscape)
    idle()
    assertFalse("A sopravvive alla rotazione", ctrlA.get().isFinishing)
    assertNotNull("rotazione non annulla A", banco.conferme.inAttesa(domandaA.gettone))
    assertEquals("solo notifica B presente (nessuna notifica per A)", 1, shadowOf(manager).allNotifications.size)
    val dlgARotated = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
    assertTrue(dlgARotated.isShowing)

    // Utente conferma A -> A completa e chiude; B resta raggiungibile dalla sua notifica.
    dlgARotated.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    banco.attendi("A completata") { banco.stato(opA)["done"] != null }
    assertTrue(ctrlA.get().isFinishing)
    assertNotNull("B ancora raggiungibile dopo chiusura di A", banco.conferme.inAttesa(domandaB.gettone))

    // 4) Apre B dalla sua notifica, poi B scade/si chiude -> la finestra di B si chiude da sola e il vecchio gettone non apre piu'.
    val ctrlB = openInternal(intentB)
    val dlgB = waitForLatestDialog(dlgARotated)
    assertTrue(shadowOf(dlgB).message.toString().contains("Fluid Keyboard vuole modificare una foto con Gemini"))
    assertTrue("notifica B tolta all'apertura", shadowOf(manager).allNotifications.isEmpty())

    // Simula scadenza/chiusura esterna di B (come dopo i 120 s o revoca): il dialogo di B si chiude da solo.
    banco.conferme.chiudiPerApp(KEYBOARD)
    waitForFinishing(ctrlB.get())
    assertFalse(dlgB.isShowing)
    // Riprovare ad aprire il vecchio intent di B chiude subito senza mostrare niente.
    ShadowAlertDialog.reset()
    val ctrlBVecchio = openInternal(intentB)
    assertTrue(ctrlBVecchio.get().isFinishing)
    assertNull(ShadowAlertDialog.getLatestAlertDialog())
  }

  // ── Prova 5: indirizzoVecchioRifiutato ───────────────────────────────────────────────────────────────────────

  @Test
  fun indirizzoVecchioRifiutato() = runBlocking {
    val banco = BancoFoto(limiti = AiAssistImageEditLimits(confirmMillis = 150L))
    // 1) Richiesta 1 che scade: il suo confirmUri diventa vecchio/scaduto.
    val (opScaduta, _) = banco.avviaModifica(GALLERY)
    banco.attendi("uri richiesta 1") { banco.stato(opScaduta)["confirmUri"] != null }
    val uriScaduto = (banco.stato(opScaduta)["confirmUri"] as JsonPrimitive).content
    banco.attendi("richiesta 1 scaduta") {
      (banco.stato(opScaduta)["failure"] as? JsonObject)?.get("error") == JsonPrimitive(AiAssistError.Timeout)
    }

    // 2) Nel frattempo nasce richiesta 2 legittima.
    val banco2 = BancoFoto()
    val (opViva, _) = banco2.avviaModifica(GALLERY)
    banco2.attendi("richiesta 2 viva") { banco2.stato(opViva)["confirmUri"] != null && banco2.conferme.inAttesaPerLavoro(GALLERY, opViva) != null }
    val uriVivo = (banco2.stato(opViva)["confirmUri"] as JsonPrimitive).content
    val domandaViva = banco2.conferme.inAttesaPerLavoro(GALLERY, opViva)!!

    // Aprire con URI scaduto, inesistente o malformato chiude subito, non mostra nulla e NON tocca la richiesta 2.
    val cattivi = listOf(
      uriScaduto,
      AiAssistImageEdit.newConfirmUri(),
      "pampai://image-edit/confirm/corto",
      "pampai://image-edit/confirm/${"a".repeat(22)}?extra=1",
      "https://example.invalid/confirm",
    )
    cattivi.forEach { bad ->
      ShadowAlertDialog.reset()
      val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(bad)).setPackage(app.packageName), GALLERY)
      assertTrue("URI rifiutato: $bad", ctrl.get().isFinishing)
      assertNull("nessun dialogo per $bad", ShadowAlertDialog.getLatestAlertDialog())
    }
    // Anche openImageEditConfirmation del client R39 rifiuta l'URI scaduto/diverso.
    val galleryAct = Robolectric.buildActivity(GalleryClientActivity::class.java).setup().get()
    val client = banco2.clientPer(GALLERY)
    assertFalse(client.openImageEditConfirmation(galleryAct, AiAssistImageEditProgress(opViva, accepted = true, awaitingConfirmation = true, confirmUri = uriScaduto)))
    assertNull(galleryAct.openedIntent)

    // La richiesta 2 legittima e' ancora intatta col suo confirmUri!
    assertEquals(uriVivo, (banco2.stato(opViva)["confirmUri"] as JsonPrimitive).content)
    assertNotNull(banco2.conferme.inAttesa(domandaViva.gettone))
    assertEquals(0, banco2.editCalls.get())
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
    dlg1.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    banco.attendi("completata") { banco.stato(opId)["done"] != null }
    assertEquals(1, banco.editCalls.get())

    // Replay dopo chiusura: ancora rifiutato.
    ShadowAlertDialog.reset()
    val ctrl3 = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), GALLERY)
    assertTrue(ctrl3.get().isFinishing)
    assertNull(ShadowAlertDialog.getLatestAlertDialog())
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
      ShadowAlertDialog.reset()
      val ctrl = openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app.packageName), intruso)
      assertTrue("intruso $intruso chiuso subito", ctrl.get().isFinishing)
      assertNull("intruso $intruso non vede niente", ShadowAlertDialog.getLatestAlertDialog())
    }

    // 2) Porta esportata NON accetta mai extra o gettoni interni (neanche da Gallery, ne' extra avvelenati).
    ShadowAlertDialog.reset()
    val conGettoneInterno = Intent(Intent.ACTION_VIEW, Uri.parse(AiAssistImageEdit.newConfirmUri()))
      .setPackage(app.packageName)
      .putExtra(ConfermaFotoInternaActivity.EXTRA_GETTONE, domanda.gettone)
    val ctrlExtra = openExternal(conGettoneInterno, GALLERY)
    assertTrue("gettone interno ignorato sulla porta esterna", ctrlExtra.get().isFinishing)
    assertNull(ShadowAlertDialog.getLatestAlertDialog())

    ShadowAlertDialog.reset()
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
    dlg.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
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
    assertTrue("difesa tapjacking sul pulsante di conferma", dlgExt.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured)
    assertTrue("difesa tapjacking sulla radice", dlgExt.window!!.decorView.filterTouchesWhenObscured)
    assertEquals("aprire P-113 non autorizza", 0, banco.editCalls.get())
    assertEquals("false", banco.stato(opId)["spent"].toString())

    // Rotazione + Home + distruzione: ancora zero invii.
    ctrlExt.configurationChange(Configuration(ctrlExt.get().resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE })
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
    assertEquals(NotificheFoto.TASTO_MODIFICA, dlgInt.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
    assertEquals(NotificheFoto.TASTO_ANNULLA, dlgInt.getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
    dlgInt.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    banco.attendi("invio autorizzato dal tocco") { banco.stato(opId)["done"] != null }
    assertEquals(1, banco.editCalls.get())
    assertTrue(ctrlInt.get().isFinishing)
  }

  private companion object {
    const val GALLERY = "dev.pampa.mycloudgallery"
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
    const val NOTES = "dev.pampa.pampanotes"
    const val OTHER_SIGNED = "dev.prova.fuori.tabella"
    const val OTHER_SIGNER_APP = "dev.pampa.altra.firma"
  }
}
