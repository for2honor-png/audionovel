package com.audionovel.app.data.repository

import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.data.local.entity.ProgressEntity
import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.Chapter
import com.audionovel.app.domain.model.Chunk
import com.audionovel.app.domain.model.SourceType

/**
 * Room entity ⇄ domain model mapping. Kept in one file (extension functions, not
 * types) so the shape of the translation is visible in a single place. The
 * entities carry the brief's column names (`chapter_index`, `chunk_index`); the
 * domain models use `index`.
 */

private val WHITESPACE = Regex("\\s+")

internal fun BookEntity.toDomain(): Book = Book(
    title = title,
    voice = voice,
    stylePrompt = stylePrompt,
    model = model,
    sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.PASTE),
    id = id,
    author = author,
    language = language,
    createdAt = createdAt,
    status = status,
    totalDurationMs = totalDurationMs,
    estimatedCostUsd = estimatedCostUsd,
    actualCostUsd = actualCostUsd,
)

internal fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    title = title,
    author = author,
    language = language,
    voice = voice,
    stylePrompt = stylePrompt,
    model = model,
    sourceType = sourceType.name,
    createdAt = createdAt,
    status = status,
    totalDurationMs = totalDurationMs,
    estimatedCostUsd = estimatedCostUsd,
    actualCostUsd = actualCostUsd,
)

internal fun ChapterEntity.toDomain(chunks: List<Chunk>): Chapter = Chapter(
    index = index,
    title = title,
    chunks = chunks,
    id = id,
    filePath = filePath,
    durationMs = durationMs,
    status = status,
)

internal fun Chapter.toEntity(bookId: Long): ChapterEntity = ChapterEntity(
    id = id,
    bookId = bookId,
    index = index,
    title = title,
    filePath = filePath,
    durationMs = durationMs,
    status = status,
)

internal fun ChunkEntity.toDomain(): Chunk = Chunk(
    index = index,
    text = text,
    wordCount = text.trim().let { if (it.isEmpty()) 0 else it.split(WHITESPACE).size },
    id = id,
    pcmPath = pcmPath,
    durationMs = durationMs,
    inputTokens = inputTokens,
    outputTokens = outputTokens,
    status = status,
    error = error,
)

internal fun Chunk.toEntity(chapterId: Long): ChunkEntity = ChunkEntity(
    id = id,
    chapterId = chapterId,
    index = index,
    text = text,
    pcmPath = pcmPath,
    durationMs = durationMs,
    inputTokens = inputTokens,
    outputTokens = outputTokens,
    status = status,
    error = error,
)

internal fun ProgressEntity.toDomain(): PlaybackProgress = PlaybackProgress(
    bookId = bookId,
    chapterId = chapterId,
    positionMs = positionMs,
    updatedAt = updatedAt,
)
