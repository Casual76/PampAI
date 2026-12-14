package dev.pampa.pampai.core.assistant.settings

import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.6c (C7) · Il suggerimento della prima volta su «Cosa vuoi fare» nel DataStore di PampAI (non in Room, che
 * resta alla v15): la chiave `composer_actions_hint_seen`, assente = non ancora visto; segnato, resta anche in un'istanza
 * nuova dello store; le altre chiavi non cambiano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ComposerActionsHintStoreTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun composerActionsHintPersists() = runBlocking {
    val store = PampaiSettingsStore(context)
    assertEquals("composer_actions_hint_seen", PampaiSettingsStore.Keys.ComposerActionsHintSeen.name)
    assertFalse("di serie non ancora visto", PampaiSettings().composerActionsHintSeen)
    with(store) {
      assertFalse("chiave assente: da mostrare", emptyPreferences().toSettings().composerActionsHintSeen)
      assertTrue(preferencesOf(PampaiSettingsStore.Keys.ComposerActionsHintSeen to true).toSettings().composerActionsHintSeen)
    }
    val before = store.current()
    assertFalse(before.composerActionsHintSeen)
    store.markComposerActionsHintSeen()
    assertTrue(store.current().composerActionsHintSeen)
    // Un'altra istanza (l'app riaperta) legge lo stesso DataStore.
    assertTrue(PampaiSettingsStore(context).current().composerActionsHintSeen)
    // Segnarlo due volte non cambia niente, e le altre impostazioni restano.
    store.markComposerActionsHintSeen()
    assertEquals(before.copy(composerActionsHintSeen = true), store.current())
  }
}
