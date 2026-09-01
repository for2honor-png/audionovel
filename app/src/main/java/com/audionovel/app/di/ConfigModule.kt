package com.audionovel.app.di

import com.audionovel.app.data.remote.RetryPolicy
import com.audionovel.app.domain.model.TtsConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The tunables the TTS client reads — model, voice, style prompt, concurrency, retry
 * policy. For M2 these are the frozen defaults; the Settings screen (M5) will replace
 * the [TtsConfig] provider with one backed by `SettingsRepository`.
 */
@Module
@InstallIn(SingletonComponent::class)
object ConfigModule {

    @Provides
    @Singleton
    fun provideTtsConfig(): TtsConfig = TtsConfig.DEFAULT

    @Provides
    @Singleton
    fun provideRetryPolicy(): RetryPolicy = RetryPolicy()
}
