package dev.pampa.pampai.assist

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistBitmapImageCodec
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEdit
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditConfirmation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditOutput
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditWork
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRaster
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResultRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistResults
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTextChats
import dev.antigravity.fluidengine.ai.bridge.assist.DirectoryAiAssistImageTemps
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.RicevuteFoto
import dev.pampa.pampai.core.assistant.assist.transcribe.PampaiResultIndex
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.DataStartupMarks
import dev.pampa.pampai.core.assistant.startup.DataStartupStep
import dev.pampa.pampai.core.assistant.startup.usable
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBinder

/**
 * F12.pampai.27a · Tappa 6: isolamento reale fra app con UID diversi (anche firmate uguali) attraverso
 * `PampaiAssistHost` / `ContentProvider` Android e `AiAssistResultRegistry` + `AiAssistResultProvider` reali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AssistTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PampaiAssistHostFotoTest {

  private val app: AssistTestApp get() = ApplicationProvider.getApplicationContext()

  @After fun ripulisci() {
    app.gateHost = null
    TestResultProvider.activeRegistry = null
    ShadowBinder.reset()
  }

  @Test fun altraAppNonLeggeNeRitiraLaCopia() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    val resultsDir = AiAssistResults.directory(app)
    val tempsDir = File(app.noBackupFilesDir, "image-edit/in-uid-test")
    resultsDir.deleteRecursively()
    tempsDir.deleteRecursively()
    app.getSharedPreferences(PampaiAssistHosting.CONSENTS, android.content.Context.MODE_PRIVATE).edit().clear().commit()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    try {
      // Registra tre app Pampa con la stessa firma (Robolectric SIGNATURE_MATCH) ma UID distinti.
      registerPackage(GALLERY, UID_GALLERY)
      registerPackage(KEYBOARD, UID_KEYBOARD)
      registerPackage(NOTES, UID_NOTES)

      val startup = DataStartup(
        steps = setOf(object : DataStartupStep {
          override val key = "db-uid-test"
          override val order = 0
          override val once = false
          override suspend fun run() { db.openHelper.writableDatabase }
        }),
        marks = object : DataStartupMarks {
          override fun isDone(key: String) = false
          override fun markDone(key: String) = Unit
        },
        context = app,
      )
      assertTrue(startup.ensureStarted().usable)

      val index = PampaiResultIndex({ db })
      val registry = AiAssistResults.registry(app, index)
      registry.sweep(startup = true)
      TestResultProvider.activeRegistry = registry

      val inputPng = AiAssistBitmapImageCodec.encode(
        AiAssistRaster(32, 24, IntArray(32 * 24) { 0xFF3366CC.toInt() }),
        "image/png",
      )
      val editedPng = AiAssistBitmapImageCodec.encode(
        AiAssistRaster(32, 24, IntArray(32 * 24) { 0xFF22AA66.toInt() }),
        "image/png",
      )
      val inputUri = "content://$GALLERY.ai.attach/f/${UUID.randomUUID()}"

      val reader = object : AiAssistFileReader {
        override fun providerOwner(authority: String): String? =
          authority.removeSuffix(".ai.attach").takeIf { it != authority }
        override fun open(uri: String): AiAssistIncoming {
          if (uri != inputUri) throw FileNotFoundException("non trovato")
          val stream: InputStream = ByteArrayInputStream(inputPng)
          return object : AiAssistIncoming {
            override val stream: InputStream = stream
            override fun checkError() = Unit
            override fun close() = stream.close()
          }
        }
      }

      val editor = object : AiAssistImageEditor {
        override fun capabilities(caller: AiAssistCaller) = AiAssistImageEditCapabilities(
          ready = true,
          cost = AiAssistImageEdit.CostFree,
          service = "OpenRouter",
          model = "copione/foto-gratis:free",
        )
        override suspend fun confirm(request: AiAssistImageEditConfirmation): Boolean = true
        override suspend fun edit(call: AiAssistImageEditCall) = AiAssistImageEditOutput(
          image = editedPng,
          mime = "image/png",
          text = null,
          service = "OpenRouter",
          model = "copione/foto-gratis:free",
          cost = AiAssistImageEdit.CostFree,
        )
      }

      val ricevute = RicevuteFoto(dagger.Lazy { db }, startup)
      withContext(Dispatchers.IO) {
        ricevute.riconcilia(dev.pampa.pampai.core.assistant.durable.BudgetLedger(db)) { false }
      }

      lateinit var editHost: AiAssistImageEditHost
      val work = AiAssistImageEditWork { pkg, id ->
        scope.launch { editHost.runWork(pkg, id) }
        true
      }
      editHost = AiAssistImageEditHost(
        editor = editor,
        reader = reader,
        temps = DirectoryAiAssistImageTemps(tempsDir),
        receipts = ricevute,
        work = work,
        codec = AiAssistBitmapImageCodec,
        scope = scope,
      )

      val host = PampaiAssistHosting.build(
        context = app,
        executor = app.executor,
        history = null,
        ready = { ReadyState(true) },
        devBuild = false,
        texts = AiAssistTextChats(app.chats),
        results = registry,
        parts = listOf(editHost),
      )
      app.gateHost = host

      // Consenti Gallery e Keyboard (entrambe ammesse a ScopeImageEdit!) e Notes (stessa firma).
      host.setAppConsent(GALLERY, AiAssistConsentState.Allowed)
      host.setNeedConsent(GALLERY, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      host.setAppConsent(KEYBOARD, AiAssistConsentState.Allowed)
      host.setNeedConsent(KEYBOARD, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      host.setAppConsent(NOTES, AiAssistConsentState.Allowed)

      // Provider reali Android: PampaiAssistHost non modificato + AiAssistResultProvider reale.
      val hostProvider = Robolectric.buildContentProvider(PampaiAssistHost::class.java).create(
        ProviderInfo().apply {
          authority = "${app.packageName}.ai.assist.uidtest"
          name = PampaiAssistHost::class.java.name
          packageName = app.packageName
          exported = true
        },
      ).get()
      val resultProvider = Robolectric.buildContentProvider(TestResultProvider::class.java).create(
        ProviderInfo().apply {
          authority = AiAssistResults.authority(app)
          name = TestResultProvider::class.java.name
          packageName = app.packageName
          exported = false
          grantUriPermissions = true
        },
      ).get()

      // 1. MyCloud Gallery (UID A) avvia e completa una modifica foto.
      val opId = AiAssistImageEdit.newOpId()
      ShadowBinder.setCallingUid(UID_GALLERY)
      val acceptResp = callHost(
        hostProvider,
        AiAssistImageEdit.MethodEdit,
        """{"protocol":5,"opId":"$opId","history":"none","lang":"it","untrusted":false,"origin":"foreground","imageEdit":{"instruction":"aumenta contrasto","image":{"uri":"$inputUri","mime":"image/png","size":${inputPng.size},"width":32,"height":24},"output":{"mime":"same"}}}""",
      )
      assertNull("Gallery accettata: $acceptResp", acceptResp["error"])

      var doneGallery: JsonObject? = null
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
      while (System.nanoTime() < deadline) {
        ShadowBinder.setCallingUid(UID_GALLERY)
        val status = callHost(hostProvider, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
        val done = status["done"] as? JsonObject
        if (done != null) {
          doneGallery = done
          break
        }
        assertNull("errore inatteso su Gallery: $status", status["failure"])
        Thread.sleep(20)
      }
      val done = requireNotNull(doneGallery) { "timeout consegna copia a Gallery" }
      val result = done["result"]!!.jsonObject
      val resultId = ((result["id"] ?: result["resultId"]) as JsonPrimitive).content
      val resultUri = Uri.parse((result["uri"] as JsonPrimitive).content)
      val expectedSha256 = (result["sha256"] as JsonPrimitive).content

      // Conferma che Gallery (UID A) legge la copia integra.
      ShadowBinder.setCallingUid(UID_GALLERY)
      val galleryBytes = readAll(resultProvider, resultUri)
      assertEquals(expectedSha256, sha256Hex(galleryBytes))

      // 2. Seconda app ammessa con stessa firma e UID B diverso (Fluid Keyboard, anch'essa con ScopeImageEdit!):
      //    non puo' ne' leggere (openFile, getType, query, image_edit_status) ne' ritirare/rilasciare (image_edit_release, result_release, cancel).
      ShadowBinder.setCallingUid(UID_KEYBOARD)
      assertThrows("UID Keyboard non puo' aprire la copia di Gallery", SecurityException::class.java) {
        resultProvider.openFile(resultUri, "r")
      }
      assertNull("UID Keyboard non puo' leggere MIME della copia di Gallery", resultProvider.getType(resultUri))
      assertNull("UID Keyboard non puo' leggere metadati OpenableColumns della copia di Gallery", resultProvider.query(resultUri, null, null, null, null))

      val kbStatus = callHost(hostProvider, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
      assertEquals("Keyboard non vede la modifica di Gallery", "false", kbStatus["known"]?.toString())
      assertNull("Keyboard non riceve done della copia di Gallery", kbStatus["done"])

      val kbRelease = callHost(hostProvider, AiAssistImageEdit.MethodRelease, """{"protocol":5,"opId":"$opId"}""")
      assertEquals("Keyboard non puo' rilasciare la modifica di Gallery", "0", kbRelease["released"]?.toString())

      val kbResultRelease = callHost(hostProvider, "result_release", """{"ids":["$resultId"]}""")
      assertEquals("Keyboard non puo' rilasciare il resultId di Gallery", "0", kbResultRelease["released"]?.toString())

      callHost(hostProvider, AiAssistImageEdit.MethodCancel, """{"protocol":5,"opId":"$opId"}""")

      // 3. Terza app ammessa con stessa firma e UID C diverso (Pampa Notes): stesso blocco totale.
      ShadowBinder.setCallingUid(UID_NOTES)
      assertThrows("UID Notes non puo' aprire la copia di Gallery", SecurityException::class.java) {
        resultProvider.openFile(resultUri, "r")
      }
      assertNull("UID Notes non puo' leggere MIME", resultProvider.getType(resultUri))
      assertNull("UID Notes non puo' leggere metadati", resultProvider.query(resultUri, null, null, null, null))
      val notesStatus = callHost(hostProvider, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
      assertEquals(AiAssistError.NotAuthorized, (notesStatus["error"] as? JsonPrimitive)?.content)
      assertNull(notesStatus["done"])
      val notesRelease = callHost(hostProvider, AiAssistImageEdit.MethodRelease, """{"protocol":5,"opId":"$opId"}""")
      assertEquals("0", notesRelease["released"]?.toString())
      val notesResultRelease = callHost(hostProvider, "result_release", """{"ids":["$resultId"]}""")
      assertEquals("0", notesResultRelease["released"]?.toString())

      // 4. Ritorno a MyCloud Gallery (UID A): la copia e' ancora integra, presente su disco e nell'indice, e leggibile solo da lei.
      ShadowBinder.setCallingUid(UID_GALLERY)
      assertEquals("image/png", resultProvider.getType(resultUri))
      resultProvider.query(resultUri, null, null, null, null).use { cursor ->
        assertNotNull("Gallery legge metadati della propria copia", cursor)
        assertTrue(cursor!!.moveToFirst())
        val name = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        val size = cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE))
        assertTrue(name.isNotBlank())
        assertEquals(galleryBytes.size.toLong(), size)
      }
      val galleryBytesAfter = readAll(resultProvider, resultUri)
      assertArrayEquals("copia di Gallery rimasta identica dopo i tentativi di altri UID", galleryBytes, galleryBytesAfter)
      assertEquals(expectedSha256, sha256Hex(galleryBytesAfter))

      val statusGalleryAfter = callHost(hostProvider, AiAssistImageEdit.MethodStatus, """{"protocol":5,"opId":"$opId"}""")
      val doneAfter = statusGalleryAfter["done"] as? JsonObject
      assertNotNull("image_edit_status per Gallery consegna ancora la copia: $statusGalleryAfter", doneAfter)
      assertEquals(expectedSha256, (doneAfter!!["result"]!!.jsonObject["sha256"] as JsonPrimitive).content)

      withContext(Dispatchers.IO) {
        val row = db.assistResults().get(resultId)
        assertNotNull("voce assist_results ancora presente", row)
        assertTrue("file fisico ancora presente su disco", File(resultsDir, row!!.file).isFile)
      }
    } finally {
      scope.cancel()
      db.close()
      resultsDir.deleteRecursively()
      tempsDir.deleteRecursively()
    }
  }

  private fun registerPackage(pkg: String, uid: Int) {
    val pm = shadowOf(app.packageManager)
    val info = PackageInfo().apply {
      packageName = pkg
      applicationInfo = ApplicationInfo().apply {
        packageName = pkg
        this.uid = uid
      }
    }
    pm.installPackage(info)
    pm.setPackagesForUid(uid, pkg)
  }

  private fun callHost(provider: PampaiAssistHost, method: String, json: String): JsonObject {
    val out = provider.call(method, null, Bundle().apply { putString(Wire.KEY_JSON, json) })
    return Json.parseToJsonElement(out.getString(Wire.KEY_JSON)!!).jsonObject
  }

  private fun readAll(provider: AiAssistResultProvider, uri: Uri): ByteArray =
    provider.openFile(uri, "r").use { pfd -> ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() } }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  class TestResultProvider : AiAssistResultProvider() {
    override fun registry(): AiAssistResultRegistry = activeRegistry ?: throw FileNotFoundException(AiAssistError.ResultGone)
    companion object {
      @Volatile var activeRegistry: AiAssistResultRegistry? = null
    }
  }

  private companion object {
    const val GALLERY = "dev.pampa.mycloudgallery"
    const val KEYBOARD = AiAssistPolicy.KeyboardPackage
    const val NOTES = "dev.pampa.pampanotes"
    const val UID_GALLERY = 10_300
    const val UID_KEYBOARD = 10_200
    const val UID_NOTES = 10_400
  }
}
