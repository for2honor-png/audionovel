package com.audionovel.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ChunkDao
import com.audionovel.app.data.local.dao.ProgressDao
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.data.local.entity.ProgressEntity

/**
 * The app's single Room database. Schema v1 is exported to `app/schemas/` (see
 * `build.gradle.kts` `room.schemaLocation`) so future migrations stay testable.
 * Foreign keys are enforced (Room runs `PRAGMA foreign_keys = ON`), so deleting a
 * book cascades to its chapters, chunks and progress row.
 */
@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        ChunkEntity::class,
        ProgressEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AudioNovelDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun chunkDao(): ChunkDao
    abstract fun progressDao(): ProgressDao

    companion object {
        const val NAME = "audionovel.db"
    }
}
