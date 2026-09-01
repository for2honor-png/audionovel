package com.audionovel.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.domain.model.GenerationStatus

/**
 * `chunks` access. [getPending] is the resume query — anything not `DONE`, in
 * order — and is the whole reason nothing already generated is ever re-billed.
 */
@Dao
interface ChunkDao {

    @Insert
    suspend fun insertAll(chunks: List<ChunkEntity>): List<Long>

    @Query("SELECT * FROM chunks WHERE chapter_id = :chapterId ORDER BY chunk_index")
    suspend fun getForChapter(chapterId: Long): List<ChunkEntity>

    /** Chunks still needing work for this chapter — `status != DONE`, in `chunk_index` order. */
    @Query(
        "SELECT * FROM chunks WHERE chapter_id = :chapterId AND status != 'DONE' " +
            "ORDER BY chunk_index",
    )
    suspend fun getPending(chapterId: Long): List<ChunkEntity>

    @Query(
        "UPDATE chunks SET pcm_path = :pcmPath, duration_ms = :durationMs, " +
            "input_tokens = :inputTokens, output_tokens = :outputTokens, " +
            "status = :status, error = :error WHERE id = :id",
    )
    suspend fun setResult(
        id: Long,
        pcmPath: String?,
        durationMs: Long,
        inputTokens: Int,
        outputTokens: Int,
        status: GenerationStatus,
        error: String?,
    )

    @Query("UPDATE chunks SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: GenerationStatus)

    @Query("SELECT COUNT(*) FROM chunks WHERE chapter_id = :chapterId")
    suspend fun countAll(chapterId: Long): Int

    @Query("SELECT COUNT(*) FROM chunks WHERE chapter_id = :chapterId AND status = 'DONE'")
    suspend fun countDone(chapterId: Long): Int
}
