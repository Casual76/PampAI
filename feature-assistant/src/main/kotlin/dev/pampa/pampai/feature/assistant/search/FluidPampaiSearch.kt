package dev.pampa.pampai.feature.assistant.search

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.search.FluidSearchChanges
import dev.antigravity.fluidengine.search.FluidSearchDocument
import dev.antigravity.fluidengine.search.FluidSearchField
import dev.antigravity.fluidengine.search.FluidSearchHit
import dev.antigravity.fluidengine.search.FluidSearchIndex
import dev.antigravity.fluidengine.search.FluidSearchQuery
import dev.antigravity.fluidengine.search.FluidSearchSchema
import dev.pampa.pampai.core.assistant.db.PampaiDatabase
import dev.pampa.pampai.core.assistant.search.PampaiSearchBackend
import dev.pampa.pampai.core.assistant.search.PampaiSearchBackends
import dev.pampa.pampai.core.assistant.search.PampaiSearchCorpus
import dev.pampa.pampai.core.assistant.search.PampaiSearchDocument
import dev.pampa.pampai.core.assistant.search.PampaiSearchEngine
import dev.pampa.pampai.core.assistant.search.PampaiSearchFields
import dev.pampa.pampai.core.assistant.search.PampaiSearchIndex
import dev.pampa.pampai.core.assistant.search.PampaiSearchKinds
import dev.pampa.pampai.core.assistant.search.PampaiSearchMatch
import dev.pampa.pampai.core.assistant.search.PampaiSearchRequest
import dev.pampa.pampai.core.assistant.startup.DataStartup
import dev.pampa.pampai.core.assistant.startup.usable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F12.pampai.6a · Gli schemi dei due indici di `engine-search` ([PampaiSearchCorpus]): il titolo pesa 3 (come in Core
 * Spotlight e nell'engine), il nome dell'app 2, il testo 1. Cambiando un campo si alza [PampaiSearchCorpus.version]:
 * l'indice vecchio si butta e si rifa' da Room ([FluidSearchIndex.rebuilt]).
 */
object PampaiSearchSchemas {
  fun of(corpus: PampaiSearchCorpus): FluidSearchSchema = when (corpus) {
    PampaiSearchCorpus.Conversations -> FluidSearchSchema(
      name = corpus.indexName,
      version = corpus.version,
      fields = listOf(FluidSearchField(PampaiSearchFields.Title, weight = 3f), FluidSearchField(PampaiSearchFields.Body)),
      title = PampaiSearchFields.Title,
      snippets = listOf(PampaiSearchFields.Body),
    )
    PampaiSearchCorpus.FromApps -> FluidSearchSchema(
      name = corpus.indexName,
      version = corpus.version,
      fields = listOf(
        FluidSearchField(PampaiSearchFields.Title, weight = 3f),
        FluidSearchField(PampaiSearchFields.AppName, weight = 2f),
        FluidSearchField(PampaiSearchFields.Body),
      ),
      title = PampaiSearchFields.Title,
      snippets = listOf(PampaiSearchFields.Body),
    )
  }
}

/**
 * F12.pampai.6a · Un [PampaiSearchBackend] sopra un [FluidSearchIndex] di `engine-search` (SQLite FTS4 in
 * `noBackupFilesDir/fluid-search/`, fuori dai backup: una copia di Room, che si rifa').
 */
class FluidSearchBackend(val index: FluidSearchIndex) : PampaiSearchBackend {
  override val rebuilt: Boolean get() = index.rebuilt

  override suspend fun put(documents: List<PampaiSearchDocument>) = index.put(documents.map { it.toFluid() })

  override suspend fun delete(ids: Collection<String>) = index.delete(ids)

  override suspend fun deleteAll() = index.deleteAll()

  override suspend fun clearRecents() = index.clearRecents()

  override suspend fun count(): Int = index.count()

  /** Sfoglia l'indice coi filtri (F8.30b: domanda vuota con un filtro), a pagine, e ne raccoglie gli id. */
  override suspend fun ids(kind: String?, attributes: Map<String, Set<String>>): List<String> {
    val kinds = kind?.let(::setOf) ?: AllKinds
    val out = ArrayList<String>()
    var offset = 0
    while (true) {
      val page = index.search(FluidSearchQuery(text = "", kinds = kinds, limit = FluidSearchQuery.MaxLimit, attributes = attributes, offset = offset))
      out += page.hits.map { it.id }
      offset += page.hits.size
      if (page.hits.isEmpty() || offset >= page.total) break
    }
    return out
  }

  override suspend fun search(request: PampaiSearchRequest): List<PampaiSearchMatch> = index.search(
    FluidSearchQuery(
      text = request.text,
      kinds = request.kinds,
      limit = request.limit.coerceIn(1, FluidSearchQuery.MaxLimit),
      typos = request.typos,
      attributes = request.attributes,
      offset = request.offset.coerceAtLeast(0),
    ),
  ).hits.map { it.toMatch() }

  override suspend fun marker(): String? = index.cursor(MarkerSource)

  override suspend fun setMarker(value: String?) = index.apply(MarkerSource, FluidSearchChanges(cursor = value))

  companion object {
    /** La «sorgente» col segno della sincronizzazione da Room. */
    private const val MarkerSource = "pampai-room"
    private val AllKinds = setOf(PampaiSearchKinds.Chat) + PampaiSearchKinds.FromApps

    private fun PampaiSearchDocument.toFluid() = FluidSearchDocument(
      id = id,
      fields = fields,
      kind = kind,
      timestamp = timestamp,
      attributes = attributes,
    )

    /**
     * In testo semplice, con le evidenze di engine-search come intervalli (ritocchi .6a: il cassetto le disegna) e come
     * «c'era una parola nel corpo» ([PampaiSearchMatch.bodyMatched]).
     */
    fun FluidSearchHit.toMatch() = PampaiSearchMatch(
      id = id,
      kind = kind,
      score = score,
      title = title?.text,
      snippet = snippet?.text,
      bodyMatched = snippet?.highlights?.isNotEmpty() == true,
      fields = fields,
      attributes = attributes,
      timestamp = timestamp,
      snippetHighlights = snippet?.highlights.orEmpty(),
    )
  }
}

/**
 * F12.pampai.6a · Gli indici veri, aperti alla prima richiesta (mai costruendo l'oggetto: niente disco sul filo
 * principale) e poi tenuti per tutto il processo. La pagina «Dalle app» chiede lo stesso [FluidSearchIndex] che la
 * ricerca di PampAI scrive, per `rememberFluidSearchState`.
 */
@Singleton
class FluidPampaiSearchBackends internal constructor(
  private val openIndex: suspend (PampaiSearchCorpus) -> FluidSearchIndex,
) : PampaiSearchBackends {
  @Inject constructor(@ApplicationContext context: Context) : this({ corpus -> FluidSearchIndex.open(context, PampaiSearchSchemas.of(corpus)) })

  private val mutex = Mutex()
  private val opened = HashMap<PampaiSearchCorpus, FluidSearchBackend>()

  override suspend fun open(corpus: PampaiSearchCorpus): FluidSearchBackend = mutex.withLock {
    opened[corpus] ?: FluidSearchBackend(openIndex(corpus)).also { opened[corpus] = it }
  }

  companion object {
    /** Per le prove: gli indici in memoria di `engine-search` (`FluidSearchIndex.inMemory`). */
    fun inMemory(): FluidPampaiSearchBackends = FluidPampaiSearchBackends { corpus -> FluidSearchIndex.inMemory(PampaiSearchSchemas.of(corpus)) }
  }
}

/**
 * F12.pampai.6a · Lega la ricerca di PampAI ([PampaiSearchEngine], in `:core-assistant` senza Compose) a `engine-search`.
 * Tutto pigro (PA-22, `DataStartupWiringTest`): chi la riceve dietro `dagger.Lazy` non apre ne' il database ne' gli
 * indici, e la fila non legge Room prima di `DataStartup.usable`.
 */
@Module
@InstallIn(SingletonComponent::class)
object PampaiSearchModule {
  @Provides
  @Singleton
  fun searchEngine(
    @ApplicationContext context: Context,
    database: dagger.Lazy<PampaiDatabase>,
    startup: DataStartup,
    backends: FluidPampaiSearchBackends,
  ): PampaiSearchEngine = PampaiSearchIndex(
    database = { database.get() },
    backends = backends,
    awaitReady = { startup.state.first { it.usable } },
    appLabel = { pkg -> appLabel(context, pkg) },
  )

  private fun appLabel(context: Context, pkg: String): String? = try {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
  } catch (ignored: Exception) {
    null
  }
}
