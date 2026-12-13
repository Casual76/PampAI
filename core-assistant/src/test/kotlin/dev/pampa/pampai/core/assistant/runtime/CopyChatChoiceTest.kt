package dev.pampa.pampai.core.assistant.runtime

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F12.pampai.6b2, giro 2 · «Nuova chat da qui»: il modello della chat di partenza passa alla copia con le chiavi `chat.‹id›`
 * di sempre ([copyChatChoice]); senza un modello scelto per la chat di partenza non si scrive niente. Modelli inventati.
 */
class CopyChatChoiceTest {

  private fun key(name: String) = stringPreferencesKey(name)

  @Test
  fun copyTakesTheOriginModel() {
    val prefs = mutablePreferencesOf(
      key("chat.1") to "GROQ|modello-finto",
      key("chat.1.effort") to "HIGH",
      key("chat.1.helper") to "GEMINI|aiuto-finto",
      key("chat.2") to "GEMINI|altro-finto",
      key("last") to "GEMINI|altro-finto",
    )
    assertTrue(copyChatChoice(prefs, from = 1L, to = 7L))
    assertEquals("GROQ|modello-finto", prefs[key("chat.7")])
    assertEquals("HIGH", prefs[key("chat.7.effort")])
    assertEquals("GEMINI|aiuto-finto", prefs[key("chat.7.helper")])
    // La chat di partenza e le altre restano come sono; nessun tipo di chiave nuovo.
    assertEquals("GROQ|modello-finto", prefs[key("chat.1")])
    assertEquals("GEMINI|altro-finto", prefs[key("chat.2")])
    assertEquals("GEMINI|altro-finto", prefs[key("last")])
    assertEquals(
      setOf("chat.1", "chat.1.effort", "chat.1.helper", "chat.2", "last", "chat.7", "chat.7.effort", "chat.7.helper"),
      prefs.asMap().keys.map { it.name }.toSet(),
    )
    // Senza aiuto per le immagini: niente `.helper` sulla copia.
    val plain = mutablePreferencesOf(key("chat.3") to "GROQ|modello-finto", key("chat.3.effort") to "AUTO")
    assertTrue(copyChatChoice(plain, from = 3L, to = 8L))
    assertEquals(setOf("chat.3", "chat.3.effort", "chat.8", "chat.8.effort"), plain.asMap().keys.map { it.name }.toSet())
  }

  @Test
  fun noOriginModelWritesNothing() {
    val prefs = mutablePreferencesOf(key("last") to "GROQ|modello-finto", key("last.effort") to "AUTO", key("chat.2") to "GEMINI|altro-finto")
    val before = prefs.asMap().toMap()
    assertFalse(copyChatChoice(prefs, from = 1L, to = 7L))
    assertEquals(before, prefs.asMap().toMap())
  }
}
