package com.audionovel.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.flow.Flow

/** `chapters` access — always ordered by `chapter_index`. */
@Dao
interface ChapterDao {

    @Insert
    suspend fun insertAll(chapters: List<ChapterEntity>): List<Long>

    @Query("SELECT * FROM chapters WHERE book_id = :bookId ORDER BY chapter_index")
    suspend fun getForBook(bookId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE book_id = :bookId ORDER BY chapter_index")
    fun observeForBook(bookId: Long): Flow<List<ChapterEntity>>

    @Query(
        "UPDATE chapters SET file_path = :filePath, duration_ms = :durationMs, " +
            "status = :status WHERE id = :id",
    )
    suspend fun setFileAndDuration(
        id: Long,
        filePath: String,
        durationMs: Long,
        status: GenerationStatus,
    )

    @Query("UPDATE chapters SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: GenerationStatus)
}
