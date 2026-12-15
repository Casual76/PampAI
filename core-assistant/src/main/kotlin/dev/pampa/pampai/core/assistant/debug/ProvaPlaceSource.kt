package dev.pampa.pampai.core.assistant.debug

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** F12.pampai.7a · Un luogo fisso per le prove: coordinate, nome e indirizzo, gia' finti. */
data class ProvaPlace(val lat: Double, val lon: Double, val title: String, val address: String? = null)

/**
 * F12.pampai.7a · Solo nelle build di prova (`app/src/diProva`, legato con `@Binds @IntoSet`): un luogo fisso che
 * `posizione` usa al posto del GPS, cosi' la cartolina della mappa si collauda senza permesso e senza rete. In `release`
 * l'insieme e' vuoto, e `posizione` lo guarda solo con `PampaiVariant.testBuild` acceso: niente prompt, niente strumenti.
 */
fun interface ProvaPlaceSource {
  fun place(): ProvaPlace?
}

/** I [ProvaPlaceSource] sono facoltativi: le build di prova li legano, le altre trovano un insieme vuoto. */
@Module
@InstallIn(SingletonComponent::class)
interface ProvaPlaceModule {
  @Multibinds
  fun provaPlaces(): Set<ProvaPlaceSource>
}
