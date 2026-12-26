package dev.pampa.pampai.core.assistant.settings

import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.pampa.pampai.core.assistant.db.Anchor
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F12.pampai.20b · La cronologia cifrata dei cambi (§ 7.1.4): resta fra un avvio e l'altro, tiene al piu' 200 voci, annulla
 * la voce di adesso, si accorge se nel frattempo l'impostazione e' cambiata di nuovo, e con un file rotto o illeggibile non
 * sovrascrive mai niente (e `imposta` non cambia niente che poi non si potrebbe annullare).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingChangesStoreTest {

  private val w = SettingWorld()
  private val components = SettingComponents(w.pampai, w.ai, w.engine, w.ports)

  @After fun close() = w.close()

  private fun record(id: String, at: Long = 1_000L) = SettingChangeRecord(
    id = id, key = "suggerimenti", title = "Suggerimenti dopo la risposta", summary = "Ho spento i suggerimenti",
    beforeLabel = "Acceso", afterLabel = "Spento", atMillis = at,
  )

  private suspend fun flip(component: String): String = if (components.read(component).toBooleanStrict()) "off" else "on"

  @Test fun persistsAcrossRestarts() = runBlocking {
    val files = InMemorySettingChangesFiles()
    val first = SettingChangesStore(files, Dispatchers.Unconfined)
    assertTrue(first.add(record("a", 1)))
    assertTrue(first.add(record("b", 2)))
    val again = SettingChangesStore(files, Dispatchers.Unconfined)
    again.ensureLoaded()
    assertEquals(listOf("b", "a"), again.state.value.changes.map { it.id })
    assertTrue(again.state.value.loaded)
    assertNull(again.state.value.readOnlyProblem)
    assertNotNull(again.update("a") { it.copy(undone = true) })
    assertTrue(SettingChangesStore(files, Dispatchers.Unconfined).get("a")!!.undone)
  }

  @Test fun keepsAtMostTwoHundred() = runBlocking {
    val store = SettingChangesStore(InMemorySettingChangesFiles(), Dispatchers.Unconfined)
    repeat(SettingChangesStore.MAX_ENTRIES + 5) { assertTrue(store.add(record("r$it", it.toLong()))) }
    val all = store.all()
    assertEquals(SettingChangesStore.MAX_ENTRIES, all.size)
    assertEquals("r204", all.first().id)
    assertEquals("le piu' vecchie escono", "r5", all.last().id)
  }

  @Test fun undoesTheCurrentEntry() = runBlocking {
    val before = components.read("followUps")
    val chat = w.chat()
    val out = w.impose(w.ctx(conversationId = chat, messageId = w.answer(chat)), "suggerimenti", flip("followUps"))
    assertFalse(out.text, out.refused())
    val id = w.changes.all().first().id
    assertTrue(w.executor.undo(id) is SettingUndoResult.Undone)
    assertEquals(before, components.read("followUps"))
    assertTrue(w.changes.get(id)!!.undone)
    assertEquals(SettingUndoResult.AlreadyUndone, w.executor.undo(id))
  }

  @Test fun changedMeanwhileIsStale() = runBlocking {
    val before = components.read("followUps")
    val chat = w.chat()
    val messageId = w.answer(chat)
    w.impose(w.ctx(conversationId = chat, messageId = messageId), "suggerimenti", flip("followUps"))
    val id = w.changes.all().first().id
    // L'utente lo rimette com'era a mano: l'«Annulla» non deve tornare indietro su una scelta piu' recente.
    components.write("followUps", before)
    val other = (!before.toBooleanStrict()).toString()
    components.write("followUps", other)
    components.write("followUps", before)
    val result = w.executor.undo(id)
    assertTrue("$result", result is SettingUndoResult.Stale)
    assertEquals(before, components.read("followUps"))
    val stored = w.changes.get(id)!!
    assertTrue(stored.stale)
    assertFalse(stored.canUndo)
    val card = w.conversations.message(messageId)!!.memoryNotices.single { it.isSettingChange }
    assertTrue("la card dice che e' superato", card.stale)
    assertEquals(SettingChangeExecutor.STALE, card.statusNote)
  }

  @Test fun corruptFileIsReadOnly() = runBlocking {
    val files = InMemorySettingChangesFiles().apply { put(SettingChangesStore.FILE, "{ non e' json") }
    val store = SettingChangesStore(files, Dispatchers.Unconfined)
    store.ensureLoaded()
    assertEquals(SettingChangesStore.UNREADABLE_MESSAGE, store.state.value.readOnlyProblem)
    assertFalse(store.add(record("x")))
    assertNull(store.update("x") { it.copy(undone = true) })
    assertEquals(0, files.writes)
    assertEquals("il file rotto resta com'era", "{ non e' json", files.peek(SettingChangesStore.FILE))
  }

  @Test fun unreadableVaultRefusesChanges() = runBlocking {
    w.files.readFailure = IOException("cassaforte chiusa")
    val before = components.read("followUps")
    val out = w.impose(w.ctx(conversationId = w.chat()), "suggerimenti", flip("followUps"))
    assertTrue(out.text, out.refused())
    assertEquals("senza cronologia niente cambia: non si potrebbe annullare", before, components.read("followUps"))
    assertEquals(0, w.files.writes)
    // «Riprova» quando la cassaforte torna leggibile.
    w.files.readFailure = null
    w.changes.retry()
    assertNull(w.changes.state.value.readOnlyProblem)
  }

  @Test fun retryAfterRestartWithOnlyOneSuccessfulUndoWrite() = runBlocking {
    val chat = w.chat()
    val prep = w.ctx(chat, w.answer(chat))
    assertFalse(w.impose(prep, "suggerimenti", flip("followUps")).refused())
    assertFalse(w.impose(prep, "comandi_rapidi", flip("quickCommands")).refused())
    val first = components.read("followUps")
    val asked = w.answer(chat, "Annulla l'ultimo cambio")
    var attempts = 0
    val files = object : SettingChangesFiles by w.files {
      override suspend fun write(name: String, text: String) {
        if (++attempts == 2) throw IOException("disco pieno")
        w.files.write(name, text)
      }
    }
    fun restart(storage: SettingChangesFiles) = SettingChangeExecutor(
      w.pampai, w.ai, w.engine, w.personality, SettingChangesStore(storage, Dispatchers.Unconfined),
      w.conversations, w.ports, { w.now }, { error("nessun nuovo cambio") },
    )
    val out = w.impose(w.ctx(chat, asked, executor = restart(files)), PampaiSettingCatalog.LAST, action = "annulla")
    assertFalse(out.text, out.refused())
    val again = restart(w.files)
    val retry = w.conversations.startTurn(chat, Anchor.Regenerate(asked), "", AskMode.TEXT, emptyList(), w.now)
    val repeated = w.impose(w.ctx(chat, retry.assistantId, executor = again), PampaiSettingCatalog.LAST, action = "annulla")
    assertEquals("il primo cambio resta", first, components.read("followUps"))
    assertTrue(repeated.text, repeated.text.contains("già annullato"))
    assertEquals(1, attempts)
    val done = again.changes.all().single { it.undone }
    assertEquals(retry.questionId, done.undoneFor)
    assertEquals(asked, done.undoneBy)
  }

  @Test fun undoPersonalitySavesTheQuestionWithTheChange() = runBlocking {
    val chat = w.chat()
    assertFalse(w.impose(w.ctx(chat, w.answer(chat)), "come_risponde", "Usa frasi molto asciutte.").refused())
    val asked = w.answer(chat, "Annulla il cambio")
    val before = w.files.writes
    val out = w.impose(w.ctx(chat, asked), PampaiSettingCatalog.LAST, action = "annulla")
    assertFalse(out.text, out.refused())
    assertEquals(before + 1, w.files.writes)
    val done = SettingChangesStore(w.files, Dispatchers.Unconfined).all().single()
    assertTrue(done.undone)
    assertEquals(w.conversations.message(asked)!!.parentId, done.undoneFor)
    assertEquals(asked, done.undoneBy)
  }

  @Test fun missingAnswerDoesNotAuthorizeAnUnlinkedUndo() = runBlocking {
    val chat = w.chat()
    assertFalse(w.impose(w.ctx(chat, w.answer(chat)), "suggerimenti", flip("followUps")).refused())
    val changed = components.read("followUps")
    assertTrue(w.impose(w.ctx(chat, Long.MAX_VALUE), PampaiSettingCatalog.LAST, action = "annulla").refused())
    assertEquals(changed, components.read("followUps"))
    assertFalse(w.changes.all().single().undone)
  }

  @Test fun failedUndoWriteIsNotReportedAsSuccess() = runBlocking {
    val chat = w.chat()
    val answer = w.answer(chat)
    assertFalse(w.impose(w.ctx(chat, answer), "suggerimenti", flip("followUps")).refused())
    w.files.writeFailure = IOException("disco pieno")
    assertTrue(w.executor.undo(w.changes.all().single().id) is SettingUndoResult.Failed)
    assertFalse(w.changes.all().single().undone)
    assertFalse(w.conversations.message(answer)!!.memoryNotices.single { it.isSettingChange }.undone)
  }

  @Test fun failedWriteRollsBack() = runBlocking {
    w.changes.ensureLoaded()
    w.files.writeFailure = IOException("disco pieno")
    val before = components.read("followUps")
    val out = w.impose(w.ctx(conversationId = w.chat()), "suggerimenti", flip("followUps"))
    assertTrue(out.text, out.refused())
    assertEquals("se la cronologia non si scrive il cambio torna indietro", before, components.read("followUps"))
  }
}
