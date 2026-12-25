package dev.pampa.pampai.core.assistant.tools

import dev.antigravity.fluidengine.ai.bridge.RemoteTool
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.pampa.pampai.core.assistant.bridge.SourceBridgePolicy
import dev.pampa.pampai.core.assistant.bridge.SourceFailureText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val PLAYLIST_APPEND = "fluidify_playlist_append"
private const val ERROR_CODE = "track_link_required"
private const val INVALID_TRACKS = "invalid_tracks"
private const val REFUSAL =
  "Non posso aggiungere brani senza il link Spotify scritto dalla persona: " +
    "non ho una ricerca dei brani e non si possono inventare indirizzi. " +
    "Chiedi alla persona il link Spotify del brano (per esempio https://open.spotify.com/track/…) e non riprovare con un altro indirizzo."

private val TRACK_URI = Regex("^spotify:track:([A-Za-z0-9]{22})$")
private val SPOTIFY_TRACK_URL = Regex(
  "(?<![\\p{L}\\d@./_-])(?i:(?:https?://)?open\\.spotify\\.com/(?:intl-[a-z0-9-]{1,16}/)?track/)([A-Za-z0-9]{22})(?![\\p{L}\\d_%-]|(?:/|\\.)[\\p{L}\\d_-])",
)
private val SPOTIFY_TRACK_URI = Regex(
  "(?<![\\p{L}\\d@./_:-])(?i:spotify:track:)([A-Za-z0-9]{22})(?![\\p{L}\\d_%-]|(?::|\\.)[\\p{L}\\d_-])",
)

/**
 * Uscita 2.0.0 · Ferma `fluidify_playlist_append` prima di `describe`, della conferma e della chiamata a Fluidify se anche
 * uno solo degli indirizzi in `uris` non ha il suo id scritto dalla persona.
 */
internal fun guardPlaylistAppend(tool: AiTool<PampaiToolContext>): AiTool<PampaiToolContext> {
  val isAppend = tool.name == PLAYLIST_APPEND ||
    (tool is RemoteTool<*> && tool.info.name == "playlist_append" && SourceBridgePolicy.protectedSource(tool.catalog))
  return if (isAppend) PlaylistAppendGuard(tool) else tool
}

/**
 * Guardia su `fluidify_playlist_append` ([DelegatingAiTool]): controlla prima che `RemoteTool.run` chiami `describe`,
 * mostri la finestra di conferma o invii la richiesta a Fluidify.
 *
 * Scelta voluta per la 2.0.0: valgono solo gli id scritti o condivisi dalla persona nella domanda corrente o in un suo
 * messaggio precedente ancora in vista; un id preso dalla cronologia, da una playlist letta, da una pagina web, dal
 * risultato di uno strumento o da una risposta precedente di Aria per ora non basta.
 */
internal class PlaylistAppendGuard(tool: AiTool<PampaiToolContext>) : DelegatingAiTool<PampaiToolContext>(tool) {

  private fun denied(): ToolOutput = ToolOutput(
    "errore: $REFUSAL",
    result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError(ERROR_CODE, REFUSAL, retryable = false)),
  )

  private fun allowed(args: JsonObject, ctx: PampaiToolContext): Boolean {
    val requested = requestedTrackIds(args) ?: return false
    val written = userWrittenTrackIds(ctx.userWrittenTexts())
    return requested.all { it in written }
  }

  override suspend fun describe(args: JsonObject, ctx: PampaiToolContext): ConfirmationText? =
    if (!allowed(args, ctx)) null else wrapped.describe(args, ctx)

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext): ToolOutput =
    if (!allowed(args, ctx)) denied() else normalize(wrapped.run(args, ctx))

  override suspend fun run(args: JsonObject, ctx: PampaiToolContext, execution: ToolExecution): ToolOutput =
    if (!allowed(args, ctx)) denied() else normalize(wrapped.run(args, ctx, execution))

  /** Fluidify 3.0.0: errore certo `invalid_tracks` senza esporre il codice e senza la frase generica di lettura. */
  private fun normalize(output: ToolOutput): ToolOutput {
    val details = output.result
    val err = details?.error
    if (details?.outcome != ToolOutcome.ERROR || err?.code != INVALID_TRACKS) return output
    val message = SourceFailureText.of(INVALID_TRACKS)
    return output.copy(text = message, result = details.copy(error = err.copy(message = message, retryable = false)))
  }
}

private fun requestedTrackIds(args: JsonObject): List<String>? {
  val uris = (args["uris"] as? JsonArray)?.takeIf { it.isNotEmpty() } ?: return null
  val ids = ArrayList<String>(uris.size)
  for (element in uris) {
    val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    val id = TRACK_URI.matchEntire(raw)?.groupValues?.get(1) ?: return null
    ids += id
  }
  return ids
}

private fun userWrittenTrackIds(texts: List<String>): Set<String> = buildSet {
  for (text in texts) {
    SPOTIFY_TRACK_URL.findAll(text).forEach { add(it.groupValues[1]) }
    SPOTIFY_TRACK_URI.findAll(text).forEach { add(it.groupValues[1]) }
  }
}
