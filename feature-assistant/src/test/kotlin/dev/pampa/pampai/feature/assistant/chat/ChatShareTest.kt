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
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.pampa.pampai.core.assistant.chat.ChatShareFiles
import dev.pampa.pampai.core.assistant.db.MessageStatus
import dev.pampa.pampai.feature.assistant.session.SessionModalRoot
import dev.pampa.pampai.feature.assistant.theme.PampaiTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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

  private fun chatFolders() = ChatShareFiles(context).root().listFiles().orEmpty().filter { it.name.startsWith(ChatShareFiles.PREFIX) }

  @Test
  fun shareSendsTheWholeChatReadOnly() {
    val f = ChatVmFixture(context)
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
    shares[0].performClick()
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
}
