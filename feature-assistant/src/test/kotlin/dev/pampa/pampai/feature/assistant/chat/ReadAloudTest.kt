package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.voice.AriaVoiceLog
import dev.pampa.pampai.core.assistant.voice.PlainText
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 4, § 9.3) · «Leggi ad alta voce» dalla chat, con la voce finta del runtime: il testo letto senza il
 * codice, il tasto che diventa «Ferma la lettura» solo su quella risposta, la fine, e chi ferma la lettura (il tasto, «Zitta»,
 * una domanda nuova, un'altra conversazione, un'altra risposta, l'uscita dall'app; la rotazione no).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReadAloudTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val log = mutableListOf<String>()

  @After fun reset() {
    AriaVoiceLog.sink = null
  }

  private val code = "Ecco come si fa.\n\n```python\nprint('ciao')\nprint('mondo')\n```\n\nE `ls -la` in linea."

  private fun fixture(): ChatVmFixture = ChatVmFixture(context).also { f ->
    AriaVoiceLog.sink = { log += it }
    every { f.runtime.readAloud(any()) } answers { PlainText.reading(firstArg()) }
    every { f.runtime.readsWithCloud } returns false
    f.messages.value = listOf(
      ChatVmFixture.question(100, "Domanda 0"),
      ChatVmFixture.answer(101, 100, code),
      ChatVmFixture.question(102, "Domanda 1").copy(parentId = 101L),
      ChatVmFixture.answer(103, 102, "Seconda risposta da leggere."),
    )
  }

  private fun app(f: ChatVmFixture) = @androidx.compose.runtime.Composable {
    PampaiTheme(EngineSettings()) {
      SessionModalRoot(1L) {
        ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
      }
    }
  }

  private fun show(f: ChatVmFixture) {
    rule.setContent(app(f))
    rule.waitForIdle()
  }

  private fun open(text: String) {
    rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
  }

  /** § 9.3.1 · «Leggi» passa alla voce il testo di `forReading`: nessuna riga del blocco di codice, la frase al suo posto. */
  @Test
  fun readsWithoutTheCode() {
    val reading = PlainText.reading(code)
    assertEquals(1, reading.codeBlocks)
    assertTrue(reading.text, PlainText.CODE_SENTENCE in reading.text)
    assertTrue("il codice in linea si legge", "ls -la" in reading.text)
    assertTrue("niente righe del blocco", reading.text.lines().none { "print(" in it })
    val f = fixture()
    show(f)
    open("Ecco come si fa")
    rule.onNodeWithContentDescription(READ_LABEL).performClick()
    rule.waitForIdle()
    verify { f.runtime.readAloud(code) }
    assertEquals(101L, f.vm.reading.value)
    assertEquals("inizio risposta=101 frasi=${reading.sentences.size} codice_saltato=1", log.single())
  }

  /**
   * F12.pampai.6b3 (§ 7, nota 6 della verifica 3 della `.6b2`) · Una risposta fermata con un `[[segue:Fa` tagliato in coda:
   * alla voce va il testo di «Copia», senza «segue». Una riuscita passa com'e'.
   */
  @Test
  fun stoppedAnswerReadsWithoutMarkers() {
    val f = fixture()
    val read = mutableListOf<String>()
    every { f.runtime.readAloud(capture(read)) } answers { PlainText.reading(firstArg()) }
    val stopped = ChatVmFixture.answer(105, 104, "Ecco la prima metà della risposta.\n\n[[segue:Fa", status = dev.pampa.pampai.core.assistant.db.MessageStatus.CANCELLED)
    f.vm.readAloud(stopped)
    assertEquals("Ecco la prima metà della risposta.", read.last())
    assertTrue("niente «segue» nella voce", "segue" !in PlainText.reading(read.last()).text)
    val long = "Risposta. [[segue:" + "🌱".repeat(60)
    f.vm.readAloud(stopped.copy(text = long))
    assertEquals("Risposta.", read.last())
    f.vm.readAloud(ChatVmFixture.answer(107, 106, long))
    assertEquals("una riuscita non viene ritagliata", long, read.last())
    f.vm.readAloud(ChatVmFixture.answer(101, 100, code))
    assertEquals("una riuscita com'e'", code, read.last())
  }

  /** § 9.3.2–3 · Il tasto diventa «Ferma la lettura» solo su quella risposta; il tocco ferma; «Zitta» ferma; la fine lo rimette. */
  @Test
  fun stopButtonOnlyOnThatAnswer() {
    val f = fixture()
    show(f)
    open("Seconda risposta")
    rule.onNodeWithContentDescription(READ_LABEL).performClick()
    rule.waitForIdle()
    rule.onNodeWithContentDescription(STOP_READING_LABEL).assertExists()
    open("Ecco come si fa")
    rule.onNodeWithContentDescription(READ_LABEL).assertExists()
    open("Seconda risposta")
    rule.onNodeWithContentDescription(STOP_READING_LABEL).performClick()
    rule.waitForIdle()
    verify { f.runtime.stopSpeaking() }
    assertNull(f.vm.reading.value)
    rule.onNodeWithContentDescription(READ_LABEL).performClick()
    rule.waitForIdle()
    f.vm.stopSpeaking()
    rule.waitForIdle()
    assertNull("«Zitta» nel campo ferma", f.vm.reading.value)
    rule.onNodeWithContentDescription(READ_LABEL).assertExists()
    assertEquals(listOf("fermata motivo=tasto", "fermata motivo=campo"), log.filter { it.startsWith("fermata") })
  }

  /** § 9.3.3 · La voce finisce (vero, poi falso e silenzio): il tasto torna «Leggi». */
  @Test
  fun endOfVoiceRestoresRead() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val f = fixture()
      var pause = kotlinx.coroutines.CompletableDeferred<Unit>()
      f.vm.readingPause = { pause.await() }
      f.vm.readAloud(f.messages.value[3])
      f.speaking.value = true
      f.speaking.value = false
      assertEquals("una pausa fra due frasi non e' la fine", 103L, f.vm.reading.value)
      f.speaking.value = true
      assertEquals(103L, f.vm.reading.value)
      f.speaking.value = false
      pause.complete(Unit)
      assertNull(f.vm.reading.value)
      assertEquals("fine", log.last())
    } finally {
      Dispatchers.resetMain()
    }
  }

  /** § 9.3.4 · Una domanda nuova, una variante, un'altra conversazione, «Leggi» su un'altra risposta fermano o spostano la lettura. */
  @Test
  fun questionsAndSwitchesStopReading() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val f = fixture()
      val second = f.messages.value[3]
      f.vm.readAloud(second)
      kotlinx.coroutines.runBlocking { f.vm.send("Un'altra domanda") }
      assertNull("una domanda nuova", f.vm.reading.value)
      f.vm.readAloud(second)
      f.vm.regenerate(second)
      assertNull("Rigenera", f.vm.reading.value)
      f.vm.readAloud(second)
      f.vm.readAloud(f.messages.value[1])
      assertEquals("«Leggi» su un'altra prende il posto", 101L, f.vm.reading.value)
      f.vm.open(7L)
      assertNull("un'altra conversazione", f.vm.reading.value)
      assertEquals(listOf("fermata motivo=domanda", "fermata motivo=domanda", "fermata motivo=altra", "fermata motivo=altra"), log.filter { it.startsWith("fermata") })
    } finally {
      Dispatchers.resetMain()
    }
  }

  /**
   * § 9.3.4 (D-3) · Sulla pagina vera: la rotazione (`ActivityScenario.recreate()`) non ferma la lettura; la chat portata a
   * `CREATED` (Home, schermo spento) si'.
   */
  @Test
  fun rotationKeepsReadingStopEnds() {
    val f = fixture()
    show(f)
    open("Seconda risposta")
    rule.onNodeWithContentDescription(READ_LABEL).performClick()
    rule.waitForIdle()
    rule.activityRule.scenario.recreate()
    rule.activityRule.scenario.onActivity { activity -> activity.setContent(content = app(f)) }
    rule.waitForIdle()
    assertEquals("la rotazione non ferma", 103L, f.vm.reading.value)
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    assertNull("uscendo dall'app si ferma", f.vm.reading.value)
    assertEquals("fermata motivo=uscita", log.last())
  }

  /** Giro 1 di correzioni (nota 11 dell'interfaccia) · Il microfono ferma «Leggi» subito, col motivo «domanda». */
  @Test
  fun micStopsReadingAtOnce() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val f = fixture()
      f.vm.readAloud(f.messages.value[3])
      f.speaking.value = true
      f.vm.startVoice()
      assertNull("«Ferma» torna «Leggi» al tocco sul microfono", f.vm.reading.value)
      verify { f.runtime.stopSpeaking() }
      assertEquals("fermata motivo=domanda", log.last())
    } finally {
      Dispatchers.resetMain()
    }
  }

  /**
   * Giro 1 di correzioni (D-1 del collaudo) · La voce dice «sto parlando» e poi non da' piu' segni (nel collaudo: la prima
   * lettura dopo l'avvio, «Ferma» per piu' di 90 s): il paracadute zittisce, rimette «Leggi» e scrive `fermata motivo=altra`.
   * Ogni segno della voce (una frase che comincia o finisce, un cambio di «sta parlando») lo fa ripartire.
   */
  @Test
  fun stalledVoiceGivesUp() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val f = fixture()
      val waits = mutableListOf<Long>()
      val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
      f.vm.readingStallWait = { millis -> waits += millis; gate.await() }
      f.vm.readAloud(f.messages.value[3])
      f.speaking.value = true
      f.voiceSigns.value = 1L
      assertEquals("riparte a ogni segno", listOf(30_000L, 30_000L, 30_000L), waits)
      assertEquals(103L, f.vm.reading.value)
      gate.complete(Unit)
      assertNull("il tasto torna «Leggi»", f.vm.reading.value)
      assertEquals("fermata motivo=altra", log.last())
      verify { f.runtime.stopSpeaking() }
    } finally {
      Dispatchers.resetMain()
    }
  }

  /** § 9.3.5 · Se la voce non parte entro 5 s (telefono) o 15 s (cloud), il tasto torna. */
  @Test
  fun voiceThatNeverStartsGivesUp() {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
      val waits = mutableListOf<Long>()
      val f = fixture()
      val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
      f.vm.readingStartWait = { millis -> waits += millis; gate.await() }
      f.vm.readAloud(f.messages.value[3])
      every { f.runtime.readsWithCloud } returns true
      f.vm.readAloud(f.messages.value[1])
      assertEquals(listOf(5_000L, 15_000L), waits)
      gate.complete(Unit)
      assertNull(f.vm.reading.value)
    } finally {
      Dispatchers.resetMain()
    }
  }
}
