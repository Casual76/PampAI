package dev.pampa.pampai.assist

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatLink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentAnswer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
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

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val context: Context get() = app
  private val table = "dev.pampa.fluidweather"

  /** PampAI e l'app della tabella con la stessa firma finta (dati di prova, non un certificato vero). */
  @Before fun sameSigner() {
    val signer = arrayOf(Signature("0a1b2c3d4e5f"))
    val pm = shadowOf(context.packageManager)
    pm.getInternalMutablePackageInfo(context.packageName).signatures = signer
    pm.installPackage(PackageInfo().apply {
      packageName = table
      signatures = signer
      applicationInfo = ApplicationInfo().apply { packageName = table }
    })
  }

  private fun launch(intent: Intent, caller: String?): Activity {
    val controller = Robolectric.buildActivity(AssistGateActivity::class.java, intent.setPackage(context.packageName))
    if (caller != null) shadowOf(controller.get()).setCallingPackage(caller)
    return controller.create().get()
  }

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
    }
  }

  @Test
  fun unknownActionClosesQuietly() {
    val activity = launch(Intent("dev.prova.AZIONE_SCONOSCIUTA"), caller = table)
    assertTrue(activity.isFinishing)
    assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    assertNull(shadowOf(activity).nextStartedActivity)
  }
}
