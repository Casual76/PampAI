package dev.pampa.pampai

import android.content.Intent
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
}
