package com.audionovel.app.di

import com.audionovel.app.audio.ChapterEncoder
import com.audionovel.app.audio.PcmAacEncoder
import com.audionovel.app.data.repository.DefaultGenerationRepository
import com.audionovel.app.data.repository.DefaultLibraryRepository
import com.audionovel.app.data.repository.DefaultPlaybackRepository
import com.audionovel.app.data.repository.DefaultSettingsRepository
import com.audionovel.app.data.repository.GenerationRepository
import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.data.repository.PlaybackRepository
import com.audionovel.app.data.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds repository interfaces to their Room-backed implementations, and
 * [ChapterEncoder] to the real MediaCodec [PcmAacEncoder]. The `ui` layer depends
 * only on the interfaces here.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: DefaultLibraryRepository): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindGenerationRepository(impl: DefaultGenerationRepository): GenerationRepository

    @Binds
    @Singleton
    abstract fun bindPlaybackRepository(impl: DefaultPlaybackRepository): PlaybackRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: DefaultSettingsRepository): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindChapterEncoder(impl: PcmAacEncoder): ChapterEncoder
}
