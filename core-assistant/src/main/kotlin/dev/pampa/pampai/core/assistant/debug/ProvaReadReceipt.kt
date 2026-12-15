package dev.pampa.pampai.core.assistant.debug

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails

/** Ricevuta delle letture di prova che restituiscono solo testo. Nessuna in release. */
fun interface ProvaReadReceipt {
  fun details(): ToolResultDetails?
}

@Module
@InstallIn(SingletonComponent::class)
interface ProvaReadReceiptModule {
  @Multibinds
  fun receipts(): Map<String, ProvaReadReceipt>
}
