package dev.pampa.pampai.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.assist.AndroidAssistConfirmationPresenter
import dev.pampa.pampai.assist.AssistHostSource
import dev.pampa.pampai.assist.AvvisiFoto
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationPresenter
import dev.pampa.pampai.core.assistant.assist.PampaiAssistHosting
import dev.pampa.pampai.core.assistant.assist.foto.PresentatoreFoto
import javax.inject.Singleton

/**
 * F12.pampai.4d · La superficie del sì delle domande delle altre app: la finestra sopra l'app che chiede, col ripiego della
 * notifica. Il broker (`AssistConfirmationBroker`, in `:core-assistant`) la riceve da qui; non apre il database (PA-22).
 *
 * F12.pampai.27a · Fornisce anche il singleton [AvvisiFoto] condiviso fra [dev.pampa.pampai.PampaiApplication.photoAlerts]
 * e `OspiteFoto` tramite [PresentatoreFoto], senza mai aprire il database a freddo.
 */
@Module
@InstallIn(SingletonComponent::class)
object AssistConfirmModule {

  @Provides
  @Singleton
  fun assistConfirmationPresenter(@ApplicationContext context: Context): AssistConfirmationPresenter =
    AndroidAssistConfirmationPresenter(context)

  @Provides
  @Singleton
  fun avvisiFoto(
    @ApplicationContext context: Context,
    hosting: dagger.Lazy<PampaiAssistHosting>,
  ): AvvisiFoto = AvvisiFoto(
    context = context,
    conferme = {
      (context.applicationContext as? AssistHostSource)?.photoConfirmations()
        ?: hosting.get().photosIfBuilt?.conferme
    },
  )

  @Provides
  @Singleton
  fun presentatoreFoto(avvisi: AvvisiFoto): PresentatoreFoto = avvisi
}
