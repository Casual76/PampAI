package dev.pampa.pampai.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.pampa.pampai.BuildConfig
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Singleton

/**
 * Che build di PampAI e' questa, per `core-assistant` (che non vede il `BuildConfig` dell'app): `debug` e `prova` sono build
 * di prova (`TEST_VARIANT`), la `release` e' la PampAI vera. Serve a PA-24: nelle build di prova le scritture verso le app
 * vere di Alessio sono spente (`core-assistant/…/bridge/ProvaWrites.kt`).
 */
@Module
@InstallIn(SingletonComponent::class)
object VariantModule {
  @Provides
  @Singleton
  fun provideVariant(): PampaiVariant = PampaiVariant(testBuild = BuildConfig.TEST_VARIANT)
}
