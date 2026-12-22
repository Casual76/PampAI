package dev.pampa.pampai.feature.assistant.assist

import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.core.assistant.assist.AssistHistoryStore
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.feature.assistant.assist.AssistViewModelsTest.BgGate
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class FromAppsTimeoutTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  /** La guardia di R38 scade nell'esecutore finto. La seconda voce ha lo stesso esito ma nessuna misura. */
  @Test fun onlyMeasuredEntryHasDetails() {
    val context = rule.activity.applicationContext
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
    val history = AssistHistoryStore(dagger.Lazy { db.assistHistory() })
    val host = PampaiAssistHosting.build(
      context, { _, _ -> awaitCancellation() }, history, ready = { ReadyState(true) }, devBuild = true,
    )
    val store = ViewModelStore()
    try {
      host.setAppConsent(AiAssistPolicy.MailPackage, AiAssistConsentState.Allowed)
      BgGate.current = host
      val provider = Robolectric.buildContentProvider(BgGate::class.java).create(ProviderInfo().apply {
        authority = "${context.packageName}.ai.assist.tempi"
        name = BgGate::class.java.name
        packageName = context.packageName
        exported = true
      }).get()
      val json = """{"protocol":3,"task":{"kind":"answer","text":"Prova"},"tools":"none","lang":"it","timeoutMillis":1000}"""
      provider.call("assist_ask", null, Bundle().apply { putString("json", json) })
      val entry = runBlocking {
        val row = withTimeout(5_000) { history.observeAll().first { it.isNotEmpty() }.single() }
        assertEquals(AiAssistError.Timeout, row.outcome)
        history.record(row.copy(requestId = "storica", atMillis = row.atMillis - 1))
        history.flush()
        row
      }
      val vm = FromAppsViewModel(context, { host }, history, mockk())
      store.put("tempi", vm)
      rule.setContent {
        PampaiTheme(EngineSettings()) {
          SessionModalRoot(1L) {
          FromAppsScreen(
            groups = vm.groups.collectAsState().value, diagnostics = history.diagnostics.collectAsState().value,
            onBack = {}, onOpenApps = {}, onOpenPage = { _, _, _ -> }, onDeleteEntry = vm::deleteEntry,
            onDeleteApp = {}, onClearAll = {}, search = null, searchQuery = "", searchHits = null,
            searchFailed = false, searchOpen = false, onShowAll = {},
          )
          }
        }
      }
      rule.waitUntil(5_000) { vm.groups.value.singleOrNull()?.entries?.size == 2 }
      rule.onNodeWithTag(FROM_APPS_DIAGNOSTICS_TAG).assertDoesNotExist()
      rule.onNodeWithTag("from-apps-delete-storica").assertExists()
      rule.onNodeWithText("Aria ha ricevuto la domanda", substring = true).assertIsDisplayed()
      rule.onNodeWithText("Tempo misurato", substring = true).assertIsDisplayed()
      rule.onNodeWithTag("from-apps-delete-${entry.requestId}").performClick()
      rule.waitForIdle()
      rule.onAllNodesWithText("Elimina").onLast().performClick()
      rule.waitUntil(5_000) { vm.groups.value.single().entries.size == 1 }
      rule.onNodeWithText("Tempo scaduto").assertIsDisplayed()
      rule.onNodeWithText("Aria ha ricevuto la domanda", substring = true).assertDoesNotExist()
    } finally {
      host.cancelAll()
      BgGate.current = null
      store.clear()
      db.close()
    }
  }
}
