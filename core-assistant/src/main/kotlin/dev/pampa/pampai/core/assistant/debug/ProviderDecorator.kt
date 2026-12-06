package dev.pampa.pampai.core.assistant.debug

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import dev.antigravity.fluidengine.ai.provider.ChatProvider

/**
 * Un involucro attorno a ogni client IA che `ProviderFactory` costruisce (engine 2.8.0, parametro
 * `decorate`). Esiste per le build di prova: la `debug` ci mette l'iniettore di guasti, per provare sul
 * telefono vero il failover e il foglio "Dettagli" senza aspettare che un provider sbagli davvero; la
 * `debug` e la `prova` il servizio IA finto «a copione» (PA-18, `app/src/diProva`).
 *
 * Nel `main` non c'e' nessuna implementazione: la release non ne ha, e `ProviderFactory` riceve il
 * suo default, l'identita'. Zero cambiamenti di comportamento.
 */
fun interface ProviderDecorator {
  fun decorate(provider: ChatProvider): ChatProvider

  /**
   * L'ordine, dal piu' interno: i numeri piu' bassi avvolgono per primi. Il servizio finto sta sotto a tutto (prende il posto
   * della rete), l'iniettore di guasti sopra (i guasti arrivano anche sulle risposte del copione).
   */
  val order: Int get() = 0
}

/** I [ProviderDecorator] in ordine, uno sopra l'altro; nessuno = l'identita'. */
fun Set<ProviderDecorator>.chained(): (ChatProvider) -> ChatProvider {
  val ordered = sortedBy { it.order }
  return { provider -> ordered.fold(provider) { inner, decorator -> decorator.decorate(inner) } }
}

/**
 * I [ProviderDecorator] sono facoltativi: chi li vuole (le build di prova) li lega con un `@Binds @IntoSet`
 * suo, gli altri trovano un insieme vuoto.
 */
@Module
@InstallIn(SingletonComponent::class)
interface ProviderDecoratorModule {
  @Multibinds
  fun decorators(): Set<ProviderDecorator>
}
