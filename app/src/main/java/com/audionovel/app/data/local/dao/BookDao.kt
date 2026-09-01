package com.audionovel.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.flow.Flow

/**
 * `books` access. An `interface` (not an `abstract class`) so the generation and
 * library repositories can be unit-tested on the JVM with hand-written fakes.
 */
@Dao
interface BookDao {

    @Insert
    suspend fun insert(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: Long): BookEntity?

    @Query("SELECT * FROM books ORDER BY created_at DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE books SET total_duration_ms = :durationMs WHERE id = :id")
    suspend fun updateTotalDuration(id: Long, durationMs: Long)

    @Query("UPDATE books SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: GenerationStatus)

    @Query("UPDATE books SET actual_cost_usd = :usd WHERE id = :id")
    suspend fun updateActualCost(id: Long, usd: Double)
}
