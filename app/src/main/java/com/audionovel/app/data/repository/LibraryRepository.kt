package com.audionovel.app.data.repository

import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.Chapter
import kotlinx.coroutines.flow.Flow

/**
 * Library-side persistence: the book list, a book's chapters/chunks, creation
 * (chapters + chunks written **before** any network call — the AT3 precondition),
 * deletion (rows **and** files), and the storage-used figure.
 */
interface LibraryRepository {

    fun observeBooks(): Flow<List<Book>>

    suspend fun getBook(id: Long): Book?

    fun observeChapters(bookId: Long): Flow<List<Chapter>>

    suspend fun getChapters(bookId: Long): List<Chapter>

    /**
     * Persist a new book and its whole chapter/chunk tree. Returns the new book id.
     * The passed [book] carries the frozen voice / style prompt / model.
     */
    suspend fun createBook(book: Book, chapters: List<Chapter>): Long

    /** Delete a book: its rows (chapters/chunks/progress cascade) and its files. */
    suspend fun deleteBook(id: Long)

    /** Total bytes on disk across every book. */
    suspend fun storageBytes(): Long
}
