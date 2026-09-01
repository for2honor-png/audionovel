package com.audionovel.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.audionovel.app.data.local.entity.ProgressEntity
import kotlinx.coroutines.flow.Flow

/** `progress` access — one row per book, upserted as playback advances. */
@Dao
interface ProgressDao {

    @Upsert
    suspend fun upsert(progress: ProgressEntity)

    @Query("SELECT * FROM progress WHERE book_id = :bookId")
    suspend fun getForBook(bookId: Long): ProgressEntity?

    @Query("SELECT * FROM progress WHERE book_id = :bookId")
    fun observeForBook(bookId: Long): Flow<ProgressEntity?>
}
