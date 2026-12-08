package dev.pampa.pampai.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.assist.AndroidAssistConfirmationPresenter
import dev.pampa.pampai.core.assistant.assist.AssistConfirmationPresenter
import javax.inject.Singleton

/**
 * F12.pampai.4d · La superficie del sì delle domande delle altre app: la finestra sopra l'app che chiede, col ripiego della
 * notifica. Il broker (`AssistConfirmationBroker`, in `:core-assistant`) la riceve da qui; non apre il database (PA-22).
 */
@Module
@InstallIn(SingletonComponent::class)
object AssistConfirmModule {

  @Provides
  @Singleton
  fun assistConfirmationPresenter(@ApplicationContext context: Context): AssistConfirmationPresenter =
    AndroidAssistConfirmationPresenter(context)
}
