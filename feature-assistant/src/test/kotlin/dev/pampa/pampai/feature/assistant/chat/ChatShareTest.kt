package dev.pampa.pampai.feature.assistant.chat

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.pampa.pampai.core.assistant.chat.ChatShareFiles
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.feature.assistant.personality.PersonalityViewModel
import dev.pampa.pampai.feature.assistant.personality.PersonalityWrites
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F12.pampai.6b2 (§ 2.3–2.4, § 9.2b.5, § 9.2b.8, § 9.2b.11) · «Condividi» dalla pagina: la chat intera come file Markdown nel
 * selettore di Android, in sola lettura, da qualunque risposta (anche da sotto una fallita), un selettore solo per un doppio
 * tocco. L'autorita' vera `${applicationId}.fluid.share` si controlla nel manifest risultante e sull'emulatore: qui l'Uri
 * viene da `FluidShareFiles.overrideUrisForTesting` (sul JVM di Windows il `FileProvider` non trova le sue radici).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatShareTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  @Before fun uris() {
    FluidShareFiles.overrideUrisForTesting { file -> Uri.parse("content://dev.pampa.pampai.fluid.share/${file.parentFile?.name}/${file.name}") }
    ChatShareFiles(context).deleteAll()
  }

  @After fun reset() {
    FluidShareFiles.overrideUrisForTesting(null)
    ChatShareFiles(context).root().deleteRecursively()
  }

  @Test
  fun folderIsTheEngineOne() {
    assertEquals(FluidShareFiles.Folder, ChatShareFiles.FOLDER)
    assertEquals(FluidShareFiles.root(context).canonicalPath, ChatShareFiles(context).root().canonicalPath)
  }

  @Test
  fun personalityExportCanBeReadAfterDeletingHistoryUntilItExpires() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(context, PampaiDatabase::class.java).build()
    try {
      val repo = ConversationsRepository(context, db.conversations(), db.messages(), db.attachments(), db.runs(), Json, db)
      repo.createConversation("Prova", 1)
      val store = PersonalityStore(InMemoryPersonalityFiles(), Dispatchers.Unconfined)
      val vm = PersonalityViewModel(context, store, PersonalityWrites())
      val expected = store.exportSoulMarkdown()
      val export = checkNotNull(vm.exportFile())
      val uri = FluidShareItem.file(context, export, "text/markdown").uris.single()
      val second = checkNotNull(vm.exportFile())
      assertTrue("ogni uscita ha una scadenza sua", second.parentFile != export.parentFile)
      repo.deleteAll()
      // L'Uri di prova usa le stesse due parti del percorso, cartella e nome. Il destinatario apre solo ora.
      val file = uri.pathSegments.fold(FluidShareFiles.root(context)) { parent, name -> File(parent, name) }
      assertEquals(expected, file.readText())
      val day = 24 * 60 * 60_000L
      val created = file.parentFile!!.lastModified()
      FluidShareFiles.clean(context, now = created + day - 1)
      assertTrue(file.exists())
      FluidShareFiles.clean(context, now = created + day + 1)
      assertFalse(file.exists())
    } finally { db.close() }
  }

  /**
   * Aspetta facendo girare la coda principale a ogni controllo. Serve quando si legge solo `sharing`: il file si scrive su IO, e
   * senza la coda il ViewModel non riprende mai. Le attese che leggono `rule.activity` la fanno gia' girare.
   */
  private fun idleUntil(condition: () -> Boolean) = rule.waitUntil(10_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); condition() }

  private fun chatFolders() = ChatShareFiles(context).root().listFiles().orEmpty().filter { it.name.startsWith(ChatShareFiles.PREFIX) }

  @Test
  fun shareSendsTheWholeChatReadOnly() {
    val f = ChatVmFixture(context)
    // Due tocchi nello stesso istante, anche se il file e' pronto fra l'uno e l'altro.
    f.vm.shareClock = { 5_000L }
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Come si fa la carbonara?"),
      ChatVmFixture.answer(11, 10, "Con le uova e il guanciale."),
      ChatVmFixture.question(12, "E per sei?").copy(parentId = 11L),
      ChatVmFixture.answer(13, 12, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
    // Da sotto la risposta fallita (la sua riga c'e' sempre), due tocchi di fila: un selettore solo, una cartella sola.
    val shares = rule.onAllNodesWithTag(SHARE_TAG, useUnmergedTree = true)
    shares[0].performClick()
    rule.waitForIdle()
    val whole = rule.onNodeWithText(AnswerShare.CHAT)
    whole.performClick()
    runCatching { whole.performClick() }
    rule.waitUntil(10_000) { shadowOf(rule.activity).peekNextStartedActivity() != null }
    rule.waitForIdle()
    val chooser = shadowOf(rule.activity).nextStartedActivity
    assertNull("un selettore solo", shadowOf(rule.activity).nextStartedActivity)
    assertEquals("una cartella sola", 1, chatFolders().size)
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("text/markdown", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
    assertNotNull(uri)
    val clip: ClipData = send.clipData!!
    assertEquals(uri, clip.getItemAt(0).uri)
    assertTrue("solo lettura", send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    assertEquals("mai scrittura", 0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    assertEquals("Conversazione di prova", send.getStringExtra(Intent.EXTRA_SUBJECT))
    val file = File(chatFolders().single(), "Conversazione di prova.md")
    assertTrue(file.exists())
    val text = file.readText()
    assertTrue("la chat intera", "Come si fa la carbonara?" in text && "Con le uova e il guanciale." in text && "_Risposta non riuscita._" in text)
  }

  /**
   * Il secondo tocco arriva quando il file e' gia' pronto (una chat corta) e il selettore si sta ancora aprendo: il tasto e'
   * gia' riacceso, ma non si apre un secondo selettore. Passato [SHARE_GUARD_MILLIS] «Condividi» funziona di nuovo.
   */
  @Test
  fun secondTapOnAReadyFileOpensNothing() {
    val f = ChatVmFixture(context)
    var clock = 5_000L
    f.vm.shareClock = { clock }
    f.messages.value = listOf(
      ChatVmFixture.question(10, "Come si fa la carbonara?"),
      ChatVmFixture.answer(11, 10, "Con le uova e il guanciale."),
      ChatVmFixture.question(12, "E per sei?").copy(parentId = 11L),
      ChatVmFixture.answer(13, 12, "", status = MessageStatus.FAILED, failureKind = FailureKind.NETWORK),
    )
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
    val shares = rule.onAllNodesWithTag(SHARE_TAG, useUnmergedTree = true)
    fun shareChat() {
      shares[0].performClick()
      rule.waitForIdle()
      rule.onNodeWithText(AnswerShare.CHAT).performClick()
      rule.waitForIdle()
    }
    shareChat()
    idleUntil { !f.vm.sharing.value && shadowOf(rule.activity).peekNextStartedActivity() != null }
    assertNotNull("il primo selettore", shadowOf(rule.activity).nextStartedActivity)

    clock += SHARE_GUARD_MILLIS - 1
    shareChat()
    idleUntil { !f.vm.sharing.value }
    rule.waitForIdle()
    assertNull("nessun secondo selettore", shadowOf(rule.activity).nextStartedActivity)
    assertEquals("una cartella sola", 1, chatFolders().size)

    clock += 1
    shareChat()
    rule.waitUntil(10_000) { shadowOf(rule.activity).peekNextStartedActivity() != null }
    assertEquals("poi si condivide di nuovo", 2, chatFolders().size)
  }

  /**
   * Giro 1 di correzioni (nota 13 dell'interfaccia, nota 9 della logica) · Il file e' pronto mentre nessuna pagina lo aspetta
   * (l'attivita' si sta ricreando per una rotazione): resta li', e la pagina nuova lo riceve e apre il selettore. Prima un
   * `SharedFlow` senza `replay` lo perdeva.
   */
  @Test
  fun readyWithoutPageWaits() = kotlinx.coroutines.runBlocking {
    kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.Dispatchers.Unconfined)
    try {
      val f = ChatVmFixture(context)
      f.messages.value = listOf(ChatVmFixture.question(10, "Come si fa la carbonara?"), ChatVmFixture.answer(11, 10, "Con le uova e il guanciale."))
      f.vm.shareChat()
      kotlinx.coroutines.withTimeout(10_000) { while (f.vm.sharing.value) kotlinx.coroutines.delay(20) }
      val shared = kotlinx.coroutines.withTimeoutOrNull(2_000) { f.vm.shareRequests.first() }
      assertNotNull("il file aspetta la pagina nuova", shared)
      assertTrue(shared!!.file.exists())
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  /**
   * `.6b2-bis` (§ 2.3, § 6.8, D-5) · Il file di un ramo dice «Continuata da «‹nome›»»: col nome di adesso della chat di
   * partenza, e a chat di partenza cancellata con quello preso al momento del ramo.
   */
  @Test
  fun branchFileSaysContinuedFrom() = kotlinx.coroutines.runBlocking {
    kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.Dispatchers.Unconfined)
    try {
      var origin: dev.pampa.pampai.core.assistant.db.Conversation? = ChatVmFixture.conversation(1L).copy(title = "Gita al lago, nome nuovo")
      val f = ChatVmFixture(context, conversationId = 2L) { repo ->
        io.mockk.coEvery { repo.conversation(2L) } returns ChatVmFixture.conversation(2L).copy(title = "Gita finta al lago", forkedFromId = 1L, forkedFromTitle = "Gita finta al lago")
        io.mockk.coEvery { repo.conversation(1L) } answers { origin }
      }
      f.messages.value = listOf(ChatVmFixture.question(10, "Dove andiamo?", conversationId = 2L), ChatVmFixture.answer(11, 10, "Al lago finto.", conversationId = 2L))
      var clock = 0L
      f.vm.shareClock = { clock }
      suspend fun shared(): String {
        clock += SHARE_GUARD_MILLIS
        f.vm.shareChat()
        kotlinx.coroutines.withTimeout(10_000) { while (f.vm.sharing.value) kotlinx.coroutines.delay(20) }
        return kotlinx.coroutines.withTimeout(2_000) { f.vm.shareRequests.first() }.file.readText()
      }
      assertTrue("il nome di adesso", "Continuata da «Gita al lago, nome nuovo»" in shared())
      origin = null
      assertTrue("cancellata: il nome del ramo", "Continuata da «Gita finta al lago»" in shared())
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  /**
   * Giro 1 di correzioni (rilievo 2 della verifica della logica) · In una temporanea il titolo e' la prima domanda: una chiave
   * incollata li' (inventata) non esce ne' nel nome del file (che finisce nell'Uri), ne' nell'oggetto, ne' nel titolo del
   * selettore. Prima era ripulito solo il `# titolo` dentro il file.
   */
  @Test
  fun secretTitleNeverLeaves() {
    val secret = "sk-proj-chiaveinventataperlaprova99"
    val f = ChatVmFixture(context, temporary = true)
    io.mockk.coEvery { f.conversations.conversation(any()) } answers {
      ChatVmFixture.conversation(firstArg(), temporary = true).copy(title = "La mia chiave $secret non va, perché?")
    }
    f.messages.value = listOf(ChatVmFixture.question(10, "La mia chiave non va"), ChatVmFixture.answer(11, 10, "Rigenerala dalle impostazioni."))
    rule.setContent {
      PampaiTheme(EngineSettings()) {
        SessionModalRoot(1L) {
          ChatRoute(bottomInset = 0.dp, backdrops = rememberChatBackdrops(), onChip = {}, onOpenMenu = {}, onOpenSettings = {}, viewModel = f.vm)
        }
      }
    }
    rule.waitForIdle()
    // La riga della risposta riuscita si apre al tocco.
    rule.onNodeWithText("Rigenerala", substring = true, useUnmergedTree = true).performClick()
    rule.waitForIdle()
    rule.onAllNodesWithTag(SHARE_TAG, useUnmergedTree = true)[0].performClick()
    rule.waitForIdle()
    rule.onNodeWithText(AnswerShare.CHAT).performClick()
    rule.waitUntil(10_000) { shadowOf(rule.activity).peekNextStartedActivity() != null }
    val chooser = shadowOf(rule.activity).nextStartedActivity
    @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    val file = chatFolders().single().listFiles()!!.single()
    val seen = listOf(file.name, uri.toString(), send.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty(), send.getStringExtra(Intent.EXTRA_TITLE).orEmpty(),
      send.clipData?.description?.label?.toString().orEmpty())
    seen.forEach { assertFalse("la chiave esce: $it", "sk-proj" in it || "inventataperlaprova99" in it) }
    assertEquals("La mia chiave ${dev.pampa.pampai.core.assistant.chat.ChatMarkdownExport.SCRUBBED} non va, perché?", send.getStringExtra(Intent.EXTRA_SUBJECT))
    assertFalse("inventataperlaprova99" in file.readText())
  }
}
