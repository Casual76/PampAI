package dev.pampa.pampai.core.assistant.assist.foto

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.runtime.AssistantRequest
import dev.pampa.pampai.core.assistant.runtime.AssistantRuntime
import dev.pampa.pampai.core.assistant.runtime.ModelPickerState
import dev.pampa.pampai.core.assistant.runtime.ModelSelection
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import dev.pampa.pampai.core.assistant.runtime.QueuedRequest
import dev.pampa.pampai.core.assistant.service.AssistantNotifications
import dev.pampa.pampai.core.assistant.tools.Surface
import dev.pampa.pampai.core.assistant.voice.DualSttEngine
import dev.pampa.pampai.core.assistant.voice.SttState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeout
import org.junit.After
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
import org.robolectric.annotation.GraphicsMode

/**
 * F12.pampai.27a · Tappa 5: tre chat parallele, la quarta in coda, la sessione di sistema, le conferme di turno e gli
 * avvisi restano del tutto indipendenti dalla modifica delle foto; si condividono solo il tetto giornaliero AI-06 e il
 * registro dei consumi (`usage_events`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FotoConcorrenzaTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val kit = OspiteKit()

  private val stt = mockk<DualSttEngine>(relaxed = true).also {
    every { it.state } returns MutableStateFlow(SttState.Idle)
    every { it.micLevel } returns MutableStateFlow(MicLevel())
  }
  private val selection = mockk<ModelSelection>(relaxed = true).also {
    every { it.state } returns MutableStateFlow(ModelPickerState())
    every { it.activeAttempt } returns MutableStateFlow(null)
  }
  private val confirmations = PampaiConfirmationGate(
    dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate(),
    mockk(relaxed = true),
  )
  private val speaker = mockk<dev.pampa.pampai.core.assistant.voice.AriaSpeaker>(relaxed = true) {
    every { speaking } returns MutableStateFlow(false)
  }
  private val notifications = AssistantNotifications(context, kit.foto.preferenze)

  private val runtime = AssistantRuntime(
    context = context,
    settingsStore = mockk(relaxed = true) { every { settings } returns flowOf(AiSettings(speakReplies = false)) },
    modelSelection = selection,
    keyStore = mockk(relaxed = true),
    gate = confirmations,
    conversations = mockk(relaxed = true),
    stt = stt,
    speaker = speaker,
    usage = mockk(relaxed = true),
    budgets = mockk(relaxed = true),
    notifications = notifications,
    voiceConfirmation = dev.pampa.pampai.core.assistant.voice.VoiceConfirmation(stt, speaker),
  )

  @After
  fun chiudi() {
    runtime.scope.cancel()
    kit.close()
  }

  private fun inviaChat(id: Long, surface: Surface = Surface.APP) {
    if (surface == Surface.APP) runtime.selectConversation(id) else runtime.selectSessionConversation(id)
    runtime.submit(AssistantRequest(id, "domanda chat $id", AskMode.TEXT, surface = surface))
  }

  private fun prendiTurno(id: Long): Pair<QueuedRequest, Job> {
    val queued = checkNotNull(runtime.takePendingRequest()) { "attesa chat $id" }
    assertEquals(id, queued.request.conversationId)
    val job = Job()
    assertTrue(runtime.attach(queued.token, job))
    return queued to job
  }

  @Test
  fun treChatSessioneEFotoIndipendenti() = kit.prova {
    foto.gemini()
    foto.geminiRisponde()
    foto.rispondi(FotoKit.percorso(FotoKit.CHAT), corpo = FotoKit.CHAT_GEMINI)
    val p = accendi()
    consenti(p, GALLERY)
    p.foglio.subito = null

    // 1. Tre chat attive, quarta in attesa, sessione di sistema e conferma di turno sulla chat 1.
    inviaChat(1L)
    val chat1 = prendiTurno(1L)
    inviaChat(2L)
    val chat2 = prendiTurno(2L)
    inviaChat(3L)
    val chat3 = prendiTurno(3L)
    inviaChat(4L) // quarta chat in attesa di un posto
    assertNull("tre chat occupano tutti i posti app", runtime.takePendingRequest())
    inviaChat(5L, surface = Surface.SESSION)
    val sessione = prendiTurno(5L)

    runtime.selectConversation(1L)
    val confermaChat1 = runtime.scope.async(chat1.second) { runtime.withTurn(chat1.first) { confirmations.ask("chiama", "Chiama finto", null) } }
    val attesaChat1 = withTimeout(3_000) { runtime.pendingConfirmation.filterNotNull().first() }
    assertEquals("Chiama finto", attesaChat1.title)

    // Avvisi chat e foto su canali e ID separati: non si sovrascrivono.
    val avvisoChat = notifications.progress(3)
    assertEquals("Rispondo in 3 chat", avvisoChat.extras.getCharSequence(Notification.EXTRA_TEXT))
    val avvisoFotoWorker = ModificaFotoWorker.avviso(context)
    assertNotEquals(AssistantNotifications.PROGRESS_ID, ModificaFotoWorker.AVVISO)
    assertNotEquals(AssistantNotifications.RESULT_ID, ModificaFotoWorker.AVVISO)
    assertNotEquals(AssistantNotifications.CHANNEL_ID, avvisoFotoWorker.channelId)
    assertNotEquals(AssistantNotifications.REPLIES_CHANNEL_ID, avvisoFotoWorker.channelId)
    assertNotEquals(AssistantNotifications.CHANNEL_ID, NotificheFoto.CANALE_CONFERME)
    assertNotEquals(AssistantNotifications.REPLIES_CHANNEL_ID, NotificheFoto.CANALE_CONFERME)

    // 2. Mentre le 3 chat + 4ª in attesa + sessione + conferma turno sono vive, parte una modifica foto di Gallery.
    val op1 = AiAssistImageEdit.newOpId()
    assertNull(modifica(op1).rifiuto())
    finche("domanda foto 1") { p.foglio.domande.size == 1 && stato(op1).inAttesa }
    // La conferma foto e' indipendente dalla conferma di turno e dal conteggio delle chat in corso.
    assertEquals("Chiama finto", runtime.pendingConfirmation.value?.title)
    assertEquals(4, runtime.runningCount.value) // 3 app + 1 sessione, mai 5
    assertTrue("nessuna foto nella ReplyInbox", runtime.replies.unread.value.isEmpty())

    assertTrue(p.rispondi(true))
    val esito1 = finita(op1)
    assertNotNull("la modifica foto finisce mentre le chat girano", esito1.risultato)
    assertFalse("la conferma di chat 1 e' ancora aperta", confermaChat1.isCompleted)
    assertTrue("le 3 chat e la sessione sono ancora attive", listOf(chat1, chat2, chat3, sessione).all { it.second.isActive })
    assertTrue("nessuna foto in ReplyInbox", runtime.replies.unread.value.isEmpty())
    assertTrue("nessuna foto in assist_history", p.senzaStoria())

    // 3. Una seconda modifica foto aspetta il sì mentre arriva «Ferma tutto» delle chat (runtime.cancelAll): la foto resta viva!
    val op2 = AiAssistImageEdit.newOpId()
    assertNull(modifica(op2).rifiuto())
    finche("domanda foto 2") { p.foglio.domande.size == 2 && stato(op2).inAttesa }
    runtime.cancelAll()
    withTimeout(3_000) { confermaChat1.join() }
    assertTrue("cancelAll ferma la conferma di chat 1", confermaChat1.isCancelled)
    assertNull("nessuna conferma chat rimasta", runtime.pendingConfirmation.value)
    assertTrue("tutte le 3 chat e la sessione sono fermate", listOf(chat1, chat2, chat3, sessione).all { it.second.isCancelled })
    listOf(chat1, chat2, chat3, sessione).forEach { runtime.detach(it.second) }
    assertTrue("«Ferma tutto» delle chat non ferma le conferme foto", p.conferme.attive.value.isNotEmpty())
    assertTrue(p.rispondi(true))
    assertNotNull("la seconda modifica foto finisce anche dopo cancelAll delle chat", finita(op2).risultato)

    // 4. L'unico coordinamento condiviso sono tetto giornaliero AI-06 e consumi (`usage_events`).
    // Due modifiche foto sono gia' state contate (2/4); due chat completano i 4 posti del giorno.
    p.p.tetto.setDailyRequestCap(4)
    p.p.chat(ProviderId.GEMINI)
    p.p.chat(ProviderId.GEMINI)
    val terza = modifica(AiAssistImageEdit.newOpId())
    assertEquals("il tetto giornaliero AI-06 condiviso ferma la terza modifica", AiAssistError.LimitReached, terza.rifiuto())
    assertEquals("2 invii foto + 2 invii chat sul server finto", 4, foto.arrivate.size)
    val fotoConsumi = foto.consumi().filter { it.kind == RicevuteFoto.CONSUMO }
    assertEquals(2, fotoConsumi.size)
    assertTrue("nessuna conversazione creata dalle foto", foto.db.conversations().latest() == null)
    assertTrue("nessun ricordo creato dalle foto", foto.db.memories().listAll().isEmpty())
  }
}
