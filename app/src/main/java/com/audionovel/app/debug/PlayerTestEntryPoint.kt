package com.audionovel.app.debug

import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.data.repository.PlaybackRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * **Test scaffolding — removed in M5.**
 *
 * Lets `PlayerServiceResumeTest` reach the app's real `SingletonComponent` — the
 * same graph [com.audionovel.app.audio.PlayerService] injects from — without a
 * `HiltTestApplication` / custom runner. Must live in `main` so Hilt weaves it into
 * the app component at app-compile time; an `@EntryPoint` declared in `androidTest`
 * is not added to that component.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface PlayerTestEntryPoint {
    fun sampleBookFactory(): SampleBookFactory
    fun libraryRepository(): LibraryRepository
    fun playbackRepository(): PlaybackRepository
}
