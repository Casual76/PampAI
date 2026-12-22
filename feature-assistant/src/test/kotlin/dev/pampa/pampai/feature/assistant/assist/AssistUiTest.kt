package dev.pampa.pampai.feature.assistant.assist

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.memory.AiMemoryBook
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.antigravity.fluidengine.ai.memory.AiMemoryStore
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4a2 · Prove UI Compose Robolectric per «Dalle app» ([FromAppsScreen]) e «App che usano PampAI»
 * ([AssistAppsScreen]), costruite coi componenti Fluid Engine 4.0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun warnBeforeStoppingTranscription() {
    val pkg = "dev.pampa.pampanotes"
    val chosen = mutableListOf<AiAssistConsentState>()
    var confirmed = 0
    var asking by mutableStateOf<AssistAppsViewModel.PermissionConfirm?>(null)
    val detail = "La revoca annulla 1 trascrizione in corso. Già spesi 0,006 USD."
    val ask = AssistPermissionWrites().ask(pkg, AssistPermission.APP, AiAssistConsentState.Denied)
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        AssistAppsScreen(
          apps = listOf(AssistAppItem(pkg, "Pampa Notes", appConsent = AiAssistConsentState.Allowed)),
          onBack = {},
          onChoose = { _, permission, next -> chosen += next; asking = AssistAppsViewModel.PermissionConfirm(pkg, permission, detail, ask) },
          onSetMemoryProposalAllowed = { _, _ -> }, onClearHistory = {}, onForgetMemories = {}, onForgetApp = {},
          permissionConfirm = asking, onConfirmPermission = { confirmed++; asking = null }, onDismissPermission = { asking = null },
        )
      }
    }
    rule.onNodeWithTag("assist-app-deny-$pkg").performClick()
    rule.onNodeWithText(detail).assertExists()
    assertEquals(listOf(AiAssistConsentState.Denied), chosen)
    assertEquals(0, confirmed)
    rule.onNodeWithText("Togli permesso").performClick()
    rule.waitForIdle()
    assertEquals(1, confirmed)
  }

  @Test
  fun fromAppsGroups200EntriesAcross3Apps() {
    val apps = listOf(
      "dev.pampa.fluidweather" to "Fluid Weather",
      "dev.pampa.mail" to "Pampa Mail",
      "dev.antigravity.classevivaexpressive" to "ClasseViva Expressive",
    )
    // Validazione indirizzi sicuri (P-14): solo schemi leciti, mai file:/javascript:/content:
    assertNotNull(SafePageAddress.validate("fluid://meteo/pisa", "dev.pampa.fluidweather"))
    assertNotNull(SafePageAddress.validate("https://meteo.example/pisa", "dev.pampa.fluidweather"))
    assertNull(SafePageAddress.validate("file:///etc/passwd", "dev.pampa.fluidweather"))
    assertNull(SafePageAddress.validate("javascript:alert(1)", "dev.pampa.fluidweather"))
    assertNull(SafePageAddress.validate("content://dev.pampa.secret/1", "dev.pampa.fluidweather"))

    val entriesByApp = apps.mapIndexed { appIdx, (pkg, label) ->
      val count = if (appIdx == 0) 70 else if (appIdx == 1) 66 else 64 // Totale = 200 voci
      val list = (1..count).map { i ->
        val isFirstWeather = appIdx == 0 && i == 1
        val isSecondWeather = appIdx == 0 && i == 2
        AiAssistHistoryEntry(
          requestId = "req-$appIdx-$i",
          app = pkg,
          appName = label,
          atMillis = 1_000_000L - (appIdx * 1000L) - i,
          kind = "answer",
          style = null,
          question = if (isFirstWeather) "Riepilogo mattina https://esempio.invalid/link" else "Domanda $i per $label",
          inputChars = 24,
          pageTitle = if (isFirstWeather) "Previsioni Pisa" else null,
          answer = if (isFirstWeather) "Sole previsto ![img](https://esempio.invalid/x.png)" else "Risposta $i per $label",
          receipts = if (isFirstWeather) listOf(AiAssistReceipt("Letto meteo locale", pkg)) else emptyList(),
          outcome = AiAssistHistoryEntry.OutcomeDone,
          pageAddress = when {
            isFirstWeather -> "fluid://meteo/pisa"
            isSecondWeather -> "javascript:alert(1)"
            else -> null
          },
          origin = if (isFirstWeather) AiAssistOrigin.Background else AiAssistOrigin.Foreground,
          untrusted = appIdx == 1,
        )
      }
      FromAppsGroup(pkg, label, icon = null, entries = list)
    }
    assertEquals(200, entriesByApp.sumOf { it.entries.size })

    val deletedEntries = mutableListOf<String>()
    val deletedApps = mutableListOf<String>()
    var clearedAll = false
    val openedPages = mutableListOf<Pair<String, Uri>>()

    rule.setContent {
      val modalHost = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      PampaiTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          FromAppsScreen(
            search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
            groups = entriesByApp,
            diagnostics = listOf("assist_history: voce non salvata (SQLiteFullException)"),
            onBack = {},
            onOpenApps = {},
            onOpenPage = { app, _, uri -> openedPages += app to uri },
            onDeleteEntry = { deletedEntries += it },
            onDeleteApp = { deletedApps += it },
            onClearAll = { clearedAll = true },
          )
          FluidGlassModalHost(state = modalHost, backdrop = backdrop)
        }
      }
    }

    // Banner diagnostica errori di scrittura (senza testo utente).
    rule.onNodeWithTag(FROM_APPS_DIAGNOSTICS_TAG).assertIsDisplayed()
    // Raggruppamento per le 3 app e badge "In sottofondo" (P-16).
    rule.onAllNodesWithText("Fluid Weather").onFirst().assertIsDisplayed()
    rule.onNodeWithTag("from-apps-bg-req-0-1").assertIsDisplayed()
    rule.onAllNodesWithText("In sottofondo").onFirst().assertIsDisplayed()
    // Testo semplice: dell'immagine resta al piu' il suo nome, mai i segni ne' un caricamento (Promessa 6).
    rule.onNodeWithText("Sole previsto", substring = true).assertIsDisplayed()
    assertEquals(0, rule.onAllNodesWithText("![", substring = true).fetchSemanticsNodes().size)
    // Azione sicura "Apri in Fluid Weather" visibile solo per URI valido (req-0-1), assente per javascript: (req-0-2).
    rule.onNodeWithTag("from-apps-open-req-0-1").assertIsDisplayed().performClick()
    assertEquals(1, openedPages.size)
    assertEquals("dev.pampa.fluidweather", openedPages.single().first)
    assertEquals(Uri.parse("fluid://meteo/pisa"), openedPages.single().second)
    assertEquals(0, rule.onAllNodesWithText("javascript:alert(1)").fetchSemanticsNodes().size)
    rule.onNodeWithTag("from-apps-open-req-0-2").assertDoesNotExist()

    // Cancellazione singola voce, con conferma.
    rule.onNodeWithTag("from-apps-delete-req-0-1").performClick()
    rule.waitForIdle()
    assertEquals(emptyList<String>(), deletedEntries)
    rule.onAllNodesWithText("Elimina").onLast().performClick()
    rule.waitForIdle()
    assertEquals(listOf("req-0-1"), deletedEntries)

    // Cancellazione per app con conferma FluidAlert.
    rule.onNodeWithTag("from-apps-delete-app-dev.pampa.fluidweather").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Togli cronologia").performClick()
    rule.waitForIdle()
    assertEquals(listOf("dev.pampa.fluidweather"), deletedApps)

    // Verifica presenza delle altre 2 app tramite i chip filtro di raggruppamento.
    rule.onNodeWithText("Pampa Mail (66)").assertIsDisplayed()
    rule.onNodeWithText("ClasseViva Expressive (64)").assertIsDisplayed()

    // Svuota tutto dalla toolbar con conferma FluidAlert (nessuna azione duplicata).
    rule.onNodeWithContentDescription("Svuota tutto").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Svuota tutto").performClick()
    rule.waitForIdle()
    assertTrue(clearedAll)
  }

  @Test
  @Config(qualifiers = "w400dp-h2400dp-xhdpi")
  fun assistAppsTogglesPassThroughHostAndMemory() {
    val consents = InMemoryAiAssistConsentStore()
    val host = AiAssistHost(
      executor = { _, _ -> },
      consents = consents,
      policy = AiAssistPolicy(devBuild = true),
    )
    val book = runBlocking { AiMemoryBook.open(AiMemoryStore.inMemory(), AiMemoryConfig(autoSave = false)) }
    val clearedHistoryApps = mutableListOf<String>()
    val forgottenMemoryApps = mutableListOf<String>()
    val forgottenApps = mutableListOf<String>()
    try {
      val mailPkg = AiAssistPolicy.MailPackage

      var item by mutableStateOf(
        AssistAppItem(
          packageName = mailPkg,
          label = "Pampa Mail",
          installed = true,
          appConsent = consents.appConsent(mailPkg),
          pageConsent = consents.pageConsent(mailPkg),
          fileConsent = consents.fileConsent(mailPkg),
          supportsPage = true,
          supportsFile = true,
          fileHostReady = false,
          memoryProposalAllowed = true,
          historyCount = 2,
        ),
      )
      fun refresh() {
        item = item.copy(
          appConsent = host.consents.appConsent(mailPkg),
          pageConsent = host.consents.pageConsent(mailPkg),
          fileConsent = host.consents.fileConsent(mailPkg),
          memoryProposalAllowed = mailPkg !in book.blockedApps.value,
        )
      }

      rule.setContent {
        val modalHost = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        PampaiTheme(EngineSettings()) {
          CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
            AssistAppsScreen(
              apps = listOf(item),
              onBack = {},
              onChoose = { pkg, permission, state ->
                when (permission) {
                  AssistPermission.PAGE -> host.setPageConsent(pkg, state)
                  AssistPermission.FILE -> host.setFileConsent(pkg, state)
                  else -> host.setAppConsent(pkg, state)
                }
                refresh()
              },
              onSetMemoryProposalAllowed = { pkg, allowed ->
                runBlocking { book.setAppBlocked(pkg, !allowed) }
                refresh()
              },
              onClearHistory = { pkg -> clearedHistoryApps += pkg; refresh() },
              onForgetMemories = { pkg -> forgottenMemoryApps += pkg; runBlocking { book.forgetFromApp(pkg) }; refresh() },
              onForgetApp = { pkg ->
                forgottenApps += pkg
                host.forget(pkg)
                runBlocking {
                  book.forgetFromApp(pkg)
                  book.setAppBlocked(pkg, false)
                }
                refresh()
              },
              initialExpanded = mailPkg,
            )
            FluidGlassModalHost(state = modalHost, backdrop = backdrop)
          }
        }
      }

      // 1. «Consenti» -> Allowed
      rule.onNodeWithTag("assist-app-allow-$mailPkg").performClick()
      rule.waitForIdle()
      assertEquals(AiAssistConsentState.Allowed, host.consents.appConsent(mailPkg))

      // 2. Puo' mandare la pagina -> Allowed
      rule.onNodeWithTag("assist-app-list").performScrollToNode(hasTestTag("assist-app-page-allow-$mailPkg"))
      rule.onNodeWithTag("assist-app-page-allow-$mailPkg").performClick()
      rule.waitForIdle()
      assertEquals(AiAssistConsentState.Allowed, host.consents.pageConsent(mailPkg))

      // 3. Puo' mandare i file -> Allowed
      rule.onNodeWithTag("assist-app-file-allow-$mailPkg").performScrollTo().performClick()
      rule.waitForIdle()
      assertEquals(AiAssistConsentState.Allowed, host.consents.fileConsent(mailPkg))

      // 4. Puo' proporre ricordi (D9 distinto) -> spento (blocked = true)
      rule.onNodeWithTag("assist-app-memory-$mailPkg").performScrollTo().performClick()
      rule.waitForIdle()
      assertTrue(mailPkg in book.blockedApps.value)

      // 5. «Nega» -> Denied
      rule.onNodeWithTag("assist-app-deny-$mailPkg").performScrollTo().performClick()
      rule.waitForIdle()
      assertEquals(AiAssistConsentState.Denied, host.consents.appConsent(mailPkg))

      // 6. Dimentica l'app -> richiede conferma FluidAlert, poi azzera consensi e blocco memoria
      rule.onNodeWithTag("assist-app-list").performScrollToNode(hasText("Dimentica l'app"))
      rule.onNodeWithText("Dimentica l'app").performClick()
      rule.waitForIdle()
      rule.onNodeWithText("Dimentica").performClick()
      rule.waitForIdle()
      assertEquals(listOf(mailPkg), forgottenApps)
      assertEquals(AiAssistConsentState.NotAsked, host.consents.appConsent(mailPkg))
      assertEquals(AiAssistConsentState.NotAsked, host.consents.pageConsent(mailPkg))
      assertEquals(AiAssistConsentState.NotAsked, host.consents.fileConsent(mailPkg))
      assertFalse(mailPkg in book.blockedApps.value)
    } finally {
      book.close()
    }
  }

  @Test
  fun safePageAddressChecksUriIntentAndUntrusted() {
    val pkg = "dev.pampa.fluidweather"
    val validIntent = SafePageAddress.intentFor("fluid://meteo/pisa", pkg)
    assertNotNull(validIntent)
    assertEquals(Intent.ACTION_VIEW, validIntent!!.action)
    assertEquals(Uri.parse("fluid://meteo/pisa"), validIntent.data)
    assertEquals(pkg, validIntent.`package`)
    assertTrue(
      "l'Intent deve includere CATEGORY_BROWSABLE",
      validIntent.categories?.contains(Intent.CATEGORY_BROWSABLE) == true,
    )

    // Rifiuti rigorosi su android.net.Uri (K11).
    assertNull("user@not_a_host deve essere rifiutato", SafePageAddress.validate("https://user@not_a_host/path", pkg))
    assertNull("a@b@c deve essere rifiutato", SafePageAddress.validate("https://a@b@c/path", pkg))
    assertNull("porta 99999 deve essere rifiutata", SafePageAddress.validate("https://weather.example:99999/path", pkg))
    assertNull("%0A codificato nel path deve essere rifiutato", SafePageAddress.validate("https://weather.example/pisa%0Aevil", pkg))
    assertNull("%0D codificato nella query deve essere rifiutato", SafePageAddress.validate("https://weather.example/pisa?q=a%0Db", pkg))
    assertNull("http in chiaro deve essere rifiutato", SafePageAddress.validate("http://weather.example/pisa", pkg))
    assertNull("spazio letterale nel path deve essere rifiutato", SafePageAddress.validate("https://weather.example/pisa domani", pkg))
    assertNull("IPv6 malformato [:::] deve essere rifiutato", SafePageAddress.validate("https://[:::]/pisa", pkg))
    assertNotNull("IPv6 valido deve restare accettato", SafePageAddress.validate("https://[2001:db8::1]:8443/pisa", pkg))

    // Voce untrusted == true: omette il pulsante "Apri in <app>" anche se pageAddress e' valido.
    val untrustedEntry = AiAssistHistoryEntry(
      requestId = "req-untrusted-open",
      app = pkg,
      appName = "Fluid Weather",
      atMillis = 2_000_000L,
      kind = "answer",
      style = null,
      question = "Domanda da voce non fidata",
      inputChars = 26,
      pageTitle = "Meteo",
      answer = "Risposta testuale",
      receipts = emptyList(),
      outcome = AiAssistHistoryEntry.OutcomeDone,
      pageAddress = "https://meteo.example/pisa",
      origin = AiAssistOrigin.Foreground,
      untrusted = true,
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
          groups = listOf(FromAppsGroup(pkg, "Fluid Weather", icon = null, entries = listOf(untrustedEntry))),
          diagnostics = emptyList(),
          onBack = {},
          onOpenApps = {},
          onOpenPage = { _, _, _ -> },
          onDeleteEntry = {},
          onDeleteApp = {},
          onClearAll = {},
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithTag("from-apps-open-req-untrusted-open").assertDoesNotExist()
  }
}
