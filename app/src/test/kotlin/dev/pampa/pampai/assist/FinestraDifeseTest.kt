package dev.pampa.pampai.assist

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.pampa.pampai.core.assistant.assist.AssistPendingConfirmation
import dev.pampa.pampai.core.assistant.assist.texts.TestoDiAltri
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

/** Le difese delle finestre di conferma: chi chiede e che cosa vuole restano in vista, e niente si decide per sbaglio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi", application = AssistTestApp::class)
class FinestraDifeseTest {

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

  private class Aperta(val controller: ActivityController<AssistConfirmActivity>, val esito: Deferred<ConfirmationOutcome>)

  private suspend fun CoroutineScope.apri(titolo: String = "Crea bozza: prova", dettaglio: String? = "A: anna@example.invalid"): Aperta {
    val prima = app.confirmPresenter.presented.size
    val esito = async { app.confirmations.ask(Sink, "dev.pampa.mail.debug", "Pampa Mail", "mail_crea_bozza", titolo, dettaglio) }
    while (app.confirmPresenter.presented.size == prima) yield()
    val richiesta = app.confirmPresenter.presented.last()
    return Aperta(
      Robolectric.buildActivity(AssistConfirmActivity::class.java, AssistConfirmActivity.intent(app, richiesta.id, richiesta.token)).create().inPrimoPiano(),
      esito,
    )
  }

  /** Un tocco fuori, sopra l'app in cui si stava scrivendo, non decide niente. */
  @Test
  fun tapOutsideDoesNothing() = runBlocking {
    val aperta = apri()
    val finestra = rule.ultimaFinestra()!!
    finestra.toccaFuori()
    yield()
    assertFalse(aperta.esito.isCompleted)
    assertTrue(finestra.isShowing)
    finestra.premi("Conferma")
    assertEquals(ConfirmationOutcome.CONFIRMED, aperta.esito.await())
  }

  /** Indietro mentre si legge ancora il tema: la finestra non c'e', ma vale «no» lo stesso. */
  @Test
  fun backBeforeTheThemeMeansNo() = runBlocking {
    app.themeNeverArrives = true
    val aperta = apri()
    aperta.controller.get().onBackPressedDispatcher.onBackPressed()
    assertEquals("ha risposto, non e' scaduta", ConfirmationOutcome.REJECTED, withTimeout(3_000) { aperta.esito.await() })
    assertTrue(aperta.controller.get().isFinishing)
  }

  /** Schermo bassissimo e testo al 200 %: scorsa la domanda fino a «Conferma», chi chiede e che cosa vuole sono ancora li'. */
  @Test
  @Config(qualifiers = "w568dp-h280dp-land-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun nameAndActionStayWhileConfirming() = runBlocking {
    RuntimeEnvironment.setFontScale(2f)
    val aperta = apri(dettaglio = (1..12).joinToString("\n") { "Riga di prova numero $it" })
    val finestra = rule.ultimaFinestra()!!
    finestra.tasto("Conferma").performScrollTo().assertIsDisplayed()
    finestra.nodo("Pampa Mail: conferma").assertIsDisplayed()
    finestra.nodo("Crea bozza: prova").assertIsDisplayed()
    assertEquals("come nella finestra di sempre", listOf("Conferma", "Annulla"), finestra.tasti)
    finestra.tasto("Annulla").performScrollTo()
    finestra.nodo("Pampa Mail: conferma").assertIsDisplayed()
    finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  /** Torna lo spazio (la tastiera di sotto si chiude): la finestra torna quella di sempre. */
  @Test
  @Config(qualifiers = "w568dp-h860dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun roomComingBackIsMeasuredAgain() {
    RuntimeEnvironment.setFontScale(2f)
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    var alta by mutableStateOf(false)
    val finestra = Finestra(
      titolo = "Pampa Mail: conferma", messaggio = (1..6).joinToString("\n") { "Riga di prova numero $it" },
      tasti = listOf(Finestra.Tasto("Annulla") {}, Finestra.Tasto("Conferma") {}),
    ) {}
    val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().inPrimoPiano().get()
    activity.setContent {
      val vera = LocalWindowInfo.current
      val finta = object : WindowInfo by vera {
        override val containerSize: IntSize get() = IntSize(568 * 2, (if (alta) 860 else 280) * 2)
      }
      CompositionLocalProvider(LocalWindowInfo provides finta) { PampaiTheme(EngineSettings()) { FinestraConferma(finestra) } }
    }
    val vista = rule.ultimaFinestra()!!
    vista.nodo("Pampa Mail: conferma").assertIsDisplayed()
    assertNotEquals("bassa: i tasti stanno in fondo ai dettagli", (420 - 28) * 2f, vista.tasto("Conferma").fetchSemanticsNode().size.width.toFloat(), 2f)
    rule.runOnUiThread { alta = true }
    rule.waitForIdle()
    vista.tasto("Conferma").assertIsDisplayed()
    vista.tasto("Annulla").assertIsDisplayed()
    val intero = vista.messaggio
    assertTrue(intero, "numero 6" in intero)
    val fondo = vista.tasto("Conferma").fetchSemanticsNode().boundsInRoot
    val testo = rule.onNode(hasTestTag(FINESTRA_MESSAGGIO_TAG)).fetchSemanticsNode()
    assertEquals("il messaggio si vede tutto", testo.size.height.toFloat(), testo.boundsInRoot.height, 1f)
    assertTrue(fondo.top > testo.boundsInRoot.bottom - 1f)
    // I tasti di FluidAlert stanno a 14 dp dai bordi; quelli in fondo ai dettagli hanno i margini del testo.
    assertEquals("sono di nuovo i tasti della finestra", (420 - 28) * 2f, fondo.width, 2f)
  }

  /** Caratteri che non si vedono o che girano la scrittura, e righe vuote a perdita d'occhio, non arrivano allo schermo. */
  @Test
  fun hiddenCharactersNeverReachTheScreen() = runBlocking {
    val aperta = apri(titolo = "Crea bozza:\u202E avorp\u2066\u200B\n\n\n\n\n\n\n\n\nfine", dettaglio = "A: anna\u200B@example.invalid" + "\n".repeat(40) + "Cc: bruno@example.invalid")
    val finestra = rule.ultimaFinestra()!!
    val scritto = finestra.messaggio
    assertFalse(scritto, scritto.any { it.category == CharCategory.FORMAT })
    assertFalse("righe vuote", Regex("\n{3,}").containsMatchIn(scritto))
    assertTrue(scritto, "anna@example.invalid" in scritto && "bruno@example.invalid" in scritto)
    assertTrue("si dice che qualcosa non si vede", TestoDiAltri.AVVISO_NASCOSTI in scritto)
    finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  /** Nomi inglesi, sostantivi, trattini e maiuscole interne: nel dubbio il tasto e' rosso. */
  @Test
  fun seriousActionsAreRedWhateverTheName() {
    listOf(
      "create_and_send", "save_and_send", "create_payment", "rename_and_delete", "crea_condivisione", "crea_link_pubblico", "crea_bonifico",
      "crea_invio", "salva_sovrascrivendo", "segna_spam", "sposta_cestino", "creaEInvia", "crea-invia", "createAndSend", "HTTPDeleteCreate",
    ).forEach { assertTrue(it, AzioniIrreversibili.contiene(it)) }
    listOf("mail_crea_bozza", "mail_archivia", "appunti_aggiungi", "calendario_crea_evento", "note-aggiungi-pagina", "creaBozza", "append_note").forEach {
      assertFalse(it, AzioniIrreversibili.contiene(it))
    }
  }

  @Test
  fun unlockHandoffSurvivesRotation() {
    val info: ActivityInfo = app.packageManager.getActivityInfo(ComponentName(app, SbloccaPrimaActivity::class.java), 0)
    assertTrue(info.configChanges and ActivityInfo.CONFIG_ORIENTATION != 0 && info.configChanges and ActivityInfo.CONFIG_SCREEN_SIZE != 0)
  }

  /** Con un'altra finestra davanti nessun tasto vale, nemmeno «Annulla» e nemmeno quelli in fondo a una finestra bassa. */
  @Test
  fun coveredTapsNeverCount() = runBlocking {
    val aperta = apri()
    assertTrue("anche l'Activity sotto", aperta.controller.get().window.decorView.filterTouchesWhenObscured)
    val finestra = rule.ultimaFinestra()!!
    listOf("Annulla", "Conferma").forEach { finestra.premiCoperto(it) }
    yield()
    assertFalse(aperta.esito.isCompleted)
    finestra.premiScoperto("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  @Test
  @Config(qualifiers = "w568dp-h280dp-land-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun coveredTapsNeverCountOnALowScreen() = runBlocking {
    RuntimeEnvironment.setFontScale(2f)
    val aperta = apri(dettaglio = (1..12).joinToString("\n") { "Riga di prova numero $it" })
    val finestra = rule.ultimaFinestra()!!
    finestra.tasto("Conferma").performScrollTo()
    finestra.premiCoperto("Conferma")
    yield()
    assertFalse(aperta.esito.isCompleted)
    finestra.premiScoperto("Conferma")
    assertEquals(ConfirmationOutcome.CONFIRMED, aperta.esito.await())
  }

  /** Il tasto Esc di una tastiera vera e' Indietro. */
  @Test
  fun escapeMeansNo() = runBlocking {
    val aperta = apri()
    rule.ultimaFinestra()!!.esc()
    assertEquals("ha risposto, non e' scaduta", ConfirmationOutcome.REJECTED, withTimeout(3_000) { aperta.esito.await() })
  }

  private fun FinestraVista.esc() {
    rule.runOnUiThread { listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { radice.dispatchKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_ESCAPE)) } }
    rule.waitForIdle()
  }

  /**
   * Indietro, Esc e «Annulla» dicono «no» una volta sola, anche se arrivano di fila; un tocco fuori mai. Esc anche con un tasto
   * gia' scelto da tastiera: Compose lo userebbe per spostare il fuoco, e servirebbe premerlo due volte.
   */
  @Test
  fun everyWayOutIsOneNo() {
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    var modo: InputModeManager? = null
    val vie = mapOf<String, FinestraVista.() -> Unit>(
      "Indietro" to { indietro() },
      "Esc" to { esc() },
      "Esc da un tasto" to {
        rule.runOnUiThread { modo!!.requestInputMode(InputMode.Keyboard) }
        tasto("Conferma").requestFocus().assertIsFocused()
        esc()
      },
      "Annulla" to { premi("Annulla") },
    )
    vie.forEach { (via, prima) ->
      var no = 0
      val finestra = Finestra(
        titolo = "Pampa Mail: conferma", messaggio = "Riga di prova",
        tasti = listOf(Finestra.Tasto("Annulla") { no++ }, Finestra.Tasto("Conferma") { no += 100 }),
        avviso = { modo = LocalInputModeManager.current },
      ) { no++ }
      val controller = Robolectric.buildActivity(ComponentActivity::class.java).create().inPrimoPiano()
      controller.get().setContent { PampaiTheme(EngineSettings()) { FinestraConferma(finestra) } }
      val vista = rule.ultimaFinestra()!!
      vista.toccaFuori()
      assertEquals("tocco fuori", 0, no)
      vista.prima()
      assertEquals(via, 1, no)
      vista.indietro()
      vista.esc()
      assertEquals("$via, poi Indietro ed Esc", 1, no)
      controller.pause().stop().destroy()
    }
  }

  /** Due richieste insieme: una finestra alla volta, e il sì alla prima non vale per la seconda. */
  @Test
  fun twoRequestsAreAnsweredOneByOne() = runBlocking {
    val prima = apri(titolo = "Crea bozza: prima")
    val seconda = async { app.confirmations.ask(Sink, "dev.pampa.mail.debug", "Pampa Mail", "mail_crea_bozza", "Crea bozza: seconda", null) }
    yield()
    assertEquals("la seconda aspetta", 1, app.confirmPresenter.presented.size)
    rule.ultimaFinestra()!!.premi("Conferma")
    assertEquals(ConfirmationOutcome.CONFIRMED, prima.esito.await())
    while (app.confirmPresenter.presented.size == 1) yield()
    assertFalse(seconda.isCompleted)
    val richiesta = app.confirmPresenter.presented.last()
    Robolectric.buildActivity(AssistConfirmActivity::class.java, AssistConfirmActivity.intent(app, richiesta.id, richiesta.token)).create().inPrimoPiano()
    val finestra = rule.ultimaFinestra()!!
    finestra.nodo("Crea bozza: seconda").assertIsDisplayed()
    finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, seconda.await())
  }

  /** Il tema cambia mentre la finestra e' aperta (una scelta in PampAI su schermo diviso): la finestra lo segue. */
  @Test
  fun openWindowFollowsTheTheme() = runBlocking {
    app.theme = EngineSettings(themeMode = ThemeMode.LIGHT)
    val aperta = apri()
    val finestra = rule.ultimaFinestra()!!
    assertTrue(finestra.colore("Pampa Mail: conferma").luminance() < 0.5f)
    app.theme = EngineSettings(themeMode = ThemeMode.DARK)
    rule.waitForIdle()
    assertTrue(finestra.colore("Pampa Mail: conferma").luminance() > 0.5f)
    finestra.premi("Annulla")
    assertEquals(ConfirmationOutcome.REJECTED, aperta.esito.await())
  }

  /** La notifica di ripiego ha gli stessi tasti della finestra: anche li' il testo arriva pulito. */
  @Test
  fun fallbackNotificationIsCleanToo() {
    AndroidAssistConfirmationPresenter(app).showFallbackNotification(
      AssistPendingConfirmation(7L, "gettone-di-prova", "dev.pampa.mail.debug", "Pampa Mail", "mail_crea_bozza", "Crea\u202E bozza", "A: anna\u200B@example.invalid"),
    )
    val notifica = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
    val scritte = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT).map { notifica.extras.getCharSequence(it).toString() }
    assertTrue("$scritte", scritte.none { testo -> testo.any { it.category == CharCategory.FORMAT } })
    assertTrue(scritte.last(), TestoDiAltri.AVVISO_NASCOSTI in scritte.last())
  }

  @Test
  fun cleaningKeepsTheRealWords() {
    val normale = "A: anna@example.invalid\n\nCiao Bruno, a domani 👩‍🔬 ❤️!"
    TestoDiAltri.di(normale).let { assertEquals(normale, it.testo); assertFalse(it.nascosti) }
    TestoDiAltri.di("impagina\u00ADzione").let { assertEquals("impaginazione", it.testo); assertFalse("un testo impaginato non inganna", it.nascosti) }
    TestoDiAltri.di("a\u2028\u00A0\u2029 \r\n\t\nb" + " ".repeat(200) + "c").let { assertEquals("a\n\nb c", it.testo); assertFalse(it.nascosti) }
    listOf("a\u202Eb", "a\u2067b", "a\u200Bb", "a\u200Db", "a\u3164b", "a\u0007b", "a\uE000b", "a\uDB40\uDC41b").forEach {
      val pulito = TestoDiAltri.di(it)
      assertEquals("ab", pulito.testo)
      assertTrue(it.map(Char::code).toString(), pulito.nascosti)
    }
  }
}
