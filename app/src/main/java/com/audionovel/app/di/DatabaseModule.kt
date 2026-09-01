package com.audionovel.app.di

import android.content.Context
import androidx.room.Room
import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.data.local.AudioNovelDatabase
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ChunkDao
import com.audionovel.app.data.local.dao.ProgressDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Provides the Room database, its DAOs, and the [AudioFileLayout] rooted at
 * `filesDir/books/`.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AudioNovelDatabase =
        Room.databaseBuilder(context, AudioNovelDatabase::class.java, AudioNovelDatabase.NAME)
            .build()

    @Provides
    fun provideBookDao(db: AudioNovelDatabase): BookDao = db.bookDao()

    @Provides
    fun provideChapterDao(db: AudioNovelDatabase): ChapterDao = db.chapterDao()

    @Provides
    fun provideChunkDao(db: AudioNovelDatabase): ChunkDao = db.chunkDao()

    @Provides
    fun provideProgressDao(db: AudioNovelDatabase): ProgressDao = db.progressDao()

    @Provides
    @Singleton
    fun provideAudioFileLayout(@ApplicationContext context: Context): AudioFileLayout =
        AudioFileLayout(File(context.filesDir, "books"))
}
