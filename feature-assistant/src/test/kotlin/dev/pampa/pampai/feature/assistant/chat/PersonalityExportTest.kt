package dev.pampa.pampai.feature.assistant.chat

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.pampa.pampai.core.assistant.db.ConversationsRepository
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.personality.InMemoryPersonalityFiles
import dev.pampa.pampai.core.assistant.personality.PersonalityStore
import dev.pampa.pampai.feature.assistant.personality.PersonalityViewModel
import dev.pampa.pampai.feature.assistant.personality.PersonalityWrites
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2.0.2 · «Scarica soul.md»: chi lo riceve può aprirlo anche dopo «Elimina tutto», finché non scade. L'Uri è finto, come in `ChatShareTest`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersonalityExportTest {

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  @Before fun uris() {
    FluidShareFiles.overrideUrisForTesting { file -> Uri.parse("content://prova/${file.parentFile?.name}/${file.name}") }
  }

  @After fun reset() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidShareFiles.root(context).deleteRecursively()
  }

  @Test
  fun exportCanBeReadAfterDeletingHistoryUntilItExpires() = runBlocking {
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
}
