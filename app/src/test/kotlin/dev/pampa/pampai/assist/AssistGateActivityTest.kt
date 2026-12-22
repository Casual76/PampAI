package dev.pampa.pampai.assist

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentAnswer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistTranscribeJobs
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicBoolean
import dev.pampa.pampai.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * F12.pampai.4a1 · L'Activity di passaggio: chi chiama lo dice il sistema (`callingPackage`), mai l'intent. Un chiamante
 * assente o fuori tabella riceve `RESULT_CANCELED`; il consenso gia' deciso torna subito all'app; il collegamento a una
 * chat porta a PampAI senza mai dire se una chat d'altri esiste.
 *
 * Nel `PackageManager` di Robolectric la firma e' quella dichiarata dalla prova: PampAI e l'app della tabella si
 * installano qui con la stessa firma finta. La firma diversa vera, fra due processi, si prova solo su un dispositivo
 * (rapporto F4a1, «non verificato»).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class AssistGateActivityTest {

  @get:Rule val rule = createEmptyComposeRule()
  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val context: Context get() = app
  private val notes = "dev.pampa.pampanotes"
  private val table = "dev.pampa.fluidweather"

  /** PampAI e le app della tabella con la stessa firma finta (dati di prova, non un certificato vero). */
  @Before fun sameSigner() {
    val signer = arrayOf(Signature("0a1b2c3d4e5f"))
    val pm = shadowOf(context.packageManager)
    pm.getInternalMutablePackageInfo(context.packageName).signatures = signer
    listOf(table, CV, MAIL, notes).forEach { pkg ->
      pm.installPackage(PackageInfo().apply {
        packageName = pkg
        signatures = signer
        applicationInfo = ApplicationInfo().apply { packageName = pkg }
      })
    }
  }

  private fun controller(intent: Intent, caller: String?): ActivityController<AssistGateActivity> {
    val controller = Robolectric.buildActivity(AssistGateActivity::class.java, intent.setPackage(context.packageName))
    if (caller != null) shadowOf(controller.get()).setCallingPackage(caller)
    return controller
  }

  private fun launch(intent: Intent, caller: String?): Activity = controller(intent, caller).create().inPrimoPiano().get()

  private fun consentForNotes(known: Boolean, approve: Boolean) {
    val registry = AiAssistResultRegistry("${context.packageName}.ai.result", context.cacheDir.resolve("results"), uidOf = { 71 })
    val tx = AiAssistTranscriptionHost(InMemoryAiAssistTranscribeJobs(), mockk(relaxed = true),
      mockk(relaxed = true), mockk(relaxed = true), clock = System::currentTimeMillis)
    val store = SharedPreferencesAiAssistConsentStore(context, "consenso-notes")
    val host = AiAssistHost(app.executor, store, texts = app.host.texts, results = registry, parts = listOf(tx))
    app.gateHost = host
    if (known) host.setAppConsent(notes, AiAssistConsentState.Allowed)
    fun request() = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf("transcribe")), notes)
    val activity = request()
    assertFalse(activity.isFinishing)
    dialog().premi(if (approve) YES else NO)
    waitForSave(activity)
    val expected = if (approve) AiAssistConsentState.Allowed else AiAssistConsentState.Denied
    assertEquals(expected, answerOf(activity)?.state("transcribe"))
    assertEquals(expected, SharedPreferencesAiAssistConsentStore(context, "consenso-notes").needConsent(notes, "transcribe"))
    assertEquals(expected, answerOf(request())?.state("transcribe"))
  }

  /**
   * Il registro vero dietro un involucro: senza la revisione della trascrizione l'engine aspetta gli archivi prima di
   * salvare un sì (`NotReady`). [beforeNeed] scatta una volta, quando il foglio ha gia' letto il sì dell'app.
   */
  private class WrappedStore(private val real: AiAssistConsentStore) : AiAssistConsentStore by real {
    @Volatile var beforeNeed: (() -> Unit)? = null
    val needWrites = java.util.concurrent.CopyOnWriteArrayList<AiAssistConsentState>()

    override fun supportsNeed(need: String): Boolean {
      beforeNeed?.let { hook -> beforeNeed = null; hook() }
      return real.supportsNeed(need)
    }

    override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
      needWrites += consent
      real.setNeedConsent(packageName, need, consent)
    }
  }

  private fun notesHost(
    ready: AtomicBoolean,
    wrap: (AiAssistConsentStore) -> AiAssistConsentStore = { it },
  ): AiAssistConsentStore {
    val registry = AiAssistResultRegistry("${context.packageName}.ai.result", context.cacheDir.resolve("results"), uidOf = { 71 })
    val tx = AiAssistTranscriptionHost(InMemoryAiAssistTranscribeJobs(), mockk(relaxed = true),
      mockk(relaxed = true), mockk(relaxed = true), clock = System::currentTimeMillis).deferUntil { ready.get() }
    val store = wrap(SharedPreferencesAiAssistConsentStore(context, "consenso-notes"))
    app.gateHost = AiAssistHost(app.executor, store, texts = app.host.texts, results = registry, parts = listOf(tx))
    return store
  }

  private fun waitForDialogAfter(previous: FinestraVista): FinestraVista {
    val deadline = System.nanoTime() + 5_000_000_000L
    while (dialog().dialog === previous.dialog && System.nanoTime() < deadline) {
      idle()
      Thread.sleep(5)
    }
    assertTrue("e' comparso un altro avviso", dialog().dialog !== previous.dialog)
    return dialog()
  }

  /** R39 · Gli archivi sono ancora in apertura: il foglio non si chiude come fatto, e la stessa risposta si ripete. */
  @Test fun unsavedYesKeepsSheetAndRetries() {
    val ready = AtomicBoolean(false)
    val store = notesHost(ready, ::WrappedStore)
    val activity = requestTranscription()
    val sheet = dialog()
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertFalse(activity.isFinishing)
    assertTrue(warning.messaggio.contains("non è stata salvata"))
    assertTrue(warning.radice.filterTouchesWhenObscured)
    assertEquals("chi chiede resta scritto", "Pampa Notes", warning.titolo)
    assertEquals(AiAssistConsentState.NotAsked, store.appConsent(notes))
    ready.set(true)
    warning.premi("Riprova")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Allowed, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.Allowed, store.needConsent(notes, "transcribe"))
  }

  @Test fun unsavedYesClosedTellsTheTruth() {
    val store = notesHost(AtomicBoolean(false), ::WrappedStore)
    val activity = requestTranscription()
    val sheet = dialog()
    sheet.premi(YES)
    waitForDialogAfter(sheet).premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.NotAsked, store.appConsent(notes))
  }

  @Test fun choiceMadeElsewhereWinsAndIsSaid() {
    val store = notesHost(AtomicBoolean(true))
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    host.setNeedConsent(notes, "transcribe", AiAssistConsentState.Denied)
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertTrue(warning.messaggio.contains("Nel frattempo"))
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.Denied, store.needConsent(notes, "transcribe"))
  }

  /** Un sì superato da un blocco si dice, senza «Riprova»: riprovare non toglierebbe il blocco. */
  @Test fun yesLostToABlockIsSaid() {
    val store = notesHost(AtomicBoolean(true))
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    host.setAppConsent(notes, AiAssistConsentState.Denied)
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertFalse(activity.isFinishing)
    assertTrue(warning.messaggio.contains("bloccata"))
    assertEquals(listOf("Chiudi"), warning.tasti)
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.app)
    assertEquals(AiAssistConsentState.NotAsked, store.needConsent(notes, "transcribe"))
  }

  /** Il permesso cambia ancora con l'avviso aperto: all'app torna quello di adesso, non quello di prima. */
  @Test fun closingTheWarningReadsTheStateAgain() {
    notesHost(AtomicBoolean(true))
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    host.setNeedConsent(notes, "transcribe", AiAssistConsentState.Allowed)
    sheet.premi(NO)
    val warning = waitForDialogAfter(sheet)
    host.setNeedConsent(notes, "transcribe", AiAssistConsentState.Denied)
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.state("transcribe"))
  }

  /** L'app dimenticata col foglio aperto: il sì secondario non vale, e «Riprova» non potrebbe mai riuscire. */
  @Test fun forgottenAppOffersNoUselessRetry() {
    val store = notesHost(AtomicBoolean(true))
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    host.forget(notes)
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertTrue(warning.messaggio.contains("Nel frattempo"))
    assertEquals(listOf("Chiudi"), warning.tasti)
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.app)
    assertEquals(AiAssistConsentState.NotAsked, store.needConsent(notes, "transcribe"))
  }

  /** P-116 · «Dimentica l'app» arriva dopo la lettura del sì dell'app e prima della scrittura di quello secondario. */
  @Test fun yesWrittenAfterForgetDoesNotSurvive() {
    lateinit var store: WrappedStore
    notesHost(AtomicBoolean(true)) { real -> WrappedStore(real).also { store = it } }
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    store.needWrites.clear()
    store.beforeNeed = { host.forget(notes) }
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertEquals("l'engine ha scritto il sì dopo «Dimentica», PampAI l'ha tolto",
      listOf(AiAssistConsentState.Allowed, AiAssistConsentState.NotAsked), store.needWrites.toList())
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.NotAsked, store.needConsent(notes, "transcribe"))
  }

  /** Come sopra, ma il permesso era gia' stato dato altrove col foglio aperto: «Dimentica l'app» vale anche per quello. */
  @Test fun forgetAlsoDropsYesGivenElsewhere() {
    lateinit var store: WrappedStore
    notesHost(AtomicBoolean(true)) { real -> WrappedStore(real).also { store = it } }
    val host = app.gateHost!!
    host.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    host.setNeedConsent(notes, "transcribe", AiAssistConsentState.Allowed)
    store.needWrites.clear()
    store.beforeNeed = { host.forget(notes) }
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    assertEquals(listOf(AiAssistConsentState.Allowed, AiAssistConsentState.NotAsked), store.needWrites.toList())
    warning.premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.NotAsked, store.needConsent(notes, "transcribe"))
  }

  /** Un permesso dato in «App che usano PampAI» col foglio aperto resta, anche se poi l'app viene bloccata. */
  @Test fun permissionGivenElsewhereSurvivesTheBlock() {
    val host = app.host
    host.setAppConsent(table, AiAssistConsentState.Allowed)
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), table)
    val sheet = dialog()
    host.setPageConsent(table, AiAssistConsentState.Allowed)
    host.setAppConsent(table, AiAssistConsentState.Denied)
    sheet.premi(YES)
    waitForDialogAfter(sheet).premi("Chiudi")
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.app)
    assertEquals(AiAssistConsentState.Allowed, host.consents.pageConsent(table))
  }

  /** «Chiudi» e subito dopo «Riprova», con gli archivi ormai pronti: chi ha chiuso non trova un permesso salvato. */
  @Test fun retryAfterCloseSavesNothing() {
    val ready = AtomicBoolean(false)
    val store = notesHost(ready, ::WrappedStore)
    val activity = requestTranscription()
    val sheet = dialog()
    sheet.premi(YES)
    val warning = waitForDialogAfter(sheet)
    ready.set(true)
    warning.premiInsieme("Chiudi", "Riprova")
    waitForSave(activity)
    repeat(60) { idle(); Thread.sleep(5) }
    assertEquals(AiAssistConsentState.NotAsked, store.appConsent(notes))
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.app)
  }

  @Test fun twoTapsCountAsTheFirst() {
    val store = notesHost(AtomicBoolean(true))
    app.gateHost!!.setAppConsent(notes, AiAssistConsentState.Allowed)
    val activity = requestTranscription()
    val sheet = dialog()
    sheet.premiInsieme(YES, NO)
    waitForSave(activity)
    idle()
    assertSame("nessun secondo avviso", sheet.dialog, dialog().dialog)
    assertEquals(AiAssistConsentState.Allowed, answerOf(activity)?.state("transcribe"))
    assertEquals(AiAssistConsentState.Allowed, store.needConsent(notes, "transcribe"))
  }

  private fun requestTranscription() = launch(
    Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf("transcribe")), notes)

  @Test fun pageDoesNotWaitForData() {
    app.awaitConsent = { null }
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), table)
    assertFalse(activity.isFinishing)
    dialog().premi(YES)
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Allowed, answerOf(activity)?.page)
  }

  @Test fun failedStartupExplainsMissingConsent() {
    app.awaitConsent = { null }
    val activity = requestTranscription()
    assertFalse(activity.isFinishing)
    assertTrue(dialog().messaggio.contains("Riprova"))
    assertEquals("Pampa Notes", dialog().titolo)
    dialog().premi("Chiudi")
    idle()
    assertTrue(activity.isFinishing)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.state("transcribe"))
  }

  @Test fun slowStartupShowsWaitThenTimesOut() {
    app.awaitConsent = { kotlinx.coroutines.awaitCancellation() }
    val activity = requestTranscription()
    assertFalse(activity.isFinishing)
    assertTrue(dialog().messaggio.contains("avviando"))
    shadowOf(Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.SECONDS)
    assertTrue(dialog().messaggio.contains("Riprova"))
    assertFalse(activity.isFinishing)
    assertEquals(AiAssistConsentState.NotAsked, app.host.consents.needConsent(notes, "transcribe"))
  }

  @Test @Config(qualifiers = "it-rIT")
  fun notesCorrectAndTranscribeTogether() {
    val registry = AiAssistResultRegistry("${context.packageName}.ai.result", context.cacheDir.resolve("results"), uidOf = { 71 })
    val tx = AiAssistTranscriptionHost(InMemoryAiAssistTranscribeJobs(), mockk(relaxed = true),
      mockk(relaxed = true), mockk(relaxed = true), clock = System::currentTimeMillis)
    val correct = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCorrectHost({ _, _, _ -> error("nessun invio") })
    val store = SharedPreferencesAiAssistConsentStore(context, "consenso-notes")
    app.gateHost = AiAssistHost(app.executor, store, texts = app.host.texts, results = registry, parts = listOf(tx, correct))
    val activity = launch(Intent(AiAssistConsent.ACTION)
      .putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf("transcribe", "correct")), notes)
    val message = dialog().messaggio
    for (word in listOf("Pampa Notes", "Vocabolario", "titolo", "appunti", "registrazioni")) {
      assertTrue(word, message.contains(word))
    }
    dialog().premi("Consenti")
    waitForSave(activity)
    for (need in listOf("transcribe", "correct")) {
      assertEquals(AiAssistConsentState.Allowed, answerOf(activity)?.state(need))
      assertEquals(AiAssistConsentState.Allowed, store.needConsent(notes, need))
    }
  }

  @Test fun notesFirstConsent() = consentForNotes(false, true)
  @Test fun notesNewNeed() = consentForNotes(true, true)
  @Test fun notesRemembersDenial() = consentForNotes(true, false)

  @Test
  fun consentWithoutCallerIsCancelled() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = null)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
  }

  @Test
  fun consentOutsideTableIsCancelled() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = "dev.prova.fuori.tabella")
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
  }

  @Test
  fun consentOtherSignerIsCancelled() {
    // La stessa app della tabella, ma firmata da un altro: il sistema non la riconosce come PampAI la conosce.
    shadowOf(context.packageManager).installPackage(PackageInfo().apply {
      packageName = table
      signatures = arrayOf(Signature("ffeeddccbbaa"))
      applicationInfo = ApplicationInfo().apply { packageName = table }
    })
    app.host.setAppConsent(table, AiAssistConsentState.Allowed)
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertNull(shadowOf(activity).resultIntent)
  }

  @Test
  fun consentDecidedReturnsVerdict() {
    app.host.setAppConsent(table, AiAssistConsentState.Allowed)
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    val answer = AiAssistConsent.resultOf(shadowOf(activity).resultCode, shadowOf(activity).resultIntent)
    assertEquals(AiAssistConsentAnswer(AiAssistConsentState.Allowed, AiAssistConsentState.NotAsked), answer)
  }

  @Test
  fun consentAskWaitsForAnswer() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    assertFalse("il foglio aspetta la scelta della persona", activity.isFinishing)
  }

  @Test
  fun chatOfOthersGoesHome() {
    app.host.setAppConsent(table, AiAssistConsentState.Allowed)
    listOf(table, "dev.prova.fuori.tabella", null).forEach { caller ->
      val intent = Intent(AiAssistChatLink.ACTION).putExtra(AiAssistChatLink.EXTRA_CHAT, "chat-di-un-altro")
      val activity = launch(intent, caller)
      assertTrue(activity.isFinishing)
      val next = shadowOf(activity).nextStartedActivity
      assertNotNull("si apre sempre PampAI", next)
      assertEquals(MainActivity::class.java.name, next.component?.className)
      assertNull("nessuna chat d'altri: $caller", next.getStringExtra(AssistGateActivity.EXTRA_ASSIST_CHAT))
      assertNull(next.getStringExtra(AiAssistChatLink.EXTRA_CHAT))
      assertTrue("si torna alla home: $caller", next.getBooleanExtra(MainActivity.EXTRA_HOME, false))
    }
  }

  @Test
  fun unknownActionClosesQuietly() {
    val activity = launch(Intent("dev.prova.AZIONE_SCONOSCIUTA"), caller = table)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertNull(shadowOf(activity).nextStartedActivity)
  }

  // ---- F12.pampai.4a1 · giro 1 di correzioni (C10) ----

  /**
   * Un intent i cui extra non si leggono (come un `Parcelable` sconosciuto nel processo di PampAI). Conta le letture: cosi'
   * si vede che e' arrivato all'Activity, e chi l'ha letto.
   */
  private class PoisonedIntent(action: String) : Intent(action) {
    @Volatile var touched = 0

    private fun boom(): Nothing {
      touched++
      throw BadParcelableException("ClassNotFoundException when unmarshalling: dev.prova.Veleno")
    }

    override fun getBooleanExtra(name: String?, defaultValue: Boolean): Boolean = boom()
    override fun getStringExtra(name: String?): String? = boom()
    override fun getExtras(): Bundle? = boom()
    override fun hasExtra(name: String?): Boolean = boom()
  }

  private fun waitForSave(activity: Activity) {
    val deadline = System.nanoTime() + 5_000_000_000L
    while (!activity.isFinishing && System.nanoTime() < deadline) {
      idle()
      Thread.sleep(5)
    }
    assertTrue(activity.isFinishing)
  }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  private fun dialog(): FinestraVista = rule.ultimaFinestra()!!

  private fun answerOf(activity: Activity) = AiAssistConsent.resultOf(shadowOf(activity).resultCode, shadowOf(activity).resultIntent)

  @Test
  fun consentPoisonedExtrasIsCancelled() {
    listOf(null, "dev.prova.fuori.tabella", table).forEach { caller ->
      val poisoned = PoisonedIntent(AiAssistConsent.ACTION)
      val activity = launch(poisoned, caller)
      assertTrue("$caller", activity.isFinishing)
      assertEquals("$caller", Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
      // Prima il chiamante: gli extra si toccano solo per un'app della tabella con la firma giusta.
      if (caller == table) assertTrue("l'intent avvelenato arriva all'Activity", poisoned.touched > 0)
      else assertEquals("$caller: niente extra letti", 0, poisoned.touched)
    }
    assertEquals(AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
  }

  @Test
  fun chatPoisonedExtrasGoesHome() {
    listOf(null, "dev.prova.fuori.tabella", table, CV).forEach { caller ->
      val poisoned = PoisonedIntent(AiAssistChatLink.ACTION)
      val activity = launch(poisoned, caller)
      if (caller == table || caller == CV) assertTrue("l'intent avvelenato arriva all'Activity", poisoned.touched > 0)
      else assertEquals("$caller: niente extra letti", 0, poisoned.touched)
      assertTrue("$caller", activity.isFinishing)
      val next = shadowOf(activity).nextStartedActivity
      assertNotNull("$caller", next)
      assertEquals(MainActivity::class.java.name, next.component?.className)
      assertTrue("$caller", next.getBooleanExtra(MainActivity.EXTRA_HOME, false))
      assertNull(next.getStringExtra(AssistGateActivity.EXTRA_ASSIST_CHAT))
    }
  }

  @Test
  fun consentAllowClickSaves() {
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), caller = table)
    assertFalse(activity.isFinishing)
    dialog().premi(YES)
    waitForSave(activity)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentAnswer(AiAssistConsentState.Allowed, AiAssistConsentState.Allowed), answerOf(activity))
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.pageConsent(table))
  }

  @Test
  fun consentWithoutPageClickSaves() {
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), caller = table)
    dialog().premi(YES_WITHOUT_PAGE)
    waitForSave(activity)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentAnswer(AiAssistConsentState.Allowed, AiAssistConsentState.Denied), answerOf(activity))
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
    assertEquals(AiAssistConsentState.Denied, app.host.consents.pageConsent(table))
  }

  @Test
  fun consentDenyClickSaves() {
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), caller = table)
    dialog().premi(NO)
    waitForSave(activity)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.app)
    assertEquals(AiAssistConsentState.Denied, app.host.consents.appConsent(table))
  }

  @Test
  fun consentBackIsCancelled() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    dialog().indietro()
    idle()
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertEquals("Indietro non decide niente", AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
  }

  /** Un tocco fuori, o con un'altra finestra davanti, non e' ne' un sì ne' un no. */
  @Test
  fun straySheetTapsDecideNothing() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    val sheet = dialog()
    sheet.toccaFuori()
    listOf(YES, NO).forEach { sheet.premiCoperto(it) }
    idle()
    assertTrue(activity.window.decorView.filterTouchesWhenObscured)
    assertTrue(sheet.isShowing)
    assertFalse(activity.isFinishing)
    assertEquals(AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
    sheet.premiScoperto(YES)
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
  }

  @Test
  fun backBeforeTheThemeSavesNothing() {
    app.themeNeverArrives = true
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table) as AssistGateActivity
    assertNull(rule.ultimaFinestra())
    activity.onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
  }

  /** L'app uccisa col foglio aperto: Android la ricrea e la domanda si rifa', senza niente di salvato. */
  @Test
  fun processDeathAsksAgain() {
    val intent = Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true)
    val state = Bundle()
    controller(intent, table).create().inPrimoPiano().saveInstanceState(state)
    org.robolectric.shadows.ShadowDialog.reset()
    val again = controller(intent, table).create(state).inPrimoPiano().get()
    assertFalse(again.isFinishing)
    assertEquals(AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
    dialog().premi(NO)
    waitForSave(again)
    assertEquals(AiAssistConsentState.Denied, app.host.consents.appConsent(table))
  }

  @Test
  fun consentSurvivesRotation() {
    val intent = Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true)
    val first = controller(intent, table).create().inPrimoPiano()
    val shown = dialog()
    assertTrue(shown.isShowing)
    // La rotazione come la fa il sistema: si salva lo stato, l'Activity si distrugge e se ne crea un'altra.
    val state = Bundle()
    first.saveInstanceState(state).pause().stop().destroy()
    idle()
    assertFalse("il foglio di prima si chiude senza rispondere", shown.isShowing)
    assertEquals("chiudere il foglio non e' un «no»", AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
    val second = controller(intent, table).create(state).inPrimoPiano()
    val again = dialog()
    assertTrue("il foglio torna", again.dialog !== shown.dialog && again.isShowing)
    again.premi(YES)
    waitForSave(second.get())
    assertEquals(Activity.RESULT_OK, shadowOf(second.get()).resultCode)
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
  }

  @Test
  fun fileConsentNeedsFileHost() {
    // ClasseViva ha l'ambito dei file, ma questo PampAI (protocollo 3) non ha l'ospite dei file: niente domanda sui file.
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_FILE, true), caller = CV)
    dialog().premi(YES)
    waitForSave(activity)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(CV))
    assertEquals("nessun si' per i file senza l'ospite dei file", AiAssistConsentState.NotAsked, app.host.consents.fileConsent(CV))
  }

  @Test
  fun chatOfOtherAppGoesHome() {
    app.chats.put(AiAssistChatRecord(chatId = CV_CHAT, owner = CV, ready = true, createdAtMillis = 1L))
    app.chats.put(AiAssistChatRecord(chatId = MAIL_CHAT, owner = MAIL, ready = true, createdAtMillis = 1L))
    fun open(caller: String, chat: String): Intent {
      val activity = launch(Intent(AiAssistChatLink.ACTION).putExtra(AiAssistChatLink.EXTRA_CHAT, chat), caller)
      assertTrue(activity.isFinishing)
      return shadowOf(activity).nextStartedActivity
    }
    // App A sulla chat di app B: la home, senza dire che la chat esiste.
    val other = open(CV, MAIL_CHAT)
    assertTrue(other.getBooleanExtra(MainActivity.EXTRA_HOME, false))
    assertNull(other.getStringExtra(AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertNull(other.getStringExtra(AssistGateActivity.EXTRA_ASSIST_APP))
    // App A sulla sua chat: la chat, senza il ritorno alla home.
    val own = open(CV, CV_CHAT)
    assertEquals(CV_CHAT, own.getStringExtra(AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertEquals(CV, own.getStringExtra(AssistGateActivity.EXTRA_ASSIST_APP))
    assertFalse(own.getBooleanExtra(MainActivity.EXTRA_HOME, false))
    val mail = open(MAIL, MAIL_CHAT)
    assertEquals(MAIL_CHAT, mail.getStringExtra(AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertTrue("la home arriva a MainActivity come richiesta", MainActivity.entryOf(other)?.home == true)
  }

  /** L1: il passaggio consegna a `MainActivity` un biglietto una tantum per la chat verificata, e solo per quella. */
  @Test
  fun gateHandsMainActivityATicket() {
    app.chats.put(AiAssistChatRecord(chatId = CV_CHAT, owner = CV, ready = true, createdAtMillis = 1L))
    val activity = launch(Intent(AiAssistChatLink.ACTION).putExtra(AiAssistChatLink.EXTRA_CHAT, CV_CHAT), CV)
    val next = shadowOf(activity).nextStartedActivity
    assertNotNull("c'e' il biglietto", next.getStringExtra(AssistGateActivity.EXTRA_ASSIST_TICKET))
    val again = Intent(next)
    val entry = MainActivity.entryOf(next)
    assertEquals(CV_CHAT, entry?.assistChatId)
    assertEquals(CV, entry?.assistApp)
    assertNull("lo stesso biglietto non apre una seconda volta", MainActivity.entryOf(again)?.assistChatId)
  }

  private companion object {
    /** I tasti dell'engine nella lingua di queste prove (inglese, quella di serie di Robolectric). */
    const val YES = "Allow"
    const val YES_WITHOUT_PAGE = "Without the Page"
    const val NO = "Don't Allow"
    const val CV = "dev.antigravity.classevivaexpressive"
    const val MAIL = "dev.pampa.mail"
    const val CV_CHAT = "chat-classeviva-0001"
    const val MAIL_CHAT = "chat-mail-00000001"
  }
}
