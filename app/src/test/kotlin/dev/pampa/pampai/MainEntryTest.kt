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

  @Test
  fun assistExtrasReadAndRemoved() {
    val intent = Intent()
      .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-weather-42")
      .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, "dev.pampa.fluidweather")
    val entry = MainActivity.entryOf(intent)
    assertNotNull("gli extra assist producono una richiesta", entry)
    entry!!
    assertEquals("chat-weather-42", entry.assistChatId)
    assertEquals("dev.pampa.fluidweather", entry.assistApp)
    assertFalse("tolto EXTRA_ASSIST_CHAT", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT))
    assertFalse("tolto EXTRA_ASSIST_APP", intent.hasExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP))
    assertNull("una rotazione non lo ripete", MainActivity.entryOf(intent))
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
    val intent = Intent()
      .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_CHAT, "chat-rot-1")
      .putExtra(dev.pampa.pampai.assist.AssistGateActivity.EXTRA_ASSIST_APP, "dev.pampa.fluidweather")
    val holder = EntryHolderViewModel()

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
}
