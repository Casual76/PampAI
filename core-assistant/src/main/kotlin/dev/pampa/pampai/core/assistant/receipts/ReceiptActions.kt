package dev.pampa.pampai.core.assistant.receipts

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.ai.tools.*
import dev.pampa.pampai.core.assistant.db.*
import dev.pampa.pampai.core.assistant.music.FluidifyClient
import dev.pampa.pampai.core.assistant.bridge.SignedPlaylistReader
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.SafeSourceUri
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.core.assistant.sources.WebSourceResolver
import dev.pampa.pampai.core.assistant.tools.RegistryHolder
import dev.pampa.pampai.core.assistant.tools.toolApp
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReceiptActions @Inject constructor(@ApplicationContext private val context: Context,
  private val db: PampaiDatabase, private val fluidify: FluidifyClient,
  private val signedPlaylists: SignedPlaylistReader,
  /** F12.pampai.7a · Il catalogo del ponte verificato per firma: il solo che dice a quale app appartiene uno strumento. */
  private val registry: RegistryHolder,
  /** F12.pampai.7a · La risoluzione al tocco dei rinvii del grounding di Gemini (SSRF-guarded). */
  private val resolver: WebSourceResolver) {
  /** Read-only reconciliation. Missing ID or expected snapshot cannot prove an interrupted write. */
  suspend fun reconcile(row: OperationEntity): ToolOutput? {
    val receipt = row.toReceipt()
    if (receipt.result.entities.any { it.source == "spotify" && it.type == "playlist" }) {
      val fresh = signedPlaylists.read(receipt.result, row.operationId)
      return ToolOutput(row.outputText.orEmpty(), result = fresh)
    }
    val event = receipt.result.entities.firstOrNull { it.source == "android.calendar" && it.type == "event" }
    val args = runCatching { Json.parseToJsonElement(row.argumentsJson).jsonObject }.getOrNull()
    val id = event?.id?.toLongOrNull() ?: args?.get("id")?.jsonPrimitive?.longOrNull
    if (row.toolName.startsWith("evento_") && id != null) {
      val scope = receipt.result.data?.get("scope")?.jsonPrimitive?.contentOrNull
      if (row.toolName == "evento_elimina") {
        // Era una data sola e in mano abbiamo la serie: si ricontrolla quella data. La serie che c'e' ancora non e' un errore.
        val occurrence = receipt.result.data?.get("occurrence") as? JsonObject
        occurrence?.get("begin")?.jsonPrimitive?.longOrNull?.let { return CalendarReceipts.verifyOccurrence(context, id, it, scope) }
        val asked = args?.get("data")?.jsonPrimitive?.contentOrNull
        if (asked != null && id == args["id"]?.jsonPrimitive?.longOrNull && CalendarReceipts.repeats(context, id) != false) {
          return CalendarReceipts.uncertain("Eliminazione della sola data \"$asked\" non verificata: controlla nel calendario. Le altre date non c'entrano", id)
        }
        return CalendarReceipts.verify(context, id, deleted = true, scope = scope)
      }
      val expected = receipt.result.data?.get("expected") as? JsonObject ?: return CalendarReceipts.uncertain("Campi attesi non salvati; serve verifica manuale", id)
      val values = ContentValues().apply { expected.forEach { (k,v) -> put(k, v.jsonPrimitive.content) } }
      if (values.size() == 0) return CalendarReceipts.uncertain("Impossibile provare la scrittura originale", id)
      val readback = CalendarReceipts.verify(context, id, values, scope = scope)
      return if (row.state == "PARTIAL" && readback.result?.outcome == ToolOutcome.COMPLETED) readback.copy(result = readback.result?.copy(outcome = ToolOutcome.PARTIAL)) else readback
    }
    return null
  }

  /** Revalidate on opening, without replaying the operation. UI calls in its coroutine. */
  suspend fun open(receipt: ToolReceipt): String {
    val row = db.operations().get(receipt.operationId) ?: return "Ricevuta non disponibile"
    val current = row.toReceipt()
    val entity = current.result.entities.firstOrNull()
    if (entity?.source == "spotify" && entity.type == "playlist") {
      val fresh = signedPlaylists.read(current.result, row.operationId)
      db.operations().finish(row.operationId, fresh.outcome.name, row.outputText.orEmpty(), ReceiptCodec.encode(fresh).toString(), System.currentTimeMillis())
      val opened = context.packageManager.getLaunchIntentForPackage(FluidifyClient.PACKAGE)?.let { launch(it) } ?: "Fluidify non installata"
      return fresh.error?.let { "${it.message}. $opened" } ?: opened
    }
    if (entity?.source == "android.calendar") {
      val readback = reconcile(row) ?: if (!row.isWrite) CalendarReceipts.verify(context, entity.id.toLongOrNull() ?: return "ID non valido") else return "Stato non verificabile"
      val fresh = if (row.state == "PARTIAL" && readback.result?.outcome == ToolOutcome.COMPLETED) readback.copy(result = readback.result?.copy(outcome = ToolOutcome.PARTIAL)) else readback
      db.operations().finish(row.operationId, fresh.result!!.outcome.name, fresh.text, ReceiptCodec.encode(fresh.result!!).toString(), System.currentTimeMillis())
      if (fresh.result!!.data?.get("deleted")?.jsonPrimitive?.booleanOrNull == true) return fresh.result!!.data?.get("scope")?.jsonPrimitive?.contentOrNull?.let { "Calendario riletto: tolta $it" } ?: "Evento eliminato: stato riletto"
      val eventUri = Uri.parse("content://com.android.calendar/events/${entity.id.toLongOrNull() ?: return "ID non valido"}")
      return launch(Intent(Intent.ACTION_VIEW, eventUri))
    }
    if (receipt.result.sources.any { it.id == "android.clock" }) {
      // SHOW_TIMERS opens the source; it cannot certify the status of this particular request.
      return launch(Intent(AlarmClock.ACTION_SHOW_TIMERS))
    }
    if (entity?.source == "fluidify" || receipt.result.sources.any { it.id == "fluidify" }) {
      val observed = fluidify.nowPlaying()
      if (entity?.type == "playlist") {
        val item = fluidify.item(entity.id) ?: return "Playlist non disponibile per rilettura"
        val tracks = fluidify.children(item.mediaId) ?: return "Brani non disponibili per rilettura"
        val refreshed = receipt.result.copy(data = buildJsonObject {
          put("title", item.title); put("items", buildJsonArray { tracks.forEach { add(buildJsonObject { put("id", it.mediaId); put("title", it.title) }) } })
        }, freshness = ToolFreshness(observedAtMillis = System.currentTimeMillis()))
        db.operations().finish(row.operationId, row.state, row.outputText.orEmpty(), ReceiptCodec.encode(refreshed).toString(), System.currentTimeMillis())
      } else {
        if (observed == null) return "Fluidify non disponibile per rilettura"
        val refreshed = receipt.result.copy(data = buildJsonObject {
          put("playing", observed.playing); put("positionMillis", observed.positionMillis)
          observed.item?.let { put("title", it.title); put("mediaId", it.mediaId) }
        }, freshness = ToolFreshness(observedAtMillis = System.currentTimeMillis()))
        db.operations().finish(row.operationId, row.state, row.outputText.orEmpty(), ReceiptCodec.encode(refreshed).toString(), System.currentTimeMillis())
      }
      // Existing provider exposes playback, no supported playlist detail deep link. Open the app.
      return context.packageManager.getLaunchIntentForPackage(FluidifyClient.PACKAGE)?.let { launch(it) } ?: "Fluidify non installata"
    }
    // F12.pampai.7a · Lo strumento di un'app collegata: il pacchetto lo dice solo il catalogo verificato di adesso, mai la
    // ricevuta; l'indirizzo (ToolCard.open, poi ToolEntityRef.uri, poi ToolSourceRef.uri) passa da SafeSourceUri.
    registry.catalog.value.toolApp(row.toolName)?.packageName?.let { verified ->
      return openVerified(verified, addressCandidates(current.result))
    }
    return "Apertura non disponibile per questa fonte"
  }

  /**
   * F12.pampai.7a · Apre una fonte d'app sotto la risposta. Le fonti di sistema per regola fissa (l'evento del calendario
   * per id numerico, i timer dell'Orologio, Fluidify); un'app del ponte col pacchetto salvato dal catalogo verificato e
   * l'indirizzo ricontrollato qui, con ripiego sull'apertura dell'app. Mai un'eccezione verso la UI.
   */
  fun openSource(source: AppSourceRef): String = when (source.system) {
    AnswerSources.SYSTEM_CALENDAR -> AnswerSources.calendarEventId(source.uri)
      ?.let { launch(Intent(Intent.ACTION_VIEW, Uri.parse(AnswerSources.CALENDAR_EVENTS_PREFIX + it))) }
      ?: "Evento non disponibile"
    AnswerSources.SYSTEM_CLOCK -> launch(Intent(AlarmClock.ACTION_SHOW_TIMERS))
    AnswerSources.SYSTEM_FLUIDIFY ->
      context.packageManager.getLaunchIntentForPackage(FluidifyClient.PACKAGE)?.let { launch(it) } ?: "Fluidify non installata"
    null -> source.appPackage
      ?.takeIf { SafeSourceUri.isPackageName(it) && it in registry.catalog.value.connectedPackages }
      ?.let { verified -> openVerified(verified, listOfNotNull(source.uri)) }
      ?: "Apertura non disponibile per questa fonte"
    else -> "Apertura non disponibile per questa fonte"
  }

  /**
   * F12.pampai.7a · Il tocco sulla cartolina della mappa: l'indirizzo verificato dell'app del luogo, se c'e', altrimenti un
   * `geo:` costruito da coordinate valide; senza un'app di mappe, un messaggio chiaro.
   */
  fun openPlace(place: PlacePin): String {
    if (!SafeSourceUri.validCoordinates(place.lat, place.lon)) return "Luogo non valido"
    val verified = place.appPackage
      ?.takeIf { SafeSourceUri.isPackageName(it) && it in registry.catalog.value.connectedPackages }
    if (verified != null) {
      SafeSourceUri.deepLinkIntent(place.openUri, verified)?.let { start(it, "Luogo aperto") }?.let { return it }
    }
    val geo = SafeSourceUri.geoIntent(place.lat, place.lon) ?: return "Luogo non valido"
    return start(geo, "Mappa aperta") ?: "Nessuna app di mappe installata"
  }

  /**
   * F12.pampai.7a (B7) · Apre una pagina del web nel browser. Un rinvio del grounding di Gemini si risolve prima
   * ([WebSourceResolver], cancellabile: chiuso il foglio, non si apre niente); se non si risolve, si apre il rinvio stesso.
   */
  suspend fun openWeb(source: WebSource): String {
    val target = resolver.resolve(source.url) ?: return "Indirizzo non valido"
    val intent = SafeSourceUri.webIntent(target) ?: return "Indirizzo non valido"
    return start(intent, "Pagina aperta") ?: "Nessun browser disponibile per aprire la pagina"
  }

  /**
   * L'indirizzo F8.12 per il pacchetto [verified] (`setPackage`, `CATEGORY_BROWSABLE`, nuova attivita'); se nessuna attivita'
   * lo regge, l'app stessa (`getLaunchIntentForPackage`); altrimenti un messaggio, mai un crash.
   */
  private fun openVerified(verified: String, candidates: List<String>): String {
    for (candidate in candidates) {
      SafeSourceUri.deepLinkIntent(candidate, verified)?.let { start(it, "App sorgente aperta") }?.let { return it }
    }
    val launcher = runCatching { context.packageManager.getLaunchIntentForPackage(verified) }.getOrNull()
      ?: return "App non disponibile su questo telefono"
    return start(launcher, "App sorgente aperta") ?: "Nessuna app disponibile per aprire il risultato"
  }

  private fun addressCandidates(result: ToolResultDetails): List<String> = buildList {
    result.card?.validated()?.open?.let(::add)
    result.entities.forEach { entity -> entity.uri?.let(::add) }
    result.sources.forEach { source -> source.uri?.let(::add) }
  }

  /** [intent] avviato (con nuova attivita'): [done] se parte, `null` se nessuna attivita' lo regge o non e' permesso. */
  private fun start(intent: Intent, done: String): String? = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); done
  } catch (e: android.content.ActivityNotFoundException) {
    null
  } catch (e: SecurityException) {
    null
  }
  private fun launch(intent: Intent): String = runCatching {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "App sorgente aperta"
  }.getOrDefault("Nessuna app disponibile per aprire il risultato")
}
