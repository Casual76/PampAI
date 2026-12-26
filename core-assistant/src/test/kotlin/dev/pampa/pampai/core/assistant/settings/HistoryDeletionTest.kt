package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.attachments.PendingAttachment
import dev.pampa.pampai.core.assistant.chat.ChatLeftovers
import dev.pampa.pampai.core.assistant.db.Anchor
import dev.pampa.pampai.core.assistant.db.AttachmentKind
import dev.pampa.pampai.core.assistant.runtime.PampaiConfirmationGate
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryDeletionTest {
  private val w = SettingWorld()
  private val photo = PendingAttachment(AttachmentKind.IMAGE, "image/jpeg", "prova.jpg", byteArrayOf(3, 5, 7))

  @After fun close() = w.close()

  private suspend fun withPhoto(): Long {
    val id = w.chat("Con foto")
    w.conversations.startTurn(id, Anchor.Continue, "Guarda", AskMode.TEXT, listOf(photo), w.now)
    return id
  }

  private suspend fun checkPhoto(id: Long) {
    assertNotNull(w.conversations.conversation(id))
    val question = w.conversations.observeMessages(id).first().first()
    assertEquals("Guarda", question.text)
    assertArrayEquals(photo.bytes, File(question.attachments.single().path).readBytes())
  }

  @Test fun historyIsChosenBeforeTheTapAndBeforeTheLog() = runBlocking {
    val old = w.chat()
    var duringWrite = 0L
    val files = object : SettingChangesFiles by w.files {
      override suspend fun write(name: String, text: String) {
        duringWrite = withPhoto()
        w.files.write(name, text)
      }
    }
    val executor = SettingChangeExecutor(
      w.pampai, w.ai, w.engine, w.personality, SettingChangesStore(files, Dispatchers.Unconfined),
      w.conversations, w.ports, { w.now }, { "cambio" },
    )
    val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
    val turn = gate.forTurn()
    val ctx = w.ctx(old, w.answer(old), executor = executor, gate = gate)
    val request = async { withContext(turn) { w.impose(ctx, "cancella_cronologia") } }
    val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
    val beforeTap = withPhoto()
    turn.gate.resolve(pending.id, true)
    val result = request.await()
    assertFalse(result.text, result.refused() || result.notConfirmed())
    ctx.drainAfterTurn().single().invoke()
    assertNull(w.conversations.conversation(old))
    checkPhoto(beforeTap)
    checkPhoto(duringWrite)
  }

  @Test fun evenWhenAllChatsWereChosenTheCleanupCannotTakeANewOne() = runBlocking {
    val old = w.chat()
    val ctx = w.ctx(old, w.answer(old))
    assertFalse(w.impose(ctx, "cancella_cronologia").refused())
    var born = 0L
    w.cleanup.beforeDeleteAll = { born = withPhoto() }
    ctx.drainAfterTurn().single().invoke()
    assertNull(w.conversations.conversation(old))
    checkPhoto(born)
  }

  @Test fun anotherConfirmationInFrontDelaysTheChoiceOfChats() = runBlocking {
    val old = w.chat()
    val gate = PampaiConfirmationGate(AiConfirmationGate(), w.pampai)
    val turn = gate.forTurn()
    val ctx = w.ctx(old, w.answer(old), gate = gate)
    val other = async { withContext(turn) { ctx.confirmSafety("chiama", "Prima conferma", null) } }
    val first = withTimeout(5_000) { turn.gate.current.filterNotNull().first() }
    val request = async(start = CoroutineStart.UNDISPATCHED) {
      withContext(turn) { w.impose(ctx, "cancella_cronologia") }
    }
    assertEquals("la conferma di Aria aspetta ancora", 0, w.cleanup.snapshots)
    val inQueue = withPhoto()
    turn.gate.resolve(first.id, false)
    other.await()
    val pending = withTimeout(5_000) { turn.gate.current.filterNotNull().first { it.id != first.id } }
    val after = withPhoto()
    turn.gate.resolve(pending.id, true)
    assertFalse(request.await().refused())
    ctx.drainAfterTurn().single().invoke()
    assertNull(w.conversations.conversation(inQueue))
    checkPhoto(after)
  }

  @Test fun stuckPhotoIsReportedAndRetriedAfterDeletingHistory() = stuckPhoto(history = true)

  @Test fun stuckPhotoIsReportedAndRetriedAfterDeletingOneChat() = stuckPhoto(history = false)

  private fun stuckPhoto(history: Boolean) = runBlocking {
    val old = withPhoto()
    val file = File(w.db.attachments().listByConversation(old).single().path)
    w.conversations.leftovers = ChatLeftovers(w.app) { it != file && it.delete() }
    val ctx = w.ctx(old, w.answer(old))
    val out = if (history) w.impose(ctx, "cancella_cronologia") else w.impose(ctx, "cancella_chat", "corrente")
    assertFalse(out.text, out.refused())
    val born = withPhoto()
    ctx.drainAfterTurn().single().invoke()
    assertNull(w.conversations.conversation(old))
    assertTrue(file.exists())
    val notice = w.conversations.cleanupNotice.value
    if (history) assertEquals(ChatLeftovers.SOMETHING_LEFT, notice) else assertTrue(notice.orEmpty().contains("La chat"))
    assertTrue(file.path in File(w.app.noBackupFilesDir, "da-togliere.txt").readLines())
    checkPhoto(born)
    assertTrue(ChatLeftovers(w.app).retryPending())
    assertFalse(file.exists())
    checkPhoto(born)
  }

  @Test fun failureOnTheSecondChatRollsBackBoth() = runBlocking {
    val first = withPhoto()
    val second = w.chat()
    val ctx = w.ctx(second, w.answer(second))
    assertFalse(w.impose(ctx, "cancella_cronologia").refused())
    val born = withPhoto()
    // Si ferma alla seconda riga tolta, qualunque sia: la prima e' gia' andata e deve tornare.
    val total = w.conversations.allIds().size
    w.db.openHelper.writableDatabase.execSQL(
      "CREATE TRIGGER stop_delete BEFORE DELETE ON conversations WHEN (SELECT COUNT(*) FROM conversations) < $total BEGIN SELECT RAISE(ABORT, 'alla seconda'); END",
    )
    val step = ctx.drainAfterTurn().single()
    val error = runCatching { step() }.exceptionOrNull()
    assertTrue("$error", generateSequence(error) { it.cause }.any { "alla seconda" in it.message.orEmpty() })
    checkPhoto(first)
    assertNotNull(w.conversations.conversation(second))
    checkPhoto(born)
  }
}
