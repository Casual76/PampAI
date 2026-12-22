package dev.pampa.pampai.assist

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · Il manifest dell'ospite: il `<provider>` nel processo principale, esportato **senza** permesso, col
 * meta-data `ASSIST_HOST = 5` (F12.pampai.4c); l'Activity di passaggio esportata, trasparente, fuori dai recenti, senza storia, **non**
 * `singleTask` (il sistema deve dire chi chiama), con le due azioni dell'engine. Il manifest letto e' quello fuso della
 * build di prova (debug); le varianti `prova` e `release` non toccano questi elementi (lo dice [manifestOverlays]) e i
 * loro manifest fusi si controllano dopo la build (rapporto F4a1).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class AssistManifestTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val pm: PackageManager get() = context.packageManager

  @Suppress("DEPRECATION")
  @Test
  fun hostProviderInMainProcess() {
    val info = pm.resolveContentProvider("${context.packageName}.ai.assist", PackageManager.GET_META_DATA)
    assertNotNull("il provider dell'ospite c'e'", info)
    info!!
    assertEquals(PampaiAssistHost::class.java.name, info.name)
    assertTrue(info.exported)
    assertNull("nessun permesso: il cancello e' in trustedCaller", info.readPermission)
    assertNull(info.writePermission)
    assertEquals("nel processo principale", context.applicationInfo.processName, info.processName)
    // F12.pampai.4c: il protocollo 5 (la tastiera: chat di testo, scrittura, dettatura).
    assertEquals(5, info.metaData?.getInt("dev.antigravity.fluidengine.ai.ASSIST_HOST", -1))
  }

  @Test
  fun gateActivityIsNotSingleTask() {
    val info = pm.getActivityInfo(ComponentName(context, AssistGateActivity::class.java), 0)
    assertTrue(info.exported)
    assertNotEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
    assertNotEquals(ActivityInfo.LAUNCH_SINGLE_INSTANCE, info.launchMode)
    assertTrue("fuori dai recenti", info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    assertEquals("senza noHistory: deve rientrare dalle Impostazioni notifiche", 0, info.flags and ActivityInfo.FLAG_NO_HISTORY)
  }

  @Test
  fun gateHandlesBothEngineActions() {
    listOf(
      "dev.antigravity.fluidengine.ai.action.ASSIST_CONSENT",
      "dev.antigravity.fluidengine.ai.action.OPEN_ASSIST_CHAT",
    ).forEach { action ->
      val found = pm.queryIntentActivities(Intent(action).setPackage(context.packageName), 0)
      assertEquals(action, listOf(AssistGateActivity::class.java.name), found.map { it.activityInfo.name })
    }
  }

  @Test
  fun photoConfirmActivitiesAndReceiver() {
    val ext = pm.getActivityInfo(ComponentName(context, ConfermaFotoActivity::class.java), 0)
    assertTrue("porta esterna P-113 esportata", ext.exported)
    assertNotEquals(ActivityInfo.LAUNCH_SINGLE_TASK, ext.launchMode)
    assertNotEquals(ActivityInfo.LAUNCH_SINGLE_INSTANCE, ext.launchMode)
    assertTrue("fuori dai recenti", ext.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    assertTrue("senza storia", ext.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
    assertNull("nessun permesso bloccante: il cancello e' callerOf + policy", ext.permission)

    val validUri = Uri.parse(AiAssistImageEdit.newConfirmUri())
    val found = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, validUri).setPackage(context.packageName), 0)
    assertEquals(listOf(ConfermaFotoActivity::class.java.name), found.map { it.activityInfo.name })
    val wrongPath = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("pampai://image-edit/other/abc")).setPackage(context.packageName), 0)
    assertTrue("altri path non aprono ConfermaFotoActivity", wrongPath.none { it.activityInfo.name == ConfermaFotoActivity::class.java.name })

    val internal = pm.getActivityInfo(ComponentName(context, ConfermaFotoInternaActivity::class.java), 0)
    assertFalse("porta interna non esportata", internal.exported)
    assertTrue("fuori dai recenti", internal.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    assertTrue("senza storia", internal.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
    assertTrue(
      "porta interna senza intent-filter",
      pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, validUri).setPackage(context.packageName), 0)
        .none { it.activityInfo.name == ConfermaFotoInternaActivity::class.java.name },
    )

    val receiver = pm.getReceiverInfo(ComponentName(context, AvvisiFotoScartoReceiver::class.java), 0)
    assertFalse("ricevitore scarto notifica non esportato", receiver.exported)
  }

  @Test
  fun manifestOverlays() {
    // Le varianti debug e prova hanno un manifest loro: non devono toccare l'ospite (niente processo, niente permesso).
    listOf("src/debug/AndroidManifest.xml", "src/diProva/AndroidManifest.xml").forEach { path ->
      val file = File(path)
      assertTrue("manca $path (cartella di lavoro: ${File(".").absolutePath})", file.isFile)
      val xml = file.readText()
      assertFalse(path, xml.contains("PampaiAssistHost"))
      assertFalse(path, xml.contains("AssistGateActivity"))
      assertFalse(path, xml.contains("ConfermaFotoActivity"))
      assertFalse(path, xml.contains("ConfermaFotoInternaActivity"))
      assertFalse(path, xml.contains("AvvisiFotoScartoReceiver"))
      assertFalse(path, xml.contains("image-edit"))
      assertFalse(path, xml.contains(".ai.assist"))
    }
    val main = File("src/main/AndroidManifest.xml").readText()
    val provider = Regex("<provider[^>]*PampaiAssistHost[^>]*>", RegexOption.DOT_MATCHES_ALL).find(main)?.value
    assertNotNull(provider)
    assertFalse(provider!!, provider.contains("android:process"))
    assertFalse(provider, provider.contains("android:permission"))
    val activity = Regex("<activity[^>]*AssistGateActivity[^>]*>", RegexOption.DOT_MATCHES_ALL).find(main)?.value
    assertNotNull(activity)
    assertFalse(activity!!, activity.contains("singleTask"))
    assertFalse(activity, activity.contains("noHistory"))
    val photoExt = Regex("<activity[^>]*ConfermaFotoActivity[^>]*>", RegexOption.DOT_MATCHES_ALL).find(main)?.value
    assertNotNull(photoExt)
    assertFalse(photoExt!!, photoExt.contains("singleTask"))
    assertFalse(photoExt, photoExt.contains("singleInstance"))
    assertTrue(photoExt, photoExt.contains("""android:taskAffinity="""""))
    val photoInt = Regex("<activity[^>]*ConfermaFotoInternaActivity[^>]*>", RegexOption.DOT_MATCHES_ALL).find(main)?.value
    assertNotNull(photoInt)
    assertTrue(photoInt!!, photoInt.contains("""android:exported="false""""))
    assertTrue(photoInt, photoInt.contains("""android:taskAffinity="""""))
  }

  /**
   * Il menu di un testo selezionato: una voce sola di PampAI, col suo nome. Non torna niente all'app che la apre: PampAI ha
   * un task suo (`singleTask`), e a chi aspetta un risultato Android risponde subito che non c'è.
   */
  @Test
  fun selectedTextMenuHasOneEntry() {
    val menu = pm.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(context.packageName), 0)
    val entry = menu.single()
    assertEquals("Chiedi ad Aria (prova)", entry.loadLabel(pm).toString())
    assertEquals(dev.pampa.pampai.MainActivity::class.java.name, entry.activityInfo.targetActivity)
    assertTrue(entry.activityInfo.exported)
    assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, entry.activityInfo.launchMode)
    val share = pm.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(context.packageName), 0).single()
    assertEquals("Condividi con Aria", share.loadLabel(pm).toString())
  }
}
