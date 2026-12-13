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
 * F12.pampai.6b3 (§ 3.7, § 9.3.5) · «Suggerimenti dopo la risposta» nel DataStore di PampAI: la chiave
 * `follow_up_suggestions`, assente = acceso; spento si salva; `suggestions_seen` (gli esempi della prima chat) non cambia.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FollowUpsStoreTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun absentKeyMeansOnOffIsSaved() = runBlocking {
    val store = PampaiSettingsStore(context)
    assertEquals("follow_up_suggestions", PampaiSettingsStore.Keys.FollowUps.name)
    assertTrue("di serie acceso", PampaiSettings().followUps)
    with(store) {
      assertTrue("chiave assente: acceso", emptyPreferences().toSettings().followUps)
      assertFalse(preferencesOf(PampaiSettingsStore.Keys.FollowUps to false).toSettings().followUps)
      assertTrue(preferencesOf(PampaiSettingsStore.Keys.FollowUps to true).toSettings().followUps)
    }
    val seen = store.current().suggestionsSeen
    store.setFollowUps(false)
    assertFalse(store.current().followUps)
    assertEquals("suggestions_seen non cambia", seen, store.current().suggestionsSeen)
    store.setFollowUps(true)
    assertTrue(store.current().followUps)
    assertEquals(seen, store.current().suggestionsSeen)
    assertEquals("un'altra chiave", "suggestions_seen", PampaiSettingsStore.Keys.SuggestionsSeen.name)
  }
}
