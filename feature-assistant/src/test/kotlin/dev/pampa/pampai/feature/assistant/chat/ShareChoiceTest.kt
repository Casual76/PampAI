package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.pampa.pampai.core.assistant.chat.ChatShareFiles
import dev.pampa.pampai.core.assistant.db.Message
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** «Condividi» sotto una risposta chiede ogni volta: questa risposta, o tutta la chat. Dalla pagina vera. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xxhdpi")
class ShareChoiceTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val context get() = ApplicationProvider.getApplicationContext<Context>()

  @Before fun uris() {
    FluidShareFiles.overrideUrisForTesting { file -> Uri.parse("content://dev.pampa.pampai.fluid.share/${file.parentFile?.name}/${file.name}") }
    ChatShareFiles(context).deleteAll()
  }
  @After fun reset() {
    FluidShareFiles.overrideUrisForTesting(null)
    ChatShareFiles(context).root().deleteRecursively()
  }

  private fun show(vararg messages: Message, runs: List<Run> = emptyList()): ChatVmFixture {
    val f = ChatVmFixture(context)
    f.messages.value = messages.toList()
    f.runs.value = runs
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
    return f
  }
  private fun run(messageId: Long, sources: AnswerSourceSet) = Run(
    id = 1, conversationId = 1, messageId = messageId, startedAtMillis = 1, finishedAtMillis = 2, steps = 0, provider = null,
    routerModel = null, chatModel = null, deepModel = null, tierReached = null, groups = emptyList(), promptTokens = null,
    completionTokens = null, costUsd = null, waitedSeconds = 0, tools = emptyList(), outcome = "ok", error = null,
    contextTokens = null, contextWindow = null, sources = sources,
  )
  private fun tap(text: String) {
    rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
  }
  private fun share() {
    rule.onAllNodesWithTag(SHARE_TAG, useUnmergedTree = true)[0].performClick()
    rule.waitForIdle()
  }
  private fun started(): Intent? = shadowOf(rule.activity).nextStartedActivity
  @Suppress("DEPRECATION") private fun Intent.inner(): Intent = getParcelableExtra(Intent.EXTRA_INTENT)!!

  private val answer = "La **carbonara** si fa così:\n\n- uova\n- guanciale\n\nNiente `panna`."

  /** Con una risposta sola la domanda resta, e finche' non si sceglie non parte niente. */
  @Test fun asksEveryTimeEvenWithOneAnswer() {
    show(ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, answer))
    tap("Niente")
    repeat(2) {
      share()
      rule.onNodeWithText("Questa risposta").assertIsDisplayed()
      rule.onNodeWithText("Tutta la chat").assertIsDisplayed()
      assertNull("non parte niente prima della scelta", started())
      tap("Annulla")
      rule.onNodeWithText("Questa risposta").assertDoesNotExist()
    }
    assertNull(started())
  }

  @Test fun thisAnswerIsOnlyItsTextWithSources() {
    val sources = AnswerSourceSet(
      web = listOf(WebSource("https://ricette.example/carbonara", "La vera carbonara", "ricette.example", "un pezzo", "wikipedia")),
      apps = listOf(AppSourceRef(appPackage = "app.di.prova", appLabel = "App di prova", uri = "prova://privato/7", toolName = "prova_leggi")),
    )
    show(ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, answer), runs = listOf(run(11, sources)))
    tap("Niente")
    share()
    tap("Questa risposta")
    val send = started()!!.inner()
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("text/plain", send.type)
    val text = send.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    assertEquals("La carbonara si fa così:\n- uova\n- guanciale\nNiente panna.\n\nFonti:\nLa vera carbonara: https://ricette.example/carbonara\nApp di prova", text)
    assertNull("un tocco, un selettore", started())
    assertTrue("nessun file", ChatShareFiles(context).root().listFiles().orEmpty().none { it.name.startsWith(ChatShareFiles.PREFIX) })
    rule.onNodeWithText("Questa risposta").assertDoesNotExist()
  }

  @Test fun wholeChatIsTheFileOfAlways() {
    show(ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, answer))
    tap("Niente")
    share()
    tap("Tutta la chat")
    rule.waitUntil(10_000) { shadowOf(rule.activity).peekNextStartedActivity() != null }
    val send = started()!!.inner()
    assertEquals("text/markdown", send.type)
    val file = ChatShareFiles(context).root().listFiles().orEmpty().single { it.name.startsWith(ChatShareFiles.PREFIX) }.listFiles()!!.single()
    assertTrue("la chat intera", "Come si fa la carbonara?" in file.readText())
  }

  /** Una risposta non riuscita non ha un testo da mandare: resta solo la chat intera. */
  @Test fun failedAnswerSharesOnlyTheChat() {
    show(
      ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, answer),
      ChatVmFixture.question(12, "E per sei?").copy(parentId = 11L),
      ChatVmFixture.answer(13, 12, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    share()
    val row = rule.onNodeWithText("Questa risposta").fetchSemanticsNode()
    assertFalse("non si tocca", SemanticsActions.OnClick in row.config)
    tap("Questa risposta")
    assertNull(started())
    rule.onNodeWithText("Tutta la chat").assertIsDisplayed()
  }

  @Test fun whatNeverLeaves() {
    val done = ChatVmFixture.answer(11, 10, answer)
    assertNull("in arrivo", AnswerShare.text(done.copy(status = MessageStatus.STREAMING), AnswerSourceSet.EMPTY))
    assertNull(AnswerShare.text(done.copy(status = MessageStatus.PENDING), AnswerSourceSet.EMPTY))
    assertNull("non riuscita", AnswerShare.text(done.copy(status = MessageStatus.FAILED), AnswerSourceSet.EMPTY))
    assertNull("vuota", AnswerShare.text(done.copy(text = " \n"), AnswerSourceSet.EMPTY))
    // Fermata a meta': il testo c'e', i marcatori interni no.
    assertEquals("Fin qui.", AnswerShare.text(done.copy(status = MessageStatus.CANCELLED, text = "Fin qui. [[apri:Meteo]] [[segue:Fa"), AnswerSourceSet.EMPTY))
    val key = "sk-proj-chiaveinventataperlaprova99"
    assertFalse("una chiave incollata non esce", key in AnswerShare.text(done.copy(text = "La chiave è $key"), AnswerSourceSet.EMPTY).orEmpty())
    val google = WebSource("https://vertexaisearch.cloud.google.com/grounding-api-redirect/abc", "Ricette", "ricette.example", null, "gemini", isGroundingRedirect = true)
    assertEquals("Ciao\n\nFonti:\nRicette (ricette.example)", AnswerShare.text(done.copy(text = "Ciao"), AnswerSourceSet(web = listOf(google))))
  }

  private fun shared(text: String) = AnswerShare.text(ChatVmFixture.answer(11, 10, text), AnswerSourceSet.EMPTY)

  /** Un collegamento tiene il suo indirizzo; quelli che non dicono niente a chi riceve, o sono privati, no. */
  @Test fun linksKeepTheirAddress() {
    assertEquals("Vedi il Ministero (https://esempio.example/a_b(1)), poi chiama.", shared("Vedi il [**Ministero**](https://esempio.example/a_b(1)), poi chiama."))
    assertEquals("- Uno (https://uno.example)\n- Due (https://due.example/x)", shared("- [Uno](https://uno.example)\n- [Due](https://due.example/x \"titolo\")"))
    assertEquals("una volta sola", "https://uno.example/x e https://due.example/y", shared("[https://uno.example/x](https://uno.example/x) e https://due.example/y"))
    assertEquals("un rinvio di Google", "Ricette", shared("[Ricette](https://vertexaisearch.cloud.google.com/grounding-api-redirect/abc)"))
    assertEquals("un indirizzo dentro un'app", "Apri la nota", shared("[Apri la nota](prova://note/7)"))
    assertEquals("nel codice resta com'e' scritto", "Scrivi [testo](https://uno.example) così", shared("Scrivi `[testo](https://uno.example)` così"))
    assertEquals("un'immagine non ha niente da leggere", shared("Ecco qui"), shared("Ecco qui ![foto](https://uno.example/f.png)")?.removeSuffix("foto")?.trim())
  }

  @Test fun tablesCodeAndFormulasAreReadable() {
    val table = shared("| Ora | Cosa |\n|---|---|\n| 15 | [Riunione](https://uno.example) |").orEmpty()
    listOf("|", "---").forEach { assertFalse("«$it» in $table", it in table) }
    listOf("Ora", "Cosa", "15", "Riunione (https://uno.example)").forEach { assertTrue("«$it» in $table", it in table) }
    val code = shared("Prova:\n\n```kotlin\nval a = m[[1, 2]] // **no**\n```").orEmpty()
    assertTrue(code, "val a = m[[1, 2]] // **no**" in code)
    assertFalse(code, "```" in code)
    val formula = shared("L'acqua è \$H_2O\$ e \$x^2 + 1\$.").orEmpty()
    assertTrue(formula, "H₂O" in formula && "x²" in formula)
    assertFalse(formula, "\$" in formula)
  }

  /** Si manda la versione che si sta guardando, con le sue fonti. */
  @Test fun sharesTheVersionOnScreen() {
    fun version(id: Long, text: String, index: Int) = ChatVmFixture.answer(id, 10, text)
      .copy(version = dev.pampa.pampai.core.assistant.db.Version(index, 2, if (index == 2) 11L else null, if (index == 1) 12L else null))
    fun source(name: String) = AnswerSourceSet(web = listOf(WebSource("https://$name.example/p", "Pagina $name", "$name.example", null, "wikipedia")))
    val f = show(ChatVmFixture.question(10, "Come si fa?"), version(12, "Seconda versione.", 2), runs = listOf(run(12, source("due"))))
    f.messages.value = listOf(ChatVmFixture.question(10, "Come si fa?"), version(11, "Prima versione.", 1))
    f.runs.value = listOf(run(11, source("uno")))
    rule.waitForIdle()
    tap("Prima versione")
    share()
    tap("Questa risposta")
    assertEquals("Prima versione.\n\nFonti:\nPagina uno: https://uno.example/p", started()!!.inner().getStringExtra(Intent.EXTRA_TEXT))
  }

  /** Mentre il file della chat si prepara «Condividi» aspetta, anche per TalkBack. */
  @Test fun talkBackWaitsWhileTheFileIsPrepared() {
    fun labels(sharing: Boolean) = answerAccessibilityActions(ChatVmFixture.answer(11, 10, answer), hasText = true, regenerable = true,
      actions = AnswerActions(sharing = sharing), openRegenerate = {}).map { it.label }
    assertTrue(SHARE_LABEL in labels(sharing = false))
    assertFalse(SHARE_LABEL in labels(sharing = true))
  }

  /** Da TalkBack, senza aprire la riga: la stessa domanda. */
  @Test fun talkBackAsksToo() {
    show(ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, answer))
    val actions = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
      .flatMap { it.config[SemanticsActions.CustomActions] }
    rule.runOnUiThread { actions.first { it.label.startsWith("Condividi") }.action() }
    rule.waitForIdle()
    rule.onNodeWithText("Questa risposta").assertIsDisplayed()
  }
}
