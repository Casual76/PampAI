package dev.pampa.pampai.core.assistant.bridge

import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.*
import dev.antigravity.fluidengine.ai.orchestrator.ConfirmationOutcome
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.receipts.*
import dev.pampa.pampai.core.assistant.settings.PampaiSettingsStore
import dev.pampa.pampai.core.assistant.tools.PampaiToolContext
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteWriteReceiptTest {
  private val app: Context = ApplicationProvider.getApplicationContext()
  private val catalog = sourceCatalog("cv").copy(tools = listOf(
    RemoteToolInfo("agenda_aggiungi_evento", "data", "Aggiungi evento", Schema.obj(emptyMap()), true, false, true),
  ))
  private val call = ToolCall("evento", "cv_agenda_aggiungi_evento", buildJsonObject {})

  private fun tool(catalog: RemoteCatalog = this.catalog): AiTool<PampaiToolContext> {
    val prepared = prepareHost(catalog.packageName, catalog.appLabel, RemoteAvailability.INSTALLED_OK, catalog,
      BridgeNegotiation(), AiToolClient(app), AriaRemoteToolHost, PampaiVariant.Release)
    val holder = RegistryHolder()
    holder.setRemote(listOf(requireNotNull(prepared.mounted)))
    return requireNotNull(holder.catalog.value.registry.find("${catalog.domain}_${catalog.tools.single().name}"))
  }

  private class Agenda : ContentProvider() {
    var descriptions = 0
    var saves = 0
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
      if (method == BridgeProtocol.METHOD_RUN) {
        saves++
        throw DeadObjectException()
      }
      if (method == BridgeProtocol.METHOD_DESCRIBE) descriptions++
      return Bundle()
    }
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  }

  @Test fun actionsOffStopsRemoteWriteBeforeConfirmationAndRecordsARefusal() = runBlocking {
    checkRefusal(catalog)
    // Anche un'app che segnala solo la conferma, come per una bozza, scrive.
    checkRefusal(catalog.copy(domain = "mail", tools = listOf(catalog.tools.single().copy(name = "crea_bozza", action = false))))
  }

  private suspend fun checkRefusal(catalog: RemoteCatalog) {
    val agenda = Agenda()
    ShadowContentResolver.registerProviderInternal(catalog.authority, agenda)
    val ctx = PampaiToolContext.isolated(app, PampaiSettingsStore(app), ZoneId.of("UTC"), Locale.ITALIAN, { 1L },
      actionsEnabled = false, confirm = { _, _, _ -> error("Conferma inattesa") })
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val write = tool(catalog)
      val call = this.call.copy(name = write.name)
      assertTrue(write.isAction)
      val attempt = OperationLedger(db).attempt(1, "domanda", 2, { write.isAction })
      val id = attempt.prepare(call)
      val output = write.run(call.arguments, ctx, id)
      attempt.onOutput(call, id, output)
      assertEquals(0, agenda.descriptions)
      assertEquals(0, agenda.saves)
      assertEquals(ctx.requireActions(), output)
      val trace = ctx.traces.single()
      assertFalse(trace.ok)
      assertFalse(trace.started)
      assertEquals(ToolOutcome.ERROR, trace.outcome)
      val receipt = db.operations().writesOf(1).single().toReceipt()
      assertTrue(receipt.settled)
      assertEquals(ToolOutcome.ERROR, receipt.result.outcome)
      assertEquals("actions_disabled", receipt.result.error?.code)
      assertTrue(receipt.result.error?.message.orEmpty().contains("azioni disattivate"))
      assertFalse(output.modelText(2000, write = true).contains("esito incerto"))
    } finally { db.close() }
  }

  @Test fun lostReplyAfterSaveAsksToCheckBeforeRepeating() = runBlocking {
    val agenda = Agenda()
    ShadowContentResolver.registerProviderInternal(catalog.authority, agenda)
    val ctx = PampaiToolContext.isolated(app, PampaiSettingsStore(app), ZoneId.of("UTC"), Locale.ITALIAN, { 1L },
      actionsEnabled = true, confirm = { _, _, _ -> ConfirmationOutcome.CONFIRMED })
    val db = Room.inMemoryDatabaseBuilder(app, PampaiDatabase::class.java).build()
    try {
      val ledger = OperationLedger(db)
      val first = ledger.attempt(1, "domanda", 2, { true })
      val id = first.prepare(call)
      val output = tool().run(call.arguments, ctx, id)
      first.onOutput(call, id, output)
      val row = db.operations().writesOf(1).single()
      val receipt = row.toReceipt()
      val check = "L'app non ha risposto. Controlla se l'azione è già riuscita prima di rifarla."
      assertEquals(1, agenda.saves)
      assertEquals(id.operationId, receipt.result.operation?.id)
      assertEquals(ToolOutcome.UNCERTAIN, receipt.result.outcome)
      assertEquals(false, receipt.result.error?.retryable)
      assertEquals("remote_unknown_effect", receipt.result.error?.code)
      assertEquals(check, receipt.result.error?.message)
      assertEquals(check, receipt.text)
      assertEquals("processo terminato", receipt.result.data?.get("transportCause")?.jsonPrimitive?.content)
      val model = output.modelText(2000, write = true)
      assertTrue(model.contains(check))
      assertFalse(model.contains("riprova"))
      assertFalse(model.contains("processo terminato"))
      val oldMessage = "l'app non risponde: aprila e riprova (processo terminato)"
      val oldResult = ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("remote_unknown_effect", oldMessage))
      val old = row.copy(outputText = oldMessage, resultJson = ReceiptCodec.encode(oldResult).toString())
      assertEquals(check, old.toReceipt().result.error?.message)
      assertEquals(oldMessage, old.copy(isWrite = false).toReceipt().result.error?.message)
      try {
        ledger.attempt(1, "domanda", 3, { true }).prepare(call.copy(id = "rigenera"))
        fail("Secondo invio consentito")
      } catch (e: PreviousOperationRequiresDecision) {
        assertEquals(id.operationId, e.previous.operationId)
      }
      assertEquals(1, agenda.saves)
    } finally { db.close() }
  }
}
