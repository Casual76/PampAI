package dev.pampa.pampai.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentAnswer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriptionHost
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistTranscribeJobs
import dev.antigravity.fluidengine.ai.bridge.assist.SharedPreferencesAiAssistConsentStore
import io.mockk.mockk
import dev.pampa.pampai.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

  private fun launch(intent: Intent, caller: String?): Activity = controller(intent, caller).create().get()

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
    dialog().getButton(if (approve) AlertDialog.BUTTON_POSITIVE else AlertDialog.BUTTON_NEGATIVE).performClick()
    waitForSave(activity)
    val expected = if (approve) AiAssistConsentState.Allowed else AiAssistConsentState.Denied
    assertEquals(expected, answerOf(activity)?.state("transcribe"))
    assertEquals(expected, SharedPreferencesAiAssistConsentStore(context, "consenso-notes").needConsent(notes, "transcribe"))
    assertEquals(expected, answerOf(request())?.state("transcribe"))
  }

  private fun requestTranscription() = launch(
    Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_NEEDS, arrayOf("transcribe")), notes)

  @Test fun pageDoesNotWaitForData() {
    app.awaitConsent = { null }
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), table)
    assertFalse(activity.isFinishing)
    dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    waitForSave(activity)
    assertEquals(AiAssistConsentState.Allowed, answerOf(activity)?.page)
  }

  @Test fun failedStartupExplainsMissingConsent() {
    app.awaitConsent = { null }
    val activity = requestTranscription()
    assertFalse(activity.isFinishing)
    assertTrue(shadowOf(dialog()).message.toString().contains("Riprova"))
    dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    idle()
    assertTrue(activity.isFinishing)
    assertEquals(AiAssistConsentState.NotAsked, answerOf(activity)?.state("transcribe"))
  }

  @Test fun slowStartupShowsWaitThenTimesOut() {
    app.awaitConsent = { kotlinx.coroutines.awaitCancellation() }
    val activity = requestTranscription()
    assertFalse(activity.isFinishing)
    assertTrue(shadowOf(dialog()).message.toString().contains("avviando"))
    shadowOf(Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.SECONDS)
    assertTrue(shadowOf(dialog()).message.toString().contains("Riprova"))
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
    val message = shadowOf(dialog()).message.toString()
    for (word in listOf("Pampa Notes", "Vocabolario", "titolo", "appunti", "registrazioni")) {
      assertTrue(word, message.contains(word))
    }
    dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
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

  private fun dialog(): AlertDialog = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog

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
    dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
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
    dialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
    waitForSave(activity)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentAnswer(AiAssistConsentState.Allowed, AiAssistConsentState.Denied), answerOf(activity))
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
    assertEquals(AiAssistConsentState.Denied, app.host.consents.pageConsent(table))
  }

  @Test
  fun consentDenyClickSaves() {
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true), caller = table)
    dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
    waitForSave(activity)
    assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
    assertEquals(AiAssistConsentState.Denied, answerOf(activity)?.app)
    assertEquals(AiAssistConsentState.Denied, app.host.consents.appConsent(table))
  }

  @Test
  fun consentBackIsCancelled() {
    val activity = launch(Intent(AiAssistConsent.ACTION), caller = table)
    dialog().onBackPressed()
    idle()
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertEquals("Indietro non decide niente", AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
  }

  @Test
  fun consentSurvivesRotation() {
    val intent = Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, true)
    val first = controller(intent, table).create().start().resume()
    val shown = dialog()
    assertTrue(shown.isShowing)
    // La rotazione come la fa il sistema: si salva lo stato, l'Activity si distrugge e se ne crea un'altra.
    val state = Bundle()
    first.saveInstanceState(state).pause().stop().destroy()
    idle()
    assertFalse("il foglio di prima si chiude senza rispondere", shown.isShowing)
    assertEquals("chiudere il foglio non e' un «no»", AiAssistConsentState.NotAsked, app.host.consents.appConsent(table))
    val second = controller(intent, table).create(state).start().resume()
    val again = dialog()
    assertTrue("il foglio torna", again !== shown && again.isShowing)
    again.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    waitForSave(second.get())
    assertEquals(Activity.RESULT_OK, shadowOf(second.get()).resultCode)
    assertEquals(AiAssistConsentState.Allowed, app.host.consents.appConsent(table))
  }

  @Test
  fun fileConsentNeedsFileHost() {
    // ClasseViva ha l'ambito dei file, ma questo PampAI (protocollo 3) non ha l'ospite dei file: niente domanda sui file.
    val activity = launch(Intent(AiAssistConsent.ACTION).putExtra(AiAssistConsent.EXTRA_WITH_FILE, true), caller = CV)
    dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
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
    const val CV = "dev.antigravity.classevivaexpressive"
    const val MAIL = "dev.pampa.mail"
    const val CV_CHAT = "chat-classeviva-0001"
    const val MAIL_CHAT = "chat-mail-00000001"
  }
}
