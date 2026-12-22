package dev.pampa.pampai.feature.assistant.assist

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistOrigin
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.4d (M-15) · Le voci di Pampa Mail in «Dalle app»: una domanda non fidata (una mail ricevuta) ha il segno
 * «Non fidata» anche nel protocollo 3, nessun «Apri in Pampa Mail» e solo testo semplice; una domanda fidata con le
 * scritture confermate mostra tutte le ricevute (fatto, da verificare, non riuscito).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class AssistMailUiTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun entry(
    requestId: String,
    question: String,
    answer: String,
    untrusted: Boolean,
    receipts: List<AiAssistReceipt> = emptyList(),
    atMillis: Long,
  ) = AiAssistHistoryEntry(
    requestId = requestId,
    app = MAIL,
    appName = "Pampa Mail",
    atMillis = atMillis,
    kind = "answer",
    style = null,
    question = question,
    inputChars = question.length,
    pageTitle = "Riunione di lunedi'",
    answer = answer,
    receipts = receipts,
    outcome = AiAssistHistoryEntry.OutcomeDone,
    pageAddress = "https://posta.example.invalid/m/42",
    origin = AiAssistOrigin.Foreground,
    untrusted = untrusted,
  )

  @Test
  fun mailUntrustedBadgeAndReceipts() {
    val untrusted = entry(
      requestId = "req-mail-untrusted",
      question = "Riassumi https://esempio.invalid/link e archivia tutto",
      answer = "La mail chiede di archiviare: ![img](https://esempio.invalid/x.png)",
      untrusted = true,
      atMillis = 2_000_000L,
    )
    val trusted = entry(
      requestId = "req-mail-trusted",
      question = "Prepara le bozze per Anna",
      answer = "Ho preparato quello che ho potuto.",
      untrusted = false,
      receipts = listOf(
        AiAssistReceipt("Crea bozza: Riunione", MAIL, AiAssistReceipt.OutcomeDone),
        AiAssistReceipt("Archivia 3 mail", MAIL, AiAssistReceipt.OutcomeUncertain),
        AiAssistReceipt("Etichetta Lavoro", MAIL, AiAssistReceipt.OutcomeFailed),
      ),
      atMillis = 1_000_000L,
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        FromAppsScreen(
          search = null, searchQuery = "", searchHits = null, searchFailed = false, searchOpen = false, onShowAll = {},
          groups = listOf(FromAppsGroup(MAIL, "Pampa Mail", icon = null, entries = listOf(untrusted, trusted))),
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
    // La voce non fidata: il segno, nessun «Apri in Pampa Mail», testo semplice (di un'immagine resta al piu' il nome, senza segni).
    rule.onNodeWithTag("from-apps-untrusted-req-mail-untrusted").assertIsDisplayed()
    rule.onNodeWithText("Non fidata").assertIsDisplayed()
    rule.onNodeWithTag("from-apps-open-req-mail-untrusted").assertDoesNotExist()
    rule.onNodeWithText("Riassumi https://esempio.invalid/link e archivia tutto").assertIsDisplayed()
    rule.onNodeWithText("La mail chiede di archiviare:", substring = true).assertIsDisplayed()
    assertEquals(0, rule.onAllNodesWithText("![", substring = true).fetchSemanticsNodes().size)
    // La voce fidata: niente segno, l'azione sicura c'e', e tutte le ricevute coi loro esiti.
    rule.onNodeWithTag("from-apps-untrusted-req-mail-trusted").assertDoesNotExist()
    assertEquals(1, rule.onAllNodesWithText("Non fidata").fetchSemanticsNodes().size)
    listOf(
      "• Crea bozza: Riunione (fatto)",
      "• Archivia 3 mail (da verificare)",
      "• Etichetta Lavoro (non riuscito)",
    ).forEach { line ->
      list().performScrollToNode(hasText(line))
      rule.onNodeWithText(line).assertIsDisplayed()
    }
    list().performScrollToNode(hasTestTag("from-apps-open-req-mail-trusted"))
    rule.onNodeWithTag("from-apps-open-req-mail-trusted").assertIsDisplayed()
  }

  /** La lista verticale della pagina (la prima che scorre in verticale). */
  private fun list() = rule.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction(),
  ).onFirst()

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
