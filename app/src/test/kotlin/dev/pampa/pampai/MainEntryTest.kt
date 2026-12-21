package dev.pampa.pampai

import android.content.Intent
import android.os.BadParcelableException
import android.os.Bundle
import dev.pampa.pampai.assist.AssistTestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a1 · C10: l'Activity di passaggio dell'assistenza riporta PampAI alla home (`Target.Home`) anche quando
 * davanti c'e' Profilo, Impostazioni, Memoria o Consumi. [MainActivity.entryOf] legge [MainActivity.EXTRA_HOME], lo toglie
 * dall'intent (una rotazione non lo ripete) e ne fa una richiesta che apre solo la home.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
class MainEntryTest {

  @Test fun newTaskAndLiveTask() {
    val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    task.created(MainActivity.entryOf(launcher))
    assertTrue(task.pending.value?.newChat == true)
    task.consume(task.pending.value!!.stamp)
    task.created(MainActivity.entryOf(launcher))
    assertNull(task.pending.value)
    task.accept(MainActivity.entryOf(launcher))
    assertNull(task.pending.value)
    val reopened = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    reopened.created(MainActivity.entryOf(launcher))
    assertTrue(reopened.pending.value?.newChat == true)
  }

  @Test fun notificationTargetWinsOnLaunch() {
    val task = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())
    val intent = Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, 34L)
    task.created(MainActivity.entryOf(intent))
    assertEquals(34L, task.pending.value?.conversationId)
    assertFalse(task.pending.value!!.newChat)
    assertNull(MainActivity.entryOf(intent))
  }

  @Test fun unsentNotificationOpensDraftOnce() {
    val intent = Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, -345L)
    assertEquals(-345L, MainActivity.entryOf(intent)?.conversationId)
    assertNull(MainActivity.entryOf(intent))
    assertNull(MainActivity.entryOf(Intent(Intent.ACTION_MAIN).putExtra(
      dev.pampa.pampai.core.assistant.service.AssistantNotifications.EXTRA_CONVERSATION, -1L)))
  }

  @Test fun restoredTaskKeepsChatOnlyInSameProcess() {
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(null)
    first.consume(first.pending.value!!.stamp)
    val restored = EntryHolderViewModel(state)
    restored.created(null)
    assertNull(restored.pending.value)
    val explicit = EntryHolderViewModel(state)
    explicit.created(MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_NEW, true)))
    assertTrue(explicit.pending.value!!.newChat)
    val old = androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" })
    val restarted = EntryHolderViewModel(old)
    restarted.created(null)
    assertTrue(restarted.pending.value!!.newChat)
  }

  @Test
  fun homeExtraIsReadAndRemoved() {
    val intent = Intent().putExtra(MainActivity.EXTRA_HOME, true)
    val entry = MainActivity.entryOf(intent)
    assertNotNull("la home e' una richiesta", entry)
    entry!!
    assertTrue(entry.home)
    assertNull(entry.conversationId)
    assertFalse(entry.newChat)
    assertFalse(entry.last)
    assertFalse(entry.voice)
    assertNull(entry.sharedText)
    assertTrue(entry.sharedUris.isEmpty())
    assertFalse("tolta dall'intent", intent.hasExtra(MainActivity.EXTRA_HOME))
    assertNull("una rotazione non la ripete", MainActivity.entryOf(intent))
  }

  @Test
  fun plainIntentHasNoEntry() {
    assertNull(MainActivity.entryOf(Intent()))
    assertNull(MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_HOME, false)))
  }

  @Test
  fun otherEntriesAreNotHome() {
    val entry = MainActivity.entryOf(Intent().putExtra(MainActivity.EXTRA_NEW, true))
    assertNotNull(entry)
    assertEquals(false, entry!!.home)
    assertTrue(entry.newChat)
  }

  /** L1: come la manda l'Activity di passaggio, col biglietto una tantum. */
  private fun gateIntent(chat: String, app: String): Intent = Intent()
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, chat)
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, app)
    .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, dev.pampa.pampai.assist.AssistGateHandoff.issue(chat, app))

  @Test
  fun assistExtrasReadAndRemoved() {
    val intent = gateIntent("chat-weather-42", "dev.pampa.fluidweather")
    val entry = MainActivity.entryOf(intent)
    assertNotNull("gli extra assist producono una richiesta", entry)
    entry!!
    assertEquals("chat-weather-42", entry.assistChatId)
    assertEquals("dev.pampa.fluidweather", entry.assistApp)
    assertFalse("tolto EXTRA_ASSIST_CHAT", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertFalse("tolto EXTRA_ASSIST_APP", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP))
    assertFalse("tolto il biglietto", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET))
    assertNull("una rotazione non lo ripete", MainActivity.entryOf(intent))
  }

  /** L1 (C10/K10): `MainActivity` e' esportata; senza il biglietto del passaggio la chat non si apre, si va alla home. */
  @Test
  fun directAssistExtrasWithoutTicketGoHome() {
    val forged = listOf(
      Intent()
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-altrui-0001")
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, "dev.pampa.archive"),
      Intent()
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-altrui-0001")
        .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, "biglietto-inventato"),
    )
    forged.forEach { intent ->
      val entry = MainActivity.entryOf(intent)!!
      assertNull("nessuna chat senza biglietto", entry.assistChatId)
      assertNull(entry.assistApp)
      assertTrue("la home", entry.home)
      assertFalse(intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT))
    }
  }

  /** L1: il biglietto vale una volta sola, per la sua chat, e scade. */
  @Test
  fun gateTicketIsOneShotAndExpires() {
    val handoff = dev.pampa.pampai.assist.AssistGateHandoff
    val clock = handoff.clock
    try {
      var now = 1_000L
      handoff.clock = { now }
      val token = handoff.issue("chat-weather-42", "dev.pampa.fluidweather")
      val reused = Intent().putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, token)
      assertEquals("chat-weather-42", MainActivity.entryOf(Intent().putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_TICKET, token))?.assistChatId)
      assertNull("una volta sola", MainActivity.entryOf(reused)?.assistChatId)
      val late = handoff.issue("chat-weather-43", "dev.pampa.fluidweather")
      now += 31_000L
      assertNull("scaduto dopo 30 s", handoff.claim(late))
    } finally {
      handoff.clock = clock
    }
  }

  @Test
  fun poisonedIntentExtrasNeverCrashAndClearExtras() {
    var replaced = false
    val poisoned = object : Intent() {
      override fun getLongExtra(name: String?, defaultValue: Long): Long {
        throw BadParcelableException("poisoned bundle")
      }

      override fun replaceExtras(extras: Bundle?): Intent {
        replaced = true
        return super.replaceExtras(extras)
      }
    }
    val entry = MainActivity.entryOf(poisoned)
    assertNull("un Intent avvelenato deve tornare null senza crash", entry)
    assertTrue("gli extra avvelenati devono essere ripuliti", replaced)
  }

  @Test
  fun pendingEntrySurvivesRotationUntilConsumed() {
    val intent = gateIntent("chat-rot-1", "dev.pampa.fluidweather")
    val holder = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle())

    // 1. Prima onCreate durante DataStartup lento: entryOf legge e toglie gli extra dall'Intent.
    val initial = MainActivity.entryOf(intent)
    assertNotNull(initial)
    holder.accept(initial)
    assertEquals("chat-rot-1", holder.pending.value?.assistChatId)

    // 2. Rotazione PRIMA che PampaiRoot consumi: lo stesso Intent ora restituisce null, ma il ViewModel conserva il pending!
    holder.accept(MainActivity.entryOf(intent))
    assertNotNull("il deep-link pendente deve sopravvivere alla rotazione durante DataStartup", holder.pending.value)
    assertEquals("chat-rot-1", holder.pending.value?.assistChatId)

    // 3. PampaiRoot consuma il deep-link.
    holder.consume(initial!!.stamp)
    assertNull("dopo il consumo il pending si azzera", holder.pending.value)

    // 4. Rotazione DOPO il consumo: non riattiva il deep-link.
    holder.accept(MainActivity.entryOf(intent))
    assertNull(holder.pending.value)
  }

  /**
   * Revisione del 21/12 (C) - PampAI aperta da «Parla con Aria», microfono gia' usato, processo chiuso dal sistema. Riaprendola
   * dai recenti Android ridà l'intent originale con tutti gli extra (quelli tolti qui erano sulla copia): niente microfono da solo.
   */
  @Test fun killedProcessDoesNotReplayVoice() {
    fun fromSystem() = Intent(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_VOICE, true).putExtra(MainActivity.EXTRA_NEW, true)
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(fromSystem()))
    assertTrue("la prima volta il microfono si apre", first.pending.value!!.voice)
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" }))
    reborn.created(MainActivity.entryOf(fromSystem()))
    assertFalse("il microfono si riapre da solo", reborn.pending.value?.voice == true)
  }

  /** Revisione del 21/12 (C2) - Lo stesso con «Condividi con Aria»: il testo gia' mandato non torna nel campo. */
  @Test fun killedProcessDoesNotReplayShare() {
    fun fromSystem() = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "testo condiviso finto")
    val state = androidx.lifecycle.SavedStateHandle()
    val first = EntryHolderViewModel(state)
    first.created(MainActivity.entryOf(fromSystem()))
    first.consume(first.pending.value!!.stamp)
    val reborn = EntryHolderViewModel(androidx.lifecycle.SavedStateHandle(state.keys().associateWith { "processo precedente" }))
    reborn.created(MainActivity.entryOf(fromSystem()))
    assertNull("la condivisione riparte da sola", reborn.pending.value?.sharedText)
  }
}
