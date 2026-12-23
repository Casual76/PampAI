package dev.pampa.pampai.assist

import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationBroker
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowDialog

/**
 * Le finestre di conferma sopra le altre app: sono quelle di PampAI, nel suo tema, e tengono tutte le difese. Le prove usano
 * [AssistConfirmActivity]; la finestra e' la stessa per il consenso e per le foto ([FinestraActivity]), che hanno le loro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi", application = AssistTestApp::class)
class FinestraConfermaTest {

  @get:Rule val rule = createEmptyComposeRule()
  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()

  private object Sink : AiAssistSink {
    @Deprecated("non usato")
    override fun status(line: String, app: String?) = Unit
    override fun text(delta: String) = Unit
    override fun receipt(receipt: AiAssistReceipt) = Unit
    override fun awaitingConfirmation(): Boolean = true
    override fun confirmationDone() = Unit
  }

  private class Aperta(val finestra: FinestraVista, val controller: ActivityController<AssistConfirmActivity>, val esito: Deferred<ConfirmationOutcome>)

  private suspend fun CoroutineScope.apri(
    tool: String = "mail_crea_bozza",
    dettaglio: String = "A: anna@example.invalid",
    primaDiGuardare: () -> Unit = {},
  ): Aperta {
    val prima = app.confirmPresenter.presented.size
    val esito = async { app.confirmations.ask(Sink, "dev.pampa.mail.debug", "Pampa Mail", tool, "Oggetto: prova", dettaglio) }
    while (app.confirmPresenter.presented.size == prima) yield()
    val richiesta = app.confirmPresenter.presented.last()
    val controller = Robolectric.buildActivity(AssistConfirmActivity::class.java, AssistConfirmActivity.intent(app, richiesta.id, richiesta.token))
      .create().inPrimoPiano()
    primaDiGuardare()
    return Aperta(rule.ultimaFinestra()!!, controller, esito)
  }

  @Test
  fun isAPampaiWindowNotAnOldDialog() = runBlocking {
    val aperta = apri()
    assertNull(ShadowAlertDialog.getLatestAlertDialog())
    aperta.finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  @Test
  fun coveredTapDoesNotConfirm() = runBlocking {
    val aperta = apri()
    aperta.finestra.premiCoperto("Conferma")
    yield()
    assertFalse("un tocco con un'altra finestra davanti non conta", aperta.esito.isCompleted)
    assertTrue(aperta.finestra.isShowing)
    aperta.finestra.premiScoperto("Conferma")
    assertEquals(ConfirmationOutcome.CONFIRMED, aperta.esito.await())
  }

  @Test
  fun twoFastTapsCountAsTheFirst() = runBlocking {
    val aperta = apri()
    aperta.finestra.premiInsieme("Annulla", "Conferma")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  @Test
  fun expiredRequestClosesTheWindow() = runBlocking {
    app.confirmations = AssistConfirmationBroker(app.confirmPresenter, 300L, 150L)
    val aperta = apri()
    assertTrue(aperta.finestra.isShowing)
    aperta.esito.await()
    shadowOf(Looper.getMainLooper()).idle()
    assertFalse("scaduta: la finestra se ne va", aperta.finestra.isShowing)
    assertTrue(aperta.controller.get().isFinishing)
  }

  /** Il processo muore con la finestra aperta: quando Android la ricrea la richiesta non c'e' piu', e non si mostra niente. */
  @Test
  fun processDeathShowsAndConfirmsNothing() = runBlocking {
    val aperta = apri()
    val stato = Bundle()
    aperta.controller.saveInstanceState(stato)
    val intent = aperta.controller.get().intent
    assertNull("l'intent che resta non ha id ne' gettone", intent.extras)
    app.confirmations = AssistConfirmationBroker(app.confirmPresenter, CONFERMA_DI_PROVA_MILLIS, 150L)
    ShadowDialog.reset()
    val rinata = Robolectric.buildActivity(AssistConfirmActivity::class.java, intent).create(stato).inPrimoPiano().get()
    assertTrue(rinata.isFinishing)
    assertNull(rule.ultimaFinestra())
    assertFalse("nessuno ha detto di si'", aperta.esito.isCompleted)
    aperta.esito.cancel()
  }

  @Test
  fun rotationKeepsOneWindow() = runBlocking {
    val aperta = apri()
    aperta.controller.gira(Configuration.ORIENTATION_LANDSCAPE)
    val nuova = rule.ultimaFinestra()!!
    assertTrue(nuova.isShowing)
    assertFalse("quella di prima non resta sotto", nuova.dialog !== aperta.finestra.dialog && aperta.finestra.isShowing)
    assertFalse("girare il telefono non e' una risposta", aperta.esito.isCompleted)
    nuova.premi("Conferma")
    assertEquals(ConfirmationOutcome.CONFIRMED, aperta.esito.await())
  }

  /** Un testo lungo scorre: il nome dell'app e i tasti restano fermi a schermo. */
  @Test
  fun longTextKeepsNameAndButtonsOnScreen() = runBlocking {
    val aperta = apri(dettaglio = (1..80).joinToString("\n") { "Riga di prova numero $it" })
    val finestra = aperta.finestra
    val inVista = { listOf("Pampa Mail: conferma", "Annulla", "Conferma").forEach { finestra.nodo(it).assertIsDisplayed() } }
    inVista()
    val prima = rule.onNode(hasTestTag(FINESTRA_MESSAGGIO_TAG)).fetchSemanticsNode().positionInRoot.y
    repeat(3) { rule.onNode(hasTestTag(FINESTRA_MESSAGGIO_TAG)).performTouchInput { swipeUp(startY = 300f, endY = 0f) } }
    assertTrue("ha scorso", rule.onNode(hasTestTag(FINESTRA_MESSAGGIO_TAG)).fetchSemanticsNode().positionInRoot.y < prima)
    rule.waitForIdle()
    inVista()
    finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  /** Schermo bassissimo e testo al 200 %: coi tasti fermi i dettagli non si vedrebbero. Allora i tasti vengono dopo i dettagli. */
  @Test
  @Config(qualifiers = "w568dp-h280dp-land-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun questionComesBeforeTheButtonsWhenThereIsNoRoom() = runBlocking {
    RuntimeEnvironment.setFontScale(2f)
    val aperta = apri("mail_elimina", dettaglio = (1..12).joinToString("\n") { "Riga di prova numero $it" })
    val finestra = aperta.finestra
    finestra.nodo("Pampa Mail: conferma").assertIsDisplayed()
    val messaggio = rule.onNode(hasTestTag(FINESTRA_MESSAGGIO_TAG)).fetchSemanticsNode()
    val visto = messaggio.boundsInRoot.height
    assertTrue("almeno una riga intera dei dettagli: $visto", visto >= with(rule.density) { 20.sp.toPx() * 2 })
    finestra.tasto("Conferma").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(ConfirmationOutcome.CONFIRMED, aperta.esito.await())
  }

  @Test
  fun irreversibleActionHasTheDeleteColour() = runBlocking {
    val bozza = apri("mail_crea_bozza")
    val normale = bozza.finestra.colore("Conferma")
    bozza.finestra.premi("Annulla")
    bozza.esito.await()
    val elimina = apri("mail_elimina")
    val rosso = elimina.finestra.colore("Conferma")
    assertNotEquals(normale, rosso)
    assertTrue("$rosso", rosso.red > rosso.green * 1.5f && rosso.red > rosso.blue * 1.5f)
    assertNotEquals("il «no» resta normale", rosso, elimina.finestra.colore("Annulla"))
    elimina.finestra.premi("Annulla")
    elimina.esito.await()
    Unit
  }

  @Test
  fun irreversibleActionsAreRecognised() {
    listOf("mail_elimina", "mail_invia", "calendario_rimuovi_evento", "strumento_mai_visto", "mail_crea_e_invia").forEach {
      assertTrue(it, AzioniIrreversibili.contiene(it))
    }
    listOf("mail_crea_bozza", "mail_archivia", "appunti_aggiungi").forEach { assertFalse(it, AzioniIrreversibili.contiene(it)) }
  }

  /** Col telefono chiaro e PampAI scura la finestra e' scura, e il contrario. */
  @Test
  fun followsTheThemeChosenInPampai() = runBlocking {
    listOf(ThemeMode.DARK to true, ThemeMode.LIGHT to false).forEach { (tema, scritteChiare) ->
      app.theme = EngineSettings(themeMode = tema)
      val aperta = apri()
      assertEquals("$tema", scritteChiare, aperta.finestra.colore("Pampa Mail: conferma").luminance() > 0.5f)
      aperta.finestra.premi("Annulla")
      aperta.esito.await()
    }
  }

  /** Senza le impostazioni la finestra non aspetta all'infinito: si apre col tema di serie. */
  @Test
  fun opensEvenIfTheThemeNeverArrives() = runBlocking {
    app.themeNeverArrives = true
    val aperta = apri {
      assertNull("aspetta il tema", rule.ultimaFinestra())
      rule.mainClock.advanceTimeBy(600)
    }
    assertTrue(aperta.finestra.isShowing)
    aperta.finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  /** A telefono bloccato le finestre restano dietro lo schermo bloccato: nessuna chiede di starci sopra. */
  @Test
  fun noWindowShowsOverTheLockScreen() {
    val manifest = File("src/main/AndroidManifest.xml").readText()
    listOf("AssistGateActivity", "AssistConfirmActivity", "ConfermaFotoActivity", "ConfermaFotoInternaActivity", "TranscribeChoiceActivity").forEach { nome ->
      val activity = Regex("<activity[^>]*\\.$nome\"[^>]*>", RegexOption.DOT_MATCHES_ALL).find(manifest)!!.value
      assertFalse(nome, "showWhenLocked" in activity || "turnScreenOn" in activity)
    }
  }
}
