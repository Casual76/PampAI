package dev.pampa.pampai.assist

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.assist.transcribe.TranscribeChoices
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.pampa.pampai.core.assistant.assist.transcribe.ChoiceAddress
import org.junit.Rule
import org.robolectric.shadows.ShadowDialog

/**
 * F12.pampai.5a · Il foglio delle scelte della trascrizione lunga ([TranscribeChoiceActivity]): si apre da
 * `pampai://transcribe/confirm/<app>/<jobId>/<decisione>`, mostra i testi e le scelte di [TranscribeChoices], ogni tasto e' una risposta,
 * Indietro chiude senza rispondere, un lavoro che non chiede niente non mostra niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class TranscribeChoiceActivityTest {
  @get:Rule val rule = createEmptyComposeRule()
  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val jobId = "AbCdEfGhIjKlMnOpQrStUv"

  private val address = ChoiceAddress("dev.pampa.pampanotes", jobId, "decisione-di-prova")
  private class FakeChoices(private val sheet: Sheet?, private val saves: Boolean = true) : TranscribeChoices({ null }, { "Pampa Notes" }) {
    val answers = CopyOnWriteArrayList<String>()
    val asked = CopyOnWriteArrayList<String>()
    override suspend fun sheet(address: ChoiceAddress): Sheet? = sheet.also { asked += address.job }
    override suspend fun answer(sheet: Sheet, option: String): Boolean {
      answers += option
      return saves
    }
  }

  private val price = TranscribeChoices.Sheet(
    "dev.pampa.pampanotes", jobId, "price_confirm", "decisione-di-prova",
    title = "Pampa Notes: prezzo sconosciuto",
    message = "Il prezzo di modello-di-prova su Mistral è sconosciuto.",
    options = listOf(
      TranscribeChoices.Option("confirm", "Trascrivi"),
      TranscribeChoices.Option("cancel", "Annulla"),
    ),
    rememberWarning = "La spesa non avrà un limite.",
  )

  @After fun clear() { app.transcribe = null }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  private fun open(uri: String = address.uri) =
    Robolectric.buildActivity(TranscribeChoiceActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse(uri))).setup()

  @Test fun priceSheetShowsChoicesAndAnswers() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open()
    idle()
    rule.onNodeWithText("Non chiedere più").performClick()
    assertTrue(choices.answers.isEmpty())
    assertEquals(listOf(jobId), choices.asked)
    assertTrue(ShadowDialog.getLatestDialog().window!!.decorView.filterTouchesWhenObscured)
    rule.onNodeWithText("Trascrivi").performClick()
    rule.waitForIdle()
    idle()
    assertEquals(listOf("remember"), choices.answers)
    assertTrue(controller.get().isFinishing)
  }

  /** Come nelle altre conferme: affiancati «Annulla» sta a sinistra, in colonna quello che agisce sta sopra. */
  private fun buttons(): Pair<androidx.compose.ui.geometry.Rect, androidx.compose.ui.geometry.Rect> {
    app.transcribe = FakeChoices(price)
    open()
    idle()
    rule.waitForIdle()
    fun bounds(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
    return bounds("Annulla") to bounds("Trascrivi")
  }
  @Test fun cancelStaysOnTheLeft() {
    val (cancel, confirm) = buttons()
    assertEquals(cancel.top, confirm.top, 1f)
    assertTrue("$cancel $confirm", cancel.right <= confirm.left)
  }
  @Test fun confirmStaysOnTopWithLargeText() {
    org.robolectric.RuntimeEnvironment.setFontScale(2f)
    val (cancel, confirm) = buttons()
    assertTrue("$cancel $confirm", confirm.bottom <= cancel.top)
  }

  @Test fun backClosesWithoutAnswering() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open()
    idle()
    rule.waitForIdle()
    (ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed()
    rule.waitForIdle()
    idle()
    assertTrue(controller.get().isFinishing)
    assertTrue(choices.answers.isEmpty())
  }

  /** Un tocco fuori, o con un'altra finestra davanti, non sceglie e non chiude. */
  @Test fun strayTapsChooseNothing() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open()
    idle()
    val window = rule.ultimaFinestra()!!
    window.toccaFuori()
    window.premiCoperto("Trascrivi")
    idle()
    assertTrue(controller.get().window.decorView.filterTouchesWhenObscured)
    assertTrue(window.isShowing)
    assertTrue(choices.answers.isEmpty())
    window.premiInsieme("Annulla", "Trascrivi")
    idle()
    assertEquals(listOf("cancel"), choices.answers)
  }

  @Test fun backBeforeTheThemeClosesWithoutAnswering() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    app.themeNeverArrives = true
    val controller = open()
    idle()
    assertNull(ShadowDialog.getLatestDialog())
    controller.get().onBackPressedDispatcher.onBackPressed()
    idle()
    assertTrue(controller.get().isFinishing)
    assertTrue(choices.answers.isEmpty())
  }

  @Test fun unsavedChoiceIsSaid() {
    app.transcribe = FakeChoices(price, saves = false)
    val controller = open()
    idle()
    rule.ultimaFinestra()!!.premi("Trascrivi")
    idle()
    val after = rule.ultimaFinestra()!!
    assertTrue(after.messaggio, "Non è stato possibile salvare la scelta." in after.messaggio)
    assertTrue(!controller.get().isFinishing)
    after.premi("Chiudi")
    assertTrue(controller.get().isFinishing)
  }

  @Test fun noPauseShowsNothing() {
    app.transcribe = FakeChoices(null)
    val controller = open()
    idle()
    assertNull(ShadowDialog.getLatestDialog())
    assertTrue(controller.get().isFinishing)
  }

  @Test fun foreignAddressShowsNothing() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open("pampai://transcribe/other/$jobId")
    idle()
    assertTrue(controller.get().isFinishing)
    assertTrue(choices.asked.isEmpty())
  }

  @Test fun confirmAddressOpensTheSheet() {
    val component = ComponentName(app, TranscribeChoiceActivity::class.java)
    assertEquals("${app.packageName}.permission.TRANSCRIPTION", app.packageManager.getActivityInfo(component, 0).permission)
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address.uri)).setPackage(app.packageName)
    val found = app.packageManager.queryIntentActivities(intent, 0)
    assertEquals(listOf(TranscribeChoiceActivity::class.java.name), found.map { it.activityInfo.name })
  }
}
