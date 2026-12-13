package dev.pampa.pampai.core.assistant.db

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * F12.pampai.6b2-bis (§ 6.8, decisioni D-2, D-5, D-6) · Da quale chat e' nata una chat con «Nuova chat da qui», come la si
 * mostra: «Continuata da ‹nome›» sotto il titolo, il segno del ramo nella barra, la riga del file Markdown.
 *
 * - **Il nome**: quello **di adesso** della chat di partenza, se c'e' ancora (segue i cambi di nome); altrimenti
 *   `forkedFromTitle`, preso al momento del ramo [O].
 * - **[id] null**: la chat di partenza e' stata cancellata (D-5). Il nome resta scritto, il tocco non apre piu' niente.
 *
 * Lo chiedono solo la pagina della chat (che lo segue) e il file di «Condividi» (una volta); il cassetto e la ricerca leggono
 * i due campi dalla lista che hanno gia' (`Conversation.isBranch`, `SearchHit.isBranch`): nessuna query per riga.
 */
data class ForkOrigin(val id: Long?, val title: String) {
  /** D-5 · La chat di partenza non c'e' piu'. */
  val deleted: Boolean get() = id == null

  /** Il nome da scrivere: un titolo vuoto e' «una chat senza titolo». */
  val shownTitle: String get() = title.replace('\n', ' ').trim().ifEmpty { UNTITLED }

  companion object {
    /** Il nome di una chat di partenza senza titolo (§ 6.8). */
    const val UNTITLED = "una chat senza titolo"

    /** Una volta (il file di «Condividi»): null se [conversation] non e' un ramo. */
    suspend fun of(conversation: Conversation?, lookup: suspend (Long) -> Conversation?): ForkOrigin? {
      val title = conversation?.forkedFromTitle ?: return null
      val origin = conversation.forkedFromId?.let { lookup(it) }
      return if (origin == null) ForkOrigin(null, title) else ForkOrigin(origin.id, origin.title)
    }

    /**
     * Seguito (la pagina della chat): dalla riga della chat aperta e, se e' un ramo con la chat di partenza ancora li', da
     * quella. Un cambio di nome della chat di partenza, o la sua cancellazione, si vedono subito.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(conversation: Flow<Conversation?>, observe: (Long) -> Flow<Conversation?>): Flow<ForkOrigin?> =
      conversation
        .map { c -> c?.forkedFromTitle?.let { title -> c.forkedFromId to title } }
        .distinctUntilChanged()
        .flatMapLatest { fork ->
          when {
            fork == null -> flowOf(null)
            fork.first == null -> flowOf(ForkOrigin(null, fork.second))
            else -> observe(fork.first!!).map { origin -> if (origin == null) ForkOrigin(null, fork.second) else ForkOrigin(origin.id, origin.title) }
          }
        }
        .distinctUntilChanged()
  }
}
