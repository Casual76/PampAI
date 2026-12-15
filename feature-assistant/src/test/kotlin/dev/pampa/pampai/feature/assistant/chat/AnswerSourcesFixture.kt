package dev.pampa.pampai.feature.assistant.chat

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.pampa.pampai.core.assistant.db.Run
import dev.pampa.pampai.core.assistant.receipts.ToolReceipt
import dev.pampa.pampai.core.assistant.sources.AnswerSourceSet
import dev.pampa.pampai.core.assistant.sources.AnswerSources
import dev.pampa.pampai.core.assistant.sources.AppSourceRef
import dev.pampa.pampai.core.assistant.sources.PlacePin
import dev.pampa.pampai.core.assistant.sources.WebSource
import dev.pampa.pampai.core.assistant.tools.PampaiToolTrace
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred

/** F12.pampai.7a · L'apertura delle fonti nelle prove UI: ricorda cosa si e' toccato, non apre niente. */
internal class FakeSourceOpener : AnswerSourceOpener {
  val receipts = CopyOnWriteArrayList<ToolReceipt>()
  val apps = CopyOnWriteArrayList<AppSourceRef>()
  val webs = CopyOnWriteArrayList<WebSource>()
  val places = CopyOnWriteArrayList<PlacePin>()

  /** Se c'e', la pagina web «si risolve» solo quando si completa: per lo stato leggero e l'annullamento. */
  @Volatile var webGate: CompletableDeferred<Unit>? = null
  @Volatile var webCancelled = false

  override suspend fun receipt(receipt: ToolReceipt): String = "Ricevuta aperta".also { receipts += receipt }
  override suspend fun app(source: AppSourceRef): String = "App aperta".also { apps += source }
  override suspend fun place(place: PlacePin): String = "Mappa aperta".also { places += place }

  override suspend fun web(source: WebSource): String {
    webs += source
    try {
      webGate?.await()
    } catch (e: kotlinx.coroutines.CancellationException) {
      webCancelled = true
      throw e
    }
    return "Pagina aperta"
  }
}

/** F12.pampai.7a · Le fonti finte di una risposta: due pagine (una col rinvio di Google), un'app collegata, il luogo. */
internal object AnswerSourcesFixture {
  val wiki = WebSource("https://www.wikipedia.org/wiki/Firenze", "Firenze - Wikipedia", "wikipedia.org", "La voce di prova.", "gemini")
  val redirect = WebSource("https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova-f7a", "ansa.it", "ansa.it", null,
    "gemini", isGroundingRedirect = true)
  val weather = AppSourceRef("dev.pampa.fluidweather", "Meteo di prova", "Firenze", "fluidweather://citta/firenze", "meteo_leggi")
  val calendar = AppSourceRef(appLabel = "Calendario", title = "Riunione di prova", uri = "content://com.android.calendar/events/42",
    toolName = "evento_leggi", system = AnswerSources.SYSTEM_CALENDAR)
  val place = PlacePin(43.7696, 11.2558, "Piazza della Signoria", "Firenze")

  val all = AnswerSourceSet(web = listOf(wiki, redirect), apps = listOf(weather, calendar), place = place)

  fun run(
    messageId: Long,
    sources: AnswerSourceSet,
    tools: List<PampaiToolTrace> = emptyList(),
    routerModel: String? = null,
    chatModel: String? = null,
  ) = Run(
    id = 1L, conversationId = 1L, messageId = messageId, startedAtMillis = 1_000L, finishedAtMillis = 2_500L, steps = 1,
    provider = ProviderId.GEMINI, routerModel = routerModel, chatModel = chatModel, deepModel = null, tierReached = null,
    groups = emptyList(), promptTokens = null, completionTokens = null, costUsd = null, waitedSeconds = 0, tools = tools,
    outcome = "ok", error = null, contextTokens = null, contextWindow = null, sources = sources,
  )
}
