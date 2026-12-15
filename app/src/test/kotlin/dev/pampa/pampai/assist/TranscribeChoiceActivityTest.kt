package dev.pampa.pampai.assist

import android.app.AlertDialog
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
import org.robolectric.shadows.ShadowAlertDialog

/**
 * F12.pampai.5a · Il foglio delle scelte della trascrizione lunga ([TranscribeChoiceActivity]): si apre da
 * `pampai://transcribe/confirm/<jobId>`, mostra i testi e le scelte di [TranscribeChoices], ogni tasto e' una risposta,
 * Indietro chiude senza rispondere, un lavoro che non chiede niente non mostra niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class TranscribeChoiceActivityTest {
  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()
  private val jobId = "AbCdEfGhIjKlMnOpQrStUv"

  private class FakeChoices(private val sheet: Sheet?) : TranscribeChoices({ null }, { "Pampa Notes" }) {
    val answers = CopyOnWriteArrayList<String>()
    val asked = CopyOnWriteArrayList<String>()
    override suspend fun sheet(jobId: String): Sheet? = sheet.also { asked += jobId }
    override suspend fun answer(sheet: Sheet, option: String): Boolean {
      answers += option
      return true
    }
  }

  private val price = TranscribeChoices.Sheet(
    "dev.pampa.pampanotes", jobId, "price_confirm", "decisione-di-prova",
    title = "Pampa Notes: prezzo sconosciuto",
    message = "Il prezzo di modello-di-prova su Mistral è sconosciuto.",
    options = listOf(
      TranscribeChoices.Option("confirm", "Trascrivi"),
      TranscribeChoices.Option("remember", "Non chiedere più"),
      TranscribeChoices.Option("cancel", "Annulla"),
    ),
  )

  @After fun clear() { app.transcribe = null }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  private fun open(uri: String = "pampai://transcribe/confirm/$jobId") =
    Robolectric.buildActivity(TranscribeChoiceActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse(uri))).setup()

  private fun waitAnswer(choices: FakeChoices) {
    val deadline = System.currentTimeMillis() + 5_000
    while (choices.answers.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
  }

  @Test fun priceSheetShowsChoicesAndAnswers() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open()
    idle()
    val dialog = ShadowAlertDialog.getLatestAlertDialog()
    assertEquals(listOf(jobId), choices.asked)
    assertEquals("Pampa Notes: prezzo sconosciuto", shadowOf(dialog).title.toString())
    assertEquals("Trascrivi", dialog.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
    assertEquals("Non chiedere più", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).text.toString())
    assertEquals("Annulla", dialog.getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
    assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured)
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
    idle()
    waitAnswer(choices)
    assertEquals(listOf("remember"), choices.answers)
    assertTrue(controller.get().isFinishing)
  }

  @Test fun backClosesWithoutAnswering() {
    val choices = FakeChoices(price)
    app.transcribe = choices
    val controller = open()
    idle()
    ShadowAlertDialog.getLatestAlertDialog().cancel()
    idle()
    assertTrue(controller.get().isFinishing)
    assertTrue(choices.answers.isEmpty())
  }

  @Test fun noPauseShowsNothing() {
    app.transcribe = FakeChoices(null)
    val controller = open()
    idle()
    assertNull(ShadowAlertDialog.getLatestAlertDialog())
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
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("pampai://transcribe/confirm/$jobId")).setPackage(app.packageName)
    val found = app.packageManager.queryIntentActivities(intent, 0)
    assertEquals(listOf(TranscribeChoiceActivity::class.java.name), found.map { it.activityInfo.name })
  }
}
