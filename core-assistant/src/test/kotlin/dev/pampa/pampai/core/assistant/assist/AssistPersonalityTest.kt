package dev.pampa.pampai.core.assistant.assist

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.HistoryCompactor
import dev.antigravity.fluidengine.ai.provider.Message
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.personality.AriaPersonalityResources
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.core.assistant.prompt.PromptBuilder
import dev.pampa.pampai.core.assistant.tools.aria.AggiornaPersonalitaTool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20a (PA-21, prove in stile .4a1) · Nelle risposte a «Chiedi ad Aria» delle altre app entra **solo** la base
 * corta (`base-app.md`, al piu' 80 gettoni), una volta, in testa alle regole; **mai** `soul.md` (una sentinella scritta
 * nella personalita' non arriva al modello), mai la base lunga, mai lo strumento `aggiorna_personalita`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistPersonalityTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val db: PampaiDatabase = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).allowMainThreadQueries().build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun close() {
    scope.cancel()
    db.close()
  }

  @Test fun answerCarriesOnlyTheShortBase() = runBlocking {
    // Una personalita' con una sentinella, come quella che l'utente avrebbe nella chat di PampAI.
    val store = PersonalityStore(InMemoryPersonalityFiles())
    store.applyUserEdit("## Il mio carattere\nAnima-sentinella-7731.\n## Con te\nCon-te-sentinella-4410.\n## Cose che ho imparato", 1L)
    val kit = ExecutorKit(context, db, scope)
    kit.executor.execute(assistCall(), RecordingSink())
    val request = kit.model.requests.first()
    val system = request.messages.filterIsInstance<Message.System>().joinToString("\n") { it.text }
    val baseApp = AriaPersonalityResources.externalAppBasePrompt()
    assertTrue("la base corta in testa: $system", system.startsWith(baseApp + "\n\n"))
    assertEquals("«Sei Aria» una volta sola", 1, Regex("Sei Aria").findAll(system).count())
    assertTrue("le regole PA-21 restano", system.contains("Questa domanda arriva da un'altra app del telefono"))
    val sent = kit.model.sent(0)
    assertFalse(sent.contains("sentinella"))
    assertFalse(sent.contains(PromptBuilder.SOUL_HEADER))
    assertFalse(sent.contains("## Il mio carattere"))
    assertFalse("mai la base lunga", sent.contains(AriaPersonalityResources.basePrompt().lines().first()))
    assertTrue(request.tools.none { it.name == AggiornaPersonalitaTool.NAME })
    assertTrue(HistoryCompactor.estimateTokens(baseApp) <= 80)
  }
}
