package dev.pampa.pampai.core.assistant.settings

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

  @Test fun failedWriteRollsBack() = runBlocking {
    w.changes.ensureLoaded()
    w.files.writeFailure = IOException("disco pieno")
    val before = components.read("followUps")
    val out = w.impose(w.ctx(conversationId = w.chat()), "suggerimenti", flip("followUps"))
    assertTrue(out.text, out.refused())
    assertEquals("se la cronologia non si scrive il cambio torna indietro", before, components.read("followUps"))
  }
}
