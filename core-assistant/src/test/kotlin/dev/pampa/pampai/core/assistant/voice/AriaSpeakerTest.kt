package dev.pampa.pampai.core.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.core.app.ApplicationProvider
import dev.pampa.pampai.core.assistant.remote.RemoteSwitches
import dev.pampa.pampai.core.assistant.settings.PampaiSettings
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.util.Collections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2, giro 1 di correzioni (D-1 del collaudo sull'emulatore) · «Leggi» restava «Ferma» dopo la prima lettura
 * dall'avvio: la voce del telefono, appena accesa, diceva ancora «sto parlando» (`isSpeaking`) dentro l'`onDone` dell'ultima
 * frase, e `speaking` restava vero per sempre. Qui il motore della voce e' finto e dice sempre «sto parlando»: `speaking` deve
 * seguire le frasi chieste e finite, non lui, e ogni frase lascia un segno (`signs`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AriaSpeakerTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private class Engine {
    val tts = mockk<TextToSpeech>(relaxed = true)
    val listener = slot<UtteranceProgressListener>()
    val ids: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile var init: TextToSpeech.OnInitListener? = null

    init {
      every { tts.setOnUtteranceProgressListener(capture(listener)) } returns TextToSpeech.SUCCESS
      every { tts.isSpeaking } returns true
      every { tts.setLanguage(any()) } returns TextToSpeech.LANG_AVAILABLE
      every { tts.speak(any<CharSequence>(), any(), any(), any<String>()) } answers { ids += arg<String>(3); TextToSpeech.SUCCESS }
    }
  }

  private fun speaker(engine: Engine): AriaSpeaker {
    val settings = mockk<PampaiSettingsStore>()
    every { settings.settings } returns MutableStateFlow(PampaiSettings())
    val remote = mockk<RemoteSwitches>()
    every { remote.flag(any()) } returns flowOf(false)
    return AriaSpeaker(context, mockk(relaxed = true), mockk(relaxed = true), settings, mockk(relaxed = true), remote).also { speaker ->
      speaker.ttsFactory = { _, listener -> engine.init = listener; engine.tts }
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!condition()) {
      check(System.currentTimeMillis() < deadline) { "non arriva: $what" }
      Thread.sleep(10)
    }
  }

  @Test
  fun speakingEndsWithTheLastSentence() {
    val engine = Engine()
    val speaker = speaker(engine)
    speaker.readAloud("Prima frase della prova. Seconda frase della prova.")
    waitFor("il motore della voce") { engine.init != null }
    engine.init!!.onInit(TextToSpeech.SUCCESS)
    waitFor("le due frasi") { engine.ids.size == 2 }
    assertTrue("in coda: parla", speaker.speaking.value)
    val (first, second) = engine.ids.toList()
    val events = engine.listener.captured
    val before = speaker.signs.value
    events.onStart(first)
    events.onDone(first)
    assertTrue("fra due frasi resta vero", speaker.speaking.value)
    events.onStart(second)
    events.onDone(second)
    assertFalse("finita l'ultima frase, falso: anche se il motore dice ancora «sto parlando»", speaker.speaking.value)
    assertEquals("un segno per ogni inizio e ogni fine", before + 4, speaker.signs.value)
  }

  /** Una frase fermata o fallita conta come finita; un `onDone` di una frase di prima di uno stop non rimette «parla». */
  @Test
  fun stoppedOrFailedSentencesEnd() {
    val engine = Engine()
    val speaker = speaker(engine)
    speaker.readAloud("Prima frase della prova. Seconda frase della prova.")
    waitFor("il motore della voce") { engine.init != null }
    engine.init!!.onInit(TextToSpeech.SUCCESS)
    waitFor("le due frasi") { engine.ids.size == 2 }
    val (first, second) = engine.ids.toList()
    val events = engine.listener.captured
    events.onStart(first)
    events.onStop(first, true)
    assertTrue(speaker.speaking.value)
    events.onError(second, TextToSpeech.ERROR_SYNTHESIS)
    assertFalse(speaker.speaking.value)
    speaker.stop()
    events.onStart(first)
    assertFalse("una frase vecchia non rimette «parla»", speaker.speaking.value)
  }
}
