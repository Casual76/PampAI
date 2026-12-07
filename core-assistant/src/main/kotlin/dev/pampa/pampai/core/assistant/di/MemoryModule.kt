package dev.pampa.pampai.core.assistant.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.antigravity.fluidengine.ai.memory.AiMemoryAppPolicy
import dev.antigravity.fluidengine.ai.memory.AiMemoryConfig
import dev.pampa.pampai.core.assistant.variant.PampaiVariant
import javax.inject.Singleton

/** Configurazione Hilt della memoria 4.0 (`engine-ai-memory`). */
@Module
@InstallIn(SingletonComponent::class)
object MemoryModule {

  @Provides
  @Singleton
  fun provideAiMemoryConfig(variant: PampaiVariant): AiMemoryConfig = AiMemoryConfig(
    apps = AiMemoryAppPolicy(devBuild = variant.testBuild),
  )
}
