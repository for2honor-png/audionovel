package com.audionovel.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ProgressEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * INSTRUMENTED — needs a device. The "survives process death" half of AT4: a saved
 * `progress` row must still be there when a brand-new database instance opens the
 * same file (what a fresh app process does).
 */
@RunWith(AndroidJUnit4::class)
class PlaybackPersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test_playback_persistence.db"

    @Before
    fun clean() {
        context.deleteDatabase(dbName)
    }

    @After
    fun cleanup() {
        context.deleteDatabase(dbName)
    }

    private fun open(): AudioNovelDatabase =
        Room.databaseBuilder(context, AudioNovelDatabase::class.java, dbName).build()

    @Test
    fun progress_row_survives_closing_and_reopening_the_database() = runTest {
        val bookId: Long
        run {
            val db = open()
            bookId = db.bookDao().insert(sampleBook())
            val chapterId = db.chapterDao().insertAll(listOf(sampleChapter(bookId))).first()
            db.progressDao().upsert(
                ProgressEntity(bookId = bookId, chapterId = chapterId, positionMs = 87_000, updatedAt = 111),
            )
            db.close()
        }

        val reopened = open()
        try {
            val progress = reopened.progressDao().getForBook(bookId)
            assertNotNull("progress must survive a fresh DB instance", progress)
            assertEquals(87_000L, progress!!.positionMs)
            assertEquals(111L, progress.updatedAt)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun upsert_keeps_one_row_per_book() = runTest {
        val db = open()
        try {
            val bookId = db.bookDao().insert(sampleBook())
            val chapterId = db.chapterDao().insertAll(listOf(sampleChapter(bookId))).first()
            db.progressDao().upsert(ProgressEntity(bookId, chapterId, positionMs = 1_000, updatedAt = 1))
            db.progressDao().upsert(ProgressEntity(bookId, chapterId, positionMs = 9_000, updatedAt = 2))
            assertEquals(9_000L, db.progressDao().getForBook(bookId)!!.positionMs)
        } finally {
            db.close()
        }
    }

    private fun sampleBook() = BookEntity(
        title = "T", voice = "Sample", stylePrompt = "s", model = "none",
        sourceType = "PASTE", createdAt = 1L,
    )

    private fun sampleChapter(bookId: Long) =
        ChapterEntity(bookId = bookId, index = 0, title = "One")
}
